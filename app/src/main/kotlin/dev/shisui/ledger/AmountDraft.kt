package dev.shisui.ledger

/** What is shown is what the keypad edits. A backup exists in memory only until the next key. */
internal data class AmountDraft(val text: String, val replace: Boolean = false, val cleared: String? = null) {
    fun press(key: String): AmountDraft? {
        if (key == "撤回") return cleared?.let { AmountDraft(it) } ?: this
        if (key == "清空") return if (text.isEmpty()) this else AmountDraft("", cleared = text)
        val current = if (replace && key != "退格") "" else text
        val next = when (key) {
            "退格" -> current.dropLast(1)
            "." -> if ('.' in current) current else current.ifEmpty { "0" } + "."
            else -> {
                if (key.length != 1 || key[0] !in '0'..'9') return null
                (if (current == "0") "" else current) + key
            }
        }
        if (next.substringBefore('.').length > 9 || next.substringAfter('.', "").length > 2) return null
        return AmountDraft(next)
    }
}
