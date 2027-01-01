package com.phoneuse.agent

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import java.io.File
import java.net.URLEncoder
import java.util.Locale

/**
 * HOPE v21 App Mastery & Full Feature Manual Engine.
 *
 * - Strictly tailored for Echo Music (GitHub: EchoMusicApp/Echo-Music, echo.music.iad1tya).
 * - All YouTube Music ReVanced data completely erased.
 * - Full deep-feature playbooks for Echo Music, Instagram, Google, Chrome, HyperOS 2 (Xiaomi Pad 6),
 *   WhatsApp, and YouTube.
 */
object AppMasteryEngine {

    private const val CUSTOM_NOTES_FILE = "hope_app_mastery_notes_v21.tsv"

    const val ECHO_MUSIC_PRIMARY_PKG = "echo.music.iad1tya"
    val ECHO_MUSIC_PACKAGES = listOf(
        "echo.music.iad1tya",
        "echo.music.iad1tya.debug",
        "dev.brahmkshatriya.echo",
        "dev.brahmkshatriya.echo.nightly",
    )

    data class AppPlaybook(
        val id: String,
        val displayName: String,
        val packages: List<String>,
        val fastPathRule: String,
        val uiSteps: List<String>,
        val edgeCases: List<String>,
    )

    private val lock = Any()
    @Volatile private var storageDir: File? = null
    private val learnedNotes = LinkedHashMap<String, MutableList<String>>()

    val PLAYBOOKS: List<AppPlaybook> = listOf(
        AppPlaybook(
            id = "echo_music",
            displayName = "Echo Music (Open-Source GitHub Player)",
            packages = ECHO_MUSIC_PACKAGES,
            fastPathRule = "ALWAYS use Echo Music (echo.music.iad1tya) for music playback, lyrics, downloads, Echo Find recognition, and Echo Connect LAN handoff. NEVER open Spotify, Wynk, JioSaavn, Gaana, or legacy YT Music.",
            uiSteps = listOf(
                "Play Song: Launch echo.music.iad1tya via MEDIA_PLAY_FROM_SEARCH or open app -> tap Search tab -> type track/artist -> tap first Songs result.",
                "Synced Lyrics: Open Now Playing -> tap Lyrics icon -> toggle Word-by-Word / Lyrics+ / LRCLIB / BetterLyrics / Romanization.",
                "Echo Find (Recognize Song): Open More Options menu -> tap Recognition / Echo Find to identify surrounding music.",
                "Echo Connect (Cross-Device LAN Sync): Player menu -> Echo Connect (below Song DNA) or Settings -> Echo Connect to hand off playback over local Wi-Fi.",
                "Audio Lab & DSP: Settings -> Audio & DSP -> Equalizer & AutoEq / Spatial 8D / Progenitor Reverb / Signal Path / USB DAC bit-perfect.",
                "320 kbps & Lossless Extensions: Profile/Settings -> Extensions -> Add Custom Server -> paste extension URL -> Done.",
                "Offline Downloads & Song Editor: Tap 3-dot menu on any track -> Download for offline, Edit Metadata/Cover/Local .lrc lyrics, or Ringtone Trimmer.",
                "Background Controls: Use direct media keys (play/pause/next/previous) without opening the UI.",
            ),
            edgeCases = listOf(
                "If FOSS vs GMS variant is installed, package remains echo.music.iad1tya (fallback dev.brahmkshatriya.echo).",
                "In-app OTA updater is removed in v1.4+; updates come from GitHub EchoMusicApp/Echo-Music releases.",
                "Video songs can be hidden via Settings -> Personalize -> Hide Video Songs.",
            ),
        ),
        AppPlaybook(
            id = "instagram",
            displayName = "Instagram (Full Feature Manual)",
            packages = listOf("com.instagram.android"),
            fastPathRule = "Prefer direct https://instagram.com/<handle> or Intent ACTION_SEND to com.instagram.android for sharing photos/stories without multi-tap navigation.",
            uiSteps = listOf(
                "Navigation Bar: Home Feed, Search/Explore, Create (+), Reels, Profile.",
                "Post Story/Reel/Post: Tap + -> choose Post / Story / Reel / Live -> select media -> add Audio, Stickers, Captions, Close Friends -> Share.",
                "Direct Messages & Notes: Top-right Messenger icon -> search contact -> send text/voice/photo/vanish mode; tap Your Note bubble at top of inbox.",
                "Reels Controls: Single tap toggles mute, hold pauses, double-tap likes, swipe left opens creator profile, 3-dots saves audio or downloads/remixes.",
                "Saved & Collections: Bookmark icon on any post/reel -> long-press bookmark to save directly to a named Collection.",
                "Settings & Privacy: Profile -> 3-line menu -> Saved, Archive, Your Activity, Time Spent, Close Friends, Account Privacy, Data Saver.",
            ),
            edgeCases = listOf(
                "On Xiaomi Pad 6 landscape/tablet layout, navigation rail shifts to the left edge instead of bottom bar.",
                "External links open in Instagram's in-app browser; tap 3-dots -> Open in Chrome when full browser control is needed.",
            ),
        ),
        AppPlaybook(
            id = "chrome_google",
            displayName = "Google App & Chrome (Full Feature Manual)",
            packages = listOf("com.android.chrome", "com.google.android.googlequicksearchbox"),
            fastPathRule = "Use GoogleWebIntelEngine for instant background search answers. Launch Chrome directly via ACTION_VIEW with https:// URLs or https://www.google.com/search?q=<query>.",
            uiSteps = listOf(
                "Chrome Tablet Tabs: Top tab strip supports drag-to-reorder, Tab Groups (+ button), Incognito (3-dots -> New Incognito tab), and Side-by-Side Split Window.",
                "Chrome Power Actions: 3-dots -> Desktop site, Find in page, Translate, Read aloud / Listen to this page, Downloads, Bookmarks, History, Clear browsing data.",
                "Chrome Omnibox Shortcuts: Type directly for Google search, unit conversion, or site:reddit.com queries; tap padlock icon for Site Settings & Permissions.",
                "Google App Features: Search bar (text/voice/Google Lens camera), Discover feed, AI Mode / AI Overviews, Weather, Finance, Sports, Notifications.",
                "Circle to Search / Lens: Tap camera icon in Google Search widget or long-press navigation bar to scan text, translate, or identify objects.",
            ),
            edgeCases = listOf(
                "Always bypass Chrome sign-in/sync prompts with 'Use without an account' or 'No thanks' if shown.",
                "Use 'Desktop site' toggle when web dashboards (GitHub Actions, Google Cloud) render cramped mobile menus on Xiaomi Pad 6.",
            ),
        ),
        AppPlaybook(
            id = "hyperos_2",
            displayName = "HyperOS 2 (Xiaomi Pad 6 Full System Manual)",
            packages = listOf("com.android.settings", "com.miui.home", "com.miui.securitycenter"),
            fastPathRule = "Jump directly to Android/HyperOS Settings intents (Wi-Fi, Bluetooth, Display, Battery, Accessibility, Apps, Sound) instead of scrolling Settings manually.",
            uiSteps = listOf(
                "Workstation Mode: Settings -> Special features -> Workstation mode (or Control Center toggle) for desktop taskbar + resizable freeform windows.",
                "Floating Windows & Split Screen: Tap 3-dot window handle at top of any app -> Split Screen (left/right) or Floating Window; swipe corner to resize.",
                "120/144Hz Display Mastery: Settings -> Display & brightness -> Refresh rate -> Custom -> 144Hz / 120Hz; Reading mode & Adaptive colors.",
                "Control Center & Notifications: Swipe down from top-right for Control Center tiles; swipe down from top-left for Notification Shade.",
                "Accessibility & Background Persistence: Settings -> Apps -> Manage apps -> HOPE -> Battery saver: No restrictions + Autostart ON + Lock app in Recents.",
                "Interconnectivity & Sidebar: Settings -> Interconnectivity (Home Screen+, Shared Clipboard, Cross-device Camera); Settings -> Additional settings -> Floating windows -> Sidebar.",
                "Developer & Wireless ADB: Settings -> About tablet -> tap OS version 7x -> Additional settings -> Developer options -> Wireless debugging + USB debugging.",
            ),
            edgeCases = listOf(
                "HyperOS 2 may kill background Accessibility/Mesh services unless 'No restrictions' battery policy and Recents lock are enabled.",
                "Always guard Cross-Window Blur / RuntimeShader calls for smooth 120 FPS without thermal throttling.",
            ),
        ),
        AppPlaybook(
            id = "whatsapp",
            displayName = "WhatsApp",
            packages = listOf("com.whatsapp", "com.whatsapp.w4b"),
            fastPathRule = "Use https://wa.me/<digits>?text=<encoded> for instant chat opens; always confirm before sending messages to others.",
            uiSteps = listOf(
                "Tablet Dual-Pane: Left pane shows Chats list, right pane shows active conversation.",
                "Search chat -> tap contact -> type in message box -> confirm with Boss before tapping Send.",
            ),
            edgeCases = listOf(
                "Never auto-send sensitive or financial messages without explicit UserGate confirmation.",
            ),
        ),
        AppPlaybook(
            id = "youtube",
            displayName = "YouTube",
            packages = listOf("com.google.android.youtube"),
            fastPathRule = "Launch https://www.youtube.com/results?search_query=<encoded> directly for instant video search.",
            uiSteps = listOf(
                "Search query -> tap video -> tap fullscreen or Picture-in-Picture (Home gesture).",
            ),
            edgeCases = listOf(
                "For audio-only music playback, ALWAYS route to Echo Music (echo.music.iad1tya) instead of YouTube.",
            ),
        ),
    )

    fun init(dir: File) {
        synchronized(lock) {
            storageDir = dir
            dir.mkdirs()
            loadLocked()
        }
    }

    fun findPlaybook(query: String): AppPlaybook? {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isBlank()) return null
        if ("music" in q || "echo" in q || "song" in q || "yt_music" in q) {
            return PLAYBOOKS.first { it.id == "echo_music" }
        }
        return PLAYBOOKS.firstOrNull { pb ->
            pb.id.equals(q, ignoreCase = true) ||
                pb.displayName.lowercase(Locale.ROOT).contains(q) ||
                pb.packages.any { it.lowercase(Locale.ROOT).contains(q) } ||
                (q.contains("insta") && pb.id == "instagram") ||
                ((q.contains("chrome") || q.contains("google") || q.contains("browser")) && pb.id == "chrome_google") ||
                ((q.contains("hyperos") || q.contains("xiaomi") || q.contains("pad") || q.contains("setting")) && pb.id == "hyperos_2") ||
                (q.contains("whatsapp") && pb.id == "whatsapp") ||
                (q.contains("youtube") && pb.id == "youtube")
        }
    }

    fun formatPlaybook(query: String): String {
        val pb = findPlaybook(query)
            ?: return "Available HOPE v21 playbooks: echo_music, instagram, chrome_google, hyperos_2, whatsapp, youtube."
        val extra = synchronized(lock) { learnedNotes[pb.id]?.toList().orEmpty() }
        return buildString {
            append("=== HOPE App Mastery: ${pb.displayName} ===\n")
            append("Packages: ${pb.packages.joinToString(", ")}\n")
            append("Fast Path: ${pb.fastPathRule}\n")
            append("Steps & Features:\n")
            pb.uiSteps.forEachIndexed { idx, s -> append("${idx + 1}. $s\n") }
            if (pb.edgeCases.isNotEmpty()) {
                append("Edge Cases:\n")
                pb.edgeCases.forEach { append("- $it\n") }
            }
            if (extra.isNotEmpty()) {
                append("Boss Learned Notes:\n")
                extra.forEach { append("* $it\n") }
            }
        }.trim()
    }

    fun compactPromptBlock(): String = buildString {
        append("=== HOPE v21 App Mastery (Echo Music, Instagram, Google/Chrome, HyperOS 2) ===\n")
        for (pb in PLAYBOOKS) {
            append("- ${pb.displayName} (${pb.packages.first()}): ${pb.fastPathRule}\n")
        }
    }.trim()

    fun recordMasteryNote(appId: String, note: String): Boolean {
        val key = findPlaybook(appId)?.id ?: appId.trim().lowercase(Locale.ROOT)
        val cleaned = note.replace('\t', ' ').replace('\n', ' ').trim()
        if (key.isBlank() || cleaned.isBlank()) return false
        synchronized(lock) {
            val list = learnedNotes.getOrPut(key) { mutableListOf() }
            if (cleaned !in list) list.add(cleaned)
            saveLocked()
            return true
        }
    }

    fun launchWhatsAppQuick(context: Context, phoneOrName: String, text: String = ""): String = runCatching {
        val digits = phoneOrName.filter { it.isDigit() }
        val uri = if (digits.length >= 8) {
            val msgPart = if (text.isNotBlank()) "?text=${URLEncoder.encode(text, "UTF-8")}" else ""
            Uri.parse("https://wa.me/$digits$msgPart")
        } else {
            Uri.parse("https://wa.me/")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        "Opened WhatsApp quick route for $phoneOrName"
    }.getOrElse { "WhatsApp launch failed: ${it.message}" }

    fun launchInstagramStoryWithPhoto(context: Context, uriString: String = ""): String = runCatching {
        val intent = if (uriString.isNotBlank()) {
            Intent("com.instagram.share.ADD_TO_STORY").apply {
                setDataAndType(Uri.parse(uriString), "image/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            context.packageManager.getLaunchIntentForPackage("com.instagram.android")?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            } ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://instagram.com")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(intent)
        "Opened Instagram"
    }.getOrElse { "Instagram launch failed: ${it.message}" }

    fun launchYouTubeSearch(context: Context, query: String): String = runCatching {
        val enc = URLEncoder.encode(query.trim(), "UTF-8")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$enc")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        "Opened YouTube search for '$query'"
    }.getOrElse { "YouTube search failed: ${it.message}" }

    fun openHyperOsPanel(context: Context, panel: String): String = runCatching {
        val p = panel.lowercase(Locale.ROOT)
        val action = when {
            "wifi" in p || "wi-fi" in p -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" in p || "bt" in p -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" in p || "refresh" in p || "120" in p || "144" in p -> Settings.ACTION_DISPLAY_SETTINGS
            "battery" in p || "power" in p -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "access" in p -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "sound" in p || "volume" in p -> Settings.ACTION_SOUND_SETTINGS
            "app" in p -> Settings.ACTION_APPLICATION_SETTINGS
            "dev" in p || "adb" in p -> Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
        "Opened HyperOS 2 panel ($panel)"
    }.getOrElse { "HyperOS panel launch failed: ${it.message}" }

    private fun loadLocked() {
        learnedNotes.clear()
        val dir = storageDir ?: return
        val file = File(dir, CUSTOM_NOTES_FILE)
        if (!file.exists()) return
        runCatching {
            file.forEachLine { line ->
                val p = line.split('\t', limit = 2)
                if (p.size == 2 && p[0].isNotBlank() && p[1].isNotBlank()) {
                    learnedNotes.getOrPut(p[0]) { mutableListOf() }.add(p[1])
                }
            }
        }
    }

    private fun saveLocked() {
        val dir = storageDir ?: return
        runCatching {
            dir.mkdirs()
            val lines = learnedNotes.entries.flatMap { (k, vals) -> vals.map { "$k\t$it" } }
            File(dir, CUSTOM_NOTES_FILE).writeText(lines.joinToString("\n"))
        }
    }
}
