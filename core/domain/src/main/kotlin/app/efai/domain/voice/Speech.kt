package app.efai.domain.voice

import app.efai.domain.text.MdBlock
import app.efai.domain.text.Markdown

/** When answers are read aloud. Voice in, voice out is the default; typing stays silent. */
enum class VoiceReplies { OFF, VOICE_ONLY, ALWAYS }

/** Which voice reads answers: a natural cloud voice through the EfAi server, or the phone's own engine. */
enum class VoiceEngine { NATURAL, DEVICE }

/** Voice-related rules that do not need Android (unit tested). */
object Speech {
    /** Text-to-speech engines refuse very long inputs; answers are queued in chunks of this size. */
    const val MAX_CHUNK = 900

    /** Whether a finished answer should be spoken. */
    fun shouldSpeak(pref: VoiceReplies, askedByVoice: Boolean): Boolean = when (pref) {
        VoiceReplies.OFF -> false
        VoiceReplies.VOICE_ONLY -> askedByVoice
        VoiceReplies.ALWAYS -> true
    }

    /**
     * An answer as it should be heard: Markdown markers removed, list items and table rows as
     * separate sentences ("Header: value"), code blocks left out (reading code aloud is noise).
     */
    fun plainText(md: String): String {
        val out = StringBuilder()
        fun sentence(s: String) {
            val t = inline(s).trim()
            if (t.isEmpty()) return
            out.append(t)
            if (t.last() !in ".!?:;…") out.append('.')
            out.append('\n')
        }
        for (b in Markdown.parse(md)) when (b) {
            is MdBlock.Para -> b.text.split('\n').forEach(::sentence)
            is MdBlock.Heading -> sentence(b.text)
            is MdBlock.Bullet -> sentence(b.text)
            is MdBlock.Quote -> sentence(b.text)
            is MdBlock.Table -> b.rows.forEach { r ->
                val first = inline(r.firstOrNull().orEmpty()).trim()
                val rest = (1 until b.header.size).mapNotNull { c ->
                    val v = inline(r.getOrElse(c) { "" }).trim()
                    if (v.isEmpty()) null else "${inline(b.header[c]).trim()}: $v"
                }
                sentence((listOf(first).filter { it.isNotEmpty() } + rest).joinToString(", "))
            }
            is MdBlock.Code, MdBlock.Rule -> Unit
        }
        return out.toString().trim()
    }

    /** Splits text at sentence/line ends into pieces no longer than [max]. */
    fun chunks(text: String, max: Int = MAX_CHUNK): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        val parts = text.split(Regex("(?<=[.!?…\\n])\\s+"))
        for (p in parts) {
            var piece = p.trim()
            if (piece.isEmpty()) continue
            while (piece.length > max) {
                if (cur.isNotEmpty()) { out += cur.toString(); cur.clear() }
                val cut = piece.lastIndexOf(' ', max).takeIf { it > max / 2 } ?: max
                out += piece.substring(0, cut).trim(); piece = piece.substring(cut).trim()
            }
            if (cur.length + piece.length + 1 > max && cur.isNotEmpty()) { out += cur.toString(); cur.clear() }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(piece)
        }
        if (cur.isNotEmpty()) out += cur.toString()
        return out
    }

    /**
     * Best guess of the language an answer is written in (answers follow the user's language),
     * so it is read with the right voice. Falls back to [fallbackTag] when unsure.
     */
    fun guessLanguage(text: String, fallbackTag: String): String {
        val sample = text.take(600)
        if (sample.any { it in '\u0600'..'\u06FF' }) return "ar"
        val lower = sample.lowercase()
        if (lower.any { it in "ğış" } || sample.contains('İ')) return "tr"
        val words = Regex("[\\p{L}']+").findAll(lower).map { it.value }.toList()
        if (words.isEmpty()) return fallbackTag
        val score = mapOf(
            "tr" to setOf("ve", "bir", "bu", "için", "ile", "da", "de", "çok", "ama", "olarak", "gibi", "daha", "ne", "mi"),
            "en" to setOf("the", "and", "is", "of", "to", "in", "you", "it", "that", "for", "with", "are", "this"),
            "de" to setOf("der", "die", "und", "das", "ist", "nicht", "ich", "mit", "sie", "ein", "eine", "auf", "für"),
            "fr" to setOf("le", "la", "les", "et", "est", "des", "une", "un", "pour", "que", "dans", "pas", "vous"),
            "es" to setOf("el", "la", "los", "las", "y", "es", "que", "una", "para", "por", "con", "del", "como"),
        ).mapValues { (_, set) -> words.count { it in set } }
        val best = score.maxByOrNull { it.value } ?: return fallbackTag
        if (best.value < 2) {
            if (lower.any { it in "äöüß" }) return "de"
            if (lower.any { it in "çöü" }) return "tr"
            if (lower.any { it in "ñ¿¡" }) return "es"
            if (lower.any { it in "àâèêëîôœùû" }) return "fr"
            return fallbackTag
        }
        return best.key
    }

    /** Inline Markdown markers removed (bold/italic/code/links). */
    fun inline(s: String): String = s
        .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
        .replace("**", "").replace("__", "")
        .replace(Regex("(?<![\\p{L}\\d])[*_](\\S[^*_]*)[*_](?![\\p{L}\\d])"), "$1")
        .replace("`", "")
        .replace("\\|", "|")
}
