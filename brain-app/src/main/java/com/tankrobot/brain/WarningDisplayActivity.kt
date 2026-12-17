package com.tankrobot.brain

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Full-screen, slow-pulse warning display.
 * Opening this Activity pauses CameraPreviewActivity; its onPause() releases Camera2/Camera1
 * before WarningManager asks Android for torch access.
 */
class WarningDisplayActivity : Activity() {
    private lateinit var root: LinearLayout
    private lateinit var messageView: TextView
    private lateinit var torchView: TextView
    private var animator: ValueAnimator? = null
    private var torchAvailable = false
    private var torchEnabled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = this
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
        )
        window.attributes = window.attributes.apply { screenBrightness = 0.65f }
        window.decorView.systemUiVisibility =
            (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
        buildUi(intent.getStringExtra(EXTRA_MESSAGE) ?: "Robot warning")
        startSlowScreenPulse()
    }

    private fun buildUi(message: String) {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(30), dp(28), dp(30))
            setBackgroundColor(Color.rgb(125, 35, 16))
        }

        val heading = TextView(this).apply {
            text = "TANK ROBOT  /  WARNING"
            textSize = 13f
            letterSpacing = 0.12f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        root.addView(heading, LinearLayout.LayoutParams(-1, -2))

        messageView = TextView(this).apply {
            text = message
            textSize = 27f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            setPadding(0, dp(34), 0, dp(34))
        }
        root.addView(messageView, LinearLayout.LayoutParams(-1, -2))

        torchView = TextView(this).apply {
            text = "RELEASING CAMERA FOR WARNING LIGHT…"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        root.addView(torchView, LinearLayout.LayoutParams(-1, -2))

        val footer = TextView(this).apply {
            text = "WARNING DISPLAY • AUTOMATICALLY ENDS WITHIN 10 SECONDS"
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(0xFFFFE0C2.toInt())
            setPadding(0, dp(34), 0, 0)
        }
        root.addView(footer, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }

    private fun startSlowScreenPulse() {
        animator?.cancel()
        animator = ValueAnimator.ofObject(
            ArgbEvaluator(),
            Color.rgb(105, 28, 12),
            Color.rgb(198, 83, 18)
        ).apply {
            duration = 1900L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { root.setBackgroundColor(it.animatedValue as Int) }
            start()
        }
    }

    private fun updateMessage(value: String) {
        if (::messageView.isInitialized) messageView.text = value
    }

    private fun updateTorchStatus(available: Boolean, enabled: Boolean) {
        torchAvailable = available
        torchEnabled = enabled
        if (!::torchView.isInitialized) return
        torchView.text = when {
            !available -> "SCREEN WARNING ACTIVE • CAMERA TORCH UNAVAILABLE"
            enabled -> "SCREEN + CAMERA TORCH WARNING ACTIVE"
            else -> "SCREEN WARNING ACTIVE • TORCH PAUSED"
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        updateMessage(intent.getStringExtra(EXTRA_MESSAGE) ?: "Robot warning")
    }

    override fun onBackPressed() {
        // The approved warning is time-limited and should remain visible for its full duration.
    }

    override fun onDestroy() {
        animator?.cancel()
        animator = null
        if (current === this) current = null
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val EXTRA_MESSAGE = "warning_message"
        private val mainHandler = Handler(Looper.getMainLooper())
        @Volatile private var current: WarningDisplayActivity? = null

        fun show(context: Context, message: String) {
            val active = current
            if (active != null) {
                mainHandler.post { active.updateMessage(message) }
                return
            }
            val intent = Intent(context, WarningDisplayActivity::class.java).apply {
                putExtra(EXTRA_MESSAGE, message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            try { context.startActivity(intent) } catch (_: Exception) { }
        }

        fun setTorchStatus(available: Boolean, enabled: Boolean) {
            val active = current ?: return
            mainHandler.post { active.updateTorchStatus(available, enabled) }
        }

        fun dismiss() {
            val active = current ?: return
            mainHandler.post { if (!active.isFinishing) active.finish() }
        }
    }
}
