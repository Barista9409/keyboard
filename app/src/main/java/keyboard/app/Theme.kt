package keyboard.app

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

/** キーボードの色の組み合わせ。 */
data class Palette(
    val background: Int,
    val charKey: Int,
    val charKeyPressed: Int,
    val funcKey: Int,
    val funcKeyPressed: Int,
    val enterKey: Int,
    val enterKeyPressed: Int,
    val keyShadow: Int,
    val text: Int,
    val subText: Int,
    /** あA の今のモードの文字の色。 */
    val accent: Int,
    val guideHighlight: Int,
    val guideBorder: Int,
    val candidateBar: Int,
    val candidateSelected: Int,
)

/** 設定で選べるテーマ。 */
enum class ThemeChoice(val label: String) {
    LIGHT("ライト"),
    DARK("ダーク"),
    SYSTEM("端末に合わせる"),
    LAVENDER("ラベンダー"),
    SAKURA("さくら"),
    MINT("ミント"),
}

/**
 * 今のキーボードの色（キーボード・候補バー・パネル・フリックガイドが描くときに読む）。
 * 設定画面・辞書画面は使わない（いつも明るい色）。
 */
object Theme {
    private fun rgb(hex: Int) = Color.rgb(hex shr 16 and 0xFF, hex shr 8 and 0xFF, hex and 0xFF)

    /** Simeji に近い明るいグレー（最初の設定）。 */
    val LIGHT = Palette(
        background = rgb(0xE4E8EE), charKey = Color.WHITE, charKeyPressed = rgb(0xD5DAE2),
        funcKey = rgb(0xC8CED8), funcKeyPressed = rgb(0xAFB6C2), enterKey = rgb(0xAEB6C4), enterKeyPressed = rgb(0x959EAE),
        keyShadow = rgb(0xB4BAC4), text = rgb(0x333333), subText = rgb(0x777777), accent = rgb(0xC0504D),
        guideHighlight = rgb(0x4A7BD0), guideBorder = rgb(0xB0B6C0), candidateBar = Color.WHITE, candidateSelected = rgb(0xDCE8F8),
    )

    val DARK = Palette(
        background = rgb(0x1C1C21), charKey = rgb(0x3A3A42), charKeyPressed = rgb(0x50505A),
        funcKey = rgb(0x2A2A31), funcKeyPressed = rgb(0x3A3A42), enterKey = rgb(0x5B4FD9), enterKeyPressed = rgb(0x4A3FC0),
        keyShadow = rgb(0x111114), text = rgb(0xECECF1), subText = rgb(0x9C9CA8), accent = rgb(0xFF8A80),
        guideHighlight = rgb(0x6A5CFF), guideBorder = rgb(0x55555F), candidateBar = rgb(0x26262C), candidateSelected = rgb(0x3D3A66),
    )

    val LAVENDER = Palette(
        background = rgb(0xECE9FF), charKey = Color.WHITE, charKeyPressed = rgb(0xDCD6FF),
        funcKey = rgb(0xD5CEFF), funcKeyPressed = rgb(0xBFB5FF), enterKey = rgb(0x8E7FFF), enterKeyPressed = rgb(0x7464F0),
        keyShadow = rgb(0xC4BCF2), text = rgb(0x3A3355), subText = rgb(0x7D7699), accent = rgb(0x6A5CFF),
        guideHighlight = rgb(0x6A5CFF), guideBorder = rgb(0xBDB4F0), candidateBar = Color.WHITE, candidateSelected = rgb(0xE4DFFF),
    )

    val SAKURA = Palette(
        background = rgb(0xFCE7EE), charKey = Color.WHITE, charKeyPressed = rgb(0xF9D3E0),
        funcKey = rgb(0xF6CCDA), funcKeyPressed = rgb(0xEDB3C7), enterKey = rgb(0xEE8FAE), enterKeyPressed = rgb(0xE0779A),
        keyShadow = rgb(0xE9BCCB), text = rgb(0x4A2C36), subText = rgb(0x9A7380), accent = rgb(0xD94F7A),
        guideHighlight = rgb(0xE0779A), guideBorder = rgb(0xE6B8C7), candidateBar = Color.WHITE, candidateSelected = rgb(0xFDE0EA),
    )

    val MINT = Palette(
        background = rgb(0xE3F4EF), charKey = Color.WHITE, charKeyPressed = rgb(0xCFEDE4),
        funcKey = rgb(0xC3E7DC), funcKeyPressed = rgb(0xA9DACB), enterKey = rgb(0x6CC3AA), enterKeyPressed = rgb(0x55AF95),
        keyShadow = rgb(0xB5DBCF), text = rgb(0x24433A), subText = rgb(0x6A8A80), accent = rgb(0x2E9C7C),
        guideHighlight = rgb(0x3FAE8E), guideBorder = rgb(0xAAD7C9), candidateBar = Color.WHITE, candidateSelected = rgb(0xD9F2EA),
    )

    /** 今使っている色。 */
    var current: Palette = LIGHT
        private set

    fun resolve(context: Context, choice: ThemeChoice): Palette = when (choice) {
        ThemeChoice.LIGHT -> LIGHT
        ThemeChoice.DARK -> DARK
        ThemeChoice.LAVENDER -> LAVENDER
        ThemeChoice.SAKURA -> SAKURA
        ThemeChoice.MINT -> MINT
        ThemeChoice.SYSTEM ->
            if (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) DARK else LIGHT
    }

    /** 色を切り替える。変わったら true。 */
    fun use(p: Palette): Boolean {
        if (p == current) return false
        current = p
        return true
    }

    val background get() = current.background
    val charKey get() = current.charKey
    val charKeyPressed get() = current.charKeyPressed
    val funcKey get() = current.funcKey
    val funcKeyPressed get() = current.funcKeyPressed
    val enterKey get() = current.enterKey
    val enterKeyPressed get() = current.enterKeyPressed
    val keyShadow get() = current.keyShadow
    val text get() = current.text
    val subText get() = current.subText
    val accent get() = current.accent
    val guideHighlight get() = current.guideHighlight
    val guideBorder get() = current.guideBorder
    val candidateBar get() = current.candidateBar
    val candidateSelected get() = current.candidateSelected
}

/** 設定画面・辞書画面の色（テーマに関係なく明るい色）。 */
object UiColors {
    val text = Color.rgb(0x33, 0x33, 0x33)
    val subText = Color.rgb(0x77, 0x77, 0x77)
}
