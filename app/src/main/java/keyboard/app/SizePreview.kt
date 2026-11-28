package keyboard.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.WindowManager

/**
 * 設定の「大きさ・配置」の よこ の見本。横向きの画面を縮めて描き、キーボードの高さと配置を見せる。
 * （たて は本物のキーボードを画面の下に出す）
 */
class LandscapePreviewView(context: Context) : View(context) {
    var heightScale = 1f
        set(v) { field = v; invalidate() }
    var layout = LandscapeLayout.SPLIT_RIGHT
        set(v) { field = v; invalidate() }

    private val dp = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * dp
    }

    private fun screen(): Pair<Float, Float> {
        val b = runCatching { context.getSystemService(WindowManager::class.java)?.maximumWindowMetrics?.bounds }.getOrNull()
        val w = b?.width() ?: resources.displayMetrics.widthPixels
        val h = b?.height() ?: resources.displayMetrics.heightPixels
        return maxOf(w, h).toFloat() to minOf(w, h).toFloat()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val (long, short) = screen()
        setMeasuredDimension(w, (w * short / long).toInt() + (16 * dp).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val m = 8 * dp
        val w = width - m * 2
        val (long, short) = screen()
        val k = w / long
        val h = short * k
        val screenRect = RectF(m, m, m + w, m + h)
        fill.color = Theme.background
        canvas.drawRoundRect(screenRect, 12 * dp, 12 * dp, fill)
        stroke.color = Theme.funcKey
        canvas.drawRoundRect(screenRect, 12 * dp, 12 * dp, stroke)

        // キーボードの部分（高さ・列の位置はキーボードと同じ計算）
        val kbH = short * KeyLayout.LANDSCAPE_HEIGHT_RATIO * heightScale * k
        val top = screenRect.bottom - kbH
        val (xs, colW) = KeyLayout.columns(w, true, layout, short * k)
        val rowH = kbH / KeyLayout.ROWS
        val gap = 1.5f * dp
        for (r in 0 until KeyLayout.ROWS) for (c in 0 until KeyLayout.COLS) {
            fill.color = if (c == 0 || c == KeyLayout.COLS - 1) Theme.funcKey else Theme.charKey
            val x = m + xs[c]
            canvas.drawRoundRect(RectF(x + gap, top + r * rowH + gap, x + colW - gap, top + (r + 1) * rowH - gap), 3 * dp, 3 * dp, fill)
        }
    }
}
