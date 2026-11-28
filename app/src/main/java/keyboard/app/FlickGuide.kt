package keyboard.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.widget.PopupWindow
import keyboard.core.Flick

/**
 * フリックガイド。押したキーを中心に、上下左右の文字を十字に表示する。
 * 一番上の段のキーでも上の文字が見えるよう、キーボードの外にはみ出せるポップアップで出す。
 */
class FlickGuide(private val anchor: View) {
    private val view = GuideView(anchor.context)
    private val popup = PopupWindow(view).apply {
        isClippingEnabled = false
        isTouchable = false
        isFocusable = false
        setBackgroundDrawable(null)
        animationStyle = 0
    }

    /**
     * @param above キーの1つ上に出す（文字1つだけのポップアップのとき）
     * @param highlight 選んでいる方向の文字を色付きで強調する
     */
    fun show(chars: Map<Flick, String>, keyRect: RectF, direction: Flick, above: Boolean = false, highlight: Boolean = true) {
        view.chars = chars
        view.direction = direction
        view.highlight = highlight
        val w = keyRect.width()
        val h = keyRect.height()
        view.cellW = w
        view.cellH = h
        val pw = (w * 3).toInt()
        val ph = (h * 3).toInt()
        val loc = IntArray(2)
        anchor.getLocationInWindow(loc)
        val x = (loc[0] + keyRect.centerX() - pw / 2f).toInt()
        val y = (loc[1] + keyRect.centerY() - ph / 2f - if (above) h else 0f).toInt()
        try {
            if (popup.isShowing) {
                popup.update(x, y, pw, ph)
            } else {
                popup.width = pw
                popup.height = ph
                popup.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
            }
        } catch (_: RuntimeException) {
            // ウィンドウがまだ準備できていないときなどは表示しない
        }
        view.invalidate()
    }

    fun dismiss() {
        if (popup.isShowing) popup.dismiss()
    }

    @SuppressLint("ViewConstructor")
    private class GuideView(context: Context) : View(context) {
        var chars: Map<Flick, String> = emptyMap()
        var direction = Flick.CENTER
        var highlight = true
        var cellW = 0f
        var cellH = 0f

        private val density = resources.displayMetrics.density
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = density
            color = Theme.guideBorder
        }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        private val cell = RectF()

        override fun onDraw(canvas: Canvas) {
            stroke.color = Theme.guideBorder
            for (d in Flick.entries) {
                val c = chars[d] ?: continue
                val (col, row) = when (d) {
                    Flick.CENTER -> 1 to 1
                    Flick.LEFT -> 0 to 1
                    Flick.UP -> 1 to 0
                    Flick.RIGHT -> 2 to 1
                    Flick.DOWN -> 1 to 2
                }
                val inset = 2 * density
                cell.set(col * cellW + inset, row * cellH + inset, (col + 1) * cellW - inset, (row + 1) * cellH - inset)
                val selected = highlight && d == direction
                fill.color = if (selected) Theme.guideHighlight else Theme.charKey
                val r = 8 * density
                canvas.drawRoundRect(cell, r, r, fill)
                if (!selected) canvas.drawRoundRect(cell, r, r, stroke)
                text.textSize = cellH * 0.45f
                text.color = if (selected) android.graphics.Color.WHITE else Theme.text
                val fm = text.fontMetrics
                canvas.drawText(c, cell.centerX(), cell.centerY() - (fm.ascent + fm.descent) / 2, text)
            }
        }
    }
}
