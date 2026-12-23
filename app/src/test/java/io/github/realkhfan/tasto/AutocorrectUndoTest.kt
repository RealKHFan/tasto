package io.github.realkhfan.tasto

import io.github.realkhfan.tasto.ime.FieldPolicy
import io.github.realkhfan.tasto.ime.InputLogic
import io.github.realkhfan.tasto.ime.ShiftState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Backspace right after an autocorrection brings back what you typed, however the word ended. */
class AutocorrectUndoTest {
    private lateinit var host: FakeHost
    private lateinit var editor: FakeEditor
    private lateinit var logic: InputLogic

    @Before fun setUp() {
        host = FakeHost()
        editor = FakeEditor()
        logic = InputLogic(host) { 0L }
        logic.startInput(editor, FieldPolicy.DEFAULT)
    }

    private fun assertText(expected: String) = assertEquals(expected, editor.toString())

    @Test fun fullStopWithAutomaticSpace() {
        logic.type("ich mag teh")
        logic.onText(".")
        assertText("Ich mag the. ")
        logic.onBackspace()
        assertText("Ich mag teh.")
        assertEquals("", logic.composingText)
        assertEquals(ShiftState.OFF, logic.shift) // no longer a new sentence: no space after the dot
    }

    @Test fun commaQuestionMarkAndOtherPunctuation() {
        for (p in listOf(",", "!", "?", ";", ":")) {
            setUp()
            logic.type("ich mag teh")
            logic.onText(p)
            assertText("Ich mag the$p ")
            logic.onBackspace()
            assertText("Ich mag teh$p")
        }
    }

    @Test fun doubleSpaceFullStop() {
        logic.type("ich mag teh  ")
        assertText("Ich mag the. ")
        logic.onBackspace()
        assertText("Ich mag teh.")
    }

    @Test fun fullStopAfterTheSpace() {
        logic.type("ich mag teh ")
        logic.onText(".")
        assertText("Ich mag the. ")
        logic.onBackspace()
        assertText("Ich mag teh.")
    }

    @Test fun punctuationRunsStayTogether() {
        logic.type("ich mag teh")
        logic.onText("?"); logic.onText("!")
        assertText("Ich mag the?! ")
        logic.onBackspace()
        assertText("Ich mag teh?!")
        setUp()
        logic.type("ich mag teh")
        logic.onText("."); logic.onText("."); logic.onText(".")
        assertText("Ich mag the... ")
        logic.onBackspace()
        assertText("Ich mag teh...")
    }

    @Test fun closingBracket() {
        logic.type("ich mag ")
        logic.onText("(")
        logic.type("teh")
        logic.onText(")")
        assertText("Ich mag (the)")
        logic.onBackspace()
        assertText("Ich mag (teh)")
    }

    @Test fun withoutAutomaticSpace() {
        host.autoSpaceAfterPunctuation = false
        logic.type("ich mag teh")
        logic.onText(".")
        assertText("Ich mag the.")
        logic.onBackspace()
        assertText("Ich mag teh.")
    }

    @Test fun spaceStillGivesTheWordBackToEdit() {
        logic.type("ich mag teh ")
        logic.onBackspace()
        assertText("Ich mag teh")
        assertEquals("teh", logic.composingText)
    }

    @Test fun onlyTheFirstBackspaceUndoes() {
        logic.type("ich mag teh")
        logic.onText(".")
        logic.onBackspace()
        logic.onBackspace()
        assertText("Ich mag teh")
        assertEquals("teh", logic.composingText) // back into the word, as with any backspace
        logic.onSpace()
        assertText("Ich mag teh ") // and it isn't corrected again
    }

    @Test fun theRevertedWordIsLearnedAndNotCorrectedNextTime() {
        logic.type("ich mag teh")
        logic.onText(".")
        logic.onBackspace()
        assertTrue(host.learnedLog.toString(), host.learnedLog.contains("teh" to 2))
        logic.onText(" ")
        logic.type("und teh")
        logic.onText(".")
        assertText("Ich mag teh. Und teh. ")
    }

    @Test fun privateTabsUndoButDontLearn() {
        logic.startInput(editor, FieldPolicy.DEFAULT.copy(privateField = true))
        logic.type("ich mag teh")
        logic.onText(".")
        logic.onBackspace()
        assertText("Ich mag teh.")
        assertTrue(host.learnedLog.isEmpty())
    }

    @Test fun noUndoOnceTheNextWordStarted() {
        logic.type("ich mag teh")
        logic.onText(".")
        logic.type("gut")
        repeat(3) { logic.onBackspace() }
        assertText("Ich mag the. ")
        logic.onBackspace()
        assertText("Ich mag the.") // an ordinary backspace now
    }

    @Test fun noUndoAfterEnterOrPaste() {
        logic.type("teh")
        logic.onEnter()
        logic.onBackspace()
        assertText("The")
        setUp()
        logic.type("teh")
        logic.onText(".")
        logic.onPaste("x")
        logic.onBackspace()
        assertText("The. ")
    }

    @Test fun noUndoWhenNothingWasCorrected() {
        logic.type("hallo")
        logic.onText(".")
        logic.onBackspace()
        assertText("Hallo.") // just the automatic space goes
        assertFalse(host.learnedLog.contains("hallo" to 2))
    }

    @Test fun noUndoAfterTheUserChangedTheText() {
        logic.type("teh")
        logic.onText(".")
        // The app replaced the text behind our back (e.g. a chat app cleared the field after sending).
        editor.text.setLength(0); editor.cursor = 0
        editor.text.append("Hi. "); editor.cursor = 4
        logic.onBackspace()
        assertText("Hi.")
    }

    @Test fun undoKeepsCapitalsAsTyped() {
        logic.type("TEH")
        logic.onText(".")
        assertText("THE. ")
        logic.onBackspace()
        assertText("TEH.")
    }
}
