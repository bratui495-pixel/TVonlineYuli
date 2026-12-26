package com.example.smartm3uplayer

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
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
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.Executors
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

private data class TrackChoice(
    val group: Tracks.Group,
    val trackIndex: Int,
    val label: String
)

class MainActivity : AppCompatActivity() {

    companion object {
        const val DEFAULT_USER_AGENT = "VLC/3.0.20 LibVLC/3.0.20"
        const val WEB_PORTAL_BASE_URL = "https://bratui495-pixel.github.io/TVonlineYuli/"
        // Înlocuiește cu endpointul tău care întoarce M3U brut per ID (ex: https://worker.example.workers.dev/playlist)
        const val REMOTE_SYNC_BASE_URL = ""

        const val LANG_RO = "ro"
        const val LANG_EN = "en"
        const val LANG_RU = "ru"
        const val LANG_PL = "pl"
        const val LANG_LT = "lt"
        const val LANG_IT = "it"
        const val LANG_PT = "pt"

        private val SUPPORTED_LANGS = listOf(LANG_RO, LANG_EN, LANG_RU, LANG_PL, LANG_LT, LANG_IT, LANG_PT)

        private const val MIN_SPLASH_DURATION_MS = 1500L
        private const val SPLASH_FADE_DURATION_MS = 300L
        private const val NO_PLAYLIST_SPLASH_TIMEOUT_MS = 1500L
        private const val STREAM_SPLASH_FALLBACK_MS = 15000L

        private const val COLOR_BG_DEEP = "#E6090B14"
        private const val COLOR_DIALOG_BG = "#0C0F20"
        private const val COLOR_CARD_DARK = "#131629"
        private const val COLOR_CARD_ELEVATED = "#1A1F38"
        private const val COLOR_NEON_CYAN = "#00D2FF"
        private const val COLOR_NEON_BLUE = "#3B82F6"
        private const val COLOR_NEON_MAGENTA = "#D946EF"
        private const val COLOR_STROKE_SUBTLE = "#2E365C"
        private const val COLOR_TEXT_PRIMARY = "#F8FAFC"
        private const val COLOR_TEXT_MUTED = "#94A3B8"
    }

    private var player: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null
    private var playerView: PlayerView? = null
    private var uiLang: String = LANG_RO

    private var splashFullOverlay: FrameLayout? = null
    private var ivFullSplashLogo: ImageView? = null
    private var splashShownAtElapsedMs: Long = 0L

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
    private var btnRightSyncPlaylist: Button? = null
    private var rightSavedPlaylistsList: LinearLayout? = null

    private var menuItemSubtitleAudio: Button? = null
    private var menuItemVideoFormat: Button? = null
    private var menuItemLanguage: Button? = null
    private var menuItemNetwork: Button? = null
    private var menuItemAddFavorites: Button? = null
    private var menuItemEditChannel: Button? = null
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
    private val ioExecutor = Executors.newFixedThreadPool(3)
    private val failedLogoUrls = mutableSetOf<String>()

    @Volatile
    private var isSyncingRemotePlaylist = false

    private val clockFormat: SimpleDateFormat
        get() = SimpleDateFormat("HH:mm", Locale.getDefault()).apply {
            timeZone = TimeZone.getDefault()
        }

    private val logoMemoryCache = object : LruCache<String, Bitmap>(120) {}
    private val logoDiskDir: File by lazy { File(cacheDir, "channel_logos").apply { mkdirs() } }

    private val clockRunnable = object : Runnable {
        override fun run() {
            tvTopClock?.text = clockFormat.format(Date())
            syncClockVisibility()
            uiHandler.postDelayed(this, 15000L)
        }
    }

    private val hideSplashRunnable = Runnable { dismissFullSplash(forceImmediate = false) }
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

    private var customUserAgent: String = DEFAULT_USER_AGENT
    private var customReferer: String = ""

    private var activePlaylistSource: String = ""
    private var activePlaylistLabel: String = "No playlist"
    private var selectedGroup: String = "ALL"
    private var currentChannel: TvChannel? = null
    private var currentChannelIndex: Int = 0
    private var formatModeIndex: Int = 0
    private var audioTrackIndex: Int = 0
    private var firstLaunchLanguagePromptShown: Boolean = false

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

    private fun findContentFrame(pv: PlayerView): AspectRatioFrameLayout? =
        pv.findViewById(androidx.media3.ui.R.id.exo_content_frame)

    private fun getDeviceUniqueId(): String {
        val saved = prefs?.getString("device_unique_mac", "")?.trim().orEmpty()
        if (saved.matches(Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}"))) {
            return saved.uppercase(Locale.US)
        }
        val androidId = try {
            Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
        } catch (_: Exception) {
            ""
        }
        val seed = androidId.ifBlank { UUID.randomUUID().toString() }
        val hash = sha256(seed)
        val generated = listOf(
            "02",
            hash.substring(2, 4),
            hash.substring(4, 6),
            hash.substring(6, 8),
            hash.substring(8, 10),
            hash.substring(10, 12)
        ).joinToString(":").uppercase(Locale.US)
        prefs?.edit()?.putString("device_unique_mac", generated)?.apply()
        return generated
    }

    private fun getCleanPortalDeviceId(): String =
        getDeviceUniqueId().uppercase(Locale.US).replace(Regex("[^A-Z0-9]"), "")

    private fun buildWebPortalUrl(): String {
        val cleanId = getCleanPortalDeviceId()
        val sep = if (WEB_PORTAL_BASE_URL.contains("?")) "&" else "?"
        return "${WEB_PORTAL_BASE_URL}${sep}id=${Uri.encode(cleanId)}"
    }

    private fun triggerManualRemoteSync() {
        if (isSyncingRemotePlaylist) return
        val cleanId = getCleanPortalDeviceId()
        val endpoint = prefs?.getString("remote_sync_endpoint", REMOTE_SYNC_BASE_URL)?.trim().orEmpty()
        if (endpoint.isEmpty()) {
            Toast.makeText(this, "Setează REMOTE_SYNC_BASE_URL (endpoint M3U raw).", Toast.LENGTH_LONG).show()
            return
        }

        isSyncingRemotePlaylist = true
        showCenterHud("Sync...")

        ioExecutor.execute {
            val result = kotlinx.coroutines.runBlocking {
                RemotePlaylistSync.syncById(
                    context = applicationContext,
                    deviceId = cleanId,
                    baseEndpointUrl = endpoint
                )
            }
            runOnUiThread {
                isSyncingRemotePlaylist = false
                result.onSuccess { cachedFile ->
                    val uriStr = Uri.fromFile(cachedFile).toString()
                    val entry = upsertSavedPlaylist("Remote $cleanId", uriStr, isLocal = true)
                    renderSavedPlaylists()
                    closeRightMenu()
                    activatePlaylist(entry, restoreLastChannel = false)
                    showCenterHud("Synced: $cleanId")
                }.onFailure { err ->
                    val msg = err.message ?: "Sync failed"
                    Toast.makeText(this, tr("playlist_error", msg), Toast.LENGTH_LONG).show()
                    showCenterHud(msg)
                }
            }
        }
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

    private fun showNetworkQrDialog() {
        val macId = getDeviceUniqueId()
        val cleanId = getCleanPortalDeviceId()
        val portalUrl = buildWebPortalUrl()
        val qrBitmap = generateQrBitmap(portalUrl, dp(200))

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(14), dp(20), dp(10))
        }
        val tvId = TextView(this).apply {
            text = "MAC / ID: $macId ($cleanId)"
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
            layoutParams = LinearLayout.LayoutParams(dp(216), dp(216)).apply {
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
        val btnSyncNow = Button(this).apply {
            text = "Sync"
            isAllCaps = true
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            }
        }
        root.addView(tvId)
        root.addView(ivQr)
        root.addView(tvUrl)
        root.addView(btnSyncNow)

        val dialog = AlertDialog.Builder(this)
            .setTitle(tr("menu_network"))
            .setView(root)
            .setPositiveButton(tr("copy_id")) { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Device ID", cleanId))
                showCenterHud("ID: $cleanId")
            }
            .setNeutralButton(tr("copy_link")) { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Portal URL", portalUrl))
                showCenterHud("URL")
            }
            .setNegativeButton(tr("cancel"), null)
            .create()

        btnSyncNow.setOnClickListener {
            dialog.dismiss()
            triggerManualRemoteSync()
        }

        dialog.setOnShowListener {
            styleNeonAlertDialog(dialog)
            styleNeonDialogButton(btnSyncNow, primary = true)
        }
        dialog.show()
    }

    private fun createNeonVectorIcon(type: String, sizeDp: Int = 20, highlight: Boolean = false): Drawable {
        val px = dp(sizeDp).coerceAtLeast(16)
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val w = px.toFloat()
        val h = px.toFloat()

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (px * 0.095f).coerceAtLeast(2f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            shader = if (highlight) {
                LinearGradient(0f, 0f, w, h, Color.WHITE, Color.parseColor("#E0F2FE"), Shader.TileMode.CLAMP)
            } else {
                LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(
                        Color.parseColor(COLOR_NEON_CYAN),
                        Color.parseColor(COLOR_NEON_BLUE),
                        Color.parseColor(COLOR_NEON_MAGENTA)
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
        }
        val fillPaint = Paint(paint).apply { style = Paint.Style.FILL }
        val pad = w * 0.16f

        when (type) {
            "playlists" -> {
                canvas.drawLine(pad, h * 0.28f, w - pad, h * 0.28f, paint)
                canvas.drawLine(pad, h * 0.50f, w * 0.65f, h * 0.50f, paint)
                canvas.drawLine(pad, h * 0.72f, w * 0.65f, h * 0.72f, paint)
                val p = Path().apply {
                    moveTo(w * 0.73f, h * 0.46f)
                    lineTo(w * 0.90f, h * 0.60f)
                    lineTo(w * 0.73f, h * 0.74f)
                    close()
                }
                canvas.drawPath(p, fillPaint)
            }
            "audio" -> {
                val speaker = Path().apply {
                    moveTo(pad, h * 0.40f)
                    lineTo(w * 0.34f, h * 0.40f)
                    lineTo(w * 0.54f, h * 0.24f)
                    lineTo(w * 0.54f, h * 0.76f)
                    lineTo(w * 0.34f, h * 0.60f)
                    lineTo(pad, h * 0.60f)
                    close()
                }
                canvas.drawPath(speaker, fillPaint)
                canvas.drawArc(RectF(w * 0.52f, h * 0.32f, w * 0.76f, h * 0.68f), -50f, 100f, false, paint)
                canvas.drawArc(RectF(w * 0.58f, h * 0.20f, w * 0.90f, h * 0.80f), -55f, 110f, false, paint)
            }
            "aspect" -> {
                canvas.drawRoundRect(RectF(pad, h * 0.22f, w - pad, h * 0.78f), w * 0.12f, h * 0.12f, paint)
                val playTri = Path().apply {
                    moveTo(w * 0.44f, h * 0.38f)
                    lineTo(w * 0.62f, h * 0.50f)
                    lineTo(w * 0.44f, h * 0.62f)
                    close()
                }
                canvas.drawPath(playTri, fillPaint)
            }
            "language", "network" -> {
                val cx = w * 0.5f
                val cy = h * 0.5f
                val r = w * 0.34f
                canvas.drawCircle(cx, cy, r, paint)
                canvas.drawOval(RectF(cx - r * 0.48f, cy - r, cx + r * 0.48f, cy + r), paint)
                canvas.drawLine(cx - r, cy, cx + r, cy, paint)
            }
            "star_filled", "star_outline" -> {
                val cx = w * 0.5f
                val cy = h * 0.5f
                val outerR = w * 0.38f
                val innerR = w * 0.16f
                val star = Path()
                for (i in 0 until 10) {
                    val angle = Math.toRadians((i * 36.0) - 90.0)
                    val radius = if (i % 2 == 0) outerR else innerR
                    val x = (cx + Math.cos(angle) * radius).toFloat()
                    val y = (cy + Math.sin(angle) * radius).toFloat()
                    if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
                }
                star.close()
                canvas.drawPath(star, if (type == "star_filled") fillPaint else paint)
            }
            "edit" -> {
                val p = Path().apply {
                    moveTo(w * 0.24f, h * 0.76f)
                    lineTo(w * 0.30f, h * 0.58f)
                    lineTo(w * 0.68f, h * 0.20f)
                    lineTo(w * 0.80f, h * 0.32f)
                    lineTo(w * 0.42f, h * 0.70f)
                    close()
                }
                canvas.drawPath(p, paint)
            }
            "controls" -> {
                canvas.drawCircle(w * 0.5f, h * 0.5f, w * 0.35f, paint)
                val tri = Path().apply {
                    moveTo(w * 0.43f, h * 0.35f)
                    lineTo(w * 0.65f, h * 0.50f)
                    lineTo(w * 0.43f, h * 0.65f)
                    close()
                }
                canvas.drawPath(tri, fillPaint)
            }
            "cast" -> {
                canvas.drawRoundRect(RectF(pad, h * 0.24f, w - pad, h * 0.76f), w * 0.08f, h * 0.08f, paint)
                canvas.drawCircle(w * 0.25f, h * 0.67f, w * 0.04f, fillPaint)
                canvas.drawArc(RectF(w * 0.13f, h * 0.55f, w * 0.37f, h * 0.79f), -90f, 90f, false, paint)
                canvas.drawArc(RectF(w * 0.06f, h * 0.48f, w * 0.44f, h * 0.86f), -90f, 90f, false, paint)
            }
            "play_active" -> {
                val tri = Path().apply {
                    moveTo(w * 0.28f, h * 0.22f)
                    lineTo(w * 0.80f, h * 0.50f)
                    lineTo(w * 0.28f, h * 0.78f)
                    close()
                }
                canvas.drawPath(tri, fillPaint)
            }
            "folder" -> {
                val folder = Path().apply {
                    moveTo(pad, h * 0.30f)
                    lineTo(w * 0.42f, h * 0.30f)
                    lineTo(w * 0.50f, h * 0.38f)
                    lineTo(w - pad, h * 0.38f)
                    lineTo(w - pad, h * 0.74f)
                    lineTo(pad, h * 0.74f)
                    close()
                }
                canvas.drawPath(folder, paint)
            }
            "web" -> {
                canvas.drawCircle(w * 0.5f, h * 0.5f, w * 0.34f, paint)
                canvas.drawLine(w * 0.16f, h * 0.5f, w * 0.84f, h * 0.5f, paint)
                canvas.drawLine(w * 0.5f, h * 0.16f, w * 0.5f, h * 0.84f, paint)
            }
            "plus" -> {
                paint.shader = null
                paint.color = Color.WHITE
                canvas.drawLine(w * 0.5f, h * 0.24f, w * 0.5f, h * 0.76f, paint)
                canvas.drawLine(w * 0.24f, h * 0.5f, w * 0.76f, h * 0.5f, paint)
            }
        }
        return BitmapDrawable(resources, bmp)
    }

    private fun makeNeonGradientBg(
        colorsHex: IntArray,
        radiusDp: Int,
        strokeHex: String? = null,
        strokeWidthDp: Int = 1
    ): GradientDrawable = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colorsHex).apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radiusDp).toFloat()
        if (strokeHex != null) setStroke(dp(strokeWidthDp), Color.parseColor(strokeHex))
    }

    private fun styleNeonInput(editText: EditText) {
        editText.apply {
            background = makeRoundedBg(COLOR_CARD_DARK, radiusDp = 10, strokeHex = COLOR_NEON_BLUE)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor(COLOR_TEXT_MUTED))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
    }

    private fun styleNeonDialogButton(btn: Button?, primary: Boolean) {
        btn?.apply {
            isAllCaps = true
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = if (primary) {
                makeNeonGradientBg(
                    intArrayOf(Color.parseColor("#0284C7"), Color.parseColor("#7E22CE"), Color.parseColor("#C026D3")),
                    radiusDp = 8,
                    strokeHex = COLOR_NEON_CYAN
                )
            } else {
                makeRoundedBg(COLOR_CARD_ELEVATED, radiusDp = 8, strokeHex = COLOR_STROKE_SUBTLE)
            }
        }
    }

    private fun styleNeonAlertDialog(dialog: AlertDialog, inputs: List<EditText> = emptyList()) {
        inputs.forEach { styleNeonInput(it) }
        dialog.window?.setBackgroundDrawable(
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor(COLOR_DIALOG_BG))
                setStroke(dp(2), Color.parseColor(COLOR_NEON_BLUE))
            }
        )
        styleNeonDialogButton(dialog.getButton(AlertDialog.BUTTON_POSITIVE), primary = true)
        styleNeonDialogButton(dialog.getButton(AlertDialog.BUTTON_NEGATIVE), primary = false)
        styleNeonDialogButton(dialog.getButton(AlertDialog.BUTTON_NEUTRAL), primary = false)
    }

    private fun applyNeonThemeToUi() {
        rightMenuScroll?.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.parseColor(COLOR_BG_DEEP))
            setStroke(dp(1), Color.parseColor("#3B2D66"))
        }
        rightOptionsMenu?.setBackgroundColor(Color.TRANSPARENT)
        rightPlaylistsBox?.background = makeRoundedBg("#101324", radiusDp = 12, strokeHex = "#2E365C")
        btnRightAddPlaylist?.apply {
            background = makeNeonGradientBg(
                intArrayOf(Color.parseColor("#0284C7"), Color.parseColor("#6D28D9"), Color.parseColor("#C026D3")),
                radiusDp = 10,
                strokeHex = COLOR_NEON_CYAN
            )
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            compoundDrawablePadding = dp(8)
            setCompoundDrawablesWithIntrinsicBounds(createNeonVectorIcon("plus", 16, highlight = true), null, null, null)
        }
        btnRightSyncPlaylist?.apply {
            background = makeRoundedBg(COLOR_CARD_ELEVATED, radiusDp = 10, strokeHex = COLOR_NEON_CYAN)
            setTextColor(Color.parseColor(COLOR_NEON_CYAN))
            setTypeface(null, Typeface.BOLD)
            compoundDrawablePadding = dp(8)
            setCompoundDrawablesWithIntrinsicBounds(createNeonVectorIcon("network", 16, highlight = false), null, null, null)
        }
        leftChannelsDrawer?.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.parseColor(COLOR_BG_DEEP))
            setStroke(dp(1), Color.parseColor("#2E365C"))
        }
        etSearchChannel?.apply {
            background = makeRoundedBg(COLOR_CARD_DARK, radiusDp = 10, strokeHex = "#3B82F6")
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor(COLOR_TEXT_MUTED))
        }
        topLeftStreamStats?.background = makeRoundedBg("#CC0B0D18", radiusDp = 10, strokeHex = "#2E365C")
        tvTopMiniChannel?.setTextColor(Color.parseColor(COLOR_NEON_CYAN))
        tvTopClock?.apply {
            background = makeRoundedBg("#CC0B0D18", radiusDp = 10, strokeHex = "#6D28D9")
            setTextColor(Color.WHITE)
        }
        tvCenterHud?.apply {
            background = makeNeonGradientBg(
                intArrayOf(Color.parseColor("#E60F172A"), Color.parseColor("#E62E1065")),
                radiusDp = 14,
                strokeHex = COLOR_NEON_CYAN
            )
            setTextColor(Color.WHITE)
        }
        playbackTransportBar?.background = makeRoundedBg("#E60B0D18", radiusDp = 14, strokeHex = "#6D28D9")
        listOfNotNull(btnPrevChannel, btnPlayPause, btnNextChannel, btnCloseTransport).forEach {
            it.background = makeRoundedBg(COLOR_CARD_ELEVATED, radiusDp = 8, strokeHex = "#3B82F6")
            it.setTextColor(Color.WHITE)
        }
        btnPlaybackControls?.apply {
            background = makeNeonGradientBg(
                intArrayOf(Color.parseColor("#0284C7"), Color.parseColor("#9333EA")),
                radiusDp = 10,
                strokeHex = COLOR_NEON_CYAN
            )
            setTextColor(Color.WHITE)
            compoundDrawablePadding = dp(6)
            setCompoundDrawablesWithIntrinsicBounds(createNeonVectorIcon("controls", 16, highlight = true), null, null, null)
        }
        applyMenuIcons(activeMenuIndex)
    }

    private fun applyMenuIcons(activeIndex: Int) {
        val isFav = currentChannel != null && favorites.contains(currentChannel!!.url)
        val items = listOf(
            menuItemPlaylists to "playlists",
            menuItemSubtitleAudio to "audio",
            menuItemVideoFormat to "aspect",
            menuItemLanguage to "language",
            menuItemNetwork to "network",
            menuItemAddFavorites to (if (isFav) "star_filled" else "star_outline"),
            menuItemEditChannel to "edit",
            menuItemPlaybackControls to "controls",
            menuItemGoogleCast to "cast"
        )
        items.forEachIndexed { idx, (btn, iconType) ->
            btn?.apply {
                compoundDrawablePadding = dp(10)
                setCompoundDrawablesWithIntrinsicBounds(
                    createNeonVectorIcon(iconType, sizeDp = 19, highlight = (idx == activeIndex)),
                    null,
                    null,
                    null
                )
            }
        }
    }

    private fun tr(key: String, vararg args: Any): String {
        val tables: Map<String, Map<String, String>> = mapOf(
            LANG_RO to mapOf(
                "no_playlist" to "Fără playlist", "no_channel" to "Niciun canal încărcat", "general" to "GENERAL",
                "all_channels" to "Toate (%d)", "favorites_group" to "★ Favorite (%d)",
                "no_saved_playlists" to "Nu ai playlisturi salvate", "delete_btn" to "Șterge",
                "delete_title" to "Șterge playlist", "delete_msg" to "Ștergi \"%s\"?", "cancel" to "Anulează",
                "playlist_deleted" to "Șters: %s", "add_playlist_title" to "Adaugă playlist",
                "playlist_name_hint" to "Nume (opțional)", "playlist_url_hint" to "URL M3U / M3U8...",
                "choose_local_file" to "Alege fișier M3U local", "save_and_load" to "Salvează și încarcă",
                "enter_url_or_file" to "Introdu URL sau fișier", "no_channels_found" to "Niciun canal găsit",
                "playlist_error" to "Eroare: %s", "lang_menu" to "Limbă: %s",
                "lang_dialog_title" to "Limbă / Language", "lang_changed" to "Limbă: %s",
                "paused" to "Pauză", "playing" to "Redare", "play_btn" to "Play", "pause_btn" to "Pauză",
                "playback_controls" to "Controale redare", "menu_playlists" to "Playlisturi",
                "menu_audio" to "Audio / Subtitrări", "menu_video_format" to "Aspect video",
                "menu_network" to "Network (QR)", "menu_add_fav" to "Adaugă la Favorite",
                "menu_rem_fav" to "Scoate din Favorite", "menu_edit_ch" to "Editează canal",
                "menu_playback" to "Controale redare", "menu_cast" to "Google Cast",
                "add_playlist_btn" to "Adaugă playlist", "sync_playlist_btn" to "Sync",
                "search_hint" to "Caută canal...",
                "video_auto_fill" to "Auto Fill", "video_16_9" to "Aspect: 16:9", "video_zoom" to "Aspect: Zoom",
                "audio_none" to "Audio: Indisponibil", "audio_track" to "Audio: %s", "audio_auto" to "Audio: Auto",
                "added_fav" to "Adăugat la Favorite", "removed_fav" to "Scos din Favorite",
                "edit_ch_title" to "Editează canal", "ch_name_hint" to "Nume canal",
                "ch_group_hint" to "Grup", "ch_url_hint" to "URL stream", "save" to "Salvează",
                "cast_unavail" to "Cast indisponibil", "stream_error" to "Eroare: %s",
                "volume_hud" to "Volum: %d%%", "brightness_hud" to "Luminozitate: %d%%",
                "copy_id" to "Copiază ID", "copy_link" to "Copiază link"
            )
        )
        val table = tables[uiLang] ?: tables[LANG_RO]!!
        val template = table[key] ?: key
        return if (args.isEmpty()) template else String.format(Locale.getDefault(), template, *args)
    }

    private fun currentLanguageDisplayName(): String = when (uiLang) {
        LANG_EN -> "English"
        LANG_RU -> "Русский"
        LANG_PL -> "Polski"
        LANG_LT -> "Lietuvių"
        LANG_IT -> "Italiano"
        LANG_PT -> "Português"
        else -> "Română"
    }

    private fun applyUiLanguage() {
        btnPlaybackControls?.text = tr("playback_controls")
        menuItemPlaylists?.text = tr("menu_playlists")
        btnRightAddPlaylist?.text = tr("add_playlist_btn")
        btnRightSyncPlaylist?.text = tr("sync_playlist_btn")
        menuItemSubtitleAudio?.text = tr("menu_audio")
        menuItemVideoFormat?.text = tr("menu_video_format")
        menuItemLanguage?.text = tr("lang_menu", currentLanguageDisplayName())
        menuItemNetwork?.text = tr("menu_network")
        updateFavoriteMenuLabel()
        menuItemEditChannel?.text = tr("menu_edit_ch")
        menuItemPlaybackControls?.text = tr("menu_playback")
        menuItemGoogleCast?.text = tr("menu_cast")
        etSearchChannel?.hint = tr("search_hint")
        btnPlayPause?.text = if (player?.isPlaying == true) tr("pause_btn") else tr("play_btn")

        if (currentChannel == null) {
            tvCardChannelName?.text = tr("no_channel")
            tvGroupNameBadge?.text = "▸ ${tr("general")}"
        }
        applyMenuIcons(activeMenuIndex)
        renderSavedPlaylists()
        rebuildGroupButtons()
        filterChannels(selectedGroup, etSearchChannel?.text?.toString().orEmpty())
    }

    private fun showLanguageSelectorDialog(markFirstLaunchDone: Boolean = false) {
        val labels = arrayOf("Română", "English", "Русский", "Polski", "Lietuvių", "Italiano", "Português")
        val checkedIdx = SUPPORTED_LANGS.indexOf(uiLang).coerceAtLeast(0)
        val dialog = AlertDialog.Builder(this)
            .setTitle(tr("lang_dialog_title"))
            .setSingleChoiceItems(labels, checkedIdx) { dlg, which ->
                uiLang = SUPPORTED_LANGS.getOrElse(which) { LANG_RO }
                prefs?.edit()?.putString("ui_lang", uiLang)?.putBoolean("first_launch_lang_asked", true)?.apply()
                applyUiLanguage()
                dlg.dismiss()
                showCenterHud(tr("lang_changed", currentLanguageDisplayName()))
            }
            .setNegativeButton(tr("cancel")) { dlg, _ ->
                if (markFirstLaunchDone) prefs?.edit()?.putBoolean("first_launch_lang_asked", true)?.apply()
                dlg.dismiss()
            }
            .create()
        dialog.setOnShowListener { styleNeonAlertDialog(dialog) }
        dialog.show()
    }

    private fun promptLanguageIfFirstLaunch() {
        val alreadyAsked = prefs?.getBoolean("first_launch_lang_asked", false) ?: false
        if (!alreadyAsked && !firstLaunchLanguagePromptShown) {
            firstLaunchLanguagePromptShown = true
            uiHandler.postDelayed({
                if (!isFinishing && !isDestroyed) showLanguageSelectorDialog(markFirstLaunchDone = true)
            }, 600L)
        }
    }

    private fun syncClockVisibility() {
        val shouldShow = mainHudOverlay?.visibility == View.VISIBLE || isAnyDrawerOrMenuOpen()
        tvTopClock?.visibility = if (shouldShow) View.VISIBLE else View.GONE
        if (shouldShow) tvTopClock?.text = clockFormat.format(Date())
    }

    private fun ensureSplashOverlayViews() {
        if (splashFullOverlay == null) {
            val root = findViewById<ViewGroup>(android.R.id.content)
            val overlay = FrameLayout(this).apply {
                id = View.generateViewId()
                setBackgroundColor(Color.BLACK)
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                isClickable = false
                isFocusable = false
            }
            val logo = ImageView(this).apply {
                id = View.generateViewId()
                setImageResource(R.drawable.app_logo)
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply {
                    val pad = dp(16)
                    setMargins(pad, pad, pad, pad)
                }
                isClickable = false
                isFocusable = false
            }
            overlay.addView(logo)
            root?.addView(overlay)
            splashFullOverlay = overlay
            ivFullSplashLogo = logo
        }
    }

    private fun showBackgroundSplash(timeoutMs: Long) {
        ensureSplashOverlayViews()
        uiHandler.removeCallbacks(hideSplashRunnable)
        val effectiveTimeout = timeoutMs.coerceAtLeast(MIN_SPLASH_DURATION_MS)
        splashShownAtElapsedMs = SystemClock.elapsedRealtime()
        splashFullOverlay?.apply {
            animate().cancel()
            alpha = 1f
            visibility = View.VISIBLE
            bringToFront()
        }
        uiHandler.postDelayed(hideSplashRunnable, effectiveTimeout)
    }

    private fun dismissFullSplash(forceImmediate: Boolean = false) {
        val overlay = splashFullOverlay ?: return
        if (overlay.visibility != View.VISIBLE && overlay.alpha == 0f) return
        val elapsed = SystemClock.elapsedRealtime() - splashShownAtElapsedMs
        val remaining = MIN_SPLASH_DURATION_MS - elapsed
        if (!forceImmediate && remaining > 0L) {
            uiHandler.removeCallbacks(hideSplashRunnable)
            uiHandler.postDelayed(hideSplashRunnable, remaining)
            return
        }
        uiHandler.removeCallbacks(hideSplashRunnable)
        if (forceImmediate) {
            overlay.animate().cancel()
            overlay.visibility = View.GONE
            overlay.alpha = 1f
            return
        }
        overlay.animate().alpha(0f).setDuration(SPLASH_FADE_DURATION_MS).withEndAction {
            overlay.visibility = View.GONE
            overlay.alpha = 1f
        }.start()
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
        window.attributes = window.attributes.apply { screenBrightness = savedBrightness }

        customUserAgent = prefs?.getString("custom_user_agent", DEFAULT_USER_AGENT)?.trim().orEmpty().ifEmpty { DEFAULT_USER_AGENT }
        customReferer = prefs?.getString("custom_referer", "")?.trim().orEmpty()
        uiLang = prefs?.getString("ui_lang", LANG_RO)?.takeIf { it in SUPPORTED_LANGS } ?: LANG_RO
        getDeviceUniqueId()

        bindViews()
        applyNeonThemeToUi()
        showBackgroundSplash(NO_PLAYLIST_SPLASH_TIMEOUT_MS)

        initPlayer()
        setupListeners()

        favorites.addAll(prefs?.getStringSet("favorites", emptySet()).orEmpty())
        loadSavedPlaylistsFromPrefs()
        applyUiLanguage()
        promptLanguageIfFirstLaunch()

        formatModeIndex = prefs?.getInt("format_mode", 0)?.coerceIn(0, 2) ?: 0
        applyVideoFormat(formatModeIndex, showToast = false)

        uiHandler.post(clockRunnable)
        showMainHudTemporarily(4500L)

        val lastSource = prefs?.getString("active_playlist_source", "").orEmpty()
        if (lastSource.isNotEmpty()) {
            val match = savedPlaylists.firstOrNull { it.source == lastSource }
                ?: SavedPlaylist(
                    name = derivePlaylistLabel(lastSource),
                    source = lastSource,
                    isLocal = lastSource.startsWith("content://", ignoreCase = true) || lastSource.startsWith("file://", ignoreCase = true)
                )
            activatePlaylist(match, restoreLastChannel = true)
        } else {
            rightPlaylistsBox?.visibility = View.VISIBLE
            openRightMenu()
        }
    }

    private fun bindViews() {
        splashFullOverlay = findViewById(R.id.splashFullOverlay)
        ivFullSplashLogo = findViewById(R.id.ivFullSplashLogo)
        ensureSplashOverlayViews()

        playerView = findViewById(R.id.playerView)
        bufferingOverlay = findViewById(R.id.bufferingOverlay)
        tvCenterChannelTitle = findViewById(R.id.tvCenterChannelTitle)

        topLeftStreamStats = findViewById(R.id.topLeftStreamStats)
        tvTopMiniChannel = findViewById(R.id.tvTopMiniChannel)
        tvCodecInfo = findViewById(R.id.tvCodecInfo)
        tvResolutionInfo = findViewById(R.id.tvResolutionInfo)

        tvTopClock = findViewById(R.id.tvTopClock)
        mainHudOverlay = findViewById(R.id.mainHudOverlay)
        tvPlaylistNameBadge = findViewById<TextView>(R.id.tvPlaylistNameBadge)?.apply { visibility = View.GONE }
        tvGroupNameBadge = findViewById(R.id.tvGroupNameBadge)
        tvCardChannelName = findViewById(R.id.tvCardChannelName)
        tvCardChannelNumber = findViewById(R.id.tvCardChannelNumber)
        btnPlaybackControls = findViewById(R.id.btnPlaybackControls)

        if (tvCardChannelName != null && ivCardChannelLogo == null) {
            val logoView = ImageView(this).apply {
                id = View.generateViewId()
                layoutParams = LinearLayout.LayoutParams(dp(56), dp(36)).apply { leftMargin = dp(10) }
                scaleType = ImageView.ScaleType.FIT_CENTER
                visibility = View.GONE
            }
            ivCardChannelLogo = logoView
            (tvCardChannelName?.parent as? ViewGroup)?.addView(logoView)
        }
        if (tvTopMiniChannel != null && ivTopMiniLogo == null) {
            val topLogo = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(24)).apply { leftMargin = dp(6) }
                scaleType = ImageView.ScaleType.FIT_CENTER
                visibility = View.GONE
            }
            ivTopMiniLogo = topLogo
            (tvTopMiniChannel?.parent as? ViewGroup)?.addView(topLogo)
        }
        if (tvCenterChannelTitle != null && ivCenterChannelLogo == null) {
            val centerLogo = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(30)).apply { leftMargin = dp(8) }
                scaleType = ImageView.ScaleType.FIT_CENTER
                visibility = View.GONE
            }
            ivCenterChannelLogo = centerLogo
            (tvCenterChannelTitle?.parent as? ViewGroup)?.addView(centerLogo)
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

        if (rightPlaylistsBox != null && btnRightSyncPlaylist == null) {
            val syncBtn = Button(this).apply {
                id = View.generateViewId()
                text = tr("sync_playlist_btn")
                isAllCaps = false
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(6)
                }
            }
            val addIdx = btnRightAddPlaylist?.let { rightPlaylistsBox!!.indexOfChild(it) } ?: -1
            if (addIdx >= 0) rightPlaylistsBox?.addView(syncBtn, addIdx + 1) else rightPlaylistsBox?.addView(syncBtn)
            btnRightSyncPlaylist = syncBtn
        }

        rightSavedPlaylistsList = findViewById(R.id.rightSavedPlaylistsList)

        menuItemSubtitleAudio = findViewById(R.id.menuItemSubtitleAudio)
        menuItemVideoFormat = findViewById(R.id.menuItemVideoFormat)
        menuItemAddFavorites = findViewById(R.id.menuItemAddFavorites)
        menuItemEditChannel = findViewById(R.id.menuItemEditChannel)
        menuItemPlaybackControls = findViewById(R.id.menuItemPlaybackControls)
        menuItemGoogleCast = findViewById(R.id.menuItemGoogleCast)

        val menuParent = rightOptionsMenu
        if (menuParent != null) {
            val videoIdx = menuItemVideoFormat?.let { menuParent.indexOfChild(it) } ?: -1
            if (menuItemLanguage == null) {
                val langBtn = Button(this).apply {
                    id = View.generateViewId()
                    isAllCaps = false
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(Color.parseColor(COLOR_TEXT_PRIMARY))
                    setBackgroundColor(Color.TRANSPARENT)
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) }
                }
                if (videoIdx >= 0) menuParent.addView(langBtn, videoIdx + 1) else menuParent.addView(langBtn)
                menuItemLanguage = langBtn
            }
            if (menuItemNetwork == null) {
                val netBtn = Button(this).apply {
                    id = View.generateViewId()
                    isAllCaps = false
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(Color.parseColor(COLOR_NEON_CYAN))
                    setBackgroundColor(Color.TRANSPARENT)
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) }
                }
                val langIdx = menuItemLanguage?.let { menuParent.indexOfChild(it) } ?: -1
                if (langIdx >= 0) menuParent.addView(netBtn, langIdx + 1) else menuParent.addView(netBtn)
                menuItemNetwork = netBtn
            }
        }

        rightMenuButtons = listOfNotNull(
            menuItemPlaylists,
            menuItemSubtitleAudio,
            menuItemVideoFormat,
            menuItemLanguage,
            menuItemNetwork,
            menuItemAddFavorites,
            menuItemEditChannel,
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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt().coerceAtLeast(1)

    private fun makeRoundedBg(fillHex: String, radiusDp: Int, strokeHex: String? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(Color.parseColor(fillHex))
            if (strokeHex != null) setStroke(dp(1), Color.parseColor(strokeHex))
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
        btnRightAddPlaylist?.setOnClickListener { showAddPlaylistDialog() }
        btnRightSyncPlaylist?.setOnClickListener { triggerManualRemoteSync() }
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
            showLanguageSelectorDialog(markFirstLaunchDone = true)
        }
        menuItemNetwork?.setOnClickListener {
            highlightMenuIndex(rightMenuButtons.indexOf(menuItemNetwork))
            showNetworkQrDialog()
        }
        menuItemAddFavorites?.setOnClickListener {
            highlightMenuIndex(rightMenuButtons.indexOf(menuItemAddFavorites))
            toggleFavoriteCurrentChannel()
        }
        menuItemEditChannel?.setOnClickListener {
            highlightMenuIndex(rightMenuButtons.indexOf(menuItemEditChannel))
            showEditChannelDialog()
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
                prefs?.edit()?.putInt("last_visible_channel_index", position)?.apply()
                leftChannelsDrawer?.visibility = View.GONE
                syncClockVisibility()
                playChannel(visibleChannels[position])
            }
        }
    }

    // Restul metodelor (scrollChannelsListToCurrentPosition, showAddPlaylistDialog, loadM3uFromSource,
    // initPlayer, openRightMenu, closeRightMenu, playChannel, dispatchTouchEvent, onKeyDown, onStop, onDestroy)
    // rămân identice cu fișierul tău original.
}
