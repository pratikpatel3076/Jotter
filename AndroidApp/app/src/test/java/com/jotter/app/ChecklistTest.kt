package com.jotter.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChecklistTest {
    @Test
    fun findsOnlyRealChecklistLines() {
        val text = "a\n- [ ] b\n- [x] c\n- [X] no\n  - [ ] no\n- [ ]"
        val found = Checklist.lines(text)
        assertEquals(listOf(false, true, false), found.map { it.checked })
        assertEquals("b", text.substring(found[0].prefixEnd, found[0].end))
        assertEquals(found[2].end, found[2].prefixEnd)
    }

    @Test
    fun toggleChangesOnlyTheBox() {
        val text = "a\n- [ ] b\n"
        val toggled = Checklist.toggle(text, Checklist.lines(text)[0])
        assertEquals("a\n- [x] b\n", toggled)
        assertEquals(text, Checklist.toggle(toggled, Checklist.lines(toggled)[0]))
    }

    @Test
    fun addItemTurnsThePlainLineIntoAnItem() {
        assertEquals("a\n- [ ] milk" to 12, Checklist.addItem("a\nmilk", 6))
    }

    @Test
    fun addItemOnAnItemStartsTheNextOne() {
        assertEquals("- [ ] milk\n- [ ] \nz" to 17, Checklist.addItem("- [ ] milk\nz", 8))
    }

    @Test
    fun addItemOnEmptyText() {
        assertEquals("- [ ] " to 6, Checklist.addItem("", 0))
    }

    @Test
    fun enterAfterAnItemContinuesTheList() {
        assertEquals("- [x] milk\n- [ ] " to 17, Checklist.afterNewline("- [x] milk\n", 11))
    }

    @Test
    fun enterOnAnEmptyItemEndsTheList() {
        assertEquals("- [ ] a\n" to 8, Checklist.afterNewline("- [ ] a\n- [ ] \n", 15))
    }

    @Test
    fun enterAfterPlainTextDoesNothing() {
        assertNull(Checklist.afterNewline("milk\n", 5))
    }
}
