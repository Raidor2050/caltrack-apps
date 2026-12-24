package com.raiyan.caltrack.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager

/** Edge-to-edge window setup and inset helpers (API 30+ WindowInsets, legacy flags on 26–29). */
object EdgeToEdge {
    /** Transparent status/nav bars, content drawn behind them, bar icons matching the theme. */
    @Suppress("DEPRECATION")
    fun setup(activity: Activity, lightBars: Boolean = !Theme.isDark(activity)) {
        val w = activity.window
        w.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        w.statusBarColor = Color.TRANSPARENT
        w.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 28) {
            w.attributes = w.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        }
        if (Build.VERSION.SDK_INT >= 29) { w.isNavigationBarContrastEnforced = false; w.isStatusBarContrastEnforced = false }
        w.decorView.setBackgroundColor(Theme.c(activity).bg)
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false)
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            w.insetsController?.setSystemBarsAppearance(if (lightBars) mask else 0, mask)
        } else {
            var f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            if (lightBars) f = f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            w.decorView.systemUiVisibility = f
        }
    }

    /** System bar (+ cutout) insets as a Rect (left, top, right, bottom). */
    @Suppress("DEPRECATION")
    fun bars(insets: WindowInsets?, out: Rect = Rect()): Rect {
        if (insets == null) { out.set(0, 0, 0, 0); return out }
        if (Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            out.set(i.left, i.top, i.right, i.bottom)
        } else out.set(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
        return out
    }

    /** Keyboard height (0 when hidden; API 30+ only, older returns 0 and relies on adjustResize). */
    fun ime(insets: WindowInsets?): Int =
        if (insets != null && Build.VERSION.SDK_INT >= 30) insets.getInsets(WindowInsets.Type.ime()).bottom else 0

    /** Current bar insets of the window hosting [view] (zeros before attach). */
    fun current(view: View): Rect = bars(view.rootWindowInsets)

    /**
     * Pads [view] by the system bar insets on the chosen sides (on top of its original padding).
     * With [ime] the bottom also grows for the keyboard.
     */
    fun applyInsets(view: View, top: Boolean = true, bottom: Boolean = true, sides: Boolean = true, ime: Boolean = false) {
        val l0 = view.paddingLeft; val t0 = view.paddingTop; val r0 = view.paddingRight; val b0 = view.paddingBottom
        val rect = Rect()
        view.setOnApplyWindowInsetsListener { v, insets ->
            bars(insets, rect)
            val kb = if (ime) ime(insets) else 0
            v.setPadding(
                l0 + if (sides) rect.left else 0, t0 + if (top) rect.top else 0,
                r0 + if (sides) rect.right else 0, b0 + maxOf(if (bottom) rect.bottom else 0, kb)
            )
            insets
        }
        if (view.isAttachedToWindow) view.requestApplyInsets()
        else view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { v.removeOnAttachStateChangeListener(this); v.requestApplyInsets() }
            override fun onViewDetachedFromWindow(v: View) {}
        })
    }

    /** Same as [applyInsets] but grows margins (view must have MarginLayoutParams). */
    fun applyInsetsAsMargin(view: View, top: Boolean = false, bottom: Boolean = true) {
        val lp0 = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val t0 = lp0.topMargin; val b0 = lp0.bottomMargin
        val rect = Rect()
        view.setOnApplyWindowInsetsListener { v, insets ->
            bars(insets, rect)
            val lp = v.layoutParams as ViewGroup.MarginLayoutParams
            lp.topMargin = t0 + if (top) rect.top else 0
            lp.bottomMargin = b0 + if (bottom) rect.bottom else 0
            v.layoutParams = lp
            insets
        }
        view.requestApplyInsets()
    }
}
