package app.efai.domain.chat

import app.efai.domain.model.AvatarMood
import app.efai.domain.model.AvatarMoods
import app.efai.domain.model.Message
import app.efai.domain.model.MessageRole
import app.efai.domain.model.MessageStatus
import app.efai.domain.scene.PortalLayout
import app.efai.protocol.ChatRole
import app.efai.protocol.Limits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChatLogicTest {
    private fun msg(role: MessageRole, text: String, status: MessageStatus = MessageStatus.COMPLETE, i: Int = 0) =
        Message("m$i", "c", role, text, i.toLong(), status)

    @Test
    fun historySkipsFailedAndCancelledAnswers() {
        val h = HistoryBuilder.build(listOf(
            msg(MessageRole.USER, "selam", i = 1),
            msg(MessageRole.ASSISTANT, "yarım", MessageStatus.FAILED, 2),
            msg(MessageRole.USER, "tekrar", i = 3),
            msg(MessageRole.ASSISTANT, "merhaba!", i = 4),
        ))
        assertEquals(listOf("selam", "tekrar", "merhaba!"), h.map { it.content })
    }

    @Test
    fun historyRespectsLimitsAndStartsWithUser() {
        val many = (0 until 100).map { msg(if (it % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT, "x".repeat(2000), i = it) }
        val h = HistoryBuilder.build(many)
        assertTrue(h.size <= Limits.MAX_MESSAGES)
        assertTrue(h.sumOf { it.content.length } <= Limits.MAX_TOTAL_CHARS)
        assertEquals(ChatRole.USER, h.first().role)
    }

    @Test
    fun titleUsesFirstSentence() {
        assertEquals("Kara delikler nasıl oluşur", Titles.fromFirstMessage("Kara delikler nasıl oluşur? Merak ediyorum."))
        assertTrue(Titles.fromFirstMessage("a".repeat(100)).length <= 42)
    }

    @Test
    fun thoughtShapes() {
        assertEquals(ThoughtShape.CRYSTAL, ThoughtShapes.classify("Kod:\n```kotlin\nval x = 1\n```"))
        assertEquals(ThoughtShape.CONSTELLATION, ThoughtShapes.classify("- a\n- b\n- c"))
        assertEquals(ThoughtShape.NEBULA, ThoughtShapes.classify("kelime ".repeat(150)))
    }

    @Test
    fun moodsPrioritiseErrorsAndRespectOptOut() {
        val base = { failed: Boolean, enabled: Boolean ->
            AvatarMoods.resolve(enabled, false, failed, false, false, true, false, false, false)
        }
        assertEquals(AvatarMood.ERROR, base(true, true))
        assertEquals(AvatarMood.LISTENING, base(false, true))
        assertEquals(AvatarMood.CALM, base(true, false))
    }

    @Test
    fun portalsAreSpreadAndFrontPortalIsLargest() {
        val p = PortalLayout.place(PortalLayout.rotationFor(app.efai.domain.scene.Portal.PLAY))
        val front = p.maxBy { it.depth }
        assertEquals(app.efai.domain.scene.Portal.PLAY, front.portal)
        assertEquals(front, p.maxBy { it.scale })
        assertEquals(5, p.map { it.portal }.toSet().size)
    }
}
