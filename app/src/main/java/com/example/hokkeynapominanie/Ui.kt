package com.example.hokkeynapominanie

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Yandex / Kinopoisk style palette: light gray background, white cards, black text, yellow accents. */
object Palette {
    val BACKGROUND = Color.parseColor("#F2F3F5")
    val SURFACE = Color.parseColor("#FFFFFF")
    val TEXT = Color.parseColor("#111111")
    val TEXT_SECONDARY = Color.parseColor("#5F6672")
    val YELLOW = Color.parseColor("#FFDB4D")
    val YELLOW_SOFT = Color.parseColor("#FFF4C2")
    val CHIP = Color.parseColor("#EEF0F4")
    val LIVE_BG = Color.parseColor("#FDE8E8")
    val LIVE_TEXT = Color.parseColor("#C5221F")
    val LIVE_CARD = Color.parseColor("#FFFAFA")
    val LIVE_BORDER = Color.parseColor("#F2CCCC")
    val BORDER = Color.parseColor("#E6E8EC")
    val DIVIDER = Color.parseColor("#EFF1F4")
    val HOME_BG = Color.parseColor("#E8F6EE")
    val HOME_TEXT = Color.parseColor("#18753C")
    val AWAY_BG = Color.parseColor("#EAF2FF")
    val AWAY_TEXT = Color.parseColor("#2454C6")
}

object Ui {
    fun dp(context: Context, value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, value.toFloat(),
            context.resources.displayMetrics
        ).toInt()

    fun rounded(
        context: Context,
        fillColor: Int,
        radiusDp: Int = 20,
        strokeColor: Int? = null,
        strokeWidthDp: Int = 1
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(context, radiusDp).toFloat()
        setColor(fillColor)
        if (strokeColor != null) {
            setStroke(dp(context, strokeWidthDp), strokeColor)
        }
    }

    fun circle(fillColor: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fillColor)
    }

    fun cardBackground(
        context: Context,
        fillColor: Int = Palette.SURFACE,
        radius: Int = 20,
        strokeColor: Int? = Palette.BORDER
    ): GradientDrawable = rounded(context, fillColor, radius, strokeColor)

    fun label(
        context: Context,
        text: String,
        size: Int = 14,
        bold: Boolean = false,
        color: Int = Palette.TEXT
    ): TextView = TextView(context).apply {
        this.text = text
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    fun roundedLabel(
        context: Context,
        text: String,
        bg: Int,
        fg: Int = Palette.TEXT,
        size: Int = 12,
        hPad: Int = 10,
        vPad: Int = 5,
        radius: Int = 10
    ): TextView = label(context, text, size, bold = true, color = fg).apply {
        background = rounded(context, bg, radius)
        val h = dp(context, hPad)
        val v = dp(context, vPad)
        setPadding(h, v, h, v)
    }

    fun vertical(context: Context): LinearLayout =
        LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    fun horizontal(context: Context): LinearLayout =
        LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }

    fun iconBubble(
        context: Context,
        iconRes: Int,
        fillColor: Int,
        tintColor: Int = Palette.TEXT,
        sizeDp: Int = 40,
        iconDp: Int = 20
    ): FrameLayout {
        val frame = FrameLayout(context).apply {
            background = circle(fillColor)
            layoutParams = LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp))
        }
        val iconSize = dp(context, iconDp)
        frame.addView(
            ImageView(context).apply {
                setImageResource(iconRes)
                setColorFilter(tintColor)
                layoutParams = FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)
            }
        )
        return frame
    }

    fun actionButton(
        context: Context,
        text: String,
        iconRes: Int?,
        bg: Int,
        fg: Int = Palette.TEXT,
        onClick: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(context, bg, 12)
            setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 10))
            isClickable = true
            setOnClickListener { onClick() }
        }
        if (iconRes != null) {
            row.addView(
                ImageView(context).apply {
                    setImageResource(iconRes)
                    setColorFilter(fg)
                    layoutParams = LinearLayout.LayoutParams(dp(context, 16), dp(context, 16))
                }
            )
        }
        row.addView(
            label(context, text, 13, bold = true, color = fg).apply {
                if (iconRes != null) {
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    lp.leftMargin = dp(context, 6)
                    layoutParams = lp
                }
            }
        )
        return row
    }

    fun applyLightStatusBar(activity: Activity) {
        val view = activity.window.decorView
        view.systemUiVisibility = view.systemUiVisibility or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
    }
}

fun View.marginTop(dp: Int, context: Context) {
    val params = layoutParams as? LinearLayout.LayoutParams
        ?: LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    params.topMargin = Ui.dp(context, dp)
    layoutParams = params
}
