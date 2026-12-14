---
name: update-rules
description: Refresh Bugged's link cleaning rules from the maintained tracker lists. Use when asked to sync, update, research or extend tracking parameters or redirect wrappers, when a release build says the rules are stale, or when a link comes out dirty or broken.
---

Goal: `rules.txt` holds everything the trusted lists strip, with their scope and exceptions, `redirects.txt` holds every redirect they unwrap, and every case passes. The lists decide; our own judgment lives only in `tools/rules/local.txt`. A false positive breaks someone's link, which is worse than a missed tracker.

## Files

| File | Role |
|---|---|
| `tools/rules/sources.txt` | The trusted lists: `id parser repo path`, or `id parser url` |
| `tools/rules/local.txt` | Our own rules, exceptions and redirects, in adblock syntax |
| `tools/rules/convert.py` | Turns each list format into rules |
| `tools/rules/sync.py` | Fetches, pins, builds and reports |
| `tools/rules/sources.lock` | Generated: sync date, each source's commit and hash, hashes of the inputs and assets |
| `tools/rules/origins.tsv` | Generated: `host, condition, parameter, sources` for every rule, with `redirect steps` in the parameter column for a redirect; search it with `rg` to see why a parameter is stripped or kept or a link unwrapped |
| `app/src/main/assets/rules.txt`, `redirects.txt` | Generated; never edit |

## Steps

1. `python3 tools/rules/sync.py` fetches the latest lists, rebuilds the assets and prints the rules added and removed since the last sync.
2. When it stops on a rule it can't convert, extend `convert.py`, and `Cleaner` if the format needs a new token or redirect step, until the rule is expressed. A rule is skipped only when it can never apply to a link: background requests, third-party requests, requests from another site, one app. When it stops because a source lost a fifth of its rules, check the source's format before passing `force`.
3. `./gradlew testDebugUnitTest 2>&1 | tee /tmp/gradle-test.log | tail -40`. `CleanerTest` runs every `dirty clean` pair of `app/src/test/resources/cases.txt` and is the verdict on behavior. For each failing case find the rule in `origins.tsv`:
   - The lists now clean more or less of a link that still works: update the case.
   - The link breaks: add an exception to `local.txt`, with the reason and a link to the report above it, and keep the case.
4. After editing `local.txt` or the tools, run `python3 tools/rules/sync.py pinned`: it rebuilds from the commits in the lock without fetching. The build fails while an input or asset differs from the lock, and a release build fails when the sync is older than 7 days.
5. Add a case for every new own rule, exception and redirect; a redirect also gets a case that must stay unchanged. Report what changed for users, which cases changed, and any source that died or moved.

## Sources

Trusted outright, because each has a team or an active report channel and reaches millions: AdGuard (general, specific and allowlist), uBlock Origin privacy (parameters, `urlskip` and `uritransform`), Brave (query filter, clean URLs and debounce), Firefox, and DandelionSprout's Actually Legitimate URL Shortener Tool (reports: `https://github.com/DandelionSprout/adfilt/discussions/163`). ClearURLs and Neat URL are left out: ClearURLs strips functional parameters and leaves breakage unfixed, Neat URL has few users.

Before adding a source, check its users, its commits in the last 90 days and how fast breakage reports close. The generated rules derive from GPL lists; how they are licensed and credited is vadiole's call.

## How lists merge

- Every strip rule of every list applies, with the list's own scope: host, path or URL pattern, and the hosts the rule excludes.
- An exception (`@@`) from any list keeps the parameter for all lists, as it does in a browser running them together.
- List rules match names case-sensitively, as the lists do (`MID` is not `mid`). Regex rules with `/i` and Firefox ignore case.
- `google.*` means the name followed by a public suffix. The cleaner has no suffix list: it takes one label, or two when the first is `co`, `com`, `net`, `org`, `gov`, `edu`, `ac`, `ne`, `or`, `go`, `gob`, `nom` or `mil`.

## local.txt

Adblock syntax, one rule per line: `||host^$removeparam=name`, `||site.*^$removeparam=/^prefix_/`, `$removeparam=name` for every host, `@@||host^$removeparam=name` to keep a parameter. A line starting with `!` is the reason for the exception below it.

- An own strip rule needs a confirmed tracking or share meaning on that site and a case. Drop it once a list covers the same parameter on the same host.
- Vendor docs justify a click ID the lists don't carry yet: Simo Ahava's click identifier table (`https://www.simoahava.com/analytics/common-mistakes-click-identifiers/`) and each ad platform's conversion API docs.
- **Rotating share tag**: `||instagram.com^$removeparam=:tag4` strips any parameter whose name is four letters and whose value is 14 to 20 base64 characters that decode to printable ASCII, plus optional `=` padding (`cTQ2bXJja2o2OGpd` is `q46mrckj68j]`). Instagram is the only such site (https://github.com/AdguardTeam/AdguardFilters/issues/244642); its real four-letter parameters (`next`, `type`, `code`, `page`) have unchanged cases.
- **Strict site**: `||host/path$removeparam=~name` strips every parameter on those links except the named ones, one line per kept name; a bare `$removeparam` keeps none. Only for links whose content is in the path or in a few known parameters, where a new parameter is far more likely a tracker than a feature: Spotify content links and YouTube Music `/watch`, `/playlist`, `/channel/` and `/browse/`. Scope it to those paths, never the whole host, and give every kept name a case and every other page of the site a case that stays unchanged.

## rules.txt format

One line per key, sorted, `*` first: `key token token ...`. A key is a host (matches its subdomains), `name.*`, or `*` for every host.

| Token | Meaning |
|---|---|
| `name`, `name*` | Strip the parameter with this exact name, or a longer name with this prefix |
| `^name`, `^name*` | The same, ignoring case |
| `~regex` | Strip when the regex finds a match in the raw `name=value` |
| `!` | Strip every parameter |
| `-` before any of these | Keep instead: a kept parameter is never stripped |
| `:tag4` | The rotating share tag |
| `@/prefix`, `@~regex`, `@-host,host` | Start a section: the tokens after it apply only when the path and query start with the prefix, the regex finds a match in the URL, and the host is under none of the listed keys. Consecutive `@` tokens combine |

Regexes run on Android's ICU engine, not the JVM's: `convert.portable` allows only constructs both accept, and `CleanerTest.everyRegexCompiles` checks the JVM side. So a crafted link can't stall the cleaner, URL regexes see only the first 4096 characters of a link, and a `name=value` longer than that, or any in a link with more than 512 parameters, is never stripped by a regex and is kept when a keep regex exists.

## Redirects

A redirect rule turns a link into the link it leads to, without the network: uBlock Origin's `urlskip` and `uritransform` rules, Brave's `debounce.json`, and our own `urlskip` rules in `local.txt` (`||host/path?$urlskip=?name`). Base64 payloads are decoded; a short link that needs a network lookup is out of scope.

`redirects.txt` has one rule per line, sorted by key: `key ! @condition ... step step ...`, where `!` marks an own rule. Own rules are tried first, then the lists' rules in the order of `sources.txt` and of each list. Keys and `@` conditions are those of `rules.txt`. The steps run in order on a current string that starts as the link; the first rule whose steps all succeed and end in an `http(s)` link with a dotted host wins, and the result is cleaned again.

| Step | Meaning |
|---|---|
| `?name` | The decoded value of the query parameter |
| `&1` | The decoded name of the parameter at this position |
| `#` | The fragment |
| `:path` | The path of the link |
| `~regex` | The capture groups of the first match, joined |
| `=text` | The text, with `$1`…`$9` replaced by the last regex's groups |
| `-base64`, `-uri` | Decode as base64 (either alphabet) or as percent-encoding |
| `+https` | Replace the scheme, or add it |
| `\|https`, `\|http` | Add the scheme; fail when there is one |
| `:cross` | Fail when the result is on the same site as the link (Brave never debounces within a site) |
| `%regex%text` | Replace the first match in the link's path, query and fragment with the text |

- A list's regex step fails on a string longer than 4096 characters; own regexes have no limit, so anchor them (`^[^?#]*…`) and keep them linear.
- A result decoded from base64 gets every character a link can't carry raw (quotes, spaces, `<`, `>`) percent-encoded.
- An order in `local.txt` is a priority: `awin1.com` tries `ued` before `p`.
- `local.txt`: write the path up to its `?` so `/url?` doesn't match `/urls`; for a `host.*` key use a regex pattern anchored to the path with `to=host.*`, because `||host.*/path` matches the path anywhere in the link. Every own redirect gets a case that unwraps and a case that must stay unchanged.
