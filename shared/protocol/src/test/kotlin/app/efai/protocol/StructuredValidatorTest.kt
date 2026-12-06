package app.efai.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StructuredValidatorTest {

    @Test
    fun planIsParsedFromFencedOutput() {
        val out = """Elbette! ```json
            {"title":"Haftalık plan","steps":[{"text":"Pazartesi koş"},{"text":"  Salı   oku  "}]}
            ```"""
        val plan = StructuredValidator.plan(out)
        assertEquals("Haftalık plan", plan.title)
        assertEquals(listOf("Pazartesi koş", "Salı oku"), plan.steps.map { it.text })
    }

    @Test
    fun planWithoutStepsIsRejected() {
        assertFailsWith<StructuredValidationException> {
            StructuredValidator.plan("""{"title":"x","steps":[]}""")
        }
    }

    @Test
    fun quizAnswerIndexMustBeInRange() {
        assertFailsWith<StructuredValidationException> {
            StructuredValidator.quiz("""{"title":"q","questions":[{"prompt":"?","options":["a","b"],"answerIndex":2}]}""")
        }
    }

    @Test
    fun quizBlankExplanationBecomesNull() {
        val quiz = StructuredValidator.quiz(
            """{"title":"Gezegenler","questions":[{"prompt":"En büyük?","options":["Jüpiter","Mars"],"answerIndex":0,"explanation":"  "}]}""",
        )
        assertNull(quiz.questions.single().explanation)
    }

    @Test
    fun controlCharactersAreStrippedAndLengthCapped() {
        val cleaned = StructuredValidator.clean("a\u0000b\u0007c" + "x".repeat(500), 20)
        assertTrue(cleaned.startsWith("abc"))
        assertEquals(20, cleaned.length)
    }

    @Test
    fun ideaCoordinatesAreClamped() {
        val board = StructuredValidator.ideas("""{"title":"t","ideas":[{"text":"i","x":5,"y":-2}]}""")
        assertEquals(1f, board.ideas.single().x)
        assertEquals(0f, board.ideas.single().y)
    }

    @Test
    fun nonJsonOutputIsRejected() {
        assertFailsWith<StructuredValidationException> { StructuredValidator.story("Üzgünüm, yapamam.") }
    }

    @Test
    fun chatTaskIsNotStructured() {
        assertFailsWith<StructuredValidationException> { StructuredValidator.parse(TaskKind.CHAT, "{}") }
    }

    @Test
    fun avatarSpecIsNormalisedAndClamped() {
        val spec = StructuredValidator.avatar("""Here: {"name":"  Orion  ","form":"GYRO","hue":-30,"surface":"glow","tone":"dim","detail":"moons","motion":"breathe","summary":"Cam çekirdek."}""")
        assertEquals("Orion", spec.name)
        assertEquals("gyro", spec.form)
        assertEquals(330f, spec.hue)
    }

    @Test
    fun avatarSpecRejectsUnknownOptions() {
        assertFailsWith<StructuredValidationException> {
            StructuredValidator.avatar("""{"name":"X","form":"dragon","hue":10,"surface":"glow","tone":"dim","detail":"none","motion":"spin","summary":""}""")
        }
    }

    @Test
    fun attachmentOnlyAllowedInFastMode() {
        val msgs = listOf(ChatMessageDto(ChatRole.USER, "özetle"))
        val doc = DocumentAttachment("a.txt", "içerik")
        assertEquals(null, Limits.validate(ChatRequest(msgs, Tier.FAST, attachment = doc)))
        assertEquals("Documents can only be used in Fast mode", Limits.validate(ChatRequest(msgs, Tier.DEEP, attachment = doc)))
        assertEquals("Document too long", Limits.validate(ChatRequest(msgs, Tier.FAST, attachment = DocumentAttachment("a", "x".repeat(Limits.MAX_ATTACHMENT_CHARS + 1)))))
    }
}
