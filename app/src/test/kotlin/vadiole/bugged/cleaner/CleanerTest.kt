package vadiole.bugged

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import vadiole.bugged.cleaner.Cleaner

class CleanerTest {
    private val cleaner = Cleaner(
        rules = File("src/main/assets/rules.txt").readText(),
        redirects = File("src/main/assets/redirects.txt").readText(),
    )

    @Test
    fun cases() {
        val failures = File("src/test/resources/cases.txt").readLines()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val (dirty, expected) = line.split(' ')
                val actual = cleaner.clean(dirty)
                if (actual == expected) null else "$dirty\n  expected $expected\n  actual   $actual"
            }
        assertEquals("", failures.joinToString("\n"))
    }

    @Test
    fun linksInsideText() {
        assertEquals(
            "Look (https://example.com/a?id=1), then https://example.com/b.",
            cleaner.cleanText(
                "Look (https://example.com/a?id=1&utm_source=x), then https://example.com/b?fbclid=abc.",
            ),
        )
    }

    @Test
    fun longLinksKeepWhatRegexRulesProtect() {
        val long = "https://example.com/unsub/?id=" + "x".repeat(5000) + "&utm_source=a"
        assertEquals(long, cleaner.clean(long))
        val plain = "https://example.com/page?id=" + "x".repeat(5000)
        assertEquals(plain, cleaner.clean("$plain&fbclid=a"))
        assertEquals(plain, cleaner.clean("https://href.li/?$plain"))
    }

    @Test
    fun textWithoutLinks() {
        assertEquals("utm_source=x is not a link", cleaner.cleanText("utm_source=x is not a link"))
    }

    @Test
    fun textGluedToLink() {
        val pairs = listOf(
            "请看https://example.com/?utm_source=wechat。谢谢" to "请看https://example.com/。谢谢",
            "见（https://example.com/a?fbclid=1）好" to "见（https://example.com/a）好",
            "看https://www.instagram.com/reel/X/?zqwk=cTQ2bXJja2o2OGpd谢谢" to "看https://www.instagram.com/reel/X/ 谢谢",
            "«https://example.com/?utm_source=tg» сегодня" to "«https://example.com/» сегодня",
            "“https://example.com/?fbclid=1”" to "“https://example.com/”",
            "‘https://example.com/?fbclid=1’" to "‘https://example.com/’",
            "https://example.com/?fbclid=1… and" to "https://example.com/… and",
            "**https://example.com/?utm_source=a**" to "**https://example.com/**",
            "_https://example.com/?utm_source=a_" to "_https://example.com/_",
            "`https://example.com/?utm_source=a`" to "`https://example.com/`",
            "https://example.com/?utm_source=a\u00A0next" to "https://example.com/\u00A0next",
            "https://example.com/?utm_source=a\u3000next" to "https://example.com/\u3000next",
            "https://example.com/?utm_source=a\u200Bnext" to "https://example.com/\u200Bnext",
            "https://ru.wikipedia.org/wiki/Москва?utm_source=a" to "https://ru.wikipedia.org/wiki/Москва",
            "https://zh.wikipedia.org/wiki/中国?utm_source=a" to "https://zh.wikipedia.org/wiki/中国",
            "https://example.com/a?x=1*2*&utm_source=a" to "https://example.com/a?x=1*2*",
            "https://example.com/a_b_?utm_source=a" to "https://example.com/a_b_",
            "https://ja.wikipedia.org/wiki/佐々木?utm_source=x" to "https://ja.wikipedia.org/wiki/佐々木",
            "देखें https://example.com/?utm_source=x।" to "देखें https://example.com/।",
            "https://example.com/?utm_source=x، ثم" to "https://example.com/، ثم",
            "https://example.com/?utm_source=x\u200F next" to "https://example.com/\u200F next",
            "https://example.com/?utm_source=x\u2069" to "https://example.com/\u2069",
            "https://example.com/?utm_source=x🔥" to "https://example.com/🔥",
            "https://example.com/?utm_source=x—see" to "https://example.com/—see",
            "~~https://example.com/?utm_source=x~~" to "~~https://example.com/~~",
            "**Link: https://example.com/?utm_source=x**" to "**Link: https://example.com/**",
            "https://example.com/?fbclid=abc_ next" to "https://example.com/ next",
        )
        val failures = pairs.mapNotNull { (dirty, expected) ->
            val actual = cleaner.cleanText(dirty)
            if (actual == expected) null else "$dirty\n  expected $expected\n  actual   $actual"
        }
        assertEquals("", failures.joinToString("\n"))
    }

    @Test
    fun html() {
        val pairs = listOf(
            "&lt;https://example.com/?utm_source=a&gt;" to "&lt;https://example.com/&gt;",
            "&lt;https://example.com/page&gt;" to "&lt;https://example.com/page&gt;",
            "https://example.com/?utm_source=a&nbsp;next" to "https://example.com/&nbsp;next",
            "&quot;https://example.com/?fbclid=1&quot;" to "&quot;https://example.com/&quot;",
            "https://example.com/?fbclid=1&#39; x" to "https://example.com/&#39; x",
            "https://example.com/?fbclid=1&#x27; x" to "https://example.com/&#x27; x",
            "<a href=\"https://example.com/a?id=1&amp;utm_source=x&amp;b=2\">a</a>" to "<a href=\"https://example.com/a?id=1&amp;b=2\">a</a>",
            "<a href='https://example.com/a?utm_source=x'>a</a>" to "<a href='https://example.com/a'>a</a>",
            "<a href=\"https://example.com/a?id=1&b=2\">a</a>" to "<a href=\"https://example.com/a?id=1&b=2\">a</a>",
            "<a href=\"https://example.com/a?id=1&amp;b=2\">https://example.com/a?id=1&amp;b=2</a>." to "<a href=\"https://example.com/a?id=1&amp;b=2\">https://example.com/a?id=1&amp;b=2</a>.",
            "<p>https://example.com/?utm_source=a.</p>" to "<p>https://example.com/.</p>",
            "https://a.com/?utm_source=1&nbsp;https://b.com/?utm_source=2" to "https://a.com/&nbsp;https://b.com/",
            "&lt;https://a.com/?utm_source=x&gt;,&lt;https://b.com/?utm_source=y&gt;" to "&lt;https://a.com/&gt;,&lt;https://b.com/&gt;",
            "https://example.com/?a=1&amp;utm_source=x&amp;" to "https://example.com/?a=1",
            "https://example.com/?a=1&amp; x" to "https://example.com/?a=1&amp; x",
            "<a href=\"https://www.google.com/url?q=https://example.com/%22%3E%3Cb%3Ex&amp;sa=D\">x</a>" to "<a href=\"https://example.com/%22%3E%3Cb%3Ex\">x</a>",
            "<a href=\"https://www.bing.com/ck/a?p=1&amp;u=a1aHR0cHM6Ly9ldmlsLmV4YW1wbGUvIm9ubW91c2VvdmVyPSJhbGVydCgxKSA8Yj4\">x</a>" to "<a href=\"https://evil.example/%22onmouseover=%22alert(1)%20%3Cb%3E\">x</a>",
            "<a href='https://www.bing.com/ck/a?p=1&amp;u=a1aHR0cHM6Ly9ldmlsLmV4YW1wbGUvJ29ubW91c2VvdmVyPSdhbGVydCgxKSd4&amp;ntb=1'>x</a>" to "<a href='https://evil.example/%27onmouseover=%27alert(1)%27x'>x</a>",
        )
        val failures = pairs.mapNotNull { (dirty, expected) ->
            val actual = cleaner.cleanHtml(dirty)
            val again = cleaner.cleanHtml(actual)
            when {
                actual != expected -> "$dirty\n  expected $expected\n  actual   $actual"
                again != actual -> "$dirty\n  not idempotent $again"
                else -> null
            }
        }
        assertEquals("", failures.joinToString("\n"))
    }

    @Test
    fun assetsAreSortedForBinarySearch() {
        for (name in listOf("rules.txt", "redirects.txt")) {
            val keys = File("src/main/assets/$name").readText().trimEnd('\n').split('\n').map { it.substringBefore(' ').substringBefore('/') }
            assertEquals(keys.sorted(), keys)
            assertEquals(keys.map { it.lowercase() }, keys)
        }
    }

    @Test
    fun everyRegexCompiles() {
        val tokens = File("src/main/assets/rules.txt").readText().split(' ', '\n')
        for (token in tokens) {
            val at = token.indexOf('~')
            if (at in 0..1 && (at == 0 || token[0] == '-' || token[0] == '@')) java.util.regex.Pattern.compile(token.substring(at + 1))
        }
        for (line in File("src/main/assets/redirects.txt").readLines()) {
            for (token in line.split(' ').drop(1)) {
                when {
                    token.startsWith("@~") -> java.util.regex.Pattern.compile(token.substring(2))
                    token.startsWith("~") -> java.util.regex.Pattern.compile(token.substring(1))
                    token.startsWith("%") -> java.util.regex.Pattern.compile(token.substring(1, token.lastIndexOf('%')))
                }
            }
        }
    }

    @Test
    fun redirectSteps() {
        val custom = Cleaner(
            rules = "",
            redirects = listOf(
                "example.com @/a &1",
                "example.com @/b # -uri",
                "example.com @/c ?u -base64 ?to",
                "example.com @/d ?u :cross",
                "example.com @/e ?u :later",
                "example.com @/f ?u |https",
                "example.com @/g ~/g/(\\w+)/(\\w+) =https://\$2.example.org/\$1",
                "example.com @/h %/h/[^/]+%",
                "example.com @/i ~(",
            ).joinToString("\n", postfix = "\n"),
        )
        val pairs = listOf(
            "https://example.com/a?https%3A%2F%2Fa.org%2Fx&b=1" to "https://a.org/x",
            "https://example.com/a?b=1" to "https://example.com/a?b=1",
            "https://example.com/b#https%3A%2F%2Fa.org%2Fx%23y" to "https://a.org/x#y",
            "https://example.com/c?u=aHR0cHM6Ly9hLm9yZy8_dG89aHR0cHM6Ly9iLm9yZy8" to "https://b.org/",
            "https://example.com/d?u=https://a.org/" to "https://a.org/",
            "https://example.com/d?u=https://www.example.com/x" to "https://example.com/d?u=https://www.example.com/x",
            "https://example.com/e?u=https://a.org/" to "https://example.com/e?u=https://a.org/",
            "https://example.com/f?u=a.org/x" to "https://a.org/x",
            "https://example.com/f?u=https://a.org/x" to "https://example.com/f?u=https://a.org/x",
            "https://example.com/g/one/two" to "https://two.example.org/one",
            "https://example.com/h/drop/keep?x=1#y" to "https://example.com/keep?x=1#y",
            "https://example.com/i?u=https://a.org/" to "https://example.com/i?u=https://a.org/",
            "https://example.com/c?u=aHR0cHM6Ly9hLm9yZy8KeA" to "https://example.com/c?u=aHR0cHM6Ly9hLm9yZy8KeA",
        )
        val failures = pairs.mapNotNull { (dirty, expected) ->
            val actual = custom.clean(dirty)
            if (actual == expected) null else "$dirty\n  expected $expected\n  actual   $actual"
        }
        assertEquals("", failures.joinToString("\n"))
    }

    @Test(timeout = 5000)
    fun craftedLongLinksCleanFast() {
        val links = listOf(
            "https://www.anrdoezrs.net/links/" + "a/links/".repeat(20000),
            "https://outgoing.prod.mozaws.net/v1/" + "a/v1/".repeat(20000),
            "https://x.cdn.ampproject.org/c/s/" + "a.b/c/s/".repeat(20000) + "\u2028x",
            "https://www.google.com/amp/s/" + "a.b/amp/s/".repeat(20000) + "\u2028x",
        )
        for (link in links) assertEquals(link, cleaner.clean(link))
    }

    @Test
    fun texts() {
        val failures = File("src/test/resources/texts.tsv").readLines()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val (mode, dirty, expected) = line.split('\t').map(::unescape)
                val clean: (String) -> String = when (mode) {
                    "html" -> cleaner::cleanHtml
                    "text" -> cleaner::cleanText
                    else -> cleaner::clean
                }
                val actual = clean(dirty)
                when {
                    actual != expected -> "$line\n  actual   $actual"
                    clean(actual) != actual -> "$line\n  not idempotent"
                    else -> null
                }
            }
        assertEquals("", failures.joinToString("\n"))
    }

    @Test(timeout = 10_000)
    fun hugeInputs() {
        cleaner.clean("https://example.com/?" + (0 until 50_000).joinToString("&") { "utm_source=$it&k$it=1" })
        cleaner.clean("https://" + "a.".repeat(100_000) + "com/?utm_source=1")
        cleaner.clean("https://example.com/?a=" + "x".repeat(2_000_000) + "&utm_source=1")
        cleaner.clean("https://href.li/?".repeat(20_000) + "https://example.com/")
        cleaner.clean("https://example.com/?" + "%zz=1&".repeat(100_000) + "utm_source=1")
        cleaner.cleanText("https://example.com/?utm_source=x ".repeat(200_000))
        cleaner.cleanText("https://".repeat(300_000))
        cleaner.cleanText("https://example.com/" + "・".repeat(200_000) + "/?utm_source=x")
        cleaner.cleanText("https://example.com/" + "(".repeat(200_000) + "?utm_source=x")
        cleaner.cleanHtml("<p>https://example.com/?x=1" + "&amp;a".repeat(200_000) + "&amp;utm_source=1</p>")
        val entities = "<p>https://example.com/?x=1" + "&#1052;".repeat(100_000) + "&amp;utm_source=1</p>"
        assertEquals(entities, cleaner.cleanHtml(entities))
        assertEquals("https://a.com/,".repeat(100_000), cleaner.cleanText("https://a.com/?utm_source=x,".repeat(100_000)))
        cleaner.cleanText("https://a.com/?a=" + "|".repeat(500_000) + "&utm_source=x")
        cleaner.cleanText("https://a.com/)?u=".repeat(100_000))
        cleaner.cleanText("https://a.com/?a=(".repeat(100_000))
    }

    private fun unescape(text: String): String {
        if ('\\' !in text) return text
        val result = StringBuilder(text.length)
        var at = 0
        while (at < text.length) {
            val char = text[at++]
            if (char != '\\') {
                result.append(char)
                continue
            }
            when (val next = text[at++]) {
                'n' -> result.append('\n')
                't' -> result.append('\t')
                'r' -> result.append('\r')
                'u' -> {
                    result.append(text.substring(at, at + 4).toInt(16).toChar())
                    at += 4
                }
                else -> result.append(next)
            }
        }
        return result.toString()
    }
}
