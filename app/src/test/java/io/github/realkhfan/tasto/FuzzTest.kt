package io.github.realkhfan.tasto

import io.github.realkhfan.tasto.ime.FieldKind
import io.github.realkhfan.tasto.ime.FieldPolicy
import io.github.realkhfan.tasto.ime.InputLogic
import io.github.realkhfan.tasto.japanese.Kana
import io.github.realkhfan.tasto.japanese.KanaLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

/**
 * Thousands of random key sequences. With the smart features off, the field must end up exactly
 * as a plain text model says; with everything on, the keyboard and the field must never disagree
 * about what is underlined (or the next key would overwrite the wrong text).
 */
class FuzzTest {
    /** TASTO_FUZZ_SCALE=20 runs 20 times as many sequences (for a deeper hunt before a release). */
    private val scale = System.getenv("TASTO_FUZZ_SCALE")?.toIntOrNull() ?: 1

    /** What Android does after every edit: tell the keyboard where the cursor and underline are. */
    private fun FakeEditor.report(logic: InputLogic) = logic.onUpdateSelection(cursor, cursor, compStart, compEnd)
    private fun FakeEditor.report(kana: KanaLogic) = kana.onUpdateSelection(cursor, cursor, compStart, compEnd)

    /** The user taps somewhere else in the text: the cursor moves, the app keeps the underline. */
    private fun FakeEditor.tapAt(pos: Int) { cursor = pos.coerceIn(0, text.length) }

    private fun checkComposing(editor: FakeEditor, composing: String, step: String) {
        assertTrue("cursor out of range after $step", editor.cursor in 0..editor.text.length)
        if (composing.isEmpty()) {
            if (editor.compStart >= 0) fail("field still underlines '${editor.text.substring(editor.compStart, editor.compEnd)}' after $step: '$editor'")
        } else {
            if (editor.compStart < 0) fail("keyboard composes '$composing' but nothing is underlined after $step: '$editor'")
            assertEquals("underlined text after $step", composing, editor.text.substring(editor.compStart, editor.compEnd))
            assertEquals("cursor after the underline after $step", editor.compEnd, editor.cursor)
        }
    }

    @Test fun plainTypingMatchesTheModel() {
        val letters = "abcdefghijklmnopqrstuvwxyzäöüß"
        repeat(400 * scale) { run ->
            val r = Random(run)
            val host = FakeHost().apply {
                autocorrectEnabled = false; autoCapEnabled = false; doubleSpacePeriod = false; autoSpaceAfterPunctuation = false
            }
            val editor = FakeEditor()
            val logic = InputLogic(host) { 0L }
            logic.startInput(editor, FieldPolicy.DEFAULT)
            val model = StringBuilder()
            var cur = 0
            val log = StringBuilder()
            repeat(120) {
                val op = r.nextInt(100)
                when {
                    op < 55 -> { val c = letters[r.nextInt(letters.length)]; log.append(c); logic.onText(c.toString()); model.insert(cur, c); cur++ }
                    op < 65 -> { log.append('_'); logic.onSpace(); model.insert(cur, ' '); cur++ }
                    op < 80 -> { log.append('<'); logic.onBackspace(); if (cur > 0) { model.deleteCharAt(cur - 1); cur-- } }
                    op < 83 -> { log.append('⏎'); logic.onEnter(); model.insert(cur, '\n'); cur++ }
                    op < 86 -> { val d = ('0' + r.nextInt(10)); log.append(d); logic.onText(d.toString()); model.insert(cur, d); cur++ }
                    op < 88 -> { log.append('\''); logic.onText("'"); model.insert(cur, '\''); cur++ }
                    op < 94 -> { val p = r.nextInt(model.length + 1); log.append("@$p"); editor.tapAt(p); cur = p }
                    else -> { val s = if (r.nextBoolean()) 1 else -1; log.append(if (s > 0) '→' else '←'); logic.onCursorMove(s); cur = (cur + s).coerceIn(0, model.length) }
                }
                editor.report(logic)
                checkComposing(editor, logic.composingText, "run $run: $log")
                assertEquals("run $run: $log", model.toString(), editor.toString())
                assertEquals("cursor, run $run: $log", cur, editor.cursor)
            }
        }
    }

    private val policies = listOf(
        FieldPolicy.DEFAULT,
        FieldPolicy.DEFAULT.copy(privateField = true),
        FieldPolicy.DEFAULT.copy(secret = true, privateField = true, showSuggestions = false, autocorrect = false),
        FieldPolicy.DEFAULT.copy(kind = FieldKind.URI, showSuggestions = false, autocorrect = false),
        FieldPolicy.DEFAULT.copy(kind = FieldKind.EMAIL, showSuggestions = false, autocorrect = false),
        FieldPolicy.DEFAULT.copy(rawKeys = true, showSuggestions = false, autocorrect = false),
        FieldPolicy.DEFAULT.copy(autocorrect = false),
    )

    @Test fun everythingOnNeverConfusesTheField() {
        val keys = listOf("a", "e", "i", "n", "t", "h", "s", "r", "ä", "ü", "ß", "'", "-", ".", ",", "!", "?", ":", ";", "(", ")", "\"", "1", "@", "👍", "😀")
        repeat(300 * scale) { run ->
            val r = Random(1000 + run)
            val host = FakeHost().apply {
                autoSpaceAfterPunctuation = r.nextBoolean(); doubleSpacePeriod = r.nextBoolean(); autocorrectEnabled = r.nextInt(4) != 0
            }
            val editor = FakeEditor()
            var now = 0L
            val logic = InputLogic(host) { now }
            logic.startInput(editor, policies[r.nextInt(policies.size)])
            val log = StringBuilder()
            repeat(150) {
                now += r.nextLong(50, 600)
                val op = r.nextInt(100)
                when {
                    op < 45 -> { val k = keys[r.nextInt(keys.size)]; log.append(k); logic.onText(k) }
                    op < 58 -> { log.append('_'); logic.onSpace() }
                    op < 72 -> { log.append('<'); logic.onBackspace() }
                    op < 75 -> { log.append('«'); logic.onDeleteWord() }
                    op < 77 -> { log.append('⏎'); logic.onEnter() }
                    op < 82 -> { log.append('⇧'); logic.onShiftKey() }
                    op < 88 -> {
                        val slot = logic.bar.slots.filterNotNull().randomOrNull(r)
                        if (slot != null) { log.append("[${slot.word}]"); logic.onSuggestion(slot) }
                    }
                    op < 91 -> { log.append("{paste}"); logic.onPaste("Grüße 🙂") }
                    op < 96 -> { val p = r.nextInt(editor.text.length + 1); log.append("@$p"); editor.tapAt(p) }
                    else -> { val s = if (r.nextBoolean()) 1 else -1; log.append(if (s > 0) '→' else '←'); logic.onCursorMove(s) }
                }
                editor.report(logic)
                checkComposing(editor, logic.composingText, "run $run: $log")
            }
        }
    }

    @Test fun backspaceAlwaysUndoesACorrection() {
        val words = TestDicts.de.let { d -> (0 until d.size).filter { d.freq(it) >= 150 }.map { d.word(it) } } +
            TestDicts.en.let { d -> (0 until d.size).filter { d.freq(it) >= 150 }.map { d.word(it) } }
        val pool = words.filter { w -> w.length in 4..9 && w.all { it.isLetter() } && w == w.lowercase() }.distinct()
        assertTrue("word pool: ${pool.size}", pool.size > 200)
        val r = Random(7)
        val neighbours = mapOf('a' to "sq", 'e' to "wr", 'i' to "uo", 'o' to "ip", 'n' to "bm", 't' to "rz", 's' to "ad", 'r' to "et", 'h' to "gj", 'l' to "kö")
        var corrected = 0
        repeat(600 * scale) { n ->
            val w = pool[r.nextInt(pool.size)]
            val i = r.nextInt(1, w.length)
            val typo = when (r.nextInt(3)) {
                0 -> w.substring(0, i - 1) + w[i] + w[i - 1] + w.substring(i + 1) // swapped letters
                1 -> w.removeRange(i, i + 1) // a letter missed
                else -> w.substring(0, i) + (neighbours[w[i]]?.random(r) ?: w[i]) + w.substring(i + 1) // neighbouring key
            }
            val sep = listOf(" ", ".", ",", "!", "?", "  ")[n % 6]
            val host = FakeHost()
            val editor = FakeEditor()
            val logic = InputLogic(host) { 0L }
            logic.startInput(editor, FieldPolicy.DEFAULT)
            logic.type("ich ")
            for (c in typo) logic.onText(c.toString())
            if (sep == " " || sep == "  ") logic.type(sep) else logic.onText(sep)
            editor.report(logic)
            if (editor.toString().startsWith("Ich $typo")) return@repeat // not corrected: nothing to undo
            corrected++
            logic.onBackspace()
            editor.report(logic)
            val expected = when (sep) {
                " " -> "Ich $typo"
                "  " -> "Ich $typo."
                else -> "Ich $typo$sep"
            }
            assertEquals("'$typo' + '$sep'", expected, editor.toString())
            checkComposing(editor, logic.composingText, "undo of '$typo' + '$sep'")
        }
        assertTrue("only $corrected corrections", corrected > 150 * scale)
    }

    @Test fun japaneseNeverConfusesTheField() {
        val keys = listOf("k", "a", "n", "i", "s", "h", "t", "o", "u", "y", "-", "'", "あ", "か", "ん", "っ", "ー", "、", "。", "1", "?", "😀", Kana.MODIFY, "A")
        repeat(200 * scale) { run ->
            val r = Random(5000 + run)
            val host = FakeKanaHost()
            host.suggestionsEnabled = r.nextInt(5) != 0
            val editor = FakeEditor()
            var now = 0L
            val kana = KanaLogic(host) { now }
            kana.startInput(editor, FieldPolicy.DEFAULT)
            val log = StringBuilder()
            repeat(150) {
                now += r.nextLong(50, 600)
                val op = r.nextInt(100)
                when {
                    op < 50 -> { val k = keys[r.nextInt(keys.size)]; log.append(k); kana.onText(k) }
                    op < 60 -> { log.append('_'); kana.onSpace() }
                    op < 72 -> { log.append('<'); kana.onBackspace() }
                    op < 74 -> { log.append('«'); kana.onDeleteWord() }
                    op < 79 -> { log.append('⏎'); kana.onEnter() }
                    op < 82 -> { log.append('⇧'); kana.onShiftKey() }
                    op < 90 -> {
                        val n = kana.bar.candidates?.size ?: 0
                        if (n > 0) { val i = r.nextInt(n); log.append("[$i]"); kana.onCandidate(i) }
                    }
                    op < 92 -> { log.append("{paste}"); kana.onPaste("東京") }
                    op < 97 -> { val p = r.nextInt(editor.text.length + 1); log.append("@$p"); editor.tapAt(p) }
                    else -> { val s = if (r.nextBoolean()) 1 else -1; log.append(if (s > 0) '→' else '←'); kana.onCursorMove(s) }
                }
                editor.report(kana)
                checkComposing(editor, if (kana.isComposing) kana.composingText else "", "run $run: $log")
                assertEquals("composing flag, run $run: $log", kana.isComposing, host.composing)
            }
        }
    }
}
