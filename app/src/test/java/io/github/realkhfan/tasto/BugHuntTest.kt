package io.github.realkhfan.tasto

import io.github.realkhfan.tasto.ime.FieldPolicy
import io.github.realkhfan.tasto.ime.InputLogic
import io.github.realkhfan.tasto.japanese.Kana
import io.github.realkhfan.tasto.japanese.KanaLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** Bugs found by the fuzz tests and by reading the code, each pinned by the case that showed it. */
class BugHuntTest {
    private lateinit var host: FakeHost
    private lateinit var editor: FakeEditor
    private lateinit var logic: InputLogic

    @Before fun setUp() {
        host = FakeHost()
        editor = FakeEditor()
        logic = InputLogic(host) { 0L }
        logic.startInput(editor, FieldPolicy.DEFAULT)
    }

    @Test fun backspaceAfterALineBreakKeepsTheLineBreak() {
        // Was "HHallo": the word before the line break was taken up again over the "\n".
        logic.type("hallo\n")
        logic.onText("1")
        logic.onBackspace()
        assertEquals("Hallo\n", editor.toString())
        assertEquals("", logic.composingText)
        logic.onText("👍")
        logic.onBackspace()
        assertEquals("Hallo\n", editor.toString())
    }

    @Test fun noPredictionFromTheLineAbove() {
        logic.type("ich \n")
        assertNull(logic.prevWord(editor))
    }

    @Test fun abbreviationsAreNotCorrected() {
        // Were: BMW, USA, evil, volt, mag, all, VfL, out, der, Mrs, ab, als, the, I'd.
        for (w in listOf("bzw", "usw", "evtl", "vllt", "mfg", "allg", "vgl", "okt", "dez", "mrd", "abb", "pls", "thx", "idk", "ua", "str", "btw")) {
            for (sep in listOf(".", " ")) {
                setUp()
                logic.type("das ist ")
                for (c in w) logic.onText(c.toString())
                if (sep == " ") logic.onSpace() else logic.onText(sep)
                assertEquals("'$w$sep'", "Das ist $w$sep" + (if (sep == ".") " " else ""), editor.toString())
            }
        }
        setUp()
        logic.type("bzw ")
        assertEquals("Bzw ", editor.toString()) // sentence start: capital, nothing else
    }

    @Test fun addressPartsAreNotCorrected() {
        // Was "www.taste.de": each part was corrected when the dot was typed.
        // Was "https: //github.com": the automatic space after the colon stayed.
        for (address in listOf("www.tasto.de", "kontakt@posteo.de", "https://github.com/realkhfan/tasto", "http://tasto.de/a_b")) {
            setUp()
            logic.type("auf ")
            for (c in address) logic.onText(c.toString())
            logic.onSpace()
            assertEquals("Auf $address ", editor.toString())
        }
        // Without www or @ the keyboard can't know yet at the first dot: one backspace takes the space back.
        setUp()
        logic.type("auf ")
        for (c in "github.") logic.onText(c.toString())
        logic.onBackspace()
        for (c in "com") logic.onText(c.toString())
        logic.onSpace()
        assertEquals("Auf github.com ", editor.toString())
    }

    @Test fun typosStillGetCorrected() {
        logic.type("das ist teh ")
        logic.onText("f"); logic.onText("o"); logic.onText("r"); logic.onText("m")
        logic.onText(".")
        assertEquals("Das ist the form. ", editor.toString())
        val s = host.engine.suggest("bzw", null)
        assertEquals(null, s.autoCorrect)
        assertEquals(true, s.typedValid)
    }

    @Test fun japaneseModifyKeyShowsTheSettledReading() {
        val kanaHost = FakeKanaHost()
        val kana = KanaLogic(kanaHost) { 0L }
        kana.startInput(editor, FieldPolicy.DEFAULT)
        kana.type("kan")
        assertEquals("かn", editor.toString())
        kana.onText(Kana.MODIFY) // ん has no other form, but the "n" is settled to ん
        assertEquals("かん", kana.composingText)
        assertEquals("かん", editor.toString())
        kana.onText(Kana.MODIFY)
        assertEquals("かん", editor.toString())
    }

    @Test fun japaneseModifyKeyWithNothingTypedDoesNothing() {
        val kana = KanaLogic(FakeKanaHost()) { 0L }
        kana.startInput(editor, FieldPolicy.DEFAULT)
        kana.onText(Kana.MODIFY)
        assertEquals("", editor.toString())
        assertEquals(-1, editor.compStart)
    }
}
