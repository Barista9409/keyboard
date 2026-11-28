package keyboard.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ComposerTest {
    private val c = Composer()

    @Test
    fun flickInputsEachDirection() {
        c.flick(KanaTable.KA, Flick.CENTER, InputMode.FLICK)
        c.flick(KanaTable.KA, Flick.LEFT, InputMode.FLICK)
        c.flick(KanaTable.KA, Flick.UP, InputMode.FLICK)
        c.flick(KanaTable.KA, Flick.RIGHT, InputMode.FLICK)
        c.flick(KanaTable.KA, Flick.DOWN, InputMode.FLICK)
        assertEquals("かきくけこ", c.text)
    }

    @Test
    fun flickModeTapDoesNotToggle() {
        c.tap(KanaTable.A, InputMode.FLICK)
        c.tap(KanaTable.A, InputMode.FLICK)
        assertEquals("ああ", c.text)
    }

    @Test
    fun toggleCyclesAndWraps() {
        repeat(3) { c.tap(KanaTable.A, InputMode.TOGGLE) }
        assertEquals("う", c.text)
        repeat(8) { c.tap(KanaTable.A, InputMode.TOGGLE) }
        assertEquals("あ", c.text) // 10文字で一周
    }

    @Test
    fun rightArrowEndsToggleSoSameRowCanRepeat() {
        c.tap(KanaTable.A, InputMode.TOGGLE)
        assertTrue(c.moveRight())
        c.tap(KanaTable.A, InputMode.TOGGLE)
        assertEquals("ああ", c.text)
    }

    @Test
    fun toggleTimeoutStartsNewChar() {
        c.toggleTimeoutMs = 480
        c.tap(KanaTable.A, InputMode.TOGGLE, now = 1000)
        c.tap(KanaTable.A, InputMode.TOGGLE, now = 1200) // 間隔が短い → い
        c.tap(KanaTable.A, InputMode.TOGGLE, now = 2000) // 間隔があいた → 次の文字の あ
        assertEquals("いあ", c.text)
    }

    @Test
    fun differentKeyEndsToggle() {
        c.tap(KanaTable.KA, InputMode.TOGGLE)
        c.tap(KanaTable.A, InputMode.TOGGLE)
        c.tap(KanaTable.KA, InputMode.TOGGLE)
        assertEquals("かあか", c.text)
    }

    @Test
    fun toggleModeIgnoresFlickDirection() {
        c.flick(KanaTable.KA, Flick.UP, InputMode.TOGGLE)
        assertEquals("か", c.text)
    }

    @Test
    fun flickAfterToggleStartsNewChar() {
        c.tap(KanaTable.KA, InputMode.FLICK_TOGGLE)
        c.flick(KanaTable.KA, Flick.UP, InputMode.FLICK_TOGGLE)
        c.tap(KanaTable.KA, InputMode.FLICK_TOGGLE)
        assertEquals("かくか", c.text)
    }

    @Test
    fun reverseToggle() {
        repeat(3) { c.tap(KanaTable.A, InputMode.TOGGLE) }
        assertTrue(c.reverseToggle())
        assertEquals("い", c.text)
    }

    @Test
    fun modifierCycles() {
        c.flick(KanaTable.HA, Flick.CENTER, InputMode.FLICK)
        c.modify(); assertEquals("ば", c.text)
        c.modify(); assertEquals("ぱ", c.text)
        c.modify(); assertEquals("は", c.text)
        c.clear()
        c.flick(KanaTable.TA, Flick.UP, InputMode.FLICK)
        c.modify(); assertEquals("っ", c.text)
        c.modify(); assertEquals("づ", c.text)
        c.modify(); assertEquals("つ", c.text)
    }

    @Test
    fun modifierOnUnsupportedCharDoesNothing() {
        c.flick(KanaTable.NA, Flick.CENTER, InputMode.FLICK)
        assertFalse(c.modify())
        assertEquals("な", c.text)
    }

    @Test
    fun cursorMovementAndInsertInMiddle() {
        c.flick(KanaTable.A, Flick.CENTER, InputMode.FLICK)
        c.flick(KanaTable.KA, Flick.CENTER, InputMode.FLICK)
        c.moveLeft()
        c.flick(KanaTable.SA, Flick.CENTER, InputMode.FLICK)
        assertEquals("あさか", c.text)
        assertEquals(2, c.cursor)
        c.backspace()
        assertEquals("あか", c.text)
    }

    @Test
    fun arrowsAndBackspaceReturnFalseWhenEmpty() {
        assertFalse(c.backspace())
        assertFalse(c.moveLeft())
        assertFalse(c.moveRight())
    }

    @Test
    fun commitAndConsume() {
        c.flick(KanaTable.KA, Flick.CENTER, InputMode.FLICK)
        c.flick(KanaTable.NA, Flick.CENTER, InputMode.FLICK)
        c.flick(KanaTable.A, Flick.CENTER, InputMode.FLICK)
        c.consume(2)
        assertEquals("あ", c.text)
        assertEquals(1, c.cursor)
        assertEquals("あ", c.commit())
        assertTrue(c.isEmpty)
    }

    @Test
    fun commitKatakana() {
        c.flick(KanaTable.A, Flick.CENTER, InputMode.FLICK)
        c.flick(KanaTable.WA, Flick.RIGHT, InputMode.FLICK)
        assertEquals("アー", c.commitKatakana())
    }
}
