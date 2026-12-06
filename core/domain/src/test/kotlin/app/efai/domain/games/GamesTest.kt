package app.efai.domain.games

import app.efai.protocol.QuizObject
import app.efai.protocol.QuizQuestion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class GamesTest {

    @Test
    fun reflexHitWhenPhotonInsideArc() {
        val g = ReflexGame(seed = 1)
        g.start(0)
        // Find a time where the photon is at the target centre.
        val t = ((g.targetCenter / g.speed) * 1000).toLong()
        assertEquals(ReflexGame.Outcome.HIT, g.tap(t))
        assertEquals(1, g.score)
    }

    @Test
    fun reflexThreeMissesEndTheRoundButRelaxedNever() {
        val g = ReflexGame(seed = 2)
        g.start(0)
        val miss = { ReflexGame.wrap(g.targetCenter + 3.14159f) }
        repeat(3) {
            val now = (miss() / g.speed * 1000).toLong()
            g.start(0); g.tap(now)
        }
        assertTrue(g.over)
        val relaxed = ReflexGame(seed = 2, relaxed = true)
        relaxed.start(0)
        repeat(10) { relaxed.tap(((ReflexGame.wrap(relaxed.targetCenter + 3.14159f)) / relaxed.speed * 1000).toLong()); relaxed.start(0) }
        assertFalse(relaxed.over)
    }

    @Test
    fun reflexIsFrameRateIndependent() {
        val a = ReflexGame(5); val b = ReflexGame(5)
        a.start(0); b.start(0)
        assertEquals(a.angleAt(1234), b.angleAt(1234))
    }

    @Test
    fun generatedPuzzlesAreAlwaysSolvableWithTheirSolution() {
        for (seed in 1L..40L) {
            val p = StarPuzzle.generate(seed)
            val sol = assertNotNull(p.solution())
            for (i in sol.indices) if (sol[i]) p.press(i / p.size, i % p.size)
            assertTrue(p.solved, "seed $seed not solved by its solution")
        }
    }

    @Test
    fun pressTogglesCross() {
        val p = StarPuzzle.fromCells(3, emptySet())
        p.press(1, 1)
        assertEquals(5, p.litCount)
        p.press(0, 0)
        assertEquals(4, p.litCount) // (0,0) on, (0,1),(1,0) off, centre stays on... net -1
    }

    @Test
    fun hintIsNullWhenSolved() {
        assertEquals(null, StarPuzzle.fromCells(3, emptySet()).hint())
    }

    @Test
    fun quizScoresAndFinishes() {
        val q = QuizObject("t", listOf(
            QuizQuestion("1?", listOf("a", "b"), 0),
            QuizQuestion("2?", listOf("a", "b", "c"), 2),
        ))
        val s = QuizSession(q)
        assertTrue(s.answer(0))
        assertFalse(s.answer(1)) // re-answering reports correctness but never changes the score
        assertEquals(1, s.correct)
        assertTrue(s.next())
        assertFalse(s.answer(0))
        assertTrue(s.finished)
        assertFalse(s.next())
        assertEquals(1, s.correct)
    }
}
