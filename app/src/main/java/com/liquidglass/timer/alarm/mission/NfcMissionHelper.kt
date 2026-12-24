package com.liquidglass.timer.alarm.mission

import android.app.Activity
import android.content.Context
import android.nfc.NfcAdapter
import android.nfc.Tag
import java.util.Locale

/**
 * Wraps Android's NfcAdapter.enableReaderMode so any NFC tag (NTAG stickers,
 * transit cards, keycards) can be registered in AlarmEditor or scanned right
 * over the lockscreen in AlarmRingingActivity.
 */
object NfcMissionHelper {

    private const val READER_FLAGS =
        NfcAdapter.FLAG_READER_NFC_A or
            NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or
            NfcAdapter.FLAG_READER_NFC_V or
            NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK

    fun isNfcSupported(context: Context): Boolean {
        return runCatching { NfcAdapter.getDefaultAdapter(context) != null }.getOrDefault(false)
    }

    fun isNfcEnabled(context: Context): Boolean {
        return runCatching { NfcAdapter.getDefaultAdapter(context)?.isEnabled == true }.getOrDefault(false)
    }

    fun enableReaderMode(activity: Activity, onTagUidRead: (String) -> Unit): Boolean {
        val adapter = runCatching { NfcAdapter.getDefaultAdapter(activity) }.getOrNull() ?: return false
        return try {
            adapter.enableReaderMode(
                activity,
                { tag: Tag? ->
                    val bytes = tag?.id ?: return@enableReaderMode
                    if (bytes.isNotEmpty()) {
                        val uid = formatUid(bytes)
                        activity.runOnUiThread { onTagUidRead(uid) }
                    }
                },
                READER_FLAGS,
                null
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    fun disableReaderMode(activity: Activity) {
        try {
            NfcAdapter.getDefaultAdapter(activity)?.disableReaderMode(activity)
        } catch (_: Exception) {
        }
    }

    fun formatUid(bytes: ByteArray): String {
        return bytes.joinToString(":") { b ->
            String.format(Locale.US, "%02X", b.toInt() and 0xFF)
        }
    }

    fun matchesExpectedUid(scannedUid: String, expectedUid: String?): Boolean {
        if (expectedUid.isNullOrBlank()) return true
        return scannedUid.equals(expectedUid.trim(), ignoreCase = true)
    }
}
