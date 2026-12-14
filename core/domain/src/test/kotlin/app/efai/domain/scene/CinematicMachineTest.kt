package app.efai.domain.scene

import app.efai.domain.model.CinematicMode
import app.efai.domain.scene.CinematicEvent.AnswerCompleted
import app.efai.domain.scene.CinematicEvent.FirstToken
import app.efai.domain.scene.CinematicEvent.QuestionSubmitted
import app.efai.domain.scene.CinematicEvent.RequestFailed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CinematicMachineTest {
    private val m = CinematicMachine

    private fun submit(s: CinematicSnapshot = CinematicSnapshot(), id: String = "r1", now: Long = 0, mode: CinematicMode = CinematicMode.FULL) =
        m.reduce(s, QuestionSubmitted(id, 42L, mode), now)

    @Test
    fun fullSequenceRunsInOrderAndSettlesInNewOrbit() {
        var s = submit()
        assertEquals(CinematicState.QUESTION_RECEIVED, s.state)
        var t = CinematicTimings.QUESTION_RECEIVED_MS
        s = m.tick(s, t); assertEquals(CinematicState.GRAVITATIONAL_APPROACH, s.state)
        t += CinematicTimings.APPROACH_MS
        s = m.tick(s, t); assertEquals(CinematicState.WORMHOLE_TRANSIT, s.state)
        t += CinematicTimings.TRANSIT_MS
        s = m.tick(s, t); assertEquals(CinematicState.ANSWER_EMERGENCE, s.state)
        t += CinematicTimings.EMERGENCE_MS
        s = m.tick(s, t); assertEquals(CinematicState.NEW_ORBIT, s.state)
        assertEquals(42L, s.orbitSeed)
    }

    @Test
    fun wormholePlaysOnceEvenIfAnswerIsSlow() {
        var s = submit()
        s = m.tick(s, 60_000) // nothing arrived for a minute
        assertEquals(CinematicState.NEW_ORBIT, s.state)
        s = m.tick(s, 120_000)
        assertEquals(CinematicState.NEW_ORBIT, s.state)
    }

    @Test
    fun shortModeSkipsTheWormhole() {
        var s = submit(mode = CinematicMode.SHORT)
        s = m.tick(s, CinematicTimings.QUESTION_RECEIVED_MS)
        s = m.tick(s, CinematicTimings.QUESTION_RECEIVED_MS + CinematicTimings.SHORT_APPROACH_MS)
        assertEquals(CinematicState.ANSWER_EMERGENCE, s.state)
    }

    @Test
    fun failureReturnsToTheCalmHomeOrbit() {
        var s = m.tick(submit(), 1_000)
        s = m.reduce(s, RequestFailed("r1"), 1_100)
        assertEquals(CinematicState.IDLE_ORBIT, s.state)
        assertEquals(CinematicSnapshot.HOME_SEED, s.orbitSeed)
        assertFalse(s.firstTokenArrived)
    }

    @Test
    fun staleEventsForOtherRequestsAreIgnored() {
        val s = submit(id = "r2")
        assertEquals(s, m.reduce(s, RequestFailed("r1"), 10))
        assertEquals(s, m.reduce(s, FirstToken("old"), 10))
    }

    @Test
    fun duplicateSubmitIsIdempotentAndRepeatSubmitDoesNotRestartTunnel() {
        var s = m.tick(submit(), 1_500) // in approach / transit
        val before = s.state
        assertEquals(s, m.reduce(s, QuestionSubmitted("r1", 42L, CinematicMode.FULL), 1_600))
        s = m.reduce(s, QuestionSubmitted("r2", 77L, CinematicMode.FULL), 1_600)
        assertEquals(before, s.state)
        assertEquals("r2", s.activeRequestId)
    }

    @Test
    fun firstTokenAndCompletionAreRecorded() {
        var s = submit()
        s = m.reduce(s, FirstToken("r1"), 100)
        assertTrue(s.firstTokenArrived)
        s = m.reduce(s, AnswerCompleted("r1"), 200)
        assertTrue(s.answerCompleted)
    }

    @Test
    fun skipJumpsToTheEndState() {
        val s = m.reduce(m.tick(submit(), 2_000), CinematicEvent.Skip, 2_000)
        assertEquals(CinematicState.NEW_ORBIT, s.state)
    }

    @Test
    fun reducedMotionCutsStraightToNewOrbit() {
        var s = m.reduce(CinematicSnapshot(), CinematicEvent.ReducedMotionChanged(true), 0)
        s = submit(s)
        assertEquals(CinematicState.NEW_ORBIT, s.state)
        assertEquals(CinematicState.PAUSED_OR_REDUCED_MOTION, s.effectiveState)
    }

    @Test
    fun pauseFreezesTimelineAndResumeContinuesWhereItWas() {
        var s = submit()
        s = m.tick(s, 500) // in approach, 240ms in
        s = m.reduce(s, CinematicEvent.Pause, 500)
        assertEquals(CinematicState.PAUSED_OR_REDUCED_MOTION, s.effectiveState)
        s = m.tick(s, 100_000)
        assertEquals(CinematicState.GRAVITATIONAL_APPROACH, s.state)
        s = m.reduce(s, CinematicEvent.Resume, 100_000)
        val progress = s.progress(100_000)
        assertTrue(progress in 0.19f..0.23f, "progress was $progress")
    }

    @Test
    fun rendererLossEntersRecoveryAndRecoverySettles() {
        var s = m.tick(submit(), 2_000)
        s = m.reduce(s, CinematicEvent.RendererLost, 2_000)
        assertEquals(CinematicState.RECOVERY, s.effectiveState)
        s = m.reduce(s, CinematicEvent.RendererRecovered, 2_500)
        assertEquals(CinematicState.NEW_ORBIT, s.effectiveState)
    }

    @Test
    fun hugeFrameGapDoesNotSkipPastValidStates() {
        val s = m.tick(submit(), 10_000_000)
        assertEquals(CinematicState.NEW_ORBIT, s.state)
    }

    @Test
    fun directorProducesContinuousDistanceAcrossStateBoundaries() {
        var s = submit()
        val a = SceneTargets(); val b = SceneTargets()
        val boundary = CinematicTimings.QUESTION_RECEIVED_MS
        SceneDirector.sample(m.tick(s, boundary - 1), boundary - 1, a)
        s = m.tick(s, boundary)
        SceneDirector.sample(s, boundary, b)
        assertTrue(kotlin.math.abs(a.distance - b.distance) < 0.05f, "jump ${a.distance} -> ${b.distance}")
    }

    @Test
    fun horizonEntryPlaysThePassageAndLandsOnTheHomeOrbit() {
        val start = submit().let { m.tick(it, 60_000) }   // currently in a conversation's orbit
        var s = m.reduce(start, CinematicEvent.HorizonEntry, 70_000)
        assertEquals(CinematicState.WORMHOLE_TRANSIT, s.state)
        assertEquals(CinematicMode.FULL, s.mode)
        assertEquals(s.homeSeed, s.orbitSeed)
        assertEquals(null, s.activeRequestId)
        var t = 70_000 + CinematicTimings.TRANSIT_MS
        s = m.tick(s, t); assertEquals(CinematicState.ANSWER_EMERGENCE, s.state)
        t += CinematicTimings.EMERGENCE_MS
        s = m.tick(s, t); assertEquals(CinematicState.IDLE_ORBIT, s.state)
    }

    @Test
    fun horizonEntryIsIgnoredDuringAQuestionAndCutsHomeWithReducedMotion() {
        val busy = submit()
        assertEquals(busy, m.reduce(busy, CinematicEvent.HorizonEntry, 10))
        val calm = m.reduce(CinematicSnapshot(), CinematicEvent.ReducedMotionChanged(true), 0)
        val s = m.reduce(calm, CinematicEvent.HorizonEntry, 5)
        assertEquals(CinematicState.IDLE_ORBIT, s.state)
        assertFalse(s.state.isActiveCinematic)
    }

    @Test
    fun skippingTheHorizonPassageReturnsHome() {
        val s = m.reduce(CinematicSnapshot(), CinematicEvent.HorizonEntry, 0)
        assertEquals(CinematicState.IDLE_ORBIT, m.reduce(s, CinematicEvent.Skip, 100).state)
        assertTrue(m.reduce(submit(), CinematicEvent.Skip, 100).state == CinematicState.NEW_ORBIT)
    }
}
