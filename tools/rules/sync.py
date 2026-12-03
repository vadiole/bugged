import datetime
import hashlib
import os
import subprocess
import sys
import urllib.request

sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import convert

ROOT = os.path.dirname(os.path.dirname(HERE))
CACHE = os.path.join(ROOT, 'build', 'rules')
SNAPSHOTS = os.path.join(HERE, 'snapshots')
LOCK = os.path.join(HERE, 'sources.lock')
ORIGINS = os.path.join(HERE, 'origins.tsv')
RULES = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'rules.txt')
REDIRECTS = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'redirects.txt')
INPUTS = ['sources.txt', 'local.txt', 'convert.py', 'sync.py']
OWN = 'own'
DROP = 0.8


def digest(data):
    return hashlib.sha256(data).hexdigest()


def read(path):
    with open(path, 'rb') as file:
        return file.read()


def relative(path):
    return os.path.relpath(path, ROOT)


def fetch(url):
    with urllib.request.urlopen(url, timeout=60) as response:
        return response.read()


def head(repo):
    out = subprocess.run(['git', 'ls-remote', 'https://github.com/%s' % repo, 'HEAD'], capture_output=True, text=True, check=True)
    return out.stdout.split()[0]


def sources():
    found = []
    for line in read(os.path.join(HERE, 'sources.txt')).decode().split('\n'):
        parts = line.split()
        if parts and not line.startswith('#'):
            found.append((parts[0], parts[1], parts[2:]))
    return found


def locked():
    lock = {'source': {}, 'synced': None}
    if os.path.exists(LOCK):
        for line in read(LOCK).decode().split('\n'):
            parts = line.split()
            if parts and parts[0] == 'source':
                lock['source'][parts[1]] = parts[2:]
            elif parts and parts[0] == 'synced':
                lock['synced'] = parts[1]
    return lock


def load(name, location, pinned, heads):
    os.makedirs(CACHE, exist_ok=True)
    if len(location) == 2:
        repo, path = location
        if not pinned and repo not in heads:
            heads[repo] = head(repo)
        commit = pinned[0] if pinned else heads[repo]
        cached = os.path.join(CACHE, '%s-%s' % (name, commit[:12]))
        if not os.path.exists(cached):
            data = fetch('https://raw.githubusercontent.com/%s/%s/%s' % (repo, commit, path))
            with open(cached, 'wb') as file:
                file.write(data)
        data = read(cached)
    else:
        commit = '-'
        snapshot = os.path.join(SNAPSHOTS, name)
        if pinned:
            data = read(snapshot)
        else:
            data = fetch(location[0])
            os.makedirs(SNAPSHOTS, exist_ok=True)
            with open(snapshot, 'wb') as file:
                file.write(data)
    if pinned and digest(data) != pinned[1]:
        sys.exit('%s no longer matches the lock; run sync without "pinned"' % name)
    return commit, data


def covered(token, tokens):
    if token in tokens:
        return True
    if token[0] in '~!:':
        return False
    loose = '^' + token.lstrip('^').lower()
    if loose in tokens:
        return True
    for name in (token, loose):
        for end in range(len(name) - 1, 0, -1):
            if name[:end] + '*' in tokens:
                return True
    return False


def emit(origins):
    keys = {}
    for key, condition, keep, token in origins:
        if keep is None:
            continue
        assert ' ' not in token and ' ' not in key and '\n' not in key + condition + token, (key, condition, token)
        section = keys.setdefault(key, {}).setdefault(condition, (set(), set()))
        section[1 if keep else 0].add(token)
    everywhere = keys.get('*', {}).get('', (set(), set()))[0]
    lines = []
    for key in sorted(keys):
        sections = keys[key]
        here = set() if key == '*' else sections.get('', (set(), set()))[0]
        parts = []
        for condition in sorted(sections):
            strip, keep = sections[condition]
            if key != '*' or condition:
                strip = {token for token in strip if not covered(token, everywhere)}
            if condition:
                strip = {token for token in strip if not covered(token, here)}
            tokens = sorted(strip) + sorted('-' + token for token in keep)
            if tokens:
                parts += ['@' + header for header in condition.split(' ') if header] + tokens
        if parts:
            lines.append(key + ' ' + ' '.join(parts))
    return '\n'.join(lines) + '\n'


def redirects(origins, order):
    lines = []
    for rule, names in origins.items():
        key, condition, keep, steps = rule
        if keep is None:
            assert '\n' not in key + condition + steps and ' ' not in key, (key, condition, steps)
            headers = ['!'] * (OWN in names) + ['@' + header for header in condition.split(' ') if header]
            lines.append((key, OWN not in names, order.get(rule, len(lines)), ' '.join([key] + headers + [steps])))
    return '\n'.join(line[3] for line in sorted(lines)) + '\n'


def table(origins):
    rows = []
    for (key, condition, keep, token), names in origins.items():
        shown = 'redirect ' + token if keep is None else ('-' if keep else '') + token
        rows.append('\t'.join([key, condition, shown, ' '.join(sorted(names))]))
    return '\n'.join(sorted(rows)) + '\n'


def report(before, after):
    old = {line.rsplit('\t', 1)[0] for line in before.split('\n') if line}
    new = {line.rsplit('\t', 1)[0] for line in after.split('\n') if line}
    for title, rows in (('added', sorted(new - old)), ('removed', sorted(old - new))):
        print('%s: %d' % (title, len(rows)))
        for row in rows[:40]:
            print('  ' + row.replace('\t', ' '))
        if len(rows) > 40:
            print('  ...')


def main():
    pinned = 'pinned' in sys.argv[1:]
    force = 'force' in sys.argv[1:]
    lock = locked()
    origins = {}
    entries = []
    failures = []
    heads = {}
    order = {}

    def take(name, parser, data):
        rules, skipped, errors = convert.PARSERS[parser](data.decode('utf-8', 'replace'))
        failures.extend('%s: %s' % (name, error) for error in errors)
        for rule, _ in rules:
            origins.setdefault(rule, set()).add(name)
            if name == OWN:
                order.setdefault(rule, len(order))
        return len(rules), skipped

    for name, parser, location in sources():
        before = lock['source'].get(name)
        if pinned and not before:
            sys.exit('%s is not in the lock; run sync without "pinned"' % name)
        commit, data = load(name, location, before if pinned else None, heads)
        count, skipped = take(name, parser, data)
        was = int(before[2].split('=')[1]) if before else 0
        if count < was * DROP and not force:
            failures.append('%s: %d rules, %d before; the format may have changed ("force" accepts it)' % (name, count, was))
        entries.append('source %s %s %s rules=%d skipped=%d' % (name, commit, digest(data), count, sum(skipped.values())))
        for reason, number in sorted(skipped.items()):
            print('%s: skipped %d, %s' % (name, number, reason))
    take(OWN, 'adblock', read(os.path.join(HERE, 'local.txt')))
    if failures:
        print('\n'.join(failures))
        sys.exit('%d rules could not be converted; nothing was written' % len(failures))

    rules = emit(origins)
    after = table(origins)
    report(read(ORIGINS).decode() if os.path.exists(ORIGINS) else '', after)
    for path, text in ((RULES, rules), (REDIRECTS, redirects(origins, order)), (ORIGINS, after)):
        with open(path, 'w') as file:
            file.write(text)
    synced = lock['synced'] if pinned and lock['synced'] else datetime.date.today().isoformat()
    lines = ['synced ' + synced] + entries
    lines += ['file %s %s' % (relative(path), digest(read(path))) for path in [os.path.join(HERE, name) for name in INPUTS] + [RULES, REDIRECTS]]
    with open(LOCK, 'w') as file:
        file.write('\n'.join(lines) + '\n')
    print('%d rules from %d sources, %d lines' % (len(origins), len(entries) + 1, rules.count('\n')))


main()
