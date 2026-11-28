package keyboard.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * 記号パネル・顔文字パネル。上にカテゴリのタブ、中央に一覧、下に「戻る・空白・⌫・⏎」。
 * 高さはキーボードと同じにする。
 *
 * @param itemTextSp 一覧の文字の大きさ
 */
@SuppressLint("ViewConstructor")
class ItemPanel(
    context: Context,
    private val listener: Listener,
    private val itemTextSp: Float,
) : LinearLayout(context) {

    interface Listener {
        fun onItem(panel: ItemPanel, item: String)

        /** 長押し。処理したら true。 */
        fun onItemLongPress(panel: ItemPanel, item: String): Boolean = false
        fun onAction(action: Action)
    }

    /** カテゴリ名と中身。開くたびに読み直す。 */
    var categoriesProvider: () -> List<Pair<String, List<String>>> = { emptyList() }

    private val dp = resources.displayMetrics.density
    private val tabs = LinearLayout(context).apply { orientation = HORIZONTAL }
    private val grid = GridLayout(context)
    private val gridScroll = ScrollView(context)
    private val backButton: TextView
    private var categories: List<Pair<String, List<String>>> = emptyList()
    private var selected = 0

    /** 「戻る」ボタンの文字（あいう／abc）。 */
    var backLabel: String = "あいう"
        set(value) {
            field = value
            backButton.text = value
        }

    /** パネル全体の高さ（px）。キーボードと同じにする。 */
    var panelHeight: Int = (200 * dp).toInt()
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }

    /** 1行に並べる数。 */
    var columns: Int = 8
        set(value) {
            if (field != value) {
                field = value
                showCategory()
            }
        }

    init {
        orientation = VERTICAL
        setBackgroundColor(Theme.background)

        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabs)
        }, LayoutParams(LayoutParams.MATCH_PARENT, (40 * dp).toInt()))

        gridScroll.addView(grid, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        addView(gridScroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        val bottom = LinearLayout(context).apply { orientation = HORIZONTAL }
        backButton = funcButton(backLabel) { listener.onAction(Action.NUM_BACK) }
        bottom.addView(backButton, weighted(1.5f))
        bottom.addView(funcButton("空白", charStyle = true) { listener.onAction(Action.SPACE) }, weighted(3f))
        bottom.addView(funcButton("⌫") { listener.onAction(Action.BACKSPACE) }, weighted(1.5f))
        bottom.addView(funcButton("⏎", enter = true) { listener.onAction(Action.ENTER) }, weighted(1.5f))
        addView(bottom, LayoutParams(LayoutParams.MATCH_PARENT, (48 * dp).toInt()))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(panelHeight, MeasureSpec.EXACTLY))
    }

    /** 開くたびに呼ぶ（「最近」「よく使う」を新しくする）。 */
    fun refresh() {
        categories = categoriesProvider()
        if (selected !in categories.indices) selected = 0
        buildTabs()
        showCategory()
    }

    private fun buildTabs() {
        tabs.removeAllViews()
        categories.forEachIndexed { i, (name, _) ->
            tabs.addView(TextView(context).apply {
                text = name
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(Theme.text)
                val p = (14 * dp).toInt()
                setPadding(p, 0, p, 0)
                setBackgroundColor(if (i == selected) Theme.charKey else Theme.background)
                setOnClickListener {
                    selected = i
                    refresh()
                    gridScroll.scrollTo(0, 0)
                }
            }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        }
    }

    private fun showCategory() {
        grid.removeAllViews()
        grid.columnCount = columns
        val items = categories.getOrNull(selected)?.second.orEmpty()
        val cellH = (44 * dp).toInt()
        for (s in items) {
            grid.addView(TextView(context).apply {
                text = s
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextSize(TypedValue.COMPLEX_UNIT_SP, itemTextSp)
                setTextColor(Theme.text)
                background = keyBackground(Theme.charKey)
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    listener.onItem(this@ItemPanel, s)
                }
                setOnLongClickListener {
                    val done = listener.onItemLongPress(this@ItemPanel, s)
                    if (done) it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    done
                }
            }, GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f),
            ).apply {
                width = 0
                height = cellH
                val m = (2 * dp).toInt()
                setMargins(m, m, m, m)
            })
        }
    }

    private fun keyBackground(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = 6 * dp
    }

    private fun funcButton(label: String, charStyle: Boolean = false, enter: Boolean = false, onClick: () -> Unit) =
        TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(Theme.text)
            background = keyBackground(
                when {
                    enter -> Theme.enterKey
                    charStyle -> Theme.charKey
                    else -> Theme.funcKey
                },
            )
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClick()
            }
        }

    /** 下の段のボタンの幅（重み）と余白。 */
    private fun weighted(weight: Float) = LayoutParams(0, LayoutParams.MATCH_PARENT, weight).apply {
        val m = (3 * dp).toInt()
        setMargins(m, m, m, m)
    }
}
