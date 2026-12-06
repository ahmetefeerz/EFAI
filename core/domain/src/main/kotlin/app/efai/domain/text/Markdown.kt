package app.efai.domain.text

/**
 * Safe, minimal Markdown parsing for AI answers (pure Kotlin, no rendering).
 *
 * Model output is display text only: nothing is executed or opened. HTML is never interpreted.
 * A few tags models commonly leak (`<br>`, `<b>`, `<i>`, `<code>`) are mapped to their Markdown
 * meaning; every other tag is removed, so raw markup never reaches the screen. Pipe tables become
 * [MdBlock.Table] so the UI can lay them out for a phone instead of printing `|` characters.
 */
sealed interface MdBlock {
    data class Para(val text: String) : MdBlock
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Bullet(val marker: String, val text: String, val indent: Int) : MdBlock
    data class Code(val text: String, val language: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
    data object Rule : MdBlock
}

object Markdown {

    private val numbered = Regex("^(\\d+)[.)]\\s+(.*)")
    private val tableSeparator = Regex("^\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?$")
    private val rule = Regex("^(-{3,}|\\*{3,}|_{3,})$")
    private val br = Regex("<\\s*br\\s*/?\\s*>", RegexOption.IGNORE_CASE)
    private val bold = Regex("</?\\s*(b|strong)\\s*>", RegexOption.IGNORE_CASE)
    private val italic = Regex("</?\\s*(i|em)\\s*>", RegexOption.IGNORE_CASE)
    private val code = Regex("</?\\s*code\\s*>", RegexOption.IGNORE_CASE)
    private val anyTag = Regex("</?[a-zA-Z][a-zA-Z0-9]*(\\s[^<>]*)?/?>")

    fun parse(md: String): List<MdBlock> {
        val out = ArrayList<MdBlock>()
        val lines = md.replace("\r\n", "\n").split('\n')
        var i = 0
        val para = StringBuilder()
        fun flush() { if (para.isNotBlank()) out += MdBlock.Para(para.toString().trim()); para.clear() }
        while (i < lines.size) {
            val rawLine = lines[i]
            if (rawLine.trimStart().startsWith("```")) {
                flush()
                val lang = rawLine.trimStart().removePrefix("```").trim()
                val buf = StringBuilder()
                i++
                // Code is shown verbatim (tags included): it is code, not markup.
                while (i < lines.size && !lines[i].trimStart().startsWith("```")) { buf.append(lines[i]).append('\n'); i++ }
                out += MdBlock.Code(buf.toString().trimEnd(), lang)
                i++
                continue
            }
            val line = cleanHtml(rawLine).trimEnd()
            val trimmed = line.trimStart()
            val indent = (line.length - trimmed.length) / 2
            // Pipe table: a row line followed by a |---|---| separator.
            if (trimmed.startsWith("|") && i + 1 < lines.size && tableSeparator.matches(lines[i + 1].trim())) {
                flush()
                val header = cells(trimmed)
                i += 2
                val rows = ArrayList<List<String>>()
                while (i < lines.size && lines[i].trim().startsWith("|")) {
                    val r = cells(cleanHtml(lines[i].trim()))
                    rows += List(header.size) { c -> r.getOrElse(c) { "" } }
                    i++
                }
                out += MdBlock.Table(header, rows)
                continue
            }
            when {
                rule.matches(trimmed) -> { flush(); out += MdBlock.Rule }
                trimmed.startsWith("#") && trimmed.trimStart('#').startsWith(" ") -> {
                    flush()
                    val level = trimmed.takeWhile { it == '#' }.length
                    out += MdBlock.Heading(level.coerceAtMost(6), trimmed.drop(level).trim().trimEnd('#').trim())
                }
                trimmed.startsWith(">") -> { flush(); out += MdBlock.Quote(trimmed.trimStart('>').trim()) }
                trimmed.startsWith("- [ ] ") -> { flush(); out += MdBlock.Bullet("☐", trimmed.drop(6), indent) }
                trimmed.startsWith("- [x] ", ignoreCase = true) -> { flush(); out += MdBlock.Bullet("☑", trimmed.drop(6), indent) }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ") || trimmed.startsWith("+ ") -> {
                    flush(); out += MdBlock.Bullet("•", trimmed.drop(2), indent)
                }
                numbered.matches(trimmed) -> {
                    flush()
                    val m = numbered.find(trimmed)!!
                    out += MdBlock.Bullet("${m.groupValues[1]}.", m.groupValues[2], indent)
                }
                trimmed.isEmpty() -> flush()
                else -> { if (para.isNotEmpty()) para.append('\n'); para.append(trimmed) }
            }
            i++
        }
        flush()
        return out
    }

    /** Maps leaked HTML to Markdown, drops any other tag and decodes the common entities. */
    fun cleanHtml(s: String): String {
        if ('<' !in s && '&' !in s) return s
        var t = s.replace(br, "\n").replace(bold, "**").replace(italic, "*").replace(code, "`").replace(anyTag, "")
        if ('&' in t) {
            t = t.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&amp;", "&")
        }
        return t
    }

    /** Splits a table row; `\|` stays a literal pipe. Cell line breaks (from <br>) are kept. */
    private fun cells(row: String): List<String> {
        var r = row.trim()
        if (r.startsWith("|")) r = r.substring(1)
        if (r.endsWith("|") && !r.endsWith("\\|")) r = r.dropLast(1)
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var k = 0
        while (k < r.length) {
            val ch = r[k]
            if (ch == '\\' && k + 1 < r.length && r[k + 1] == '|') { cur.append('|'); k += 2; continue }
            if (ch == '|') { out += cur.toString().trim(); cur.clear() } else cur.append(ch)
            k++
        }
        out += cur.toString().trim()
        return out
    }
}
