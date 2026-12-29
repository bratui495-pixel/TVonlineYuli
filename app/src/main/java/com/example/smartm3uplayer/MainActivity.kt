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
        const val REMOTE_SYNC_BASE_URL = "https://tvonline-api.bratui495.workers.dev/playlist"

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

        private const val MAX_STREAM_RETRIES = 3
        private const val STALL_WATCHDOG_MS = 14000L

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

    private var streamRetryCount = 0
    private var lastAttemptedChannel: TvChannel? = null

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

    private val retryStreamRunnable = Runnable {
        val ch = lastAttemptedChannel ?: currentChannel ?: return@Runnable
        if (isFinishing || isDestroyed) return@Runnable
        streamRetryCount++
        showCenterHud("Reconnect $streamRetryCount/$MAX_STREAM_RETRIES")
        bufferingOverlay?.visibility = View.VISIBLE
        prepareChannelWithHeaders(ch, resetRetry = false)
    }

    private val stallWatchdogRunnable = Runnable {
        val exo = player ?: return@Runnable
        val ch = currentChannel ?: return@Runnable
        if (exo.playWhenReady && exo.playbackState == Player.STATE_BUFFERING && streamRetryCount < MAX_STREAM_RETRIES) {
            streamRetryCount++
            showCenterHud("Buffer retry $streamRetryCount/$MAX_STREAM_RETRIES")
            prepareChannelWithHeaders(ch, resetRetry = false)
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

    private fun buildRemoteSyncUrl(): String =
        "${REMOTE_SYNC_BASE_URL.trimEnd('/')}/${getCleanPortalDeviceId()}.m3u"

    private fun syncRemotePlaylist() {
        val cleanId = getCleanPortalDeviceId()
        val syncUrl = buildRemoteSyncUrl()
        val entry = upsertSavedPlaylist("Remote $cleanId", syncUrl, isLocal = false)
        renderSavedPlaylists()
        closeRightMenu()
        showCenterHud("Sync: $cleanId")
        activatePlaylist(entry, restoreLastChannel = false)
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

    private fun fetchRealQrBitmap(portalUrl: String, sizePx: Int): Bitmap? {
        return try {
            val qrApiUrl =
                "https://api.qrserver.com/v1/create-qr-code/?size=${sizePx}x${sizePx}&margin=16&format=png&data=${Uri.encode(portalUrl)}"
            val (conn, stream) = openHttpStreamFollowingRedirects(qrApiUrl)
            try {
                val bytes = stream.readBytes()
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } finally {
                stream.close()
                conn.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun showNetworkQrDialog() {
        val macId = getDeviceUniqueId()
        val cleanId = getCleanPortalDeviceId()
        val portalUrl = buildWebPortalUrl()
        val qrSizePx = dp(156)
        val fallbackBitmap = generateQrBitmap(portalUrl, qrSizePx)

        val scroll = ScrollView(this).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.heightPixels * 0.62f).toInt().coerceAtLeast(dp(220))
            )
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(12), dp(16), dp(14))
        }
        val tvId = TextView(this).apply {
            text = "MAC / ID: $macId ($cleanId)"
            setTextColor(Color.parseColor(COLOR_NEON_CYAN))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            maxLines = 2
        }
        val qrFrame = FrameLayout(this).apply {
            background = makeRoundedBg("#FFFFFF", 12)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(dp(172), dp(172)).apply {
                topMargin = dp(10)
                bottomMargin = dp(10)
            }
        }
        val ivQr = ImageView(this).apply {
            setImageBitmap(fallbackBitmap)
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        qrFrame.addView(ivQr)

        val tvUrl = TextView(this).apply {
            text = portalUrl
            setTextColor(Color.parseColor(COLOR_TEXT_MUTED))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.MIDDLE
        }
        root.addView(tvId)
        root.addView(qrFrame)
        root.addView(tvUrl)
        scroll.addView(root)

        ioExecutor.execute {
            val realBmp = fetchRealQrBitmap(portalUrl, 320)
            if (realBmp != null) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        ivQr.setImageBitmap(realBmp)
                    }
                }
            }
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(tr("menu_network"))
            .setView(scroll)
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

        dialog.setOnShowListener {
            styleNeonAlertDialog(dialog)
            val maxW = (resources.displayMetrics.widthPixels * 0.72f).toInt().coerceAtLeast(dp(320))
            dialog.window?.setLayout(maxW, ViewGroup.LayoutParams.WRAP_CONTENT)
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
            setCompoundDrawablesWithIntrinsicBounds(createNeonVectorIcon("web", 16, highlight = false), null, null, null)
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
                "add_playlist_btn" to "Adaugă playlist", "search_hint" to "Caută canal...",
                "video_auto_fill" to "Auto Fill", "video_16_9" to "Aspect: 16:9", "video_zoom" to "Aspect: Zoom",
                "audio_none" to "Audio: Indisponibil", "audio_track" to "Audio: %s", "audio_auto" to "Audio: Auto",
                "added_fav" to "Adăugat la Favorite", "removed_fav" to "Scos din Favorite",
                "edit_ch_title" to "Editează canal", "ch_name_hint" to "Nume canal",
                "ch_group_hint" to "Grup", "ch_url_hint" to "URL stream", "save" to "Salvează",
                "cast_unavail" to "Cast indisponibil", "stream_error" to "Eroare: %s",
                "volume_hud" to "Volum: %d%%", "brightness_hud" to "Luminozitate: %d%%",
                "copy_id" to "Copiază ID", "copy_link" to "Copiază link"
            ),
            LANG_EN to mapOf(
                "no_playlist" to "No playlist", "no_channel" to "No channel loaded", "general" to "GENERAL",
                "all_channels" to "All (%d)", "favorites_group" to "★ Favorites (%d)",
                "no_saved_playlists" to "No saved playlists", "delete_btn" to "Delete",
                "delete_title" to "Delete playlist", "delete_msg" to "Delete \"%s\"?", "cancel" to "Cancel",
                "playlist_deleted" to "Deleted: %s", "add_playlist_title" to "Add Playlist",
                "playlist_name_hint" to "Name (optional)", "playlist_url_hint" to "M3U / M3U8 URL...",
                "choose_local_file" to "Choose local M3U file", "save_and_load" to "Save & Load",
                "enter_url_or_file" to "Enter URL or file", "no_channels_found" to "No channels found",
                "playlist_error" to "Error: %s", "lang_menu" to "Language: %s",
                "lang_dialog_title" to "Interface Language", "lang_changed" to "Language: %s",
                "paused" to "Paused", "playing" to "Playing", "play_btn" to "Play", "pause_btn" to "Pause",
                "playback_controls" to "Playback controls", "menu_playlists" to "Playlists",
                "menu_audio" to "Subtitle / Audio", "menu_video_format" to "Video aspect",
                "menu_network" to "Network (QR)", "menu_add_fav" to "Add to Favorites",
                "menu_rem_fav" to "Remove from Favorites", "menu_edit_ch" to "Edit channel",
                "menu_playback" to "Playback controls", "menu_cast" to "Google Cast",
                "add_playlist_btn" to "Add playlist", "search_hint" to "Search channel...",
                "video_auto_fill" to "Auto Fill", "video_16_9" to "Aspect: 16:9", "video_zoom" to "Aspect: Zoom",
                "audio_none" to "Audio: None", "audio_track" to "Audio: %s", "audio_auto" to "Audio: Auto",
                "added_fav" to "Added to Favorites", "removed_fav" to "Removed from Favorites",
                "edit_ch_title" to "Edit channel", "ch_name_hint" to "Channel name",
                "ch_group_hint" to "Group", "ch_url_hint" to "Stream URL", "save" to "Save",
                "cast_unavail" to "Cast unavailable", "stream_error" to "Error: %s",
                "volume_hud" to "Volume: %d%%", "brightness_hud" to "Brightness: %d%%",
                "copy_id" to "Copy ID", "copy_link" to "Copy link"
            ),
            LANG_RU to mapOf(
                "no_playlist" to "Нет плейлиста", "no_channel" to "Канал не выбран", "general" to "ОБЩИЕ",
                "all_channels" to "Все (%d)", "favorites_group" to "★ Избранное (%d)",
                "no_saved_playlists" to "Нет сохранённых плейлистов", "delete_btn" to "Удалить",
                "delete_title" to "Удалить плейлист", "delete_msg" to "Удалить \"%s\"?", "cancel" to "Отмена",
                "playlist_deleted" to "Удалено: %s", "add_playlist_title" to "Добавить плейлист",
                "playlist_name_hint" to "Название (необязательно)", "playlist_url_hint" to "URL M3U / M3U8...",
                "choose_local_file" to "Выбрать локальный M3U", "save_and_load" to "Сохранить и открыть",
                "enter_url_or_file" to "Введите URL или файл", "no_channels_found" to "Каналы не найдены",
                "playlist_error" to "Ошибка: %s", "lang_menu" to "Язык: %s",
                "lang_dialog_title" to "Язык интерфейса", "lang_changed" to "Язык: %s",
                "paused" to "Пауза", "playing" to "Воспроизведение", "play_btn" to "Старт", "pause_btn" to "Пауза",
                "playback_controls" to "Управление", "menu_playlists" to "Плейлисты",
                "menu_audio" to "Аудио / Субтитры", "menu_video_format" to "Формат видео",
                "menu_network" to "Сеть (QR)", "menu_add_fav" to "В избранное",
                "menu_rem_fav" to "Убрать из избранного", "menu_edit_ch" to "Изменить канал",
                "menu_playback" to "Управление", "menu_cast" to "Google Cast",
                "add_playlist_btn" to "Добавить плейлист", "search_hint" to "Поиск канала...",
                "video_auto_fill" to "Auto Fill", "video_16_9" to "Формат: 16:9", "video_zoom" to "Формат: Zoom",
                "audio_none" to "Аудио: Нет", "audio_track" to "Аудио: %s", "audio_auto" to "Аудио: Авто",
                "added_fav" to "Добавлено в избранное", "removed_fav" to "Удалено из избранного",
                "edit_ch_title" to "Изменить канал", "ch_name_hint" to "Название канала",
                "ch_group_hint" to "Группа", "ch_url_hint" to "URL потока", "save" to "Сохранить",
                "cast_unavail" to "Cast недоступен", "stream_error" to "Ошибка: %s",
                "volume_hud" to "Громкость: %d%%", "brightness_hud" to "Яркость: %d%%",
                "copy_id" to "Копировать ID", "copy_link" to "Копировать ссылку"
            ),
            LANG_PL to mapOf(
                "no_playlist" to "Brak listy", "no_channel" to "Nie wybrano kanału", "general" to "OGÓLNE",
                "all_channels" to "Wszystkie (%d)", "favorites_group" to "★ Ulubione (%d)",
                "no_saved_playlists" to "Brak zapisanych list", "delete_btn" to "Usuń",
                "delete_title" to "Usuń listę", "delete_msg" to "Usunąć \"%s\"?", "cancel" to "Anuluj",
                "playlist_deleted" to "Usunięto: %s", "add_playlist_title" to "Dodaj listę",
                "playlist_name_hint" to "Nazwa (opcjonalnie)", "playlist_url_hint" to "URL M3U / M3U8...",
                "choose_local_file" to "Wybierz lokalny plik M3U", "save_and_load" to "Zapisz i wczytaj",
                "enter_url_or_file" to "Wpisz URL lub wybierz plik", "no_channels_found" to "Nie znaleziono kanałów",
                "playlist_error" to "Błąd: %s", "lang_menu" to "Język: %s",
                "lang_dialog_title" to "Język interfejsu", "lang_changed" to "Język: %s",
                "paused" to "Pauza", "playing" to "Odtwarzanie", "play_btn" to "Play", "pause_btn" to "Pauza",
                "playback_controls" to "Sterowanie odtwarzaniem", "menu_playlists" to "Listy odtwarzania",
                "menu_audio" to "Audio / Napisy", "menu_video_format" to "Format wideo",
                "menu_network" to "Sieć (QR)", "menu_add_fav" to "Dodaj do ulubionych",
                "menu_rem_fav" to "Usuń z ulubionych", "menu_edit_ch" to "Edytuj kanał",
                "menu_playback" to "Sterowanie odtwarzaniem", "menu_cast" to "Google Cast",
                "add_playlist_btn" to "Dodaj listę", "search_hint" to "Szukaj kanału...",
                "video_auto_fill" to "Auto Fill", "video_16_9" to "Format: 16:9", "video_zoom" to "Format: Zoom",
                "audio_none" to "Audio: Brak", "audio_track" to "Audio: %s", "audio_auto" to "Audio: Auto",
                "added_fav" to "Dodano do ulubionych", "removed_fav" to "Usunięto z ulubionych",
                "edit_ch_title" to "Edytuj kanał", "ch_name_hint" to "Nazwa kanału",
                "ch_group_hint" to "Grupa", "ch_url_hint" to "URL strumienia", "save" to "Zapisz",
                "cast_unavail" to "Cast niedostępny", "stream_error" to "Błąd: %s",
                "volume_hud" to "Głośność: %d%%", "brightness_hud" to "Jasność: %d%%",
                "copy_id" to "Kopiuj ID", "copy_link" to "Kopiuj link"
            ),
            LANG_LT to mapOf(
                "no_playlist" to "Nėra grojaraščio", "no_channel" to "Kanalas nepasirinktas", "general" to "BENDRI",
                "all_channels" to "Visi (%d)", "favorites_group" to "★ Mėgstamiausi (%d)",
                "no_saved_playlists" to "Nėra išsaugotų grojaraščių", "delete_btn" to "Trinti",
                "delete_title" to "Ištrinti grojaraštį", "delete_msg" to "Ištrinti \"%s\"?", "cancel" to "Atšaukti",
                "playlist_deleted" to "Ištrinta: %s", "add_playlist_title" to "Pridėti grojaraštį",
                "playlist_name_hint" to "Pavadinimas (nebūtina)", "playlist_url_hint" to "URL M3U / M3U8...",
                "choose_local_file" to "Pasirinkti vietinį M3U failą", "save_and_load" to "Išsaugoti ir įkelti",
                "enter_url_or_file" to "Įveskite URL arba failą", "no_channels_found" to "Kanalų nerasta",
                "playlist_error" to "Klaida: %s", "lang_menu" to "Kalba: %s",
                "lang_dialog_title" to "Sąsajos kalba", "lang_changed" to "Kalba: %s",
                "paused" to "Pauzė", "playing" to "Grojama", "play_btn" to "Groti", "pause_btn" to "Pauzė",
                "playback_controls" to "Valdymas", "menu_playlists" to "Grojaraščiai",
                "menu_audio" to "Garsas / Subtitrai", "menu_video_format" to "Vaizdo formatas",
                "menu_network" to "Tinklas (QR)", "menu_add_fav" to "Į mėgstamiausius",
                "menu_rem_fav" to "Pašalinti iš mėgstamiausių", "menu_edit_ch" to "Redaguoti kanalą",
                "menu_playback" to "Valdymas", "menu_cast" to "Google Cast",
                "add_playlist_btn" to "Pridėti grojaraštį", "search_hint" to "Ieškoti kanalo...",
                "video_auto_fill" to "Auto Fill", "video_16_9" to "Formatas: 16:9", "video_zoom" to "Formatas: Zoom",
                "audio_none" to "Garsas: Nėra", "audio_track" to "Garsas: %s", "audio_auto" to "Garsas: Auto",
                "added_fav" to "Pridėta prie mėgstamiausių", "removed_fav" to "Pašalinta iš mėgstamiausių",
                "edit_ch_title" to "Redaguoti kanalą", "ch_name_hint" to "Kanalo pavadinimas",
                "ch_group_hint" to "Grupė", "ch_url_hint" to "Srauto URL", "save" to "Išsaugoti",
                "cast_unavail" to "Cast nepasiekiamas", "stream_error" to "Klaida: %s",
                "volume_hud" to "Garsas: %d%%", "brightness_hud" to "Ryškumas: %d%%",
                "copy_id" to "Kopijuoti ID", "copy_link" to "Kopijuoti nuorodą"
            ),
            LANG_IT to mapOf(
                "no_playlist" to "Nessuna playlist", "no_channel" to "Nessun canale caricato", "general" to "GENERALE",
                "all_channels" to "Tutti (%d)", "favorites_group" to "★ Preferiti (%d)",
                "no_saved_playlists" to "Nessuna playlist salvata", "delete_btn" to "Elimina",
                "delete_title" to "Elimina playlist", "delete_msg" to "Eliminare \"%s\"?", "cancel" to "Annulla",
                "playlist_deleted" to "Eliminata: %s", "add_playlist_title" to "Aggiungi playlist",
                "playlist_name_hint" to "Nome (opzionale)", "playlist_url_hint" to "URL M3U / M3U8...",
                "choose_local_file" to "Scegli file M3U locale", "save_and_load" to "Salva e carica",
                "enter_url_or_file" to "Inserisci URL o file", "no_channels_found" to "Nessun canale trovato",
                "playlist_error" to "Errore: %s", "lang_menu" to "Lingua: %s",
                "lang_dialog_title" to "Lingua interfaccia", "lang_changed" to "Lingua: %s",
                "paused" to "In pausa", "playing" to "Riproduzione", "play_btn" to "Play", "pause_btn" to "Pausa",
                "playback_controls" to "Controlli riproduzione", "menu_playlists" to "Playlist",
                "menu_audio" to "Audio / Sottotitoli", "menu_video_format" to "Formato video",
                "menu_network" to "Rete (QR)", "menu_add_fav" to "Aggiungi ai preferiti",
                "menu_rem_fav" to "Rimuovi dai preferiti", "menu_edit_ch" to "Modifica canale",
                "menu_playback" to "Controlli riproduzione", "menu_cast" to "Google Cast",
                "add_playlist_btn" to "Aggiungi playlist", "search_hint" to "Cerca canale...",
                "video_auto_fill" to "Auto Fill", "video_16_9" to "Formato: 16:9", "video_zoom" to "Formato: Zoom",
                "audio_none" to "Audio: Non disponibile", "audio_track" to "Audio: %s", "audio_auto" to "Audio: Auto",
                "added_fav" to "Aggiunto ai preferiti", "removed_fav" to "Rimosso dai preferiti",
                "edit_ch_title" to "Modifica canale", "ch_name_hint" to "Nome canale",
                "ch_group_hint" to "Gruppo", "ch_url_hint" to "URL stream", "save" to "Salva",
                "cast_unavail" to "Cast non disponibile", "stream_error" to "Errore: %s",
                "volume_hud" to "Volume: %d%%", "brightness_hud" to "Luminosità: %d%%",
                "copy_id" to "Copia ID", "copy_link" to "Copia link"
            ),
            LANG_PT to mapOf(
                "no_playlist" to "Sem playlist", "no_channel" to "Nenhum canal carregado", "general" to "GERAL",
                "all_channels" to "Todos (%d)", "favorites_group" to "★ Favoritos (%d)",
                "no_saved_playlists" to "Nenhuma playlist salva", "delete_btn" to "Excluir",
                "delete_title" to "Excluir playlist", "delete_msg" to "Excluir \"%s\"?", "cancel" to "Cancelar",
                "playlist_deleted" to "Excluída: %s", "add_playlist_title" to "Adicionar playlist",
                "playlist_name_hint" to "Nome (opcional)", "playlist_url_hint" to "URL M3U / M3U8...",
                "choose_local_file" to "Escolher ficheiro M3U local", "save_and_load" to "Salvar e carregar",
                "enter_url_or_file" to "Insira URL ou ficheiro", "no_channels_found" to "Nenhum canal encontrado",
                "playlist_error" to "Erro: %s", "lang_menu" to "Idioma: %s",
                "lang_dialog_title" to "Idioma da interface", "lang_changed" to "Idioma: %s",
                "paused" to "Pausado", "playing" to "Reproduzindo", "play_btn" to "Play", "pause_btn" to "Pausa",
                "playback_controls" to "Controlos de reprodução", "menu_playlists" to "Playlists",
                "menu_audio" to "Áudio / Legendas", "menu_video_format" to "Formato de vídeo",
                "menu_network" to "Rede (QR)", "menu_add_fav" to "Adicionar aos favoritos",
                "menu_rem_fav" to "Remover dos favoritos", "menu_edit_ch" to "Editar canal",
                "menu_playback" to "Controlos de reprodução", "menu_cast" to "Google Cast",
                "add_playlist_btn" to "Adicionar playlist", "search_hint" to "Buscar canal...",
                "video_auto_fill" to "Auto Fill", "video_16_9" to "Formato: 16:9", "video_zoom" to "Formato: Zoom",
                "audio_none" to "Áudio: Indisponível", "audio_track" to "Áudio: %s", "audio_auto" to "Áudio: Auto",
                "added_fav" to "Adicionado aos favoritos", "removed_fav" to "Removido dos favoritos",
                "edit_ch_title" to "Editar canal", "ch_name_hint" to "Nome do canal",
                "ch_group_hint" to "Grupo", "ch_url_hint" to "URL do stream", "save" to "Salvar",
                "cast_unavail" to "Cast indisponível", "stream_error" to "Erro: %s",
                "volume_hud" to "Volume: %d%%", "brightness_hud" to "Brilho: %d%%",
                "copy_id" to "Copiar ID", "copy_link" to "Copiar link"
            )
        )
        val table = tables[uiLang] ?: tables[LANG_EN]!!
        val template = table[key] ?: tables[LANG_EN]!![key] ?: key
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
        btnRightSyncPlaylist?.text = "Sync"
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
        val labels = arrayOf(
            "Română",
            "English",
            "Русский",
            "Polski",
            "Lietuvių",
            "Italiano",
            "Português"
        )
        val checkedIdx = SUPPORTED_LANGS.indexOf(uiLang).coerceAtLeast(0)
        val dialog = AlertDialog.Builder(this)
            .setTitle(tr("lang_dialog_title"))
            .setSingleChoiceItems(labels, checkedIdx) { dlg, which ->
                uiLang = SUPPORTED_LANGS.getOrElse(which) { LANG_RO }
                prefs?.edit()
                    ?.putString("ui_lang", uiLang)
                    ?.putBoolean("first_launch_lang_asked", true)
                    ?.apply()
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
                    isLocal = lastSource.startsWith("content://", ignoreCase = true)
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
        rightSavedPlaylistsList = findViewById(R.id.rightSavedPlaylistsList)

        val plBox = rightPlaylistsBox
        if (plBox != null && btnRightSyncPlaylist == null) {
            val syncBtn = Button(this).apply {
                id = View.generateViewId()
                text = "Sync"
                isAllCaps = false
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            }
            val addIdx = btnRightAddPlaylist?.let { plBox.indexOfChild(it) } ?: -1
            if (addIdx >= 0) plBox.addView(syncBtn, addIdx + 1) else plBox.addView(syncBtn)
            btnRightSyncPlaylist = syncBtn
        }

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
        btnRightSyncPlaylist?.setOnClickListener { syncRemotePlaylist() }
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

    private fun scrollChannelsListToCurrentPosition() {
        val list = lvChannels ?: return
        if (visibleChannels.isEmpty()) return
        val activeCh = currentChannel
        val targetIdx = if (activeCh != null) {
            val found = visibleChannels.indexOfFirst { it.url == activeCh.url || it.number == activeCh.number }
            if (found >= 0) found else currentChannelIndex.coerceIn(0, visibleChannels.lastIndex)
        } else {
            currentChannelIndex.coerceIn(0, visibleChannels.lastIndex)
        }
        currentChannelIndex = targetIdx
        list.post {
            val h = list.height
            if (h > 0) list.setSelectionFromTop(targetIdx, ((h - dp(42)) / 2).coerceAtLeast(0))
            else list.setSelection(targetIdx)
        }
    }

    private fun showAddPlaylistDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(8))
        }
        val etName = EditText(this).apply { hint = tr("playlist_name_hint"); setSingleLine(true) }
        val etUrl = EditText(this).apply {
            hint = tr("playlist_url_hint")
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
        }
        val btnPickLocal = Button(this).apply {
            text = tr("choose_local_file")
            isAllCaps = false
            compoundDrawablePadding = dp(8)
            setCompoundDrawablesWithIntrinsicBounds(createNeonVectorIcon("folder", 18), null, null, null)
            setOnClickListener {
                pendingDialogNameInput = etName
                pendingDialogUrlInput = etUrl
                pickLocalPlaylistLauncher.launch(arrayOf("*/*"))
            }
        }
        container.addView(etName)
        container.addView(etUrl)
        container.addView(btnPickLocal)

        val dialog = AlertDialog.Builder(this)
            .setTitle(tr("add_playlist_title"))
            .setView(container)
            .setPositiveButton(tr("save_and_load")) { _, _ ->
                val raw = etUrl.text.toString().trim()
                if (raw.isEmpty()) {
                    Toast.makeText(this, tr("enter_url_or_file"), Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val isLocal = raw.startsWith("content://", true) || raw.startsWith("file://", true)
                val source = if (isLocal) raw else normalizeUrl(raw)
                val name = etName.text.toString().trim().ifEmpty { derivePlaylistLabel(source) }
                val entry = upsertSavedPlaylist(name, source, isLocal)
                renderSavedPlaylists()
                closeRightMenu()
                activatePlaylist(entry, restoreLastChannel = false)
            }
            .setNegativeButton(tr("cancel"), null)
            .create()

        dialog.setOnShowListener {
            styleNeonAlertDialog(dialog, listOf(etName, etUrl))
            styleNeonDialogButton(btnPickLocal, primary = false)
        }
        dialog.show()
    }

    private fun loadChannelLogoInto(imageView: ImageView?, rawLogoUrl: String, playlistSource: String) {
        val iv = imageView ?: return
        val resolvedUrl = resolveLogoUrl(rawLogoUrl, playlistSource)
        if (resolvedUrl.isEmpty() || failedLogoUrls.contains(resolvedUrl)) {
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

        ioExecutor.execute {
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
                            FileOutputStream(diskFile).use { fos -> bmp?.compress(Bitmap.CompressFormat.PNG, 85, fos) }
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
                        failedLogoUrls.add(resolvedUrl)
                        iv.visibility = View.GONE
                    }
                }
            }
        }
    }

    private fun resolveLogoUrl(rawLogo: String, playlistSource: String): String {
        val clean = rawLogo.trim()
        if (clean.isEmpty()) return ""
        if (clean.startsWith("http://", true) || clean.startsWith("https://", true)) return clean
        if (clean.startsWith("//")) return "https:$clean"
        if (!playlistSource.startsWith("content://", true) && !playlistSource.startsWith("file://", true) && playlistSource.contains("://")) {
            return "${playlistSource.substringBeforeLast('/')}/${clean.removePrefix("/")}"
        }
        return clean
    }

    private fun sha256(input: String): String =
        MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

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
            arr.put(JSONObject().apply {
                put("name", p.name)
                put("source", p.source)
                put("isLocal", p.isLocal)
            })
        }
        prefs?.edit()?.putString("saved_playlists_json", arr.toString())?.apply()
    }

    private fun upsertSavedPlaylist(name: String, source: String, isLocal: Boolean): SavedPlaylist {
        val entry = SavedPlaylist(name.trim().ifEmpty { derivePlaylistLabel(source) }, source, isLocal)
        val idx = savedPlaylists.indexOfFirst { it.source.equals(source, ignoreCase = true) }
        if (idx >= 0) savedPlaylists[idx] = entry else savedPlaylists.add(0, entry)
        persistSavedPlaylists()
        return entry
    }

    private fun confirmDeleteSavedPlaylist(index: Int) {
        if (index !in savedPlaylists.indices) return
        val item = savedPlaylists[index]
        val dialog = AlertDialog.Builder(this)
            .setTitle(tr("delete_title"))
            .setMessage(tr("delete_msg", item.name))
            .setPositiveButton(tr("delete_btn")) { _, _ -> deleteSavedPlaylist(index) }
            .setNegativeButton(tr("cancel"), null)
            .create()
        dialog.setOnShowListener { styleNeonAlertDialog(dialog) }
        dialog.show()
    }

    private fun deleteSavedPlaylist(index: Int) {
        if (index !in savedPlaylists.indices) return
        val removed = savedPlaylists.removeAt(index)
        persistSavedPlaylists()
        if (activePlaylistSource.equals(removed.source, ignoreCase = true)) {
            activePlaylistSource = ""
            activePlaylistLabel = tr("no_playlist")
            prefs?.edit()?.remove("active_playlist_source")?.remove("last_channel_url")?.apply()
            allChannels.clear()
            visibleChannels = emptyList()
            groupsRow?.removeAllViews()
            lvChannels?.adapter = null
            cancelStreamReconnectTimers()
            player?.stop()
            currentChannel = null
            lastAttemptedChannel = null
            tvCardChannelName?.text = tr("no_channel")
            tvCardChannelNumber?.text = "-"
            showBackgroundSplash(NO_PLAYLIST_SPLASH_TIMEOUT_MS)
        }
        renderSavedPlaylists()
        Toast.makeText(this, tr("playlist_deleted", removed.name), Toast.LENGTH_SHORT).show()
    }

    private fun renderSavedPlaylists() {
        val container = rightSavedPlaylistsList ?: return
        container.removeAllViews()
        if (savedPlaylists.isEmpty()) {
            container.addView(TextView(this).apply {
                text = tr("no_saved_playlists")
                setTextColor(Color.parseColor("#CBD5E1"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(dp(6), dp(8), dp(6), dp(8))
            })
            return
        }
        savedPlaylists.forEachIndexed { index, item ->
            val isActive = item.source.equals(activePlaylistSource, ignoreCase = true)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = if (isActive) {
                    makeNeonGradientBg(intArrayOf(Color.parseColor("#0C4A6E"), Color.parseColor("#4C1D95")), 10, COLOR_NEON_CYAN)
                } else {
                    makeRoundedBg(COLOR_CARD_DARK, 10, COLOR_STROKE_SUBTLE)
                }
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) }
                setPadding(dp(8), dp(6), dp(6), dp(6))
            }
            val btnLoad = TextView(this).apply {
                text = item.name
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(Color.WHITE)
                setTypeface(null, if (isActive) Typeface.BOLD else Typeface.NORMAL)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                compoundDrawablePadding = dp(8)
                setCompoundDrawablesWithIntrinsicBounds(
                    createNeonVectorIcon(if (isActive) "play_active" else if (item.isLocal) "folder" else "web", 17, isActive),
                    null, null, null
                )
                setPadding(dp(4), dp(8), dp(6), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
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
                background = makeNeonGradientBg(intArrayOf(Color.parseColor("#BE123C"), Color.parseColor("#881337")), 8, "#FDA4AF")
                setPadding(dp(10), dp(7), dp(10), dp(7))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(8) }
                setOnClickListener { confirmDeleteSavedPlaylist(index) }
            }
            row.addView(btnLoad)
            row.addView(btnDelete)
            container.addView(row)
        }
    }

    private fun activatePlaylist(entry: SavedPlaylist, restoreLastChannel: Boolean = false) {
        activePlaylistSource = entry.source
        activePlaylistLabel = entry.name
        prefs?.edit()?.putString("active_playlist_source", entry.source)?.apply()
        showBackgroundSplash(STREAM_SPLASH_FALLBACK_MS)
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
        return uri.lastPathSegment?.substringAfterLast('/')?.ifEmpty { "local_playlist.m3u" } ?: "local_playlist.m3u"
    }

    private fun openHttpStreamFollowingRedirects(
        initialUrl: String,
        userAgentOverride: String? = null,
        refererOverride: String? = null
    ): Pair<HttpURLConnection, InputStream> {
        var currentUrl = normalizeUrl(initialUrl)
        val initialHost = try { URL(currentUrl).host.orEmpty() } catch (_: Exception) { "" }
        var redirects = 0
        val ua = userAgentOverride?.trim().orEmpty().ifEmpty { customUserAgent.ifEmpty { DEFAULT_USER_AGENT } }
        val ref = refererOverride?.trim().orEmpty().ifEmpty { customReferer }

        while (redirects < 6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 25000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", ua)
                val currentHost = try { URL(currentUrl).host.orEmpty() } catch (_: Exception) { "" }
                if (ref.isNotEmpty() && (initialHost.isEmpty() || currentHost.equals(initialHost, ignoreCase = true))) {
                    setRequestProperty("Referer", ref)
                }
                setRequestProperty("Accept", "*/*")
            }
            conn.connect()
            val code = conn.responseCode
            if (code in 300..308 && code != 304) {
                val loc = conn.getHeaderField("Location")?.trim()
                conn.disconnect()
                if (loc.isNullOrEmpty()) throw Exception("HTTP $code")
                currentUrl = if (loc.contains("://")) loc else URL(URL(currentUrl), loc).toString()
                redirects++
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw Exception("HTTP $code")
            }
            val encoding = conn.contentEncoding?.lowercase(Locale.US).orEmpty()
            val bodyStream = if (encoding.contains("gzip")) GZIPInputStream(conn.inputStream) else conn.inputStream
            return conn to bodyStream
        }
        throw Exception("Too many redirects")
    }

    private fun openPlaylistNetworkStream(sourceUrl: String): Pair<HttpURLConnection, InputStream> {
        val candidates = listOfNotNull(
            customUserAgent.trim().ifEmpty { DEFAULT_USER_AGENT },
            DEFAULT_USER_AGENT,
            "Mozilla/5.0"
        ).distinct()

        var lastError: Exception? = null
        for (ua in candidates) {
            try {
                return openHttpStreamFollowingRedirects(sourceUrl, userAgentOverride = ua, refererOverride = "")
            } catch (ex: Exception) {
                lastError = ex
            }
        }
        throw lastError ?: Exception("Network error")
    }

    private fun loadM3uFromSource(entry: SavedPlaylist, restoreLastChannel: Boolean) {
        ioExecutor.execute {
            var connection: HttpURLConnection? = null
            try {
                val inputStream: InputStream = if (
                    entry.isLocal ||
                    entry.source.startsWith("content://", true) ||
                    entry.source.startsWith("file://", true)
                ) {
                    contentResolver.openInputStream(Uri.parse(entry.source)) ?: throw Exception("Cannot open file")
                } else {
                    val (conn, netStream) = openPlaylistNetworkStream(entry.source)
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

                BufferedReader(InputStreamReader(inputStream, "UTF-8")).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        val trimmed = line.replace("\r", "").trim().removePrefix("\uFEFF")
                        if (trimmed.startsWith("#EXTINF:", ignoreCase = true)) {
                            pendingGroup = extractAttribute(trimmed, "group-title")
                                ?: extractAttribute(trimmed, "tvg-group")
                                ?: "GENERAL"
                            pendingTvgId = extractAttribute(trimmed, "tvg-id").orEmpty()
                            pendingTvgName = extractAttribute(trimmed, "tvg-name").orEmpty()
                            pendingLogo = extractAttribute(trimmed, "tvg-logo").orEmpty()
                            val commaIdx = trimmed.lastIndexOf(',')
                            val afterComma = if (commaIdx != -1 && commaIdx + 1 < trimmed.length) {
                                trimmed.substring(commaIdx + 1).trim()
                            } else ""
                            pendingName = afterComma.ifEmpty { pendingTvgName }.ifEmpty { null }
                        } else if (trimmed.startsWith("#EXTGRP:", ignoreCase = true)) {
                            val grp = trimmed.substringAfter(':').trim()
                            if (grp.isNotEmpty()) pendingGroup = grp
                        } else if (trimmed.startsWith("#EXTVLCOPT:", ignoreCase = true)) {
                            val opt = trimmed.substringAfter(':').trim()
                            if (opt.startsWith("http-user-agent=", true)) pendingUserAgent = opt.substringAfter('=').trim()
                            else if (opt.startsWith("http-referrer=", true) || opt.startsWith("http-referer=", true)) {
                                pendingReferer = opt.substringAfter('=').trim()
                            }
                        } else if (trimmed.isNotEmpty() && !trimmed.startsWith("#") && !trimmed.startsWith("<")) {
                            val cleanUrl = trimmed.replace(" ", "%20")
                            val streamUrl = if (cleanUrl.contains("://")) cleanUrl
                            else if (!entry.isLocal && entry.source.contains("://")) "${entry.source.substringBeforeLast('/')}/${cleanUrl.removePrefix("/")}"
                            else cleanUrl

                            val fallbackName = streamUrl.substringBefore('?').trimEnd('/')
                                .substringAfterLast('/').substringBeforeLast('.')
                                .ifBlank { "Channel ${parsed.size + 1}" }
                            val num = parsed.size + 1
                            parsed.add(
                                TvChannel(
                                    number = num,
                                    name = pendingName ?: fallbackName,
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

                runOnUiThread {
                    if (parsed.isEmpty()) {
                        showBackgroundSplash(NO_PLAYLIST_SPLASH_TIMEOUT_MS)
                        bufferingOverlay?.visibility = View.GONE
                        Toast.makeText(this, tr("no_channels_found"), Toast.LENGTH_SHORT).show()
                        return@runOnUiThread
                    }
                    allChannels.clear()
                    allChannels.addAll(parsed)
                    selectedGroup = "ALL"
                    rebuildGroupButtons()
                    filterChannels("ALL", "", scrollToCurrent = false)

                    val targetIndex = if (restoreLastChannel) {
                        val savedUrl = prefs?.getString("last_channel_url", "").orEmpty()
                        val idxByUrl = if (savedUrl.isNotEmpty()) parsed.indexOfFirst { it.url == savedUrl } else -1
                        if (idxByUrl >= 0) idxByUrl else 0
                    } else 0

                    currentChannelIndex = targetIndex.coerceIn(0, parsed.size - 1)
                    playChannel(parsed[currentChannelIndex])
                }
            } catch (ex: Exception) {
                connection?.disconnect()
                runOnUiThread {
                    showBackgroundSplash(NO_PLAYLIST_SPLASH_TIMEOUT_MS)
                    bufferingOverlay?.visibility = View.GONE
                    Toast.makeText(this, tr("playlist_error", ex.message ?: "error"), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun cancelStreamReconnectTimers() {
        uiHandler.removeCallbacks(retryStreamRunnable)
        uiHandler.removeCallbacks(stallWatchdogRunnable)
    }

    private fun scheduleStreamReconnect(error: PlaybackException) {
        if (isFinishing || isDestroyed) return
        val httpCode = generateSequence(error as Throwable?) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()?.responseCode
        if (httpCode in listOf(401, 403, 404, 410)) {
            showCenterHud(tr("stream_error", "HTTP $httpCode"))
            return
        }
        if (streamRetryCount >= MAX_STREAM_RETRIES) {
            val detail = if (httpCode != null) "${error.errorCodeName} (HTTP $httpCode)" else error.errorCodeName
            showCenterHud(tr("stream_error", detail))
            return
        }
        val delayMs = (1500L * (1 shl streamRetryCount)).coerceAtMost(8000L)
        uiHandler.removeCallbacks(retryStreamRunnable)
        uiHandler.postDelayed(retryStreamRunnable, delayMs)
    }

    private fun prepareChannelWithHeaders(channel: TvChannel, resetRetry: Boolean = true) {
        cancelStreamReconnectTimers()
        if (resetRetry) streamRetryCount = 0
        lastAttemptedChannel = channel

        val ua = channel.userAgent.trim().ifEmpty { customUserAgent.trim() }.ifEmpty { DEFAULT_USER_AGENT }
        val ref = channel.referer.trim().ifEmpty { customReferer.trim() }
        val headers = mutableMapOf("User-Agent" to ua, "Accept" to "*/*")
        if (ref.isNotEmpty()) headers["Referer"] = ref

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10000)
            .setReadTimeoutMs(18000)
            .setDefaultRequestProperties(headers)

        val mediaSource = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(httpFactory)
            .createMediaSource(MediaItem.fromUri(channel.url))

        player?.apply {
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                .build()
            audioTrackIndex = 0
            setMediaSource(mediaSource)
            prepare()
            playWhenReady = true
        }
        uiHandler.postDelayed(stallWatchdogRunnable, STALL_WATCHDOG_MS)
    }

    private fun initPlayer() {
        player?.release()
        player = null

        val selector = DefaultTrackSelector(this)
        trackSelector = selector

        val renderersFactory = DefaultRenderersFactory(this).apply {
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            setEnableDecoderFallback(true)
        }

        val exo = ExoPlayer.Builder(this, renderersFactory)
            .setTrackSelector(selector)
            .build()

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> {
                        bufferingOverlay?.visibility = View.VISIBLE
                        uiHandler.removeCallbacks(stallWatchdogRunnable)
                        uiHandler.postDelayed(stallWatchdogRunnable, STALL_WATCHDOG_MS)
                    }
                    Player.STATE_READY -> {
                        cancelStreamReconnectTimers()
                        streamRetryCount = 0
                        bufferingOverlay?.visibility = View.GONE
                        btnPlayPause?.text = if (exo.playWhenReady) tr("pause_btn") else tr("play_btn")
                        updateTechnicalStreamStats()
                        applyVideoFormat(formatModeIndex, showToast = false)
                        if (exo.playWhenReady) dismissFullSplash(forceImmediate = false)
                    }
                    Player.STATE_ENDED -> {
                        bufferingOverlay?.visibility = View.GONE
                        val ch = currentChannel
                        if (ch != null && exo.playWhenReady && streamRetryCount < MAX_STREAM_RETRIES) {
                            scheduleStreamReconnect(
                                PlaybackException("Stream ended", null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
                            )
                        }
                    }
                    Player.STATE_IDLE -> {
                        bufferingOverlay?.visibility = View.GONE
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                btnPlayPause?.text = if (isPlaying) tr("pause_btn") else tr("play_btn")
            }

            override fun onRenderedFirstFrame() {
                applyVideoFormat(formatModeIndex, showToast = false)
                dismissFullSplash(forceImmediate = false)
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                applyVideoFormat(formatModeIndex, showToast = false)
                updateTechnicalStreamStats()
            }

            override fun onTracksChanged(tracks: Tracks) {
                audioTrackIndex = 0
                updateTechnicalStreamStats()
            }

            override fun onPlayerError(error: PlaybackException) {
                bufferingOverlay?.visibility = View.GONE
                if (streamRetryCount >= MAX_STREAM_RETRIES) {
                    showBackgroundSplash(NO_PLAYLIST_SPLASH_TIMEOUT_MS)
                }
                scheduleStreamReconnect(error)
            }
        })

        player = exo
        playerView?.player = exo
        playerView?.setShutterBackgroundColor(Color.BLACK)
        playerView?.keepScreenOn = true
        playerView?.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if ((right - left) != (oldRight - oldLeft) || (bottom - top) != (oldBottom - oldTop)) {
                applyVideoFormat(formatModeIndex, showToast = false)
            }
        }
        applyVideoFormat(formatModeIndex, showToast = false)
    }

    private fun updateTechnicalStreamStats() {
        val exo = player ?: return
        val videoFmt = exo.videoFormat
        val audioFmt = exo.audioFormat
        val vDesc = videoFmt?.codecs?.takeIf { it.isNotBlank() } ?: videoFmt?.sampleMimeType?.substringAfter('/') ?: "none"
        val aDesc = audioFmt?.codecs?.takeIf { it.isNotBlank() } ?: audioFmt?.sampleMimeType?.substringAfter('/') ?: "no-audio"
        tvCodecInfo?.text = "codecs: v=$vDesc | a=$aDesc"

        val w = videoFmt?.width ?: 0
        val h = videoFmt?.height ?: 0
        val bitrate = videoFmt?.bitrate ?: Format.NO_VALUE
        val resPart = if (w > 0 && h > 0) "${w}x${h}" else "auto"
        val bwPart = if (bitrate > 0) String.format(Locale.US, "%.2f Mbit/s", bitrate / 1_000_000.0) else "auto"
        tvResolutionInfo?.text = "resolution: $resPart, bandwidth: $bwPart"
    }

    private fun highlightMenuIndex(index: Int) {
        if (rightMenuButtons.isEmpty()) return
        activeMenuIndex = index.coerceIn(0, rightMenuButtons.size - 1)
        rightMenuButtons.forEachIndexed { idx, btn ->
            if (idx == activeMenuIndex) {
                btn.background = makeNeonGradientBg(
                    intArrayOf(Color.parseColor("#0284C7"), Color.parseColor("#7E22CE"), Color.parseColor("#C026D3")),
                    10, COLOR_NEON_CYAN
                )
                btn.setTextColor(Color.WHITE)
                btn.setTypeface(null, Typeface.BOLD)
            } else {
                btn.setBackgroundColor(Color.TRANSPARENT)
                btn.setTextColor(if (btn == menuItemNetwork) Color.parseColor(COLOR_NEON_CYAN) else Color.parseColor(COLOR_TEXT_PRIMARY))
                btn.setTypeface(null, Typeface.NORMAL)
            }
        }
        applyMenuIcons(activeMenuIndex)
    }

    private fun openRightMenu() {
        uiHandler.removeCallbacks(hideMainHudRunnable)
        mainHudOverlay?.visibility = View.GONE
        leftChannelsDrawer?.visibility = View.GONE
        playbackTransportBar?.visibility = View.GONE
        updateFavoriteMenuLabel()
        menuItemLanguage?.text = tr("lang_menu", currentLanguageDisplayName())
        menuItemNetwork?.text = tr("menu_network")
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
        filterChannels(selectedGroup, etSearchChannel?.text?.toString().orEmpty(), scrollToCurrent = true)
        leftChannelsDrawer?.visibility = View.VISIBLE
        scrollChannelsListToCurrentPosition()
        syncClockVisibility()
    }

    private fun isAnyDrawerOrMenuOpen(): Boolean =
        rightMenuScroll?.visibility == View.VISIBLE ||
            rightOptionsMenu?.visibility == View.VISIBLE ||
            leftChannelsDrawer?.visibility == View.VISIBLE ||
            playbackTransportBar?.visibility == View.VISIBLE

    private fun showMainHudTemporarily(durationMs: Long) {
        hideSystemBars()
        closeRightMenu()
        leftChannelsDrawer?.visibility = View.GONE
        tvPlaylistNameBadge?.visibility = View.GONE
        mainHudOverlay?.visibility = View.VISIBLE
        syncClockVisibility()
        uiHandler.removeCallbacks(hideMainHudRunnable)
        uiHandler.postDelayed(hideMainHudRunnable, durationMs)
    }

    private fun detectStreamRatio(): Float? {
        val vs = player?.videoSize
        val vf = player?.videoFormat
        val w = if ((vs?.width ?: 0) > 0) vs!!.width else (vf?.width ?: 0)
        val h = if ((vs?.height ?: 0) > 0) vs!!.height else (vf?.height ?: 0)
        if (w <= 0 || h <= 0) return null
        val par = when {
            (vs?.pixelWidthHeightRatio ?: 0f) > 0f -> vs!!.pixelWidthHeightRatio
            (vf?.pixelWidthHeightRatio ?: 0f) > 0f -> vf!!.pixelWidthHeightRatio
            else -> 1f
        }
        return (w.toFloat() * par) / h.toFloat()
    }

    private fun resetSurfaceTransforms(pv: PlayerView) {
        pv.scaleX = 1f
        pv.scaleY = 1f
        pv.translationX = 0f
        pv.translationY = 0f
        pv.videoSurfaceView?.apply {
            scaleX = 1f
            scaleY = 1f
            translationX = 0f
            translationY = 0f
        }
    }

    private fun applyVideoFormat(mode: Int, showToast: Boolean) {
        val pv = playerView ?: return
        val contentFrame = findContentFrame(pv)
        val normalized = mode.coerceIn(0, 2)
        formatModeIndex = normalized

        resetSurfaceTransforms(pv)

        val streamRatio = detectStreamRatio()
        val screenW = pv.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val screenH = pv.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        val screenRatio = if (screenH > 0) screenW.toFloat() / screenH.toFloat() else (16f / 9f)

        val label = when (normalized) {
            1 -> {
                contentFrame?.setAspectRatio(16f / 9f)
                pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH
                tr("video_16_9")
            }
            2 -> {
                if (streamRatio != null) contentFrame?.setAspectRatio(streamRatio)
                pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                tr("video_zoom")
            }
            else -> {
                if (streamRatio != null) {
                    contentFrame?.setAspectRatio(streamRatio)
                }
                val ratioDiff = if (streamRatio != null && streamRatio > 0f) screenRatio / streamRatio else 1f
                when {
                    streamRatio == null -> {
                        pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        tr("video_auto_fill")
                    }
                    streamRatio <= 1.42f -> {
                        if (screenRatio > 2.15f) {
                            pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            "${tr("video_auto_fill")} (4:3 Fill)"
                        } else {
                            pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            "${tr("video_auto_fill")} (4:3)"
                        }
                    }
                    ratioDiff in 0.88f..1.15f -> {
                        pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
                        "${tr("video_auto_fill")} (Fill)"
                    }
                    else -> {
                        pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        "${tr("video_auto_fill")} (16:9)"
                    }
                }
            }
        }
        contentFrame?.requestLayout()
        pv.requestLayout()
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
        applyMenuIcons(activeMenuIndex)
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
            setPadding(dp(20), dp(14), dp(20), dp(8))
        }
        val etName = EditText(this).apply { hint = tr("ch_name_hint"); setText(ch.name) }
        val etGroup = EditText(this).apply { hint = tr("ch_group_hint"); setText(ch.group) }
        val etUrl = EditText(this).apply { hint = tr("ch_url_hint"); setText(ch.url) }
        container.addView(etName)
        container.addView(etGroup)
        container.addView(etUrl)

        val dialog = AlertDialog.Builder(this)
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
            .create()
        dialog.setOnShowListener { styleNeonAlertDialog(dialog, listOf(etName, etGroup, etUrl)) }
        dialog.show()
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
        val visIdx = visibleChannels.indexOfFirst { it.url == channel.url || it.number == channel.number }
        if (visIdx >= 0) currentChannelIndex = visIdx

        prefs?.edit()
            ?.putString("last_channel_url", channel.url)
            ?.putInt("last_channel_number", channel.number)
            ?.putInt("last_visible_channel_index", currentChannelIndex)
            ?.apply()

        tvTopMiniChannel?.text = channel.name.uppercase(Locale.getDefault())
        tvCenterChannelTitle?.text = channel.name
        tvGroupNameBadge?.text = "▸ ${channel.group.uppercase(Locale.getDefault())}"
        tvCardChannelName?.text = channel.name
        tvCardChannelNumber?.text = channel.number.toString()

        loadChannelLogoInto(ivCardChannelLogo, channel.logoUrl, activePlaylistSource)
        loadChannelLogoInto(ivTopMiniLogo, channel.logoUrl, activePlaylistSource)
        loadChannelLogoInto(ivCenterChannelLogo, channel.logoUrl, activePlaylistSource)

        updateFavoriteMenuLabel()
        applyMenuIcons(activeMenuIndex)
        applyVideoFormat(formatModeIndex, showToast = false)

        if (player?.playbackState != Player.STATE_READY) showBackgroundSplash(STREAM_SPLASH_FALLBACK_MS)
        bufferingOverlay?.visibility = View.VISIBLE
        showMainHudTemporarily(4500L)
        prepareChannelWithHeaders(channel, resetRetry = true)
    }

    private fun switchChannelByOffset(offset: Int) {
        if (visibleChannels.isEmpty()) return
        currentChannelIndex = (currentChannelIndex + offset + visibleChannels.size) % visibleChannels.size
        playChannel(visibleChannels[currentChannelIndex])
    }

    private fun rebuildGroupButtons() {
        val row = groupsRow ?: return
        row.visibility = View.VISIBLE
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
            row.addView(TextView(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(Color.WHITE)
                setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                gravity = Gravity.CENTER
                maxLines = 1
                background = if (isSelected) makeNeonGradientBg(intArrayOf(Color.parseColor("#0284C7"), Color.parseColor("#9333EA")), 16, COLOR_NEON_CYAN)
                else makeRoundedBg(COLOR_CARD_DARK, 16, COLOR_STROKE_SUBTLE)
                setPadding(dp(14), dp(8), dp(14), dp(8))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    rightMargin = dp(8)
                }
                setOnClickListener {
                    selectedGroup = grp
                    rebuildGroupButtons()
                    filterChannels(grp, etSearchChannel?.text?.toString().orEmpty(), scrollToCurrent = true)
                }
            })
        }
    }

    private fun filterChannels(group: String, query: String, scrollToCurrent: Boolean = false) {
        val byGroup = when (group) {
            "ALL" -> allChannels
            "FAV" -> allChannels.filter { favorites.contains(it.url) }
            else -> allChannels.filter { it.group.ifBlank { "GENERAL" } == group }
        }
        val q = query.trim()
        visibleChannels = if (q.isEmpty()) byGroup else byGroup.filter { it.name.contains(q, true) || it.number.toString() == q }

        lvChannels?.adapter = object : ArrayAdapter<TvChannel>(this, 0, visibleChannels) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val ch = getItem(position)!!
                val isCurrent = currentChannel?.url == ch.url
                val row = (convertView as? LinearLayout) ?: LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8), dp(7), dp(8), dp(7))
                }
                row.removeAllViews()
                row.background = if (isCurrent) makeNeonGradientBg(intArrayOf(Color.parseColor("#164E63"), Color.parseColor("#3B0764")), 8, COLOR_NEON_CYAN) else null

                row.addView(TextView(this@MainActivity).apply {
                    text = ch.number.toString()
                    setTextColor(if (isCurrent) Color.parseColor(COLOR_NEON_CYAN) else Color.parseColor(COLOR_TEXT_MUTED))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    layoutParams = LinearLayout.LayoutParams(dp(32), ViewGroup.LayoutParams.WRAP_CONTENT)
                })

                val titleRow = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                titleRow.addView(TextView(this@MainActivity).apply {
                    text = ch.name
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                val ivLogo = ImageView(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(42), dp(26)).apply { leftMargin = dp(8) }
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    visibility = View.GONE
                }
                if (ch.logoUrl.isNotBlank()) loadChannelLogoInto(ivLogo, ch.logoUrl, activePlaylistSource)
                titleRow.addView(ivLogo)
                row.addView(titleRow)
                return row
            }
        }
        if (scrollToCurrent) scrollChannelsListToCurrentPosition()
    }

    private fun derivePlaylistLabel(source: String): String =
        if (source.startsWith("content://", true)) resolveUriDisplayName(Uri.parse(source))
        else source.substringBefore('?').substringAfterLast('/').trim().ifEmpty { "playlist.m3u" }

    private fun extractAttribute(line: String, attr: String): String? {
        val quoted = Regex("""$attr\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE).find(line)?.groupValues?.getOrNull(1)?.trim()
        if (!quoted.isNullOrEmpty()) return quoted
        return Regex("""$attr\s*=\s*([^\s,]+)""", RegexOption.IGNORE_CASE).find(line)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun normalizeUrl(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        return if (t.contains("://")) t else "https://$t"
    }

    private fun currentScreenBrightness(): Float {
        val b = window.attributes.screenBrightness
        return if (b in 0.01f..1.0f) b else 0.7f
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
                    val next = (startBrightness + dy / (height * 0.6f)).coerceIn(0.05f, 1.0f)
                    window.attributes = window.attributes.apply { screenBrightness = next }
                    showCenterHud(tr("brightness_hud", (next * 100f).toInt()))
                    return true
                }
                if (gestureMode == "volume") {
                    val vol = (startVolume + ((dy / (height * 0.5f)) * maxVolume).toInt()).coerceIn(0, maxVolume)
                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, vol, 0)
                    showCenterHud(tr("volume_hud", (vol * 100) / maxVolume))
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (gestureMode == null && !movedDuringGesture) {
                    if (mainHudOverlay?.visibility == View.VISIBLE) openRightMenu() else showMainHudTemporarily(4500L)
                }
                gestureMode = null
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (leftChannelsDrawer?.visibility == View.VISIBLE && keyCode == KeyEvent.KEYCODE_BACK) {
            leftChannelsDrawer?.visibility = View.GONE
            showMainHudTemporarily(3500L)
            return true
        }
        if (rightMenuScroll?.visibility == View.VISIBLE) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN -> { highlightMenuIndex((activeMenuIndex + 1) % rightMenuButtons.size); return true }
                KeyEvent.KEYCODE_DPAD_UP -> { highlightMenuIndex((activeMenuIndex - 1 + rightMenuButtons.size) % rightMenuButtons.size); return true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { rightMenuButtons.getOrNull(activeMenuIndex)?.performClick(); return true }
                KeyEvent.KEYCODE_BACK -> { closeRightMenu(); showMainHudTemporarily(3500L); return true }
            }
        } else {
            when (keyCode) {
                KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_DPAD_RIGHT -> { openRightMenu(); return true }
                KeyEvent.KEYCODE_DPAD_LEFT -> { openChannelsDrawer(); return true }
                KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_DPAD_UP -> { switchChannelByOffset(-1); return true }
                KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_DPAD_DOWN -> { switchChannelByOffset(1); return true }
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
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN
                )
        }
    }

    override fun onStop() {
        super.onStop()
        cancelStreamReconnectTimers()
        player?.playWhenReady = false
    }

    override fun onDestroy() {
        super.onDestroy()
        cancelStreamReconnectTimers()
        uiHandler.removeCallbacksAndMessages(null)
        ioExecutor.shutdownNow()
        splashFullOverlay?.animate()?.cancel()
        player?.release()
        player = null
    }
}
