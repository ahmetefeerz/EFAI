package app.efai.domain.scene

import app.efai.domain.model.CinematicMode

/**
 * The canonical EfAi scene states (see the efai-blackhole-cinematics skill).
 *
 * Mapping to the product brief's flow:
 *   ORBIT_IDLE      -> IDLE_ORBIT
 *   APPROACH        -> QUESTION_RECEIVED + GRAVITATIONAL_APPROACH
 *   WORMHOLE_TRANSIT-> WORMHOLE_TRANSIT
 *   ARRIVAL_ORBIT   -> ANSWER_EMERGENCE
 *   ANSWER_VISIBLE  -> NEW_ORBIT (the answer panel is UI; text is never held back by the scene)
 */
enum class CinematicState {
    IDLE_ORBIT,
    QUESTION_RECEIVED,
    GRAVITATIONAL_APPROACH,
    WORMHOLE_TRANSIT,
    ANSWER_EMERGENCE,
    NEW_ORBIT,
    PAUSED_OR_REDUCED_MOTION,
    RECOVERY,
    ;

    val isTimed: Boolean
        get() = this == QUESTION_RECEIVED || this == GRAVITATIONAL_APPROACH ||
            this == WORMHOLE_TRANSIT || this == ANSWER_EMERGENCE

    /** States in which a send cinematic is in flight. */
    val isActiveCinematic: Boolean get() = isTimed
}

sealed interface CinematicEvent {
    data class QuestionSubmitted(val requestId: String, val orbitSeed: Long, val mode: CinematicMode) : CinematicEvent
    data class FirstToken(val requestId: String) : CinematicEvent
    data class AnswerCompleted(val requestId: String) : CinematicEvent
    data class RequestFailed(val requestId: String) : CinematicEvent
    data class RequestCancelled(val requestId: String) : CinematicEvent
    /** User tapped "skip": jump to the calm end of the current cinematic. */
    data object Skip : CinematicEvent
    /** User went back to the home orbit (e.g. started a new conversation). */
    data object ReturnHome : CinematicEvent
    /** Re-enter a conversation's orbit without any cinematic (opening an existing conversation). */
    data class EnterOrbit(val orbitSeed: Long) : CinematicEvent
    /**
     * The user zoomed through the event horizon: the same passage a question plays (wormhole,
     * then emergence), arriving back on the home orbit. Carries no request.
     */
    data object HorizonEntry : CinematicEvent
    data object Pause : CinematicEvent
    data object Resume : CinematicEvent
    data class ReducedMotionChanged(val enabled: Boolean) : CinematicEvent
    data object RendererLost : CinematicEvent
    data object RendererRecovered : CinematicEvent
}

/** Durations in milliseconds. SHORT skips the wormhole for follow-up questions. */
object CinematicTimings {
    const val QUESTION_RECEIVED_MS = 260L
    const val APPROACH_MS = 1_150L
    const val TRANSIT_MS = 1_500L
    const val EMERGENCE_MS = 1_250L
    const val SHORT_APPROACH_MS = 520L
    const val SHORT_EMERGENCE_MS = 760L
}

/**
 * Immutable state of the cinematic. [state] is the logical state; [paused] and [reducedMotion]
 * are overlays reported through [effectiveState].
 */
data class CinematicSnapshot(
    val state: CinematicState = CinematicState.IDLE_ORBIT,
    val enteredAtMs: Long = 0L,
    val mode: CinematicMode = CinematicMode.FULL,
    val activeRequestId: String? = null,
    /** Seed of the home orbit (stable across the session). */
    val homeSeed: Long = HOME_SEED,
    /** Seed of the orbit currently shown / being travelled to. */
    val orbitSeed: Long = HOME_SEED,
    /** Seed of the orbit we came from (used to blend during approach). */
    val previousSeed: Long = HOME_SEED,
    val firstTokenArrived: Boolean = false,
    val answerCompleted: Boolean = false,
    val paused: Boolean = false,
    /** Time at which pause started, so timed states resume where they were. */
    val pausedAtMs: Long = 0L,
    val reducedMotion: Boolean = false,
    val recovering: Boolean = false,
) {
    val effectiveState: CinematicState
        get() = when {
            recovering -> CinematicState.RECOVERY
            paused || reducedMotion -> CinematicState.PAUSED_OR_REDUCED_MOTION
            else -> state
        }

    fun progress(nowMs: Long): Float {
        val d = durationOf(state, mode)
        if (d <= 0L) return 1f
        val t = (if (paused) pausedAtMs else nowMs) - enteredAtMs
        return (t.toFloat() / d).coerceIn(0f, 1f)
    }

    companion object {
        const val HOME_SEED = 0x5EED_EFA1L

        fun durationOf(state: CinematicState, mode: CinematicMode): Long = when (state) {
            CinematicState.QUESTION_RECEIVED -> CinematicTimings.QUESTION_RECEIVED_MS
            CinematicState.GRAVITATIONAL_APPROACH ->
                if (mode == CinematicMode.SHORT) CinematicTimings.SHORT_APPROACH_MS else CinematicTimings.APPROACH_MS
            CinematicState.WORMHOLE_TRANSIT -> CinematicTimings.TRANSIT_MS
            CinematicState.ANSWER_EMERGENCE ->
                if (mode == CinematicMode.SHORT) CinematicTimings.SHORT_EMERGENCE_MS else CinematicTimings.EMERGENCE_MS
            else -> 0L
        }
    }
}

/**
 * Pure reducer for the cinematic. Deterministic and side-effect free so it can be unit tested and
 * driven by both the UI thread (events) and the render thread (time).
 *
 * Rules:
 *  - The AI request never waits for the cinematic; the cinematic never waits for the request.
 *  - Events for a request that is not the active one are ignored (idempotent, stale-safe).
 *  - The wormhole plays at most once per question; if the answer is slow the scene settles into
 *    the new orbit and the UI shows a plain waiting status.
 *  - Failure / cancel return to the calm home orbit; a failed request never "arrives".
 */
object CinematicMachine {

    fun reduce(s: CinematicSnapshot, event: CinematicEvent, nowMs: Long): CinematicSnapshot = when (event) {
        is CinematicEvent.QuestionSubmitted -> onQuestion(s, event, nowMs)

        is CinematicEvent.FirstToken ->
            if (event.requestId != s.activeRequestId) s else s.copy(firstTokenArrived = true)

        is CinematicEvent.AnswerCompleted ->
            if (event.requestId != s.activeRequestId) s
            else s.copy(firstTokenArrived = true, answerCompleted = true)

        is CinematicEvent.RequestFailed ->
            if (event.requestId != s.activeRequestId) s else backHome(s, nowMs)

        is CinematicEvent.RequestCancelled ->
            if (event.requestId != s.activeRequestId) s else backHome(s, nowMs)

        CinematicEvent.Skip ->
            if (s.state.isActiveCinematic) s.copy(
                state = if (s.orbitSeed == s.homeSeed) CinematicState.IDLE_ORBIT else CinematicState.NEW_ORBIT,
                enteredAtMs = nowMs,
            ) else s

        CinematicEvent.ReturnHome -> backHome(s, nowMs).copy(activeRequestId = null)

        is CinematicEvent.EnterOrbit ->
            if (event.orbitSeed == s.orbitSeed && !s.state.isActiveCinematic) s
            else s.copy(
                state = if (event.orbitSeed == s.homeSeed) CinematicState.IDLE_ORBIT else CinematicState.NEW_ORBIT,
                enteredAtMs = nowMs,
                previousSeed = s.orbitSeed,
                orbitSeed = event.orbitSeed,
                activeRequestId = null,
                firstTokenArrived = false,
                answerCompleted = false,
            )

        CinematicEvent.HorizonEntry ->
            if (s.state.isActiveCinematic) s
            // The zoom's pull toward the horizon was the approach; the wormhole takes over from it.
            else if (s.reducedMotion || s.recovering) backHome(s, nowMs).copy(activeRequestId = null)
            else s.copy(
                state = CinematicState.WORMHOLE_TRANSIT,
                enteredAtMs = nowMs,
                mode = CinematicMode.FULL,
                previousSeed = s.orbitSeed,
                orbitSeed = s.homeSeed,
                activeRequestId = null,
                firstTokenArrived = false,
                answerCompleted = false,
            )

        CinematicEvent.Pause -> if (s.paused) s else s.copy(paused = true, pausedAtMs = nowMs)

        CinematicEvent.Resume ->
            if (!s.paused) s
            // Shift the entry time by the paused duration so timed states continue smoothly.
            else s.copy(paused = false, enteredAtMs = s.enteredAtMs + (nowMs - s.pausedAtMs))

        is CinematicEvent.ReducedMotionChanged ->
            if (event.enabled == s.reducedMotion) s
            else if (event.enabled) settle(s.copy(reducedMotion = true), nowMs)
            else s.copy(reducedMotion = false)

        CinematicEvent.RendererLost -> s.copy(recovering = true)

        CinematicEvent.RendererRecovered ->
            if (!s.recovering) s else settle(s.copy(recovering = false), nowMs)
    }

    /** Advances timed states. Call every frame (render thread) or whenever time passes. */
    fun tick(s: CinematicSnapshot, nowMs: Long): CinematicSnapshot {
        if (s.paused || !s.state.isTimed) return s
        var cur = s
        // Loop so a long frame gap (e.g. after a hitch) never leaves us mid-sequence for an extra frame.
        repeat(4) {
            val d = CinematicSnapshot.durationOf(cur.state, cur.mode)
            if (!cur.state.isTimed || nowMs - cur.enteredAtMs < d) return cur
            val n = next(cur.state, cur.mode)
            // A passage that leads home (horizon entry) settles into the home orbit itself.
            val settled = if (n == CinematicState.NEW_ORBIT && cur.orbitSeed == cur.homeSeed) CinematicState.IDLE_ORBIT else n
            cur = cur.copy(state = settled, enteredAtMs = cur.enteredAtMs + d)
        }
        return cur
    }

    private fun next(state: CinematicState, mode: CinematicMode): CinematicState = when (state) {
        CinematicState.QUESTION_RECEIVED -> CinematicState.GRAVITATIONAL_APPROACH
        CinematicState.GRAVITATIONAL_APPROACH ->
            if (mode == CinematicMode.SHORT) CinematicState.ANSWER_EMERGENCE else CinematicState.WORMHOLE_TRANSIT
        CinematicState.WORMHOLE_TRANSIT -> CinematicState.ANSWER_EMERGENCE
        CinematicState.ANSWER_EMERGENCE -> CinematicState.NEW_ORBIT
        else -> state
    }

    private fun onQuestion(s: CinematicSnapshot, e: CinematicEvent.QuestionSubmitted, nowMs: Long): CinematicSnapshot {
        if (e.requestId == s.activeRequestId) return s // duplicate delivery
        val base = s.copy(
            activeRequestId = e.requestId,
            firstTokenArrived = false,
            answerCompleted = false,
        )
        // A cinematic is already in flight (repeated submit / retry): adopt the new request, don't restart the tunnel.
        if (s.state.isActiveCinematic) return base
        // Reduced motion or cinematic turned off: cut straight to the new orbit; the renderer cross-fades.
        if (s.reducedMotion || e.mode == CinematicMode.OFF || s.recovering) {
            return base.copy(
                state = CinematicState.NEW_ORBIT,
                enteredAtMs = nowMs,
                previousSeed = s.orbitSeed,
                orbitSeed = e.orbitSeed,
                mode = e.mode,
            )
        }
        return base.copy(
            state = CinematicState.QUESTION_RECEIVED,
            enteredAtMs = nowMs,
            mode = e.mode,
            previousSeed = s.orbitSeed,
            orbitSeed = e.orbitSeed,
        )
    }

    private fun backHome(s: CinematicSnapshot, nowMs: Long) = s.copy(
        state = CinematicState.IDLE_ORBIT,
        enteredAtMs = nowMs,
        previousSeed = s.orbitSeed,
        orbitSeed = s.homeSeed,
        activeRequestId = s.activeRequestId,
        firstTokenArrived = false,
        answerCompleted = false,
    )

    /** Jumps any in-flight cinematic to its calm end state. */
    private fun settle(s: CinematicSnapshot, nowMs: Long): CinematicSnapshot =
        if (s.state.isActiveCinematic) s.copy(state = CinematicState.NEW_ORBIT, enteredAtMs = nowMs) else s
}
