package keyboard.app

import android.content.Context
import android.graphics.drawable.Icon
import android.os.Bundle
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InlineSuggestion
import android.view.inputmethod.InlineSuggestionsRequest
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.inline.InlinePresentationSpec
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.common.TextViewStyle
import androidx.autofill.inline.common.ViewStyle
import androidx.autofill.inline.v1.InlineSuggestionUi

/**
 * インライン自動入力：ログイン欄で、パスワード管理アプリ（Bitwarden・Google パスワード マネージャーなど）の
 * ログイン情報をキーボードの候補バーの場所に出す。
 * どのアプリの情報が出るかは、Android の「自動入力サービス」の設定で決まる。
 */
object InlineAutofill {

    /** 自動入力サービスに「この見た目で候補を作ってください」と頼む内容。 */
    fun request(context: Context, maxCount: Int = 6): InlineSuggestionsRequest {
        val dp = context.resources.displayMetrics.density
        val chip = ViewStyle.Builder()
            .setBackground(Icon.createWithResource(context, R.drawable.inline_chip))
            .setPadding((12 * dp).toInt(), 0, (12 * dp).toInt(), 0)
            .build()
        val style = InlineSuggestionUi.newStyleBuilder()
            .setChipStyle(chip)
            .setSingleIconChipStyle(chip)
            .setTitleStyle(TextViewStyle.Builder().setTextColor(UiColors.text).setTextSize(14f).build())
            .setSubtitleStyle(TextViewStyle.Builder().setTextColor(UiColors.subText).setTextSize(12f).build())
            .build()
        val styles: Bundle = UiVersions.newStylesBuilder().addStyle(style).build()
        val h = (40 * dp).toInt()
        val spec = InlinePresentationSpec.Builder(Size((80 * dp).toInt(), h), Size((300 * dp).toInt(), h))
            .setStyle(styles)
            .build()
        return InlineSuggestionsRequest.Builder(listOf(spec))
            .setMaxSuggestionCount(maxCount)
            .build()
    }
}

/** ログイン情報の候補を横に並べる帯（候補バーと同じ場所に出す）。 */
class InlineBar(context: Context) : HorizontalScrollView(context) {
    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val p = (6 * resources.displayMetrics.density).toInt()
        setPadding(p, 0, p, 0)
    }

    /** 高さ（px）。候補バーと同じにする。 */
    var barHeight: Int = (48 * resources.displayMetrics.density).toInt()

    init {
        isHorizontalScrollBarEnabled = false
        addView(row, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        visibility = View.GONE
    }

    /** パスワード欄の「🔒 Bitwarden」などのボタン（いちばん右に出す）。 */
    private var helperView: android.widget.TextView? = null

    fun setHelper(label: String?, onTap: () -> Unit) {
        helperView?.let { row.removeView(it) }
        helperView = null
        if (label == null) return
        val dp = resources.displayMetrics.density
        val v = android.widget.TextView(context).apply {
            text = label
            textSize = 15f
            setTextColor(Theme.text)
            gravity = Gravity.CENTER
            val p = (14 * dp).toInt()
            setPadding(p, 0, p, 0)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Theme.funcKey)
                cornerRadius = 16 * dp
            }
            setOnClickListener { onTap() }
        }
        helperView = v
        row.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (36 * dp).toInt()).apply {
            val m = (4 * dp).toInt()
            setMargins(m, 0, m, 0)
            gravity = Gravity.CENTER_VERTICAL
        })
    }

    /** 認証コードの候補（いちばん左に出す）。 */
    private var otpView: android.widget.TextView? = null

    val hasSuggestions: Boolean get() = row.childCount > 0

    /** 認証コードを出す（null なら消す）。タップで onTap。 */
    fun setOtp(code: OtpStore.Code?, onTap: (OtpStore.Code) -> Unit) {
        otpView?.let { row.removeView(it) }
        otpView = null
        if (code == null) return
        val dp = resources.displayMetrics.density
        val v = android.widget.TextView(context).apply {
            text = "🔑 ${code.code}　${code.from}"
            textSize = 15f
            setTextColor(Theme.text)
            gravity = Gravity.CENTER
            val p = (14 * dp).toInt()
            setPadding(p, 0, p, 0)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Theme.charKey)
                setStroke(dp.toInt().coerceAtLeast(1), Theme.guideHighlight)
                cornerRadius = 16 * dp
            }
            setOnClickListener { onTap(code) }
        }
        otpView = v
        row.addView(v, 0, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (36 * dp).toInt()).apply {
            val m = (4 * dp).toInt()
            setMargins(m, 0, m, 0)
            gravity = Gravity.CENTER_VERTICAL
        })
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(barHeight, MeasureSpec.EXACTLY))
    }

    /** ログイン情報の候補を消す（認証コードは残す）。 */
    fun clear() {
        for (i in row.childCount - 1 downTo 0) {
            val c = row.getChildAt(i)
            if (c !== otpView && c !== helperView) row.removeViewAt(i)
        }
    }

    /** 自動入力サービスから届いた候補を表示用の部品にして並べる。 */
    fun show(suggestions: List<InlineSuggestion>, onChanged: () -> Unit) {
        clear()
        val m = (4 * resources.displayMetrics.density).toInt()
        val size = Size(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        for (s in suggestions) {
            s.inflate(context, size, context.mainExecutor) { view ->
                if (view != null) {
                    val at = if (helperView != null) row.childCount - 1 else row.childCount
                    row.addView(view, at, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        setMargins(m, 0, m, 0)
                        gravity = Gravity.CENTER_VERTICAL
                    })
                    onChanged()
                }
            }
        }
        onChanged()
    }
}
