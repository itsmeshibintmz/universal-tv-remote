package dev.shibin.remote

import org.junit.Assert.*
import org.junit.Test

class ShortcutTest {
    @Test fun defaultOrder() {
        assertEquals(listOf("Netflix", "YouTube", "JioHotstar", "Sony LIV", "Play Store",
            "Prime Video", "YT Music"), shortcuts(null))
        assertEquals("netflix://", apps["Netflix"])
        assertEquals("market://launch?id=com.android.vending", apps["Play Store"])
        assertEquals("market://launch?id=com.google.android.youtube.tvmusic", apps["YT Music"])
    }

    @Test fun customOrder() {
        assertEquals(listOf("Plex", "Netflix"), shortcuts("Plex|Unknown|Netflix|Plex|Apps"))
        assertEquals(7, shortcuts(apps.keys.joinToString("|")).size)
        assertTrue(shortcuts("").isEmpty())
    }
}
