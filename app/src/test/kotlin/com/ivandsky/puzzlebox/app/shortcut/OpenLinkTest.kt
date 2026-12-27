package com.ivandsky.puzzlebox.app.shortcut

import com.ivandsky.puzzlebox.model.GameId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What an `/open` link asks the app for: Today, one game's today, or nothing beyond opening the app. */
class OpenLinkTest {

    @Test
    fun `a game link opens that game's today`() {
        listOf(
            "https://puzzlebox-f3356.web.app/open/zip",
            "https://puzzlebox-f3356.web.app/open/zip/",
            "https://puzzlebox-f3356.web.app/open/ZIP",
            "https://PuzzleBox-F3356.web.app/open/zip?utm_source=chat",
            "https://puzzlebox-f3356.web.app/open/zip#top",
        ).forEach { uri -> assertEquals(uri, ShortcutTarget.Game(GameId("zip")), OpenLink.targetOf(uri)) }
        assertEquals(ShortcutTarget.Game(GameId("minisudoku")), OpenLink.targetOf("https://puzzlebox-f3356.web.app/open/minisudoku"))
    }

    @Test
    fun `the today link opens the Today tab`() {
        listOf(
            "https://puzzlebox-f3356.web.app/open/today",
            "https://puzzlebox-f3356.web.app/open/Today/",
        ).forEach { uri -> assertEquals(uri, ShortcutTarget.Today, OpenLink.targetOf(uri)) }
    }

    @Test
    fun `a bare or unreadable open link asks for nothing, so the app opens as usual`() {
        listOf(
            "https://puzzlebox-f3356.web.app/open",
            "https://puzzlebox-f3356.web.app/open/",
            "https://puzzlebox-f3356.web.app/open/zip/2026-12-27",
            "https://puzzlebox-f3356.web.app/open/zip-x",
            "https://puzzlebox-f3356.web.app/open//",
        ).forEach { uri -> assertNull(uri, OpenLink.targetOf(uri)) }
    }

    @Test
    fun `links that are not open links ask for nothing`() {
        listOf(
            null,
            "",
            "not a uri ::",
            "http://puzzlebox-f3356.web.app/open/zip",
            "https://example.com/open/zip",
            "https://user@puzzlebox-f3356.web.app/open/zip",
            "https://puzzlebox-f3356.web.app:8443/open/zip",
            "https://puzzlebox-f3356.web.app/opener/zip",
            "https://puzzlebox-f3356.web.app/p/zip/2026-12-27",
        ).forEach { uri -> assertNull(uri.toString(), OpenLink.targetOf(uri)) }
    }
}
