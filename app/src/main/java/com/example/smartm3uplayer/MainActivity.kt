package com.example.smartm3uplayer

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.LruCache
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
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
    val tvgName: String = "",
    val logoUrl: String = "",
    val userAgent: String = "",
    val referer: String = ""
)

data class SavedPlaylist(
    val name: String,
    val source: String,
    val isLocal: Boolean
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

    companion object {
        const val DEFAULT_EPG_URL = "http://iptvx.one/epg/epg.xml.gz"
        const val DEFAULT_USER_AGENT = "VLC/3.0.20 LibVLC/3.0.20"
        const val FALLBACK_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"

        const val LANG_RO = "ro"
        const val LANG_EN = "en"
        const val LANG_RU = "ru"
    }

    private var player: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null
    private var playerView: PlayerView? = null
    private var retryStage: Int = 0
    private var uiLang: String = LANG_RO

    private var bufferingOverlay: LinearLayout? = null
    private var tvCenterChannelTitle: TextView? = null
    private var ivCenterChannelLogo: ImageView? = null

    private var topLeftStreamStats: LinearLayout? = null
    private var tvTopMiniChannel: TextView? = null
    private var ivTopMiniLogo: ImageView? = null
    private var tvCodecInfo: TextView? = null
    private var tvResolutionInfo: TextView? = null

    private var tvTopClock: TextView? = null
    private var mainHudOverlay: FrameLayout? = null
    private var tvPlaylistNameBadge: TextView? = null
    private var tvGroupNameBadge: TextView? = null
    private var ivCardChannelLogo: ImageView? = null
    private var tvCardChannelName: TextView? = null
    private var tvCardChannelNumber: TextView? = null
    private var cardEpgBox: LinearLayout? = null
    private var tvCardEpgTimes: TextView? = null
    private var tvCardEpgLine: TextView? = null
    private var pbCardEpgProgress: ProgressBar? = null
    private var btnPlaybackControls: Button? = null

    private var playbackTransportBar: LinearLayout? = null
    private var btnPrevChannel: Button? = null
    private var btnPlayPause: Button? = null
    private var btnNextChannel: Button? = null
    private var btnCloseTransport: Button? = null

    private var rightMenuScroll: ScrollView? = null
    private var rightOptionsMenu: LinearLayout? = null
    private var menuItemPlaylists: Button? = null
    private var rightPlaylistsBox: LinearLayout? = null
    private var btnRightAddPlaylist: Button? = null
    private var rightSavedPlaylistsList: LinearLayout? = null

    private var menuItemSubtitleAudio: Button? = null
    private var menuItemVideoFormat: Button? = null
    private var menuItemLanguage: Button? = null
    private var menuItemAddFavorites: Button? = null
    private var menuItemEditChannel: Button? = null
    private var menuItemEpg: Button? = null
    private var menuItemEpgSettings: Button? = null
    private var menuItemPlaybackControls: Button? = null
    private var menuItemGoogleCast: Button? = null
    private var rightMenuButtons: List<Button> = emptyList()
    private var activeMenuIndex: Int = 0

    private var leftChannelsDrawer: LinearLayout? = null
    private var btnCloseChannelsDrawer: Button? = null
    private var etSearchChannel: EditText? = null
    private var groupsRow: LinearLayout? = null
    private var lvChannels: ListView? = null

    private var tvCenterHud: TextView? = null

    private var prefs: SharedPreferences? = null
    private var audioManager: AudioManager? = null
    private var maxVolume = 15
    private var startVolume = 0
    private var startBrightness = 0.7f
    private var gestureStartX = 0f
    private var gestureStartY = 0f
    private var gestureMode: String? = null
    private var movedDuringGesture = false

    private var pendingDialogNameInput: EditText? = null
    private var pendingDialogUrlInput: EditText? = null

    private val uiHandler = Handler(Looper.getMainLooper())
    private val clockFormat: SimpleDateFormat
        get() = SimpleDateFormat("HH:mm", Locale.getDefault()).apply {
            timeZone = TimeZone.getDefault()
        }

    private val logoMemoryCache = object : LruCache<String, Bitmap>(80) {}
    private val logoDiskDir: File by lazy { File(cacheDir, "channel_logos").apply { mkdirs() } }

    private val clockRunnable = object : Runnable {
        override fun run() {
            tvTopClock?.text = clockFormat.format(Date())
            updateCurrentChannelEpgLine()
            syncClockVisibility()
            uiHandler.postDelayed(this, 15000L)
        }
    }

    private val hideCenterHudRunnable = Runnable { tvCenterHud?.visibility = View.GONE }
    private val hideMainHudRunnable = Runnable {
        if (!isAnyDrawerOrMenuOpen()) {
            mainHudOverlay?.visibility = View.GONE
            syncClockVisibility()
            hideSystemBars()
        }
    }

    private val allChannels = mutableListOf<TvChannel>()
    private var visibleChannels: List<TvChannel> = emptyList()
    private val favorites = mutableSetOf<String>()
    private val savedPlaylists = mutableListOf<SavedPlaylist>()
    private var epgMap: Map<String, List<EpgItem>> = emptyMap()

    // EPG configuration states
    private var epgBaseUrl: String = DEFAULT_EPG_URL
    private var epgAutoLoadFromPlaylist: Boolean = true
    private var epgShowOnChannelCard: Boolean = true
    private var epgFuzzyMatching: Boolean = true
    private var epgOffsetHours: Int = 0
    private var epgProgramLimit: Int = 8
    private var epgCustomUserAgent: String = DEFAULT_USER_AGENT
    private var epgCustomReferer: String = ""

    private var activePlaylistSource: String = ""
    private var activePlaylistLabel: String = "No playlist"
    private var activeEpgUrls: List<String> = listOf(DEFAULT_EPG_URL)
    private var epgStatusMessage: String = "Ready ($DEFAULT_EPG_URL)"
    private var selectedGroup: String = "ALL"
    private var currentChannel: TvChannel? = null
    private var currentChannelIndex: Int = 0
    private var formatModeIndex: Int = 0
    private var audioTrackIndex: Int = 0

    private val pickLocalPlaylistLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                }
                val fileName = resolveUriDisplayName(uri)
                val typedName = pendingDialogNameInput?.text?.toString()?.trim().orEmpty().ifEmpty { fileName }
                pendingDialogNameInput?.setText(typedName)
                pendingDialogUrlInput?.setText(uri.toString())

                val saved = upsertSavedPlaylist(typedName, uri.toString(), isLocal = true)
                renderSavedPlaylists()
                closeRightMenu()
                activatePlaylist(saved, restoreLastChannel = false)
            }
        }

    private fun tr(key: String, vararg args: Any): String {
        val roMap = mapOf(
            "no_playlist" to "Fără playlist",
            "no_channel" to "Niciun canal încărcat",
            "general" to "GENERAL",
            "all_channels" to "Toate (%d)",
            "favorites_group" to "★ Favorite (%d)",
            "no_saved_playlists" to "Nu ai playlisturi salvate",
            "delete_btn" to "🗑 Șterge",
            "delete_title" to "Șterge playlist",
            "delete_msg" to "Sigur vrei să ștergi playlistul \"%s\"?",
            "cancel" to "Anulează",
            "playlist_deleted" to "Playlist șters: %s",
            "add_playlist_title" to "Adaugă playlist",
            "playlist_name_hint" to "Nume playlist (opțional)",
            "playlist_url_hint" to "URL M3U / M3U8...",
            "choose_local_file" to "Alege fișier M3U local",
            "save_and_load" to "Salvează și încarcă",
            "enter_url_or_file" to "Introdu un URL sau alege un fișier local",
            "no_channels_found" to "Nu s-au găsit canale în playlist",
            "playlist_error" to "Eroare playlist: %s",
            "lang_menu" to "Limbă: %s",
            "lang_dialog_title" to "Limbă interfață / Language / Язык",
            "lang_changed" to "Limbă: %s",
            "paused" to "Pauză",
            "playing" to "Redare",
            "play_btn" to "▶ Play",
            "pause_btn" to "⏸ Pauză",
            "playback_controls" to "Controale redare",
            "menu_playlists" to "Playlisturi",
            "menu_audio" to "Audio / Subtitrări",
            "menu_video_format" to "Format video",
            "menu_add_fav" to "Adaugă la Favorite",
            "menu_rem_fav" to "Scoate din Favorite",
            "menu_edit_ch" to "Editează canal",
            "menu_epg" to "Ghid TV (EPG)",
            "menu_epg_settings" to "Setări EPG",
            "menu_playback" to "Controale redare",
            "menu_cast" to "Google Cast",
            "add_playlist_btn" to "+ Adaugă playlist",
            "search_hint" to "Caută canal...",
            "video_zoom" to "Format video: Zoom",
            "video_stretch" to "Format video: Întins",
            "video_fit" to "Format video: Original (Fit)",
            "audio_none" to "Audio / Subtitrări: Indisponibil",
            "audio_track" to "Audio: %s",
            "audio_auto" to "Audio: Auto",
            "added_fav" to "Adăugat la Favorite",
            "removed_fav" to "Scos din Favorite",
            "edit_ch_title" to "Editează canal",
            "ch_name_hint" to "Nume canal",
            "ch_group_hint" to "Grup",
            "ch_url_hint" to "URL stream",
            "save" to "Salvează",
            "cast_unavail" to "Google Cast / Wireless Display indisponibil",
            "stream_error" to "Eroare: %s",
            "retrying_stream" to "Reîncerc conectarea la stream...",
            "audio_fallback_no_sound" to "Codec audio nesuportat — redare doar video",
            "volume_hud" to "Volum: %d%%",
            "brightness_hud" to "Luminozitate: %d%%"
        )
        val enMap = mapOf(
            "no_playlist" to "No playlist",
            "no_channel" to "No channel loaded",
            "general" to "GENERAL",
            "all_channels" to "All (%d)",
            "favorites_group" to "★ Favorites (%d)",
            "no_saved_playlists" to "No saved playlists",
            "delete_btn" to "🗑 Delete",
            "delete_title" to "Delete playlist",
            "delete_msg" to "Delete playlist \"%s\"?",
            "cancel" to "Cancel",
            "playlist_deleted" to "Playlist deleted: %s",
            "add_playlist_title" to "Add Playlist",
            "playlist_name_hint" to "Playlist name (optional)",
            "playlist_url_hint" to "M3U / M3U8 URL...",
            "choose_local_file" to "Choose local M3U file",
            "save_and_load" to "Save & Load",
            "enter_url_or_file" to "Enter URL or pick a local file",
            "no_channels_found" to "No channels found in playlist",
            "playlist_error" to "Playlist error: %s",
            "lang_menu" to "Language: %s",
            "lang_dialog_title" to "Interface Language / Limbă / Язык",
            "lang_changed" to "Language: %s",
            "paused" to "Paused",
            "playing" to "Playing",
            "play_btn" to "▶ Play",
            "pause_btn" to "⏸ Pause",
            "playback_controls" to "Playback controls",
            "menu_playlists" to "Playlists",
            "menu_audio" to "Subtitle / Audio",
            "menu_video_format" to "Video / Format",
            "menu_add_fav" to "Add to Favorites",
            "menu_rem_fav" to "Remove from Favorites",
            "menu_edit_ch" to "Edit channel",
            "menu_epg" to "EPG Guide",
            "menu_epg_settings" to "EPG Settings",
            "menu_playback" to "Playback controls",
            "menu_cast" to "Google Cast",
            "add_playlist_btn" to "+ Add playlist",
            "search_hint" to "Search channel...",
            "video_zoom" to "Video / Format: Zoom",
            "video_stretch" to "Video / Format: Stretch",
            "video_fit" to "Video / Format: Fit (Original)",
            "audio_none" to "Subtitle / Audio: None",
            "audio_track" to "Audio: %s",
            "audio_auto" to "Audio: Auto",
            "added_fav" to "Added to Favorites",
            "removed_fav" to "Removed from Favorites",
            "edit_ch_title" to "Edit channel",
            "ch_name_hint" to "Channel name",
            "ch_group_hint" to "Group",
            "ch_url_hint" to "Stream URL",
            "save" to "Save",
            "cast_unavail" to "Google Cast / Wireless Display unavailable",
            "stream_error" to "Error: %s",
            "retrying_stream" to "Retrying stream connection...",
            "audio_fallback_no_sound" to "Unsupported audio codec — playing video only",
            "volume_hud" to "Volume: %d%%",
            "brightness_hud" to "Brightness: %d%%"
        )
        val ruMap = mapOf(
            "no_playlist" to "Нет плейлиста",
            "no_channel" to "Канал не выбран",
            "general" to "ОБЩИЕ",
            "all_channels" to "Все (%d)",
            "favorites_group" to "★ Избранное (%d)",
            "no_saved_playlists" to "Нет сохранённых плейлистов",
            "delete_btn" to "🗑 Удалить",
            "delete_title" to "Удалить плейлист",
            "delete_msg" to "Удалить плейлист \"%s\"?",
            "cancel" to "Отмена",
            "playlist_deleted" to "Плейлист удалён: %s",
            "add_playlist_title" to "Добавить плейлист",
            "playlist_name_hint" to "Название плейлиста (необязательно)",
            "playlist_url_hint" to "Ссылка M3U / M3U8...",
            "choose_local_file" to "Выбрать локальный M3U файл",
            "save_and_load" to "Сохранить и открыть",
            "enter_url_or_file" to "Введите ссылку или выберите файл",
            "no_channels_found" to "Каналы в плейлисте не найдены",
            "playlist_error" to "Ошибка плейлиста: %s",
            "lang_menu" to "Язык: %s",
            "lang_dialog_title" to "Язык интерфейса / Language / Limbă",
            "lang_changed" to "Язык: %s",
            "paused" to "Пауза",
            "playing" to "Воспроизведение",
            "play_btn" to "▶ Play",
            "pause_btn" to "⏸ Пауза",
            "playback_controls" to "Управление",
            "menu_playlists" to "Плейлисты",
            "menu_audio" to "Аудио / Субтитры",
            "menu_video_format" to "Формат видео",
            "menu_add_fav" to "В избранное",
            "menu_rem_fav" to "Убрать из избранного",
            "menu_edit_ch" to "Изменить канал",
            "menu_epg" to "Телепрограмма (EPG)",
            "menu_epg_settings" to "Настройки EPG",
            "menu_playback" to "Управление",
            "menu_cast" to "Google Cast",
            "add_playlist_btn" to "+ Добавить плейлист",
            "search_hint" to "Поиск канала...",
            "video_zoom" to "Формат видео: Zoom",
            "video_stretch" to "Формат видео: Растянуть",
            "video_fit" to "Формат видео: Оригинал (Fit)",
            "audio_none" to "Аудио / Субтитры: Нет",
            "audio_track" to "Аудио: %s",
            "audio_auto" to "Аудио: Авто",
            "added_fav" to "Добавлено в избранное",
            "removed_fav" to "Удалено из избранного",
            "edit_ch_title" to "Изменить канал",
            "ch_name_hint" to "Название канала",
            "ch_group_hint" to "Группа",
            "ch_url_hint" to "Ссылка потока",
            "save" to "Сохранить",
            "cast_unavail" to "Google Cast / Wireless Display недоступен",
            "stream_error" to "Ошибка: %s",
            "retrying_stream" to "Повторное подключение к потоку...",
            "audio_fallback_no_sound" to "Аудиокодек не поддерживается — только видео",
            "volume_hud" to "Громкость: %d%%",
            "brightness_hud" to "Яркость: %d%%"
        )

        val table = when (uiLang) {
            LANG_EN -> enMap
            LANG_RU -> ruMap
            else -> roMap
        }
        val template = table[key] ?: enMap[key] ?: key
        return if (args.isEmpty()) template else String.format(Locale.getDefault(), template, *args)
    }

    private fun applyUiLanguage() {
        btnPlaybackControls?.text = tr("playback_controls")
        menuItemPlaylists?.text = tr("menu_playlists")
        btnRightAddPlaylist?.text = tr("add_playlist_btn")
        menuItemSubtitleAudio?.text = tr("menu_audio")
        menuItemVideoFormat?.text = tr("menu_video_format")
        updateLanguageMenuLabel()
        updateFavoriteMenuLabel()
        menuItemEditChannel?.text = tr("menu_edit_ch")
        menuItemEpg?.text = tr("menu_epg")
        menuItemEpgSettings?.text = tr("menu_epg_settings")
        menuItemPlaybackControls?.text = tr("menu_playback")
        menuItemGoogleCast?.text = tr("menu_cast")
        etSearchChannel?.hint = tr("search_hint")

        if (currentChannel == null) {
            tvCardChannelName?.text = tr("no_channel")
            tvGroupNameBadge?.text = "▶ ${tr("general")}"
        }
        renderSavedPlaylists()
        rebuildGroupButtons()
        filterChannels(selectedGroup, etSearchChannel?.text?.toString().orEmpty())
    }

    private fun currentLanguageDisplayName(): String = when (uiLang) {
        LANG_EN -> "English"
        LANG_RU -> "Русский"
        else -> "Română"
    }

    private fun updateLanguageMenuLabel() {
        menuItemLanguage?.text = tr("lang_menu", currentLanguageDisplayName())
    }

    private fun showLanguageSelectorDialog() {
        val codes = listOf(LANG_RO, LANG_EN, LANG_RU)
        val labels = arrayOf("Română", "English", "Русский")
        val checkedIdx = codes.indexOf(uiLang).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle(tr("lang_dialog_title"))
            .setSingleChoiceItems(labels, checkedIdx) { dialog, which ->
                uiLang = codes.getOrElse(which) { LANG_RO }
                prefs?.edit()?.putString("ui_lang", uiLang)?.apply()
                applyUiLanguage()
                dialog.dismiss()
                showCenterHud(tr("lang_changed", currentLanguageDisplayName()))
            }
            .setNegativeButton(tr("cancel"), null)
            .show()
    }

    private fun syncClockVisibility() {
        val shouldShow = mainHudOverlay?.visibility == View.VISIBLE || isAnyDrawerOrMenuOpen()
        tvTopClock?.visibility = if (shouldShow) View.VISIBLE else View.GONE
        if (shouldShow) {
            tvTopClock?.text = clockFormat.format(Date())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        setContentView(R.layout.activity_main)
        hideSystemBars()

        prefs = getSharedPreferences("tv_online_clean_prefs", Context.MODE_PRIVATE)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        maxVolume = (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)

        val savedBrightness = prefs?.getFloat("screen_brightness", 0.7f)?.coerceIn(0.05f, 1.0f) ?: 0.7f
        val attrs = window.attributes
        attrs.screenBrightness = savedBrightness
        window.attributes = attrs

        loadEpgSettingsFromPrefs()
        uiLang = prefs?.getString("ui_lang", LANG_RO)?.takeIf { it in listOf(LANG_RO, LANG_EN, LANG_RU) } ?: LANG_RO

        bindViews()
        initPlayer()
        setupListeners()

        favorites.addAll(prefs?.getStringSet("favorites", emptySet()).orEmpty())
        loadSavedPlaylistsFromPrefs()
        applyUiLanguage()

        formatModeIndex = prefs?.getInt("format_mode", 0) ?: 0
        applyVideoFormat(formatModeIndex, showToast = false)

        uiHandler.post(clockRunnable)
        showMainHudTemporarily(4500L)

        val savedEpgUrls = prefs?.getStringSet("saved_epg_urls", emptySet()).orEmpty()
        activeEpgUrls = buildList {
            add(epgBaseUrl)
            if (epgAutoLoadFromPlaylist) {
                addAll(savedEpgUrls)
            }
        }.distinct()
        loadEpgFromUrls(activeEpgUrls)

        val lastSource = prefs?.getString("active_playlist_source", "").orEmpty()
        if (lastSource.isNotBlank()) {
            val match = savedPlaylists.firstOrNull { it.source == lastSource }
                ?: SavedPlaylist(
                    name = derivePlaylistLabel(lastSource),
                    source = lastSource,
                    isLocal = lastSource.startsWith("content://", ignoreCase = true)
                )
            activatePlaylist(match, restoreLastChannel = true)
        } else {
            rightPlaylistsBox?.visibility = View.VISIBLE
            openRightMenu()
        }
    }

    private fun loadEpgSettingsFromPrefs() {
        val p = prefs ?: return
        epgBaseUrl = p.getString("epg_base_url", DEFAULT_EPG_URL)?.trim().orEmpty().ifEmpty { DEFAULT_EPG_URL }
        epgAutoLoadFromPlaylist = p.getBoolean("epg_auto_playlist", true)
        epgShowOnChannelCard = p.getBoolean("epg_show_card", true)
        epgFuzzyMatching = p.getBoolean("epg_fuzzy_match", true)
        epgOffsetHours = p.getInt("epg_offset_hours", 0).coerceIn(-12, 12)
        epgProgramLimit = p.getInt("epg_program_limit", 8).coerceIn(3, 25)
        epgCustomUserAgent = p.getString("epg_user_agent", DEFAULT_USER_AGENT)?.trim().orEmpty().ifEmpty { DEFAULT_USER_AGENT }
        epgCustomReferer = p.getString("epg_referer", "")?.trim().orEmpty()
    }

    private fun saveEpgSettingsToPrefs() {
        prefs?.edit()
            ?.putString("epg_base_url", epgBaseUrl)
            ?.putBoolean("epg_auto_playlist", epgAutoLoadFromPlaylist)
            ?.putBoolean("epg_show_card", epgShowOnChannelCard)
            ?.putBoolean("epg_fuzzy_match", epgFuzzyMatching)
            ?.putInt("epg_offset_hours", epgOffsetHours)
            ?.putInt("epg_program_limit", epgProgramLimit)
            ?.putString("epg_user_agent", epgCustomUserAgent)
            ?.putString("epg_referer", epgCustomReferer)
            ?.apply()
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
        tvPlaylistNameBadge = findViewById(R.id.tvPlaylistNameBadge)
        tvPlaylistNameBadge?.visibility = View.GONE
        tvGroupNameBadge = findViewById(R.id.tvGroupNameBadge)
        tvCardChannelName = findViewById(R.id.tvCardChannelName)
        tvCardChannelNumber = findViewById(R.id.tvCardChannelNumber)
        tvCardEpgLine = findViewById(R.id.tvCardEpgLine)
        btnPlaybackControls = findViewById(R.id.btnPlaybackControls)

        if (tvCardChannelName != null) {
            val parentRow = tvCardChannelName?.parent as? ViewGroup
            if (parentRow != null && ivCardChannelLogo == null) {
                val logoView = ImageView(this).apply {
                    id = View.generateViewId()
                    layoutParams = LinearLayout.LayoutParams(dp(56), dp(36)).apply {
                        leftMargin = dp(10)
                    }
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    visibility = View.GONE
                }
                parentRow.addView(logoView)
                ivCardChannelLogo = logoView
            }

            val cardContainer = parentRow?.parent as? ViewGroup
            if (cardContainer != null && cardEpgBox == null) {
                val box = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    visibility = View.GONE
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(6) }
                }
                val timesTv = TextView(this).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    setTextColor(Color.parseColor("#CBD5E1"))
                }
                val progBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = 0
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(4)
                    ).apply { topMargin = dp(3); bottomMargin = dp(3) }
                }
                box.addView(timesTv)
                if (tvCardEpgLine != null) {
                    (tvCardEpgLine?.parent as? ViewGroup)?.removeView(tvCardEpgLine)
                    tvCardEpgLine?.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    tvCardEpgLine?.setTextColor(Color.WHITE)
                    box.addView(tvCardEpgLine)
                }
                box.addView(progBar)
                cardContainer.addView(box)

                cardEpgBox = box
                tvCardEpgTimes = timesTv
                pbCardEpgProgress = progBar
            }
        }

        if (tvTopMiniChannel != null) {
            val topParent = tvTopMiniChannel?.parent as? ViewGroup
            if (topParent != null && ivTopMiniLogo == null) {
                val topLogo = ImageView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(36), dp(24)).apply {
                        leftMargin = dp(6)
                    }
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    visibility = View.GONE
                }
                topParent.addView(topLogo)
                ivTopMiniLogo = topLogo
            }
        }

        if (tvCenterChannelTitle != null) {
            val centerParent = tvCenterChannelTitle?.parent as? ViewGroup
            if (centerParent != null && ivCenterChannelLogo == null) {
                val centerLogo = ImageView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(44), dp(30)).apply {
                        leftMargin = dp(8)
                    }
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    visibility = View.GONE
                }
                centerParent.addView(centerLogo)
                ivCenterChannelLogo = centerLogo
            }
        }

        playbackTransportBar = findViewById(R.id.playbackTransportBar)
        btnPrevChannel = findViewById(R.id.btnPrevChannel)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnNextChannel = findViewById(R.id.btnNextChannel)
        btnCloseTransport = findViewById(R.id.btnCloseTransport)

        rightMenuScroll = findViewById(R.id.rightMenuScroll)
        rightOptionsMenu = findViewById(R.id.rightOptionsMenu)
        menuItemPlaylists = findViewById(R.id.menuItemPlaylists)
        rightPlaylistsBox = findViewById(R.id.rightPlaylistsBox)
        btnRightAddPlaylist = findViewById(R.id.btnRightAddPlaylist)
        rightSavedPlaylistsList = findViewById(R.id.rightSavedPlaylistsList)

        menuItemSubtitleAudio = findViewById(R.id.menuItemSubtitleAudio)
        menuItemVideoFormat = findViewById(R.id.menuItemVideoFormat)
        menuItemAddFavorites = findViewById(R.id.menuItemAddFavorites)
        menuItemEditChannel = findViewById(R.id.menuItemEditChannel)
        menuItemEpg = findViewById(R.id.menuItemEpg)
        menuItemEpgSettings = findViewById(R.id.menuItemEpgSettings)
        menuItemPlaybackControls = findViewById(R.id.menuItemPlaybackControls)
        menuItemGoogleCast = findViewById(R.id.menuItemGoogleCast)

        val menuParent = rightOptionsMenu
        if (menuParent != null && menuItemLanguage == null) {
            val langBtn = Button(this).apply {
                id = View.generateViewId()
                isAllCaps = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(Color.parseColor("#E2E8F0"))
                setBackgroundColor(Color.TRANSPARENT)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) }
            }
            val videoIdx = menuItemVideoFormat?.let { menuParent.indexOfChild(it) } ?: -1
            if (videoIdx >= 0) menuParent.addView(langBtn, videoIdx + 1) else menuParent.addView(langBtn)
            menuItemLanguage = langBtn
        }

        rightMenuButtons = listOfNotNull(
            menuItemPlaylists,
            menuItemSubtitleAudio,
            menuItemVideoFormat,
            menuItemLanguage,
            menuItemAddFavorites,
            menuItemEditChannel,
            menuItemEpg,
            menuItemEpgSettings,
            menuItemPlaybackControls,
            menuItemGoogleCast
        )

        leftChannelsDrawer = findViewById(R.id.leftChannelsDrawer)
        btnCloseChannelsDrawer = findViewById(R.id.btnCloseChannelsDrawer)
        btnCloseChannelsDrawer?.visibility = View.GONE
        (btnCloseChannelsDrawer?.parent as? ViewGroup)?.removeView(btnCloseChannelsDrawer)
        btnCloseChannelsDrawer = null

        etSearchChannel = findViewById(R.id.etSearchChannel)
        groupsRow = findViewById(R.id.groupsRow)
        lvChannels = findViewById(R.id.lvChannels)

        tvCenterHud = findViewById(R.id.tvCenterHud)
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt().coerceAtLeast(1)
    }

    private fun makeRoundedBg(fillHex: String, radiusDp: Int, strokeHex: String? = null): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(Color.parseColor(fillHex))
            if (strokeHex != null) {
                setStroke(dp(1), Color.parseColor(strokeHex))
            }
        }
    }

    private fun setupListeners() {
        btnPlaybackControls?.setOnClickListener {
            mainHudOverlay?.visibility = View.GONE
            playbackTransportBar?.visibility = View.VISIBLE
            syncClockVisibility()
        }

        btnCloseTransport?.setOnClickListener {
            playbackTransportBar?.visibility = View.GONE
            showMainHudTemporarily(3500L)
        }

        btnPrevChannel?.setOnClickListener { switchChannelByOffset(-1) }
        btnNextChannel?.setOnClickListener { switchChannelByOffset(1) }

        btnPlayPause?.setOnClickListener {
            val exo = player ?: return@setOnClickListener
            if (exo.isPlaying) {
                exo.pause()
                btnPlayPause?.text = tr("play_btn")
                showCenterHud(tr("paused"))
            } else {
                exo.play()
                btnPlayPause?.text = tr("pause_btn")
                showCenterHud(tr("playing"))
            }
        }

        menuItemPlaylists?.setOnClickListener {
            highlightMenuIndex(rightMenuButtons.indexOf(menuItemPlaylists))
            val box = rightPlaylistsBox ?: return@setOnClickListener
            box.visibility = if (box.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            renderSavedPlaylists()
        }

        btnRightAddPlaylist?.setOnClickListener {
            showAddPlaylistDialog()
        }

        menuItemSubtitleAudio?.setOnClickListener {
            highlightMenuIndex(rightMenuButtons.indexOf(menuItemSubtitleAudio))
            cycleAudioOrSubtitleTrack()
        }

        menuItemVideoFormat?.setOnClickListener {
            highlightMenuIndex(rightMenuButtons.indexOf(menuItemVideoFormat))
            formatModeIndex = (formatModeIndex + 1) % 3
            prefs?.edit()?.putInt("format_mode", formatModeIndex)?.apply()
            applyVideoFormat(formatModeIndex, showToast = true)
        }

        menuItemLanguage?.setOnClickListener {
            highlightMenuIndex(rightMenuButtons.indexOf(menuItemLanguage))
            showLanguageSelectorDialog()
        }

        menuItemAddFavorites?.setOnClickListener {
            highlightMenuIndex(rightMenuButtons.indexOf(menuItemAddFavorites))
            toggleFavoriteCurrentChannel()
        }

        menuItemEditChannel?.setOnClickListener {
            highlightMenuIndex(rightMenuButtons.indexOf(menuItemEditChannel))
            showEditChannelDialog()
        }

        menuItemEpg?.setOnClickListener {
            highlightMenuIndex(rightMenuButtons.indexOf(menuItemEpg))
            closeRightMenu()
            showEpgDialog()
        }

        menuItemEpgSettings?.setOnClickListener {
            highlightMenuIndex(rightMenuButtons.indexOf(menuItemEpgSettings))
            closeRightMenu()
            showEpgSettingsDialog()
        }

        menuItemPlaybackControls?.setOnClickListener {
            highlightMenuIndex(rightMenuButtons.indexOf(menuItemPlaybackControls))
            closeRightMenu()
            mainHudOverlay?.visibility = View.GONE
            playbackTransportBar?.visibility = View.VISIBLE
            syncClockVisibility()
        }

        menuItemGoogleCast?.setOnClickListener {
            highlightMenuIndex(rightMenuButtons.indexOf(menuItemGoogleCast))
            closeRightMenu()
            openCastSettings()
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
                syncClockVisibility()
                playChannel(visibleChannels[position])
            }
        }
    }

    private fun showAddPlaylistDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }
        val etName = EditText(this).apply {
            hint = tr("playlist_name_hint")
            setSingleLine(true)
        }
        val etUrl = EditText(this).apply {
            hint = tr("playlist_url_hint")
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
        }
        val btnPickLocal = Button(this).apply {
            text = tr("choose_local_file")
            isAllCaps = false
            setOnClickListener {
                pendingDialogNameInput = etName
                pendingDialogUrlInput = etUrl
                pickLocalPlaylistLauncher.launch(arrayOf("*/*"))
            }
        }
        container.addView(etName)
        container.addView(etUrl)
        container.addView(btnPickLocal)

        AlertDialog.Builder(this)
            .setTitle(tr("add_playlist_title"))
            .setView(container)
            .setPositiveButton(tr("save_and_load")) { _, _ ->
                val raw = etUrl.text.toString().trim()
                if (raw.isEmpty()) {
                    Toast.makeText(this, tr("enter_url_or_file"), Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val isLocal = raw.startsWith("content://", ignoreCase = true) || raw.startsWith("file://", ignoreCase = true)
                val source = if (isLocal) raw else normalizeUrl(raw)
                val name = etName.text.toString().trim().ifEmpty { derivePlaylistLabel(source) }
                val entry = upsertSavedPlaylist(name, source, isLocal)
                renderSavedPlaylists()
                closeRightMenu()
                activatePlaylist(entry, restoreLastChannel = false)
            }
            .setNegativeButton(tr("cancel"), null)
            .show()
    }

    private fun loadChannelLogoInto(imageView: ImageView?, rawLogoUrl: String, playlistSource: String) {
        val iv = imageView ?: return
        val resolvedUrl = resolveLogoUrl(rawLogoUrl, playlistSource)
        if (resolvedUrl.isEmpty()) {
            iv.visibility = View.GONE
            iv.setImageDrawable(null)
            return
        }

        logoMemoryCache.get(resolvedUrl)?.let { cached ->
            iv.setImageBitmap(cached)
            iv.visibility = View.VISIBLE
            return
        }

        val diskFile = File(logoDiskDir, sha256(resolvedUrl) + ".png")
        iv.tag = resolvedUrl

        Thread {
            var bmp: Bitmap? = null
            try {
                if (diskFile.exists() && diskFile.length() > 0L) {
                    bmp = BitmapFactory.decodeFile(diskFile.absolutePath)
                }
                if (bmp == null) {
                    val (conn, stream) = openHttpStreamFollowingRedirects(resolvedUrl)
                    try {
                        val bytes = stream.readBytes()
                        bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (bmp != null) {
                            FileOutputStream(diskFile).use { fos ->
                                bmp?.compress(Bitmap.CompressFormat.PNG, 90, fos)
                            }
                        }
                    } finally {
                        stream.close()
                        conn.disconnect()
                    }
                }
            } catch (_: Exception) {
            }

            val finalBmp = bmp
            runOnUiThread {
                if (iv.tag == resolvedUrl) {
                    if (finalBmp != null) {
                        logoMemoryCache.put(resolvedUrl, finalBmp)
                        iv.setImageBitmap(finalBmp)
                        iv.visibility = View.VISIBLE
                    } else {
                        iv.visibility = View.GONE
                    }
                }
            }
        }.start()
    }

    private fun resolveLogoUrl(rawLogo: String, playlistSource: String): String {
        val clean = rawLogo.trim()
        if (clean.isEmpty()) return ""
        if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
            return clean
        }
        if (clean.startsWith("//")) {
            return "https:$clean"
        }
        if (!playlistSource.startsWith("content://", ignoreCase = true) &&
            !playlistSource.startsWith("file://", ignoreCase = true) &&
            playlistSource.contains("://")
        ) {
            return "${playlistSource.substringBeforeLast('/')}/${clean.removePrefix("/")}"
        }
        return clean
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun showEpgSettingsDialog() {
        val scroll = ScrollView(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }

        fun addSectionLabel(text: String) {
            container.addView(
                TextView(this).apply {
                    this.text = text
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTextColor(Color.parseColor("#38BDF8"))
                    setPadding(0, dp(10), 0, dp(4))
                }
            )
        }

        addSectionLabel("Base EPG Source URL")
        val etBaseUrl = EditText(this).apply {
            hint = DEFAULT_EPG_URL
            setText(epgBaseUrl)
            setSingleLine(true)
        }
        container.addView(etBaseUrl)

        val btnResetDefaultUrl = Button(this).apply {
            text = "Reset to Base URL ($DEFAULT_EPG_URL)"
            isAllCaps = false
            setOnClickListener {
                etBaseUrl.setText(DEFAULT_EPG_URL)
            }
        }
        container.addView(btnResetDefaultUrl)

        addSectionLabel("Behavior & Matching")
        val cbAutoPlaylist = CheckBox(this).apply {
            text = "Also include EPG URLs found in M3U playlist"
            isChecked = epgAutoLoadFromPlaylist
        }
        val cbShowOnCard = CheckBox(this).apply {
            text = "Show current program line on channel card"
            isChecked = epgShowOnChannelCard
        }
        val cbFuzzyMatch = CheckBox(this).apply {
            text = "Fuzzy channel matching (HD/FHD/RO/RU suffix fallback)"
            isChecked = epgFuzzyMatching
        }
        container.addView(cbAutoPlaylist)
        container.addView(cbShowOnCard)
        container.addView(cbFuzzyMatch)

        addSectionLabel("Manual Fine-Tune Offset (Hours)")
        val offsetOptions = (-12..12).map { h ->
            if (h > 0) "+$h hours" else "$h hours"
        }
        val spOffset = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, offsetOptions)
            setSelection((epgOffsetHours + 12).coerceIn(0, 24))
        }
        container.addView(spOffset)

        addSectionLabel("Upcoming Programs Shown in Guide")
        val limitValues = listOf(5, 8, 12, 16, 24)
        val spLimit = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                limitValues.map { "$it programs" }
            )
            setSelection(limitValues.indexOf(epgProgramLimit).coerceAtLeast(1))
        }
        container.addView(spLimit)

        addSectionLabel("HTTP Request Headers (User-Agent / Referer)")
        val etUserAgent = EditText(this).apply {
            hint = "User-Agent"
            setText(epgCustomUserAgent)
            setSingleLine(true)
        }
        val etReferer = EditText(this).apply {
            hint = "Referer (optional)"
            setText(epgCustomReferer)
            setSingleLine(true)
        }
        container.addView(etUserAgent)
        container.addView(etReferer)

        val localTz = TimeZone.getDefault()
        val nowLocalTime = clockFormat.format(Date())
        val tvInfo = TextView(this).apply {
            setPadding(0, dp(10), 0, 0)
            textSize = 12f
            text = "Device TZ: ${localTz.id} ($nowLocalTime)\nStatus: $epgStatusMessage\nMapped channels: ${epgMap.size}"
        }
        container.addView(tvInfo)

        scroll.addView(container)

        AlertDialog.Builder(this)
            .setTitle("EPG Settings")
            .setView(scroll)
            .setPositiveButton("Save & Reload") { _, _ ->
                epgBaseUrl = normalizeUrl(etBaseUrl.text.toString()).ifEmpty { DEFAULT_EPG_URL }
                epgAutoLoadFromPlaylist = cbAutoPlaylist.isChecked
                epgShowOnChannelCard = cbShowOnCard.isChecked
                epgFuzzyMatching = cbFuzzyMatch.isChecked
                epgOffsetHours = spOffset.selectedItemPosition - 12
                epgProgramLimit = limitValues.getOrElse(spLimit.selectedItemPosition) { 8 }
                epgCustomUserAgent = etUserAgent.text.toString().trim().ifEmpty { DEFAULT_USER_AGENT }
                epgCustomReferer = etReferer.text.toString().trim()

                saveEpgSettingsToPrefs()
                updateCurrentChannelEpgLine()

                val urlsToLoad = buildList {
                    add(epgBaseUrl)
                    if (epgAutoLoadFromPlaylist) {
                        activeEpgUrls.forEach { u ->
                            if (!u.equals(epgBaseUrl, ignoreCase = true)) add(u)
                        }
                    }
                }.distinct()
                activeEpgUrls = urlsToLoad
                prefs?.edit()?.putStringSet("saved_epg_urls", urlsToLoad.toSet())?.apply()
                loadEpgFromUrls(urlsToLoad)
                showCenterHud("EPG settings saved")
            }
            .setNeutralButton("Clear Cache") { _, _ ->
                epgMap = emptyMap()
                cardEpgBox?.visibility = View.GONE
                tvCardEpgLine?.visibility = View.GONE
                epgStatusMessage = "EPG cache cleared"
                showCenterHud("EPG cache cleared")
            }
            .setNegativeButton(tr("cancel"), null)
            .show()
    }

    private fun loadSavedPlaylistsFromPrefs() {
        savedPlaylists.clear()
        val json = prefs?.getString("saved_playlists_json", null) ?: return
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val src = obj.optString("source", "").trim()
                if (src.isNotEmpty()) {
                    val isLoc = obj.optBoolean("isLocal", src.startsWith("content://"))
                    val nm = obj.optString("name", "").trim().ifEmpty { derivePlaylistLabel(src) }
                    savedPlaylists.add(SavedPlaylist(nm, src, isLoc))
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun persistSavedPlaylists() {
        val arr = JSONArray()
        for (p in savedPlaylists) {
            arr.put(
                JSONObject().apply {
                    put("name", p.name)
                    put("source", p.source)
                    put("isLocal", p.isLocal)
                }
            )
        }
        prefs?.edit()?.putString("saved_playlists_json", arr.toString())?.apply()
    }

    private fun upsertSavedPlaylist(name: String, source: String, isLocal: Boolean): SavedPlaylist {
        val entry = SavedPlaylist(name.trim().ifEmpty { derivePlaylistLabel(source) }, source, isLocal)
        val idx = savedPlaylists.indexOfFirst { it.source.equals(source, ignoreCase = true) }
        if (idx >= 0) {
            savedPlaylists[idx] = entry
        } else {
            savedPlaylists.add(0, entry)
        }
        persistSavedPlaylists()
        return entry
    }

    private fun confirmDeleteSavedPlaylist(index: Int) {
        if (index !in savedPlaylists.indices) return
        val item = savedPlaylists[index]
        AlertDialog.Builder(this)
            .setTitle(tr("delete_title"))
            .setMessage(tr("delete_msg", item.name))
            .setPositiveButton(tr("delete_btn")) { _, _ ->
                deleteSavedPlaylist(index)
            }
            .setNegativeButton(tr("cancel"), null)
            .show()
    }

    private fun deleteSavedPlaylist(index: Int) {
        if (index !in savedPlaylists.indices) return
        val removed = savedPlaylists.removeAt(index)
        persistSavedPlaylists()

        if (activePlaylistSource.equals(removed.source, ignoreCase = true)) {
            activePlaylistSource = ""
            activePlaylistLabel = tr("no_playlist")
            prefs?.edit()
                ?.remove("active_playlist_source")
                ?.remove("last_channel_url")
                ?.remove("last_channel_number")
                ?.apply()
            allChannels.clear()
            visibleChannels = emptyList()
            groupsRow?.removeAllViews()
            lvChannels?.adapter = null
            player?.stop()
            currentChannel = null
            tvPlaylistNameBadge?.visibility = View.GONE
            tvGroupNameBadge?.text = "▶ ${tr("general")}"
            tvCardChannelName?.text = tr("no_channel")
            tvCardChannelNumber?.text = "-"
            ivCardChannelLogo?.visibility = View.GONE
            ivTopMiniLogo?.visibility = View.GONE
            ivCenterChannelLogo?.visibility = View.GONE
            cardEpgBox?.visibility = View.GONE
            tvCardEpgLine?.visibility = View.GONE
        }
        renderSavedPlaylists()
        Toast.makeText(this, tr("playlist_deleted", removed.name), Toast.LENGTH_SHORT).show()
    }

    private fun renderSavedPlaylists() {
        val container = rightSavedPlaylistsList ?: return
        container.removeAllViews()

        if (savedPlaylists.isEmpty()) {
            val tv = TextView(this).apply {
                text = tr("no_saved_playlists")
                setTextColor(Color.parseColor("#CBD5E1"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(dp(6), dp(8), dp(6), dp(8))
            }
            container.addView(tv)
            return
        }

        savedPlaylists.forEachIndexed { index, item ->
            val isActive = item.source.equals(activePlaylistSource, ignoreCase = true)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = makeRoundedBg(
                    if (isActive) "#0E7490" else "#1E293B",
                    radiusDp = 8,
                    strokeHex = if (isActive) "#38BDF8" else "#334155"
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) }
                setPadding(dp(8), dp(6), dp(6), dp(6))
            }

            val prefix = when {
                isActive -> "▶ "
                item.isLocal -> "📁 "
                else -> "🌐 "
            }

            val btnLoad = TextView(this).apply {
                text = "$prefix${item.name}"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(Color.WHITE)
                setTypeface(null, if (isActive) Typeface.BOLD else Typeface.NORMAL)
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                isClickable = true
                isFocusable = true
                setPadding(dp(4), dp(8), dp(6), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
                setOnClickListener {
                    closeRightMenu()
                    activatePlaylist(item, restoreLastChannel = false)
                }
            }

            val btnDelete = TextView(this).apply {
                text = tr("delete_btn")
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(Color.WHITE)
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                background = makeRoundedBg("#DC2626", radiusDp = 6, strokeHex = "#FCA5A5")
                setPadding(dp(10), dp(7), dp(10), dp(7))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = dp(8) }
                setOnClickListener {
                    confirmDeleteSavedPlaylist(index)
                }
            }

            row.addView(btnLoad)
            row.addView(btnDelete)
            container.addView(row)
        }
    }

    private fun activatePlaylist(
        entry: SavedPlaylist,
        restoreLastChannel: Boolean = false
    ) {
        activePlaylistSource = entry.source
        activePlaylistLabel = entry.name
        prefs?.edit()?.putString("active_playlist_source", entry.source)?.apply()
        tvPlaylistNameBadge?.visibility = View.GONE
        renderSavedPlaylists()
        loadM3uFromSource(entry, restoreLastChannel)
    }

    private fun resolveUriDisplayName(uri: Uri): String {
        try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    val name = cursor.getString(idx)?.trim()
                    if (!name.isNullOrEmpty()) return name
                }
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifEmpty { "local_playlist.m3u" }
            ?: "local_playlist.m3u"
    }

    private fun openHttpStreamFollowingRedirects(
        initialUrl: String,
        userAgentOverride: String? = null,
        refererOverride: String? = null
    ): Pair<HttpURLConnection, InputStream> {
        var currentUrl = normalizeUrl(initialUrl)
        var redirects = 0
        val ua = userAgentOverride?.trim().orEmpty().ifEmpty { epgCustomUserAgent.ifEmpty { DEFAULT_USER_AGENT } }
        val ref = refererOverride?.trim().orEmpty().ifEmpty { epgCustomReferer }

        while (redirects < 6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 25000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", ua)
                if (ref.isNotEmpty()) {
                    setRequestProperty("Referer", ref)
                }
                setRequestProperty("Accept", "*/*")
                setRequestProperty("Accept-Encoding", "gzip, identity")
            }
            conn.connect()
            val code = conn.responseCode
            if (code in 300..308 && code != 304) {
                val loc = conn.getHeaderField("Location")?.trim()
                conn.disconnect()
                if (loc.isNullOrEmpty()) {
                    throw Exception("HTTP $code without Location")
                }
                currentUrl = if (loc.contains("://")) {
                    loc
                } else {
                    URL(URL(currentUrl), loc).toString()
                }
                redirects++
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw Exception("HTTP $code")
            }
            return conn to conn.inputStream
        }
        throw Exception("Too many redirects (HTTP 301)")
    }

    private fun loadM3uFromSource(
        entry: SavedPlaylist,
        restoreLastChannel: Boolean
    ) {
        Thread {
            var connection: HttpURLConnection? = null
            try {
                val inputStream: InputStream = if (
                    entry.isLocal ||
                    entry.source.startsWith("content://", ignoreCase = true) ||
                    entry.source.startsWith("file://", ignoreCase = true)
                ) {
                    contentResolver.openInputStream(Uri.parse(entry.source))
                        ?: throw Exception("Cannot open local file")
                } else {
                    val (conn, netStream) = openHttpStreamFollowingRedirects(entry.source)
                    connection = conn
                    netStream
                }

                val parsed = mutableListOf<TvChannel>()
                var pendingName: String? = null
                var pendingGroup = "GENERAL"
                var pendingTvgId = ""
                var pendingTvgName = ""
                var pendingLogo = ""
                var pendingUserAgent = ""
                var pendingReferer = ""
                val discoveredEpgUrls = linkedSetOf<String>()

                BufferedReader(InputStreamReader(inputStream, "UTF-8")).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        val trimmed = line.trim().removePrefix("\uFEFF")
                        if (trimmed.startsWith("#EXTM3U", ignoreCase = true)) {
                            val rawEpgAttr = extractAttribute(trimmed, "x-tvg-url")
                                ?: extractAttribute(trimmed, "url-tvg")
                                ?: extractAttribute(trimmed, "tvg-url")
                            if (!rawEpgAttr.isNullOrBlank()) {
                                rawEpgAttr.split(',', ';', ' ')
                                    .map { it.trim() }
                                    .filter { it.isNotEmpty() }
                                    .forEach { discoveredEpgUrls.add(normalizeUrl(it)) }
                            }
                        } else if (trimmed.startsWith("#EXTINF:", ignoreCase = true)) {
                            pendingGroup = extractAttribute(trimmed, "group-title")
                                ?: extractAttribute(trimmed, "tvg-group")
                                ?: "GENERAL"
                            pendingTvgId = extractAttribute(trimmed, "tvg-id").orEmpty()
                            pendingTvgName = extractAttribute(trimmed, "tvg-name").orEmpty()
                            pendingLogo = extractAttribute(trimmed, "tvg-logo").orEmpty()
                            val commaIdx = trimmed.lastIndexOf(',')
                            pendingName = if (commaIdx != -1 && commaIdx + 1 < trimmed.length) {
                                trimmed.substring(commaIdx + 1).trim().ifEmpty { null }
                            } else {
                                null
                            }
                        } else if (trimmed.startsWith("#EXTGRP:", ignoreCase = true)) {
                            val grp = trimmed.substringAfter(':').trim()
                            if (grp.isNotEmpty()) {
                                pendingGroup = grp
                            }
                        } else if (trimmed.startsWith("#EXTVLCOPT:", ignoreCase = true)) {
                            val opt = trimmed.substringAfter(':').trim()
                            if (opt.startsWith("http-user-agent=", ignoreCase = true)) {
                                pendingUserAgent = opt.substringAfter('=').trim()
                            } else if (opt.startsWith("http-referrer=", ignoreCase = true) ||
                                opt.startsWith("http-referer=", ignoreCase = true)
                            ) {
                                pendingReferer = opt.substringAfter('=').trim()
                            }
                        } else if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                            val streamUrl = if (trimmed.contains("://")) {
                                trimmed
                            } else if (!entry.isLocal && entry.source.contains("://")) {
                                "${entry.source.substringBeforeLast('/')}/${trimmed.removePrefix("/")}"
                            } else {
                                trimmed
                            }
                            val num = parsed.size + 1
                            parsed.add(
                                TvChannel(
                                    number = num,
                                    name = pendingName ?: "Channel $num",
                                    group = pendingGroup.ifBlank { "GENERAL" },
                                    url = streamUrl,
                                    tvgId = pendingTvgId,
                                    tvgName = pendingTvgName,
                                    logoUrl = pendingLogo,
                                    userAgent = pendingUserAgent,
                                    referer = pendingReferer
                                )
                            )
                            pendingName = null
                            pendingGroup = "GENERAL"
                            pendingTvgId = ""
                            pendingTvgName = ""
                            pendingLogo = ""
                            pendingUserAgent = ""
                            pendingReferer = ""
                        }
                        line = reader.readLine()
                    }
                }
                connection?.disconnect()

                if (parsed.isEmpty() && !entry.isLocal) {
                    parsed.add(TvChannel(1, entry.name, "GENERAL", entry.source))
                }

                runOnUiThread {
                    if (parsed.isEmpty()) {
                        Toast.makeText(this, tr("no_channels_found"), Toast.LENGTH_SHORT).show()
                        return@runOnUiThread
                    }

                    allChannels.clear()
                    allChannels.addAll(parsed)

                    val combinedEpgUrls = buildList {
                        add(epgBaseUrl)
                        if (epgAutoLoadFromPlaylist) {
                            addAll(discoveredEpgUrls)
                        }
                    }.distinct()

                    val urlsChanged = combinedEpgUrls != activeEpgUrls
                    activeEpgUrls = combinedEpgUrls
                    prefs?.edit()?.putStringSet("saved_epg_urls", combinedEpgUrls.toSet())?.apply()

                    selectedGroup = "ALL"
                    rebuildGroupButtons()
                    filterChannels("ALL", "")

                    val targetIndex = if (restoreLastChannel) {
                        val savedUrl = prefs?.getString("last_channel_url", "").orEmpty()
                        val savedNum = prefs?.getInt("last_channel_number", -1) ?: -1
                        val idxByUrl = if (savedUrl.isNotEmpty()) parsed.indexOfFirst { it.url == savedUrl } else -1
                        when {
                            idxByUrl >= 0 -> idxByUrl
                            savedNum in 1..parsed.size -> savedNum - 1
                            else -> 0
                        }
                    } else {
                        0
                    }

                    currentChannelIndex = targetIndex.coerceIn(0, parsed.size - 1)
                    playChannel(parsed[currentChannelIndex])

                    if (epgMap.isEmpty() || urlsChanged) {
                        loadEpgFromUrls(activeEpgUrls)
                    }
                }
            } catch (ex: Exception) {
                connection?.disconnect()
                runOnUiThread {
                    Toast.makeText(this, tr("playlist_error", ex.message ?: "error"), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun loadEpgFromUrls(urls: List<String>) {
        Thread {
            val rawProgramsById = mutableMapOf<String, MutableList<EpgItem>>()
            val idAliases = mutableMapOf<String, MutableSet<String>>()
            var lastError = ""
            val offsetMs = epgOffsetHours * 3600_000L

            for (rawUrl in urls) {
                val epgUrl = normalizeUrl(rawUrl)
                if (epgUrl.isEmpty()) continue
                var conn: HttpURLConnection? = null
                try {
                    val (openedConn, netStream) = openHttpStreamFollowingRedirects(epgUrl)
                    conn = openedConn

                    val buffered = BufferedInputStream(netStream)
                    buffered.mark(4)
                    val b1 = buffered.read()
                    val b2 = buffered.read()
                    buffered.reset()

                    val isGzipMagic = (b1 == 0x1F && b2 == 0x8B)
                    val isGzip = isGzipMagic ||
                        epgUrl.substringBefore('?').endsWith(".gz", ignoreCase = true) ||
                        (conn.contentEncoding?.contains("gzip", ignoreCase = true) == true)

                    val xmlStream: InputStream = if (isGzip) GZIPInputStream(buffered) else buffered

                    val factory = XmlPullParserFactory.newInstance().apply {
                        isNamespaceAware = false
                    }
                    val parser = factory.newPullParser()
                    parser.setInput(InputStreamReader(xmlStream, "UTF-8"))

                    var event = parser.eventType
                    var xmlChannelId = ""
                    var inChannelTag = false
                    var inDisplayName = false
                    val displayNameBuilder = StringBuilder()

                    var chId = ""
                    var start = 0L
                    var stop = 0L
                    val titleBuilder = StringBuilder()
                    var inProg = false
                    var inTitle = false

                    while (event != XmlPullParser.END_DOCUMENT) {
                        when (event) {
                            XmlPullParser.START_TAG -> {
                                when (parser.name.lowercase(Locale.ROOT)) {
                                    "channel" -> {
                                        inChannelTag = true
                                        xmlChannelId = normalizeKey(parser.getAttributeValue(null, "id").orEmpty())
                                        if (xmlChannelId.isNotEmpty()) {
                                            idAliases.getOrPut(xmlChannelId) { mutableSetOf() }.add(xmlChannelId)
                                        }
                                    }
                                    "display-name" -> if (inChannelTag) {
                                        inDisplayName = true
                                        displayNameBuilder.setLength(0)
                                    }
                                    "programme" -> {
                                        inProg = true
                                        chId = parser.getAttributeValue(null, "channel").orEmpty()
                                        val rawStart = parseXmltvTime(parser.getAttributeValue(null, "start"))
                                        val rawStop = parseXmltvTime(parser.getAttributeValue(null, "stop"))
                                        start = if (rawStart > 0L) rawStart + offsetMs else 0L
                                        stop = if (rawStop > 0L) rawStop + offsetMs else 0L
                                        titleBuilder.setLength(0)
                                    }
                                    "title" -> if (inProg && titleBuilder.isEmpty()) {
                                        inTitle = true
                                    }
                                }
                            }
                            XmlPullParser.TEXT -> {
                                if (inChannelTag && inDisplayName) {
                                    displayNameBuilder.append(parser.text.orEmpty())
                                } else if (inProg && inTitle) {
                                    titleBuilder.append(parser.text.orEmpty())
                                }
                            }
                            XmlPullParser.END_TAG -> {
                                when (parser.name.lowercase(Locale.ROOT)) {
                                    "display-name" -> {
                                        if (inChannelTag && inDisplayName && xmlChannelId.isNotEmpty()) {
                                            val dispKey = normalizeKey(displayNameBuilder.toString())
                                            if (dispKey.isNotEmpty()) {
                                                idAliases.getOrPut(xmlChannelId) { mutableSetOf() }.add(dispKey)
                                                idAliases.getOrPut(dispKey) { mutableSetOf() }.add(xmlChannelId)
                                            }
                                        }
                                        inDisplayName = false
                                    }
                                    "channel" -> {
                                        inChannelTag = false
                                        inDisplayName = false
                                        xmlChannelId = ""
                                    }
                                    "title" -> inTitle = false
                                    "programme" -> {
                                        val key = normalizeKey(chId)
                                        val titleText = titleBuilder.toString().trim()
                                        if (inProg && key.isNotEmpty() && titleText.isNotEmpty() && start > 0L) {
                                            val end = if (stop > start) stop else start + 3600_000L
                                            rawProgramsById.getOrPut(key) { mutableListOf() }
                                                .add(EpgItem(chId, start, end, titleText))
                                        }
                                        inProg = false
                                        inTitle = false
                                    }
                                }
                            }
                        }
                        event = parser.next()
                    }
                    xmlStream.close()
                } catch (ex: Exception) {
                    lastError = ex.message ?: "error"
                } finally {
                    conn?.disconnect()
                }
            }

            val expanded = mutableMapOf<String, MutableList<EpgItem>>()
            for ((key, items) in rawProgramsById) {
                expanded.getOrPut(key) { mutableListOf() }.addAll(items)
                idAliases[key]?.forEach { aliasKey ->
                    expanded.getOrPut(aliasKey) { mutableListOf() }.addAll(items)
                }
            }

            val sorted = expanded.mapValues { (_, list) ->
                list.distinctBy { "${it.startMillis}_${it.stopMillis}_${it.title}" }
                    .sortedBy { it.startMillis }
            }

            runOnUiThread {
                if (sorted.isNotEmpty() || epgMap.isEmpty()) {
                    epgMap = sorted
                }
                epgStatusMessage = if (epgMap.isNotEmpty()) {
                    "EPG loaded: ${epgMap.size} channel keys ($epgBaseUrl)"
                } else {
                    "EPG failed ($lastError) from: ${urls.joinToString()}"
                }
                updateCurrentChannelEpgLine()
                filterChannels(selectedGroup, etSearchChannel?.text?.toString().orEmpty())
            }
        }.start()
    }

    private fun findProgramsForChannel(ch: TvChannel?): List<EpgItem> {
        if (ch == null || epgMap.isEmpty()) return emptyList()

        val rawCandidates = listOf(ch.tvgId, ch.tvgName, ch.name)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val normCandidates = rawCandidates.map { normalizeKey(it) }.filter { it.isNotEmpty() }
        for (key in normCandidates) {
            epgMap[key]?.let { if (it.isNotEmpty()) return it }
        }

        if (!epgFuzzyMatching) return emptyList()

        val strippedCandidates = normCandidates.map {
            it.replace(Regex("(hd|fhd|uhd|4k|sd|ro|ru|md|uk|us)$"), "")
        }.filter { it.length >= 3 }

        for (key in strippedCandidates) {
            epgMap[key]?.let { if (it.isNotEmpty()) return it }
        }

        for (cand in strippedCandidates) {
            if (cand.length >= 4) {
                val matchedEntry = epgMap.entries.firstOrNull { (k, v) ->
                    v.isNotEmpty() && (k.contains(cand) || cand.contains(k))
                }
                if (matchedEntry != null) return matchedEntry.value
            }
        }
        return emptyList()
    }

    private fun currentProgramFor(ch: TvChannel?, now: Long = System.currentTimeMillis()): EpgItem? {
        val programs = findProgramsForChannel(ch)
        if (programs.isEmpty()) return null
        return programs.firstOrNull { now in it.startMillis until it.stopMillis }
            ?: programs.firstOrNull { it.stopMillis > now }
            ?: programs.lastOrNull()
    }

    private fun updateCurrentChannelEpgLine() {
        val fmt = clockFormat
        if (!epgShowOnChannelCard) {
            cardEpgBox?.visibility = View.GONE
            tvCardEpgLine?.visibility = View.GONE
            return
        }
        val ch = currentChannel
        val cur = currentProgramFor(ch)
        if (cur != null) {
            val now = System.currentTimeMillis()
            val startStr = fmt.format(Date(cur.startMillis))
            val stopStr = fmt.format(Date(cur.stopMillis))
            val duration = (cur.stopMillis - cur.startMillis).coerceAtLeast(1L)
            val elapsed = (now - cur.startMillis).coerceIn(0L, duration)
            val pct = ((elapsed * 100L) / duration).toInt().coerceIn(0, 100)

            tvCardEpgTimes?.text = "$startStr   —   $stopStr"
            tvCardEpgLine?.text = cur.title
            tvCardEpgLine?.visibility = View.VISIBLE
            pbCardEpgProgress?.progress = pct
            cardEpgBox?.visibility = View.VISIBLE
        } else {
            cardEpgBox?.visibility = View.GONE
            tvCardEpgLine?.visibility = View.GONE
        }
    }

    private fun showEpgDialog() {
        val fmt = clockFormat
        val ch = currentChannel
        val programs = findProgramsForChannel(ch)
        val now = System.currentTimeMillis()
        val upcoming = programs.filter { it.stopMillis >= now }.take(epgProgramLimit)
            .ifEmpty { programs.takeLast(epgProgramLimit) }

        val body = if (upcoming.isNotEmpty()) {
            upcoming.mapIndexed { index, item ->
                val timeRange = "${fmt.format(Date(item.startMillis))} - ${fmt.format(Date(item.stopMillis))}"
                val marker = if (index == 0 && now in item.startMillis until item.stopMillis) "▶ " else "   "
                "$marker$timeRange  ${item.title}"
            }.joinToString("\n\n")
        } else {
            val sampleKeys = epgMap.keys.take(10).joinToString(", ").ifEmpty { "-" }
            val idInfo = if (ch != null) {
                "\nChannel: ${ch.name}\ntvg-id: ${ch.tvgId.ifEmpty { "-" }} | tvg-name: ${ch.tvgName.ifEmpty { "-" }}\nSample EPG keys: $sampleKeys"
            } else {
                "\nSample EPG keys: $sampleKeys"
            }
            "$epgStatusMessage$idInfo"
        }

        AlertDialog.Builder(this)
            .setTitle(ch?.name ?: "EPG")
            .setMessage(body)
            .setPositiveButton("Reload EPG") { _, _ ->
                loadEpgFromUrls(listOf(epgBaseUrl) + if (epgAutoLoadFromPlaylist) activeEpgUrls else emptyList())
            }
            .setNeutralButton("EPG Settings") { _, _ ->
                showEpgSettingsDialog()
            }
            .setNegativeButton(tr("cancel"), null)
            .show()
    }

    private fun parseXmltvTime(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val cleaned = raw.trim().replace(Regex("([+-]\\d{2}):(\\d{2})$"), "$1$2")
        val parts = cleaned.split(Regex("\\s+"))
        val digits = parts.firstOrNull().orEmpty().filter { it.isDigit() }
        val tzPart = parts.getOrNull(1).orEmpty()
        val (pattern, value) = when {
            digits.length >= 14 -> "yyyyMMddHHmmss" to digits.substring(0, 14)
            digits.length >= 12 -> "yyyyMMddHHmm" to digits.substring(0, 12)
            digits.length >= 8 -> "yyyyMMdd" to digits.substring(0, 8)
            else -> return 0L
        }
        return try {
            val resolvedTz = when {
                tzPart.isEmpty() -> TimeZone.getDefault()
                tzPart.equals("UTC", ignoreCase = true) ||
                    tzPart.equals("GMT", ignoreCase = true) ||
                    tzPart.equals("Z", ignoreCase = true) -> TimeZone.getTimeZone("UTC")
                Regex("^[+-]\\d{4}$").matches(tzPart) -> TimeZone.getTimeZone("GMT$tzPart")
                else -> TimeZone.getTimeZone(tzPart)
            }
            SimpleDateFormat(pattern, Locale.US).apply {
                isLenient = false
                timeZone = resolvedTz
            }.parse(value)?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    private fun isDecoderError(errorCode: Int): Boolean {
        return errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
            errorCode == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ||
            errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
            errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
            errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES
    }

    private fun prepareChannelWithHeaders(
        channel: TvChannel,
        userAgentOverride: String? = null,
        refererOverride: String? = null,
        maxVideoHeight: Int? = null,
        disableAudio: Boolean = false
    ) {
        val ua = userAgentOverride?.trim().orEmpty()
            .ifEmpty { channel.userAgent.trim() }
            .ifEmpty { epgCustomUserAgent.trim() }
            .ifEmpty { DEFAULT_USER_AGENT }
        val ref = refererOverride?.trim().orEmpty()
            .ifEmpty { channel.referer.trim() }
            .ifEmpty { epgCustomReferer.trim() }

        val headers = mutableMapOf(
            "User-Agent" to ua,
            "Accept" to "*/*"
        )
        if (ref.isNotEmpty()) {
            headers["Referer"] = ref
        }

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(25000)
            .setDefaultRequestProperties(headers)

        val mediaSource = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(httpDataSourceFactory)
            .createMediaSource(MediaItem.fromUri(channel.url))

        trackSelector?.let { sel ->
            val paramsBuilder = sel.buildUponParameters()
                .clearVideoSizeConstraints()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, disableAudio)
            if (maxVideoHeight != null) {
                paramsBuilder.setMaxVideoSize(Int.MAX_VALUE, maxVideoHeight)
            }
            sel.setParameters(paramsBuilder)
        }

        val exo = player ?: return
        exo.setMediaSource(mediaSource)
        exo.prepare()
        exo.playWhenReady = true
    }

    private fun initPlayer() {
        player?.release()
        player = null

        val selector = DefaultTrackSelector(this).apply {
            setParameters(
                buildUponParameters()
                    .setAllowVideoMixedMimeTypeAdaptiveness(true)
                    .setAllowVideoNonSeamlessAdaptiveness(true)
                    .setAllowAudioMixedMimeTypeAdaptiveness(true)
                    .setExceedVideoConstraintsIfNecessary(true)
                    .setExceedAudioConstraintsIfNecessary(true)
                    .setExceedRendererCapabilitiesIfNecessary(true)
            )
        }
        trackSelector = selector

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(8000, 30000, 1500, 3000)
            .build()

        val renderersFactory = DefaultRenderersFactory(this).apply {
            setEnableDecoderFallback(true)
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
        }

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val exo = ExoPlayer.Builder(this, renderersFactory)
            .setTrackSelector(selector)
            .setLoadControl(loadControl)
            .build().apply {
                setAudioAttributes(audioAttrs, true)
                volume = 1f
            }

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                runOnUiThread {
                    when (playbackState) {
                        Player.STATE_BUFFERING -> bufferingOverlay?.visibility = View.VISIBLE
                        Player.STATE_READY -> {
                            bufferingOverlay?.visibility = View.GONE
                            if (retryStage != 99) {
                                retryStage = 0
                            }
                            ensureAudioTrackSelected(exo)
                            updateTechnicalStreamStats()
                        }
                        Player.STATE_ENDED, Player.STATE_IDLE -> bufferingOverlay?.visibility = View.GONE
                    }
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                runOnUiThread { updateTechnicalStreamStats() }
            }

            override fun onTracksChanged(tracks: Tracks) {
                runOnUiThread {
                    audioTrackIndex = 0
                    ensureAudioTrackSelected(exo)
                    updateTechnicalStreamStats()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                runOnUiThread {
                    val ch = currentChannel
                    val decoderErr = isDecoderError(error.errorCode)

                    if (decoderErr && ch != null) {
                        if (retryStage == 0) {
                            val audioGroups = exo.currentTracks.groups
                                .filter { it.type == C.TRACK_TYPE_AUDIO && it.length > 0 }
                            if (audioGroups.size > 1) {
                                retryStage = 1
                                audioTrackIndex = (audioTrackIndex + 1) % audioGroups.size
                                val nextGroup = audioGroups[audioTrackIndex]
                                exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                    .setOverrideForType(TrackSelectionOverride(nextGroup.mediaTrackGroup, 0))
                                    .build()
                                exo.prepare()
                                exo.playWhenReady = true
                                return@runOnUiThread
                            }
                        }

                        if (retryStage < 2) {
                            retryStage = 99
                            bufferingOverlay?.visibility = View.VISIBLE
                            showCenterHud(tr("audio_fallback_no_sound"))
                            prepareChannelWithHeaders(
                                channel = ch,
                                disableAudio = true
                            )
                            return@runOnUiThread
                        }
                    } else if (!decoderErr && ch != null && retryStage == 0) {
                        retryStage = 1
                        showCenterHud(tr("retrying_stream"))
                        bufferingOverlay?.visibility = View.VISIBLE
                        val autoRef = ch.referer.ifEmpty {
                            try {
                                val u = URL(ch.url)
                                "${u.protocol}://${u.host}/"
                            } catch (_: Exception) {
                                ""
                            }
                        }
                        prepareChannelWithHeaders(
                            channel = ch,
                            userAgentOverride = FALLBACK_USER_AGENT,
                            refererOverride = autoRef
                        )
                        return@runOnUiThread
                    }

                    bufferingOverlay?.visibility = View.GONE
                    val httpCode = generateSequence(error as Throwable?) { it.cause }
                        .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                        .firstOrNull()?.responseCode

                    val vCodec = exo.videoFormat?.codecs ?: exo.videoFormat?.sampleMimeType
                    val aCodec = exo.audioFormat?.codecs ?: exo.audioFormat?.sampleMimeType
                    val codecs = listOfNotNull(vCodec, aCodec).distinct().joinToString(" / ")

                    val detail = when {
                        httpCode != null -> "${error.errorCodeName} (HTTP $httpCode)"
                        decoderErr && codecs.isNotBlank() -> "${error.errorCodeName} [$codecs]"
                        else -> error.errorCodeName
                    }
                    showCenterHud(tr("stream_error", detail))
                }
            }
        })

        player = exo
        playerView?.player = exo
        applyVideoFormat(formatModeIndex, showToast = false)
    }

    private fun ensureAudioTrackSelected(exo: ExoPlayer) {
        if (exo.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO)) return
        val hasSelectedAudio = exo.currentTracks.groups.any { grp ->
            grp.type == C.TRACK_TYPE_AUDIO && grp.isSelected
        }
        if (!hasSelectedAudio) {
            val firstAudioGroup = exo.currentTracks.groups.firstOrNull { grp ->
                grp.type == C.TRACK_TYPE_AUDIO && grp.length > 0
            }
            if (firstAudioGroup != null) {
                val params = exo.trackSelectionParameters.buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                    .setOverrideForType(TrackSelectionOverride(firstAudioGroup.mediaTrackGroup, 0))
                    .build()
                exo.trackSelectionParameters = params
            }
        }
    }

    private fun updateTechnicalStreamStats() {
        val exo = player ?: return
        val videoFmt = exo.videoFormat
        val audioFmt = exo.audioFormat

        val codecsList = buildList {
            videoFmt?.codecs?.takeIf { it.isNotBlank() }?.let { add(it) }
                ?: videoFmt?.sampleMimeType?.substringAfter('/')?.let { add(it) }
            audioFmt?.codecs?.takeIf { it.isNotBlank() }?.let { add(it) }
                ?: audioFmt?.sampleMimeType?.substringAfter('/')?.let { add(it) }
        }
        tvCodecInfo?.text = "codecs: ${if (codecsList.isNotEmpty()) codecsList.joinToString(", ") else "auto"}"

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
        if (rightMenuButtons.isEmpty()) return
        activeMenuIndex = index.coerceIn(0, rightMenuButtons.size - 1)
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
        updateLanguageMenuLabel()
        updateTechnicalStreamStats()
        renderSavedPlaylists()
        highlightMenuIndex(activeMenuIndex)
        rightMenuScroll?.visibility = View.VISIBLE
        rightOptionsMenu?.visibility = View.VISIBLE
        topLeftStreamStats?.visibility = View.VISIBLE
        syncClockVisibility()
    }

    private fun closeRightMenu() {
        rightOptionsMenu?.visibility = View.GONE
        rightMenuScroll?.visibility = View.GONE
        topLeftStreamStats?.visibility = View.GONE
        syncClockVisibility()
    }

    private fun openChannelsDrawer() {
        uiHandler.removeCallbacks(hideMainHudRunnable)
        mainHudOverlay?.visibility = View.GONE
        closeRightMenu()
        rebuildGroupButtons()
        leftChannelsDrawer?.visibility = View.VISIBLE
        syncClockVisibility()
    }

    private fun isAnyDrawerOrMenuOpen(): Boolean {
        return rightMenuScroll?.visibility == View.VISIBLE ||
            rightOptionsMenu?.visibility == View.VISIBLE ||
            leftChannelsDrawer?.visibility == View.VISIBLE ||
            playbackTransportBar?.visibility == View.VISIBLE
    }

    private fun showMainHudTemporarily(durationMs: Long) {
        hideSystemBars()
        closeRightMenu()
        leftChannelsDrawer?.visibility = View.GONE
        tvPlaylistNameBadge?.visibility = View.GONE
        mainHudOverlay?.visibility = View.VISIBLE
        updateCurrentChannelEpgLine()
        syncClockVisibility()
        uiHandler.removeCallbacks(hideMainHudRunnable)
        uiHandler.postDelayed(hideMainHudRunnable, durationMs)
    }

    private fun applyVideoFormat(mode: Int, showToast: Boolean) {
        val pv = playerView ?: return
        val label = when (mode) {
            1 -> {
                pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                tr("video_zoom")
            }
            2 -> {
                pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
                tr("video_stretch")
            }
            else -> {
                pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                tr("video_fit")
            }
        }
        if (showToast) showCenterHud(label)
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
        if (options.isEmpty()) {
            showCenterHud(tr("audio_none"))
            return
        }
        audioTrackIndex = (audioTrackIndex + 1) % (options.size + 1)
        val builder = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
        if (audioTrackIndex < options.size) {
            val selected = options[audioTrackIndex]
            builder.setOverrideForType(TrackSelectionOverride(selected.group.mediaTrackGroup, selected.trackIndex))
            showCenterHud(tr("audio_track", selected.label))
        } else {
            showCenterHud(tr("audio_auto"))
        }
        exo.trackSelectionParameters = builder.build()
    }

    private fun toggleFavoriteCurrentChannel() {
        val ch = currentChannel ?: return
        if (favorites.contains(ch.url)) {
            favorites.remove(ch.url)
            showCenterHud(tr("removed_fav"))
        } else {
            favorites.add(ch.url)
            showCenterHud(tr("added_fav"))
        }
        prefs?.edit()?.putStringSet("favorites", favorites)?.apply()
        updateFavoriteMenuLabel()
        rebuildGroupButtons()
    }

    private fun updateFavoriteMenuLabel() {
        val ch = currentChannel
        val isFav = ch != null && favorites.contains(ch.url)
        menuItemAddFavorites?.text = if (isFav) tr("menu_rem_fav") else tr("menu_add_fav")
    }

    private fun showEditChannelDialog() {
        val ch = currentChannel ?: return
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }
        val etName = EditText(this).apply { hint = tr("ch_name_hint"); setText(ch.name) }
        val etGroup = EditText(this).apply { hint = tr("ch_group_hint"); setText(ch.group) }
        val etUrl = EditText(this).apply { hint = tr("ch_url_hint"); setText(ch.url) }
        container.addView(etName)
        container.addView(etGroup)
        container.addView(etUrl)

        AlertDialog.Builder(this)
            .setTitle(tr("edit_ch_title"))
            .setView(container)
            .setPositiveButton(tr("save")) { _, _ ->
                ch.name = etName.text.toString().trim().ifEmpty { ch.name }
                ch.group = etGroup.text.toString().trim().ifEmpty { ch.group }
                ch.url = normalizeUrl(etUrl.text.toString()).ifEmpty { ch.url }
                rebuildGroupButtons()
                filterChannels(selectedGroup, etSearchChannel?.text?.toString().orEmpty())
                playChannel(ch)
            }
            .setNegativeButton(tr("cancel"), null)
            .show()
    }

    private fun openCastSettings() {
        try {
            startActivity(Intent(Settings.ACTION_CAST_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(this, tr("cast_unavail"), Toast.LENGTH_SHORT).show()
        }
    }

    private fun playChannel(channel: TvChannel) {
        currentChannel = channel
        retryStage = 0

        prefs?.edit()
            ?.putString("last_channel_url", channel.url)
            ?.putInt("last_channel_number", channel.number)
            ?.apply()

        tvTopMiniChannel?.text = channel.name.uppercase(Locale.getDefault())
        tvCenterChannelTitle?.text = channel.name
        tvPlaylistNameBadge?.visibility = View.GONE
        tvGroupNameBadge?.text = "▶ ${channel.group.uppercase(Locale.getDefault())}"
        tvCardChannelName?.text = channel.name
        tvCardChannelNumber?.text = channel.number.toString()

        loadChannelLogoInto(ivCardChannelLogo, channel.logoUrl, activePlaylistSource)
        loadChannelLogoInto(ivTopMiniLogo, channel.logoUrl, activePlaylistSource)
        loadChannelLogoInto(ivCenterChannelLogo, channel.logoUrl, activePlaylistSource)

        updateFavoriteMenuLabel()
        updateCurrentChannelEpgLine()
        bufferingOverlay?.visibility = View.VISIBLE
        showMainHudTemporarily(4500L)

        prepareChannelWithHeaders(channel, disableAudio = false)
    }

    private fun switchChannelByOffset(offset: Int) {
        if (visibleChannels.isEmpty()) return
        currentChannelIndex = (currentChannelIndex + offset + visibleChannels.size) % visibleChannels.size
        playChannel(visibleChannels[currentChannelIndex])
    }

    private fun rebuildGroupButtons() {
        val row = groupsRow ?: return
        row.visibility = View.VISIBLE
        (row.parent as? View)?.visibility = View.VISIBLE
        row.removeAllViews()
        row.setPadding(dp(4), dp(4), dp(4), dp(4))

        val favCount = allChannels.count { favorites.contains(it.url) }
        val distinctGroups = allChannels.map { it.group.ifBlank { "GENERAL" } }.distinct()
        val groups = buildList {
            add("ALL")
            if (favCount > 0) add("FAV")
            addAll(distinctGroups)
        }

        for (grp in groups) {
            val isSelected = grp == selectedGroup
            val count = when (grp) {
                "ALL" -> allChannels.size
                "FAV" -> favCount
                else -> allChannels.count { it.group.ifBlank { "GENERAL" } == grp }
            }
            val label = when (grp) {
                "ALL" -> tr("all_channels", count)
                "FAV" -> tr("favorites_group", count)
                else -> "$grp ($count)"
            }

            val chip = TextView(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(Color.WHITE)
                setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                gravity = Gravity.CENTER
                maxLines = 1
                isClickable = true
                isFocusable = true
                background = makeRoundedBg(
                    if (isSelected) "#0284C7" else "#334155",
                    radiusDp = 16,
                    strokeHex = if (isSelected) "#7DD3FC" else "#475569"
                )
                setPadding(dp(14), dp(8), dp(14), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    rightMargin = dp(8)
                    topMargin = dp(2)
                    bottomMargin = dp(2)
                }
                setOnClickListener {
                    selectedGroup = grp
                    rebuildGroupButtons()
                    filterChannels(grp, etSearchChannel?.text?.toString().orEmpty())
                }
            }
            row.addView(chip)
        }
    }

    private fun filterChannels(group: String, query: String) {
        val fmt = clockFormat
        val byGroup = when (group) {
            "ALL" -> allChannels
            "FAV" -> allChannels.filter { favorites.contains(it.url) }
            else -> allChannels.filter { it.group.ifBlank { "GENERAL" } == group }
        }
        val q = query.trim()
        visibleChannels = if (q.isEmpty()) {
            byGroup
        } else {
            byGroup.filter { it.name.contains(q, ignoreCase = true) || it.number.toString() == q }
        }

        lvChannels?.adapter = object : ArrayAdapter<TvChannel>(this, 0, visibleChannels) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val ch = getItem(position)!!
                val row = (convertView as? LinearLayout) ?: LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8), dp(6), dp(8), dp(6))
                }
                row.removeAllViews()

                val tvNum = TextView(this@MainActivity).apply {
                    text = ch.number.toString()
                    setTextColor(Color.parseColor("#94A3B8"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    layoutParams = LinearLayout.LayoutParams(dp(28), ViewGroup.LayoutParams.WRAP_CONTENT)
                }

                val textCol = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }

                val titleRow = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }

                val favMark = if (favorites.contains(ch.url)) " ★" else ""
                val tvTitle = TextView(this@MainActivity).apply {
                    text = "${ch.name}$favMark"
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1f
                    )
                }
                titleRow.addView(tvTitle)

                val ivLogo = ImageView(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(42), dp(26)).apply {
                        leftMargin = dp(8)
                    }
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    visibility = View.GONE
                }
                loadChannelLogoInto(ivLogo, ch.logoUrl, activePlaylistSource)
                titleRow.addView(ivLogo)
                textCol.addView(titleRow)

                val curProg = currentProgramFor(ch)
                if (curProg != null) {
                    val tvSub = TextView(this@MainActivity).apply {
                        text = "${fmt.format(Date(curProg.startMillis))} ${curProg.title}"
                        setTextColor(Color.parseColor("#38BDF8"))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }
                    textCol.addView(tvSub)
                }

                row.addView(tvNum)
                row.addView(textCol)
                return row
            }
        }
    }

    private fun derivePlaylistLabel(source: String): String {
        if (source.startsWith("content://", ignoreCase = true)) {
            return resolveUriDisplayName(Uri.parse(source))
        }
        return source.substringBefore('?').substringAfterLast('/').trim().ifEmpty { "playlist.m3u" }
    }

    private fun extractAttribute(line: String, attr: String): String? {
        val quoted = Regex("""$attr\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
            .find(line)?.groupValues?.getOrNull(1)?.trim()
        if (!quoted.isNullOrEmpty()) return quoted
        val unquoted = Regex("""$attr\s*=\s*([^\s,]+)""", RegexOption.IGNORE_CASE)
            .find(line)?.groupValues?.getOrNull(1)?.trim()
        return unquoted?.takeIf { it.isNotEmpty() }
    }

    private fun normalizeUrl(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        return if (t.contains("://")) t else "https://$t"
    }

    private fun transliterateCyrillicToLatin(input: String): String {
        val map = mapOf(
            'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d",
            'е' to "e", 'ё' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i",
            'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n",
            'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t",
            'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch",
            'ш' to "sh", 'щ' to "shch", 'ъ' to "", 'ы' to "y", 'ь' to "",
            'э' to "e", 'ю' to "yu", 'я' to "ya", 'і' to "i", 'ї' to "yi",
            'є' to "ye", 'ґ' to "g"
        )
        val sb = StringBuilder(input.length)
        for (c in input.lowercase(Locale.ROOT)) {
            sb.append(map[c] ?: c)
        }
        return sb.toString()
    }

    private fun normalizeKey(raw: String): String {
        val latinized = transliterateCyrillicToLatin(raw)
        return Normalizer.normalize(latinized, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "")
    }

    private fun currentScreenBrightness(): Float {
        val b = window.attributes.screenBrightness
        return if (b in 0.01f..1.0f) {
            b
        } else {
            val sysVal = try {
                Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS)
            } catch (_: Exception) {
                180
            }
            (sysVal / 255f).coerceIn(0.05f, 1.0f)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val width = resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(1f)
        val height = resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)

        if (rightMenuScroll?.visibility == View.VISIBLE) {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN && ev.x < width - 340f * resources.displayMetrics.density) {
                closeRightMenu()
                showMainHudTemporarily(3500L)
                return true
            }
            return super.dispatchTouchEvent(ev)
        }

        if (leftChannelsDrawer?.visibility == View.VISIBLE) {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN && ev.x > leftChannelsDrawer!!.width.toFloat()) {
                leftChannelsDrawer?.visibility = View.GONE
                syncClockVisibility()
                showMainHudTemporarily(3500L)
                return true
            }
            return super.dispatchTouchEvent(ev)
        }

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gestureStartX = ev.x
                gestureStartY = ev.y
                gestureMode = null
                movedDuringGesture = false
                startVolume = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                startBrightness = currentScreenBrightness()
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - gestureStartX
                val dy = gestureStartY - ev.y
                if (abs(dx) > 20f || abs(dy) > 20f) movedDuringGesture = true

                if (gestureMode == null && gestureStartX <= 72f && dx > 50f && abs(dx) > abs(dy) * 1.2f) {
                    gestureMode = "left_drawer"
                    openChannelsDrawer()
                    return true
                }
                if (gestureMode == null && gestureStartX >= width - 72f && dx < -50f && abs(dx) > abs(dy) * 1.2f) {
                    gestureMode = "right_menu"
                    openRightMenu()
                    return true
                }
                if (gestureMode == null && abs(dy) > 28f && abs(dy) > abs(dx)) {
                    gestureMode = if (gestureStartX < width * 0.5f) "brightness" else "volume"
                }
                if (gestureMode == "brightness") {
                    val delta = dy / (height * 0.6f)
                    val nextBrightness = (startBrightness + delta).coerceIn(0.05f, 1.0f)
                    val attrs = window.attributes
                    attrs.screenBrightness = nextBrightness
                    window.attributes = attrs
                    prefs?.edit()?.putFloat("screen_brightness", nextBrightness)?.apply()
                    showCenterHud(tr("brightness_hud", (nextBrightness * 100f).toInt()))
                    return true
                }
                if (gestureMode == "volume") {
                    val steps = ((dy / (height * 0.5f)) * maxVolume).toInt()
                    val vol = (startVolume + steps).coerceIn(0, maxVolume)
                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, vol, 0)
                    showCenterHud(tr("volume_hud", (vol * 100) / maxVolume))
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
        if (leftChannelsDrawer?.visibility == View.VISIBLE && keyCode == KeyEvent.KEYCODE_BACK) {
            leftChannelsDrawer?.visibility = View.GONE
            syncClockVisibility()
            showMainHudTemporarily(3500L)
            return true
        }
        if (rightMenuScroll?.visibility == View.VISIBLE) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (rightMenuButtons.isNotEmpty()) {
                        highlightMenuIndex((activeMenuIndex + 1) % rightMenuButtons.size)
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (rightMenuButtons.isNotEmpty()) {
                        highlightMenuIndex((activeMenuIndex - 1 + rightMenuButtons.size) % rightMenuButtons.size)
                    }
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
        uiHandler.postDelayed(hideCenterHudRunnable, 1800L)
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
