package dev.shibin.remote

internal const val SHORTCUT_LIMIT = 7
internal const val SHORTCUT_PREF = "shortcuts.v2"

internal val apps: Map<String, String> = linkedMapOf(
    "Netflix" to "netflix://",
    "YouTube" to "https://www.youtube.com/",
    "JioHotstar" to "market://launch?id=in.startv.hotstar",
    "Sony LIV" to "market://launch?id=com.sonyliv",
    "Play Store" to "market://launch?id=com.android.vending",
    "Prime Video" to "https://app.primevideo.com/",
    "YT Music" to "market://launch?id=com.google.android.youtube.tvmusic",
    "Disney+" to "https://www.disneyplus.com/",
    "Tubi" to "https://tubitv.com/",
    "ZEE5" to "https://www.zee5.com/",
    "Sun NXT" to "https://www.sunnxt.com/",
    "aha" to "https://www.aha.video/",
    "ManoramaMAX" to "https://www.manoramamax.com/",
    "Spotify" to "https://open.spotify.com/",
    "Plex" to "https://app.plex.tv/"
)

internal fun shortcuts(saved: String?): List<String> =
    saved?.split('|')?.filter { it in apps }?.distinct()?.take(SHORTCUT_LIMIT)
        ?: apps.keys.take(SHORTCUT_LIMIT)
