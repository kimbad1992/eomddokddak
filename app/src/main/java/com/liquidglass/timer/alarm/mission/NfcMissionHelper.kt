package com.liquidglass.timer.alarm.mission

import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.nfc.NfcAdapter
import android.nfc.Tag
import java.util.Locale

/** Reader mode may be requested over keyguard. Actual polling is controlled by Android. */
object NfcMissionHelper {

    private const val READER_FLAGS =
        NfcAdapter.FLAG_READER_NFC_A or
            NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or
            NfcAdapter.FLAG_READER_NFC_V or
            NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK

    internal fun reader(activity: Activity): NfcReader = object : NfcReader {
        private var adapter: NfcAdapter? = null

        override fun start(onRead: (String) -> Unit): ReaderState {
            if (!activity.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC)) {
                return ReaderState.UNSUPPORTED
            }
            return try {
                val current = NfcAdapter.getDefaultAdapter(activity) ?: return ReaderState.FAILED
                if (!current.isEnabled) return ReaderState.OFF
                if (Build.VERSION.SDK_INT >= 35 && current.isReaderOptionSupported &&
                    !current.isReaderOptionEnabled) return ReaderState.READER_OFF
                adapter = current
                current.enableReaderMode(activity, { tag: Tag? ->
                    val uid = tag?.id?.let(::formatUid).orEmpty()
                    activity.runOnUiThread { onRead(uid) }
                }, READER_FLAGS, null)
                ReaderState.LISTENING
            } catch (_: Exception) {
                ReaderState.FAILED
            }
        }

        override fun stop() {
            runCatching { adapter?.disableReaderMode(activity) }
            adapter = null
        }
    }

    fun formatUid(bytes: ByteArray): String {
        return bytes.joinToString(":") { b ->
            String.format(Locale.US, "%02X", b.toInt() and 0xFF)
        }
    }

    fun matchesExpectedUid(scannedUid: String, expectedUid: String?): Boolean {
        if (scannedUid.isBlank()) return false
        if (expectedUid.isNullOrBlank()) return true
        return scannedUid.equals(expectedUid.trim(), ignoreCase = true)
    }
}
