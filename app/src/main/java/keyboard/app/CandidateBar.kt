package keyboard.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/** 変換候補バー。入力中だけ表示する。 */
@SuppressLint("ViewConstructor")
class CandidateBar(context: Context, private val onSelect: (Int) -> Unit) : View(context) {
    private val density = resources.displayMetrics.density
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.text }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pad = 16f * density

    private var candidates: List<String> = emptyList()
    private var selected = 0
    private val cells = mutableListOf<RectF>()

    /** 高さ（px）。キーボードの1段の高さから決める。 */
    var barHeight = (48 * density).toInt()
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }

    fun set(candidates: List<String>, selected: Int) {
        this.candidates = candidates
        this.selected = selected
        visibility = if (candidates.isEmpty()) GONE else VISIBLE
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), barHeight)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Theme.candidateBar)
        text.textSize = height * 0.42f
        val fm = text.fontMetrics
        val baseline = height / 2f - (fm.ascent + fm.descent) / 2
        cells.clear()
        var x = 0f
        for ((i, c) in candidates.withIndex()) {
            val w = text.measureText(c) + pad * 2
            val r = RectF(x, 0f, x + w, height.toFloat())
            cells += r
            if (i == selected) {
                fill.color = Theme.candidateSelected
                canvas.drawRect(r, fill)
            }
            canvas.drawText(c, x + pad, baseline, text)
            x += w
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            val i = cells.indexOfFirst { it.contains(e.x, e.y) }
            if (i >= 0) onSelect(i)
        }
        return true
    }
}
