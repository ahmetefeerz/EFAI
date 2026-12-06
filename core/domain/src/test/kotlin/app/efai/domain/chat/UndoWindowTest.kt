package app.efai.domain.chat

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class UndoWindowTest {
    @Test fun commitsOnlyAfterTheWindow() = runTest {
        val done = mutableListOf<String>()
        val w = UndoWindow<String>(backgroundScope, 1_000) { done += it }
        w.schedule("a")
        assertEquals(setOf("a"), w.pending.value)
        advanceTimeBy(999); runCurrent()
        assertTrue(done.isEmpty())
        advanceTimeBy(2); runCurrent()
        assertEquals(listOf("a"), done)
        assertTrue(w.pending.value.isEmpty())
    }

    @Test fun undoRestoresAndNeverCommits() = runTest {
        val done = mutableListOf<String>()
        val w = UndoWindow<String>(backgroundScope, 1_000) { done += it }
        w.schedule("a")
        advanceTimeBy(500)
        assertTrue(w.undo("a"))
        assertTrue(w.pending.value.isEmpty())
        advanceTimeBy(5_000); runCurrent()
        assertTrue(done.isEmpty())
        assertFalse(w.undo("a"))
    }

    @Test fun repeatedScheduleIsIdempotent() = runTest {
        val done = mutableListOf<String>()
        val w = UndoWindow<String>(backgroundScope, 1_000) { done += it }
        w.schedule("a"); w.schedule("a")
        advanceTimeBy(2_000); runCurrent()
        assertEquals(listOf("a"), done)
    }

    @Test fun commitAllFlushesImmediately() = runTest {
        val done = mutableListOf<String>()
        val w = UndoWindow<String>(backgroundScope, 10_000) { done += it }
        w.schedule("a"); w.schedule("b")
        w.commitAll(); runCurrent()
        assertEquals(setOf("a", "b"), done.toSet())
        assertTrue(w.pending.value.isEmpty())
        assertFalse(w.undo("a"))
    }
}
