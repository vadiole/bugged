package vadiole.bugged.cleaner

class CopyWords(text: String) {
    private val labels = ArrayList<String>()
    private val phrases = ArrayList<String>()
    private val toasts = ArrayList<String>()

    init {
        for (line in text.splitBy('\n')) {
            if (line.length < 2) continue
            when (line[0]) {
                'l' -> labels.add(line.substring(1))
                'c' -> phrases.add(line.substring(1))
                't' -> toasts.add(line.substring(1))
            }
        }
    }

    fun isLabel(label: CharSequence?): Boolean {
        if (label == null || label.isEmpty() || label.length > PHRASE_LIMIT) return false
        val last = label[label.length - 1]
        if (last == '…' || last == '.') return false
        val text = label.toString().lowercase()
        return text.length <= LABEL_LIMIT && starts(labels, text) || starts(phrases, text)
    }

    fun isToast(toast: CharSequence?): Boolean {
        if (toast == null || toast.length > TOAST_LIMIT) return false
        val text = toast.toString().lowercase()
        for (index in 0 until toasts.size) {
            if (text.contains(toasts[index])) return true
        }
        return false
    }

    private fun starts(prefixes: ArrayList<String>, text: String): Boolean {
        for (index in 0 until prefixes.size) {
            val prefix = prefixes[index]
            if (!text.startsWith(prefix)) continue
            if (text.length == prefix.length) return true
            val next = text[prefix.length]
            if (!next.isLetter()) return true
            if ((unspaced(prefix[prefix.length - 1]) || unspaced(next)) && text.length - prefix.length <= TAIL_LIMIT) return true
        }
        return false
    }

    private fun unspaced(char: Char): Boolean {
        val code = char.code
        return code in 0x0e00 until 0x0f00 || code in 0x1000 until 0x10a0 || code in 0x1780 until 0x1800 ||
            code in 0x2e80 until 0xa000 || code in 0xac00 until 0xd7b0 || code in 0xf900 until 0xfb00 || code in 0xff00 until 0xffa0
    }

    private companion object {
        const val LABEL_LIMIT = 32
        const val PHRASE_LIMIT = 48
        const val TAIL_LIMIT = 6
        const val TOAST_LIMIT = 64
    }
}
