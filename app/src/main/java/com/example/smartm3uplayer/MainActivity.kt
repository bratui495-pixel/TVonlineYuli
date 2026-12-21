package com.example.smartm3uplayer

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

class MainActivity : AppCompatActivity() {

    private data class ChannelItem(
        val name: String,
        val group: String,
        val url: String,
        val logo: String = ""
    )

    private data class SavedPlaylist(
        val name: String,
        val source: String,
        val isLocal: Boolean
    )

    companion object {
        private const val PREFS_NAME = "smart_m3u_prefs"
        private const val KEY_SAVED_PLAYLISTS = "saved_playlists_json"
        private const val KEY_LAST_PLAYLIST_SOURCE = "last_playlist_source"
        private const val KEY_LAST_CHANNEL_URL = "last_channel_url"
        private const val KEY_CUSTOM_DEVICE_ID = "custom_device_id"
        private const val KEY_UI_LANG = "ui_lang"
        private const val DEFAULT_USER_AGENT = "Mozilla/5.0 (Linux; Android 13) SmartM3UPlayer/1.0"
        private const val WEB_PORTAL_BASE_URL = "https://bratui495-pixel.github.io/TVonlineYuli/"

        private const val COLOR_BG_DARK = "#090B14"
        private const val COLOR_PANEL_DARK = "#131629"
        private const val COLOR_BORDER = "#2E365C"
        private const val COLOR_NEON_CYAN = "#00D2FF"
        private const val COLOR_TEXT_MAIN = "#F8FAFC"
        private const val COLOR_TEXT_MUTED = "#94A3B8"
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val playlistExecutor = Executors.newSingleThreadExecutor()
    private val playlistLoadSeq = AtomicLong(0L)

    private var player: ExoPlayer? = null
    private var playerView: PlayerView? = null
    private var hudText: TextView? = null
    private var clockText: TextView? = null
    private var rightDrawer: LinearLayout? = null
    private var channelListContainer: LinearLayout? = null
    private var savedPlaylistsContainer: LinearLayout? = null
    private var menuSectionChannels: View? = null
    private var menuSectionPlaylists: View? = null
    private var menuItemChannels: Button? = null
    private var menuItemPlaylists: Button? = null
    private var menuItemAddPlaylist: Button? = null
    private var menuItemDeviceId: Button? = null
    private var menuItemNetwork: Button? = null
    private var menuItemLanguage: Button? = null
    private var rightMenuButtons: List<Button> = emptyList()

    private val allChannels = mutableListOf<ChannelItem>()
    private val savedPlaylists = mutableListOf<SavedPlaylist>()
    private var activePlaylistSource: String = ""
    private var currentChannelIndex: Int = -1
    private var drawerOpen: Boolean = false
    private var uiLang: String = "ro"
    private var customUserAgent: String = ""
    private var customReferer: String = ""

    private var localServerSocket: ServerSocket? = null
    @Volatile private var localServerRunning: Boolean = false

    private val hideHudRunnable = Runnable { hudText?.visibility = View.GONE }
    private val hideDrawerRunnable = Runnable { closeDrawer() }
    private val clockRunnable = object : Runnable {
        override fun run() {
            updateClock()
            mainHandler.postDelayed(this, 15_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        uiLang = prefs.getString(KEY_UI_LANG, "ro") ?: "ro"

        buildUi()
        initPlayer()
        loadSavedPlaylistsFromPrefs()
        renderSavedPlaylists()
        applyUiLanguage()
        setupListeners()

        startLocalPlaylistServer(8080)
        mainHandler.post(clockRunnable)

        val lastSource = prefs.getString(KEY_LAST_PLAYLIST_SOURCE, "").orEmpty()
        val lastEntry = savedPlaylists.firstOrNull { it.source == lastSource } ?: savedPlaylists.firstOrNull()
        if (lastEntry != null) {
            activatePlaylist(lastEntry, restoreLastChannel = true)
        } else {
            showCenterHud(tr("no_playlist"))
        }
    }

    override fun onStart() {
        super.onStart()
        player?.playWhenReady = true
    }

    override fun onStop() {
        super.onStop()
        player?.playWhenReady = false
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        stopLocalPlaylistServer()
        player?.release()
        player = null
        playlistExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.let {
                it.hide(android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                )
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun makeRoundedBg(colorHex: String, radiusDp: Int, strokeHex: String? = null): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(Color.parseColor(colorHex))
            if (strokeHex != null) {
                setStroke(dp(1), Color.parseColor(strokeHex))
            }
        }
    }

    private fun tr(key: String): String {
        val ro = mapOf(
            "channels" to "Canale",
            "playlists" to "Playlisturi",
            "add_playlist" to "Adaugă playlist",
            "device_id" to "ID Unic",
            "network" to "Network",
            "language" to "Limbă",
            "loading" to "Se încarcă...",
            "no_playlist" to "Niciun playlist încărcat",
            "no_channels" to "Niciun canal găsit",
            "cancel" to "Anulează",
            "save_load" to "Salvează și încarcă",
            "delete" to "Șterge",
            "delete_confirm" to "Ștergi playlistul?",
            "copy_id" to "Copiază ID",
            "copy_link" to "Copiază link"
        )
        val en = mapOf(
            "channels" to "Channels",
            "playlists" to "Playlists",
            "add_playlist" to "Add playlist",
            "device_id" to "Unique ID",
            "network" to "Network",
            "language" to "Language",
            "loading" to "Loading...",
            "no_playlist" to "No playlist loaded",
            "no_channels" to "No channels found",
            "cancel" to "Cancel",
            "save_load" to "Save & load",
            "delete" to "Delete",
            "delete_confirm" to "Delete playlist?",
            "copy_id" to "Copy ID",
            "copy_link" to "Copy link"
        )
        return when (uiLang) {
            "en" -> en[key] ?: ro[key] ?: key
            else -> ro[key] ?: key
        }
    }

    private fun buildUi() {
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor(COLOR_BG_DARK))
        }

        val pv = PlayerView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        playerView = pv
        root.addView(pv)

        val clock = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor(COLOR_NEON_CYAN))
            setTypeface(null, Typeface.BOLD)
            background = makeRoundedBg("#AA090B14", 10, COLOR_BORDER)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            val lp = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply { setMargins(dp(14), dp(14), dp(14), dp(14)) }
            layoutParams = lp
        }
        clockText = clock
        root.addView(clock)

        val hud = TextView(this).apply {
            visibility = View.GONE
            textSize = 15f
            setTextColor(Color.parseColor(COLOR_TEXT_MAIN))
            setTypeface(null, Typeface.BOLD)
            background = makeRoundedBg("#D9090B14", 14, COLOR_NEON_CYAN)
            setPadding(dp(18), dp(10), dp(18), dp(10))
            val lp = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
            layoutParams = lp
        }
        hudText = hud
        root.addView(hud)

        val drawer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            background = makeRoundedBg("#F2131629", 0, COLOR_BORDER)
            val lp = FrameLayout.LayoutParams(dp(460), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END)
            layoutParams = lp
        }

        val contentScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val contentWrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val chContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        channelListContainer = chContainer
        menuSectionChannels = chContainer
        contentWrapper.addView(chContainer)

        val plContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        savedPlaylistsContainer = plContainer
        menuSectionPlaylists = plContainer
        contentWrapper.addView(plContainer)

        contentScroll.addView(contentWrapper)
        drawer.addView(contentScroll)

        val menuCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg("#0C0F20", 0, COLOR_BORDER)
            setPadding(dp(8), dp(12), dp(8), dp(12))
            layoutParams = LinearLayout.LayoutParams(dp(156), LinearLayout.LayoutParams.MATCH_PARENT)
        }

        fun makeMenuBtn(): Button = Button(this).apply {
            isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(Color.parseColor(COLOR_TEXT_MAIN))
            background = Color.TRANSPARENT.let { GradientDrawable().apply { setColor(it) } }
            setPadding(dp(10), dp(10), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(4) }
        }

        menuItemChannels = makeMenuBtn()
        menuItemPlaylists = makeMenuBtn()
        menuItemAddPlaylist = makeMenuBtn()
        menuItemDeviceId = makeMenuBtn()
        menuItemNetwork = makeMenuBtn().apply {
            setTextColor(Color.parseColor(COLOR_NEON_CYAN))
        }
        menuItemLanguage = makeMenuBtn()

        listOfNotNull(
            menuItemChannels,
            menuItemPlaylists,
            menuItemAddPlaylist,
            menuItemDeviceId,
            menuItemNetwork,
            menuItemLanguage
        ).forEach { menuCol.addView(it) }

        rightMenuButtons = listOfNotNull(
            menuItemChannels,
            menuItemPlaylists,
            menuItemAddPlaylist,
            menuItemDeviceId,
            menuItemNetwork,
            menuItemLanguage
        )

        drawer.addView(menuCol)
        rightDrawer = drawer
        root.addView(drawer)

        setContentView(root)
    }

    private fun initPlayer() {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(4_000, 15_000, 1_000, 2_500)
            .build()

        val exo = ExoPlayer.Builder(this)
            .setLoadControl(loadControl)
            .build()

        exo.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                playerView?.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            }

            override fun onPlayerError(error: PlaybackException) {
                val nextIdx = currentChannelIndex + 1
                if (nextIdx in allChannels.indices) {
                    showCenterHud("Skip: ${error.errorCodeName}")
                    playChannelAt(nextIdx)
                } else {
                    showCenterHud("Playback error: ${error.errorCodeName}")
                }
            }
        })

        player = exo
        playerView?.player = exo
    }

    private fun applyUiLanguage() {
        menuItemChannels?.text = tr("channels")
        menuItemPlaylists?.text = tr("playlists")
        menuItemAddPlaylist?.text = tr("add_playlist")
        menuItemDeviceId?.text = tr("device_id")
        menuItemNetwork?.text = tr("network")
        menuItemLanguage?.text = tr("language")
        renderChannelList()
        renderSavedPlaylists()
    }

    private fun setupListeners() {
        menuItemChannels?.setOnClickListener {
            switchDrawerTab(showChannels = true)
            highlightMenuIndex(0)
        }
        menuItemPlaylists?.setOnClickListener {
            switchDrawerTab(showChannels = false)
            highlightMenuIndex(1)
        }
        menuItemAddPlaylist?.setOnClickListener {
            highlightMenuIndex(2)
            showAddPlaylistDialog()
        }
        menuItemDeviceId?.setOnClickListener {
            highlightMenuIndex(3)
            showDeviceIdDialog()
        }
        menuItemNetwork?.setOnClickListener {
            highlightMenuIndex(4)
            showNetworkQrDialog()
        }
        menuItemLanguage?.setOnClickListener {
            highlightMenuIndex(5)
            showLanguageDialog()
        }
    }

    private fun switchDrawerTab(showChannels: Boolean) {
        menuSectionChannels?.visibility = if (showChannels) View.VISIBLE else View.GONE
        menuSectionPlaylists?.visibility = if (showChannels) View.GONE else View.VISIBLE
        resetDrawerHideTimer()
    }

    private fun highlightMenuIndex(index: Int) {
        rightMenuButtons.forEachIndexed { i, btn ->
            if (i == index) {
                btn.background = makeRoundedBg("#242B4D", 8, COLOR_NEON_CYAN)
                btn.setTextColor(Color.parseColor(COLOR_NEON_CYAN))
            } else {
                btn.background = Color.TRANSPARENT.let { GradientDrawable().apply { setColor(it) } }
                btn.setTextColor(
                    if (btn == menuItemNetwork) Color.parseColor(COLOR_NEON_CYAN)
                    else Color.parseColor(COLOR_TEXT_MAIN)
                )
            }
        }
    }

    private fun openDrawer() {
        drawerOpen = true
        rightDrawer?.visibility = View.VISIBLE
        highlightMenuIndex(if (menuSectionChannels?.visibility == View.VISIBLE) 0 else 1)
        resetDrawerHideTimer()
    }

    private fun closeDrawer() {
        drawerOpen = false
        rightDrawer?.visibility = View.GONE
        mainHandler.removeCallbacks(hideDrawerRunnable)
    }

    private fun resetDrawerHideTimer() {
        mainHandler.removeCallbacks(hideDrawerRunnable)
        mainHandler.postDelayed(hideDrawerRunnable, 12_000L)
    }

    private fun updateClock() {
        val sdf = java.text.SimpleDateFormat("HH:mm", Locale.getDefault())
        clockText?.text = sdf.format(java.util.Date())
    }

    private fun showCenterHud(text: String) {
        hudText?.text = text
        hudText?.visibility = View.VISIBLE
        mainHandler.removeCallbacks(hideHudRunnable)
        mainHandler.postDelayed(hideHudRunnable, 3_000L)
    }

    @SuppressLint("HardwareIds")
    private fun getDeviceUniqueId(): String {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_CUSTOM_DEVICE_ID, "").orEmpty().trim()
        if (saved.isNotEmpty()) return saved
        val androidId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
        return androidId.uppercase(Locale.US).ifEmpty { "DEVICE0001" }
    }

    private fun cleanDeviceIdToken(raw: String): String =
        raw.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9_-]"), "")

    private fun buildPortalUrlForDevice(): String {
        val cleanId = cleanDeviceIdToken(getDeviceUniqueId())
        val sep = if (WEB_PORTAL_BASE_URL.contains("?")) "&" else "?"
        return "${WEB_PORTAL_BASE_URL}${sep}id=${Uri.encode(cleanId)}"
    }

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) return trimmed
        if (trimmed.startsWith("content://", true) || trimmed.startsWith("file://", true)) return trimmed
        return "https://$trimmed"
    }

    private fun loadSavedPlaylistsFromPrefs() {
        savedPlaylists.clear()
        val jsonStr = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SAVED_PLAYLISTS, "[]").orEmpty()
        try {
            val arr = JSONArray(jsonStr)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val source = obj.optString("source", "").trim()
                if (source.isEmpty()) continue
                savedPlaylists.add(
                    SavedPlaylist(
                        name = obj.optString("name", "Playlist").ifBlank { "Playlist" },
                        source = source,
                        isLocal = obj.optBoolean("isLocal", false)
                    )
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun persistSavedPlaylists() {
        val arr = JSONArray()
        for (p in savedPlaylists) {
            arr.put(
                JSONObject()
                    .put("name", p.name)
                    .put("source", p.source)
                    .put("isLocal", p.isLocal)
            )
        }
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SAVED_PLAYLISTS, arr.toString())
            .apply()
    }

    private fun upsertSavedPlaylist(name: String, source: String, isLocal: Boolean): SavedPlaylist {
        val entry = SavedPlaylist(name = name.trim().ifEmpty { "Playlist" }, source = source.trim(), isLocal = isLocal)
        val idx = savedPlaylists.indexOfFirst { it.source == entry.source }
        if (idx >= 0) savedPlaylists[idx] = entry else savedPlaylists.add(0, entry)
        persistSavedPlaylists()
        return entry
    }

    private fun cleanupLocalPlaylistResource(source: String) {
        try {
            val uri = Uri.parse(source)
            if ("file".equals(uri.scheme, ignoreCase = true)) {
                val path = uri.path
                if (!path.isNullOrBlank()) {
                    val file = File(path)
                    val allowedRoots = listOfNotNull(filesDir?.canonicalPath, cacheDir?.canonicalPath)
                    val canonicalFile = file.canonicalPath
                    if (allowedRoots.any { canonicalFile.startsWith(it) } && file.exists()) {
                        file.delete()
                    }
                }
            } else if ("content".equals(uri.scheme, ignoreCase = true)) {
                contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (_: Exception) {
        }
    }

    private fun deleteSavedPlaylist(index: Int) {
        if (index !in savedPlaylists.indices) return
        val removed = savedPlaylists.removeAt(index)
        persistSavedPlaylists()
        if (removed.isLocal) {
            cleanupLocalPlaylistResource(removed.source)
        }
        if (activePlaylistSource == removed.source) {
            activePlaylistSource = ""
            allChannels.clear()
            currentChannelIndex = -1
            player?.stop()
            renderChannelList()
        }
        renderSavedPlaylists()
    }

    private fun activatePlaylist(entry: SavedPlaylist, restoreLastChannel: Boolean) {
        activePlaylistSource = entry.source
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_PLAYLIST_SOURCE, entry.source)
            .apply()

        val seq = playlistLoadSeq.incrementAndGet()
        showCenterHud(tr("loading"))

        playlistExecutor.execute {
            try {
                val rawText = if (entry.isLocal) {
                    readLocalPlaylistText(entry.source)
                } else {
                    fetchM3uTextFromHttp(entry.source)
                }
                val parsed = parseM3uContent(rawText, entry.source)
                if (seq != playlistLoadSeq.get()) return@execute

                mainHandler.post {
                    if (seq != playlistLoadSeq.get()) return@post
                    allChannels.clear()
                    allChannels.addAll(parsed)
                    renderChannelList()

                    if (allChannels.isEmpty()) {
                        showCenterHud(tr("no_channels"))
                        return@post
                    }

                    val lastUrl = if (restoreLastChannel) {
                        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .getString(KEY_LAST_CHANNEL_URL, "").orEmpty()
                    } else ""
                    val startIdx = allChannels.indexOfFirst { it.url == lastUrl }.takeIf { it >= 0 } ?: 0
                    playChannelAt(startIdx)
                }
            } catch (ex: Exception) {
                if (seq != playlistLoadSeq.get()) return@execute
                mainHandler.post {
                    showCenterHud("Eroare playlist: ${ex.message ?: "HTTP"}")
                }
            }
        }
    }

    private fun readLocalPlaylistText(source: String): String {
        val uri = Uri.parse(source)
        return when (uri.scheme?.lowercase(Locale.US)) {
            "file" -> File(uri.path.orEmpty()).readText(Charsets.UTF_8)
            "content" -> contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: throw IllegalStateException("Fișier indisponibil")
            else -> File(source).readText(Charsets.UTF_8)
        }
    }

    private fun openHttpStreamFollowingRedirects(initialUrl: String): Pair<HttpURLConnection, InputStream> {
        var currentUrl = normalizeUrl(initialUrl)
        if (currentUrl.contains("github.io/", ignoreCase = true) && currentUrl.endsWith(".m3u", true)) {
            val sep = if (currentUrl.contains("?")) "&" else "?"
            currentUrl = "${currentUrl}${sep}t=${System.currentTimeMillis()}"
        }

        var redirects = 0
        val ua = customUserAgent.ifEmpty { DEFAULT_USER_AGENT }
        val ref = customReferer

        while (redirects < 6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 20_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", ua)
                if (ref.isNotEmpty()) setRequestProperty("Referer", ref)
                setRequestProperty("Accept", "*/*")
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Pragma", "no-cache")
            }
            conn.connect()
            val code = conn.responseCode
            if (code in 300..308 && code != 304) {
                val loc = conn.getHeaderField("Location")?.trim()
                conn.disconnect()
                if (loc.isNullOrEmpty()) throw IllegalStateException("HTTP $code")
                currentUrl = if (loc.contains("://")) loc else URL(URL(currentUrl), loc).toString()
                redirects++
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IllegalStateException("HTTP $code")
            }
            return conn to conn.inputStream
        }
        throw IllegalStateException("Too many redirects")
    }

    private fun fetchM3uTextFromHttp(initialUrl: String): String {
        val (conn, stream) = openHttpStreamFollowingRedirects(initialUrl)
        return try {
            val contentType = conn.contentType.orEmpty()
            val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val trimmed = text.trimStart()
            if (
                contentType.contains("text/html", ignoreCase = true) ||
                trimmed.startsWith("<!DOCTYPE html", ignoreCase = true) ||
                trimmed.startsWith("<html", ignoreCase = true)
            ) {
                throw IllegalStateException("Răspuns HTML (nu M3U)")
            }
            text
        } finally {
            try { conn.disconnect() } catch (_: Exception) {}
        }
    }

    private fun parseM3uContent(text: String, source: String): List<ChannelItem> {
        val list = mutableListOf<ChannelItem>()
        var pendingName = ""
        var pendingGroup = "GENERAL"
        var pendingLogo = ""

        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEach
            if (line.startsWith("#EXTINF:", true)) {
                pendingGroup = Regex("""group-title=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
                    .find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty().ifEmpty { "GENERAL" }
                pendingLogo = Regex("""tvg-logo=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
                    .find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                val comma = line.lastIndexOf(',')
                pendingName = if (comma >= 0) line.substring(comma + 1).trim() else "Canal"
            } else if (!line.startsWith("#")) {
                list.add(
                    ChannelItem(
                        name = pendingName.ifEmpty { "Canal ${list.size + 1}" },
                        group = pendingGroup,
                        url = line,
                        logo = pendingLogo
                    )
                )
                pendingName = ""
                pendingGroup = "GENERAL"
                pendingLogo = ""
            }
        }

        if (list.isEmpty() && (source.startsWith("http://", true) || source.startsWith("https://", true))) {
            list.add(ChannelItem(name = "Stream", group = "GENERAL", url = normalizeUrl(source)))
        }
        return list
    }

    private fun playChannelAt(index: Int) {
        if (index !in allChannels.indices) return
        currentChannelIndex = index
        val ch = allChannels[index]
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_CHANNEL_URL, ch.url)
            .apply()

        val mediaItem = MediaItem.fromUri(normalizeUrl(ch.url))
        player?.setMediaItem(mediaItem)
        player?.prepare()
        player?.playWhenReady = true
        showCenterHud("${index + 1}. ${ch.name}")
        renderChannelList()
    }

    private fun renderChannelList() {
        val box = channelListContainer ?: return
        box.removeAllViews()
        allChannels.forEachIndexed { idx, ch ->
            val btn = Button(this).apply {
                isAllCaps = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                text = "${idx + 1}. ${ch.name}"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                val selected = idx == currentChannelIndex
                setTextColor(Color.parseColor(if (selected) COLOR_NEON_CYAN else COLOR_TEXT_MAIN))
                background = makeRoundedBg(if (selected) "#1C2447" else "#0C0F20", 8, if (selected) COLOR_NEON_CYAN else COLOR_BORDER)
                setPadding(dp(12), dp(9), dp(12), dp(9))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) }
                setOnClickListener {
                    playChannelAt(idx)
                    closeDrawer()
                }
            }
            box.addView(btn)
        }
    }

    private fun renderSavedPlaylists() {
        val box = savedPlaylistsContainer ?: return
        box.removeAllViews()
        savedPlaylists.forEachIndexed { idx, pl ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = makeRoundedBg("#0C0F20", 8, COLOR_BORDER)
                setPadding(dp(8), dp(6), dp(8), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) }
            }

            val titleBtn = Button(this).apply {
                isAllCaps = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                text = if (pl.isLocal) "[LOCAL] ${pl.name}" else pl.name
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(Color.parseColor(if (pl.source == activePlaylistSource) COLOR_NEON_CYAN else COLOR_TEXT_MAIN))
                background = Color.TRANSPARENT.let { GradientDrawable().apply { setColor(it) } }
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    activatePlaylist(pl, restoreLastChannel = false)
                    closeDrawer()
                }
            }

            val delBtn = Button(this).apply {
                isAllCaps = false
                text = tr("delete")
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTextColor(Color.WHITE)
                background = makeRoundedBg("#9F1239", 6)
                setOnClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(pl.name)
                        .setMessage(tr("delete_confirm"))
                        .setPositiveButton(tr("delete")) { _, _ -> deleteSavedPlaylist(idx) }
                        .setNegativeButton(tr("cancel"), null)
                        .show()
                }
            }

            row.addView(titleBtn)
            row.addView(delBtn)
            box.addView(row)
        }
    }

    private fun showAddPlaylistDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(6))
        }
        val etName = EditText(this).apply { hint = "Nume playlist" }
        val etSource = EditText(this).apply {
            hint = "https://.../lista.m3u8"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        container.addView(etName)
        container.addView(etSource)

        AlertDialog.Builder(this)
            .setTitle(tr("add_playlist"))
            .setView(container)
            .setPositiveButton(tr("save_load")) { _, _ ->
                val rawSource = etSource.text.toString().trim()
                if (rawSource.isEmpty()) return@setPositiveButton
                val normalized = normalizeUrl(rawSource)
                val name = etName.text.toString().trim().ifEmpty { "Playlist" }
                val saved = upsertSavedPlaylist(name, normalized, isLocal = false)
                renderSavedPlaylists()
                activatePlaylist(saved, restoreLastChannel = false)
            }
            .setNegativeButton(tr("cancel"), null)
            .show()
    }

    private fun showDeviceIdDialog() {
        val id = getDeviceUniqueId()
        AlertDialog.Builder(this)
            .setTitle(tr("device_id"))
            .setMessage(id)
            .setPositiveButton(tr("copy_id")) { _, _ ->
                (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                    ?.setPrimaryClip(ClipData.newPlainText("Unique ID", id))
                showCenterHud(id)
            }
            .setNegativeButton(tr("cancel"), null)
            .show()
    }

    private fun showNetworkQrDialog() {
        val macId = getDeviceUniqueId()
        val portalUrl = buildPortalUrlForDevice()
        val localIp = getLocalWifiIpAddress()
        val qrBitmap = generateQrBitmap(portalUrl, dp(210))

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(14), dp(20), dp(10))
        }

        val tvMac = TextView(this).apply {
            text = "ID: $macId | Wi-Fi: $localIp:8080"
            setTextColor(Color.parseColor(COLOR_NEON_CYAN))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }

        val ivQr = ImageView(this).apply {
            setImageBitmap(qrBitmap)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = makeRoundedBg("#FFFFFF", 10)
            layoutParams = LinearLayout.LayoutParams(dp(226), dp(226)).apply {
                topMargin = dp(12)
                bottomMargin = dp(10)
            }
        }

        val tvUrl = TextView(this).apply {
            text = portalUrl
            setTextColor(Color.parseColor(COLOR_TEXT_MUTED))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            gravity = Gravity.CENTER
        }

        root.addView(tvMac)
        root.addView(ivQr)
        root.addView(tvUrl)

        AlertDialog.Builder(this)
            .setTitle(tr("network"))
            .setView(root)
            .setPositiveButton(tr("copy_id")) { _, _ ->
                (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                    ?.setPrimaryClip(ClipData.newPlainText("ID", macId))
                showCenterHud(macId)
            }
            .setNeutralButton(tr("copy_link")) { _, _ ->
                (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                    ?.setPrimaryClip(ClipData.newPlainText("Portal", portalUrl))
                showCenterHud(portalUrl)
            }
            .setNegativeButton(tr("cancel"), null)
            .show()
    }

    private fun generateQrBitmap(content: String, sizePx: Int): Bitmap {
        val size = 21
        val matrix = Array(size) { IntArray(size) }
        val reserved = Array(size) { BooleanArray(size) }

        fun placeFinder(r0: Int, c0: Int) {
            for (r in -1..7) {
                for (c in -1..7) {
                    val rr = r0 + r
                    val cc = c0 + c
                    if (rr !in 0 until size || cc !in 0 until size) continue
                    val border = r == 0 || r == 6 || c == 0 || c == 6
                    val center = r in 2..4 && c in 2..4
                    matrix[rr][cc] = if (border || center) 1 else 0
                    reserved[rr][cc] = true
                }
            }
        }

        placeFinder(0, 0)
        placeFinder(0, size - 7)
        placeFinder(size - 7, 0)

        val bytes = content.toByteArray(Charsets.UTF_8)
        val bits = ArrayList<Int>(bytes.size * 8 + 16)
        bits.addAll(listOf(0, 1, 0, 0))
        val len = bytes.size.coerceAtMost(255)
        for (b in 7 downTo 0) bits.add((len shr b) and 1)
        for (bVal in bytes) {
            val v = bVal.toInt() and 0xFF
            for (b in 7 downTo 0) bits.add((v shr b) and 1)
        }

        var idx = 0
        for (r in 0 until size) {
            for (c in 0 until size) {
                if (!reserved[r][c]) {
                    val bit = if (idx < bits.size) bits[idx++] else ((r * 7 + c * 3) and 1)
                    matrix[r][c] = bit xor ((r + c) % 2)
                }
            }
        }

        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val cell = sizePx.toFloat() / size.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#090B14") }
        for (r in 0 until size) {
            for (c in 0 until size) {
                if (matrix[r][c] == 1) {
                    canvas.drawRect(c * cell, r * cell, (c + 1) * cell, (r + 1) * cell, paint)
                }
            }
        }
        return bmp
    }

    private fun showLanguageDialog() {
        val langs = arrayOf("Română", "English")
        val codes = arrayOf("ro", "en")
        AlertDialog.Builder(this)
            .setTitle(tr("language"))
            .setItems(langs) { _, which ->
                uiLang = codes[which]
                getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_UI_LANG, uiLang)
                    .apply()
                applyUiLanguage()
            }
            .show()
    }

    private fun getLocalWifiIpAddress(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "127.0.0.1"
            while (interfaces.hasMoreElements()) {
                val intf = interfaces.nextElement()
                if (!intf.isUp || intf.isLoopback) continue
                val addrs = intf.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        return addr.hostAddress ?: "127.0.0.1"
                    }
                }
            }
            "127.0.0.1"
        } catch (_: Exception) {
            "127.0.0.1"
        }
    }

    private fun startLocalPlaylistServer(port: Int) {
        if (localServerRunning) return
        localServerRunning = true
        Thread {
            try {
                val server = ServerSocket(port)
                localServerSocket = server
                while (localServerRunning && !server.isClosed) {
                    val client = try {
                        server.accept()
                    } catch (_: Exception) {
                        null
                    } ?: continue

                    Thread {
                        client.use { sock ->
                            sock.soTimeout = 8_000
                            handleIncomingWifiPlaylist(sock)
                        }
                    }.start()
                }
            } catch (_: Exception) {
                localServerRunning = false
            }
        }.start()
    }

    private fun stopLocalPlaylistServer() {
        localServerRunning = false
        try { localServerSocket?.close() } catch (_: Exception) {}
        localServerSocket = null
    }

    private fun handleIncomingWifiPlaylist(socket: Socket) {
        val input = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
        val requestLine = input.readLine() ?: return
        var contentLength = 0
        while (true) {
            val line = input.readLine()
            if (line.isNullOrEmpty()) break
            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
            }
        }

        val out = socket.getOutputStream()
        fun reply(code: Int, text: String, body: String) {
            val bytes = body.toByteArray(Charsets.UTF_8)
            val hdr = "HTTP/1.1 $code $text\r\nContent-Type: application/json; charset=utf-8\r\nAccess-Control-Allow-Origin: *\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
            out.write(hdr.toByteArray(Charsets.UTF_8))
            out.write(bytes)
            out.flush()
        }

        if (!requestLine.startsWith("POST /upload", ignoreCase = true)) {
            reply(404, "Not Found", """{"ok":false}""")
            return
        }

        val buf = CharArray(contentLength.coerceIn(0, 5_000_000))
        var readTotal = 0
        while (readTotal < buf.size) {
            val r = input.read(buf, readTotal, buf.size - readTotal)
            if (r <= 0) break
            readTotal += r
        }

        val json = JSONObject(String(buf, 0, readTotal))
        val incomingId = cleanDeviceIdToken(json.optString("id", ""))
        val myId = cleanDeviceIdToken(getDeviceUniqueId())
        if (incomingId.isEmpty() || incomingId != myId) {
            reply(403, "Forbidden", """{"ok":false}""")
            return
        }

        val m3u = json.optString("m3u", "")
        val url = json.optString("url", "").trim()
        val name = json.optString("name", "").trim().ifEmpty { "WiFi_$myId" }
        val finalM3u = when {
            m3u.isNotBlank() -> m3u
            url.isNotBlank() -> "#EXTM3U\n#EXTINF:-1,$name\n${normalizeUrl(url)}\n"
            else -> ""
        }
        if (finalM3u.isBlank()) {
            reply(400, "Bad Request", """{"ok":false}""")
            return
        }

        val file = File(File(filesDir, "wifi_playlists").apply { mkdirs() }, "$myId.m3u")
        file.writeText(finalM3u, Charsets.UTF_8)

        mainHandler.post {
            val saved = upsertSavedPlaylist(name, Uri.fromFile(file).toString(), isLocal = true)
            renderSavedPlaylists()
            activatePlaylist(saved, restoreLastChannel = false)
        }
        reply(200, "OK", """{"ok":true}""")
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MENU -> {
                if (!drawerOpen) openDrawer() else closeDrawer()
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (!drawerOpen && allChannels.isNotEmpty()) {
                    playChannelAt((currentChannelIndex - 1 + allChannels.size) % allChannels.size)
                    return true
                }
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (!drawerOpen && allChannels.isNotEmpty()) {
                    playChannelAt((currentChannelIndex + 1) % allChannels.size)
                    return true
                }
            }
            KeyEvent.KEYCODE_BACK -> {
                if (drawerOpen) {
                    closeDrawer()
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
