package keyboard.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OtpTest {
    @Test
    fun japaneseSms() {
        assertEquals("123456", OtpExtractor.extract("【LINE】認証番号：123456 この番号を他人に教えないでください"))
        assertEquals("4821", OtpExtractor.extract("ログイン確認コードは 4821 です。有効期限は10分です。"))
        assertEquals("739201", OtpExtractor.extract("ワンタイムパスワード：739 201"))
        assertEquals("552019", OtpExtractor.extract("認証コード ５５２０１９"))
    }

    @Test
    fun englishSms() {
        assertEquals("908112", OtpExtractor.extract("Your verification code is 908112. Do not share it."))
        assertEquals("1234", OtpExtractor.extract("G-1234 is your Google verification code."))
    }

    @Test
    fun ignoresAmountsDatesAndPlainMessages() {
        assertNull(OtpExtractor.extract("明日 12:30 に駅で待ち合わせね"))
        assertEquals("246810", OtpExtractor.extract("ご利用金額 ¥12000。認証コード 246810"))
        assertEquals("880011", OtpExtractor.extract("2026/11/28 のログイン。コード：880011"))
        assertNull(OtpExtractor.extract("今日のランチ 1200円だった"))
    }

    @Test
    fun clipboard() {
        assertEquals("123456", OtpExtractor.fromClipboard(" 123456 "))
        assertEquals("123456", OtpExtractor.fromClipboard("123-456"))
        assertNull(OtpExtractor.fromClipboard("12"))
        assertNull(OtpExtractor.fromClipboard("hello 123456"))
    }

    @Test
    fun rakutenCard() {
        // 楽天カードの SMS：「入力内容は」のあとの 8 桁。電話番号（0570-66-6910）は選ばない
        val t = "【楽天カード】金額5,800JPY、入力内容は99090176 。不審な場合はTEL:0570-66-6910 へご連絡下さい。"
        kotlin.test.assertEquals("99090176", OtpExtractor.extract(t))
        kotlin.test.assertEquals("10499589", OtpExtractor.extract("【楽天カード】金額0JPY、入力内容は10499589 。不審な場合はTEL:0570-66-6910 へご連絡下さい。"))
    }
}
