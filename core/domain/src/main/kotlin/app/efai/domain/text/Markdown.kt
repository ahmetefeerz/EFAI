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

    /**
     * Opening fence: 3+ backticks or tildes, then an optional info string. Any space indent is
     * accepted because models nest fences under list items without a list container here.
     */
    private val fence = Regex("^( *)(`{3,}|~{3,})(.*)$")
    private val numbered =Regex("^(\\d+)[.)]\\s+(.*)")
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
            val open = fence.find(rawLine)
            if (open != null && !(open.groupValues[2][0] == '`' && '`' in open.groupValues[3])) {
                flush()
                val indent = open.groupValues[1].length
                val marker = open.groupValues[2]
                val lang = open.groupValues[3].trim().substringBefore(' ')
                val body = ArrayList<String>()
                i++
                // Code is kept verbatim (tags, tabs, trailing spaces, blank lines): it is code, not
                // markup. Only the fence's own indentation is removed, so a block nested in a list
                // copies without the list's leading spaces. A line closes the block only if it is a
                // bare fence of the same character at least as long as the opening one, so a
                // ````-fenced answer can show ``` lines inside it.
                while (i < lines.size && !closes(lines[i], marker)) { body += dropIndent(lines[i], indent); i++ }
                out += MdBlock.Code(body.joinToString("\n"), lang)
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

    private fun closes(line: String, marker: String): Boolean {
        val t = line.trim()
        return t.length >= marker.length && t.all { it == marker[0] }
    }

    private fun dropIndent(line: String, n: Int): String {
        var k = 0
        while (k < n && k < line.length && line[k] == ' ') k++
        return line.substring(k)
    }

    /** A link found at a position of inline text: [length] characters are replaced by [label]. */
    data class Link(val length: Int, val label: String, val url: String)

    private val mdLink = Regex("^\\[([^\\]\\n]+)]\\((https?://[^\\s()]+(?:\\([^\\s()]*\\)[^\\s()]*)*)\\)", RegexOption.IGNORE_CASE)
    private val bareUrl = Regex("^https?://[^\\s<>\"]+", RegexOption.IGNORE_CASE)

    /**
     * Matches a Markdown `[label](https://…)` link or a bare http(s) URL starting at [i].
     * Only http and https are linked; other schemes stay plain text. Trailing sentence
     * punctuation is not part of a bare URL, and a closing parenthesis only if it is balanced.
     */
    fun linkAt(text: String, i: Int): Link? {
        val c = text[i]
        if (c == '[') {
            val m = mdLink.find(text.subSequence(i, text.length)) ?: return null
            return Link(m.value.length, m.groupValues[1], m.groupValues[2])
        }
        if (c != 'h' && c != 'H') return null
        if (i > 0 && text[i - 1].isLetterOrDigit()) return null
        var url = bareUrl.find(text.subSequence(i, text.length))?.value ?: return null
        while (url.isNotEmpty()) {
            val last = url.last()
            url = when {
                last in ".,;:!?'*_`" -> url.dropLast(1)
                last == ')' && url.count { it == '(' } < url.count { it == ')' } -> url.dropLast(1)
                else -> break
            }
        }
        if (url.substringAfter("://").isEmpty()) return null
        return Link(url.length, url, url)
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
