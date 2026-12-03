import os, sys
from collections import defaultdict

FAM = {'adguard_general': 'AG', 'adguard_specific': 'AG', 'ubo_privacy': 'UBO', 'alleg': 'ALS',
       'brave_qf': 'BR', 'brave_clean': 'BR', 'clearurls': 'CU', 'neat': 'NU', 'firefox': 'FF'}
facts, rules_path = sys.argv[1], sys.argv[2]
everything = len(sys.argv) > 3 and sys.argv[3] == 'all'

rules = {}
for line in open(rules_path):
    parts = line.split()
    if parts:
        rules[parts[0]] = set(parts[1:])

rejected = set()
for line in open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'rejected.txt')):
    parts = line.split()
    if len(parts) >= 2 and not line.startswith('#'):
        rejected.add((parts[0], parts[1]))

def suffixes(host):
    while host:
        yield host
        host = host.partition('.')[2]

def owners(host):
    found = [h for h in suffixes(host) if h in rules]
    if host in bare:
        found += [h for h in rules for s in suffixes(host) if h.startswith(s + '.')]
    return found

def has(params, name):
    return name in params or any(p.endswith('*') and name.startswith(p[:-1]) for p in params)

seen = defaultdict(lambda: defaultdict(set))
whole = set()
bare = set()
for line in open(facts):
    source, host, name, scope = line.rstrip('\n').split('\t')
    if '*' in host:
        continue
    if host.endswith('.tld'):
        host = host[:-4]
        bare.add(host)
    seen[host][name].add(FAM[source])
    if not scope:
        whole.add((host, name))

rows = []
for host, params in seen.items():
    owned = owners(host)
    for name, families in params.items():
        if has(rules['*'], name) or any(has(rules[h], name) for h in owned):
            continue
        if any((h, name) in rejected for h in list(suffixes(host)) + host.split('.')):
            continue
        need = 2 if owned or everything else 3
        if len(families) >= need:
            scoped = '' if (host, name) in whole else ' path-scoped'
            rows.append((not owned, -len(families), host, name, ','.join(sorted(families)) + scoped))

for new, _, host, name, families in sorted(rows):
    print('new ' if new else 'have', host, name, families)
