package app.efai.domain.voice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpeechTest {
    @Test
    fun plainTextDropsMarkupAndCode() {
        val md = """
            ## Kısa özet
            **Kotlin** *modern* bir dildir.
            - Null güvenliği
            - `data class` desteği
            ```kotlin
            val x = 1
            ```
        """.trimIndent()
        val t = Speech.plainText(md)
        assertEquals("Kısa özet.\nKotlin modern bir dildir.\nNull güvenliği.\ndata class desteği.", t)
        assertFalse(t.contains("val x"))
    }

    @Test
    fun tableRowsBecomeSentences() {
        val md = "| Dil | Hız | Kullanım |\n|---|---|---|\n| **Rust** | Yüksek | Sistem |\n| Python | Orta | Veri |"
        assertEquals("Rust, Hız: Yüksek, Kullanım: Sistem.\nPython, Hız: Orta, Kullanım: Veri.", Speech.plainText(md))
    }

    @Test
    fun voiceReplyPreference() {
        assertTrue(Speech.shouldSpeak(VoiceReplies.VOICE_ONLY, askedByVoice = true))
        assertFalse(Speech.shouldSpeak(VoiceReplies.VOICE_ONLY, askedByVoice = false))
        assertTrue(Speech.shouldSpeak(VoiceReplies.ALWAYS, askedByVoice = false))
        assertFalse(Speech.shouldSpeak(VoiceReplies.OFF, askedByVoice = true))
    }

    @Test
    fun chunksRespectLimitAndKeepText() {
        val text = (1..60).joinToString(" ") { "Bu cümle numarası $it." }
        val parts = Speech.chunks(text, 200)
        assertTrue(parts.all { it.length <= 200 })
        assertEquals(text.replace(" ", ""), parts.joinToString("").replace(" ", ""))
        val long = "a".repeat(500)
        assertTrue(Speech.chunks(long, 200).all { it.length <= 200 })
    }

    @Test
    fun guessesLanguage() {
        assertEquals("tr", Speech.guessLanguage("Türkiye'nin başkenti Ankara'dır.", "en"))
        assertEquals("en", Speech.guessLanguage("The capital of the country is a city in the middle of it.", "tr"))
        assertEquals("de", Speech.guessLanguage("Die Hauptstadt ist nicht weit und das ist gut.", "tr"))
        assertEquals("ar", Speech.guessLanguage("عاصمة تركيا هي أنقرة", "tr"))
        assertEquals("tr", Speech.guessLanguage("12345", "tr"))
    }
}
