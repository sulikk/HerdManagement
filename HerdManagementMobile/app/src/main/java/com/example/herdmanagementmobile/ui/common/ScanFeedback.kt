package com.example.herdmanagementmobile.ui.common

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * Sygnał odczytu kolczyka: krótki dźwięk i wibracja. Rolnik w oborze często nie patrzy
 * w ekran — po sygnale wie, że może zabrać telefon od kolczyka.
 *
 * Wibracja korzysta z haptyki widoku, więc nie wymaga uprawnienia `VIBRATE`.
 */
class ScanFeedback internal constructor(private val view: View) {

    private val tones: ToneGenerator? =
        runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, VOLUME) }.getOrNull()

    /** Odczyt udany — sztuka rozpoznana albo dopisana do listy. */
    fun success() {
        tones?.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.LONG_PRESS
            },
        )
    }

    /** Odczyt przyjęty, ale wymaga uwagi (np. kolczyk już zeskanowany, sztuka spoza stada). */
    fun warning() {
        tones?.startTone(ToneGenerator.TONE_PROP_BEEP2, 220)
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.REJECT
            } else {
                HapticFeedbackConstants.LONG_PRESS
            },
        )
    }

    internal fun release() {
        tones?.release()
    }

    private companion object {
        const val VOLUME = 80
    }
}

@Composable
fun rememberScanFeedback(): ScanFeedback {
    val view = LocalView.current
    val feedback = remember(view) { ScanFeedback(view) }
    DisposableEffect(feedback) { onDispose { feedback.release() } }
    return feedback
}
