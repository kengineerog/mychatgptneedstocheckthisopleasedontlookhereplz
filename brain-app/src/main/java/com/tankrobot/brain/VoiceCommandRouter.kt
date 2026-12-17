package com.tankrobot.brain

/** Restricted voice intents: no drive, arm, reset-E-stop, or arbitrary tool syntax. */
object VoiceCommandRouter {
    enum class Intent { STATUS, STOP, PAUSE, RETURN_GUIDE, UNKNOWN }
    fun parse(text: String): Intent {
        val s = text.lowercase().trim()
        return when {
            s == "stop" || s.contains("emergency stop") || s.contains("stop the robot") -> Intent.STOP
            s.contains("pause autonomy") || s == "pause" -> Intent.PAUSE
            s.contains("return home") || s.contains("go home") -> Intent.RETURN_GUIDE
            s.contains("status") || s.contains("how are you") -> Intent.STATUS
            else -> Intent.UNKNOWN
        }
    }
}
