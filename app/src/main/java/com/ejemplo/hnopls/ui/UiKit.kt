package com.ejemplo.hnopls.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.ejemplo.hnopls.R
import com.ejemplo.hnopls.theme.ThemeTokens

object UiKit {

    fun dp(context: Context, value: Float): Int = ThemeTokens.dp(context, value)

    fun createCard(
        context: Context,
        theme: ThemeTokens,
        paddingH: Float = 16f,
        paddingV: Float = 16f,
        radiusDp: Float = 18f,
        clickable: Boolean = false
    ): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = if (clickable) {
                theme.clickableCardDrawable(context, radiusDp)
            } else {
                theme.cardDrawable(context, radiusDp)
            }
            setPadding(dp(context, paddingH), dp(context, paddingV), dp(context, paddingH), dp(context, paddingV))
            theme.applyCardElevation(this, 3f)
        }
    }

    fun createSectionHeader(
        context: Context,
        theme: ThemeTokens,
        title: String,
        actionText: String? = null,
        onAction: (() -> Unit)? = null
    ): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply {
                text = title
                setTextColor(theme.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                letterSpacing = -0.015f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (actionText != null && onAction != null) {
                addView(TextView(context).apply {
                    text = actionText
                    setTextColor(theme.accentPrimary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setPadding(dp(context, 8f), dp(context, 4f), dp(context, 2f), dp(context, 4f))
                    setOnClickListener { onAction() }
                })
            }
        }
    }

    fun createPrimaryButton(
        context: Context,
        theme: ThemeTokens,
        label: String,
        iconRes: Int? = null,
        heightDp: Float = 50f,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = theme.primaryButtonDrawable(context, 14f)
            isClickable = true
            isFocusable = true
            minimumHeight = dp(context, heightDp)
            setPadding(dp(context, 18f), dp(context, 12f), dp(context, 18f), dp(context, 12f))
            theme.applyCardElevation(this, 2f)

            if (iconRes != null) {
                addView(ImageView(context).apply {
                    setImageDrawable(ThemeTokens.tintedIcon(context, iconRes, theme.white))
                    layoutParams = LinearLayout.LayoutParams(dp(context, 19f), dp(context, 19f)).apply {
                        marginEnd = dp(context, 8f)
                    }
                })
            }
            addView(TextView(context).apply {
                text = label
                setTextColor(theme.white)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            setOnClickListener { onClick() }
        }
    }

    fun createSecondaryButton(
        context: Context,
        theme: ThemeTokens,
        label: String,
        iconRes: Int? = null,
        tintColor: Int = theme.textPrimary,
        heightDp: Float = 46f,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = theme.secondaryButtonDrawable(context, 13f)
            isClickable = true
            isFocusable = true
            minimumHeight = dp(context, heightDp)
            setPadding(dp(context, 14f), dp(context, 10f), dp(context, 14f), dp(context, 10f))

            if (iconRes != null) {
                addView(ImageView(context).apply {
                    setImageDrawable(ThemeTokens.tintedIcon(context, iconRes, tintColor))
                    layoutParams = LinearLayout.LayoutParams(dp(context, 18f), dp(context, 18f)).apply {
                        marginEnd = dp(context, 8f)
                    }
                })
            }
            addView(TextView(context).apply {
                text = label
                setTextColor(tintColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            setOnClickListener { onClick() }
        }
    }

    fun createCircleIconButton(
        context: Context,
        iconRes: Int,
        iconTint: Int,
        bgDrawable: Drawable,
        sizeDp: Float = 40f,
        iconSizeDp: Float = 20f,
        onClick: () -> Unit
    ): FrameLayout {
        return FrameLayout(context).apply {
            background = bgDrawable
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp))
            addView(ImageView(context).apply {
                setImageDrawable(ThemeTokens.tintedIcon(context, iconRes, iconTint))
                layoutParams = FrameLayout.LayoutParams(dp(context, iconSizeDp), dp(context, iconSizeDp), Gravity.CENTER)
            })
            setOnClickListener { onClick() }
        }
    }

    fun createBadge(
        context: Context,
        theme: ThemeTokens,
        label: String,
        bgColor: Int,
        textColor: Int,
        iconRes: Int? = null
    ): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = theme.badgeDrawable(context, bgColor, 10f)
            setPadding(dp(context, 9f), dp(context, 4f), dp(context, 9f), dp(context, 4f))

            if (iconRes != null) {
                addView(ImageView(context).apply {
                    setImageDrawable(ThemeTokens.tintedIcon(context, iconRes, textColor))
                    layoutParams = LinearLayout.LayoutParams(dp(context, 13f), dp(context, 13f)).apply {
                        marginEnd = dp(context, 4f)
                    }
                })
            }
            addView(TextView(context).apply {
                text = label
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
        }
    }

    fun createPill(
        context: Context,
        theme: ThemeTokens,
        label: String,
        active: Boolean,
        onClick: () -> Unit
    ): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(if (active) theme.white else theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", if (active) Typeface.BOLD else Typeface.NORMAL)
            background = theme.pillDrawable(context, active, 13f)
            setPadding(dp(context, 14f), dp(context, 8f), dp(context, 14f), dp(context, 8f))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
    }

    data class InputFieldHandles(
        val root: LinearLayout,
        val box: LinearLayout,
        val editText: EditText,
        val helperText: TextView
    )

    fun createInputField(
        context: Context,
        theme: ThemeTokens,
        hintText: String,
        leadingIconRes: Int,
        initialValue: String = "",
        isSecret: Boolean = false,
        showLabel: String = "Show",
        hideLabel: String = "Hide"
    ): InputFieldHandles {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val box = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = theme.surfaceBoxDrawable(context, 12f, isError = false)
            setPadding(dp(context, 12f), dp(context, 4f), dp(context, 10f), dp(context, 4f))
            minimumHeight = dp(context, 48f)
        }

        val iconView = ImageView(context).apply {
            setImageDrawable(ThemeTokens.tintedIcon(context, leadingIconRes, theme.textSecondary))
            layoutParams = LinearLayout.LayoutParams(dp(context, 18f), dp(context, 18f)).apply {
                marginEnd = dp(context, 10f)
            }
        }
        box.addView(iconView)

        var revealed = !isSecret
        val editText = EditText(context).apply {
            hint = hintText
            setText(initialValue)
            setTextColor(theme.textPrimary)
            setHintTextColor(theme.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            background = null
            setSingleLine(true)
            inputType = if (isSecret) {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            } else {
                InputType.TYPE_CLASS_TEXT
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        box.addView(editText)

        if (isSecret) {
            val toggleBtn = TextView(context).apply {
                text = showLabel
                setTextColor(theme.accentPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setPadding(dp(context, 8f), dp(context, 6f), dp(context, 4f), dp(context, 6f))
                setOnClickListener {
                    revealed = !revealed
                    editText.inputType = if (revealed) {
                        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    } else {
                        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                    }
                    editText.setSelection(editText.text.length)
                    text = if (revealed) hideLabel else showLabel
                }
            }
            box.addView(toggleBtn)
        }

        val helper = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(theme.textSecondary)
            visibility = View.GONE
            setPadding(dp(context, 4f), dp(context, 5f), dp(context, 4f), 0)
        }

        root.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(helper, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        return InputFieldHandles(root, box, editText, helper)
    }

    fun vSpace(context: Context, heightDp: Float): View {
        return View(context).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, heightDp))
        }
    }

    fun hSpace(context: Context, widthDp: Float): View {
        return View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(context, widthDp), ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }
}
