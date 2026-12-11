"""Builds app/src/main/assets/copy-words.txt from AOSP, Chromium, Signal, Firefox and NewPipe translations.

The asset has one entry per line, lowercase; the first character is the type:
  l<prefix>  copy button label of up to 24 characters: the lowercased label starts with the prefix and the next
             character, if any, is not a letter, or the prefix's last character or that letter belongs to a script
             written without spaces (CJK, kana, Hangul, Thai, Lao, Khmer, Myanmar).
  c<prefix>  "copy to clipboard" label with the verb last, matched like l but up to 48 characters.
  t<text>    copy confirmation: the lowercased toast text contains it.

python3 tools/copy-words/sync.py           latest revisions, rewrites the asset, strings.tsv and sources.lock
python3 tools/copy-words/sync.py pinned    revisions from sources.lock, latest for sources not in it
python3 tools/copy-words/sync.py --check   fails when the files differ from what sources.lock generates
"""
import base64
import bisect
import concurrent.futures
import hashlib
import html
import json
import os
import re
import subprocess
import sys
import time
import urllib.error
import urllib.request
import xml.etree.ElementTree as ElementTree

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
CACHE = os.path.join(ROOT, 'build', 'copy-words')
LOCK = os.path.join(HERE, 'sources.lock')
STRINGS = os.path.join(HERE, 'strings.tsv')
ASSET = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'copy-words.txt')
AOSP = 'https://android.googlesource.com/'
GITHUB = 'https://github.com/'

SOURCES = [
    ('core', 'aosp', 'platform/frameworks/base', 'refs/heads/main', 'core/res/res'),
    ('core-12', 'aosp', 'platform/frameworks/base', 'refs/tags/android-12.0.0_r1', 'core/res/res'),
    ('systemui', 'aosp', 'platform/frameworks/base', 'refs/heads/main', 'packages/SystemUI/res'),
    ('chrome', 'chromium', 'chromium/chromium', 'HEAD', 'chrome/browser/ui/android/strings/android_chrome_strings.grd'),
    ('browser-ui', 'chromium', 'chromium/chromium', 'HEAD', 'components/browser_ui/strings/android/browser_ui_strings.grd'),
    ('ui', 'chromium', 'chromium/chromium', 'HEAD', 'ui/android/java/strings/android_ui_strings.grd'),
    ('signal', 'android', 'signalapp/Signal-Android', 'HEAD', 'app/src/main/res'),
    ('fenix', 'android', 'mozilla-firefox/firefox', 'HEAD', 'mobile/android/fenix/app/src/main/res'),
    ('contextmenu', 'android', 'mozilla-firefox/firefox', 'HEAD', 'mobile/android/android-components/components/feature/contextmenu/src/main/res'),
    ('newpipe', 'android', 'TeamNewPipe/NewPipe', 'HEAD', 'app/src/main/res'),
]

LABELS = {
    'copy', 'copyUrl',
    'IDS_CONTEXTMENU_COPY', 'IDS_SHARING_COPY', 'IDS_SHARING_COPY_URL', 'IDS_SHARING_COPY_TEXT', 'IDS_COPY_LINK',
    'IDS_MENU_COPY_LINK', 'IDS_TOOLBAR_COPY_LINK', 'IDS_BOOKMARK_ITEM_COPY_LINK',
    'signal:conversation_selection__menu_copy', 'signal:GroupLinkBottomSheet_copy', 'signal:StoryGroupReplyItem__copy',
    'signal:SharedContactDetailsScreen__copy', 'signal:StickerManagement_menu_copy_pack',
    'signal:CreateCallLinkBottomSheetDialogFragment__copy_link', 'contextmenu:mozac_feature_contextmenu_copy_link',
}
CLIPBOARD_LABELS = {
    'signal:verify_display_fragment_context_menu__copy_to_clipboard', 'signal:MessageBackupsKeyRecordScreen__copy_to_clipboard',
    'fenix:share_copy_link_to_clipboard',
}
TOASTS = {
    'copied', 'text_copied', 'clipboard_overlay_text_copied', 'clipboard_text_copied', 'clipboard_image_copied',
    'clipboard_content_copied',
    'IDS_LINK_COPIED', 'IDS_IMAGE_COPIED', 'IDS_COPIED',
    'signal:StickerManagement_copied', 'signal:GroupLinkBottomSheet_copied_to_clipboard',
    'signal:BackupDialog_copied_to_clipboard', 'signal:StoryGroupReplyFragment__copied_to_clipboard',
    'signal:CreateCallLinkBottomSheetDialogFragment__copied_to_clipboard', 'signal:SharedContactDetailsScreen__copied',
    'signal:PaymentsAddMoneyFragment__copied_to_clipboard',
    'fenix:toast_copy_link_to_clipboard', 'fenix:browser_toolbar_url_copied_to_clipboard_snackbar',
    'contextmenu:mozac_feature_contextmenu_snackbar_link_copied', 'contextmenu:mozac_feature_contextmenu_snackbar_link_text_copied',
    'newpipe:msg_copied',
}
STEMS = {'copy', 'IDS_CONTEXTMENU_COPY', 'IDS_SHARING_COPY', 'signal:conversation_selection__menu_copy'}
FAILURES = {'failed_to_copy_to_clipboard', 'IDS_COPY_TO_CLIPBOARD_FAILURE_MESSAGE', 'newpipe:msg_failed_to_copy'}
RELATED = re.compile(r'cop(y|ie)|clipboard|paste|clone|duplicat', re.I)
LANGUAGES = {'in': 'id', 'iw': 'he', 'tl': 'fil', 'no': 'nb', 'ji': 'yi'}
NOT_LANGUAGES = {'car', 'tv'}
PSEUDO = {'XA', 'XB', 'XC'}
INVISIBLE = re.compile('[\u200b\u200e\u200f\u202a-\u202e\u2066-\u2069\ufeff]')
LABEL_LIMIT = 24
CLIPBOARD_LIMIT = 48
MIN_LABEL = 3
MIN_TOAST = 4


def digest(data):
    return hashlib.sha256(data).hexdigest()


def read(path):
    with open(path, 'rb') as file:
        return file.read()


def relative(path):
    return os.path.relpath(path, ROOT)


def fetch(url):
    for attempt in range(8):
        try:
            with urllib.request.urlopen(url, timeout=90) as response:
                return response.read()
        except urllib.error.HTTPError as error:
            if error.code == 404:
                return None
            if attempt == 7:
                raise
        except OSError:
            if attempt == 7:
                raise
        time.sleep(2 ** attempt)


def head(host, repo, ref):
    out = subprocess.run(['git', 'ls-remote', host + repo, ref, ref + '^{}'], capture_output=True, text=True, check=True)
    refs = dict(reversed(line.split('\t')) for line in out.stdout.strip().split('\n'))
    return refs.get(ref + '^{}', refs[ref])


def cached(name, commit, path, url, decode=False):
    file = os.path.join(CACHE, '%s-%s' % (name, commit[:12]), path.replace('/', '_'))
    if os.path.exists(file):
        data = read(file)
        return None if data == b'404' else data
    data = fetch(url)
    if data is not None and decode:
        data = base64.b64decode(data)
    os.makedirs(os.path.dirname(file), exist_ok=True)
    with open(file, 'wb') as out:
        out.write(b'404' if data is None else data)
    return data


def language(code):
    parts = code.replace('_', '-').split('-')
    parts[0] = LANGUAGES.get(parts[0], parts[0])
    return '-'.join(parts)


def aosp_language(directory):
    match = re.fullmatch(r'values-(?:b\+([a-z]{2,3})\+([A-Z][a-z]{3})|([a-z]{2,3})(?:-r([A-Z]{2}))?)', directory)
    if not match or match.group(3) in NOT_LANGUAGES or match.group(4) in PSEUDO:
        return None
    return language('%s-%s' % match.group(1, 2) if match.group(1) else '-'.join(filter(None, match.group(3, 4))))


def aosp_files(name, repo, commit, base):
    listing = cached(name, commit, base + '/', '%s%s/+/%s/%s/?format=JSON' % (AOSP, repo, commit, base))
    entries = json.loads(listing.decode()[4:])['entries']
    directories = ['values'] + sorted(entry['name'] for entry in entries if aosp_language(entry['name']))
    paths = ['%s/%s/strings.xml' % (base, directory) for directory in directories]
    urls = ['%s%s/+/%s/%s?format=TEXT' % (AOSP, repo, commit, path) for path in paths]
    with concurrent.futures.ThreadPoolExecutor(4) as pool:
        datas = list(pool.map(lambda pair: cached(name, commit, pair[0], pair[1], True), zip(paths, urls)))
    return [(path, data) for path, data in zip(paths, datas) if data is not None]


def android_files(name, repo, commit, base):
    listing = cached(name, commit, base + '/', 'https://api.github.com/repos/%s/contents/%s?ref=%s' % (repo, base, commit))
    directories = ['values'] + sorted(entry['name'] for entry in json.loads(listing.decode()) if aosp_language(entry['name']))
    paths = ['%s/%s/strings.xml' % (base, directory) for directory in directories]
    url = 'https://raw.githubusercontent.com/%s/%s/' % (repo, commit)
    with concurrent.futures.ThreadPoolExecutor(12) as pool:
        datas = list(pool.map(lambda path: cached(name, commit, path, url + path), paths))
    return [(path, data) for path, data in zip(paths, datas) if data is not None]


def chromium_files(name, repo, commit, grd):
    url = 'https://raw.githubusercontent.com/%s/%s/' % (repo, commit)
    source = cached(name, commit, grd, url + grd)
    folder = os.path.dirname(grd)
    paths = sorted(folder + '/' + path for path in re.findall(r'<file path="(translations/[^"]+\.xtb)"', source.decode()))
    with concurrent.futures.ThreadPoolExecutor(12) as pool:
        datas = list(pool.map(lambda path: cached(name, commit, path, url + path), paths))
    return [(grd, source)] + [(path, data) for path, data in zip(paths, datas) if data is not None]


def clean(text):
    return re.sub(r'\s+', ' ', INVISIBLE.sub('', text)).strip()


def android_text(element):
    text = ''.join(element.itertext()).strip()
    if len(text) > 1 and text[0] == '"' and text[-1] == '"':
        text = text[1:-1]
    return clean(re.sub(r'\\(u[0-9a-fA-F]{4}|.)', lambda m: chr(int(m.group(1)[1:], 16)) if m.group(1)[0] == 'u' and len(m.group(1)) == 5 else {'n': ' ', 't': ' '}.get(m.group(1), m.group(1)), text))


def android_strings(files, prefix=''):
    english = {}
    found = []
    for path, data in files:
        directory = path.split('/')[-2]
        code = 'en' if directory == 'values' else aosp_language(directory)
        for element in ElementTree.fromstring(data).iter('string'):
            key = prefix + element.get('name')
            text = android_text(element)
            if text and not text.startswith('@'):
                if directory == 'values':
                    english[key] = text
                found.append((code, key, text))
    return english, found


def fingerprint(text):
    value = int(hashlib.md5(text.encode()).hexdigest()[:16], 16)
    return value - (1 << 64) if value >> 63 else value


def message_id(text, meaning):
    value = fingerprint(text)
    if meaning:
        value = fingerprint(meaning) + (value << 1) + (1 if value < 0 else 0)
    return str(value & 0x7fffffffffffffff)


def chromium_strings(files):
    grd = files[0][1].decode()
    english = {}
    names = {}
    for match in re.finditer(r'<message\s((?:[^>"]|"[^"]*")*)>(.*?)</message>', grd, re.S):
        attributes = dict(re.findall(r'([\w-]+)\s*=\s*"([^"]*)"', match.group(1)))
        if attributes.get('translateable') == 'false':
            continue
        body = re.sub(r'<ex>.*?</ex>', '', match.group(2), flags=re.S)
        body = re.sub(r'<ph name="([^"]+)"\s*>.*?</ph>|<ph name="([^"]+)"\s*/>', lambda m: (m.group(1) or m.group(2)).upper(), body, flags=re.S)
        body = body.strip()
        if body.startswith("'''"):
            body = body[3:]
        if body.endswith("'''"):
            body = body[:-3]
        body = html.unescape(body)
        english[attributes['name']] = clean(body)
        names[message_id(body, attributes.get('meaning', ''))] = attributes['name']
    found = [('en', key, text) for key, text in english.items()]
    for path, data in files[1:]:
        text = data.decode()
        code = language(re.search(r'<translationbundle lang="([^"]+)"', text).group(1))
        for match in re.finditer(r'<translation id="(\d+)"[^>]*>(.*?)</translation>', text, re.S):
            key = names.get(match.group(1))
            if key:
                found.append((code, key, clean(html.unescape(re.sub(r'<ph[^>]*/>', '', match.group(2))))))
    return english, found


def weight(text):
    return sum(2 if ord(char) >= 0x2e80 else 1 for char in text)


def unspaced(char):
    code = ord(char)
    return 0x0e00 <= code < 0x0f00 or 0x1000 <= code < 0x10a0 or 0x1780 <= code < 0x1800 or 0x2e80 <= code < 0xa000 or 0xac00 <= code < 0xd7b0 or 0xf900 <= code < 0xfb00 or 0xff00 <= code < 0xffa0


def label_matches(prefix, label, limit=LABEL_LIMIT):
    if len(label) > limit or not label.startswith(prefix) or label[-1] in '….':
        return False
    if len(label) == len(prefix):
        return True
    following = label[len(prefix)]
    return not following.isalpha() or unspaced(prefix[-1]) or unspaced(following)


def labels(language, kind, texts, negatives, limit, notes):
    kept = []
    for text in sorted(texts, key=lambda text: (len(text), text)):
        if any(label_matches(prefix, text, limit) for prefix in kept):
            continue
        if weight(text) < MIN_LABEL:
            notes.append((language, kind, text, 'dropped, shorter than %d' % MIN_LABEL))
            continue
        index = bisect.bisect_left(negatives, text)
        clash = next((negative for negative in negatives[index:index + 1000] if label_matches(text, negative, limit)), None)
        if clash:
            notes.append((language, kind, text, 'dropped, starts the unrelated "%s"' % clash))
            continue
        kept.append(text)
    return kept


def overlap(part, stems):
    return max([weight(stem[i:j]) for stem in stems for i in range(len(stem)) for j in range(i + 1, len(stem) + 1) if stem[i:j] in part] or [0])


def aligned(part, text):
    start = text.find(part)
    end = start + len(part)
    before = start == 0 or not text[start - 1].isalpha() or unspaced(text[start - 1]) or unspaced(part[0])
    return before and (end == len(text) or not text[end].isalpha() or unspaced(text[end]) or unspaced(part[-1]))


def toasts(language, texts, stems, blob, failures, notes):
    uncovered = set(texts)
    kept = []
    while uncovered:
        counts = {}
        loose = set()
        for text in uncovered:
            for part in {text[i:j].strip() for i in range(len(text)) for j in range(i + 1, len(text) + 1)}:
                if weight(part) >= MIN_TOAST:
                    counts[part] = counts.get(part, 0) + 1
                    if not aligned(part, text):
                        loose.add(part)
        ranked = sorted(counts, key=lambda part: (part in failures, -counts[part], part in loose, -overlap(part, stems), part.count(' '), -weight(part), part))
        best = next((part for part in ranked if overlap(part, stems) >= MIN_LABEL and part not in blob), None)
        if best is None:
            for text in sorted(uncovered):
                notes.append((language, 't', text, 'dropped, no part of it is at least %d long, shares %d letters with "%s" and is absent from unrelated strings' % (MIN_TOAST, MIN_LABEL, '" or "'.join(sorted(stems)))))
            break
        if best in failures:
            clash = next(failure for failure in failures.split('\n') if best in failure)
            notes.append((language, 't', best, 'kept, but also matches the failure "%s"' % clash))
        kept.append(best)
        uncovered = {text for text in uncovered if best not in text}
    return kept


def derive(strings):
    english = {}
    for source_english, _ in strings:
        english.update(source_english)
    picked = {}
    stems = {}
    negatives = set()
    failures = set()
    android = {code for _, found in strings for code, key, _ in found if key == 'copy'}
    for _, found in strings:
        for code, key, text in found:
            if code not in android:
                code = code.split('-')[0]
                if code not in android:
                    continue
            lower = text.lower()
            kind = 'l' if key in LABELS else 'c' if key in CLIPBOARD_LABELS else 't' if key in TOASTS else None
            if kind and kind in 'lc' and ('.' in lower or ':' in lower):
                continue
            if kind:
                picked.setdefault((code, kind), {}).setdefault(lower.rstrip('.。!！'), set()).add(key)
                if key in STEMS:
                    stems.setdefault(code, set()).add(lower)
            elif key in FAILURES:
                failures.add(lower)
            elif ':' not in key and key in english and not RELATED.search(english[key]) and not key.startswith('clipboard_'):
                negatives.add(lower)
    short = sorted(negative for negative in negatives if len(negative) <= CLIPBOARD_LIMIT)
    blob = '\n'.join(sorted(negatives))
    failure_blob = '\n'.join(sorted(failures))
    notes = []
    entries = set()
    for (code, kind), texts in sorted(picked.items()):
        if kind in 'lc':
            found = labels(code, kind, texts, short, LABEL_LIMIT if kind == 'l' else CLIPBOARD_LIMIT, notes)
        else:
            found = toasts(code, texts, stems.get(code, set()), blob, failure_blob, notes)
        entries.update((kind, entry) for entry in found)
    result = []
    for kind, entry in sorted(entries, key=lambda item: ('ltc'.index(item[0]), len(item[1]), item[1])):
        if kind == 't':
            covered = any(other_kind == 't' and other in entry for other_kind, other in result)
        else:
            covered = any(other_kind in 'lc' and label_matches(other, entry, CLIPBOARD_LIMIT) for other_kind, other in result)
        if not covered:
            result.append((kind, entry))
    asset = ''.join(kind + entry + '\n' for kind, entry in sorted(result))
    rows = sorted('%s\t%s\t%s\t%s' % (code, kind, text, ' '.join(sorted(keys))) for (code, kind), texts in picked.items() for text, keys in texts.items())
    return asset, '\n'.join(rows) + '\n', notes


def locked():
    lock = {}
    if os.path.exists(LOCK):
        for line in read(LOCK).decode().split('\n'):
            parts = line.split()
            if parts and parts[0] == 'source':
                lock[parts[1]] = parts[3:5]
    return lock


def generate(pinned, strict):
    lock = locked()
    heads = {}
    strings = []
    entries = []
    for name, kind, repo, ref, path in SOURCES:
        host = AOSP if kind == 'aosp' else GITHUB
        fetcher = {'aosp': aosp_files, 'chromium': chromium_files, 'android': android_files}[kind]
        if pinned and name in lock:
            commit = lock[name][0]
        elif strict:
            sys.exit('%s is not in the lock; run sync without "pinned"' % name)
        else:
            if (repo, ref) not in heads:
                heads[(repo, ref)] = head(host, repo, ref)
            commit = heads[(repo, ref)]
        files = fetcher(name, repo, commit, path)
        combined = digest(''.join('%s %s\n' % (path, digest(data)) for path, data in files).encode())
        if pinned and name in lock and combined != lock[name][1]:
            sys.exit('%s no longer matches the lock; run sync without "pinned"' % name)
        strings.append(chromium_strings(files) if kind == 'chromium' else android_strings(files, '' if kind == 'aosp' else name + ':'))
        entries.append('source %s %s%s %s %s files=%d' % (name, host, repo, commit, combined, len(files)))
    asset, rows, notes = derive(strings)
    lines = entries + ['file %s %s' % (relative(path), digest(data)) for path, data in ((os.path.abspath(__file__), read(__file__)), (STRINGS, rows.encode()), (ASSET, asset.encode()))]
    return {ASSET: asset, STRINGS: rows, LOCK: '\n'.join(lines) + '\n'}, notes


def main():
    check = '--check' in sys.argv[1:]
    outputs, notes = generate(check or 'pinned' in sys.argv[1:], check)
    if check:
        stale = [relative(path) for path, text in outputs.items() if not os.path.exists(path) or read(path).decode() != text]
        if stale:
            sys.exit('%s differ from what sources.lock generates; run python3 tools/copy-words/sync.py pinned' % ', '.join(stale))
        return
    for code, kind, text, reason in notes:
        print('%s %s "%s": %s' % (code, kind, text, reason))
    for path, text in outputs.items():
        with open(path, 'w') as file:
            file.write(text)
    asset = outputs[ASSET]
    counts = [sum(1 for line in asset.split('\n') if line[:1] == kind) for kind in 'lct']
    print('%d labels, %d clipboard labels, %d toasts, %d bytes' % tuple(counts + [len(asset.encode())]))


main()
