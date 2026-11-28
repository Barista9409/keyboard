package keyboard.core

import java.time.LocalDate
import java.time.LocalDateTime

/** 日付・時刻の変換（きょう → 2026/11/28 など）。 */
object DateWords {
    private val WEEK = arrayOf("月", "火", "水", "木", "金", "土", "日")

    fun candidates(reading: String, now: LocalDateTime): List<String> {
        val today = now.toLocalDate()
        val day = when (reading) {
            "きょう", "ほんじつ" -> today
            "あした", "あす", "みょうにち" -> today.plusDays(1)
            "あさって", "みょうごにち" -> today.plusDays(2)
            "きのう", "さくじつ" -> today.minusDays(1)
            "おととい", "いっさくじつ" -> today.minusDays(2)
            else -> null
        }
        if (day != null) return dates(day)
        return when (reading) {
            "いま", "じこく", "げんざい" -> {
                val h = now.hour
                val m = now.minute
                listOf("%d:%02d".format(h, m), "${h}時${m}分", "%d/%d/%d %d:%02d".format(now.year, now.monthValue, now.dayOfMonth, h, m))
            }
            "ことし" -> years(today.year)
            "らいねん" -> years(today.year + 1)
            "きょねん", "さくねん" -> years(today.year - 1)
            "こんげつ" -> listOf("${today.monthValue}月", "${today.year}年${today.monthValue}月")
            "らいげつ" -> today.plusMonths(1).let { listOf("${it.monthValue}月", "${it.year}年${it.monthValue}月") }
            "せんげつ" -> today.minusMonths(1).let { listOf("${it.monthValue}月", "${it.year}年${it.monthValue}月") }
            "ようび" -> listOf("${WEEK[today.dayOfWeek.value - 1]}曜日")
            else -> emptyList()
        }
    }

    private fun dates(d: LocalDate): List<String> {
        val w = WEEK[d.dayOfWeek.value - 1]
        return listOf(
            "%d/%02d/%02d".format(d.year, d.monthValue, d.dayOfMonth),
            "${d.monthValue}月${d.dayOfMonth}日($w)",
            "${d.year}年${d.monthValue}月${d.dayOfMonth}日",
            "${d.monthValue}/${d.dayOfMonth}($w)",
            "${reiwa(d.year)}${d.monthValue}月${d.dayOfMonth}日",
            "%d-%02d-%02d".format(d.year, d.monthValue, d.dayOfMonth),
        )
    }

    private fun years(y: Int) = listOf("${y}年", reiwa(y))

    /** 令和の年（2019 年 = 令和元年）。 */
    private fun reiwa(y: Int): String = if (y == 2019) "令和元年" else "令和${y - 2018}年"
}
