package io.github.realkhfan.tasto

import io.github.realkhfan.tasto.engine.LearnedCache
import io.github.realkhfan.tasto.ime.FieldPolicy
import io.github.realkhfan.tasto.ime.InputLogic
import io.github.realkhfan.tasto.ime.ShiftState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Everyday typing situations around the edges: caps, symbols, numbers, addresses, cursor moves. */
class TypingEdgeCasesTest {
    private lateinit var host: FakeHost
    private lateinit var editor: FakeEditor
    private lateinit var logic: InputLogic
    private var now = 0L

    @Before fun setUp() {
        host = FakeHost()
        editor = FakeEditor()
        logic = InputLogic(host) { now }
        logic.startInput(editor, FieldPolicy.DEFAULT)
    }

    private fun keys(s: String) { for (c in s) logic.onText(c.toString()) }
    private fun assertText(expected: String) = assertEquals(expected, editor.toString())

    @Test fun capsLockKeepsCorrectionsInCapitals() {
        logic.onShiftLongPress()
        keys("teh"); logic.onSpace()
        keys("haus"); logic.onSpace()
        assertText("THE HAUS ")
        assertEquals(ShiftState.LOCKED, logic.shift)
    }

    @Test fun emojiOrDigitRightAfterAWordDoesNotCorrectIt() {
        keys("teh"); logic.onText("👍")
        assertText("Teh👍")
        setUp()
        keys("teh1")
        assertText("Teh1")
    }

    @Test fun shiftGivesOneCapitalOnly() {
        logic.type("ich ")
        now = 5000 // not a double tap
        logic.onShiftKey()
        keys("ab")
        assertText("Ich Ab")
        assertEquals(ShiftState.OFF, logic.shift)
    }

    @Test fun capitalAfterQuestionAndExclamationMarks() {
        keys("ok"); logic.onText("?")
        keys("ja"); logic.onText("!")
        keys("gut")
        assertText("Ok? Ja! Gut")
    }

    @Test fun doubleSpaceOnlyMakesAFullStopAfterAWord() {
        logic.onSpace(); logic.onSpace()
        assertText("  ")
        setUp()
        keys("12"); logic.onSpace(); logic.onSpace()
        assertText("12  ")
        setUp()
        host.doubleSpacePeriod = false
        logic.type("ja  ")
        assertText("Ja  ")
    }

    @Test fun decimalCommaAndTimesStayTogether() {
        keys("3,5"); logic.onSpace(); keys("12:30")
        assertText("3,5 12:30")
    }

    @Test fun addressesInNormalTextGetNoSpaces() {
        logic.type("schreib an ")
        keys("test@mail.de")
        assertText("Schreib an test@mail.de")
        setUp()
        logic.type("auf ")
        keys("www.tasto.de")
        assertText("Auf www.tasto.de")
    }

    @Test fun apostrophesAndHyphensStayInTheWord() {
        logic.type("wie geht's ")
        assertText("Wie geht's ")
        setUp()
        logic.type("ich don't ")
        assertText("Ich don't ")
    }

    @Test fun movingTheCursorWhileTypingFinishesTheWord() {
        keys("hal")
        logic.onCursorMove(-1)
        assertText("Hal")
        assertEquals("", logic.composingText)
        assertEquals(2, editor.cursor)
        keys("x")
        assertText("Haxl")
    }

    @Test fun pastingInTheMiddleOfAWordKeepsTheRest() {
        logic.type("hallo welt")
        logic.onPaste("!")
        assertText("Hallo welt!")
        assertEquals("", logic.composingText)
    }

    @Test fun pickingASuggestionReplacesTheWordBeingTyped() {
        keys("viell")
        val slot = logic.bar.slots.filterNotNull().first { it.word == "Vielleicht" }
        logic.onSuggestion(slot)
        assertText("Vielleicht ")
        assertTrue(logic.bar.isPrediction)
    }

    @Test fun noPredictionsAcrossPunctuation() {
        logic.type("hallo")
        logic.onText(",")
        assertNull(logic.prevWord(editor))
        logic.type("du ")
        assertEquals("du", logic.prevWord(editor))
    }

    @Test fun enterAfterAutoSpacedCommaDropsTheSpace() {
        keys("ja"); logic.onText(",")
        logic.onEnter()
        assertText("Ja,\n")
    }

    @Test fun suggestionsOffMeansNoCorrectionsAndEmptyBar() {
        host.suggestionsEnabled = false
        logic.startInput(editor, FieldPolicy.DEFAULT)
        assertTrue(logic.bar.isEmpty)
        keys("hal")
        assertTrue(logic.bar.isEmpty)
    }

    @Test fun autocorrectOffStillSuggests() {
        host.autocorrectEnabled = false
        logic.type("teh ")
        assertText("Teh ")
        logic.onBackspace()
        keys("")
        assertTrue(logic.bar.slots.filterNotNull().any { it.word == "The" })
    }

    @Test fun autoCapOffKeepsLowercase() {
        host.autoCapEnabled = false
        logic.startInput(editor, FieldPolicy.DEFAULT)
        logic.type("hallo")
        logic.onText(".")
        logic.type("ja")
        assertText("hallo. ja")
    }

    @Test fun capsLockIsNotUndoneByTyping() {
        now = 1000; logic.onShiftKey()
        now = 1100; logic.onShiftKey()
        assertEquals(ShiftState.LOCKED, logic.shift)
        keys("ok"); logic.onText(".")
        keys("ja")
        assertText("OK. JA")
    }

    @Test fun wordsTypedInCapsLockAreLearnedInCapitals() {
        val learned = LearnedCache()
        host = FakeHost(learned)
        logic = InputLogic(host) { 0L }
        editor = FakeEditor()
        logic.startInput(editor, FieldPolicy.DEFAULT)
        logic.onShiftLongPress()
        logic.type("ADAC ")
        assertEquals("ADAC", learned.get("adac")?.word)
    }

    @Test fun deleteWordRemovesAPunctuationRunWithItsWord() {
        logic.type("echt")
        logic.onText("?"); logic.onText("!")
        logic.onDeleteWord()
        assertText("")
    }

    @Test fun backspaceOnAnEmptyFieldIsHarmless() {
        repeat(3) { logic.onBackspace() }
        logic.onDeleteWord()
        assertText("")
        keys("a")
        assertText("A")
    }

    @Test fun nothingHappensWithoutAField() {
        logic.finishInput()
        logic.onText("a"); logic.onSpace(); logic.onBackspace(); logic.onEnter(); logic.onDeleteWord(); logic.onPaste("x")
        assertText("")
    }
}
