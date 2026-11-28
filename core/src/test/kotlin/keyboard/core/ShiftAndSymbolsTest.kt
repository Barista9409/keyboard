package keyboard.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ShiftAndSymbolsTest {
    @Test
    fun singleTapUppercasesOneChar() {
        val s = ShiftState()
        s.tap(0)
        assertEquals("A", s.apply("a"))
        s.afterInput()
        assertEquals("b", s.apply("b"))
    }

    @Test
    fun doubleTapLocks() {
        val s = ShiftState()
        s.tap(0)
        s.tap(200)
        assertEquals(ShiftState.Mode.LOCK, s.mode)
        s.afterInput()
        assertEquals("C", s.apply("c"))
        s.tap(5000)
        assertEquals(ShiftState.Mode.OFF, s.mode)
    }

    @Test
    fun slowSecondTapTurnsOff() {
        val s = ShiftState()
        s.tap(0)
        s.tap(1000)
        assertEquals(ShiftState.Mode.OFF, s.mode)
    }

    @Test
    fun recentMovesToFrontWithoutDuplicates() {
        val r = Symbols.pushRecent(listOf("a", "b", "c"), "b")
        assertEquals(listOf("b", "a", "c"), r)
        assertEquals(3, Symbols.pushRecent(listOf("a", "b", "c"), "d", max = 3).size)
    }

    @Test
    fun categoriesHaveNoEmptyItems() {
        for (c in Symbols.categories) {
            assertTrue(c.items.isNotEmpty())
            assertTrue(c.items.all { it.isNotBlank() })
        }
    }
}
