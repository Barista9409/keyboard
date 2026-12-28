package keyboard.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import keyboard.core.Flick
import keyboard.core.InputMode
import kotlin.math.abs
import kotlin.math.hypot

/** かな・英字・数字のキーボード。キーの配置・描画・タッチ処理を行う。 */
@SuppressLint("ViewConstructor")
class KeyboardView(context: Context, private val listener: Listener) : View(context) {

    interface Listener {
        fun onKana(spec: KeySpec.Kana, direction: Flick)
        fun onText(spec: KeySpec.Text, direction: Flick)
        fun onAction(action: Action)

        /** 長押しされたとき。処理したら true。 */
        fun onLongPress(action: Action): Boolean

        /** 空白キーを長押し・横になぞってカーソルを動かす（right：右へ1文字）。 */
        fun onCursor(right: Boolean) {}
    }

    var kind: LayoutKind = LayoutKind.KANA
        set(value) {
            if (field != value) {
                field = value
                cancel()
                keys = KeyLayout.keys(value)
                layoutKeys()
                invalidate()
            }
        }

    /** 入力中かどうか（入力中は一部のキーの表示が変わる）。 */
    var composing = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    /** ⇧ が押されている（大文字）か。 */
    var shifted = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    /** 大文字が固定されているか。 */
    var capsLock = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    /** 数字キーボードの「戻る」キーに表示する文字（あいう／abc）。 */
    var backLabel: String = "あいう"
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    /** ⏎ キーに表示する文字（null ならアイコン）。 */
    var enterLabel: String? = null
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var inputMode: InputMode = InputMode.FLICK

    /** キーを押したときのバイブ。 */
    var vibrate = true

    /** キーを押したときのタップ音。 */
    var sound = false

    private val audio by lazy { context.getSystemService(android.media.AudioManager::class.java) }

    /** 押したときのバイブと音。 */
    private fun feedback(key: Key) {
        if (vibrate) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
        if (sound) {
            val fx = when ((key.spec as? KeySpec.Func)?.action) {
                Action.BACKSPACE -> android.media.AudioManager.FX_KEYPRESS_DELETE
                Action.SPACE, Action.SPACE_CONVERT -> android.media.AudioManager.FX_KEYPRESS_SPACEBAR
                Action.ENTER -> android.media.AudioManager.FX_KEYPRESS_RETURN
                else -> android.media.AudioManager.FX_KEYPRESS_STANDARD
            }
            audio?.playSoundEffect(fx, -1f)
        }
    }

    /** ポップアップ（押した文字を大きく表示）。 */
    var showPopup = true

    /** 長押ししたときだけポップアップを出す。 */
    var longPressPopup = false

    /** フリック中に上下左右の文字を十字に表示する。 */
    var showFlick = true

    /** フリック判定幅（px）。 */
    var flickThreshold = 16f * resources.displayMetrics.density

    /** キーの文字の大きさの倍率（設定の「キーの文字の大きさ」）。 */
    var textScale = 1f
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    /** 高さの倍率（設定の「高さ調整」）。 */
    var heightScale = 1f
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }

    /** 縦向きの片手入力。 */
    var oneHand: OneHand = OneHand.FULL
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }
    var landscapeLayout: LandscapeLayout = LandscapeLayout.SPLIT_RIGHT
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }

    private var keys = KeyLayout.keys(kind)

    /** 横向きの空いた部分に出す A B C D（出さないときは空）。 */
    private var quickKeys = emptyList<Key>()
    private val density = resources.displayMetrics.density
    private val gap = 3f * density
    private val outerPad = 4f * density
    private val radius = 6f * density

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Theme.text
    }

    private val guide = FlickGuide(this)
    private val handler = Handler(Looper.getMainLooper())

    /** 押されているキー（指1本につき1つ）。 */
    private class Press(val pointerId: Int, val key: Key, val downX: Float, val downY: Float) {
        var direction = Flick.CENTER
        var popupArmed = false // 「長押しでポップアップ」のとき、長押しになったか
        var consumed = false // 長押しやリピートで処理済み
        var curX = downX // 今の指の位置
        var cursorX = Float.NaN // 空白キーでカーソルを動かしているときの基準の位置（NaN：動かしていない）
    }

    private fun isSpace(k: Key): Boolean {
        val spec = k.spec
        return spec is KeySpec.Func && (spec.action == Action.SPACE || spec.action == Action.SPACE_CONVERT)
    }

    /** 空白キーで指を横に動かした：一定の距離ごとにカーソルを1文字動かす。 */
    private fun moveCursor(p: Press, x: Float) {
        p.curX = x
        if (p.cursorX.isNaN()) {
            if (abs(x - p.downX) < flickThreshold * 1.5f) return
            startCursor(p)
        }
        val step = CURSOR_STEP_DP * resources.displayMetrics.density
        while (x - p.cursorX >= step) { listener.onCursor(true); p.cursorX += step }
        while (p.cursorX - x >= step) { listener.onCursor(false); p.cursorX -= step }
    }

    private fun startCursor(p: Press) {
        p.cursorX = p.curX
        p.consumed = true
        handler.removeCallbacks(longPress)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    private var press: Press? = null

    // ---- サイズ ----

    private fun screenSize(): Pair<Int, Int> {
        val fallback = resources.displayMetrics.let { it.widthPixels to it.heightPixels }
        return try {
            val b = context.getSystemService(WindowManager::class.java)?.maximumWindowMetrics?.bounds ?: return fallback
            b.width() to b.height()
        } catch (_: Exception) {
            fallback
        }
    }

    private val isLandscape: Boolean
        get() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    /** キー1段の高さ（候補バーの高さの基準にもする）。 */
    fun rowHeight(): Float {
        val (_, h) = screenSize()
        val ratio = if (isLandscape) KeyLayout.LANDSCAPE_HEIGHT_RATIO else KeyLayout.PORTRAIT_HEIGHT_RATIO
        return h * ratio / KeyLayout.ROWS * heightScale
    }

    /** キーボード全体の高さ（記号パネルも同じ高さにする）。 */
    fun keyboardHeight(): Int = (rowHeight() * KeyLayout.ROWS + outerPad * 2).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), keyboardHeight())
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        layoutKeys()
    }

    private fun layoutKeys() {
        if (width == 0 || height == 0) return
        val (sw, sh) = screenSize()
        // 縦向きの片手入力：幅を縮めて左か右に寄せる
        val fullW = width - outerPad * 2
        val oneHandOn = !isLandscape && oneHand != OneHand.FULL
        val innerW = if (oneHandOn) fullW * KeyLayout.ONE_HAND_RATIO else fullW
        val left = outerPad + if (oneHandOn && oneHand == OneHand.RIGHT) fullW - innerW else 0f
        val rowH = (height - outerPad * 2) / KeyLayout.ROWS
        quickKeys = emptyList()
        if (kind == LayoutKind.ALPHA) {
            val unit = innerW / KeyLayout.ALPHA_UNITS
            for (k in keys) {
                val x = left + k.ux * unit
                val y = outerPad + k.row * rowH
                k.hit.set(x, y, x + k.uw * unit, y + rowH)
            }
        } else {
            val (xs, colW) = KeyLayout.columns(innerW, isLandscape, landscapeLayout, minOf(sw, sh).toFloat())
            for (k in keys) {
                val x = left + xs[k.col]
                val y = outerPad + k.row * rowH
                k.hit.set(x, y, x + colW, y + rowH)
            }
            if (isLandscape) KeyLayout.quickColumns(innerW, landscapeLayout, minOf(sw, sh).toFloat())?.let { (qx, qw) ->
                quickKeys = KeyLayout.quickKeys().onEach { k ->
                    val x = left + qx[k.col]
                    k.hit.set(x, outerPad, x + qw, outerPad + rowH)
                }
            }
        }
        for (k in keys + quickKeys) {
            k.rect.set(k.hit.left + gap, k.hit.top + gap, k.hit.right - gap, k.hit.bottom - gap)
            // 端のキーは外側の余白もタッチ範囲に含める
            if (k.row == 0) k.hit.top = 0f
            if (k.row == KeyLayout.ROWS - 1) k.hit.bottom = height.toFloat()
        }
    }

    // ---- 描画 ----

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Theme.background)
        iconPaint.color = Theme.text
        for (k in keys) drawKey(canvas, k, press?.key === k)
        for (k in quickKeys) drawKey(canvas, k, press?.key === k)
    }

    private fun drawKey(canvas: Canvas, k: Key, pressed: Boolean) {
        val spec = k.spec
        val isChar = spec is KeySpec.Kana || (spec is KeySpec.Text && !spec.funcStyle) ||
            (spec is KeySpec.Func && (spec.action == Action.FACE_MOD || spec.action == Action.SPACE))
        val isEnter = spec is KeySpec.Func && spec.action == Action.ENTER
        val color = when {
            isChar -> if (pressed) Theme.charKeyPressed else Theme.charKey
            isEnter -> if (pressed) Theme.enterKeyPressed else Theme.enterKey
            else -> if (pressed) Theme.funcKeyPressed else Theme.funcKey
        }
        val r = k.rect
        fill.color = Theme.keyShadow
        canvas.drawRoundRect(r.left, r.top + density, r.right, r.bottom + density, radius, radius, fill)
        fill.color = color
        canvas.drawRoundRect(r, radius, radius, fill)

        val big = r.height() * 0.40f
        val mid = r.height() * 0.28f
        when (spec) {
            is KeySpec.Kana -> {
                if (spec.key.id == "punct") drawPunctLabel(canvas, r, big) else drawText(canvas, spec.label, r, big)
            }
            is KeySpec.Text -> drawTextKey(canvas, spec, r)
            is KeySpec.Func -> drawFuncLabel(canvas, spec.action, r, mid)
        }
    }

    private fun drawText(canvas: Canvas, s: String, r: RectF, size: Float, color: Int = Theme.text, dx: Float = 0f, dy: Float = 0f) {
        textPaint.textSize = size * textScale
        textPaint.color = color
        val fm = textPaint.fontMetrics
        val y = r.centerY() - (fm.ascent + fm.descent) / 2 + dy
        canvas.drawText(s, r.centerX() + dx, y, textPaint)
    }

    /** 英字・数字キー：中央に大きく、フリックで入る文字を小さく灰色で。 */
    private fun drawTextKey(canvas: Canvas, spec: KeySpec.Text, r: RectF) {
        val h = r.height()
        val label = if (spec.letter) (if (shifted) spec.center.uppercase() else spec.center.lowercase()) else spec.center
        if (kind == LayoutKind.ALPHA) {
            drawText(canvas, label, r, h * 0.42f, dy = h * 0.08f)
            spec.chars[Flick.UP]?.let { drawText(canvas, it, r, h * 0.20f, Theme.subText, dy = -h * 0.30f) }
        } else {
            drawText(canvas, label, r, h * 0.40f)
            val small = h * 0.20f
            spec.chars[Flick.LEFT]?.let { drawText(canvas, it, r, small, Theme.subText, dx = -r.width() * 0.33f) }
            spec.chars[Flick.UP]?.let { drawText(canvas, it, r, small, Theme.subText, dy = -h * 0.32f) }
            spec.chars[Flick.RIGHT]?.let { drawText(canvas, it, r, small, Theme.subText, dx = r.width() * 0.33f) }
        }
    }

    private fun drawPunctLabel(canvas: Canvas, r: RectF, size: Float) {
        drawText(canvas, "?", r, size * 0.9f, dy = -size * 0.15f)
        val small = size * 0.45f
        drawText(canvas, "。", r, small, dx = -size * 0.55f, dy = size * 0.45f)
        drawText(canvas, "、", r, small, dy = size * 0.5f)
        drawText(canvas, "!", r, small, dx = size * 0.55f, dy = size * 0.35f)
    }

    private fun drawFuncLabel(canvas: Canvas, action: Action, r: RectF, size: Float) {
        when (action) {
            Action.SYMBOL -> drawText(canvas, "記号", r, size)
            Action.LEFT -> drawText(canvas, "←", r, size * 1.1f)
            Action.RIGHT -> drawText(canvas, "→", r, size * 1.1f)
            Action.NUM_KANA -> drawText(canvas, if (composing) "カナ" else "123", r, size)
            Action.NUMBER -> drawText(canvas, "123", r, size)
            Action.NUM_BACK -> Icons.back(canvas, r, size, iconPaint)
            Action.MODE -> {
                // 今のモードの文字を赤くする（かな：「あ」が赤、英字：「A」が赤）
                val alpha = kind == LayoutKind.ALPHA
                textPaint.textSize = size * 1.1f
                val wa = textPaint.measureText("あ")
                val wA = textPaint.measureText("A")
                val total = wa + wA
                drawText(canvas, "あ", r, size * 1.1f, if (alpha) Theme.text else Theme.accent, dx = -total / 2 + wa / 2)
                drawText(canvas, "A", r, size * 1.1f, if (alpha) Theme.accent else Theme.text, dx = total / 2 - wA / 2)
            }
            Action.FACE_MOD -> if (composing) {
                drawText(canvas, "小", r, size * 1.1f, dx = -size * 0.2f, dy = size * 0.15f)
                drawText(canvas, "゛゜", r, size * 0.6f, dx = size * 0.45f, dy = -size * 0.45f)
            } else {
                drawText(canvas, "^_^", r, size * 1.1f)
            }
            Action.BACKSPACE -> Icons.backspace(canvas, r, size, iconPaint)
            Action.SPACE_CONVERT -> if (composing) drawText(canvas, "変換", r, size) else Icons.space(canvas, r, size, iconPaint)
            Action.SPACE -> Icons.space(canvas, r, size, iconPaint)
            Action.SHIFT -> drawShift(canvas, r, size)
            Action.ENTER -> {
                val label = enterLabel
                if (composing || label == null) Icons.enter(canvas, r, size, iconPaint) else drawText(canvas, label, r, size)
            }
        }
    }

    /** ⇧：オフは線、大文字は塗りつぶし、固定は塗りつぶし＋下線。 */
    private fun drawShift(canvas: Canvas, r: RectF, size: Float) {
        val cx = r.centerX()
        val cy = r.centerY()
        val w = size * 1.1f
        val h = size * 1.0f
        val top = cy - h / 2
        val mid = cy
        val bottom = cy + h * 0.35f
        val stem = w * 0.22f
        val p = Path().apply {
            moveTo(cx, top)
            lineTo(cx + w / 2, mid)
            lineTo(cx + stem, mid)
            lineTo(cx + stem, bottom)
            lineTo(cx - stem, bottom)
            lineTo(cx - stem, mid)
            lineTo(cx - w / 2, mid)
            close()
        }
        if (shifted) {
            fill.color = Theme.text
            canvas.drawPath(p, fill)
        } else {
            canvas.drawPath(p, iconPaint)
        }
        if (capsLock) {
            val y = bottom + h * 0.2f
            canvas.drawLine(cx - stem, y, cx + stem, y, iconPaint)
        }
    }

    // ---- タッチ ----

    private fun keyAt(x: Float, y: Float): Key? = keys.firstOrNull { it.hit.contains(x, y) }
        ?: quickKeys.firstOrNull { it.hit.contains(x, y) }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                // 前の指がまだ離れていなければ、その時点で確定させる（速打ち対策）
                press?.let { release(it) }
                val i = e.actionIndex
                val x = e.getX(i)
                val y = e.getY(i)
                // すき間（横向きの空いた部分など）は反応しない
                val key = keyAt(x, y) ?: return true
                startPress(Press(e.getPointerId(i), key, x, y))
            }
            MotionEvent.ACTION_MOVE -> {
                val p = press ?: return true
                val i = e.findPointerIndex(p.pointerId)
                if (i < 0) return true
                if (isSpace(p.key)) moveCursor(p, e.getX(i)) else updateDirection(p, e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val p = press ?: return true
                val i = e.actionIndex
                if (e.getPointerId(i) == p.pointerId) {
                    updateDirection(p, e.getX(i), e.getY(i))
                    release(p)
                }
            }
            MotionEvent.ACTION_CANCEL -> press?.let { cancel() }
        }
        return true
    }

    /** フリックガイドに出す文字。英字は ⇧ に合わせる。 */
    private fun guideChars(spec: KeySpec): Map<Flick, String>? = when (spec) {
        is KeySpec.Kana -> if (inputMode.flickEnabled) spec.chars else mapOf(Flick.CENTER to spec.key.center)
        is KeySpec.Text -> if (spec.letter) {
            spec.chars.mapValues { (d, c) -> if (d == Flick.CENTER) (if (shifted) c.uppercase() else c.lowercase()) else c }
        } else {
            spec.chars
        }
        is KeySpec.Func -> null
    }

    /**
     * ポップアップを出す。
     * - 「フリックを表示」：上下左右の文字を十字に（選んでいる方向を色付き）
     * - 「ポップアップを表示」だけ：選んでいる文字を1つ大きく
     * - 「長押しでポップアップ」：長押しになるまで出さない
     */
    private fun showGuide(p: Press, dir: Flick) {
        if (longPressPopup && !p.popupArmed) return
        val all = guideChars(p.key.spec) ?: return
        val shown = if (all.containsKey(dir)) dir else Flick.CENTER
        when {
            // フリックを表示：上下左右の文字を十字に。ポップアップもオンなら、選んでいる文字を色付きで強調
            showFlick && all.size > 1 -> guide.show(all, p.key.rect, shown, highlight = showPopup)
            // ポップアップだけ：選んでいる文字を1つ、指で隠れないようキーの1つ上に大きく
            showPopup -> guide.show(mapOf(Flick.CENTER to all.getValue(shown)), p.key.rect, Flick.CENTER, above = true)
            else -> guide.dismiss()
        }
    }

    private val armPopup = Runnable {
        val p = press ?: return@Runnable
        p.popupArmed = true
        showGuide(p, p.direction)
    }

    private fun startPress(p: Press) {
        press = p
        feedback(p.key)
        when (val spec = p.key.spec) {
            is KeySpec.Kana, is KeySpec.Text -> {
                if (longPressPopup) handler.postDelayed(armPopup, POPUP_DELAY_MS) else showGuide(p, Flick.CENTER)
                if (spec is KeySpec.Text && spec.chars.containsKey(Flick.UP)) {
                    handler.postDelayed(longPress, LONG_PRESS_MS)
                }
            }
            is KeySpec.Func -> when (spec.action) {
                // 押した瞬間に1回、長押しで連続
                Action.BACKSPACE, Action.LEFT, Action.RIGHT -> {
                    listener.onAction(spec.action)
                    p.consumed = true
                    handler.postDelayed(repeat, REPEAT_START_MS)
                }
                else -> handler.postDelayed(longPress, LONG_PRESS_MS)
            }
        }
        invalidate()
    }

    private val repeat = object : Runnable {
        override fun run() {
            val p = press ?: return
            val spec = p.key.spec as? KeySpec.Func ?: return
            listener.onAction(spec.action)
            handler.postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }

    private val longPress = Runnable {
        val p = press ?: return@Runnable
        when (val spec = p.key.spec) {
            // 英字・数字の長押し：小さく書かれた文字（上フリックの文字）を入れる
            is KeySpec.Text -> if (p.direction == Flick.CENTER) {
                p.consumed = true
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                p.popupArmed = true
                showGuide(p, Flick.UP)
                listener.onText(spec, Flick.UP)
            }
            is KeySpec.Func -> if (isSpace(p.key)) {
                if (p.cursorX.isNaN()) startCursor(p)
            } else if (listener.onLongPress(spec.action)) {
                p.consumed = true
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
            is KeySpec.Kana -> Unit
        }
    }

    private fun updateDirection(p: Press, x: Float, y: Float) {
        if (p.consumed) return
        val spec = p.key.spec
        val flickable = (spec is KeySpec.Kana && inputMode.flickEnabled) || spec is KeySpec.Text
        if (!flickable) return
        val dx = x - p.downX
        val dy = y - p.downY
        val dir = when {
            hypot(dx, dy) < flickThreshold -> Flick.CENTER
            abs(dx) > abs(dy) -> if (dx < 0) Flick.LEFT else Flick.RIGHT
            else -> if (dy < 0) Flick.UP else Flick.DOWN
        }
        if (dir != p.direction) {
            p.direction = dir
            if (dir != Flick.CENTER) handler.removeCallbacks(longPress)
            showGuide(p, dir)
        }
    }

    private fun release(p: Press) {
        handler.removeCallbacks(repeat)
        handler.removeCallbacks(longPress)
        handler.removeCallbacks(armPopup)
        guide.dismiss()
        press = null
        if (!p.consumed) {
            when (val spec = p.key.spec) {
                is KeySpec.Kana -> listener.onKana(spec, p.direction)
                is KeySpec.Text -> listener.onText(spec, p.direction)
                is KeySpec.Func -> listener.onAction(spec.action)
            }
        }
        invalidate()
    }

    fun cancel() {
        handler.removeCallbacks(repeat)
        handler.removeCallbacks(longPress)
        handler.removeCallbacks(armPopup)
        guide.dismiss()
        press = null
        invalidate()
    }

    override fun onDetachedFromWindow() {
        cancel()
        super.onDetachedFromWindow()
    }

    companion object {
        private const val REPEAT_START_MS = 400L
        private const val REPEAT_INTERVAL_MS = 50L
        private const val LONG_PRESS_MS = 400L
        private const val POPUP_DELAY_MS = 300L

        /** 空白キーでカーソルを1文字動かす指の移動量（dp）。 */
        private const val CURSOR_STEP_DP = 12f
    }
}
