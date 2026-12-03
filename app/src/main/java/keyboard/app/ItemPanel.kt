package keyboard.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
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

    /** 1行に1つずつ、左寄せで出すカテゴリ（コピーの履歴など長い文字）。 */
    var wideCategories: Set<String> = emptySet()

    /** 中身が空のときに出す説明（カテゴリ名 → 文）。 */
    var emptyMessages: Map<String, String> = emptyMap()

    /** 今開いているカテゴリの名前。 */
    val currentCategory: String? get() = categories.getOrNull(selected)?.first

    /** カテゴリ名と中身。開くたびに読み直す。 */
    var categoriesProvider: () -> List<Pair<String, List<String>>> = { emptyList() }

    private val dp = resources.displayMetrics.density
    private val tabs = LinearLayout(context).apply { orientation = HORIZONTAL }

    /** 2段目のタブ（「感情/喜び」のように / で分けた名前のときの小分類）。 */
    private val subTabs = LinearLayout(context).apply { orientation = HORIZONTAL }
    private val subScroll = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        addView(subTabs)
        visibility = GONE
    }
    private val grid = GridView(context)
    private var items: List<String> = emptyList()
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
                if (currentCategory !in wideCategories) grid.numColumns = value
            }
        }

    /** 見えている分だけ部品を作る（何千件あっても重くならないように）。 */
    private val adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val v = (convertView as? TextView) ?: TextView(context).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextSize(TypedValue.COMPLEX_UNIT_SP, itemTextSp)
                setTextColor(Theme.text)
                background = keyBackground(Theme.charKey)
                layoutParams = AbsListView.LayoutParams(AbsListView.LayoutParams.MATCH_PARENT, (44 * dp).toInt())
            }
            val wide = currentCategory in wideCategories
            v.gravity = if (wide) Gravity.CENTER_VERTICAL or Gravity.START else Gravity.CENTER
            val p = if (wide) (12 * dp).toInt() else 0
            v.setPadding(p, 0, p, 0)
            v.text = if (wide) items[position].replace('\n', ' ') else items[position]
            return v
        }
    }

    private val emptyView = TextView(context).apply {
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTextColor(Theme.text)
        visibility = GONE
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(Theme.background)

        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabs)
        }, LayoutParams(LayoutParams.MATCH_PARENT, (40 * dp).toInt()))
        addView(subScroll, LayoutParams(LayoutParams.MATCH_PARENT, (34 * dp).toInt()))

        grid.numColumns = columns
        val m = (2 * dp).toInt()
        grid.horizontalSpacing = m * 2
        grid.verticalSpacing = m * 2
        grid.setPadding(m, m, m, m)
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.adapter = adapter
        grid.setOnItemClickListener { _, v, pos, _ ->
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            listener.onItem(this, items[pos])
        }
        grid.setOnItemLongClickListener { _, v, pos, _ ->
            val done = listener.onItemLongPress(this, items[pos])
            if (done) v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            done
        }
        addView(android.widget.FrameLayout(context).apply {
            addView(grid, android.widget.FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(emptyView, android.widget.FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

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

    private fun groupOf(name: String) = name.substringBefore('/')

    /** タブを作る。名前に / があれば、1段目は大分類、2段目は小分類。 */
    private fun buildTabs() {
        tabs.removeAllViews()
        subTabs.removeAllViews()
        val current = categories.getOrNull(selected)?.first.orEmpty()
        val groups = categories.map { groupOf(it.first) }.distinct()
        for (g in groups) {
            val first = categories.indexOfFirst { groupOf(it.first) == g }
            tabs.addView(tab(g, groupOf(current) == g, 14f) {
                selected = first
                refresh()
                grid.setSelection(0)
            }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        }
        val subs = categories.withIndex().filter { '/' in it.value.first && groupOf(it.value.first) == groupOf(current) }
        subScroll.visibility = if (subs.isEmpty()) GONE else VISIBLE
        for ((i, c) in subs) {
            subTabs.addView(tab(c.first.substringAfter('/'), i == selected, 13f) {
                selected = i
                refresh()
                grid.setSelection(0)
            }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        }
    }

    private fun tab(label: String, on: Boolean, sp: Float, onClick: () -> Unit) = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(Theme.text)
        val p = (14 * dp).toInt()
        setPadding(p, 0, p, 0)
        setBackgroundColor(if (on) Theme.charKey else Theme.background)
        setOnClickListener { onClick() }
    }

    private fun showCategory() {
        items = categories.getOrNull(selected)?.second.orEmpty()
        grid.numColumns = if (currentCategory in wideCategories) 1 else columns
        val msg = currentCategory?.let { emptyMessages[it] }
        emptyView.text = msg.orEmpty()
        emptyView.visibility = if (items.isEmpty() && msg != null) VISIBLE else GONE
        adapter.notifyDataSetChanged()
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
