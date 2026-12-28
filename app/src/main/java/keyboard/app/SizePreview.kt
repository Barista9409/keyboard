package keyboard.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.WindowManager

/**
 * 設定の「大きさ・配置」の見本（縮めた画面の図）。
 * 今の画面の向きと違うほう（例：横持ちで「たて」の設定を変えるとき）に使う。
 * 同じ向きのときは、本物のキーボードを画面の下に出す。
 */
class ScreenPreviewView(context: Context, private val landscape: Boolean) : View(context) {
    var heightScale = 1f
        set(v) { field = v; invalidate() }
    var layout = LandscapeLayout.SPLIT_RIGHT
        set(v) { field = v; invalidate() }
    var oneHand = OneHand.FULL
        set(v) { field = v; invalidate() }

    private val dp = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * dp
    }
    private val m = 8 * dp

    /** 画面の長い辺と短い辺（px）。 */
    private fun sides(): Pair<Float, Float> {
        val b = runCatching { context.getSystemService(WindowManager::class.java)?.maximumWindowMetrics?.bounds }.getOrNull()
        val w = b?.width() ?: resources.displayMetrics.widthPixels
        val h = b?.height() ?: resources.displayMetrics.heightPixels
        return maxOf(w, h).toFloat() to minOf(w, h).toFloat()
    }

    /** 描く画面の幅と高さ（px）。 */
    private fun screenSize(viewW: Int): Pair<Float, Float> {
        val (long, short) = sides()
        return if (landscape) {
            val w = viewW - m * 2
            w to w * short / long
        } else {
            val h = PORTRAIT_HEIGHT_DP * dp
            h * short / long to h
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (screenSize(w).second + m * 2).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val (sw, sh) = screenSize(width)
        val (long, short) = sides()
        val k = sw / (if (landscape) long else short)
        val left = (width - sw) / 2
        val screenRect = RectF(left, m, left + sw, m + sh)
        fill.color = Theme.background
        canvas.drawRoundRect(screenRect, 12 * dp, 12 * dp, fill)
        stroke.color = Theme.funcKey
        canvas.drawRoundRect(screenRect, 12 * dp, 12 * dp, stroke)

        // キーボードの部分（高さ・列の位置はキーボードと同じ計算）
        val ratio = if (landscape) KeyLayout.LANDSCAPE_HEIGHT_RATIO else KeyLayout.PORTRAIT_HEIGHT_RATIO
        val kbH = sh * ratio * heightScale
        val top = screenRect.bottom - kbH
        val oneHandOn = !landscape && oneHand != OneHand.FULL
        val innerW = if (oneHandOn) sw * KeyLayout.ONE_HAND_RATIO else sw
        val x0 = left + if (oneHandOn && oneHand == OneHand.RIGHT) sw - innerW else 0f
        val (xs, colW) = KeyLayout.columns(innerW, landscape, layout, short * k)
        val rowH = kbH / KeyLayout.ROWS
        val gap = 1.5f * dp
        for (r in 0 until KeyLayout.ROWS) for (c in 0 until KeyLayout.COLS) {
            fill.color = if (c == 0 || c == KeyLayout.COLS - 1) Theme.funcKey else Theme.charKey
            val x = x0 + xs[c]
            canvas.drawRoundRect(RectF(x + gap, top + r * rowH + gap, x + colW - gap, top + (r + 1) * rowH - gap), 3 * dp, 3 * dp, fill)
        }
        // 空いた部分の A B C D
        if (landscape) KeyLayout.quickColumns(innerW, layout, short * k)?.let { (qx, qw) ->
            fill.color = Theme.charKey
            for (x in qx) canvas.drawRoundRect(RectF(x0 + x + gap, top + gap, x0 + x + qw - gap, top + rowH - gap), 3 * dp, 3 * dp, fill)
        }
    }

    companion object {
        /** たての見本の高さ（dp）。 */
        private const val PORTRAIT_HEIGHT_DP = 260f
    }
}
