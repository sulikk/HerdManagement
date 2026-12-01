package com.example.herdmanagementmobile.ui.screens.nfc

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.example.herdmanagementmobile.domain.validation.EarTag

/**
 * Włącza tryb czytnika NFC na czas obecności na ekranie. Odczytany numer kolczyka trafia
 * do [onEarTag], a znacznik bez numeru — do [onUnreadable]; obie funkcje są wywoływane
 * w wątku interfejsu.
 *
 * Nic nie robi, gdy telefon nie ma NFC albo moduł jest wyłączony — ekran korzystający
 * z odczytu seryjnego działa wtedy dalej na samym aparacie.
 */
@Composable
internal fun NfcEarTagReader(
    onEarTag: (String) -> Unit,
    onUnreadable: () -> Unit = {},
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val adapter = remember(context) { NfcAdapter.getDefaultAdapter(context) }
    val currentOnEarTag by rememberUpdatedState(onEarTag)
    val currentOnUnreadable by rememberUpdatedState(onUnreadable)

    DisposableEffect(activity, adapter) {
        if (activity == null || adapter == null || !adapter.isEnabled) {
            return@DisposableEffect onDispose { }
        }
        val callback = NfcAdapter.ReaderCallback { tag ->
            val earTag = extractEarTagPayload(tag)
            activity.runOnUiThread {
                if (earTag != null) currentOnEarTag(earTag) else currentOnUnreadable()
            }
        }
        adapter.enableReaderMode(activity, callback, READER_FLAGS, null)
        onDispose { adapter.disableReaderMode(activity) }
    }
}

internal const val READER_FLAGS = NfcAdapter.FLAG_READER_NFC_A or
    NfcAdapter.FLAG_READER_NFC_B or
    NfcAdapter.FLAG_READER_NFC_F or
    NfcAdapter.FLAG_READER_NFC_V or
    NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK

/**
 * Odczytuje numer kolczyka ze znacznika: najpierw z rekordu tekstowego NDEF, a gdy go
 * brak — z identyfikatora UID w zapisie szesnastkowym lub dziesiętnym.
 */
internal fun extractEarTagPayload(tag: Tag): String? {
    Ndef.get(tag)?.let { ndef ->
        try {
            ndef.connect()
            ndef.ndefMessage?.records?.forEach { record ->
                parseTextRecord(record)?.let { text ->
                    EarTag.parseBarcode(text)?.let { return it }
                }
            }
        } catch (_: Exception) {
            // Błąd odczytu NDEF — zastosowanie identyfikatora UID znacznika.
        } finally {
            runCatching { ndef.close() }
        }
    }

    val uidHex = tag.id.joinToString("") { "%02X".format(it) }
    EarTag.parseBarcode(uidHex)?.let { return it }

    val uidDecimal = tag.id.fold(0L) { acc, b -> acc * 256L + (b.toInt() and 0xFF) }
    EarTag.parseBarcode(uidDecimal.toString())?.let { return it }
    EarTag.parseBarcode(uidDecimal.toString().padStart(15, '0'))?.let { return it }

    return null
}

private fun parseTextRecord(record: NdefRecord): String? {
    if (record.tnf != NdefRecord.TNF_WELL_KNOWN ||
        !record.type.contentEquals(NdefRecord.RTD_TEXT)
    ) return null
    val payload = record.payload
    if (payload.isEmpty()) return null
    val languageLength = payload[0].toInt() and 0x3F
    val textStart = 1 + languageLength
    if (textStart > payload.size) return null
    return String(payload, textStart, payload.size - textStart, Charsets.UTF_8)
}

internal fun Context.findActivity(): Activity? {
    var ctx: Context = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
