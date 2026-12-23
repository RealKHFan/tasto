package io.github.realkhfan.tasto

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.realkhfan.tasto.data.ClipboardStore
import io.github.realkhfan.tasto.data.Languages
import io.github.realkhfan.tasto.data.Prefs
import io.github.realkhfan.tasto.engine.LearnedCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ClipboardAndPrefsTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    @Before fun setUp() {
        ClipboardStore.resetForTest()
        ctx.getSharedPreferences("tasto_clipboard", Context.MODE_PRIVATE).edit().clear().commit()
        ctx.getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE).edit().clear().commit()
    }

    // ---- clipboard ----

    @Test fun copyingAPinnedTextAgainKeepsThePinAndMovesItUp() {
        val c = ClipboardStore.get(ctx)
        c.add("IBAN", now = 0)
        c.togglePin("IBAN")
        c.add("other", now = 1)
        c.add("IBAN", now = 2)
        assertEquals(listOf("IBAN", "other"), c.items(now = 3).map { it.text })
        assertTrue(c.items(now = 3).first().pinned)
    }

    @Test fun clipsSurviveARestart() {
        ClipboardStore.get(ctx).apply { add("eins", now = 10); add("zwei", now = 20); togglePin("eins") }
        ClipboardStore.resetForTest()
        val again = ClipboardStore.get(ctx).items(now = 30)
        assertEquals(listOf("zwei", "eins"), again.map { it.text })
        assertEquals(listOf(false, true), again.map { it.pinned })
    }

    @Test fun damagedClipboardDataStartsEmpty() {
        ctx.getSharedPreferences("tasto_clipboard", Context.MODE_PRIVATE).edit().putString("items", "{not json").commit()
        val c = ClipboardStore.get(ctx)
        assertTrue(c.items().isEmpty())
        c.add("works")
        assertEquals(listOf("works"), c.items().map { it.text })
    }

    @Test fun blankTextIsIgnoredAndHugeTextIsCut() {
        val c = ClipboardStore.get(ctx)
        c.add("   ")
        c.add("x".repeat(ClipboardStore.MAX_CHARS + 100))
        val items = c.items()
        assertEquals(1, items.size)
        assertEquals(ClipboardStore.MAX_CHARS, items[0].text.length)
    }

    @Test fun clearingKeepsPinnedClips() {
        val c = ClipboardStore.get(ctx)
        c.add("a"); c.add("b"); c.togglePin("a")
        c.clearUnpinned()
        assertEquals(listOf("a"), c.items().map { it.text })
        c.remove("a")
        assertTrue(c.items().isEmpty())
    }

    // ---- settings ----

    @Test fun allLanguagesAreOnUntilTurnedOff() {
        val p = Prefs(ctx)
        assertEquals(Prefs.EXTRA_LANGUAGES, p.enabledLanguages)
        p.enabledLanguages = setOf("ru")
        assertEquals(setOf("ru"), p.enabledLanguages)
        assertEquals(listOf("de_en", "ru"), Languages.enabled(p).map { it.id })
    }

    @Test fun languagesAddedInAnUpdateStartOn() {
        // Saved by 0.2 (only Russian existed then): Japanese must show up turned on.
        val p = Prefs(ctx)
        p.sp.edit().putString(Prefs.ENABLED_LANGUAGES, "").commit()
        assertEquals(setOf("ja", "ja_flick"), p.enabledLanguages)
    }

    @Test fun currentLanguageFallsBackWhenTurnedOff() {
        val p = Prefs(ctx)
        p.currentLanguage = "ja"
        assertEquals("ja", Languages.current(p).id)
        p.enabledLanguages = setOf("ru")
        assertEquals("de_en", Languages.current(p).id)
        p.currentLanguage = "nonsense"
        assertEquals("de_en", Languages.current(p).id)
    }

    @Test fun emojiRecentsRoundTrip() {
        val p = Prefs(ctx)
        assertTrue(p.emojiRecents.isEmpty())
        p.emojiRecents = listOf("👍🏽", "👨‍👩‍👧", "😀")
        assertEquals(listOf("👍🏽", "👨‍👩‍👧", "😀"), Prefs(ctx).emojiRecents)
    }

    @Test fun defaultsAreTheDocumentedOnes() {
        val p = Prefs(ctx)
        assertTrue(p.autocorrect && p.autoCap && p.doubleSpace && p.autoSpace && p.suggestions && p.learning)
        assertTrue(p.autoIncognito && p.clipboardHistory && p.vibrate && p.keyPopup && p.numberRowPasswords)
        assertFalse(p.manualIncognito || p.sound || p.numberRow || p.keyHints || p.coloredEnter)
        assertEquals("system", p.theme)
        assertNull(p.systemLanguage)
    }

    // ---- learned words in memory ----

    @Test fun learnedCacheCountsAndForgets() {
        val c = LearnedCache()
        c.learn("Moin", "Moin", null, 1, false, 1)
        val (w, pair) = c.learn("moin", "moin", "^", 2, false, 2)
        assertEquals(3, w.count)
        assertEquals("moin", w.word) // the latest spelling is shown
        assertEquals(1L, w.firstUsed)
        assertEquals(1, pair)
        c.learn("leute", "Leute", "moin", 1, true, 3)
        assertEquals(0, c.learn("moin", "moin", "moin", 1, false, 4).second) // a word never follows itself
        c.remove(listOf("moin"))
        assertNull(c.get("moin"))
        assertTrue(c.nexts("^").isEmpty())
        assertTrue(c.nexts("moin").isEmpty())
        assertEquals(1, c.size)
    }
}
