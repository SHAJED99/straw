package io.github.shajed99.straw.browser

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BrowserStoreTest {
    private val prefs = InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("test-store", 0)
    private var time = 1000L
    private val store by lazy { BrowserStore(prefs) { time++ } }
    private fun url(i: Int) = "https://site.example.org/$i"

    @Before @After fun clean() { prefs.edit().clear().commit() }

    @Test fun readsWhatAnOlderVersionSaved() {
        prefs.edit().putString("history", """["${url(1)}","http://plain.example.org/","${url(2)}"]""")
            .putString("titles", """{"${url(1)}":"First"}""").putString("bookmarks", """["${url(2)}"]""")
            .putString("session", """["${url(3)}"]""").putString("shortcuts", """["${url(4)}"]""").commit()
        assertEquals(listOf(SavedPage(url(1), "First"), SavedPage(url(2), null)), store.history)
        store.visited(url(5), " Fifth ")
        assertEquals(listOf(SavedPage(url(5), "Fifth", 1000), SavedPage(url(1), "First"), SavedPage(url(2), null)), store.history)
        assertTrue(store.isBookmarked(url(2)))
        assertEquals(listOf(url(3)), store.session)
        assertEquals(listOf(url(4)), store.favourites)
        assertFalse("titles live with their pages now", prefs.contains("titles"))
        store.visited(url(1), null)
        assertEquals("First", store.history.first().title)
    }

    @Test fun historyKeepsTheLast100WithoutRepeats() {
        for (i in 1..105) store.visited(url(i), "$i")
        store.visited(url(50), "again")
        store.visited("http://plain.example.org/", "no")
        assertEquals(100, store.history.size)
        assertEquals("again", store.history.first().title)
        assertEquals(1, store.history.count { it.url == url(50) })
        store.retitle(url(50), "Late title")
        assertEquals("Late title", store.titleOf(url(50)))
        store.forget(url(50))
        assertNull(store.titleOf(url(50)))
        store.saveSession(listOf(url(1)))
        store.clearHistory()
        assertTrue(store.history.isEmpty() && store.session.isEmpty())
    }

    @Test fun bookmarksCanBeRenamedAndRemoved() {
        store.bookmark(url(1), "One")
        store.bookmark(url(2), null)
        store.renameBookmark(url(1), "New name")
        assertEquals(listOf(null, "New name"), store.bookmarks.map { it.title })
        store.removeBookmark(url(2))
        assertEquals(listOf(url(1)), store.bookmarks.map { it.url })
        store.clearBookmarks()
        assertTrue(store.bookmarks.isEmpty())
    }

    @Test fun favouritesStartWithDefaultsAndKeepTheirPlace() {
        assertEquals(BrowserStore.DEFAULTS, store.favourites)
        store.changeFavourite(BrowserStore.DEFAULTS[1], url(1))
        assertEquals(url(1), store.favourites[1])
        BrowserStore.DEFAULTS.forEach { store.changeFavourite(it, null) }
        store.changeFavourite(url(1), null)
        assertTrue("an emptied list stays empty", store.favourites.isEmpty())
        for (i in 1..14) store.changeFavourite(null, url(i))
        assertEquals(12, store.favourites.size)
        // An older version allowed more. Changing one must not drop the others.
        prefs.edit().putString("shortcuts", org.json.JSONArray((1..15).map(::url)).toString()).commit()
        store.changeFavourite(url(3), url(20))
        assertEquals(15, store.favourites.size)
        store.changeFavourite(null, url(21))
        assertEquals(15, store.favourites.size)
    }

    @Test fun damagedDataIsIgnored() {
        prefs.edit().putString("history", "{").putString("bookmarks", "[1,null,[]]").commit()
        assertTrue(store.history.isEmpty() && store.bookmarks.isEmpty())
    }
}
