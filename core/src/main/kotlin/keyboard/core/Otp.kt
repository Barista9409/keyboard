package keyboard.core

/**
 * SMS などの文から、認証コード（ワンタイムパスワード・暗証番号・確認コード）を見つける。
 * 「認証コード」「code」などの言葉がある文の中の、4〜8 桁の数字を取り出す。
 * 金額・日付・時刻・電話番号のような数字は除く。
 */
object OtpExtractor {
    private val KEYWORDS = listOf(
        "認証", "確認コード", "確認番号", "コード", "暗証", "ワンタイム", "パスワード", "パスコード", "セキュリティ",
        "本人確認", "ログイン", "入力内容", "入力番号", "承認番号", "確認用", "ワンタイム", "番号は",
        "code", "otp", "pin", "passcode", "verification", "security", "one-time", "one time",
    )

    // 4〜8 桁（「123 456」「123-456」のような区切り1つも可）。前後が数字・英字に続かないもの
    private val CANDIDATE = Regex("""(?<![0-9A-Za-z０-９])([0-9０-９]{3,4}[ \-]?[0-9０-９]{1,4})(?![0-9A-Za-z０-９])""")

    fun extract(text: String): String? {
        if (text.isBlank()) return null
        val lower = text.lowercase()
        if (KEYWORDS.none { it in lower }) return null
        return CANDIDATE.findAll(text)
            .map { m -> m to normalize(m.groupValues[1]) }
            .filter { (_, code) -> code.length in 4..8 }
            .filterNot { (m, _) -> looksLikeOtherNumber(text, m.range) }
            // コードを示す言葉にいちばん近い数字を選ぶ
            .minByOrNull { (m, _) -> distanceToKeyword(lower, m.range) }
            ?.second
    }

    private fun normalize(s: String): String = buildString {
        for (c in s) {
            when (c) {
                in '0'..'9' -> append(c)
                in '０'..'９' -> append('0' + (c - '０'))
            }
        }
    }

    /** 金額（¥・円）、日付・時刻（/ : 年 月 日 時 分）、電話番号や小数（数字の間の - . ）っぽい数字。 */
    private fun looksLikeOtherNumber(text: String, r: IntRange): Boolean {
        val b1 = text.getOrNull(r.first - 1)
        val b2 = text.getOrNull(r.first - 2)
        val a1 = text.getOrNull(r.last + 1)
        val a2 = text.getOrNull(r.last + 2)
        if (b1 != null && b1 in "¥￥$/:") return true
        if (b1 == ' ' && b2 != null && b2 in "¥￥$") return true
        // 「090-1234」「1.234」のように、数字と数字の間の - . なら別の数字の一部
        if (b1 != null && b1 in "-." && b2?.isDigit() == true) return true
        if (a1 != null && a1 in "円/:年月日時分%") return true
        if (a1 != null && a1 in "-." && a2?.isDigit() == true) return true
        return false
    }

    private fun distanceToKeyword(lower: String, r: IntRange): Int =
        KEYWORDS.flatMap { k -> Regex(Regex.escape(k)).findAll(lower).map { it.range }.toList() }
            .minOfOrNull { k -> if (k.last < r.first) r.first - k.last else if (k.first > r.last) k.first - r.last else 0 }
            ?: Int.MAX_VALUE

    /** コピーした文がコードだけのとき（「123456」「123-456」など）。 */
    fun fromClipboard(text: String): String? {
        val t = text.trim()
        if (t.length > 12) return null
        if (!t.all { it.isDigit() || it == ' ' || it == '-' || it in '０'..'９' }) return null
        val code = normalize(t)
        return code.takeIf { it.length in 4..8 }
    }
}
