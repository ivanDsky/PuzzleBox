package com.ivandsky.puzzlebox.app.shortcut

import com.ivandsky.puzzlebox.model.GameId
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/**
 * The link that opens the app: `https://puzzlebox-f3356.web.app/open`, `/open/today` for the Today tab, and
 * `/open/<game id>` for that game's today, landed like the launcher shortcut of the same [ShortcutTarget].
 */
object OpenLink {
    private const val HOST = "puzzlebox-f3356.web.app"
    private const val PATH = "/open"
    private const val TODAY = "today"

    /**
     * [uri]'s target: https, host puzzlebox-f3356.web.app, no user info or port, path `/open/<segment>[/]` with a
     * lower-cased a-z0-9 segment; `today` is [ShortcutTarget.Today], any other segment a [ShortcutTarget.Game]. A query
     * or fragment is ignored. Null for a bare `/open` (the app opens as usual) and for anything else.
     */
    fun targetOf(uri: String?): ShortcutTarget? {
        val parsed = try {
            URI(uri ?: return null)
        } catch (_: URISyntaxException) {
            return null
        }
        if (!parsed.scheme.equals("https", ignoreCase = true)) return null
        if (!parsed.host.equals(HOST, ignoreCase = true)) return null
        if (parsed.rawUserInfo != null || parsed.port != -1) return null
        val path = parsed.rawPath ?: return null
        if (!path.startsWith("$PATH/")) return null
        val segment = path.removePrefix("$PATH/").removeSuffix("/").lowercase(Locale.ROOT)
        if (segment.isEmpty() || !segment.all { it in 'a'..'z' || it in '0'..'9' }) return null
        return if (segment == TODAY) ShortcutTarget.Today else ShortcutTarget.Game(GameId(segment))
    }
}
