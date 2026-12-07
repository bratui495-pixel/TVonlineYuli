package com.example.smartm3uplayer

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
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
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream
import kotlin.math.abs

data class TvChannel(
    val number: Int,
    var name: String,
    var group: String,
    var url: String,
    val tvgId: String = "",
    val tvgName: String = ""
)

data class EpgItem(
    val channelId: String,
    val startMillis: Long,
    val stopMillis: Long,
    val title: String
)

private data class TrackChoice(
    val group: Tracks.Group,
    val trackIndex: Int,
    val label: String
)

class MainActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
    private var playerView: PlayerView? = null

    private var bufferingOverlay: LinearLayout? = null
    private var tvCenterChannelTitle: TextView? = null

    private var topLeftStreamStats: LinearLayout? = null
    private var tvTopMiniChannel: TextView? = null
    private var tvCodecInfo: TextView? = null
    private var tvResolutionInfo: TextView? = null

    private var tvTopClock: TextView? = null
    private var mainHudOverlay: FrameLayout? = null
    private var btnPrograms: Button? = null
    private var btnTopEpg: Button? = null
    private var tvPlaylistNameBadge: TextView? = null
    private var tvGroupNameBadge: TextView? = null
    private var tvCardChannelName: TextView? = null
    private var tvCardChannelNumber: TextView? = null
    private var tvCardEpgLine: TextView? = null
    private var btnPlaybackControls: Button? = null

    private var playbackTransportBar: LinearLayout? = null
    private var btnPrevChannel: Button? = null
    private var btnPlayPause: Button? = null
    private var btnNextChannel: Button? = null
    private var btnCloseTransport: Button? = null

    private var rightOptionsMenu: LinearLayout? = null
    private var menuItemSubtitleAudio: Button? = null
    private var menuItemVideoFormat: Button? = null
    private var menuItemAddFavorites: Button? = null
    private var menuItemEditChannel: Button? = null
    private var menuItemEpg: Button? = null
    private var menuItemPlaybackControls: Button? = null
    private var menuItemGoogleCast: Button? = null
    private var rightMenuButtons: List<Button> = emptyList()
    private var activeMenuIndex: Int = 0

    private var leftChannelsDrawer: LinearLayout? = null
    private var btnCloseChannelsDrawer: Button? = null
    private var etPlaylistUrl: EditText? = null
    private var btnLoadPlaylistUrl: Button? = null
    private var etSearchChannel: EditText? = null
    private var groupsRow: LinearLayout? = null
    private var lvChannels: ListView? = null

    private var tvCenterHud: TextView? = null

    private var prefs: SharedPreferences? = null
    private var audioManager: AudioManager? = null
    private var maxVolume = 15
    private var startVolume = 0
    private var gestureStartX = 0f
    private var gestureStartY = 0f
    private var gestureMode: String? = null
    private var movedDuringGesture = false

    private val uiHandler = Handler(Looper.getMainLooper())
    private val clockFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    private val clockRunnable = object : Runnable {
        override fun run() {
            tvTopClock?.text = clockFormat.format(Date())
            uiHandler.postDelayed(this, 15000L)
        }
    }

    private val hideCenterHudRunnable = Runnable { tvCenterHud?.visibility = View.GONE }
    private val hideMainHudRunnable = Runnable {
        if (!isAnyDrawerOrMenuOpen()) {
            mainHudOverlay?.visibility = View.GONE
            hideSystemBars()
        }
    }

    private val allChannels = mutableListOf<TvChannel>()
    private var visibleChannels: List<TvChannel> = emptyList()
    private val favorites = mutableSetOf<String>()
    private var epgMap: Map<String, List<EpgItem>> = emptyMap()

    private var activePlaylistLabel: String = "playlist.m3u"
    private var selectedGroup: String = "ALL"
    private var currentChannel: TvChannel? = null
    private var currentChannelIndex: Int = 0
    private var formatModeIndex: Int = 0
    private var audioTrackIndex: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        hideSystemBars()

        prefs = getSharedPreferences("tv_online_clean_prefs", Context.MODE_PRIVATE)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        maxVolume = (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)

        bindViews()
        initPlayer()
        setupListeners()

        favorites.addAll(prefs?.getStringSet("favorites", emptySet()).orEmpty())
        formatModeIndex = prefs?.getInt("format_mode", 0) ?: 0
        applyVideoFormat(formatModeIndex, showToast = false)

        uiHandler.post(clockRunnable)
        showMainHudTemporarily(4500L)

        val savedPlaylistUrl = prefs?.getString("last_playlist_url", "").orEmpty()
        val savedEpgUrl = prefs?.getString("last_epg_url", "").orEmpty()

        if (savedEpgUrl.isNotBlank()) {
            loadEpgXmltv(savedEpgUrl, notifyUser = false)
        }
        if (savedPlaylistUrl.isNotBlank()) {
            etPlaylistUrl?.setText(savedPlaylistUrl)
            loadM3uPlaylist(savedPlaylistUrl, autoOpenDrawer = false)
        }
    }

    private fun bindViews() {
        playerView = findViewById(R.id.playerView)
        bufferingOverlay = findViewById(R.id.bufferingOverlay)
        tvCenterChannelTitle = findViewById(R.id.tvCenterChannelTitle)

        topLeftStreamStats = findViewById(R.id.topLeftStreamStats)
        tvTopMiniChannel = findViewById(R.id.tvTopMiniChannel)
        tvCodecInfo = findViewById(R.id.tvCodecInfo)
        tvResolutionInfo = findViewById(R.id.tvResolutionInfo)

        tvTopClock = findViewById(R.id.tvTopClock)
        mainHudOverlay = findViewById(R.id.mainHudOverlay)
        btnPrograms = findViewById(R.id.btnPrograms)
        btnTopEpg = findViewById(R.id.btnTopEpg)
        tvPlaylistNameBadge = findViewById(R.id.tvPlaylistNameBadge)
        tvGroupNameBadge = findViewById(R.id.tvGroupNameBadge)
        tvCardChannelName = findViewById(R.id.tvCardChannelName)
        tvCardChannelNumber = findViewById(R.id.tvCardChannelNumber)
        tvCardEpgLine = findViewById(R.id.tvCardEpgLine)
        btnPlaybackControls = findViewById(R.id.btnPlaybackControls)

        playbackTransportBar = findViewById(R.id.playbackTransportBar)
        btnPrevChannel = findViewById(R.id.btnPrevChannel)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnNextChannel = findViewById(R.id.btnNextChannel)
        btnCloseTransport = findViewById(R.id.btnCloseTransport)

        rightOptionsMenu = findViewById(R.id.rightOptionsMenu)
        menuItemSubtitleAudio = findViewById(R.id.menuItemSubtitleAudio)
        menuItemVideoFormat = findViewById(R.id.menuItemVideoFormat)
        menuItemAddFavorites = findViewById(R.id.menuItemAddFavorites)
        menuItemEditChannel = findViewById(R.id.menuItemEditChannel)
        menuItemEpg = findViewById(R.id.menuItemEpg)
        menuItemPlaybackControls = findViewById(R.id.menuItemPlaybackControls)
        menuItemGoogleCast = findViewById(R.id.menuItemGoogleCast)

        rightMenuButtons = listOfNotNull(
            menuItemSubtitleAudio,
            menuItemVideoFormat,
            menuItemAddFavorites,
            menuItemEditChannel,
            menuItemEpg,
            menuItemPlaybackControls,
            menuItemGoogleCast
        )

        leftChannelsDrawer = findViewById(R.id.leftChannelsDrawer)
        btnCloseChannelsDrawer = findViewById(R.id.btnCloseChannelsDrawer)
        etPlaylistUrl = findViewById(R.id.etPlaylistUrl)
        btnLoadPlaylistUrl = findViewById(R.id.btnLoadPlaylistUrl)
        etSearchChannel = findViewById(R.id.etSearchChannel)
        groupsRow = findViewById(R.id.groupsRow)
        lvChannels = findViewById(R.id.lvChannels)

        tvCenterHud = findViewById(R.id.tvCenterHud)
    }

    private fun setupListeners() {
        btnPrograms?.setOnClickListener {
            openChannelsDrawer()
        }

        btnTopEpg?.setOnClickListener {
            showEpgDialog()
        }

        btnPlaybackControls?.setOnClickListener {
            mainHudOverlay?.visibility = View.GONE
            playbackTransportBar?.visibility = View.VISIBLE
        }

        btnCloseTransport?.setOnClickListener {
            playbackTransportBar?.visibility = View.GONE
            showMainHudTemporarily(3500L)
        }

        btnPrevChannel?.setOnClickListener {
            switchChannelByOffset(-1)
        }

        btnNextChannel?.setOnClickListener {
            switchChannelByOffset(1)
        }

        btnPlayPause?.setOnClickListener {
            val exo = player ?: return@setOnClickListener
            if (exo.isPlaying) {
                exo.pause()
                btnPlayPause?.text = "▶ Play"
                showCenterHud("Paused")
            } else {
                exo.play()
                btnPlayPause?.text = "⏸ Pause"
                showCenterHud("Playing")
            }
        }

        menuItemSubtitleAudio?.setOnClickListener {
            highlightMenuIndex(0)
            cycleAudioOrSubtitleTrack()
        }

        menuItemVideoFormat?.setOnClickListener {
            highlightMenuIndex(1)
            formatModeIndex = (formatModeIndex + 1) % 3
            prefs?.edit()?.putInt("format_mode", formatModeIndex)?.apply()
            applyVideoFormat(formatModeIndex, showToast = true)
        }

        menuItemAddFavorites?.setOnClickListener {
            highlightMenuIndex(2)
            toggleFavoriteCurrentChannel()
        }

        menuItemEditChannel?.setOnClickListener {
            highlightMenuIndex(3)
            showEditChannelDialog()
        }

        menuItemEpg?.setOnClickListener {
            highlightMenuIndex(4)
            closeRightMenu()
            showEpgDialog()
        }

        menuItemPlaybackControls?.setOnClickListener {
            highlightMenuIndex(5)
            closeRightMenu()
            mainHudOverlay?.visibility = View.GONE
            playbackTransportBar?.visibility = View.VISIBLE
        }

        menuItemGoogleCast?.setOnClickListener {
            highlightMenuIndex(6)
            closeRightMenu()
            openCastSettings()
        }

        btnCloseChannelsDrawer?.setOnClickListener {
            leftChannelsDrawer?.visibility = View.GONE
            showMainHudTemporarily(3500L)
        }

        btnLoadPlaylistUrl?.setOnClickListener {
            val rawUrl = etPlaylistUrl?.text?.toString().orEmpty().trim()
            if (rawUrl.isEmpty()) {
                Toast.makeText(this, "Enter M3U or stream URL", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val normalized = normalizeUrl(rawUrl)
            etPlaylistUrl?.setText(normalized)
            prefs?.edit()?.putString("last_playlist_url", normalized)?.apply()
            loadM3uPlaylist(normalized, autoOpenDrawer = true)
        }

        etSearchChannel?.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterChannels(selectedGroup, s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        lvChannels?.setOnItemClickListener { _, _, position, _ ->
            if (position in visibleChannels.indices) {
                currentChannelIndex = position
                leftChannelsDrawer?.visibility = View.GONE
                playChannel(visibleChannels[position])
            }
        }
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
            .build()

        val exo = ExoPlayer.Builder(this)
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .build()

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                runOnUiThread {
                    when (playbackState) {
                        Player.STATE_BUFFERING -> {
                            bufferingOverlay?.visibility = View.VISIBLE
                        }
                        Player.STATE_READY -> {
                            bufferingOverlay?.visibility = View.GONE
                            updateTechnicalStreamStats()
                        }
                        Player.STATE_ENDED, Player.STATE_IDLE -> {
                            bufferingOverlay?.visibility = View.GONE
                        }
                    }
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                runOnUiThread {
                    updateTechnicalStreamStats()
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                runOnUiThread {
                    audioTrackIndex = 0
                    updateTechnicalStreamStats()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                runOnUiThread {
                    bufferingOverlay?.visibility = View.GONE
                    showCenterHud("Stream error: ${error.errorCodeName}")
                }
            }
        })

        player = exo
        playerView?.player = exo
    }

    private fun updateTechnicalStreamStats() {
        val exo = player ?: return
        val videoFmt = exo.videoFormat
        val audioFmt = exo.audioFormat

        val codecsList = buildList {
            videoFmt?.codecs?.takeIf { it.isNotBlank() }?.let { add(it) }
                ?: videoFmt?.sampleMimeType?.substringAfter('/')?.let { add(it) }
            audioFmt?.codecs?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        val codecsText = if (codecsList.isNotEmpty()) codecsList.joinToString(", ") else "auto"
        tvCodecInfo?.text = "codecs: $codecsText"

        val w = videoFmt?.width ?: 0
        val h = videoFmt?.height ?: 0
        val bitrate = videoFmt?.bitrate ?: Format.NO_VALUE
        val resPart = if (w > 0 && h > 0) "${w}x${h}" else "auto"
        val bwPart = if (bitrate > 0) {
            String.format(Locale.US, "%.2f Mbit/s", bitrate / 1_000_000.0)
        } else {
            "auto"
        }
        tvResolutionInfo?.text = "resolution: $resPart, bandwidth: $bwPart"
    }

    private fun highlightMenuIndex(index: Int) {
        activeMenuIndex = index.coerceIn(0, (rightMenuButtons.size - 1).coerceAtLeast(0))
        rightMenuButtons.forEachIndexed { idx, btn ->
            if (idx == activeMenuIndex) {
                btn.setBackgroundResource(R.drawable.bg_teal_button)
                btn.setTextColor(Color.WHITE)
            } else {
                btn.setBackgroundColor(Color.TRANSPARENT)
                btn.setTextColor(Color.parseColor("#E2E8F0"))
            }
        }
    }

    private fun openRightMenu() {
        uiHandler.removeCallbacks(hideMainHudRunnable)
        mainHudOverlay?.visibility = View.GONE
        leftChannelsDrawer?.visibility = View.GONE
        playbackTransportBar?.visibility = View.GONE
        updateFavoriteMenuLabel()
        updateTechnicalStreamStats()
        highlightMenuIndex(activeMenuIndex)
        rightOptionsMenu?.visibility = View.VISIBLE
        topLeftStreamStats?.visibility = View.VISIBLE
    }

    private fun closeRightMenu() {
        rightOptionsMenu?.visibility = View.GONE
        topLeftStreamStats?.visibility = View.GONE
    }

    private fun openChannelsDrawer() {
        uiHandler.removeCallbacks(hideMainHudRunnable)
        mainHudOverlay?.visibility = View.GONE
        closeRightMenu()
        leftChannelsDrawer?.visibility = View.VISIBLE
    }

    private fun isAnyDrawerOrMenuOpen(): Boolean {
        return rightOptionsMenu?.visibility == View.VISIBLE ||
            leftChannelsDrawer?.visibility == View.VISIBLE ||
            playbackTransportBar?.visibility == View.VISIBLE
    }

    private fun showMainHudTemporarily(durationMs: Long) {
        hideSystemBars()
        closeRightMenu()
        leftChannelsDrawer?.visibility = View.GONE
        mainHudOverlay?.visibility = View.VISIBLE
        updateCurrentChannelEpgLine()
        uiHandler.removeCallbacks(hideMainHudRunnable)
        uiHandler.postDelayed(hideMainHudRunnable, durationMs)
    }

    private fun applyVideoFormat(mode: Int, showToast: Boolean) {
        val pv = playerView ?: return
        val label = when (mode) {
            1 -> {
                pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                "Video / Format: Zoom"
            }
            2 -> {
                pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
                "Video / Format: Stretch"
            }
            else -> {
                pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                "Video / Format: Fit (Original)"
            }
        }
        if (showToast) {
            showCenterHud(label)
        }
    }

    private fun cycleAudioOrSubtitleTrack() {
        val exo = player ?: return
        val options = mutableListOf<TrackChoice>()
        var idx = 1
        for (group in exo.currentTracks.groups) {
            if (group.type == C.TRACK_TYPE_AUDIO) {
                for (i in 0 until group.length) {
                    val fmt = group.getTrackFormat(i)
                    val lang = fmt.language?.takeIf { it.isNotBlank() && it != "und" }?.uppercase()
                    val lbl = fmt.label?.takeIf { it.isNotBlank() }
                    val name = listOfNotNull(lang, lbl).joinToString(" - ").ifEmpty { "Audio $idx" }
                    options.add(TrackChoice(group, i, name))
                    idx++
                }
            }
        }
        if (options.size <= 1) {
            showCenterHud("Subtitle / Audio: Default")
            return
        }
        audioTrackIndex = (audioTrackIndex + 1) % (options.size + 1)
        val builder = exo.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)

        if (audioTrackIndex < options.size) {
            val selected = options[audioTrackIndex]
            builder.setOverrideForType(
                TrackSelectionOverride(selected.group.mediaTrackGroup, selected.trackIndex)
            )
            showCenterHud("Audio: ${selected.label}")
        } else {
            showCenterHud("Audio: Auto")
        }
        exo.trackSelectionParameters = builder.build()
    }

    private fun toggleFavoriteCurrentChannel() {
        val ch = currentChannel ?: return
        if (favorites.contains(ch.url)) {
            favorites.remove(ch.url)
            showCenterHud("Removed from Favorites")
        } else {
            favorites.add(ch.url)
            showCenterHud("Added to Favorites")
        }
        prefs?.edit()?.putStringSet("favorites", favorites)?.apply()
        updateFavoriteMenuLabel()
        rebuildGroupButtons()
    }

    private fun updateFavoriteMenuLabel() {
        val ch = currentChannel
        val isFav = ch != null && favorites.contains(ch.url)
        menuItemAddFavorites?.text = if (isFav) "Remove from Favorites" else "Add to Favorites"
    }

    private fun showEditChannelDialog() {
        val ch = currentChannel ?: return
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val etName = EditText(this).apply {
            hint = "Channel name"
            setText(ch.name)
        }
        val etGroup = EditText(this).apply {
            hint = "Group"
            setText(ch.group)
        }
        val etUrl = EditText(this).apply {
            hint = "Stream URL"
            setText(ch.url)
        }
        container.addView(etName)
        container.addView(etGroup)
        container.addView(etUrl)

        AlertDialog.Builder(this)
            .setTitle("Edit channel")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val newName = etName.text.toString().trim().ifEmpty { ch.name }
                val newGroup = etGroup.text.toString().trim().ifEmpty { ch.group }
                val newUrl = normalizeUrl(etUrl.text.toString()).ifEmpty { ch.url }
                ch.name = newName
                ch.group = newGroup
                ch.url = newUrl
                rebuildGroupButtons()
                filterChannels(selectedGroup, etSearchChannel?.text?.toString().orEmpty())
                playChannel(ch)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showEpgDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val etEpg = EditText(this).apply {
            hint = "XMLTV EPG URL (.xml / .xml.gz)"
            setText(prefs?.getString("last_epg_url", "").orEmpty())
        }
        val tvSchedule = TextView(this).apply {
            setPadding(0, 20, 0, 0)
            textSize = 14f
            text = buildCurrentChannelScheduleText()
        }
        container.addView(etEpg)
        container.addView(tvSchedule)

        AlertDialog.Builder(this)
            .setTitle("EPG Program Guide")
            .setView(container)
            .setPositiveButton("Load EPG") { _, _ ->
                val url = normalizeUrl(etEpg.text.toString())
                prefs?.edit()?.putString("last_epg_url", url)?.apply()
                if (url.isNotEmpty()) {
                    loadEpgXmltv(url, notifyUser = true)
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openCastSettings() {
        try {
            startActivity(Intent(Settings.ACTION_CAST_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(this, "Google Cast / Wireless Display unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    private fun playChannel(channel: TvChannel) {
        currentChannel = channel
        tvTopMiniChannel?.text = channel.name.uppercase(Locale.getDefault())
        tvCenterChannelTitle?.text = channel.name
        tvPlaylistNameBadge?.text = activePlaylistLabel
        tvGroupNameBadge?.text = "▶ ${channel.group.uppercase(Locale.getDefault())}"
        tvCardChannelName?.text = channel.name
        tvCardChannelNumber?.text = channel.number.toString()

        updateFavoriteMenuLabel()
        updateCurrentChannelEpgLine()
        bufferingOverlay?.visibility = View.VISIBLE
        showMainHudTemporarily(4500L)

        val exo = player ?: return
        exo.setMediaItem(MediaItem.fromUri(channel.url))
        exo.prepare()
        exo.playWhenReady = true
    }

    private fun switchChannelByOffset(offset: Int) {
        if (visibleChannels.isEmpty()) return
        currentChannelIndex = (currentChannelIndex + offset + visibleChannels.size) % visibleChannels.size
        playChannel(visibleChannels[currentChannelIndex])
    }

    private fun loadM3uPlaylist(rawUrl: String, autoOpenDrawer: Boolean) {
        val playlistUrl = normalizeUrl(rawUrl)
        if (playlistUrl.isEmpty()) return
        activePlaylistLabel = playlistUrl.substringBefore('?').substringAfterLast('/').ifEmpty { "playlist.m3u" }

        Thread {
            try {
                val conn = (URL(playlistUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 20000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "VLC/3.0.20 LibVLC/3.0.20")
                }
                conn.connect()
                if (conn.responseCode !in 200..299) {
                    throw Exception("HTTP ${conn.responseCode}")
                }

                val parsed = mutableListOf<TvChannel>()
                var pendingName: String? = null
                var pendingGroup = "GENERAL"
                var pendingTvgId = ""
                var pendingTvgName = ""
                var discoveredEpg: String? = null

                BufferedReader(InputStreamReader(conn.inputStream, "UTF-8")).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        val trimmed = line.trim().removePrefix("\uFEFF")
                        if (trimmed.startsWith("#EXTM3U", ignoreCase = true)) {
                            discoveredEpg = extractAttribute(trimmed, "x-tvg-url")
                                ?: extractAttribute(trimmed, "url-tvg")
                        } else if (trimmed.startsWith("#EXTINF:", ignoreCase = true)) {
                            pendingGroup = extractAttribute(trimmed, "group-title") ?: "GENERAL"
                            pendingTvgId = extractAttribute(trimmed, "tvg-id").orEmpty()
                            pendingTvgName = extractAttribute(trimmed, "tvg-name").orEmpty()
                            val commaIdx = trimmed.lastIndexOf(',')
                            pendingName = if (commaIdx != -1 && commaIdx + 1 < trimmed.length) {
                                trimmed.substring(commaIdx + 1).trim().ifEmpty { null }
                            } else {
                                null
                            }
                        } else if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                            val streamUrl = if (trimmed.contains("://")) {
                                trimmed
                            } else {
                                "${playlistUrl.substringBeforeLast('/')}/${trimmed.removePrefix("/")}"
                            }
                            val num = parsed.size + 1
                            parsed.add(
                                TvChannel(
                                    number = num,
                                    name = pendingName ?: "Channel $num",
                                    group = pendingGroup,
                                    url = streamUrl,
                                    tvgId = pendingTvgId,
                                    tvgName = pendingTvgName
                                )
                            )
                            pendingName = null
                            pendingGroup = "GENERAL"
                            pendingTvgId = ""
                            pendingTvgName = ""
                        }
                        line = reader.readLine()
                    }
                }
                conn.disconnect()

                if (parsed.isEmpty()) {
                    parsed.add(TvChannel(1, activePlaylistLabel, "GENERAL", playlistUrl))
                }

                runOnUiThread {
                    allChannels.clear()
                    allChannels.addAll(parsed)
                    selectedGroup = "ALL"
                    rebuildGroupButtons()
                    filterChannels("ALL", "")
                    currentChannelIndex = 0
                    playChannel(parsed.first())
                    if (autoOpenDrawer && parsed.size > 1) {
                        openChannelsDrawer()
                    }
                    if (!discoveredEpg.isNullOrBlank() && epgMap.isEmpty()) {
                        loadEpgXmltv(normalizeUrl(discoveredEpg!!), notifyUser = false)
                    }
                }
            } catch (ex: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Playlist load failed: ${ex.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun rebuildGroupButtons() {
        val row = groupsRow ?: return
        row.removeAllViews()
        val groups = buildList {
            add("ALL")
            if (favorites.isNotEmpty()) add("FAV")
            addAll(allChannels.map { it.group }.distinct())
        }
        for (grp in groups) {
            val btn = Button(this).apply {
                text = when (grp) {
                    "ALL" -> "All"
                    "FAV" -> "★ Favorites"
                    else -> grp
                }
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(Color.WHITE)
                setBackgroundColor(
                    if (grp == selectedGroup) Color.parseColor("#0E7490")
                    else Color.parseColor("#22FFFFFF")
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    38
                ).apply { rightMargin = 8 }
                setOnClickListener {
                    selectedGroup = grp
                    rebuildGroupButtons()
                    filterChannels(grp, etSearchChannel?.text?.toString().orEmpty())
                }
            }
            row.addView(btn)
        }
    }

    private fun filterChannels(group: String, query: String) {
        val byGroup = when (group) {
            "ALL" -> allChannels
            "FAV" -> allChannels.filter { favorites.contains(it.url) }
            else -> allChannels.filter { it.group == group }
        }
        val q = query.trim()
        visibleChannels = if (q.isEmpty()) {
            byGroup
        } else {
            byGroup.filter { it.name.contains(q, ignoreCase = true) || it.number.toString() == q }
        }
        val labels = visibleChannels.map { ch ->
            val favMark = if (favorites.contains(ch.url)) " ★" else ""
            "${ch.number}   ${ch.name}$favMark"
        }
        lvChannels?.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, labels)
    }

    private fun loadEpgXmltv(epgUrl: String, notifyUser: Boolean) {
        Thread {
            try {
                val conn = (URL(epgUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 15000
                    instanceFollowRedirects = true
                    setRequestProperty("Accept-Encoding", "gzip, identity")
                }
                conn.connect()
                if (conn.responseCode !in 200..299) throw Exception("HTTP ${conn.responseCode}")

                val isGzip = epgUrl.substringBefore('?').endsWith(".gz", ignoreCase = true) ||
                    (conn.contentEncoding?.contains("gzip", ignoreCase = true) == true)
                val stream = if (isGzip) GZIPInputStream(conn.inputStream) else conn.inputStream

                val result = mutableMapOf<String, MutableList<EpgItem>>()
                val parser = XmlPullParserFactory.newInstance().newPullParser()
                parser.setInput(InputStreamReader(stream, "UTF-8"))

                var event = parser.eventType
                var chId = ""
                var start = 0L
                var stop = 0L
                var title = ""
                var inProg = false
                var inTitle = false

                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> when (parser.name.lowercase(Locale.ROOT)) {
                            "programme" -> {
                                inProg = true
                                chId = parser.getAttributeValue(null, "channel").orEmpty()
                                start = parseXmltvTime(parser.getAttributeValue(null, "start"))
                                stop = parseXmltvTime(parser.getAttributeValue(null, "stop"))
                                title = ""
                            }
                            "title" -> if (inProg) inTitle = true
                        }
                        XmlPullParser.TEXT -> if (inProg && inTitle && title.isEmpty()) {
                            title = parser.text?.trim().orEmpty()
                        }
                        XmlPullParser.END_TAG -> when (parser.name.lowercase(Locale.ROOT)) {
                            "title" -> inTitle = false
                            "programme" -> {
                                val key = normalizeKey(chId)
                                if (inProg && key.isNotEmpty() && title.isNotEmpty() && start > 0L) {
                                    val end = if (stop > start) stop else start + 3600_000L
                                    result.getOrPut(key) { mutableListOf() }
                                        .add(EpgItem(chId, start, end, title))
                                }
                                inProg = false
                            }
                        }
                    }
                    event = parser.next()
                }
                stream.close()
                conn.disconnect()

                val sorted = result.mapValues { (_, list) -> list.sortedBy { it.startMillis } }
                runOnUiThread {
                    epgMap = sorted
                    updateCurrentChannelEpgLine()
                    if (notifyUser) {
                        showCenterHud("EPG loaded (${sorted.size} channels)")
                    }
                }
            } catch (_: Exception) {
                if (notifyUser) {
                    runOnUiThread { showCenterHud("Failed to load EPG") }
                }
            }
        }.start()
    }

    private fun updateCurrentChannelEpgLine() {
        val programs = findProgramsForCurrentChannel()
        if (programs.isEmpty()) {
            tvCardEpgLine?.visibility = View.GONE
            return
        }
        val now = System.currentTimeMillis()
        val cur = programs.firstOrNull { now in it.startMillis until it.stopMillis }
            ?: programs.firstOrNull { it.stopMillis > now }
        if (cur != null) {
            val range = "${clockFormat.format(Date(cur.startMillis))} - ${clockFormat.format(Date(cur.stopMillis))}"
            tvCardEpgLine?.text = "$range  ${cur.title}"
            tvCardEpgLine?.visibility = View.VISIBLE
        } else {
            tvCardEpgLine?.visibility = View.GONE
        }
    }

    private fun buildCurrentChannelScheduleText(): String {
        val programs = findProgramsForCurrentChannel()
        if (programs.isEmpty()) return "No EPG data for current channel."
        val now = System.currentTimeMillis()
        return programs.filter { it.stopMillis >= now }.take(6).joinToString("\n") {
            "${clockFormat.format(Date(it.startMillis))} - ${it.title}"
        }.ifEmpty { "No upcoming programs." }
    }

    private fun findProgramsForCurrentChannel(): List<EpgItem> {
        val ch = currentChannel ?: return emptyList()
        if (epgMap.isEmpty()) return emptyList()
        val keys = listOf(ch.tvgId, ch.tvgName, ch.name).map { normalizeKey(it) }.filter { it.isNotEmpty() }
        return keys.firstNotNullOfOrNull { epgMap[it] } ?: emptyList()
    }

    private fun parseXmltvTime(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val parts = raw.trim().split(Regex("\\s+"))
        val digits = parts.firstOrNull().orEmpty().filter { it.isDigit() }
        val tz = parts.getOrNull(1).orEmpty()
        val (pattern, value) = when {
            digits.length >= 14 -> "yyyyMMddHHmmss" to digits.substring(0, 14)
            digits.length >= 12 -> "yyyyMMddHHmm" to digits.substring(0, 12)
            else -> return 0L
        }
        return try {
            SimpleDateFormat(pattern, Locale.US).apply {
                if (tz.isNotEmpty()) {
                    timeZone = TimeZone.getTimeZone(if (tz.startsWith("+") || tz.startsWith("-")) "GMT$tz" else tz)
                }
            }.parse(value)?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    private fun extractAttribute(line: String, attr: String): String? {
        return Regex("""$attr="([^"]*)"""", RegexOption.IGNORE_CASE)
            .find(line)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun normalizeUrl(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        return if (t.contains("://")) t else "https://$t"
    }

    private fun normalizeKey(raw: String): String {
        return Normalizer.normalize(raw, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "")
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val width = resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(1f)
        val height = resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)

        if (rightOptionsMenu?.visibility == View.VISIBLE) {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN && ev.x < width - 340f * resources.displayMetrics.density) {
                closeRightMenu()
                showMainHudTemporarily(3500L)
                return true
            }
            return super.dispatchTouchEvent(ev)
        }

        if (leftChannelsDrawer?.visibility == View.VISIBLE) {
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
                if (abs(dx) > 20f || abs(dy) > 20f) movedDuringGesture = true

                // Swipe from left edge -> open Programs / Channels drawer
                if (gestureMode == null && gestureStartX <= 72f && dx > 50f && abs(dx) > abs(dy) * 1.2f) {
                    gestureMode = "left_drawer"
                    openChannelsDrawer()
                    return true
                }
                // Swipe from right edge -> open Right Options Menu (screenshot 5318)
                if (gestureMode == null && gestureStartX >= width - 72f && dx < -50f && abs(dx) > abs(dy) * 1.2f) {
                    gestureMode = "right_menu"
                    openRightMenu()
                    return true
                }
                if (gestureMode == null && abs(dy) > 28f && abs(dy) > abs(dx)) {
                    gestureMode = if (gestureStartX >= width * 0.5f) "volume" else "brightness"
                }
                if (gestureMode == "volume") {
                    val steps = ((dy / (height * 0.5f)) * maxVolume).toInt()
                    val vol = (startVolume + steps).coerceIn(0, maxVolume)
                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, vol, 0)
                    showCenterHud("Volume: ${(vol * 100) / maxVolume}%")
                    return true
                } else if (gestureMode == "brightness") {
                    val attrs = window.attributes
                    val base = if (attrs.screenBrightness in 0f..1f) attrs.screenBrightness else 0.5f
                    val next = (base + dy / (height * 0.5f)).coerceIn(0.05f, 1.0f)
                    attrs.screenBrightness = next
                    window.attributes = attrs
                    showCenterHud("Brightness: ${(next * 100).toInt()}%")
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (gestureMode == null && !movedDuringGesture) {
                    if (mainHudOverlay?.visibility == View.VISIBLE) {
                        openRightMenu()
                    } else {
                        showMainHudTemporarily(4500L)
                    }
                }
                gestureMode = null
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (rightOptionsMenu?.visibility == View.VISIBLE) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    highlightMenuIndex((activeMenuIndex + 1) % rightMenuButtons.size)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    highlightMenuIndex((activeMenuIndex - 1 + rightMenuButtons.size) % rightMenuButtons.size)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    rightMenuButtons.getOrNull(activeMenuIndex)?.performClick()
                    return true
                }
                KeyEvent.KEYCODE_BACK -> {
                    closeRightMenu()
                    showMainHudTemporarily(3500L)
                    return true
                }
            }
        } else {
            when (keyCode) {
                KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    openRightMenu()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    openChannelsDrawer()
                    return true
                }
                KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_DPAD_UP -> {
                    switchChannelByOffset(-1)
                    return true
                }
                KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_DPAD_DOWN -> {
                    switchChannelByOffset(1)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun showCenterHud(msg: String) {
        tvCenterHud?.text = msg
        tvCenterHud?.visibility = View.VISIBLE
        uiHandler.removeCallbacks(hideCenterHudRunnable)
        uiHandler.postDelayed(hideCenterHudRunnable, 1200L)
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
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
    }

    override fun onStop() {
        super.onStop()
        player?.playWhenReady = false
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
    }
}
