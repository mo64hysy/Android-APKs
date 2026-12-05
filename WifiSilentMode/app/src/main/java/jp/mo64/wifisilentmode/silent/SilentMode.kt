package jp.mo64.wifisilentmode.silent

import android.content.Context
import android.media.AudioManager
import jp.mo64.wifisilentmode.data.ModeAction

object SilentMode {
    fun apply(c: Context, action: ModeAction): Boolean {
        if (action == ModeAction.NONE) return false
        val audio = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val target = when (action) {
            ModeAction.NORMAL -> AudioManager.RINGER_MODE_NORMAL
            ModeAction.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
            ModeAction.SILENT -> AudioManager.RINGER_MODE_SILENT
            ModeAction.NONE -> return false
        }
        return try {
            if (audio.ringerMode != target) audio.ringerMode = target
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun label(c: Context): String = when ((c.getSystemService(Context.AUDIO_SERVICE) as AudioManager).ringerMode) {
        AudioManager.RINGER_MODE_NORMAL -> "通知オン（通常モード）"
        AudioManager.RINGER_MODE_VIBRATE -> "バイブ"
        else -> "ミュート"
    }
}
