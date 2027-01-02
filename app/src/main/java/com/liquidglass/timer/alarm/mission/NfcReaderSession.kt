package com.liquidglass.timer.alarm.mission

/** Only these observations may be saved with the wake log. Never store a scanned ID here. */
enum class NfcObservation(val label: String) {
    WAITING("태그 수신 없음"),
    LOCKED("잠금 중 · 태그 수신 없음"),
    OFF("NFC 꺼짐"),
    READER_OFF("태그 읽기 꺼짐"),
    UNSUPPORTED("NFC 미지원"),
    FAILED("리더 시작 실패"),
    EMPTY("태그 식별 불가"),
    DIFFERENT("다른 태그 감지"),
    MATCHED("태그 일치"),
    DISMISS_FAILED("알람 해제 요청 실패"),
    UNLOCK_CANCELLED("잠금 해제 취소"),
    UNLOCK_FAILED("잠금 해제 요청 실패")
}

internal enum class ReaderState { PAUSED, UNSUPPORTED, OFF, READER_OFF, FAILED, LISTENING }

internal interface NfcReader {
    fun start(onRead: (String) -> Unit): ReaderState
    fun stop()
}

/** Main-thread only. A callback queued before pause/replacement belongs to the previous session. */
internal class NfcReaderSession(
    private val reader: NfcReader,
    private val schedule: (Long, () -> Unit) -> Unit,
    private val cancelRetry: () -> Unit,
    private val onState: (ReaderState) -> Unit,
    private val onTag: (String) -> Boolean
) {
    private var generation = 0L
    private var active = false
    private var completed = false
    private var retry = 0
    private var requested = false

    fun resume() {
        active = true
        refresh()
    }

    fun pause() {
        active = false
        release()
        onState(ReaderState.PAUSED)
    }

    fun refresh() {
        if (!active || completed) return
        retry = 0
        arm()
    }

    private fun release() {
        generation++
        cancelRetry()
        if (requested) reader.stop()
        requested = false
    }

    private fun arm() {
        release()
        val token = generation
        val state = reader.start { uid ->
            if (active && token == generation && requested && !completed) {
                cancelRetry()
                if (onTag(uid)) {
                    completed = true
                    release()
                }
            }
        }
        requested = state == ReaderState.LISTENING
        if (state == ReaderState.FAILED) reader.stop()
        onState(state)
        val delay = when {
            state == ReaderState.FAILED -> retryDelays[retry.coerceAtMost(retryDelays.lastIndex)]
            // Android can silently ignore an early request before it sees the foreground UID.
            state == ReaderState.LISTENING && retry == 0 -> 1500L
            else -> return
        }
        retry++
        schedule(delay) {
            if (token == generation && active && !completed) arm()
        }
    }

    private companion object {
        val retryDelays = longArrayOf(500, 1500, 3000, 8000, 15000)
    }
}

/** Keyguard state is advisory. Only an actual non-empty tag can complete a live mission. */
internal fun checkNfcTag(scanned: String, expected: String?): NfcObservation = when {
    scanned.isBlank() -> NfcObservation.EMPTY
    NfcMissionHelper.matchesExpectedUid(scanned, expected) -> NfcObservation.MATCHED
    else -> NfcObservation.DIFFERENT
}
