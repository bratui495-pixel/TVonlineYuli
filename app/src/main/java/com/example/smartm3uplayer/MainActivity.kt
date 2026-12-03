package com.example.smartm3uplayer

import android.content.Context
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.PushbackInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream
import kotlin.math.abs

data class M3uChannel(
    val number: Int,
    val name: String,
    val group: String,
    val url: String,
    val tvgId: String = "",
    val tvgName: String = ""
)

data class EpgProgram(
    val channelId: String,
    val startMillis: Long,
    val stopMillis: Long,
    val title: String
)

data class SavedPlaylistEntry(
    val name: String,
    val url: String
)

private data class AudioTrackOption(
    val group: Tracks.Group,
    val trackIndex: Int,
    val label: String
)

class MainActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
    private var playerView: PlayerView? = null
    private var centerBrandLogo: LinearLayout? = null
    private var ivCenterLogo: ImageView? = null
    private var ivTopLogo: ImageView? = null
    private var topLeftHud: LinearLayout? = null
    private var tvTopChannelMini: TextView? = null
    private var tvPlaylistBadge: TextView? = null
    private var tvGroupBadge: TextView? = null
    private var tvCardChannelName: TextView? = null
    private var tvCardChannelNumber: TextView? = null
    private var tvEpgNow: TextView? = null
    private var tvEpgNext: TextView? = null
    private var channelInfoCard: LinearLayout? = null
    private var topRightHud: LinearLayout? = null
    private var btnPlaybackControls: Button? = null
    private var btnQuickChannels: Button? = null
    private var btnQuickPlaylist: Button? = null
    private var btnQuickMenu: Button? = null
    private var tvGestureHud: TextView? = null

    private var leftChannelsPanel: LinearLayout? = null
    private var tvDrawerPlaylistName: TextView? = null
    private var btnCloseLeftPanel: Button? = null
    private var etSearchChannel: EditText? = null
    private var groupsContainer: LinearLayout? = null
    private var lvChannels: ListView? = null

    private var tvPlaylistHeading: TextView? = null
    private var etPlaylistName: EditText? = null
    private var etM3uUrl: EditText? = null
    private var btnPickLocalPlaylist: Button? = null
    private var btnSaveOnlyPlaylist: Button? = null
    private var btnLoadPlay: Button? = null
    private var tvSavedPlaylistsHeading: TextView? = null
    private var savedPlaylistsContainer: LinearLayout? = null
    private var tvEpgHeading: TextView? = null
    private var etEpgUrl: EditText? = null
    private var btnLoadEpg: Button? = null
    private var tvEpgStatus: TextView? = null

    private var rightMenuPanel: ScrollView? = null
    private var tvRightMenuTitle: TextView? = null
    private var btnCloseRightPanel: Button? = null
    private var btnOptAudioTrack: Button? = null
    private var btnMenuVideoFormat: Button? = null
    private var btnOptFavorite: Button? = null
    private var btnMenuEpgShortcut: Button? = null
    private var btnMenuShowControls: Button? = null
    private var tvLanguageLabel: TextView? = null
    private var tvAspectLabel: TextView? = null
    private var tvContrastLabel: TextView? = null
    private var tvSaturationLabel: TextView? = null
    private var tvWarmthLabel: TextView? = null
    private var btnResetColors: Button? = null

    private var seekContrast: SeekBar? = null
    private var seekSaturation: SeekBar? = null
    private var seekWarmth: SeekBar? = null

    private var audioManager: AudioManager? = null
    private var maxVolume = 15
    private var startVolume = 0
    private var gestureStartX = 0f
    private var gestureStartY = 0f
    private var gestureMode: String? = null
    private var movedDuringGesture = false

    private val uiHandler = Handler(Looper.getMainLooper())
    private val hideHudRunnable = Runnable { tvGestureHud?.visibility = View.GONE }
    private val hideOverlayRunnable = Runnable {
        if (!anySidePanelVisible()) {
            channelInfoCard?.visibility = View.GONE
            topRightHud?.visibility = View.GONE
            if (currentChannel != null) {
                topLeftHud?.visibility = View.GONE
            }
            hideSystemBars()
        }
    }

    private val panelAutoCloseMs = 8000L
    private val autoClosePanelRunnable = Runnable {
        closeAllSidePanels()
        showOverlayTemporarily(3000L)
    }

    private var currentLang: String = "ro"
    private var aspectMode: String = "auto"
    private var allChannels: List<M3uChannel> = emptyList()
    private var visibleChannels: List<M3uChannel> = emptyList()
    private var epgByChannel: Map<String, List<EpgProgram>> = emptyMap()
    private var favorites: MutableSet<String> = mutableSetOf()
    private var savedPlaylists: MutableList<SavedPlaylistEntry> = mutableListOf()
    private var activePlaylistUrl: String = ""
    private var selectedGroup: String = "ALL"
    private var currentChannel: M3uChannel? = null
    private var currentStreamIndex: Int = 0
    private var isLoadingPlaylist: Boolean = false
    private var audioTrackCycleIndex: Int = 0
    private var prefsRef: SharedPreferences? = null

    private val pickLocalPlaylistLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                loadPlaylistFromLocalUri(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            setContentView(R.layout.activity_main)
            hideSystemBars()
            bindViews()

            audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            maxVolume = (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)

            val prefs = getSharedPreferences("smart_m3u_prefs", Context.MODE_PRIVATE)
            prefsRef = prefs
            currentLang = prefs.getString("lang", "ro") ?: "ro"
            aspectMode = prefs.getString("aspect_mode", "auto") ?: "auto"
            favorites = (prefs.getStringSet("favorites", emptySet()) ?: emptySet()).toMutableSet()

            savedPlaylists = loadSavedPlaylistsFromPrefs(prefs)
            activePlaylistUrl = normalizeSourceRef(prefs.getString("active_playlist_url", "").orEmpty())
            if (activePlaylistUrl.isNotEmpty() && savedPlaylists.none { it.url.equals(activePlaylistUrl, ignoreCase = true) }) {
                activePlaylistUrl = ""
                prefs.edit().putString("active_playlist_url", "").apply()
            }

            val savedEpgUrl = prefs.getString("last_epg_url", "").orEmpty()

            etM3uUrl?.setText(activePlaylistUrl)
            etPlaylistName?.setText(if (activePlaylistUrl.isNotEmpty()) findPlaylistLabel(activePlaylistUrl) else "")
            etEpgUrl?.setText(savedEpgUrl)
            updatePlaylistLabels(activePlaylistUrl)
            rebuildSavedPlaylistsUi(prefs)

            seekContrast?.progress = prefs.getInt("contrast", 100)
            seekSaturation?.progress = prefs.getInt("saturation", 100)
            seekWarmth?.progress = prefs.getInt("warmth", 50)

            applyLanguage(currentLang)
            initPlayer()
            applyAspectMode(aspectMode)
            applyColorMatrix()
            setupListeners(prefs)
            updateLogoVisibility()
            showOverlayTemporarily(3500L)

            if (activePlaylistUrl.isNotEmpty()) {
                activateAndLoadPlaylist(activePlaylistUrl, findPlaylistLabel(activePlaylistUrl), saveToList = false, showToast = false)
            } else if (savedEpgUrl.isNotBlank()) {
                loadEpgXmltv(normalizeSourceRef(savedEpgUrl))
            }
        } catch (_: Exception) {
        }
    }

    private fun optionalId(name: String): Int {
        return resources.getIdentifier(name, "id", packageName)
    }

    private fun <T : View> bindOptionalView(name: String): T? {
        val id = optionalId(name)
        return if (id != 0) findViewById(id) else null
    }

    private fun updateLogoVisibility() {
        val hasActiveStream = currentChannel != null
        val logoId = resources.getIdentifier("app_logo", "drawable", packageName)
        if (logoId != 0) {
            try {
                val rawBitmap = BitmapFactory.decodeResource(resources, logoId)
                if (rawBitmap != null) {
                    ivCenterLogo?.setImageBitmap(rawBitmap)
                    ivTopLogo?.setImageBitmap(rawBitmap)
                } else {
                    ivCenterLogo?.setImageResource(logoId)
                    ivTopLogo?.setImageResource(logoId)
                }
            } catch (_: Exception) {
                ivCenterLogo?.setImageResource(logoId)
                ivTopLogo?.setImageResource(logoId)
            }
        }
        centerBrandLogo?.visibility = if (hasActiveStream) View.GONE else View.VISIBLE
        topLeftHud?.visibility = View.VISIBLE
        if (!hasActiveStream) {
            tvTopChannelMini?.text = "TV ONLINE"
        }
    }

    private fun normalizeSourceRef(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (
            trimmed.startsWith("file://", ignoreCase = true) ||
            trimmed.startsWith("content://", ignoreCase = true) ||
            trimmed.startsWith("/", ignoreCase = true)
        ) {
            return trimmed
        }
        return if (
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("rtsp://", ignoreCase = true) ||
            trimmed.startsWith("rtp://", ignoreCase = true) ||
            trimmed.startsWith("udp://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    private fun openHttpConnectionWithRedirects(
        initialUrl: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        userAgent: String,
        acceptEncoding: String? = null
    ): HttpURLConnection {
        var currentUrl = normalizeSourceRef(initialUrl)
        var redirects = 0
        val maxRedirects = 5

        while (redirects <= maxRedirects) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", userAgent)
                if (!acceptEncoding.isNullOrBlank()) {
                    setRequestProperty("Accept-Encoding", acceptEncoding)
                }
            }
            conn.connect()
            val code = conn.responseCode

            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")?.trim()
                conn.disconnect()
                if (location.isNullOrEmpty()) {
                    throw Exception("HTTP $code (no Location)")
                }
                val resolved = URL(URL(currentUrl), location).toString()
                currentUrl = normalizeSourceRef(resolved)
                redirects++
                continue
            }

            return conn
        }

        throw Exception("Too many redirects (301)")
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }

    private fun hideSystemBars() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.insetsController?.let { controller ->
                    controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                    controller.systemBarsBehavior =
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = (
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_FULLSCREEN
                    )
            }
        } catch (_: Exception) {
        }
    }

    private fun anySidePanelVisible(): Boolean {
        return leftChannelsPanel?.visibility == View.VISIBLE ||
            rightMenuPanel?.visibility == View.VISIBLE
    }

    private fun closeAllSidePanels() {
        leftChannelsPanel?.visibility = View.GONE
        rightMenuPanel?.visibility = View.GONE
    }

    private fun resetPanelAutoCloseTimer() {
        uiHandler.removeCallbacks(autoClosePanelRunnable)
        if (anySidePanelVisible()) {
            uiHandler.postDelayed(autoClosePanelRunnable, panelAutoCloseMs)
        }
    }

    private fun bindViews() {
        playerView = findViewById(R.id.playerView)
        centerBrandLogo = bindOptionalView("centerBrandLogo")
        ivCenterLogo = bindOptionalView("ivCenterLogo")
        ivTopLogo = bindOptionalView("ivTopLogo")
        topLeftHud = bindOptionalView("topLeftHud")
        tvTopChannelMini = bindOptionalView("tvTopChannelMini")
        tvPlaylistBadge = bindOptionalView("tvPlaylistBadge")
        tvGroupBadge = bindOptionalView("tvGroupBadge")
        tvCardChannelName = bindOptionalView("tvCardChannelName")
        tvCardChannelNumber = bindOptionalView("tvCardChannelNumber")
        tvEpgNow = bindOptionalView("tvEpgNow")
        tvEpgNext = bindOptionalView("tvEpgNext")
        channelInfoCard = bindOptionalView("channelInfoCard")
        topRightHud = bindOptionalView("topRightHud")
        btnPlaybackControls = bindOptionalView("btnPlaybackControls")
        btnQuickChannels = bindOptionalView("btnQuickChannels")
        btnQuickPlaylist = bindOptionalView("btnQuickPlaylist")
        btnQuickMenu = bindOptionalView("btnQuickMenu")
        tvGestureHud = bindOptionalView("tvGestureHud")

        leftChannelsPanel = bindOptionalView("leftChannelsPanel")
        tvDrawerPlaylistName = bindOptionalView("tvDrawerPlaylistName")
        btnCloseLeftPanel = bindOptionalView("btnCloseLeftPanel")
        etSearchChannel = bindOptionalView("etSearchChannel")
        groupsContainer = bindOptionalView("groupsContainer")
        lvChannels = bindOptionalView("lvChannels")

        tvPlaylistHeading = bindOptionalView("tvPlaylistHeading")
        etPlaylistName = bindOptionalView("etPlaylistName")
        etM3uUrl = bindOptionalView("etM3uUrl")
        btnPickLocalPlaylist = bindOptionalView("btnPickLocalPlaylist")
        btnSaveOnlyPlaylist = bindOptionalView("btnSaveOnlyPlaylist")
        btnLoadPlay = bindOptionalView("btnLoadPlay")
        tvSavedPlaylistsHeading = bindOptionalView("tvSavedPlaylistsHeading")
        savedPlaylistsContainer = bindOptionalView("savedPlaylistsContainer")
        tvEpgHeading = bindOptionalView("tvEpgHeading")
        etEpgUrl = bindOptionalView("etEpgUrl")
        btnLoadEpg = bindOptionalView("btnLoadEpg")
        tvEpgStatus = bindOptionalView("tvEpgStatus")

        rightMenuPanel = bindOptionalView("rightMenuPanel")
        tvRightMenuTitle = bindOptionalView("tvRightMenuTitle")
        btnCloseRightPanel = bindOptionalView("btnCloseRightPanel")
        btnOptAudioTrack = bindOptionalView("btnOptAudioTrack")
        btnMenuVideoFormat = bindOptionalView("btnMenuVideoFormat")
        btnOptFavorite = bindOptionalView("btnOptFavorite")
        btnMenuEpgShortcut = bindOptionalView("btnMenuEpgShortcut")
        btnMenuShowControls = bindOptionalView("btnMenuShowControls")
        tvLanguageLabel = bindOptionalView("tvLanguageLabel")
        tvAspectLabel = bindOptionalView("tvAspectLabel")
        tvContrastLabel = bindOptionalView("tvContrastLabel")
        tvSaturationLabel = bindOptionalView("tvSaturationLabel")
        tvWarmthLabel = bindOptionalView("tvWarmthLabel")
        btnResetColors = bindOptionalView("btnResetColors")

        seekContrast = bindOptionalView("seekContrast")
        seekSaturation = bindOptionalView("seekSaturation")
        seekWarmth = bindOptionalView("seekWarmth")
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx)?.trim()?.takeIf { it.isNotEmpty() } else null
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun loadPlaylistFromLocalUri(uri: Uri) {
        resetPanelAutoCloseTimer()
        Thread {
            try {
                val displayName = queryDisplayName(uri) ?: "local_playlist.m3u"
                val cacheDir = File(cacheDir, "local_playlists").apply { mkdirs() }
                val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val localFile = File(cacheDir, safeName)

                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(localFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: throw Exception("Nu pot citi fișierul")

                val localRef = Uri.fromFile(localFile).toString()
                val customName = etPlaylistName?.text?.toString()?.trim()
                    .orEmpty()
                    .ifEmpty { displayName }

                runOnUiThread {
                    etPlaylistName?.setText(customName)
                    etM3uUrl?.setText(localRef)
                    rightMenuPanel?.visibility = View.GONE
                    activateAndLoadPlaylist(localRef, customName, saveToList = true, showToast = true)
                }
            } catch (ex: Exception) {
                runOnUiThread {
                    Toast.makeText(this, msgPlaylistError(ex.message.orEmpty()), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun highlightMenuItem(selectedBtn: Button?) {
        val items = listOfNotNull(
            btnOptAudioTrack,
            btnMenuVideoFormat,
            btnOptFavorite,
            btnMenuEpgShortcut,
            btnMenuShowControls
        )
        for (btn in items) {
            if (btn == selectedBtn) {
                btn.setBackgroundResource(R.drawable.bg_teal_tile)
            } else {
                btn.setBackgroundColor(Color.TRANSPARENT)
            }
        }
    }

    private fun derivePlaylistLabel(url: String): String {
        val decoded = if (url.startsWith("file://", true)) {
            Uri.parse(url).lastPathSegment.orEmpty()
        } else {
            url.substringBefore('?').substringAfterLast('/')
        }
        val clean = decoded.trim()
        return clean.ifEmpty { "Playlist" }
    }

    private fun findPlaylistLabel(url: String): String {
        return savedPlaylists.firstOrNull { it.url.equals(url, ignoreCase = true) }?.name
            ?: derivePlaylistLabel(url)
    }

    private fun loadSavedPlaylistsFromPrefs(prefs: SharedPreferences): MutableList<SavedPlaylistEntry> {
        val raw = prefs.getString("saved_playlists_json", null)
        val result = mutableListOf<SavedPlaylistEntry>()
        if (!raw.isNullOrBlank()) {
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val u = normalizeSourceRef(obj.optString("url", ""))
                    if (u.isNotEmpty()) {
                        val n = obj.optString("name", "").trim().ifEmpty { derivePlaylistLabel(u) }
                        result.add(SavedPlaylistEntry(n, u))
                    }
                }
            } catch (_: Exception) {
            }
        }
        return result
    }

    private fun savePlaylistsToPrefs(prefs: SharedPreferences) {
        val arr = JSONArray()
        for (item in savedPlaylists) {
            val obj = JSONObject().apply {
                put("name", item.name)
                put("url", item.url)
            }
            arr.put(obj)
        }
        prefs.edit().putString("saved_playlists_json", arr.toString()).apply()
    }

    private fun upsertPlaylist(nameInput: String, urlInput: String): SavedPlaylistEntry {
        val cleanUrl = normalizeSourceRef(urlInput)
        val cleanName = nameInput.trim().ifEmpty { derivePlaylistLabel(cleanUrl) }
        val existingIdx = savedPlaylists.indexOfFirst { it.url.equals(cleanUrl, ignoreCase = true) }
        val entry = SavedPlaylistEntry(cleanName, cleanUrl)
        if (existingIdx >= 0) {
            savedPlaylists[existingIdx] = entry
        } else {
            savedPlaylists.add(0, entry)
        }
        prefsRef?.let { savePlaylistsToPrefs(it) }
        return entry
    }

    private fun deletePlaylistAt(index: Int, prefs: SharedPreferences) {
        if (index !in savedPlaylists.indices) return
        val removed = savedPlaylists.removeAt(index)
        savePlaylistsToPrefs(prefs)
        if (activePlaylistUrl.equals(removed.url, ignoreCase = true)) {
            activePlaylistUrl = ""
            prefs.edit().putString("active_playlist_url", "").remove("last_url").apply()
            etM3uUrl?.setText("")
            etPlaylistName?.setText("")
            allChannels = emptyList()
            visibleChannels = emptyList()
            groupsContainer?.removeAllViews()
            lvChannels?.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, emptyList<String>())
            player?.stop()
            currentChannel = null
            tvCardChannelName?.text = ""
            tvCardChannelNumber?.text = ""
            tvGroupBadge?.text = ""
            updateEpgForChannel(null)
            updatePlaylistLabels("")
            updateLogoVisibility()
        }
        rebuildSavedPlaylistsUi(prefs)
        Toast.makeText(this, msgPlaylistDeleted(), Toast.LENGTH_SHORT).show()
    }

    private fun rebuildSavedPlaylistsUi(prefs: SharedPreferences) {
        val container = savedPlaylistsContainer ?: return
        container.removeAllViews()
        if (savedPlaylists.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = msgNoSavedPlaylists()
                setTextColor(Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            }
            container.addView(emptyTv)
            return
        }

        savedPlaylists.forEachIndexed { idx, entry ->
            val isActive = entry.url.equals(activePlaylistUrl, ignoreCase = true)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(
                    if (isActive) Color.parseColor("#660E7490")
                    else Color.parseColor("#22FFFFFF")
                )
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = 6
                }
                layoutParams = lp
                setPadding(10, 6, 8, 6)
            }

            val btnSelect = Button(this).apply {
                text = if (isActive) "▶ ${entry.name}" else entry.name
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.TRANSPARENT)
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                isAllCaps = false
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
                setOnClickListener {
                    resetPanelAutoCloseTimer()
                    etPlaylistName?.setText(entry.name)
                    etM3uUrl?.setText(entry.url)
                    activateAndLoadPlaylist(entry.url, entry.name, saveToList = true, showToast = true)
                    rightMenuPanel?.visibility = View.GONE
                }
            }

            val btnDelete = Button(this).apply {
                text = "✕"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#44EF4444"))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    36
                ).apply {
                    leftMargin = 8
                }
                setOnClickListener {
                    resetPanelAutoCloseTimer()
                    deletePlaylistAt(idx, prefs)
                }
            }

            row.addView(btnSelect)
            row.addView(btnDelete)
            container.addView(row)
        }
    }

    private fun setupListeners(prefs: SharedPreferences) {
        btnQuickChannels?.setOnClickListener { openLeftChannelsPanel() }

        btnQuickPlaylist?.setOnClickListener {
            openRightMenuPanel(scrollToEpg = true)
        }

        btnQuickMenu?.setOnClickListener {
            openRightMenuPanel(scrollToEpg = false)
        }

        btnPickLocalPlaylist?.setOnClickListener {
            resetPanelAutoCloseTimer()
            try {
                pickLocalPlaylistLauncher.launch(arrayOf("*/*"))
            } catch (_: Exception) {
                Toast.makeText(this, msgEnterUrl(), Toast.LENGTH_SHORT).show()
            }
        }

        btnCloseLeftPanel?.setOnClickListener {
            uiHandler.removeCallbacks(autoClosePanelRunnable)
            leftChannelsPanel?.visibility = View.GONE
            showOverlayTemporarily(3000L)
        }

        btnCloseRightPanel?.setOnClickListener {
            uiHandler.removeCallbacks(autoClosePanelRunnable)
            rightMenuPanel?.visibility = View.GONE
            showOverlayTemporarily(3000L)
        }

        btnPlaybackControls?.setOnClickListener {
            val exo = player ?: return@setOnClickListener
            if (exo.isPlaying) {
                exo.pause()
                btnPlaybackControls?.text = "▶ Play"
                showHud("Pause")
            } else {
                exo.play()
                btnPlaybackControls?.text = "Playback controls"
                showHud("Play")
            }
            showOverlayTemporarily(3000L)
        }

        btnOptAudioTrack?.setOnClickListener {
            resetPanelAutoCloseTimer()
            highlightMenuItem(btnOptAudioTrack)
            cycleAudioTrack()
        }

        btnMenuVideoFormat?.setOnClickListener {
            resetPanelAutoCloseTimer()
            highlightMenuItem(btnMenuVideoFormat)
            val nextMode = when (aspectMode) {
                "auto" -> "4_3"
                "4_3" -> "full"
                else -> "auto"
            }
            val label = when (nextMode) {
                "4_3" -> "Format: 4:3"
                "full" -> "Format: Full ecran"
                else -> "Format: Auto"
            }
            saveAndApplyAspect(prefs, nextMode, label)
        }

        btnOptFavorite?.setOnClickListener {
            resetPanelAutoCloseTimer()
            highlightMenuItem(btnOptFavorite)
            val ch = currentChannel ?: return@setOnClickListener
            if (favorites.contains(ch.url)) {
                favorites.remove(ch.url)
            } else {
                favorites.add(ch.url)
            }
            prefs.edit().putStringSet("favorites", favorites).apply()
            updateFavoriteButtonText()
            rebuildGroupButtons()
        }

        btnMenuEpgShortcut?.setOnClickListener {
            resetPanelAutoCloseTimer()
            highlightMenuItem(btnMenuEpgShortcut)
            val target = tvPlaylistHeading ?: tvEpgHeading
            if (target != null) {
                rightMenuPanel?.post {
                    rightMenuPanel?.smoothScrollTo(0, target.top)
                }
            }
        }

        btnMenuShowControls?.setOnClickListener {
            highlightMenuItem(btnMenuShowControls)
            uiHandler.removeCallbacks(autoClosePanelRunnable)
            closeAllSidePanels()
            showOverlayTemporarily(5000L)
        }

        findViewById<Button>(optionalId("btnAspectAuto"))?.setOnClickListener {
            resetPanelAutoCloseTimer()
            saveAndApplyAspect(prefs, "auto", "Auto")
        }
        findViewById<Button>(optionalId("btnAspect43"))?.setOnClickListener {
            resetPanelAutoCloseTimer()
            saveAndApplyAspect(prefs, "4_3", "4:3")
        }
        findViewById<Button>(optionalId("btnAspectFull"))?.setOnClickListener {
            resetPanelAutoCloseTimer()
            saveAndApplyAspect(prefs, "full", "Full ecran")
        }

        etSearchChannel?.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                resetPanelAutoCloseTimer()
                filterChannels(selectedGroup, s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        lvChannels?.setOnItemClickListener { _, _, position, _ ->
            uiHandler.removeCallbacks(autoClosePanelRunnable)
            if (position in visibleChannels.indices) {
                currentStreamIndex = position
                val ch = visibleChannels[position]
                leftChannelsPanel?.visibility = View.GONE
                playChannel(ch)
            }
        }

        findViewById<Button>(optionalId("btnLangRo"))?.setOnClickListener {
            resetPanelAutoCloseTimer()
            setLanguage("ro")
        }
        findViewById<Button>(optionalId("btnLangEn"))?.setOnClickListener {
            resetPanelAutoCloseTimer()
            setLanguage("en")
        }
        findViewById<Button>(optionalId("btnLangRu"))?.setOnClickListener {
            resetPanelAutoCloseTimer()
            setLanguage("ru")
        }

        val colorChangeListener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                resetPanelAutoCloseTimer()
                prefs.edit()
                    .putInt("contrast", seekContrast?.progress ?: 100)
                    .putInt("saturation", seekSaturation?.progress ?: 100)
                    .putInt("warmth", seekWarmth?.progress ?: 50)
                    .apply()
                applyColorMatrix()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                resetPanelAutoCloseTimer()
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                resetPanelAutoCloseTimer()
            }
        }

        seekContrast?.setOnSeekBarChangeListener(colorChangeListener)
        seekSaturation?.setOnSeekBarChangeListener(colorChangeListener)
        seekWarmth?.setOnSeekBarChangeListener(colorChangeListener)

        btnResetColors?.setOnClickListener {
            resetPanelAutoCloseTimer()
            seekContrast?.progress = 100
            seekSaturation?.progress = 100
            seekWarmth?.progress = 50
            prefs.edit()
                .putInt("contrast", 100)
                .putInt("saturation", 100)
                .putInt("warmth", 50)
                .apply()
            applyColorMatrix()
            showHud(msgColorsReset())
        }

        btnSaveOnlyPlaylist?.setOnClickListener {
            resetPanelAutoCloseTimer()
            val urlInput = normalizeSourceRef(etM3uUrl?.text?.toString().orEmpty())
            if (urlInput.isEmpty()) {
                Toast.makeText(this, msgEnterUrl(), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val nameInput = etPlaylistName?.text?.toString()?.trim().orEmpty()
            etM3uUrl?.setText(urlInput)
            upsertPlaylist(nameInput, urlInput)
            rebuildSavedPlaylistsUi(prefs)
            Toast.makeText(this, msgPlaylistSaved(), Toast.LENGTH_SHORT).show()
        }

        btnLoadPlay?.setOnClickListener {
            uiHandler.removeCallbacks(autoClosePanelRunnable)
            val urlInput = normalizeSourceRef(etM3uUrl?.text?.toString().orEmpty())
            if (urlInput.isEmpty()) {
                Toast.makeText(this, msgEnterUrl(), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val nameInput = etPlaylistName?.text?.toString()?.trim().orEmpty()
            rightMenuPanel?.visibility = View.GONE
            activateAndLoadPlaylist(urlInput, nameInput, saveToList = true, showToast = true)
        }

        btnLoadEpg?.setOnClickListener {
            resetPanelAutoCloseTimer()
            val epgInput = normalizeSourceRef(etEpgUrl?.text?.toString().orEmpty())
            prefs.edit().putString("last_epg_url", epgInput).apply()
            if (epgInput.isNotBlank()) {
                etEpgUrl?.setText(epgInput)
                tvEpgStatus?.text = "EPG: se încarcă..."
                loadEpgXmltv(epgInput)
            } else {
                epgByChannel = emptyMap()
                tvEpgStatus?.text = "EPG: dezactivat"
                updateEpgForChannel(currentChannel)
            }
        }
    }

    private fun activateAndLoadPlaylist(
        rawUrl: String,
        customName: String,
        saveToList: Boolean,
        showToast: Boolean
    ) {
        val cleanUrl = normalizeSourceRef(rawUrl)
        if (cleanUrl.isEmpty()) return

        val entry = if (saveToList) {
            upsertPlaylist(customName, cleanUrl)
        } else {
            SavedPlaylistEntry(customName.ifEmpty { derivePlaylistLabel(cleanUrl) }, cleanUrl)
        }

        activePlaylistUrl = entry.url
        prefsRef?.edit()
            ?.putString("active_playlist_url", entry.url)
            ?.putString("last_url", entry.url)
            ?.apply()

        etM3uUrl?.setText(entry.url)
        etPlaylistName?.setText(entry.name)
        updatePlaylistLabels(entry.url, entry.name)
        prefsRef?.let { rebuildSavedPlaylistsUi(it) }

        if (showToast) {
            Toast.makeText(this, "${msgLoadingPlaylist()}: ${entry.name}", Toast.LENGTH_SHORT).show()
        }
        startSource(entry.url, entry.name)
    }

    private fun saveAndApplyAspect(prefs: SharedPreferences, mode: String, label: String) {
        aspectMode = mode
        prefs.edit().putString("aspect_mode", mode).apply()
        applyAspectMode(mode)
        showHud(label)
    }

    private fun applyAspectMode(mode: String) {
        val pv = playerView ?: return
        val surface = pv.videoSurfaceView as? TextureView
        when (mode) {
            "4_3" -> {
                pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                val viewW = pv.width.toFloat().coerceAtLeast(1f)
                val viewH = pv.height.toFloat().coerceAtLeast(1f)
                val targetRatio = 4f / 3f
                val currentRatio = viewW / viewH
                if (currentRatio > targetRatio) {
                    surface?.scaleX = targetRatio / currentRatio
                    surface?.scaleY = 1.0f
                } else {
                    surface?.scaleX = 1.0f
                    surface?.scaleY = currentRatio / targetRatio
                }
            }
            "full" -> {
                pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                surface?.scaleX = 1.0f
                surface?.scaleY = 1.0f
            }
            else -> {
                pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                surface?.scaleX = 1.0f
                surface?.scaleY = 1.0f
            }
        }
    }

    private fun updatePlaylistLabels(url: String, customName: String? = null) {
        val label = if (url.isBlank()) {
            msgNoActivePlaylist()
        } else {
            customName?.trim()?.takeIf { it.isNotEmpty() }
                ?: findPlaylistLabel(url).takeIf { it.isNotEmpty() }
                ?: derivePlaylistLabel(url)
        }
        tvPlaylistBadge?.text = label
        tvDrawerPlaylistName?.text = label
    }

    private fun openLeftChannelsPanel() {
        uiHandler.removeCallbacks(hideOverlayRunnable)
        closeAllSidePanels()
        leftChannelsPanel?.visibility = View.VISIBLE
        resetPanelAutoCloseTimer()
    }

    private fun openRightMenuPanel(scrollToEpg: Boolean = false) {
        uiHandler.removeCallbacks(hideOverlayRunnable)
        closeAllSidePanels()
        rightMenuPanel?.visibility = View.VISIBLE
        topLeftHud?.visibility = View.VISIBLE
        updateFavoriteButtonText()
        prefsRef?.let { rebuildSavedPlaylistsUi(it) }
        if (scrollToEpg) {
            highlightMenuItem(btnMenuEpgShortcut)
            val target = tvPlaylistHeading ?: tvEpgHeading
            if (target != null) {
                rightMenuPanel?.post {
                    rightMenuPanel?.smoothScrollTo(0, target.top)
                }
            }
        } else {
            highlightMenuItem(btnOptAudioTrack)
            rightMenuPanel?.post {
                rightMenuPanel?.scrollTo(0, 0)
            }
        }
        resetPanelAutoCloseTimer()
    }

    private fun updateFavoriteButtonText() {
        val ch = currentChannel
        val isFav = ch != null && favorites.contains(ch.url)
        btnOptFavorite?.text = if (isFav) "★ Favorite" else "☆ Add to Favorites"
    }

    private fun collectAudioTrackOptions(exo: ExoPlayer): List<AudioTrackOption> {
        val options = mutableListOf<AudioTrackOption>()
        var idx = 1
        for (group in exo.currentTracks.groups) {
            if (group.type == C.TRACK_TYPE_AUDIO) {
                for (i in 0 until group.length) {
                    val fmt: Format = group.getTrackFormat(i)
                    val lang = fmt.language?.takeIf { it.isNotBlank() && it != "und" }
                    val labelPart = fmt.label?.takeIf { it.isNotBlank() }
                    val name = when {
                        lang != null && labelPart != null -> "${lang.uppercase()} ($labelPart)"
                        lang != null -> lang.uppercase()
                        labelPart != null -> labelPart
                        else -> "Audio $idx"
                    }
                    options.add(AudioTrackOption(group, i, name))
                    idx++
                }
            }
        }
        return options
    }

    private fun cycleAudioTrack() {
        val exo = player ?: return
        val options = collectAudioTrackOptions(exo)
        if (options.size <= 1) {
            showHud("Audio: Auto")
            return
        }
        audioTrackCycleIndex = (audioTrackCycleIndex + 1) % (options.size + 1)
        val builder = exo.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)

        if (audioTrackCycleIndex < options.size) {
            val chosen = options[audioTrackCycleIndex]
            builder.setOverrideForType(TrackSelectionOverride(chosen.group.mediaTrackGroup, chosen.trackIndex))
            showHud("Audio: ${chosen.label}")
        } else {
            showHud("Audio: Auto")
        }
        exo.trackSelectionParameters = builder.build()
    }

    private fun normalizeEpgKey(raw: String): String {
        val noDiacritics = Normalizer.normalize(raw, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return noDiacritics
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "")
            .trim()
    }

    private fun updateEpgForChannel(channel: M3uChannel?) {
        if (channel == null) {
            tvEpgNow?.text = ""
            tvEpgNext?.text = ""
            tvEpgNow?.visibility = View.GONE
            tvEpgNext?.visibility = View.GONE
            return
        }

        if (epgByChannel.isEmpty()) {
            tvEpgNow?.text = "EPG: fără ghid încărcat"
            tvEpgNow?.visibility = View.VISIBLE
            tvEpgNext?.text = ""
            tvEpgNext?.visibility = View.GONE
            return
        }

        val candidateKeys = listOfNotNull(
            channel.tvgId.takeIf { it.isNotBlank() },
            channel.tvgName.takeIf { it.isNotBlank() },
            channel.name.takeIf { it.isNotBlank() }
        ).map { normalizeEpgKey(it) }.filter { it.isNotEmpty() }

        var programs = candidateKeys.firstNotNullOfOrNull { key -> epgByChannel[key] }

        if (programs.isNullOrEmpty() && candidateKeys.isNotEmpty()) {
            val matchEntry = epgByChannel.entries.firstOrNull { (epgKey, list) ->
                list.isNotEmpty() && candidateKeys.any { ck ->
                    ck.length >= 3 && (epgKey.contains(ck) || ck.contains(epgKey))
                }
            }
            programs = matchEntry?.value
        }

        if (programs.isNullOrEmpty()) {
            tvEpgNow?.text = "EPG: indisponibil pentru canal"
            tvEpgNow?.visibility = View.VISIBLE
            tvEpgNext?.text = ""
            tvEpgNext?.visibility = View.GONE
            return
        }

        val now = System.currentTimeMillis()
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val currentIdx = programs.indexOfFirst { now >= it.startMillis && now < it.stopMillis }
            .takeIf { it >= 0 }
            ?: programs.indexOfFirst { it.stopMillis > now }
            .takeIf { it >= 0 }
            ?: -1

        if (currentIdx >= 0) {
            val cur = programs[currentIdx]
            val startStr = timeFmt.format(Date(cur.startMillis))
            val stopStr = timeFmt.format(Date(cur.stopMillis))
            tvEpgNow?.text = "EPG $startStr-$stopStr  ${cur.title}"
            tvEpgNow?.visibility = View.VISIBLE

            val next = programs.getOrNull(currentIdx + 1)
            if (next != null) {
                val nextStart = timeFmt.format(Date(next.startMillis))
                tvEpgNext?.text = "Urmează $nextStart  ${next.title}"
                tvEpgNext?.visibility = View.VISIBLE
            } else {
                tvEpgNext?.text = ""
                tvEpgNext?.visibility = View.GONE
            }
        } else {
            val lastProg = programs.last()
            val lastStart = timeFmt.format(Date(lastProg.startMillis))
            tvEpgNow?.text = "EPG: fără program activ ($lastStart ${lastProg.title})"
            tvEpgNow?.visibility = View.VISIBLE
            tvEpgNext?.text = ""
            tvEpgNext?.visibility = View.GONE
        }
    }

    private fun startSource(source: String, playlistLabel: String) {
        updatePlaylistLabels(source, playlistLabel)
        loadM3uOrStream(source, playlistLabel)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val width = resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(1f)
        val height = resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)

        if (anySidePanelVisible()) {
            resetPanelAutoCloseTimer()
            return super.dispatchTouchEvent(ev)
        }

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gestureStartX = ev.x
                gestureStartY = ev.y
                gestureMode = null
                movedDuringGesture = false
                startVolume = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - gestureStartX
                val dy = gestureStartY - ev.y
                if (abs(dx) > 20f || abs(dy) > 20f) {
                    movedDuringGesture = true
                }

                if (gestureMode == null && gestureStartX <= 64f && dx > 45f && abs(dx) > abs(dy) * 1.25f) {
                    gestureMode = "drawer"
                    openLeftChannelsPanel()
                    return true
                }

                if (gestureMode == null && abs(dy) > 28f && abs(dy) > abs(dx)) {
                    gestureMode = if (gestureStartX >= width * 0.5f) "volume" else "brightness"
                }

                if (gestureMode == "volume") {
                    val deltaSteps = ((dy / (height * 0.5f)) * maxVolume).toInt()
                    val newVol = (startVolume + deltaSteps).coerceIn(0, maxVolume)
                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)
                    val pct = (newVol * 100) / maxVolume
                    showHud("${msgVolume()}: $pct%")
                    return true
                } else if (gestureMode == "brightness") {
                    val deltaBright = dy / (height * 0.5f)
                    val attrs = window.attributes
                    val baseBright = if (attrs.screenBrightness in 0f..1f) attrs.screenBrightness else 0.5f
                    val newBright = (baseBright + deltaBright).coerceIn(0.05f, 1.0f)
                    attrs.screenBrightness = newBright
                    window.attributes = attrs
                    val pct = (newBright * 100).toInt()
                    showHud("${msgBrightness()}: $pct%")
                    return true
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (gestureMode == null && !movedDuringGesture) {
                    showOverlayTemporarily(3500L)
                }
                gestureMode = null
            }
        }

        return super.dispatchTouchEvent(ev)
    }

    private fun showOverlayTemporarily(durationMs: Long) {
        hideSystemBars()
        channelInfoCard?.visibility = View.VISIBLE
        topRightHud?.visibility = View.VISIBLE
        topLeftHud?.visibility = View.VISIBLE
        btnPlaybackControls?.visibility = View.VISIBLE
        updateEpgForChannel(currentChannel)
        uiHandler.removeCallbacks(hideOverlayRunnable)
        uiHandler.postDelayed(hideOverlayRunnable, durationMs)
    }

    private fun setPlaylistData(channels: List<M3uChannel>) {
        allChannels = channels
        selectedGroup = "ALL"
        rebuildGroupButtons()
        filterChannels("ALL", etSearchChannel?.text?.toString().orEmpty())
    }

    private fun rebuildGroupButtons() {
        val container = groupsContainer ?: return
        container.removeAllViews()
        val groups = buildList {
            add("ALL")
            if (favorites.isNotEmpty()) add("FAV")
            addAll(allChannels.map { it.group }.distinct())
        }
        for (grp in groups) {
            val label = when (grp) {
                "ALL" -> msgAllGroups()
                "FAV" -> "★"
                else -> grp
            }
            val btn = Button(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(Color.WHITE)
                setBackgroundColor(
                    if (grp == selectedGroup) Color.parseColor("#198296")
                    else Color.parseColor("#23272F")
                )
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    rightMargin = 8
                }
                layoutParams = params
                setOnClickListener {
                    resetPanelAutoCloseTimer()
                    selectedGroup = grp
                    rebuildGroupButtons()
                    filterChannels(grp, etSearchChannel?.text?.toString().orEmpty())
                }
            }
            container.addView(btn)
        }
    }

    private fun filterChannels(group: String, query: String) {
        val byGroup = when (group) {
            "ALL" -> allChannels
            "FAV" -> allChannels.filter { favorites.contains(it.url) }
            else -> allChannels.filter { it.group == group }
        }
        val trimmedQuery = query.trim()
        visibleChannels = if (trimmedQuery.isEmpty()) {
            byGroup
        } else {
            byGroup.filter {
                it.name.contains(trimmedQuery, ignoreCase = true) ||
                    it.number.toString() == trimmedQuery
            }
        }
        val rows = visibleChannels.map { ch ->
            val star = if (favorites.contains(ch.url)) " ★" else ""
            "${ch.number}    ${ch.name}$star"
        }
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, rows)
        lvChannels?.adapter = adapter
    }

    private fun playChannel(channel: M3uChannel) {
        currentChannel = channel
        audioTrackCycleIndex = 0
        updateLogoVisibility()
        tvTopChannelMini?.text = channel.name
        tvGroupBadge?.text = "▶ ${channel.group}"
        tvCardChannelName?.text = channel.name
        tvCardChannelNumber?.text = channel.number.toString()
        updateFavoriteButtonText()
        updateEpgForChannel(channel)
        showOverlayTemporarily(3500L)

        val exo = player ?: return
        exo.setMediaItem(MediaItem.fromUri(channel.url))
        exo.prepare()
        exo.playWhenReady = true
    }

    private fun applyColorMatrix() {
        val videoSurface = playerView?.videoSurfaceView as? TextureView ?: return

        val contrast = (seekContrast?.progress ?: 100) / 100f
        val saturation = (seekSaturation?.progress ?: 100) / 100f
        val warmth = ((seekWarmth?.progress ?: 50) - 50) / 50f

        val satMatrix = ColorMatrix().apply { setSaturation(saturation) }
        val translate = (1f - contrast) * 128f
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val redShift = warmth * 25f
        val blueShift = -warmth * 25f
        val warmthMatrix = ColorMatrix(
            floatArrayOf(
                1f, 0f, 0f, 0f, redShift,
                0f, 1f, 0f, 0f, 0f,
                0f, 0f, 1f, 0f, blueShift,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val combined = ColorMatrix().apply {
            postConcat(satMatrix)
            postConcat(contrastMatrix)
            postConcat(warmthMatrix)
        }
        videoSurface.setLayerPaint(Paint().apply {
            colorFilter = ColorMatrixColorFilter(combined)
        })
    }

    private fun showHud(text: String) {
        val hud = tvGestureHud ?: return
        hud.text = text
        hud.visibility = View.VISIBLE
        uiHandler.removeCallbacks(hideHudRunnable)
        uiHandler.postDelayed(hideHudRunnable, 1000L)
    }

    private fun setLanguage(lang: String) {
        currentLang = lang
        getSharedPreferences("smart_m3u_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("lang", lang)
            .apply()
        applyLanguage(lang)
        updatePlaylistLabels(activePlaylistUrl)
        rebuildGroupButtons()
        prefsRef?.let { rebuildSavedPlaylistsUi(it) }
    }

    private fun applyLanguage(lang: String) {
        when (lang) {
            "en" -> {
                btnQuickMenu?.text = "⚙ Menu"
                btnPlaybackControls?.text = "Playback controls"
                etSearchChannel?.hint = "🔍 Search channel..."
                tvPlaylistHeading?.text = "Add or load Playlist"
                etPlaylistName?.hint = "Playlist name (optional)"
                etM3uUrl?.hint = "M3U / M3U8 / stream URL"
                btnPickLocalPlaylist?.text = "📁 Load local file (.m3u / .m3u8)"
                btnSaveOnlyPlaylist?.text = "Save"
                btnLoadPlay?.text = "Save & Load"
                tvSavedPlaylistsHeading?.text = "Saved playlists"
                tvEpgHeading?.text = "EPG Guide (XMLTV)"
                etEpgUrl?.hint = "EPG XML / XMLTV URL"
                btnLoadEpg?.text = "Update EPG"
                tvRightMenuTitle?.text = "Menu & Settings"
                btnOptAudioTrack?.text = "Subtitle / Audio"
                btnMenuVideoFormat?.text = "Video / Format"
                tvLanguageLabel?.text = "Language"
                tvAspectLabel?.text = "Screen format"
                findViewById<Button>(optionalId("btnAspectFull"))?.text = "Full screen"
                tvContrastLabel?.text = "Contrast"
                tvSaturationLabel?.text = "Saturation"
                tvWarmthLabel?.text = "Color warmth"
                btnResetColors?.text = "Reset colors"
            }
            "ru" -> {
                btnQuickMenu?.text = "⚙ Меню"
                btnPlaybackControls?.text = "Управление"
                etSearchChannel?.hint = "🔍 Поиск канала..."
                tvPlaylistHeading?.text = "Добавить или загрузить плейлист"
                etPlaylistName?.hint = "Название плейлиста (необязательно)"
                etM3uUrl?.hint = "Ссылка M3U / M3U8 / поток"
                btnPickLocalPlaylist?.text = "📁 Загрузить локальный файл (.m3u)"
                btnSaveOnlyPlaylist?.text = "Сохранить"
                btnLoadPlay?.text = "Сохр. и загрузить"
                tvSavedPlaylistsHeading?.text = "Сохранённые плейлисты"
                tvEpgHeading?.text = "Телепрограмма EPG (XMLTV)"
                etEpgUrl?.hint = "Ссылка EPG XML / XMLTV"
                btnLoadEpg?.text = "Обновить EPG"
                tvRightMenuTitle?.text = "Меню и настройки"
                btnOptAudioTrack?.text = "Субтитры / Аудио"
                btnMenuVideoFormat?.text = "Видео / Формат"
                tvLanguageLabel?.text = "Язык"
                tvAspectLabel?.text = "Формат экрана"
                findViewById<Button>(optionalId("btnAspectFull"))?.text = "Весь экран"
                tvContrastLabel?.text = "Контрастность"
                tvSaturationLabel?.text = "Насыщенность"
                tvWarmthLabel?.text = "Теплота цвета"
                btnResetColors?.text = "Сброс цветов"
            }
            else -> {
                btnQuickMenu?.text = "⚙ Meniu"
                btnPlaybackControls?.text = "Playback controls"
                etSearchChannel?.hint = "🔍 Caută canal..."
                tvPlaylistHeading?.text = "Adaugă sau încarcă Playlist"
                etPlaylistName?.hint = "Nume playlist (opțional)"
                etM3uUrl?.hint = "Link M3U / M3U8 / stream"
                btnPickLocalPlaylist?.text = "📁 Încarcă fișier local (.m3u / .m3u8)"
                btnSaveOnlyPlaylist?.text = "Salvează"
                btnLoadPlay?.text = "Salvează & Încarcă"
                tvSavedPlaylistsHeading?.text = "Playlist-uri salvate"
                tvEpgHeading?.text = "Ghid EPG (XMLTV)"
                etEpgUrl?.hint = "Link EPG XML / XMLTV"
                btnLoadEpg?.text = "Actualizează EPG"
                tvRightMenuTitle?.text = "Meniu & Setări"
                btnOptAudioTrack?.text = "Subtitle / Audio"
                btnMenuVideoFormat?.text = "Video / Format"
                tvLanguageLabel?.text = "Limba"
                tvAspectLabel?.text = "Format ecran"
                findViewById<Button>(optionalId("btnAspectFull"))?.text = "Full ecran"
                tvContrastLabel?.text = "Contrast"
                tvSaturationLabel?.text = "Saturație"
                tvWarmthLabel?.text = "Căldură culori"
                btnResetColors?.text = "Reset culori"
            }
        }
        updateFavoriteButtonText()
    }

    private fun msgNoActivePlaylist(): String = when (currentLang) {
        "en" -> "No playlist loaded"
        "ru" -> "Плейлист не загружен"
        else -> "Niciun playlist încărcat"
    }

    private fun msgAllGroups(): String = when (currentLang) {
        "en" -> "All"
        "ru" -> "Все"
        else -> "Toate"
    }

    private fun msgGeneralGroup(): String = when (currentLang) {
        "en" -> "General"
        "ru" -> "Общие"
        else -> "General"
    }

    private fun msgVolume(): String = when (currentLang) {
        "en" -> "Volume"
        "ru" -> "Громкость"
        else -> "Volum"
    }

    private fun msgBrightness(): String = when (currentLang) {
        "en" -> "Brightness"
        "ru" -> "Яркость"
        else -> "Luminozitate"
    }

    private fun msgColorsReset(): String = when (currentLang) {
        "en" -> "Colors reset"
        "ru" -> "Цвета сброшены"
        else -> "Culori resetate"
    }

    private fun msgEnterUrl(): String = when (currentLang) {
        "en" -> "Enter a playlist or stream URL"
        "ru" -> "Введите ссылку на плейлист или поток"
        else -> "Introdu un link de playlist sau stream"
    }

    private fun msgPlaylistSaved(): String = when (currentLang) {
        "en" -> "Playlist saved"
        "ru" -> "Плейлист сохранён"
        else -> "Playlist salvat"
    }

    private fun msgPlaylistDeleted(): String = when (currentLang) {
        "en" -> "Playlist deleted"
        "ru" -> "Плейлист удалён"
        else -> "Playlist șters"
    }

    private fun msgLoadingPlaylist(): String = when (currentLang) {
        "en" -> "Loading playlist"
        "ru" -> "Загрузка плейлиста"
        else -> "Încărcare playlist"
    }

    private fun msgPlaylistError(reason: String = ""): String {
        val suffix = if (reason.isNotBlank()) " ($reason)" else ""
        return when (currentLang) {
            "en" -> "Failed to load playlist$suffix"
            "ru" -> "Ошибка загрузки плейлиста$suffix"
            else -> "Eroare la încărcarea playlist-ului$suffix"
        }
    }

    private fun msgNoSavedPlaylists(): String = when (currentLang) {
        "en" -> "No saved playlists"
        "ru" -> "Нет сохранённых плейлистов"
        else -> "Niciun playlist salvat"
    }

    private fun initPlayer() {
        val trackSelector = DefaultTrackSelector(this).apply {
            setParameters(
                buildUponParameters()
                    .setForceHighestSupportedBitrate(true)
                    .setAllowVideoMixedMimeTypeAdaptiveness(true)
                    .setAllowVideoNonSeamlessAdaptiveness(true)
            )
        }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(8000, 30000, 1500, 3000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val exo = ExoPlayer.Builder(this)
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .build()

        exo.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                runOnUiThread {
                    if (!isLoadingPlaylist && currentStreamIndex + 1 < visibleChannels.size) {
                        currentStreamIndex++
                        val next = visibleChannels[currentStreamIndex]
                        playChannel(next)
                    } else {
                        player?.stop()
                    }
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                runOnUiThread {
                    applyAspectMode(aspectMode)
                    applyColorMatrix()
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                runOnUiThread {
                    audioTrackCycleIndex = 0
                }
            }
        })
        player = exo
        playerView?.player = exo
    }

    private fun extractAttribute(line: String, attrName: String): String? {
        val match = Regex("""$attrName="([^"]*)"""", RegexOption.IGNORE_CASE).find(line)
        return match?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun openInputStreamForSource(sourceRef: String): Pair<java.io.InputStream, () -> Unit> {
        val norm = normalizeSourceRef(sourceRef)
        if (norm.startsWith("file://", true)) {
            val file = File(Uri.parse(norm).path.orEmpty())
            val stream = file.inputStream()
            return stream to {
                try {
                    stream.close()
                } catch (_: Exception) {
                }
            }
        }
        if (norm.startsWith("/", true)) {
            val stream = File(norm).inputStream()
            return stream to {
                try {
                    stream.close()
                } catch (_: Exception) {
                }
            }
        }
        if (norm.startsWith("content://", true)) {
            val stream = contentResolver.openInputStream(Uri.parse(norm))
                ?: throw Exception("Nu pot deschide fișierul")
            return stream to {
                try {
                    stream.close()
                } catch (_: Exception) {
                }
            }
        }
        val conn = openHttpConnectionWithRedirects(
            initialUrl = norm,
            connectTimeoutMs = 15000,
            readTimeoutMs = 20000,
            userAgent = "VLC/3.0.20 LibVLC/3.0.20"
        )
        val code = conn.responseCode
        if (code !in 200..299) {
            conn.disconnect()
            throw Exception("HTTP $code")
        }
        return conn.inputStream to {
            try {
                conn.inputStream.close()
            } catch (_: Exception) {
            }
            conn.disconnect()
        }
    }

    private fun loadM3uOrStream(rawUrl: String, playlistLabel: String) {
        val playlistSource = normalizeSourceRef(rawUrl)
        if (playlistSource.isEmpty()) return

        val isLocal = playlistSource.startsWith("file://", true) ||
            playlistSource.startsWith("content://", true) ||
            playlistSource.startsWith("/", true)

        isLoadingPlaylist = true
        val looksLikeDirectStream = !isLocal &&
            playlistSource.contains(".m3u8", ignoreCase = true) &&
            !playlistSource.contains(".m3u?", ignoreCase = true) &&
            !playlistSource.contains("playlist", ignoreCase = true) &&
            !playlistSource.contains("get.php", ignoreCase = true)

        if (looksLikeDirectStream) {
            isLoadingPlaylist = false
            val single = listOf(M3uChannel(1, playlistLabel, msgGeneralGroup(), playlistSource))
            setPlaylistData(single)
            currentStreamIndex = 0
            playChannel(single.first())
            return
        }

        Thread {
            var closeAction: (() -> Unit)? = null
            try {
                val (stream, closeFn) = openInputStreamForSource(playlistSource)
                closeAction = closeFn

                val parsed = mutableListOf<M3uChannel>()
                var pendingName: String? = null
                var pendingGroup: String = msgGeneralGroup()
                var pendingTvgId: String = ""
                var pendingTvgName: String = ""
                var discoveredEpgUrl: String? = null
                var sawM3uMarkers = false

                BufferedReader(InputStreamReader(stream, "UTF-8")).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        val trimmed = line.trim().removePrefix("\uFEFF")
                        if (trimmed.startsWith("#EXTM3U", ignoreCase = true)) {
                            sawM3uMarkers = true
                            if (discoveredEpgUrl == null) {
                                discoveredEpgUrl = extractAttribute(trimmed, "x-tvg-url")
                                    ?: extractAttribute(trimmed, "url-tvg")
                            }
                        } else if (trimmed.startsWith("#EXTINF:", ignoreCase = true)) {
                            sawM3uMarkers = true
                            pendingGroup = extractAttribute(trimmed, "group-title") ?: msgGeneralGroup()
                            pendingTvgId = extractAttribute(trimmed, "tvg-id").orEmpty()
                            pendingTvgName = extractAttribute(trimmed, "tvg-name").orEmpty()
                            val commaIdx = trimmed.lastIndexOf(',')
                            pendingName = if (commaIdx != -1 && commaIdx + 1 < trimmed.length) {
                                trimmed.substring(commaIdx + 1).trim().ifEmpty { null }
                            } else {
                                null
                            }
                        } else if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                            val streamUrl = if (
                                trimmed.startsWith("http://", true) ||
                                trimmed.startsWith("https://", true) ||
                                trimmed.startsWith("rtsp://", true) ||
                                trimmed.startsWith("rtp://", true) ||
                                trimmed.startsWith("udp://", true) ||
                                trimmed.startsWith("file://", true)
                            ) {
                                trimmed
                            } else if (!isLocal) {
                                val base = playlistSource.substringBeforeLast('/')
                                "$base/${trimmed.removePrefix("/")}"
                            } else {
                                trimmed
                            }

                            val channelNum = parsed.size + 1
                            val channelName = pendingName ?: "Channel $channelNum"
                            parsed.add(
                                M3uChannel(
                                    number = channelNum,
                                    name = channelName,
                                    group = pendingGroup,
                                    url = streamUrl,
                                    tvgId = pendingTvgId,
                                    tvgName = pendingTvgName
                                )
                            )
                            pendingName = null
                            pendingGroup = msgGeneralGroup()
                            pendingTvgId = ""
                            pendingTvgName = ""
                        }
                        line = reader.readLine()
                    }
                }
                closeAction?.invoke()
                closeAction = null

                runOnUiThread {
                    isLoadingPlaylist = false
                    if (!discoveredEpgUrl.isNullOrBlank()) {
                        val normEpg = normalizeSourceRef(discoveredEpgUrl!!)
                        etEpgUrl?.setText(normEpg)
                        prefsRef?.edit()?.putString("last_epg_url", normEpg)?.apply()
                        loadEpgXmltv(normEpg)
                    }

                    val finalList = if (parsed.isNotEmpty()) {
                        parsed
                    } else if (!sawM3uMarkers && !isLocal) {
                        listOf(M3uChannel(1, playlistLabel, msgGeneralGroup(), playlistSource))
                    } else {
                        emptyList()
                    }

                    if (finalList.isNotEmpty()) {
                        setPlaylistData(finalList)
                        currentStreamIndex = 0
                        playChannel(finalList.first())
                        Toast.makeText(this, "$playlistLabel (${finalList.size})", Toast.LENGTH_SHORT).show()
                        if (finalList.size > 1) {
                            openLeftChannelsPanel()
                        }
                    } else {
                        Toast.makeText(this, msgPlaylistError("0"), Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (ex: Exception) {
                closeAction?.invoke()
                runOnUiThread {
                    isLoadingPlaylist = false
                    Toast.makeText(this, msgPlaylistError(ex.message.orEmpty()), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun parseXmltvTimestamp(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val trimmed = raw.trim()
        val parts = trimmed.split(Regex("\\s+"))
        val datePart = parts.firstOrNull().orEmpty()
        val tzPart = parts.getOrNull(1)?.trim().orEmpty()

        val digitsOnly = datePart.filter { it.isDigit() }
        val (pattern, cleanDate) = when {
            digitsOnly.length >= 14 -> "yyyyMMddHHmmss" to digitsOnly.substring(0, 14)
            digitsOnly.length >= 12 -> "yyyyMMddHHmm" to digitsOnly.substring(0, 12)
            digitsOnly.length >= 8 -> "yyyyMMdd" to digitsOnly.substring(0, 8)
            else -> return 0L
        }

        return try {
            val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                isLenient = false
                if (tzPart.isNotEmpty()) {
                    val normalizedTz = if (tzPart.startsWith("+") || tzPart.startsWith("-")) {
                        "GMT$tzPart"
                    } else {
                        tzPart
                    }
                    timeZone = TimeZone.getTimeZone(normalizedTz)
                }
            }
            sdf.parse(cleanDate)?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    private fun isGzipStream(url: String, contentEncoding: String?, firstBytes: ByteArray): Boolean {
        val cleanPath = url.substringBefore('?').substringBefore('#')
        val byExt = cleanPath.endsWith(".gz", ignoreCase = true)
        val byHeader = contentEncoding?.contains("gzip", ignoreCase = true) == true
        val byMagic = firstBytes.size >= 2 &&
            firstBytes[0] == 0x1F.toByte() &&
            firstBytes[1] == 0x8B.toByte()
        return byExt || byHeader || byMagic
    }

    private fun loadEpgXmltv(rawEpgUrl: String) {
        val epgUrl = normalizeSourceRef(rawEpgUrl)
        if (epgUrl.isEmpty()) return

        Thread {
            try {
                val conn = openHttpConnectionWithRedirects(
                    initialUrl = epgUrl,
                    connectTimeoutMs = 10000,
                    readTimeoutMs = 15000,
                    userAgent = "Mozilla/5.0",
                    acceptEncoding = "gzip, identity"
                )
                val code = conn.responseCode
                if (code !in 200..299) {
                    conn.disconnect()
                    throw Exception("HTTP $code")
                }

                val pushback = PushbackInputStream(conn.inputStream, 2)
                val headerBytes = ByteArray(2)
                val readCount = pushback.read(headerBytes)
                if (readCount > 0) {
                    pushback.unread(headerBytes, 0, readCount)
                }

                val gzip = isGzipStream(epgUrl, conn.contentEncoding, headerBytes)
                val dataStream = if (gzip) GZIPInputStream(pushback) else pushback

                val map = mutableMapOf<String, MutableList<EpgProgram>>()
                val factory = XmlPullParserFactory.newInstance().apply {
                    isNamespaceAware = false
                }
                val parser = factory.newPullParser()
                parser.setInput(InputStreamReader(dataStream, "UTF-8"))

                var eventType = parser.eventType
                var curChannelId = ""
                var curStart = 0L
                var curStop = 0L
                var curTitle = ""
                var inProgramme = false
                var inTitle = false

                while (eventType != XmlPullParser.END_DOCUMENT) {
                    when (eventType) {
                        XmlPullParser.START_TAG -> {
                            when (parser.name.lowercase(Locale.ROOT)) {
                                "programme" -> {
                                    inProgramme = true
                                    curChannelId = parser.getAttributeValue(null, "channel")?.trim().orEmpty()
                                    curStart = parseXmltvTimestamp(parser.getAttributeValue(null, "start"))
                                    curStop = parseXmltvTimestamp(parser.getAttributeValue(null, "stop"))
                                    curTitle = ""
                                }
                                "title" -> if (inProgramme) {
                                    inTitle = true
                                }
                            }
                        }
                        XmlPullParser.TEXT -> {
                            if (inProgramme && inTitle && curTitle.isEmpty()) {
                                curTitle = parser.text?.trim().orEmpty()
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            when (parser.name.lowercase(Locale.ROOT)) {
                                "title" -> inTitle = false
                                "programme" -> {
                                    val normKey = normalizeEpgKey(curChannelId)
                                    if (inProgramme && normKey.isNotEmpty() && curTitle.isNotEmpty() && curStart > 0L) {
                                        val effectiveStop = if (curStop > curStart) curStop else curStart + 3600_000L
                                        map.getOrPut(normKey) { mutableListOf() }
                                            .add(EpgProgram(curChannelId, curStart, effectiveStop, curTitle))
                                    }
                                    inProgramme = false
                                    inTitle = false
                                }
                            }
                        }
                    }
                    eventType = parser.next()
                }

                dataStream.close()
                conn.disconnect()

                val sortedMap: Map<String, List<EpgProgram>> = map.mapValues { (_, list) ->
                    list.sortedBy { it.startMillis }
                }

                runOnUiThread {
                    epgByChannel = sortedMap
                    tvEpgStatus?.text = "EPG: ${sortedMap.size} canale"
                    updateEpgForChannel(currentChannel)
                }
            } catch (ex: Exception) {
                runOnUiThread {
                    epgByChannel = emptyMap()
                    val errText = ex.message?.take(32)?.ifBlank { "err" } ?: "err"
                    tvEpgStatus?.text = "EPG: $errText"
                    updateEpgForChannel(currentChannel)
                }
            }
        }.start()
    }

    override fun onStop() {
        super.onStop()
        player?.playWhenReady = false
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacks(hideHudRunnable)
        uiHandler.removeCallbacks(hideOverlayRunnable)
        uiHandler.removeCallbacks(autoClosePanelRunnable)
        player?.release()
        player = null
    }
}
