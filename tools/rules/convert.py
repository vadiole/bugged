import json
import re

TYPES = {
    'doc', 'document', 'popup', 'all', 'xhr', 'xmlhttprequest', 'script', 'image', 'media', 'font', 'stylesheet',
    'css', 'subdocument', 'frame', 'ping', 'websocket', 'other', 'object',
}
PAGE = {'doc', 'document', 'popup', 'all'}
FLAGS = {'match-case', 'important', '1p', 'first-party', '~third-party', '~3p'}
THIRD = {'3p', 'third-party', '~1p', '~first-party'}
SIGILS = '~!-@:^'
ROTATING = ':tag4'
ESCAPES = set('dDwWsSbBntrfv')
SEPARATOR = r'(?:[^\w\-.%]|$)'
ANYWHERE = r'^[a-z][a-z0-9+.\-]*://(?:[^/?#]*\.)?'
HOST = re.compile(r'[a-z0-9_\-]+(?:\.[a-z0-9_\-]+)*\.?', re.I)
NAME = r'(?:[\w\-%]|\\[.\-_$\[\]])+'
STRIP = '(removeparam|queryprune)'
REDIRECT = '(urlskip|uritransform|urltransform)'
OPTION = r'~?[a-z0-9\-]+(=|,|$)'
DEBOUNCE = {'include', 'exclude', 'action', 'param', 'prepend_scheme', 'pref', 'redirect_url_template'}


class Unsupported(Exception):
    pass


class Skipped(Exception):
    pass


def quote(text):
    return re.escape(text).replace('\\ ', '\\x20').replace(' ', '\\x20')


def compiled(regex):
    return re.compile(regex.replace('(?>', '(?:'))


def portable(body):
    out = []
    depth = 0
    at = 0
    while at < len(body):
        char = body[at]
        if char == '\\':
            if at + 1 >= len(body):
                raise Unsupported('regex ends with a backslash')
            after = body[at + 1]
            if after.isalnum() and after not in ESCAPES:
                raise Unsupported('regex escape \\' + after)
            out.append(char + after)
            at += 2
            continue
        if depth:
            if char == '[':
                out.append('\\[')
            elif char == ']':
                depth = 0
                out.append(char)
            elif char == '&' and body[at + 1:at + 2] == '&':
                raise Unsupported('regex class intersection')
            else:
                out.append(char)
        elif char == '[':
            depth = 1
            out.append(char)
            if body[at + 1:at + 2] == '^':
                out.append('^')
                at += 1
            if body[at + 1:at + 2] == ']':
                out.append('\\]')
                at += 1
        elif char == '{':
            if not re.match(r'\{\d+(,\d*)?\}', body[at:]):
                raise Unsupported('regex brace')
            out.append(char)
        elif char == '(' and body[at + 1:at + 2] == '?' and body[at + 2:at + 3] not in (':', '=', '!', 'i', '>'):
            raise Unsupported('regex group ' + body[at:at + 4])
        elif char == ' ':
            out.append('\\x20')
        else:
            out.append(char)
        at += 1
    text = ''.join(out)
    try:
        compiled(text)
    except re.error as error:
        raise Unsupported('regex does not compile: %s' % error)
    return text


def unescape(name):
    return re.sub(r'\\(.)', r'\1', name)


def plain(raw, loose):
    def decode(match):
        char = chr(int(match.group(1), 16))
        return char if '!' <= char <= '~' and char not in '"\'<>`\\' else match.group(0)
    name = re.sub(r'%([0-9A-Fa-f]{2})', decode, raw)
    if not name:
        raise Unsupported('empty parameter name')
    if '=' in name:
        return '~' + ('(?i)' if loose else '') + '^' + quote(name) + '$'
    if name[0] in SIGILS or '*' in name or ' ' in name:
        return '~' + ('(?i)' if loose else '') + '^' + quote(name) + '(?:=|$)'
    return '^' + name.lower() if loose else name


def prefix(name, loose):
    if name[0] in SIGILS or '*' in name or ' ' in name:
        return ['~' + ('(?i)' if loose else '') + '^' + quote(name)]
    name = '^' + name.lower() if loose else name
    return [name + '*'] if name[-1] in '_-.' else [name + '*', name]


def matchers(value, loose):
    if value == '':
        return ['!']
    if value == ROTATING:
        return [value]
    close = value.rfind('/')
    if not value.startswith('/') or close == 0:
        return [plain(value, loose)]
    body, flags = value[1:close], value[close + 1:]
    if flags not in ('', 'i'):
        raise Unsupported('regex flags ' + value)
    loose = loose or flags == 'i'
    body = body.replace('\\,', ',').replace('\\\\$', '\\$')
    body = re.sub(r'^\^\\\?\?', '^', body)
    tail = r'(?:\.\*\$?)?'
    found = re.fullmatch(r'\^(%s)=%s' % (NAME, tail), body)
    if found:
        return [plain(unescape(found.group(1)), loose)]
    found = re.fullmatch(r'\^\((?:\?:)?(%s(?:\|%s)*)\)=%s' % (NAME, NAME, tail), body)
    if found:
        return [plain(unescape(name), loose) for name in found.group(1).split('|')]
    found = re.fullmatch(r'\^(%s)%s' % (NAME, tail), body)
    if found and '%' not in found.group(1):
        return prefix(unescape(found.group(1)), loose)
    found = re.fullmatch(r'\^\((?:\?:)?(%s(?:\|%s)*)\)%s' % (NAME, NAME, tail), body)
    if found and '%' not in found.group(1):
        return [token for name in found.group(1).split('|') for token in prefix(unescape(name), loose)]
    return ['~' + ('(?i)' if flags else '') + portable(body)]


def pattern_regex(pattern, exact):
    out = []
    at = 0
    if pattern.startswith('||'):
        out.append(ANYWHERE)
        at = 2
    elif pattern.startswith('|'):
        out.append('^')
        at = 1
    end = ''
    if pattern.endswith('|') and len(pattern) > at:
        pattern = pattern[:-1]
        end = '$'
    body = pattern[at:].strip('*') if not end else pattern[at:].lstrip('*')
    for char in body:
        if char == '*':
            out.append('.*')
        elif char == '^':
            out.append(SEPARATOR)
        else:
            out.append(quote(char))
    return ('' if exact else '(?i)') + ''.join(out) + end


def scope(pattern, exact):
    if pattern in ('', '*', '|http*', '|https://', '|http://', '||'):
        return None, ''
    if len(pattern) > 1 and pattern.startswith('/') and pattern.endswith('/'):
        return None, '~' + ('' if exact else '(?i)') + portable(pattern[1:-1].replace('\\,', ','))
    regex = '~' + pattern_regex(pattern, exact)
    if not pattern.startswith('||'):
        return None, regex
    found = HOST.match(pattern, 2)
    if not found:
        return None, regex
    host = found.group(0).lower()
    rest = pattern[found.end():]
    if host.endswith('.'):
        if rest.startswith('*') and rest[1:2] in ('', '^', '/', '?'):
            return host + '*', '' if rest in ('*', '*^', '*/', '*^*', '*/*', '*^|') else regex
        return None, regex
    if rest in ('', '^', '^*', '*', '/', '/*', '^|', '^/', '^/*'):
        return host, ''
    if rest[0] == '/' and not re.search(r'[*^|]', rest) and ' ' not in rest and not exact:
        return host, '/' + rest[1:].lower()
    if rest[0] in '/^?:':
        return host, regex
    return None, regex


def covers(wide, narrow):
    if wide == narrow or narrow.endswith('.' + wide):
        return True
    if wide.endswith('.*'):
        stem = wide[:-2]
        base = narrow[:-2] if narrow.endswith('.*') else narrow
        return base == stem or base.endswith('.' + stem) or base.startswith(stem + '.') or ('.' + stem + '.') in base
    return False


def hosts(value):
    include, exclude = [], []
    for item in value.split('|'):
        item = item.strip().lower()
        if not item:
            continue
        negative = item.startswith('~')
        host = item[1:] if negative else item
        if not re.fullmatch(r'[a-z0-9_\-]+(\.[a-z0-9_\-]+)*(\.\*)?', host):
            raise Unsupported('host ' + item)
        (exclude if negative else include).append(host)
    return include, exclude


def split_rule(line, wanted=STRIP):
    for found in re.finditer(r'\$', line):
        options = line[found.end():]
        if re.match(r'~?[a-z0-9\-]+(=|,|$)', options) and re.search(r'(^|,)%s(=|,|$)' % wanted, options):
            return line[:found.start()], options
    return None


def split_options(text):
    value = None
    found = re.search(r'(?:^|,)(?:removeparam|queryprune)=(~?)/', text)
    if found:
        start = found.end() - 1
        close = -1
        for at in range(len(text) - 1, start, -1):
            if text[at] == '/' and text[at - 1] != '\\' and re.match(r'[a-z]*(,|$)', text[at + 1:]):
                close = at
                break
        if close >= 0:
            flags = re.match(r'[a-z]*', text[close + 1:]).group(0)
            value = found.group(1) + text[start:close + 1] + flags
            text = text[:found.start()] + text[close + 1 + len(flags):]
    options = [option for option in text.split(',') if option]
    if value is None:
        for option in options:
            name, _, argument = option.partition('=')
            if name in ('removeparam', 'queryprune'):
                value = argument
        options = [option for option in options if option.partition('=')[0] not in ('removeparam', 'queryprune')]
    return value, options


def targets(pattern, options):
    positive, negative = set(), set()
    include, exclude, deny = [], [], []
    exact = False
    for option in options:
        name, _, argument = option.partition('=')
        if name in ('domain', 'from', 'to'):
            added, removed = hosts(argument)
            if include and added:
                raise Unsupported('two host lists')
            include += added
            exclude += removed
        elif name == 'denyallow':
            deny += hosts(argument)[0]
        elif name == 'app':
            raise Skipped('one app only')
        elif name in THIRD:
            raise Skipped('third-party requests only')
        elif name == 'match-case':
            exact = True
        elif name in FLAGS:
            pass
        elif name in TYPES:
            positive.add(name)
        elif name.startswith('~') and name[1:] in TYPES:
            negative.add(name[1:])
        else:
            raise Unsupported('option ' + option)
    if positive and not positive & PAGE or negative & {'doc', 'document'}:
        raise Skipped('background requests only')
    host, condition = scope(pattern, exact)
    if host is None:
        return include or ['*'], condition, exclude + deny
    if include and not any(covers(item, host) or covers(host, item) for item in include):
        raise Skipped('requests from another site only')
    if any(covers(item, host) for item in exclude):
        raise Skipped('requests from another site only')
    narrow = [item for item in include if covers(host, item) and item != host]
    keys = narrow if narrow and not any(covers(item, host) for item in include) else [host]
    return keys, condition, [item for item in exclude + deny if covers(host, item)]


def without(condition, excluded):
    if not excluded:
        return condition
    return (condition + ' ' if condition else '') + '-' + ','.join(sorted(set(excluded)))


def adblock_rule(line, loose=False):
    keep = line.startswith('@@')
    parts = split_rule(line[2:] if keep else line)
    if parts is None:
        raise Unsupported('no options')
    pattern, text = parts
    value, options = split_options(text)
    if value is None:
        raise Unsupported('no removeparam')
    keys, condition, excluded = targets(pattern, options)
    if value.startswith('~'):
        strip, kept = ['!'], matchers(value[1:], loose)
    else:
        strip, kept = matchers(value, loose), []
    if keep:
        if kept or excluded:
            raise Unsupported('exception with exclusions')
        return [(key, condition, True, token) for key in keys for token in strip]
    condition = without(condition, excluded)
    rules = [(key, condition, False, token) for key in keys for token in strip]
    rules += [(key, condition, True, token) for key in keys for token in kept]
    return rules


def slashes(text, start):
    found = []
    at = start
    while at < len(text):
        if text[at] == '\\':
            at += 2
            continue
        if text[at] == '/':
            found.append(at)
        at += 1
    return found


def ends(text, at):
    after = text[at + 1:]
    return after == '' or after[0] == ' ' or after[0] == ',' and re.match(OPTION, after[1:])


def capture(body):
    regex = portable(body)
    if compiled(regex).groups < 1:
        raise Unsupported('regex captures nothing')
    return '~' + regex


def step(raw):
    if raw.startswith('/'):
        token = capture(raw[1:-1])
        if compiled(token[1:]).groups != 1:
            raise Unsupported('regex with several groups')
        return token
    if raw == '#' or re.fullmatch(r'&[1-9]\d*', raw) or raw == '+https':
        return raw
    if raw[0] in '?=' and len(raw) > 1:
        return raw
    if raw in ('-base64', '-safebase64'):
        return '-base64'
    if raw == '-uricomponent':
        return '-uri'
    if raw == '-blocked':
        return ''
    raise Unsupported('redirect step ' + raw)


def skip_steps(text, at):
    steps = []
    while True:
        if text[at:at + 1] == '/':
            close = [end for end in slashes(text, at + 1) if ends(text, end)]
            if not close:
                raise Unsupported('unterminated regex')
            end = close[0] + 1
        else:
            end = at + len(re.match(r'[^ ,]*', text[at:]).group(0))
        if end == at:
            raise Unsupported('empty redirect step')
        steps.append(step(text[at:end]))
        at = end
        if text[at:at + 1] != ' ':
            break
        at += 1
    return [item for item in steps if item], at


def transform(text, at):
    if text[at:at + 1] != '/':
        raise Unsupported('transform without a regex')
    found = [end for end in slashes(text, at + 1)]
    close = [index for index, end in enumerate(found) if re.match(r'[a-z]*(,%s|$)' % OPTION, text[end + 1:])]
    if not close or close[-1] < 1:
        raise Unsupported('unterminated transform')
    middle, last = found[close[-1] - 1], found[close[-1]]
    flags = re.match(r'[a-z]*', text[last + 1:]).group(0)
    replacement = text[middle + 1:last].replace('\\/', '/')
    if flags or re.search(r'[%$\\\s]', replacement):
        raise Unsupported('transform ' + text[at:last + 1 + len(flags)])
    return ['%' + portable(text[at + 1:middle]) + '%' + replacement], last + 1


def redirect_rule(line):
    if line.startswith('@@'):
        raise Unsupported('redirect exception')
    parts = split_rule(line, REDIRECT)
    if parts is None:
        raise Unsupported('no options')
    pattern, text = parts
    found = re.search(r'(?:^|,)%s=' % REDIRECT, text)
    if not found:
        raise Unsupported('redirect without steps')
    steps, end = (skip_steps if found.group(1) == 'urlskip' else transform)(text, found.end())
    if not steps or any(' ' in item for item in steps):
        raise Unsupported('redirect steps')
    options = [option for option in (text[:found.start()] + text[end:]).split(',') if option]
    keys, condition, excluded = targets(pattern, options)
    return [(key, without(condition, excluded), None, ' '.join(steps)) for key in keys]


def adblock(text, loose=False):
    rules, skipped, errors = [], {}, []
    for line in text.split('\n'):
        line = line.strip()
        if not line or line[0] in '![' or re.search(r'#[@$?%]?#', line):
            continue
        try:
            if re.search(r'[$,]%s(=|,|$)' % REDIRECT, line):
                rules += [(rule, line) for rule in redirect_rule(line)]
            elif re.search(r'[$,]%s(=|,|$)' % STRIP, line):
                rules += [(rule, line) for rule in adblock_rule(line, loose)]
        except Skipped as reason:
            skipped[str(reason)] = skipped.get(str(reason), 0) + 1
        except Unsupported as reason:
            errors.append('%s: %s' % (reason, line))
    return rules, skipped, errors


def match_scope(pattern):
    found = re.fullmatch(r'(\*|https?)://([^/]+)(/.*)', pattern)
    if not found:
        raise Unsupported('match pattern ' + pattern)
    host, path = found.group(2).lower(), found.group(3)
    if host == '*':
        key = '*'
    elif re.fullmatch(r'(\*\.)?[a-z0-9_\-]+(\.[a-z0-9_\-]+)+', host):
        key = host[2:] if host.startswith('*.') else host
    else:
        raise Unsupported('match host ' + pattern)
    if path == '/*':
        return key, ''
    if path.endswith('*') and '*' not in path[:-1] and ' ' not in path:
        return key, '/' + path[1:-1].lower()
    return key, '~(?i)^[a-z]+://[^/?#]*' + '.*'.join(quote(part) for part in path.split('*')) + '$'


def match(text):
    rules, errors = [], []
    for entry in json.loads(text):
        origin = json.dumps(entry['include'])
        try:
            names = [plain(name, False) for name in entry['params']]
            for pattern in entry['include']:
                key, condition = match_scope(pattern)
                rules += [((key, condition, False, name), origin) for name in names]
            for pattern in entry['exclude']:
                key, condition = match_scope(pattern)
                rules += [((key, condition, True, name), pattern) for name in names]
        except Unsupported as reason:
            errors.append('%s: %s' % (reason, origin))
    return rules, {}, errors


def firefox(text):
    rules = []
    for record in json.loads(text)['data']:
        rules += [(('*', '', False, plain(name, True)), 'stripList') for name in record['stripList']]
        rules += [((host.lower(), '', True, '!'), 'allowList') for host in record['allowList']]
    return rules, {}, []


def debounce(text):
    rules, errors = [], []
    for entry in json.loads(text):
        origin = json.dumps(entry.get('include'))
        try:
            if set(entry) - DEBOUNCE or entry.get('exclude') or entry.get('pref', 'brave.de_amp.enabled') != 'brave.de_amp.enabled':
                raise Unsupported('debounce rule')
            action, param, scheme = entry['action'], entry['param'], entry.get('prepend_scheme')
            if action in ('redirect', 'base64,redirect'):
                steps = ['?' + param] + (['-base64'] if action != 'redirect' else [])
            elif action == 'regex-path':
                steps = [':path', capture(param), '-uri']
            elif action == 'regex-path-template':
                steps = [':path', capture(param), '=' + entry['redirect_url_template'], '-uri']
            else:
                raise Unsupported('debounce action ' + action)
            if scheme not in (None, 'http', 'https') or any(' ' in item for item in steps):
                raise Unsupported('debounce rule')
            steps += (['|' + scheme] if scheme else []) + [':cross']
            for pattern in entry['include']:
                key, condition = match_scope(pattern)
                rules.append(((key, condition, None, ' '.join(steps)), origin))
        except (Unsupported, KeyError) as reason:
            errors.append('%s: %s' % (reason, origin))
    return rules, {}, errors


PARSERS = {'adblock': adblock, 'match': match, 'firefox': firefox, 'debounce': debounce}
