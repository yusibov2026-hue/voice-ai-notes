package com.ejemplo.hnopls.theme

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import com.ejemplo.hnopls.model.AccentPalette
import com.ejemplo.hnopls.model.AccentPalettes
import com.ejemplo.hnopls.model.AppSettings
import com.ejemplo.hnopls.model.ThemeMode

class ThemeTokens(
    val isDark: Boolean,
    val palette: AccentPalette
) {
    val accentStart: Int = palette.startColor
    val accentEnd: Int = palette.endColor
    val accentPrimary: Int = if (isDark) palette.darkAccent else palette.startColor
    val accentSoft: Int = withAlpha(accentPrimary, if (isDark) 0x2E else 0x18)

    val bgCanvas: Int = if (isDark) 0xFF121411.toInt() else 0xFFFAFBF9.toInt()
    val cardBg: Int = if (isDark) 0xFF1B1E1A.toInt() else 0xFFFFFFFF.toInt()
    val surfaceFill: Int = if (isDark) 0xFF242822.toInt() else 0xFFF5F6F5.toInt()
    val border: Int = if (isDark) 0xFF2D322B.toInt() else 0xFFE6E8E6.toInt()
    val textPrimary: Int = if (isDark) 0xFFF3F5F2.toInt() else 0xFF1A1C19.toInt()
    val textSecondary: Int = if (isDark) 0xFF9AA096.toInt() else 0xFF6E726B.toInt()
    val navBarBg: Int = if (isDark) 0xFF171A16.toInt() else 0xFFFFFFFF.toInt()

    // Floating Glass Pill Navbar tokens
    val floatingPillBg: Int = if (isDark) 0xE6222621.toInt() else 0xEBF2F4F1.toInt()
    val floatingPillBorder: Int = if (isDark) 0x40FFFFFF else 0xCCFFFFFF.toInt()
    val floatingActivePlate: Int = if (isDark) 0xFF333931.toInt() else 0xFFFFFFFF.toInt()
    val floatingActiveIcon: Int = if (isDark) 0xFFFFFFFF.toInt() else 0xFF1A1C19.toInt()
    val floatingInactiveIcon: Int = if (isDark) 0xFF9AA096.toInt() else 0xFF6E726B.toInt()

    val amber: Int = if (isDark) 0xFFF5A24B.toInt() else 0xFFF28C28.toInt()
    val amberSoft: Int = withAlpha(amber, if (isDark) 0x26 else 0x1A)
    val error: Int = if (isDark) 0xFFE56B67.toInt() else 0xFFD9534F.toInt()
    val errorSoft: Int = withAlpha(error, if (isDark) 0x28 else 0x18)
    val white: Int = Color.WHITE
    val whiteTranslucent: Int = 0x29FFFFFF
    val whiteMuted: Int = 0xD9FFFFFF.toInt()
    val rippleLight: Int = if (isDark) 0x26FFFFFF else 0x1A1A1C19

    fun heroDrawable(context: Context, bottomRadiusDp: Float = 28f): GradientDrawable {
        val r = dpF(context, bottomRadiusDp)
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(accentStart, accentEnd)
        ).apply {
            cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
        }
    }

    fun floatingPillDrawable(context: Context): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(floatingPillBg)
            cornerRadius = dpF(context, 999f)
            setStroke(dp(context, 1.2f), floatingPillBorder)
        }
    }

    fun cardDrawable(context: Context, radiusDp: Float = 18f, strokeWidthDp: Float = 1f): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(cardBg)
            cornerRadius = dpF(context, radiusDp)
            setStroke(dp(context, strokeWidthDp), border)
        }
    }

    fun clickableCardDrawable(context: Context, radiusDp: Float = 18f): Drawable {
        val content = cardDrawable(context, radiusDp)
        return RippleDrawable(ColorStateList.valueOf(rippleLight), content, null)
    }

    fun surfaceBoxDrawable(context: Context, radiusDp: Float = 12f, isError: Boolean = false): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(surfaceFill)
            cornerRadius = dpF(context, radiusDp)
            setStroke(
                dp(context, if (isError) 1.5f else 1f),
                if (isError) error else border
            )
        }
    }

    fun primaryButtonDrawable(context: Context, radiusDp: Float = 14f): Drawable {
        val bg = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(accentStart, accentEnd)
        ).apply {
            cornerRadius = dpF(context, radiusDp)
        }
        return RippleDrawable(ColorStateList.valueOf(0x38FFFFFF), bg, null)
    }

    fun dangerButtonDrawable(context: Context, radiusDp: Float = 14f): Drawable {
        val bg = GradientDrawable().apply {
            setColor(error)
            cornerRadius = dpF(context, radiusDp)
        }
        return RippleDrawable(ColorStateList.valueOf(0x38FFFFFF), bg, null)
    }

    fun secondaryButtonDrawable(context: Context, radiusDp: Float = 14f): Drawable {
        val bg = GradientDrawable().apply {
            setColor(cardBg)
            cornerRadius = dpF(context, radiusDp)
            setStroke(dp(context, 1f), border)
        }
        return RippleDrawable(ColorStateList.valueOf(rippleLight), bg, null)
    }

    fun pillDrawable(context: Context, active: Boolean, radiusDp: Float = 14f): Drawable {
        val bg = GradientDrawable().apply {
            cornerRadius = dpF(context, radiusDp)
            if (active) {
                setColor(accentPrimary)
            } else {
                setColor(surfaceFill)
                setStroke(dp(context, 1f), border)
            }
        }
        val ripple = if (active) 0x33FFFFFF else rippleLight
        return RippleDrawable(ColorStateList.valueOf(ripple), bg, null)
    }

    fun badgeDrawable(context: Context, fillColor: Int, radiusDp: Float = 10f): GradientDrawable {
        return GradientDrawable().apply {
            setColor(fillColor)
            cornerRadius = dpF(context, radiusDp)
        }
    }

    fun circleDrawable(color: Int, rippleColor: Int = 0x33FFFFFF): Drawable {
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
        return RippleDrawable(ColorStateList.valueOf(rippleColor), bg, null)
    }

    fun gradientCircleDrawable(start: Int = accentStart, end: Int = accentEnd): Drawable {
        val bg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(start, end)
        ).apply {
            shape = GradientDrawable.OVAL
        }
        return RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), bg, null)
    }

    fun applyCardElevation(view: View, elevationDp: Float = 3f) {
        view.elevation = dpF(view.context, elevationDp)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val shadowColor = if (isDark) 0x55000000 else 0x1A000000
            view.outlineAmbientShadowColor = shadowColor
            view.outlineSpotShadowColor = shadowColor
        }
    }

    fun applyFloatingElevation(view: View, elevationDp: Float = 12f) {
        view.elevation = dpF(view.context, elevationDp)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val shadowColor = if (isDark) 0x77000000 else 0x26000000
            view.outlineAmbientShadowColor = shadowColor
            view.outlineSpotShadowColor = shadowColor
        }
    }

    fun applySystemBars(activity: Activity) {
        val window = activity.window
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
        }
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val controller = window.insetsController
            controller?.setSystemBarsAppearance(
                0,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
            )
            val navLight = if (isDark) 0 else WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            controller?.setSystemBarsAppearance(
                navLight,
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            )
        } else {
            @Suppress("DEPRECATION")
            var flags = window.decorView.systemUiVisibility or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            @Suppress("DEPRECATION")
            flags = flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                @Suppress("DEPRECATION")
                flags = if (isDark) {
                    flags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
                } else {
                    flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                }
            }
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = flags
        }
    }

    companion object {
        fun resolve(context: Context, settings: AppSettings): ThemeTokens {
            val isSystemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val dark = when (settings.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemDark
            }
            return ThemeTokens(dark, AccentPalettes.byId(settings.accentId))
        }

        fun fallbackStatusBarHeight(context: Context): Int {
            val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
            return if (resId > 0) context.resources.getDimensionPixelSize(resId) else dp(context, 28f)
        }

        fun fallbackNavBarHeight(context: Context): Int {
            val resId = context.resources.getIdentifier("navigation_bar_height", "dimen", "android")
            return if (resId > 0) context.resources.getDimensionPixelSize(resId) else dp(context, 16f)
        }

        fun extractSafeInsets(insets: WindowInsets): Pair<Int, Int> {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val top = insets.getInsets(
                    WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()
                ).top
                val bottom = insets.getInsets(WindowInsets.Type.navigationBars()).bottom
                top to bottom
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetTop to insets.systemWindowInsetBottom
            }
        }

        fun withAlpha(color: Int, alpha: Int): Int {
            return (color and 0x00FFFFFF) or ((alpha and 0xFF) shl 24)
        }

        fun dp(context: Context, value: Float): Int {
            return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                context.resources.displayMetrics
            ).toInt()
        }

        fun dpF(context: Context, value: Float): Float {
            return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                context.resources.displayMetrics
            )
        }

        fun tintedIcon(context: Context, resId: Int, color: Int): Drawable? {
            val d = context.getDrawable(resId)?.mutate()
            d?.setTint(color)
            return d
        }
    }
}
