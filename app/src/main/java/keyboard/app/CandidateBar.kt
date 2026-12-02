package keyboard.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs

/**
 * 変換候補。入力中だけ表示する。
 * - バー：1行で横にスクロールできる。右端の「∨」で一覧を開く
 * - 一覧（expanded = true）：キーボードの場所に、折り返して並べる。縦にスクロールできる。「∧」で閉じる
 */
@SuppressLint("ViewConstructor")
class CandidateBar(
    context: Context,
    private val onSelect: (Int) -> Unit,
    private val onToggleExpand: () -> Unit,
    /** 候補の長押し（候補から消す）。 */
    private val onLongPress: (Int) -> Unit = {},
) : View(context) {
    private var longPressed = false
    private val longPressRunnable = Runnable {
        if (dragging) return@Runnable
        val i = hitIndex(downX, downY)
        if (i >= 0) {
            longPressed = true
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            onLongPress(i)
        }
    }

    private fun hitIndex(ex: Float, ey: Float): Int {
        if (ex >= width - buttonWidth) return -1
        val x = if (expanded) ex else ex + scroll
        val y = if (expanded) ey + scroll else ey
        return cells.indexOfFirst { it.contains(x, y) }
    }
    private val density = resources.displayMetrics.density
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.text }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Theme.guideBorder
        strokeWidth = density
    }
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
        strokeCap = Paint.Cap.ROUND
        color = Theme.text
    }
    private val pad = 14f * density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var candidates: List<String> = emptyList()
    private var selected = -1
    private val cells = mutableListOf<RectF>()
    private var scroll = 0f
    private var contentSize = 0f

    /** 一覧を開いているか。 */
    var expanded = false
        private set

    /** バー1行の高さ（px）。 */
    var barHeight = (48 * density).toInt()
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }

    /** 一覧を開いたときの高さ（px）。バー＋キーボードの高さ。 */
    var expandedHeight = (260 * density).toInt()

    fun set(candidates: List<String>, selected: Int, expanded: Boolean) {
        val changed = candidates != this.candidates
        this.candidates = candidates
        this.selected = selected
        if (changed) scroll = 0f
        if (this.expanded != expanded) {
            this.expanded = expanded
            scroll = 0f
            requestLayout()
        }
        visibility = if (candidates.isEmpty()) GONE else VISIBLE
        layoutCells()
        if (!expanded) ensureSelectedVisible()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), if (expanded) expandedHeight else barHeight)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        layoutCells()
    }

    private val buttonWidth get() = barHeight.toFloat()

    /** 候補の枠を計算する（バーは横1列、一覧は折り返し）。 */
    private fun layoutCells() {
        cells.clear()
        text.textSize = barHeight * 0.42f
        val areaW = width - buttonWidth
        var x = 0f
        var y = 0f
        for (c in candidates) {
            val w = minOf(text.measureText(c) + pad * 2, if (expanded) areaW else Float.MAX_VALUE)
            if (expanded && x > 0 && x + w > areaW) {
                x = 0f
                y += barHeight
            }
            cells += RectF(x, y, x + w, y + barHeight)
            x += w
        }
        contentSize = if (expanded) y + barHeight else x
    }

    private fun maxScroll(): Float =
        if (expanded) maxOf(0f, contentSize - height) else maxOf(0f, contentSize - (width - buttonWidth))

    private fun ensureSelectedVisible() {
        val r = cells.getOrNull(selected) ?: return
        val areaW = width - buttonWidth
        if (r.left < scroll) scroll = r.left
        if (r.right > scroll + areaW) scroll = r.right - areaW
        scroll = scroll.coerceIn(0f, maxScroll())
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Theme.candidateBar)
        text.color = Theme.text
        line.color = Theme.guideBorder
        icon.color = Theme.text
        text.textSize = barHeight * 0.42f
        val fm = text.fontMetrics
        val areaW = width - buttonWidth
        canvas.save()
        canvas.clipRect(0f, 0f, areaW, height.toFloat())
        if (expanded) canvas.translate(0f, -scroll) else canvas.translate(-scroll, 0f)
        for ((i, c) in candidates.withIndex()) {
            val r = cells.getOrNull(i) ?: break
            if (i == selected) {
                fill.color = Theme.candidateSelected
                canvas.drawRect(r, fill)
            }
            val baseline = r.centerY() - (fm.ascent + fm.descent) / 2
            canvas.save()
            canvas.clipRect(r)
            canvas.drawText(c, r.left + pad, baseline, text)
            canvas.restore()
            if (expanded) canvas.drawLine(r.left, r.bottom, r.right, r.bottom, line)
        }
        canvas.restore()
        // 右端の ∨ / ∧
        canvas.drawLine(areaW, barHeight * 0.2f, areaW, barHeight * 0.8f, line)
        val cx = areaW + buttonWidth / 2
        val cy = barHeight / 2f
        val s = barHeight * 0.14f
        if (expanded) {
            canvas.drawLine(cx - s, cy + s / 2, cx, cy - s / 2, icon)
            canvas.drawLine(cx, cy - s / 2, cx + s, cy + s / 2, icon)
        } else {
            canvas.drawLine(cx - s, cy - s / 2, cx, cy + s / 2, icon)
            canvas.drawLine(cx, cy + s / 2, cx + s, cy - s / 2, icon)
        }
    }

    private var downX = 0f
    private var downY = 0f
    private var downScroll = 0f
    private var dragging = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                downScroll = scroll
                dragging = false
                longPressed = false
                postDelayed(longPressRunnable, android.view.ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                val d = if (expanded) downY - e.y else downX - e.x
                if (!dragging && abs(d) > touchSlop) {
                    dragging = true
                    removeCallbacks(longPressRunnable)
                }
                if (dragging) {
                    scroll = (downScroll + d).coerceIn(0f, maxScroll())
                    invalidate()
                }
            }
            MotionEvent.ACTION_CANCEL -> removeCallbacks(longPressRunnable)
            MotionEvent.ACTION_UP -> if (!dragging && !longPressed.also { removeCallbacks(longPressRunnable) }) {
                if (e.x >= width - buttonWidth) {
                    if (e.y <= barHeight) onToggleExpand()
                } else {
                    val x = if (expanded) e.x else e.x + scroll
                    val y = if (expanded) e.y + scroll else e.y
                    val i = cells.indexOfFirst { it.contains(x, y) }
                    if (i >= 0) {
                        performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                        onSelect(i)
                    }
                }
            }
        }
        return true
    }
}
