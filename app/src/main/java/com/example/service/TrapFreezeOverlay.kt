package com.example.service

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.example.R

/**
 * Full-screen WindowManager TYPE_APPLICATION_OVERLAY freeze screen shown during Trap Auto Wipe.
 *
 * - Pure obsidian black screen with HERO shield, gold spinner, "Unlocking...", "Verifying credentials..."
 * - Zero buttons.
 * - Does NOT use FLAG_NOT_TOUCHABLE -> consumes ALL touch and swipe input.
 * - Does NOT use FLAG_NOT_FOCUSABLE -> intercepts Back / Home / Recents key events where allowed.
 * - Keeps Settings App Info -> Storage -> Clear storage -> Delete hidden from the thief.
 */
object TrapFreezeOverlay {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var freezeView: View? = null
    private var windowManager: WindowManager? = null

    private var instantCurtainView: View? = null
    private var curtainWindowManager: WindowManager? = null
    private var curtainTimeoutRunnable: Runnable? = null

    @Volatile
    var isShowing: Boolean = false
        private set

    fun show(context: Context) {
        val appContext = context.applicationContext
        runOnMain {
            if (isShowing && freezeView != null) return@runOnMain
            if (!Settings.canDrawOverlays(appContext)) return@runOnMain

            val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                ?: return@runOnMain

            val view = buildFreezeView(appContext, showSpinner = true)
            val params = buildOverlayParams(interceptKeys = true)

            runCatching {
                wm.addView(view, params)
                windowManager = wm
                freezeView = view
                isShowing = true
            }
        }
    }

    fun hide() {
        runOnMain {
            val view = freezeView
            val wm = windowManager
            freezeView = null
            windowManager = null
            isShowing = false
            if (view != null && wm != null) {
                runCatching { wm.removeViewImmediate(view) }
            }
        }
    }

    /**
     * Temporarily removes the freeze overlay ONLY for a last-resort coordinate gesture tap,
     * waits [preTapDelayMs] (150ms), runs [performGesture], and immediately restores the overlay.
     */
    fun runWithTemporaryHideForGesture(
        context: Context,
        preTapDelayMs: Long = 150L,
        performGesture: (onDone: () -> Unit) -> Unit
    ) {
        val appContext = context.applicationContext
        val wasShowing = isShowing
        hide()
        mainHandler.postDelayed({
            performGesture {
                if (wasShowing) {
                    show(appContext)
                }
            }
        }, preTapDelayMs)
    }

    /**
     * Instant lightweight native overlay shown at the moment HeroLockService detects a locked app
     * so there is ZERO black-screen delay while LockScreenActivity inflates Compose.
     */
    fun showInstantLockCurtain(context: Context) {
        val appContext = context.applicationContext
        runOnMain {
            if (isShowing) return@runOnMain
            if (instantCurtainView != null) return@runOnMain
            if (!Settings.canDrawOverlays(appContext)) return@runOnMain

            val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                ?: return@runOnMain

            val view = buildFreezeView(appContext, showSpinner = false)
            val params = buildOverlayParams(interceptKeys = false)

            runCatching {
                wm.addView(view, params)
                curtainWindowManager = wm
                instantCurtainView = view

                // Safety auto-dismiss if LockScreenActivity takes unusually long
                curtainTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                val timeout = Runnable { hideInstantLockCurtain() }
                curtainTimeoutRunnable = timeout
                mainHandler.postDelayed(timeout, 1200L)
            }
        }
    }

    fun hideInstantLockCurtain() {
        runOnMain {
            curtainTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            curtainTimeoutRunnable = null
            val view = instantCurtainView
            val wm = curtainWindowManager
            instantCurtainView = null
            curtainWindowManager = null
            if (view != null && wm != null) {
                runCatching { wm.removeViewImmediate(view) }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun buildOverlayParams(interceptKeys: Boolean): WindowManager.LayoutParams {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }

        // Deliberately NO FLAG_NOT_TOUCHABLE so the overlay consumes all touches & swipes.
        // Deliberately NO FLAG_NOT_FOCUSABLE when interceptKeys=true so Back key is intercepted.
        var flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_FULLSCREEN or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON

        if (!interceptKeys) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }

        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            flags,
            PixelFormat.OPAQUE
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun buildFreezeView(context: Context, showSpinner: Boolean): View {
        val root = object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                return when (event.keyCode) {
                    KeyEvent.KEYCODE_BACK,
                    KeyEvent.KEYCODE_HOME,
                    KeyEvent.KEYCODE_APP_SWITCH,
                    KeyEvent.KEYCODE_MENU,
                    KeyEvent.KEYCODE_SEARCH -> true
                    else -> super.dispatchKeyEvent(event)
                }
            }

            override fun onTouchEvent(event: MotionEvent?): Boolean {
                // Consume every single touch and swipe gesture
                return true
            }

            override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean {
                return true
            }
        }.apply {
            setBackgroundColor(Color.parseColor("#09090B"))
            isClickable = true
            isFocusable = true
            isFocusableInTouchMode = true
            isLongClickable = true
            requestFocus()
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            val pad = dp(context, 32)
            setPadding(pad, pad, pad, pad)
        }

        val shield = ImageView(context).apply {
            setImageResource(R.drawable.ic_hero_shield)
            scaleType = ImageView.ScaleType.CENTER_CROP
            val sz = dp(context, 84)
            layoutParams = LinearLayout.LayoutParams(sz, sz)
        }
        container.addView(shield)

        if (showSpinner) {
            val spinner = ProgressBar(context).apply {
                isIndeterminate = true
                indeterminateTintList = ColorStateList.valueOf(Color.parseColor("#D4AF37"))
                val sz = dp(context, 52)
                layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                    topMargin = dp(context, 28)
                }
            }
            container.addView(spinner)

            val title = TextView(context).apply {
                text = "Unlocking..."
                setTextColor(Color.parseColor("#F7F5F0"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(context, 20)
                }
            }
            container.addView(title)

            val subtitle = TextView(context).apply {
                text = "Verifying credentials..."
                setTextColor(Color.parseColor("#9BA1AE"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(context, 6)
                }
            }
            container.addView(subtitle)
        } else {
            val title = TextView(context).apply {
                text = "HERO Protected"
                setTextColor(Color.parseColor("#D4AF37"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(context, 14)
                }
            }
            container.addView(title)
        }

        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        )
        root.addView(container, lp)
        return root
    }

    private fun dp(context: Context, value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
