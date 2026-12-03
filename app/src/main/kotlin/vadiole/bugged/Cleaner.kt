package vadiole.bugged

import java.util.Collections
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

class Cleaner(private val rules: String, private val redirects: String) {
    private class Wrapper(val path: String, val params: List<String>)

    class Cleaned(val text: String, val links: Int)

    private class Matcher {
        var all = false
        var empty = true
        val exact = HashSet<String>()
        val loose = HashSet<String>()
        val prefixes = ArrayList<String>()
        val loosePrefixes = ArrayList<String>()
        val patterns = ArrayList<Pattern>()

        fun matches(name: String, lower: String, pair: String, regex: Boolean, lenient: Boolean): Boolean {
            if (empty) return false
            if (all || name in exact || lower in loose) return true
            for (prefix in prefixes) if (name.length > prefix.length && name.startsWith(prefix)) return true
            for (prefix in loosePrefixes) if (lower.length > prefix.length && lower.startsWith(prefix)) return true
            if (!regex || pair.length > MAX_REGEX) return lenient && patterns.size > 0
            for (pattern in patterns) if (pattern.matcher(pair).find()) return true
            return false
        }
    }

    private class Section {
        val strip = Matcher()
        val keep = Matcher()
        var rotating = false
        var broken = false
        var prefix: String? = null
        var pattern: Pattern? = null
        var excluded: List<String>? = null

        fun applies(keys: ArrayList<String>, target: String, start: String): Boolean {
            if (broken) return false
            val prefix = prefix
            if (prefix != null && !target.regionMatches(0, prefix, 0, prefix.length, ignoreCase = true)) return false
            val pattern = pattern
            if (pattern != null && !pattern.matcher(start).find()) return false
            val excluded = excluded
            if (excluded != null) for (key in keys) if (key in excluded) return false
            return true
        }
    }

    private val parsed = HashMap<Int, ArrayList<Section>>()
    private val hosts = if (rules.startsWith("* ")) lineEnd(rules, 0) + 1 else 0
    private val global: ArrayList<Section> = if (hosts > 0) sections(0) else ArrayList()

    fun cleanText(text: String): String = cleanLinks(text).text

    fun cleanLinks(text: String): Cleaned {
        if ("://" !in text) return Cleaned(text, 0)
        var links = 0
        val cleaned = replaceLinks(text, html = false) { link ->
            val clean = clean(link, 0, text = true)
            if (clean != link) links++
            clean
        }
        return Cleaned(cleaned, links)
    }

    fun cleanHtml(html: String): String {
        if ("://" !in html) return html
        return replaceLinks(html, html = true, ::cleanEscaped)
    }

    fun clean(url: String): String {
        var start = 0
        var end = url.length
        while (start < end && url[start] <= ' ') start++
        while (end > start && url[end - 1] <= ' ') end--
        if (start == 0 && end == url.length) return clean(url, 0, text = false)
        val link = url.substring(start, end)
        val clean = clean(link, 0, text = false)
        return if (clean == link) url else url.substring(0, start) + clean + url.substring(end)
    }

    private fun cleanEscaped(link: String): String {
        if ('&' !in link) return clean(link, 0, text = false)
        var amp: String? = null
        var entities: ArrayList<String>? = null
        val plain = StringBuilder(link.length)
        var at = 0
        while (at < link.length) {
            val char = link[at]
            if (char.code >= HELD && char.code <= HELD_LAST) return link
            val entity = if (char == '&') entity(link, at, link.length) else -1
            if (entity < 0) {
                if (char == '&' && amp == null) amp = "&"
                plain.append(char)
                at++
                continue
            }
            val length = entity ushr LENGTH_SHIFT
            val source = link.substring(at, at + length)
            if (entity and POINT_MASK == '&'.code) {
                if (amp == null) amp = source
                plain.append('&')
            } else {
                val held = entities ?: ArrayList<String>().also { entities = it }
                if (HELD + held.size > HELD_LAST) return link
                plain.append((HELD + held.size).toChar())
                held.add(source)
            }
            at += length
        }
        val decoded = plain.toString()
        val clean = clean(decoded, 0, text = false)
        if (clean == decoded) return link
        val result = StringBuilder(clean.length + 16)
        for (char in clean) {
            val held = entities
            val index = char.code - HELD
            when {
                char == '&' -> result.append(amp ?: "&amp;")
                held != null && index >= 0 && index < held.size -> result.append(held[index])
                else -> result.append(char)
            }
        }
        return result.toString()
    }

    private fun clean(url: String, depth: Int, text: Boolean): String {
        if (!hasScheme(url)) return url
        val schemeEnd = url.indexOf("://")
        val hashAt = url.indexOf('#').let { if (it < 0) url.length else it }
        val fragment = url.substring(hashAt)
        val queryAt = url.indexOf('?').let { if (it < 0 || it > hashAt) hashAt else it }
        val base = url.substring(0, queryAt)
        val query = if (queryAt < hashAt) url.substring(queryAt + 1, hashAt) else ""
        var pathAt = schemeEnd + 3
        while (pathAt < base.length && base[pathAt] != '/' && base[pathAt] != '\\') pathAt++
        val host = host(base.substring(schemeEnd + 3, pathAt)) ?: return url
        val path = base.substring(pathAt).ifEmpty { "/" }
        val pairs = if (query.isEmpty()) Collections.emptyList() else query.splitBy('&')

        val keys = keys(host)

        if (depth < MAX_DEPTH && "/.." !in path && '\\' !in path) {
            for (wrapper in candidates(keys)) {
                if (!under(path, wrapper.path)) continue
                val rest = path.substring(wrapper.path.length)
                for (name in wrapper.params) {
                    var hit: String? = null
                    val target = when (name) {
                        QUERY -> if (hasScheme(query)) query else target(query)
                        SEGMENT -> rest.splitBy('/').firstNotNullOfOrNull { part -> target(part)?.takeIf(::hasScheme) }
                        SEGMENT_HTTPS -> bare(target(rest.substringBefore('/')))?.let { "https://$it" }
                        SEGMENT_HTTP -> bare(target(rest.substringBefore('/')))?.let { "http://$it" }
                        REST -> embedded(rest, url.substring(queryAt))
                        REST_HTTPS -> bare(rest)?.let { "https://$it" + url.substring(queryAt) }
                        else -> pairs.firstOrNull { named(it, name) }?.also { hit = it }?.substringAfter('=', "")?.let(::target)
                    }
                    if (target != null && hasHost(target)) {
                        val inherit = fragment.isNotEmpty() && '#' !in target
                        val clean = clean(if (inherit) target + fragment else target, depth + 1, text)
                        val last = if (hit == null) null else pairs[pairs.size - 1]
                        return if (text && last != null && last !== hit && fragment.isEmpty()) clean + glued(last) else clean
                    }
                }
            }
        }

        if (pairs.isEmpty() || "/http://" in path || "/https://" in path) return url
        val sections = ArrayList<Section>(global)
        for (key in keys) {
            val line = find(rules, key, hosts)
            if (line >= 0) sections.addAll(sections(line))
        }
        val state = ByteArray(sections.size)
        val target = url.substring(pathAt, hashAt)
        val start = if (url.length > MAX_REGEX) url.substring(0, MAX_REGEX) else url
        val regex = pairs.size <= MAX_PAIRS
        val result = StringBuilder(url.length).append(base)
        var kept = 0
        var removed = false
        var last = false
        val glued = text && fragment.isEmpty()
        for (index in 0 until pairs.size) {
            val pair = pairs[index]
            last = false
            if (pair.isEmpty()) continue
            val name = decode(pair.substringBefore('='))
            val lower = name.lowercase()
            var strip = false
            for (at in 0 until sections.size) {
                val section = sections[at]
                val listed = section.strip.matches(name, lower, pair, regex, false) ||
                    section.rotating && rotating(lower, pair, glued && index == pairs.size - 1)
                if (listed && applies(sections, state, at, keys, target, start)) {
                    strip = true
                    break
                }
            }
            if (strip) {
                for (at in 0 until sections.size) {
                    if (sections[at].keep.matches(name, lower, pair, regex, true) && applies(sections, state, at, keys, target, start)) {
                        strip = false
                        break
                    }
                }
            }
            if (strip) {
                removed = true
                last = true
            } else {
                result.append(if (kept++ == 0) '?' else '&').append(pair)
            }
        }
        if (!removed) return url
        result.append(fragment)
        if (glued && last) result.append(glued(pairs[pairs.size - 1]))
        return result.toString()
    }

    private fun host(authority: String): String? {
        var host = authority.substringAfterLast('@')
        if (host.startsWith("[")) return host.substringBefore(']').lowercase()
        host = decode(host.substringBefore(':')).lowercase()
        if (host.isNotEmpty() && host[host.length - 1] == '.') host = host.substring(0, host.length - 1)
        if (host.isEmpty() || host.length > MAX_HOST) return null
        for (char in host) {
            if (char.code < 0x80 && !char.isLetterOrDigit() && char != '-' && char != '.' && char != '_') return null
        }
        return host
    }

    private fun under(path: String, prefix: String): Boolean {
        if (!path.startsWith(prefix)) return false
        if (path.length == prefix.length || path[prefix.length] == '/') return true
        val last = prefix[prefix.length - 1]
        return last == '/' || last == '-'
    }

    private fun named(pair: String, name: String): Boolean {
        val raw = pair.substringBefore('=')
        return raw == name || '%' in raw && decode(raw) == name
    }

    private fun glued(pair: String): String {
        val at = gluedAt(pair)
        return if (at < 0) "" else " " + pair.substring(at)
    }

    private fun gluedAt(pair: String): Int {
        val value = pair.indexOf('=') + 1
        if (value == 0 || value >= pair.length || pair[value].code >= 0x80) return -1
        var at = value + 1
        while (at < pair.length) {
            val char = pair[at]
            if (char.code >= UNSPACED && char.isLetter()) return at
            at++
        }
        return -1
    }

    private fun bare(value: String?): String? = value?.takeIf { HOST.matcher(it).find() }

    private fun embedded(rest: String, tail: String): String? {
        var at = 0
        while (at < rest.length) {
            if (rest.startsWith("http", at, ignoreCase = true)) {
                val raw = rest.substring(at)
                if (hasScheme(raw)) return raw + tail
                val decoded = target(raw)
                if (decoded != null && hasScheme(decoded)) return decoded
            }
            val next = rest.indexOf('/', at)
            if (next < 0) break
            at = next + 1
        }
        return null
    }

    private fun applies(sections: ArrayList<Section>, state: ByteArray, at: Int, keys: ArrayList<String>, target: String, start: String): Boolean {
        if (state[at] == UNKNOWN) state[at] = if (sections[at].applies(keys, target, start)) YES else NO
        return state[at] == YES
    }

    private fun sections(line: Int): ArrayList<Section> {
        synchronized(parsed) {
            parsed[line]?.let { return it }
            val sections = ArrayList<Section>()
            var section = Section()
            var header = false
            sections.add(section)
            val end = lineEnd(rules, line)
            var at = rules.indexOf(' ', line) + 1
            while (at in 1 until end) {
                var next = rules.indexOf(' ', at)
                if (next < 0 || next > end) next = end
                val token = rules.substring(at, next)
                at = next + 1
                if (token.isEmpty()) continue
                if (token[0] == '@') {
                    if (!header) {
                        section = Section()
                        sections.add(section)
                        header = true
                    }
                    val body = if (token.length > 2) token.substring(2) else ""
                    when (if (token.length > 1) token[1] else ' ') {
                        '/' -> section.prefix = token.substring(1)
                        '-' -> section.excluded = body.splitBy(',')
                        '~' -> section.pattern = compile(body).also { section.broken = section.broken || it == null }
                        else -> section.broken = true
                    }
                    continue
                }
                header = false
                val kept = token[0] == '-'
                val body = if (kept) token.substring(1) else token
                val matcher = if (kept) section.keep else section.strip
                matcher.empty = false
                val wide = body.length > 1 && body[body.length - 1] == '*'
                when {
                    body.isEmpty() -> Unit
                    body == ALL -> matcher.all = true
                    body == ROTATING -> section.rotating = true
                    body[0] == '~' -> compile(body.substring(1))?.let(matcher.patterns::add)
                    body[0] == '^' && wide -> matcher.loosePrefixes.add(body.substring(1, body.length - 1))
                    body[0] == '^' -> matcher.loose.add(body.substring(1))
                    wide -> matcher.prefixes.add(body.substring(0, body.length - 1))
                    else -> matcher.exact.add(body)
                }
            }
            parsed[line] = sections
            return sections
        }
    }

    private fun compile(regex: String): Pattern? =
        try {
            Pattern.compile(regex)
        } catch (_: PatternSyntaxException) {
            null
        }

    private fun keys(host: String): ArrayList<String> {
        val keys = ArrayList<String>()
        suffixes(host, "", keys)
        val last = host.lastIndexOf('.')
        if (last > 0) {
            val stem = host.substring(0, last)
            suffixes(stem, ".*", keys)
            val dot = stem.lastIndexOf('.')
            if (dot > 0 && SECOND.indexOf(" " + stem.substring(dot + 1) + " ") >= 0) suffixes(stem.substring(0, dot), ".*", keys)
        }
        return keys
    }

    private fun suffixes(host: String, tail: String, keys: ArrayList<String>) {
        var at = 0
        do {
            keys.add(host.substring(at) + tail)
            at = host.indexOf('.', at) + 1
        } while (at > 0)
    }

    private fun rotating(name: String, pair: String, glued: Boolean): Boolean {
        if (name.length != 4) return false
        for (char in name) if (char < 'a' || char > 'z') return false
        val start = pair.indexOf('=') + 1
        if (start == 0) return false
        var end = if (glued) gluedAt(pair) else -1
        if (end < 0) end = pair.length
        while (end > start) {
            if (pair[end - 1] == '=') end-- else if (pair.regionMatches(end - 3, "%3D", 0, 3, ignoreCase = true)) end -= 3 else break
        }
        if (end - start < ROTATING_MIN || end - start > ROTATING_MAX) return false
        var held = 0
        var bits = 0
        for (at in start until end) {
            val char = pair[at]
            val six = when {
                char >= 'A' && char <= 'Z' -> char - 'A'
                char >= 'a' && char <= 'z' -> char - 'a' + 26
                char >= '0' && char <= '9' -> char - '0' + 52
                char == '-' -> 62
                char == '_' -> 63
                else -> return false
            }
            held = held shl 6 or six and 0xFFFF
            bits += 6
            if (bits >= 8) {
                bits -= 8
                val byte = held shr bits and 0xFF
                if (byte <= 0x20 || byte >= 0x7F) return false
            }
        }
        return held and (1 shl bits) - 1 == 0
    }

    private fun candidates(keys: ArrayList<String>): List<Wrapper> {
        var found: ArrayList<Int>? = null
        for (key in keys) {
            var line = find(redirects, key, 0)
            while (line in 0 until redirects.length && compare(redirects, line, key) == 0) {
                (found ?: ArrayList<Int>().also { found = it }).add(line)
                line = lineEnd(redirects, line) + 1
            }
        }
        val lines = found ?: return Collections.emptyList()
        Collections.sort(lines)
        return lines.mapTo(ArrayList(lines.size)) { line ->
            val parts = redirects.substring(line, lineEnd(redirects, line)).splitBy(' ')
            val slash = parts[0].indexOf('/')
            Wrapper(if (slash < 0) "/" else parts[0].substring(slash), parts.subList(1, parts.size))
        }
    }

    private fun find(table: String, key: String, from: Int): Int {
        var low = from
        var high = table.length
        while (low < high) {
            var line = (low + high) / 2
            while (line > low && table[line - 1] != '\n') line--
            if (compare(table, line, key) > 0) low = lineEnd(table, line) + 1 else high = line
        }
        return if (low < table.length && compare(table, low, key) == 0) low else -1
    }

    private fun compare(table: String, line: Int, key: String): Int {
        var index = 0
        while (true) {
            val char = if (line + index < table.length) table[line + index] else '\n'
            val end = char == ' ' || char == '/' || char == '\n'
            if (index == key.length) return if (end) 0 else -1
            if (end) return 1
            val difference = key[index] - char
            if (difference != 0) return difference
            index++
        }
    }

    private fun lineEnd(table: String, line: Int): Int = table.indexOf('\n', line).let { if (it < 0) table.length else it }

    private fun hasScheme(value: String) =
        value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true)

    private fun hasHost(value: String): Boolean {
        if (!hasScheme(value)) return false
        val at = value.indexOf("://") + 3
        return at < value.length && (value[at].isLetterOrDigit() || value[at] == '[')
    }

    private fun target(value: String): String? {
        var at = value.indexOf('%')
        while (at >= 0) {
            if (byteAt(value, at) < 0) return null
            at = value.indexOf('%', at + 1)
        }
        return decode(value)
    }

    private fun decode(value: String): String {
        if ('%' !in value) return value
        val result = StringBuilder(value.length)
        var at = 0
        while (at < value.length) {
            val lead = byteAt(value, at)
            val size = when {
                lead < 0 -> 0
                lead < 0x80 -> 1
                lead in 0xC2..0xDF -> 2
                lead in 0xE0..0xEF -> 3
                lead in 0xF0..0xF4 -> 4
                else -> 0
            }
            var point = if (size == 1) lead else lead and (0xFF shr size + 1)
            var valid = size > 0
            var index = 1
            while (valid && index < size) {
                val next = byteAt(value, at + index * 3)
                valid = next shr 6 == 2
                point = point shl 6 or (next and 0x3F)
                index++
            }
            valid = valid && when (size) {
                3 -> point >= 0x800 && (point < 0xD800 || point > 0xDFFF)
                4 -> point in 0x10000..0x10FFFF
                else -> true
            }
            if (valid && plain(point)) {
                result.appendCodePoint(point)
                at += size * 3
            } else {
                result.append(value[at])
                at++
            }
        }
        return result.toString()
    }

    private fun byteAt(value: String, at: Int): Int {
        if (at + 2 >= value.length || value[at] != '%') return -1
        val high = Character.digit(value[at + 1], 16)
        val low = Character.digit(value[at + 2], 16)
        return if (high < 0 || low < 0) -1 else high shl 4 or low
    }

    private fun plain(point: Int): Boolean {
        if (point < 0x80) {
            return point > ' '.code && point != 0x7F && point != '"'.code && point != '\''.code &&
                point != '<'.code && point != '>'.code && point != '`'.code && point != '\\'.code
        }
        val type = Character.getType(point)
        return Character.isLetterOrDigit(point) || type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt()
    }

    private fun entity(text: String, at: Int, end: Int): Int {
        if (text.startsWith("&amp;", at, ignoreCase = true)) return 5 shl LENGTH_SHIFT or '&'.code
        var next = at + 1
        if (next < end && text[next] == '#') {
            next++
            val hex = next < end && (text[next] == 'x' || text[next] == 'X')
            if (hex) next++
            val digits = next
            var point = 0
            while (next < end && point <= POINT_MASK) {
                val digit = Character.digit(text[next], if (hex) 16 else 10)
                if (digit < 0) break
                point = point * (if (hex) 16 else 10) + digit
                next++
            }
            if (next == digits || next >= end || text[next] != ';' || point > POINT_MASK) return -1
            return next + 1 - at shl LENGTH_SHIFT or point
        }
        val name = next
        while (next < end && text[next].isLetterOrDigit()) next++
        if (next == name || next >= end || text[next] != ';') return -1
        return next + 1 - at shl LENGTH_SHIFT or ' '.code
    }

    private inline fun replaceLinks(text: String, html: Boolean, transform: (String) -> String): String {
        val matcher = START.matcher(text)
        if (!matcher.find()) return text
        val result = StringBuilder(text.length)
        val run = IntArray(5)
        var at = 0
        do {
            val start = matcher.start()
            if (start >= run[LIMIT]) measure(text, matcher.end(), run)
            val end = linkEnd(text, start, matcher.end(), run, html)
            result.append(text, at, start).append(transform(text.substring(start, end)))
            at = end
        } while (matcher.find(end))
        return result.append(text, at, text.length).toString()
    }

    private fun measure(text: String, from: Int, run: IntArray) {
        var at = from
        var path = -1
        var value = -1
        scan@ while (at < text.length) {
            val char = text[at]
            if (char.code >= 0x80) {
                val point = text.codePointAt(at)
                val type = Character.getType(point)
                if (type >= Character.SPACE_SEPARATOR && type <= Character.FORMAT || type == Character.SURROGATE.toInt()) break
                at += Character.charCount(point)
                continue
            }
            when (char) {
                '<', '>', '"', '`' -> break@scan
                '/', '?', '#' -> path = at
                '=' -> value = at
                'h', 'H' -> {
                    val before = text[at - 1]
                    val nested = before == '/' || before == '=' || before == '?' || before == '&'
                    if (!nested && (text.startsWith("http://", at, ignoreCase = true) || text.startsWith("https://", at, ignoreCase = true))) break@scan
                }
                else -> if (char <= ' ' || char.code == 0x7F) break@scan
            }
            at++
        }
        run[LIMIT] = at
        run[PATH] = path
        run[VALUE] = value
    }

    private fun loose(text: String, at: Int, queryAt: Int, run: IntArray): Boolean {
        if (at < queryAt) return run[PATH] < at
        var next = run[NEXT]
        if (at < run[FROM] || at >= next) {
            next = at + 1
            while (next < run[LIMIT] && text[next] != '&' && text[next] != '=') next++
            run[FROM] = at
            run[NEXT] = next
        }
        return next >= run[LIMIT] || text[next] != '&' || run[VALUE] < next
    }

    private fun linkEnd(text: String, start: Int, from: Int, run: IntArray, html: Boolean): Int {
        val matched = run[LIMIT]
        var end = from
        var queryAt = matched
        var round = 0
        var square = 0
        var curly = 0
        var roundAt = 0
        var squareAt = 0
        var curlyAt = 0
        scan@ while (end < matched) {
            val char = text[end]
            when (char) {
                '?', '#' -> if (queryAt == matched) queryAt = end
                '|', '\\', '^' -> if (loose(text, end, queryAt, run)) break@scan
                '(' -> if (round++ == 0) roundAt = end
                '[' -> if (square++ == 0) squareAt = end
                '{' -> if (curly++ == 0) curlyAt = end
                ')' -> if (round > 0) round-- else if (loose(text, end, queryAt, run)) break@scan
                ']' -> if (square > 0) square-- else if (loose(text, end, queryAt, run)) break@scan
                '}' -> if (curly > 0) curly-- else if (loose(text, end, queryAt, run)) break@scan
                '&' -> if (html) {
                    val entity = entity(text, end, matched)
                    if (entity >= 0) {
                        val point = entity and POINT_MASK
                        if (point != '&'.code && !plain(point)) break@scan
                        end += (entity ushr LENGTH_SHIFT) - 1
                    }
                }
                else -> if (char.code >= 0x80 && isSymbol(text.codePointAt(end)) && loose(text, end, queryAt, run)) break@scan
            }
            end++
        }
        if (round > 0 && loose(text, roundAt, queryAt, run)) end = minOf(end, roundAt)
        if (square > 0 && loose(text, squareAt, queryAt, run)) end = minOf(end, squareAt)
        if (curly > 0 && loose(text, curlyAt, queryAt, run)) end = minOf(end, curlyAt)
        if (html) {
            var amp = end - 1
            while (amp > start && text[amp] != '&') amp--
            if (amp > start && amp < end - 1 && LEGACY.indexOf(" " + text.substring(amp + 1, end).lowercase() + " ") >= 0) end = amp
            if (end == matched && end < text.length && text[end] == '>' && text.startsWith("--", end - 2)) end -= 2
        }
        val underscored = start > 0 && text[start - 1] == '_'
        while (end > start) {
            val trailing = when (text[end - 1]) {
                '.', ',', ':', '!', '?', '\'', '*', '~' -> true
                ';' -> !html || !closesEntity(text, start, end - 1)
                '_' -> underscored
                else -> false
            }
            if (!trailing) break
            end--
        }
        return end
    }

    private fun closesEntity(text: String, start: Int, semicolon: Int): Boolean {
        var at = semicolon - 1
        while (at > start && (text[at].isLetterOrDigit() || text[at] == '#')) at--
        return text[at] == '&' && at < semicolon - 1
    }

    private fun isSymbol(point: Int): Boolean {
        val type = Character.getType(point)
        return type >= Character.DASH_PUNCTUATION && type <= Character.FINAL_QUOTE_PUNCTUATION
    }

    private companion object {
        const val MAX_DEPTH = 5
        const val MAX_REGEX = 4096
        const val MAX_PAIRS = 512
        const val UNKNOWN: Byte = 0
        const val YES: Byte = 1
        const val NO: Byte = 2
        const val ALL = "!"
        const val SECOND = " co com net org gov edu ac ne or go gob nom mil "
        const val ROTATING = ":tag4"
        const val ROTATING_MIN = 14
        const val ROTATING_MAX = 20
        const val MAX_HOST = 253
        const val UNSPACED = 0x0E00
        const val HELD = 0xE000
        const val HELD_LAST = 0xF8FF
        const val LIMIT = 0
        const val PATH = 1
        const val VALUE = 2
        const val FROM = 3
        const val NEXT = 4
        const val LENGTH_SHIFT = 21
        const val POINT_MASK = 0x1FFFFF
        const val LEGACY = " amp lt gt quot nbsp copy reg "
        const val QUERY = ":query"
        const val SEGMENT = ":segment"
        const val SEGMENT_HTTPS = ":segment-https"
        const val SEGMENT_HTTP = ":segment-http"
        const val REST = ":rest"
        const val REST_HTTPS = ":rest-https"
        const val IGNORE_CASE = Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
        val HOST: Pattern = Pattern.compile("^[a-z0-9-]+(\\.[a-z0-9-]+)+(:\\d+)?([/?#]|$)", IGNORE_CASE)
        val START: Pattern = Pattern.compile("https?://", IGNORE_CASE)
    }
}
