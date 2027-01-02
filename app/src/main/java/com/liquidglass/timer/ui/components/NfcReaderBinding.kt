package com.liquidglass.timer.ui.components

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.nfc.NfcAdapter
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.liquidglass.timer.alarm.mission.NfcMissionHelper
import com.liquidglass.timer.alarm.mission.NfcObservation
import com.liquidglass.timer.alarm.mission.NfcReaderSession
import com.liquidglass.timer.alarm.mission.ReaderState

internal data class ReaderControls(
    val state: ReaderState,
    val locked: Boolean = false,
    val message: String? = null,
    val action: String? = null,
    val perform: () -> Unit = {}
)

/** Bind exactly one visible sheet or ringing episode. A broadcast only rechecks system state. */
@Composable
internal fun rememberNfcReader(
    visible: Boolean,
    onObservation: (NfcObservation) -> Unit = {},
    onRead: (String) -> Boolean
): ReaderControls {
    if (!visible) return ReaderControls(ReaderState.PAUSED)
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
        ?: return ReaderControls(ReaderState.FAILED, message = "NFC 화면을 시작할 수 없습니다")
    val view = LocalView.current
    val keyguard = remember(activity) { activity.getSystemService(KeyguardManager::class.java) }
    fun locked() = keyguard?.isDeviceLocked == true || keyguard?.isKeyguardLocked == true
    var isLocked by remember(activity) { mutableStateOf(locked()) }
    var state by remember(activity) { mutableStateOf(ReaderState.PAUSED) }
    var notice by remember(activity) { mutableStateOf<String?>(null) }
    val observe by rememberUpdatedState(onObservation)
    val read by rememberUpdatedState(onRead)
    val session = remember(activity) {
        val handler = Handler(Looper.getMainLooper())
        NfcReaderSession(
            reader = NfcMissionHelper.reader(activity),
            schedule = { delay, task -> handler.postDelayed({ task() }, delay) },
            cancelRetry = { handler.removeCallbacksAndMessages(null) },
            onState = { next ->
                state = next
                isLocked = locked()
                when (next) {
                    ReaderState.LISTENING -> observe(if (isLocked) NfcObservation.LOCKED else NfcObservation.WAITING)
                    ReaderState.UNSUPPORTED -> observe(NfcObservation.UNSUPPORTED)
                    ReaderState.OFF -> observe(NfcObservation.OFF)
                    ReaderState.READER_OFF -> observe(NfcObservation.READER_OFF)
                    ReaderState.FAILED -> observe(NfcObservation.FAILED)
                    ReaderState.PAUSED -> Unit
                }
            },
            onTag = { uid ->
                if (uid.isBlank()) {
                    notice = "태그 식별 정보를 읽지 못했습니다. 떼었다 다시 대세요."
                    observe(NfcObservation.EMPTY)
                    false
                } else {
                    notice = null
                    read(uid)
                }
            }
        )
    }
    val live = remember(session) { mutableStateOf(true) }
    DisposableEffect(session) {
        onDispose { live.value = false }
    }
    LifecycleResumeEffect(session, view) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                notice = null
                session.refresh()
            }
        }
        val filter = IntentFilter().apply {
            addAction(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_UNLOCKED)
        }
        // All four actions are protected system broadcasts, including the NFC system app.
        val registered = runCatching {
            ContextCompat.registerReceiver(activity, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        }.isSuccess
        val focus = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
            if (focused) session.refresh()
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(focus)
        session.resume()
        onPauseOrDispose {
            session.pause()
            if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnWindowFocusChangeListener(focus)
            if (registered) runCatching { activity.unregisterReceiver(receiver) }
        }
    }
    val off = state == ReaderState.OFF || state == ReaderState.READER_OFF
    val message = when (state) {
        ReaderState.PAUSED -> "NFC 준비 중"
        ReaderState.UNSUPPORTED -> "이 기기에서는 NFC를 사용할 수 없습니다"
        ReaderState.OFF -> "NFC가 꺼져 있습니다"
        ReaderState.READER_OFF -> "NFC 태그 읽기가 꺼져 있습니다"
        ReaderState.FAILED -> "리더를 시작하지 못해 자동으로 재시도 중입니다"
        ReaderState.LISTENING -> if (isLocked) "인식되지 않으면 잠금을 풀고 다시 대세요." else null
    }
    val action = when {
        state == ReaderState.UNSUPPORTED || state == ReaderState.PAUSED -> null
        off -> "NFC 설정 열기"
        isLocked -> "잠금 해제 후 다시 읽기"
        else -> "리더 다시 시작"
    }
    return ReaderControls(state, isLocked, notice ?: message, action) {
        notice = null
        when {
            off -> runCatching { activity.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }
                .onFailure { notice = "NFC 설정을 열지 못했습니다" }
            locked() && keyguard != null -> {
                val callback = object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        // Authentication restores polling only. Never accept it as a tag.
                        if (!live.value) return
                        notice = null
                        session.refresh()
                    }
                    override fun onDismissCancelled() {
                        if (!live.value) return
                        observe(NfcObservation.UNLOCK_CANCELLED)
                        notice = "잠금 해제를 취소했습니다. NFC 태그가 필요합니다."
                    }
                    override fun onDismissError() {
                        if (!live.value) return
                        observe(NfcObservation.UNLOCK_FAILED)
                        notice = "잠금을 해제하지 못했습니다. 다시 시도하세요."
                    }
                }
                runCatching { keyguard.requestDismissKeyguard(activity, callback) }
                    .onFailure { callback.onDismissError() }
            }
            else -> session.refresh()
        }
    }
}
