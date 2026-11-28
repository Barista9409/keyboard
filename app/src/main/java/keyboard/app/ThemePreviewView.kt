package keyboard.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/**
 * テーマの見本（小さなキーボード）。設定画面でテーマを選ぶときに並べる。
 * @param right 2つ目の色（「端末に合わせる」の右半分＝ダーク）。null なら1色
 */
@SuppressLint("ViewConstructor")
class ThemePreviewView(context: Context, private val left: Palette, private val right: Palette? = null) : View(context) {
    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val labels = listOf(
        listOf("記号", "あ", "か", "さ", "⌫"),
        listOf("←", "た", "な", "は", "→"),
        listOf("123", "ま", "や", "ら", "␣"),
        listOf("あA", "^_^", "わ", "、。", "⏎"),
    )
    private val rect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (w * 0.72f).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        if (right == null) {
            draw(canvas, left)
        } else {
            canvas.save()
            canvas.clipRect(0f, 0f, width / 2f, height.toFloat())
            draw(canvas, left)
            canvas.restore()
            canvas.save()
            canvas.clipRect(width / 2f, 0f, width.toFloat(), height.toFloat())
            draw(canvas, right)
            canvas.restore()
        }
    }

    private fun draw(canvas: Canvas, p: Palette) {
        val w = width.toFloat()
        val h = height.toFloat()
        // 候補バー
        val barH = h * 0.16f
        fill.color = p.candidateBar
        canvas.drawRect(0f, 0f, w, barH, fill)
        text.textSize = barH * 0.5f
        text.color = p.text
        val fm = text.fontMetrics
        canvas.drawText("今日　京　(^^)", w / 2, barH / 2 - (fm.ascent + fm.descent) / 2, text)
        // キー
        fill.color = p.background
        canvas.drawRect(0f, barH, w, h, fill)
        val pad = 2.5f * density
        val cellW = (w - pad) / 5
        val cellH = (h - barH - pad) / 4
        val r = 3 * density
        for (row in 0 until 4) for (col in 0 until 5) {
            val x = pad + col * cellW
            val y = barH + pad + row * cellH
            rect.set(x, y, x + cellW - pad, y + cellH - pad)
            val func = col == 0 || col == 4
            val enter = row == 3 && col == 4
            fill.color = p.keyShadow
            canvas.drawRoundRect(rect.left, rect.top + density, rect.right, rect.bottom + density, r, r, fill)
            fill.color = when {
                enter -> p.enterKey
                func -> p.funcKey
                else -> p.charKey
            }
            canvas.drawRoundRect(rect, r, r, fill)
            val label = labels[row][col]
            text.textSize = rect.height() * if (func) 0.32f else 0.45f
            text.color = if (label == "あA") p.accent else p.text
            val m = text.fontMetrics
            canvas.drawText(label, rect.centerX(), rect.centerY() - (m.ascent + m.descent) / 2, text)
        }
    }
}
