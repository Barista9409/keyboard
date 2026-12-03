package keyboard.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import keyboard.core.CandidateEngine
import keyboard.core.DictEntry
import keyboard.core.DictGroup
import keyboard.core.KaomojiCategories

/**
 * 辞書の一覧（設定画面から開く）。「通常」と「顔文字」のグループに分けて表示する。
 * 検索・カテゴリで絞り込み・並び替え・追加・編集・非表示・削除・一括取り込み・書き出しができる。
 */
class DictionaryActivity : Activity() {

    private val dp get() = resources.displayMetrics.density
    private val dict get() = Engine.dictionary

    private var group = DictGroup.NORMAL
    private var query = ""
    private var category: String? = null
    private var sort = Sort.USAGE
    private var showHidden = false
    private var rows: List<DictEntry> = emptyList()

    private enum class Sort(val label: String) { USAGE("よく使う順"), READING("読み順"), ADDED("登録順") }

    private lateinit var normalTab: Button
    private lateinit var kaomojiTab: Button
    private lateinit var categorySpinner: Spinner
    private lateinit var countText: TextView
    private val adapter = RowAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "辞書"
        Engine.init(this)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            val p = (8 * dp).toInt()
            setPadding(p, p, p, 0)
        }

        // いちばん上に「〈 辞書」。タップで設定のメニューに戻る
        actionBar?.hide()
        col.addView(SettingsActivity.backHeader(this, "辞書"))

        // グループのタブ
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        normalTab = Button(this).apply { text = DictGroup.NORMAL.label; setOnClickListener { selectGroup(DictGroup.NORMAL) } }
        kaomojiTab = Button(this).apply { text = DictGroup.KAOMOJI.label; setOnClickListener { selectGroup(DictGroup.KAOMOJI) } }
        tabs.addView(normalTab, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        tabs.addView(kaomojiTab, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        col.addView(tabs)

        col.addView(EditText(this).apply {
            hint = "🔍 読み・単語で検索"
            setSingleLine()
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString()?.trim().orEmpty()
                    reload()
                }
            })
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val filters = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        categorySpinner = Spinner(this)
        filters.addView(categorySpinner, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        filters.addView(Spinner(this).apply {
            adapter = ArrayAdapter(this@DictionaryActivity, android.R.layout.simple_spinner_dropdown_item, Sort.entries.map { it.label })
            onItemSelectedListener = selected { sort = Sort.entries[it]; reload() }
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        col.addView(filters)

        val options = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        options.addView(CheckBox(this).apply {
            hiddenBox = this
            text = "非表示も表示"
            setOnCheckedChangeListener { _, on -> showHidden = on; reload() }
        })
        countText = TextView(this).apply { gravity = Gravity.END }
        options.addView(countText, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        col.addView(options)

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(Button(this).apply { text = "＋ 追加"; setOnClickListener { ifReady { editDialog(null) } } }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        buttons.addView(Button(this).apply { text = "貼り付け"; setOnClickListener { ifReady { importDialog() } } }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        buttons.addView(Button(this).apply { text = "ファイル"; setOnClickListener { ifReady { pickFile() } } }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        buttons.addView(Button(this).apply { text = "書き出し"; setOnClickListener { export() } }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        buttons.addView(Button(this).apply { text = "選んで消す"; setOnClickListener { ifReady { setSelecting(true) } } }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        col.addView(buttons)

        // 選んで消すときの操作（まとめて選ぶ・消す・やめる）
        selectBar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val pick = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pick.addView(Button(this).apply { text = "長い文を選ぶ"; setOnClickListener { pickLong() } }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        pick.addView(Button(this).apply { text = "絵文字入りを選ぶ"; setOnClickListener { pickEmoji() } }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        pick.addView(Button(this).apply { text = "非表示を選ぶ"; setOnClickListener { pickHidden() } }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        pick.addView(Button(this).apply { text = "全部／解除"; setOnClickListener { pickAll() } }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        selectBar.addView(pick)
        // 顔文字：お気に入り以外を非表示に（変換にも出なくなる）
        selectBar.addView(Button(this).apply { text = "顔文字のお気に入り以外を非表示にする"; setOnClickListener { hideNonFavorites() } })
        // 選んだものへの操作（2段）
        fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun btn(label: String, w: Float = 1f, f: () -> Unit) = Button(this).apply { text = label; setOnClickListener { f() } } to w
        val act1 = row()
        deleteButton = Button(this).apply { text = "選んだ 0 件を削除"; setOnClickListener { deleteChosen() } }
        act1.addView(deleteButton, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1.4f))
        for ((v, w) in listOf(btn("非表示にする") { hideChosen() }, btn("表示に戻す") { unhideChosen() })) {
            act1.addView(v, LinearLayout.LayoutParams(0, WRAP_CONTENT, w))
        }
        selectBar.addView(act1)
        val act2 = row()
        onlyChosenButton = Button(this).apply { text = "選んだものだけ表示"; setOnClickListener { toggleOnlyChosen() } }
        for ((v, w) in listOf(btn("読みを外す") { removeReadingDialog() }, btn("分類を変える") { changeCategoryOfChosen() }, onlyChosenButton to 1f, btn("やめる", 0.7f) { setSelecting(false) })) {
            act2.addView(v, LinearLayout.LayoutParams(0, WRAP_CONTENT, w))
        }
        selectBar.addView(act2)
        col.addView(selectBar)

        col.addView(ListView(this).apply {
            adapter = this@DictionaryActivity.adapter
            setOnItemClickListener { _, _, pos, _ ->
                ifReady {
                    if (selecting) {
                        val e = rows[pos]
                        if (!chosen.remove(e)) chosen += e
                        updateChosen()
                    } else {
                        editDialog(rows[pos])
                    }
                }
            }
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        setContentView(col)
        countText.text = "読み込み中…"
        // キーボードの「記号」長押しから：選んだ文字を入れた登録画面を開く
        val prefill = intent.getStringExtra(EXTRA_WORD)
        Engine.whenUserDictionaryReady {
            if (isFinishing) return@whenUserDictionaryReady
            if (prefill != null) group = DictGroup.NORMAL
            selectGroup(group)
            if (prefill != null) editDialog(null, prefill)
        }
    }

    /** 辞書の読み込みが終わってから操作する（終わる前の変更は消えてしまうため）。 */
    private fun ifReady(f: () -> Unit) {
        if (Engine.userDictionaryReady) f() else toast("辞書を読み込み中です。少し待ってください")
    }

    private fun selected(f: (Int) -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = f(position)
        override fun onNothingSelected(parent: AdapterView<*>?) = Unit
    }

    private fun selectGroup(g: DictGroup) {
        if (!Engine.userDictionaryReady) return
        group = g
        category = null
        normalTab.text = (if (g == DictGroup.NORMAL) "● " else "") + DictGroup.NORMAL.label
        kaomojiTab.text = (if (g == DictGroup.KAOMOJI) "● " else "") + DictGroup.KAOMOJI.label
        val cats = listOf("すべてのカテゴリ") + if (g == DictGroup.KAOMOJI) dict.kaomojiCategories else emptyList()
        categorySpinner.visibility = if (g == DictGroup.KAOMOJI) View.VISIBLE else View.INVISIBLE
        categorySpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, cats)
        categorySpinner.onItemSelectedListener = selected { category = if (it == 0) null else cats[it]; reload() }
        reload()
    }

    private fun reload() {
        var list = dict.entries(group).asSequence()
        if (!showHidden) list = list.filter { !it.hidden }
        category?.let { c -> list = list.filter { it.category == c } }
        if (query.isNotEmpty()) list = list.filter { e -> e.word.contains(query) || e.readings.any { it.contains(query) } }
        if (selecting && onlyChosen) list = list.filter { it in chosen }
        rows = when (sort) {
            Sort.USAGE -> list.sortedWith(compareByDescending<DictEntry> { it.favorite }.thenByDescending { it.count }.thenBy { it.order })
            Sort.READING -> list.sortedBy { it.readings.firstOrNull() ?: "￿" }
            Sort.ADDED -> list.sortedBy { it.order }
        }.toList()
        countText.text = "${rows.size} 件"
        adapter.notifyDataSetChanged()
    }

    private fun changed() {
        Engine.dictionaryChanged()
        reload()
    }

    // ---- 追加・編集 ----

    private fun editDialog(e: DictEntry?, prefill: String? = null) {
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (20 * dp).toInt()
            setPadding(p, (8 * dp).toInt(), p, 0)
        }
        val word = EditText(this).apply {
            hint = if (group == DictGroup.KAOMOJI) "顔文字" else "単語"
            setText(e?.word ?: prefill.orEmpty())
            isEnabled = e == null // 表記は登録するときだけ
        }
        val readings = EditText(this).apply {
            hint = "読み（ひらがな。複数はスペース区切り）"
            setText(e?.readings?.joinToString(" ").orEmpty())
        }
        // 分類（顔文字）。ボタンで一覧から選ぶ。最初から入っている顔文字も変えられる
        var chosenCategory = e?.category ?: category ?: "その他/その他"
        val cat = Button(this).apply {
            text = "分類：$chosenCategory"
            visibility = if (group == DictGroup.KAOMOJI) View.VISIBLE else View.GONE
            setOnClickListener {
                chooseCategory(chosenCategory) { c ->
                    chosenCategory = c
                    text = "分類：$c"
                }
            }
        }
        val fav = CheckBox(this).apply {
            text = "お気に入り（よく使うの先頭に出す）"
            isChecked = e?.favorite ?: false
            visibility = if (group == DictGroup.KAOMOJI) View.VISIBLE else View.GONE
        }
        form.addView(word)
        form.addView(readings)
        form.addView(cat)
        form.addView(fav)
        if (e != null) {
            form.addView(TextView(this).apply {
                text = (if (e.builtin) "最初から入っている項目" else "自分で登録した項目") + "・使った回数 ${e.count}"
                setTextColor(Color.GRAY)
            })
        }

        val b = AlertDialog.Builder(this)
            .setTitle(if (e == null) "追加（${group.label}）" else "編集")
            .setView(form)
            .setNegativeButton("キャンセル", null)
            .setPositiveButton("保存") { _, _ ->
                val rs = readings.text.toString().split(' ', '　').map { it.trim() }.filter { it.isNotEmpty() }
                if (e == null) {
                    val w = word.text.toString().trim()
                    if (w.isEmpty()) {
                        toast("単語を入れてください")
                        return@setPositiveButton
                    }
                    if (group == DictGroup.NORMAL && rs.isEmpty()) {
                        toast("読みを入れてください")
                        return@setPositiveButton
                    }
                    dict.add(w, rs, group, if (group == DictGroup.KAOMOJI) chosenCategory else "").favorite = fav.isChecked
                } else {
                    // 最初から入っている項目は、元の読みは消さずに足すだけ
                    e.readings = if (e.builtin) (e.builtinReadings + rs).distinct() else rs
                    if (e.group == DictGroup.KAOMOJI && e.category != chosenCategory) {
                        e.category = chosenCategory
                        Engine.dictionaryChanged()
                        selectGroup(group)
                    }
                    e.favorite = fav.isChecked
                }
                changed()
            }
        if (e != null) {
            b.setNeutralButton(if (e.hidden) "表示する" else "非表示") { _, _ ->
                e.hidden = !e.hidden
                changed()
            }
        }
        val dialog = b.show()
        if (e != null && !e.builtin) {
            // 自分で登録した項目は削除もできる（ボタンを1つ足す）
            form.addView(Button(this).apply {
                text = "削除"
                setOnClickListener {
                    AlertDialog.Builder(this@DictionaryActivity)
                        .setMessage("「${e.word}」を削除しますか？")
                        .setNegativeButton("やめる", null)
                        .setPositiveButton("削除") { _, _ ->
                            dict.remove(e)
                            changed()
                            dialog.dismiss()
                        }
                        .show()
                }
            })
        }
    }

    private fun importDialog() {
        val input = EditText(this).apply {
            hint = if (group == DictGroup.KAOMOJI) "(^^)\tにこ にこにこ\n(T_T)\tえーん" else "山田\tやまだ"
            minLines = 6
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        val common = EditText(this).apply {
            hint = "全部に付ける読み（例：うぇーい）"
            setSingleLine()
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (20 * dp).toInt()
            setPadding(p, (8 * dp).toInt(), p, 0)
            addView(TextView(this@DictionaryActivity).apply {
                text = "1行に1件。「表記<タブ>読み（スペース区切り）<タブ>カテゴリ」。読み・カテゴリは省略できます。サイトの顔文字をまとめてコピーして貼り、下の「全部に付ける読み」を入れると、全部にその読みが付きます。すでにある項目には読みを足します。"
            })
            addView(input)
            addView(common)
        }
        AlertDialog.Builder(this)
            .setTitle("一括取り込み（${group.label}）")
            .setView(form)
            .setNegativeButton("キャンセル", null)
            .setPositiveButton("取り込む") { _, _ ->
                val extra = common.text.toString().split(' ', '　').map { it.trim() }.filter { it.isNotEmpty() }
                val n = dict.import(input.text.toString(), group, if (group == DictGroup.KAOMOJI) category ?: "" else "", extra)
                changed()
                selectGroup(group)
                toast("$n 件取り込みました")
            }
            .show()
    }

    /** ファイルから取り込む（ダウンロードした .txt / .tsv を選ぶ）。 */
    private fun pickFile() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/*", "application/octet-stream"))
        }, REQUEST_FILE)
    }

    @Deprecated("Activity の古い API だが、追加のライブラリなしで使えるのでこれを使う")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_FILE || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val text = try {
            contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty().removePrefix("\uFEFF")
        } catch (e: Exception) {
            toast("ファイルを読めません: ${e.message}")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("ファイルから取り込み（${group.label}）")
            .setMessage("${text.lineSequence().count { it.isNotBlank() && !it.startsWith("#") }} 行を「${group.label}」に取り込みます。すでにある項目には読みを足します。")
            .setNegativeButton("やめる", null)
            .setPositiveButton("取り込む") { _, _ ->
                val n = dict.import(text, group, if (group == DictGroup.KAOMOJI) category ?: "" else "")
                changed()
                selectGroup(group) // カテゴリが増えたかもしれないので作り直す
                toast("$n 件取り込みました")
            }
            .show()
    }

    private fun export() {
        val text = dict.export(group)
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }, "${group.label}の書き出し"))
    }

    companion object {
        /** 登録する単語（キーボードから開いたとき）。 */
        const val EXTRA_WORD = "keyboard.app.extra.WORD"

        private const val REQUEST_FILE = 1
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ---- 選んで消す ----

    private var selecting = false
    private val chosen = LinkedHashSet<DictEntry>()

    /** 選んだものだけを一覧に出す（何が選ばれたか確かめる・外すため）。 */
    private var onlyChosen = false
    private lateinit var onlyChosenButton: Button

    private fun toggleOnlyChosen() {
        onlyChosen = !onlyChosen
        onlyChosenButton.text = if (onlyChosen) "全部を表示" else "選んだものだけ表示"
        reload()
    }
    private lateinit var selectBar: LinearLayout
    private lateinit var deleteButton: Button

    private fun setSelecting(on: Boolean) {
        selecting = on
        chosen.clear()
        if (onlyChosen) toggleOnlyChosen()
        selectBar.visibility = if (on) View.VISIBLE else View.GONE
        updateChosen()
    }

    private fun updateChosen() {
        deleteButton.text = "選んだ ${chosen.size} 件を削除"
        if (onlyChosen) reload() else adapter.notifyDataSetChanged()
    }

    private lateinit var hiddenBox: CheckBox

    /** 長い項目を全部選ぶ（今の一覧の中から）。単語の長さか読みの長さかと、何文字以上かを選ぶ。 */
    private fun pickLong() {
        val lengths = listOf(10, 15, 20, 30)
        fun readingLen(e: DictEntry) = e.readings.maxOfOrNull { it.length } ?: 0
        val choices = lengths.map { n -> "単語が $n 文字以上（${rows.count { it.word.length >= n }} 件）" to { e: DictEntry -> e.word.length >= n } } +
            lengths.map { n -> "読みが $n 文字以上（${rows.count { readingLen(it) >= n }} 件）" to { e: DictEntry -> readingLen(e) >= n } }
        AlertDialog.Builder(this)
            .setTitle("どの長さを選びますか")
            .setItems(choices.map { it.first }.toTypedArray()) { _, i ->
                chosen += rows.filter(choices[i].second)
                updateChosen()
            }
            .setNegativeButton("キャンセル", null)
            .show()
    }

    /** 非表示の項目を全部選ぶ（非表示も一覧に出す）。 */
    private fun pickHidden() {
        if (!showHidden) hiddenBox.isChecked = true
        val list = rows.filter { it.hidden }
        chosen += list
        updateChosen()
        toast(if (list.isEmpty()) "非表示の項目はありません" else "非表示を ${list.size} 件選びました。「表示に戻す」で戻せます")
    }

    /** 読みを外す：選んだ項目（選んでいなければ今のグループ全部）から、入れた読みを外す。 */
    private fun removeReadingDialog() {
        val input = EditText(this).apply { hint = "外す読み（例：にこ）"; setSingleLine() }
        val targets = chosen.toList().ifEmpty { dict.entries(group) }
        AlertDialog.Builder(this)
            .setTitle(if (chosen.isEmpty()) "「${group.label}」の全部から読みを外す" else "選んだ ${chosen.size} 件から読みを外す")
            .setView(input)
            .setPositiveButton("外す") { _, _ ->
                val r = input.text.toString().trim()
                if (r.isEmpty()) return@setPositiveButton
                val n = dict.removeReading(r, targets)
                toast(if (n == 0) "「$r」の読みはありませんでした" else "$n 件から「$r」を外しました")
                setSelecting(false)
                changed()
            }
            .setNegativeButton("キャンセル", null)
            .show()
    }

    // ---- 分類 ----

    /** 分類を選ぶ（今ある分類の一覧＋新しい分類）。 */
    private fun chooseCategory(current: String, onPick: (String) -> Unit) {
        val all = (KaomojiCategories.ORDER + dict.kaomojiCategories).distinct()
            .sortedWith(compareBy({ KaomojiCategories.rank(it) }, { it }))
        val labels = all.map { if (it == current) "● $it" else it } + "＋ 新しい分類を作る…"
        AlertDialog.Builder(this)
            .setTitle("分類を選ぶ")
            .setItems(labels.toTypedArray()) { _, i ->
                if (i < all.size) {
                    onPick(all[i])
                } else {
                    val input = EditText(this).apply { hint = "大分類/小分類（例：行動/仕事）"; setSingleLine() }
                    AlertDialog.Builder(this)
                        .setTitle("新しい分類")
                        .setMessage("「/」の前が上の段、後ろが下の段のタブになります。「/」がなければ「その他」の中に作ります")
                        .setView(input)
                        .setPositiveButton("作る") { _, _ ->
                            val t = input.text.toString().trim()
                            if (t.isNotEmpty()) onPick(KaomojiCategories.of(t))
                        }
                        .setNegativeButton("キャンセル", null)
                        .show()
                }
            }
            .setNegativeButton("キャンセル", null)
            .show()
    }

    /** 選んだ顔文字の分類をまとめて変える。 */
    private fun changeCategoryOfChosen() {
        val list = chosen.filter { it.group == DictGroup.KAOMOJI }
        if (list.isEmpty()) return toast("顔文字を選んでください")
        chooseCategory("") { c ->
            list.forEach { it.category = c }
            toast("${list.size} 件を「$c」にしました")
            setSelecting(false)
            Engine.dictionaryChanged()
            selectGroup(group) // 分類の一覧を作り直す
        }
    }

    /** 選んだ項目を非表示にする（変換にもパネルにも出ない。「表示に戻す」で戻せる）。 */
    private fun hideChosen() {
        if (chosen.isEmpty()) return toast("非表示にするものを選んでください")
        val n = chosen.count { !it.hidden }
        chosen.forEach { it.hidden = true }
        toast("$n 件を非表示にしました")
        setSelecting(false)
        changed()
    }

    /** 顔文字のお気に入り以外を、まとめて非表示にする。 */
    private fun hideNonFavorites() {
        val targets = dict.entries(DictGroup.KAOMOJI).filter { !it.favorite && !it.hidden }
        val fav = dict.entries(DictGroup.KAOMOJI).count { it.favorite }
        if (targets.isEmpty()) return toast("非表示にする顔文字はありません")
        AlertDialog.Builder(this)
            .setTitle("お気に入り以外を非表示にしますか？")
            .setMessage("お気に入りの $fav 件だけを残し、${targets.size} 件を非表示にします（変換にも出なくなります）。\n「非表示を選ぶ」→「表示に戻す」で戻せます")
            .setPositiveButton("非表示にする") { _, _ ->
                targets.forEach { it.hidden = true }
                toast("${targets.size} 件を非表示にしました")
                setSelecting(false)
                changed()
            }
            .setNegativeButton("キャンセル", null)
            .show()
    }

    /** 選んだ非表示の項目を表示に戻す。 */
    private fun unhideChosen() {
        val list = chosen.filter { it.hidden }
        if (list.isEmpty()) return toast("選んだ中に非表示の項目がありません")
        list.forEach { it.hidden = false }
        toast("${list.size} 件を表示に戻しました")
        setSelecting(false)
        changed()
    }

    private fun pickEmoji() {
        val list = rows.filter { CandidateEngine.hasEmoji(it.word) }
        chosen += list
        updateChosen()
        toast("絵文字入りを ${list.size} 件選びました")
    }

    private fun pickAll() {
        if (rows.all { it in chosen }) chosen.removeAll(rows.toSet()) else chosen += rows
        updateChosen()
    }

    /** 選んだものを消す（最初から入っているものは非表示にする）。 */
    private fun deleteChosen() {
        if (chosen.isEmpty()) return toast("消すものを選んでください")
        val builtin = chosen.count { it.builtin }
        val preview = chosen.take(200).joinToString("\n") { "・" + it.word } + if (chosen.size > 200) "\n…ほか ${chosen.size - 200} 件" else ""
        val tv = TextView(this).apply {
            text = preview
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            val p = (20 * dp).toInt()
            setPadding(p, (8 * dp).toInt(), p, 0)
        }
        AlertDialog.Builder(this)
            .setTitle("選んだ ${chosen.size} 件を削除しますか？")
            .setMessage("辞書から完全に消します（戻せません）。" + (if (builtin > 0) "最初から入っている顔文字 $builtin 件も消えます。" else "") +
                "\n残しておきたいときは「非表示にする」を使ってください")
            // 一覧は高さを決めてその中でスクロール（長いと「消す」ボタンが画面の外に出てしまうため）
            .setView(android.widget.FrameLayout(this).apply {
                addView(android.widget.ScrollView(this@DictionaryActivity).apply { addView(tv) },
                    android.widget.FrameLayout.LayoutParams(MATCH_PARENT, (resources.displayMetrics.heightPixels * 0.4f).toInt()))
            })
            .setPositiveButton("削除") { _, _ ->
                for (e in chosen.toList()) dict.delete(e)
                toast("${chosen.size} 件を削除しました")
                setSelecting(false)
                changed()
            }
            .setNegativeButton("キャンセル", null)
            .show()
    }

    override fun onPause() {
        Engine.saveNow()
        super.onPause()
    }

    // ---- 一覧の行 ----

    private inner class RowAdapter : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val v = (convertView as? TextView) ?: TextView(this@DictionaryActivity).apply {
                val p = (12 * dp).toInt()
                setPadding(p, p, p, p)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            }
            val e = rows[position]
            val star = if (e.favorite) "★ " else ""
            val count = if (e.count > 0) "　使用 ${e.count}" else ""
            val cat = if (e.group == DictGroup.KAOMOJI) "　[${e.category}]" else ""
            val box = if (selecting) (if (e in chosen) "☑ " else "☐ ") else ""
            v.text = "$box$star${e.word}\n${e.readings.joinToString(" ").ifEmpty { "（読みなし）" }}$cat$count${if (e.hidden) "　非表示" else ""}"
            v.setTextColor(if (e.hidden) Color.GRAY else UiColors.text)
            v.setBackgroundColor(if (selecting && e in chosen) 0x33FF5252 else Color.TRANSPARENT)
            return v
        }
    }
}
