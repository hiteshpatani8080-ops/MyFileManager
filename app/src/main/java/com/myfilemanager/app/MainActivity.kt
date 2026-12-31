package com.myfilemanager.app

import android.animation.ObjectAnimator
import android.app.Dialog
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.TextWatcher
import android.text.format.Formatter
import android.text.style.ForegroundColorSpan
import android.util.LruCache
import android.util.Size
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.webkit.MimeTypeMap
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.ArrayList
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private data class IconAliasPreset(
        val label: String,
        val hex: String,
        val aliasSuffix: String
    )

    private val launcherIconPresets = listOf(
        IconAliasPreset("Red", "#D32F2F", ".MainActivity.Red"),
        IconAliasPreset("Pink", "#C2185B", ".MainActivity.Pink"),
        IconAliasPreset("Purple", "#7B1FA2", ".MainActivity.Purple"),
        IconAliasPreset("Deep Purple", "#512DA8", ".MainActivity.Deep_purple"),
        IconAliasPreset("Indigo", "#303F9F", ".MainActivity.Indigo"),
        IconAliasPreset("Blue", "#1976D2", ".MainActivity.Blue"),
        IconAliasPreset("Light Blue", "#0288D1", ".MainActivity.Light_blue"),
        IconAliasPreset("Cyan", "#0097A7", ".MainActivity.Cyan"),
        IconAliasPreset("Teal", "#00796B", ".MainActivity.Teal"),
        IconAliasPreset("Light Green", "#689F38", ".MainActivity.Light_green"),
        IconAliasPreset("Lime", "#AFB42B", ".MainActivity.Lime"),
        IconAliasPreset("Yellow", "#FBC02D", ".MainActivity.Yellow"),
        IconAliasPreset("Amber", "#FFA000", ".MainActivity.Amber"),
        IconAliasPreset("Orange", "#F57C00", ".MainActivity.Orange"),
        IconAliasPreset("Deep Orange", "#E64A19", ".MainActivity.Deep_orange"),
        IconAliasPreset("Brown", "#5D4037", ".MainActivity.Brown"),
        IconAliasPreset("Blue Grey", "#455A64", ".MainActivity.Blue_grey"),
        IconAliasPreset("Grey Black", "#212121", ".MainActivity.Grey_black")
    )

    private val prefs by lazy { getSharedPreferences("my_fm_prefs", Context.MODE_PRIVATE) }
    private val ioExecutor = Executors.newFixedThreadPool(2)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var searchRunnable: Runnable? = null
    private val scanGeneration = AtomicInteger(0)
    private var favPathSnapshot: Set<String> = emptySet()

    private lateinit var memoryCache: LruCache<String, Bitmap>
    private val apkIconCache = LruCache<String, Drawable>(48)
    private val folderCountCache = ConcurrentHashMap<String, Int>()
    private val dateFormatter = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
    private val diskCacheDir: File by lazy { File(cacheDir, "thumbs").apply { mkdirs() } }

    private var currentDir: File = Environment.getExternalStorageDirectory()
    private var allCategoryFiles: List<File> = emptyList()
    private var displayedFiles: MutableList<File> = mutableListOf()
    private val selectedFiles: MutableSet<File> = mutableSetOf()
    private var isSelectionMode = false
    private var isCategoryView = false
    private var activeCategoryName: String? = null
    private var activeDocTab = "All"
    private var activeTab = "storage"

    private var clipboardFiles: List<File> = emptyList()
    private var isCutMode = false

    private val allVideoExts = setOf("mp4", "mkv", "avi", "mov", "3gp", "webm", "flv", "wmv", "ts", "m4v")
    private val allAudioExts = setOf("mp3", "wav", "m4a", "flac", "ogg", "aac", "opus", "amr")
    private val archiveExts = setOf("zip", "rar", "7z", "tar", "gz")
    private val textViewerExts = setOf("txt", "json", "log", "xml", "csv", "md", "kt", "java", "py", "html")

    private var audioPlayer: MediaPlayer? = null
    private var miniAudioBar: LinearLayout? = null
    private var audioSeekRunnable: Runnable? = null
    private var pausedAudioByLifecycle = false

    private var transferProgressBar: LinearLayout? = null
    private var tvStorageSummary: TextView? = null
    private var pbStorageBar: ProgressBar? = null

    private data class PdfPreviewResult(
        val bitmap: Bitmap? = null,
        val isLocked: Boolean = false
    )

    private var isGridView: Boolean
        get() = prefs.getBoolean("is_grid_view", false)
        set(v) = prefs.edit().putBoolean("is_grid_view", v).apply()

    private var launcherIconHex: String
        get() = prefs.getString("launcher_icon_hex", "#1976D2") ?: "#1976D2"
        set(v) = prefs.edit().putString("launcher_icon_hex", v).apply()

    private var launcherAliasSuffix: String
        get() = prefs.getString("launcher_alias_suffix", ".MainActivity") ?: ".MainActivity"
        set(v) = prefs.edit().putString("launcher_alias_suffix", v).apply()

    private fun refreshFavSnapshot() {
        favPathSnapshot = (prefs.getStringSet("favourites", emptySet()) ?: emptySet()).toSet()
    }

    private fun currentViewScopeKey(): String {
        val root = Environment.getExternalStorageDirectory()
        return when {
            isCategoryView && activeCategoryName != null ->
                "cat_${activeCategoryName!!.lowercase(Locale.ROOT)}"
            activeTab == "recent" -> "tab_recent"
            currentDir == vaultDir -> "vault"
            currentDir == root -> "storage_root"
            else -> "dir_${getCacheKey(currentDir)}"
        }
    }

    private fun isGridForCurrentScope(): Boolean {
        val key = "grid_${currentViewScopeKey()}"
        return if (prefs.contains(key)) prefs.getBoolean(key, false) else isGridView
    }

    private fun setGridForCurrentScope(grid: Boolean) {
        prefs.edit().putBoolean("grid_${currentViewScopeKey()}", grid).apply()
    }

    private var sortField: String
        get() = prefs.getString("sort_field", "name") ?: "name"
        set(v) = prefs.edit().putString("sort_field", v).apply()

    private var sortReverse: Boolean
        get() = prefs.getBoolean("sort_reverse", false)
        set(v) = prefs.edit().putBoolean("sort_reverse", v).apply()

    private var showHidden: Boolean
        get() = prefs.getBoolean("show_hidden", false)
        set(v) = prefs.edit().putBoolean("show_hidden", v).apply()

    private var iconMode: String
        get() = prefs.getString("icon_mode", "3d") ?: "3d"
        set(v) = prefs.edit().putString("icon_mode", v).apply()

    private var isDarkMode: Boolean
        get() = prefs.getBoolean("is_dark_mode", true)
        set(v) = prefs.edit().putBoolean("is_dark_mode", v).apply()

    private var useFingerprintForVault: Boolean
        get() = prefs.getBoolean("vault_fingerprint", true)
        set(v) = prefs.edit().putBoolean("vault_fingerprint", v).apply()

    private val vaultDir: File by lazy { File(filesDir, "private_vault").apply { mkdirs() } }
    private var vaultFailedAttempts = 0
    private var vaultLockoutUntilMs = 0L
    private var permissionPromptShown = false
    private var vaultPin: String?
        get() = prefs.getString("vault_pin", null)
        set(v) = prefs.edit().putString("vault_pin", v).apply()

    private fun hashVaultPin(pin: String, salt: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest("$salt:$pin".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    private fun hasVaultPin(): Boolean =
        !prefs.getString("vault_pin_hash", null).isNullOrBlank() || !vaultPin.isNullOrBlank()

    private fun saveVaultPin(pin: String) {
        val salt = UUID.randomUUID().toString()
        val hash = hashVaultPin(pin, salt)
        prefs.edit()
            .putString("vault_pin_salt", salt)
            .putString("vault_pin_hash", hash)
            .remove("vault_pin")
            .apply()
    }

    private fun verifyVaultPin(pin: String): Boolean {
        val salt = prefs.getString("vault_pin_salt", null)
        val savedHash = prefs.getString("vault_pin_hash", null)
        if (!salt.isNullOrBlank() && !savedHash.isNullOrBlank()) {
            return hashVaultPin(pin, salt) == savedHash
        }
        val legacyPin = vaultPin ?: return false
        val ok = pin == legacyPin
        if (ok) saveVaultPin(pin)
        return ok
    }

    private lateinit var rootContainer: LinearLayout
    private lateinit var topBarNormal: LinearLayout
    private lateinit var btnBack: TextView
    private lateinit var topBarSelection: LinearLayout
    private lateinit var tvSelectionCount: TextView
    private lateinit var btnSelectAllPill: TextView
    private lateinit var tvTitle: TextView
    private lateinit var tvPath: TextView
    private lateinit var typeSection: LinearLayout
    private lateinit var docTabsScroll: HorizontalScrollView
    private lateinit var docTabsRow: LinearLayout
    private lateinit var tvEmptyState: TextView
    private lateinit var recyclerView: RecyclerView
    private lateinit var bottomNavBar: LinearLayout
    private lateinit var bottomActionBar: LinearLayout
    private lateinit var pasteBanner: LinearLayout
    private lateinit var tvPasteInfo: TextView

    private lateinit var fileAdapter: FileAdapter

    private var pendingIconTargetFolder: File? = null

    private fun folderIconKey(dir: File): String = "folder_icon_${getCacheKey(dir)}"

    private fun getFolderCustomIconFile(dir: File): File? {
        if (!dir.isDirectory) return null
        val relName = prefs.getString(folderIconKey(dir), null) ?: return null
        val f = File(filesDir, relName)
        return if (f.exists()) f else null
    }

    private fun setFolderCustomIcon(dir: File, sourceFile: File) {
        val iconName = "folder_icon_${getCacheKey(dir)}.png"
        val outFile = File(filesDir, iconName)
        sourceFile.inputStream().use { input ->
            FileOutputStream(outFile).use { output -> input.copyTo(output) }
        }
        prefs.edit().putString(folderIconKey(dir), iconName).apply()
    }

    private fun clearFolderCustomIcon(dir: File) {
        val relName = prefs.getString(folderIconKey(dir), null)
        if (relName != null) {
            File(filesDir, relName).delete()
        }
        prefs.edit().remove(folderIconKey(dir)).apply()
    }

    private val pickCustomIconLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val targetFolder = pendingIconTargetFolder
                val tempFile = File(cacheDir, "picked_icon_temp.png")
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempFile).use { output -> input.copyTo(output) }
                }
                if (targetFolder != null && targetFolder.isDirectory) {
                    setFolderCustomIcon(targetFolder, tempFile)
                    pendingIconTargetFolder = null
                    memoryCache.remove("folder_icon_${targetFolder.absolutePath}")
                    fileAdapter.notifyDataSetChanged()
                    Toast.makeText(this, "Icon updated for ${targetFolder.name}", Toast.LENGTH_SHORT).show()
                } else {
                    val outFile = File(filesDir, "custom_folder_icon.png")
                    tempFile.copyTo(outFile, overwrite = true)
                    memoryCache.remove("global_custom_folder_icon")
                    iconMode = "custom"
                    fileAdapter.notifyDataSetChanged()
                    Toast.makeText(this, "Custom folder icon applied!", Toast.LENGTH_SHORT).show()
                }
                tempFile.delete()
            } catch (e: Exception) {
                pendingIconTargetFolder = null
                Toast.makeText(this, "Failed to load icon: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        } else {
            pendingIconTargetFolder = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(
            if (isDarkMode) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        )
        super.onCreate(savedInstanceState)

        refreshFavSnapshot()
        val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024).toInt()
        val cacheSizeKb = (maxMemoryKb / 10).coerceAtLeast(3072)
        memoryCache = object : LruCache<String, Bitmap>(cacheSizeKb) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int = bitmap.byteCount / 1024
        }

        checkStoragePermission()
        buildUI()
        setContentView(rootContainer)
        setupBackDispatcher()
        applyEdgeToEdgeInsets()
        refreshStorageBar()
        loadDirectory(currentDir)
    }

    override fun onPause() {
        super.onPause()
        searchRunnable?.let { mainHandler.removeCallbacks(it) }
        audioSeekRunnable?.let { mainHandler.removeCallbacks(it) }
        try {
            val mp = audioPlayer
            if (mp != null && mp.isPlaying) {
                mp.pause()
                pausedAudioByLifecycle = true
                miniAudioBar?.findViewWithTag<TextView>("btn_play")?.text = "▶"
            }
        } catch (_: Exception) {
        }
    }

    override fun onResume() {
        super.onResume()
        refreshFavSnapshot()
        refreshStorageBar()
        if (pausedAudioByLifecycle) {
            pausedAudioByLifecycle = false
            try {
                audioPlayer?.start()
                miniAudioBar?.findViewWithTag<TextView>("btn_play")?.text = "⏸"
                startAudioSeekUpdater()
            } catch (_: Exception) {
            }
        }
    }

    override fun onStop() {
        super.onStop()
        audioSeekRunnable?.let { mainHandler.removeCallbacks(it) }
        searchRunnable?.let { mainHandler.removeCallbacks(it) }
        memoryCache.trimToSize((memoryCache.maxSize() * 0.75f).toInt())
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_MODERATE) {
            memoryCache.trimToSize(memoryCache.maxSize() / 2)
            apkIconCache.trimToSize(apkIconCache.maxSize() / 2)
        }
    }

    override fun onDestroy() {
        scanGeneration.incrementAndGet()
        releaseAudioPlayer()
        searchRunnable?.let { mainHandler.removeCallbacks(it) }
        ioExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun checkStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager() && !permissionPromptShown) {
                permissionPromptShown = true
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(intent)
                } catch (_: Exception) {
                    try {
                        startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    private fun setupBackDispatcher() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                this@MainActivity.onBackPressed()
            }
        })
    }

    private fun applyEdgeToEdgeInsets() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val baseTopLeft = topBarNormal.paddingLeft
        val baseTopTop = topBarNormal.paddingTop
        val baseTopRight = topBarNormal.paddingRight
        val baseNavBottom = bottomNavBar.paddingBottom
        val baseActionBottom = bottomActionBar.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { _, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            topBarNormal.setPadding(
                baseTopLeft + safe.left,
                baseTopTop + safe.top,
                baseTopRight + safe.right,
                topBarNormal.paddingBottom
            )
            topBarSelection.setPadding(
                baseTopLeft + safe.left,
                baseTopTop + safe.top,
                baseTopRight + safe.right,
                topBarSelection.paddingBottom
            )
            bottomNavBar.setPadding(
                safe.left,
                bottomNavBar.paddingTop,
                safe.right,
                baseNavBottom + safe.bottom
            )
            bottomActionBar.setPadding(
                safe.left,
                bottomActionBar.paddingTop,
                safe.right,
                baseActionBottom + safe.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(rootContainer)
    }

    private fun bgColor() = if (isDarkMode) Color.parseColor("#000000") else Color.parseColor("#F5F5F5")
    private fun surfaceColor() = if (isDarkMode) Color.parseColor("#16161E") else Color.parseColor("#FFFFFF")
    private fun textPrimary() = if (isDarkMode) Color.parseColor("#FFFFFF") else Color.parseColor("#111111")
    private fun textSecondary() = if (isDarkMode) Color.parseColor("#9E9E9E") else Color.parseColor("#666666")
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun formatItemCount(count: Int): String =
        if (count == 1) "1 item" else "$count items"

    private fun refreshStorageBar() {
        val tv = tvStorageSummary ?: return
        val pb = pbStorageBar ?: return
        try {
            val stat = StatFs(Environment.getExternalStorageDirectory().absolutePath)
            val total = stat.totalBytes.coerceAtLeast(1L)
            val avail = stat.availableBytes.coerceAtLeast(0L)
            val used = (total - avail).coerceAtLeast(0L)
            val pct = ((used * 100f) / total).toInt().coerceIn(0, 100)
            pb.progress = pct
            tv.text = "Used ${Formatter.formatFileSize(this, used)} / ${Formatter.formatFileSize(this, total)} ($pct%)"
        } catch (_: Exception) {
            tv.text = "Storage info unavailable"
        }
    }

    private fun getExtBadgeColor(ext: String): Int {
        return when (ext.lowercase(Locale.ROOT)) {
            in allVideoExts -> Color.parseColor("#00ACC1")
            "gif" -> Color.parseColor("#AB47BC")
            "jpg", "jpeg", "png", "webp", "bmp" -> Color.parseColor("#43A047")
            in allAudioExts -> Color.parseColor("#EC407A")
            "pdf" -> Color.parseColor("#E53935")
            in archiveExts -> Color.parseColor("#FB8C00")
            "apk" -> Color.parseColor("#7CB342")
            else -> Color.parseColor("#546E7A")
        }
    }

    private fun getCacheKey(file: File): String {
        val raw = "${file.absolutePath}_${file.lastModified()}_${file.length()}"
        val md = MessageDigest.getInstance("MD5")
        return md.digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun colorDistSq(c1: Int, c2: Int): Int {
        val dr = Color.red(c1) - Color.red(c2)
        val dg = Color.green(c1) - Color.green(c2)
        val db = Color.blue(c1) - Color.blue(c2)
        return dr * dr + dg * dg + db * db
    }

    private fun findNearestPreset(hex: String): IconAliasPreset {
        val target = try {
            Color.parseColor(hex)
        } catch (_: Exception) {
            Color.parseColor("#1976D2")
        }
        return launcherIconPresets.minByOrNull { preset ->
            colorDistSq(target, Color.parseColor(preset.hex))
        } ?: launcherIconPresets[5]
    }

    private fun createColorSwatchDrawable(hex: String, sizeDp: Int = 20): Drawable {
        val parsed = try {
            Color.parseColor(hex)
        } catch (_: Exception) {
            Color.parseColor("#1976D2")
        }
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(parsed)
            setSize(dp(sizeDp), dp(sizeDp))
        }
    }

    private fun applyNearestLauncherAlias(hex: String, useDefaultMain: Boolean = false) {
        val pm = packageManager
        val chosenPreset = findNearestPreset(hex)
        val chosenSuffix = if (useDefaultMain) ".MainActivity" else chosenPreset.aliasSuffix

        val mainComponent = ComponentName(this, "$packageName.MainActivity")
        val aliasComponents = launcherIconPresets.map { preset ->
            ComponentName(this, "$packageName${preset.aliasSuffix}")
        }

        var updatedAny = false
        try {
            val mainState = if (chosenSuffix == ".MainActivity") {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            pm.setComponentEnabledSetting(mainComponent, mainState, PackageManager.DONT_KILL_APP)
            updatedAny = true
        } catch (_: Exception) {
        }

        aliasComponents.forEach { comp ->
            val targetState = if (comp.className.endsWith(chosenSuffix)) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            try {
                pm.setComponentEnabledSetting(comp, targetState, PackageManager.DONT_KILL_APP)
                updatedAny = true
            } catch (_: Exception) {
            }
        }

        if (updatedAny) {
            launcherAliasSuffix = chosenSuffix
        } else {
            Toast.makeText(this, "Launcher aliases not present in manifest", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAppIconColourDialog() {
        val dialog = BottomSheetDialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(24))
            background = GradientDrawable().apply {
                setColor(surfaceColor())
                cornerRadii = floatArrayOf(
                    dp(24).toFloat(), dp(24).toFloat(),
                    dp(24).toFloat(), dp(24).toFloat(),
                    0f, 0f, 0f, 0f
                )
            }
        }

        val currentPreset = findNearestPreset(launcherIconHex)
        var selectedIndex = launcherIconPresets.indexOf(currentPreset).coerceAtLeast(0)
        var selectedDefaultMain = false

        val previewCard = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(92), dp(92)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(18)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(22).toFloat()
                setColor(Color.parseColor(launcherIconPresets[selectedIndex].hex))
            }
        }
        val previewFolder = ImageView(this).apply {
            setImageResource(R.drawable.ic_folder_3d)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = FrameLayout.LayoutParams(dp(58), dp(58), Gravity.CENTER)
        }
        previewCard.addView(previewFolder)
        root.addView(previewCard)

        val stripHeight = dp(48)
        val thumbWidth = dp(12)
        val sliderStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                stripHeight
            )
        }

        val segments = launcherIconPresets.mapIndexed { idx, preset ->
            val seg = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, stripHeight, 1f)
                setBackgroundColor(Color.parseColor(preset.hex))
            }
            val thumb = View(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    thumbWidth,
                    stripHeight + dp(10),
                    Gravity.CENTER
                )
                background = GradientDrawable().apply {
                    cornerRadius = dp(4).toFloat()
                    setColor(Color.parseColor(preset.hex))
                    setStroke(dp(2), Color.WHITE)
                }
                visibility = if (idx == selectedIndex) View.VISIBLE else View.GONE
            }
            seg.addView(thumb)
            sliderStrip.addView(seg)
            seg to thumb
        }

        val tvHexCode = TextView(this).apply {
            text = launcherIconPresets[selectedIndex].hex
            textSize = 16f
            setTextColor(textPrimary())
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(18))
        }

        fun syncSliderUI() {
            val active = launcherIconPresets[selectedIndex]
            (previewCard.background as? GradientDrawable)?.setColor(Color.parseColor(active.hex))
            segments.forEachIndexed { idx, (_, thumb) ->
                thumb.visibility = if (idx == selectedIndex) View.VISIBLE else View.GONE
            }
            tvHexCode.text = if (selectedDefaultMain) "DEFAULT" else active.hex
        }

        fun updateIndexFromX(x: Float) {
            val w = sliderStrip.width.coerceAtLeast(1)
            val fraction = (x / w.toFloat()).coerceIn(0f, 0.9999f)
            selectedDefaultMain = false
            selectedIndex = (fraction * launcherIconPresets.size).toInt()
                .coerceIn(0, launcherIconPresets.lastIndex)
            syncSliderUI()
        }

        sliderStrip.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    sliderStrip.parent?.requestDisallowInterceptTouchEvent(true)
                    updateIndexFromX(event.x)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    sliderStrip.parent?.requestDisallowInterceptTouchEvent(false)
                    true
                }
                else -> false
            }
        }
        root.addView(sliderStrip)
        root.addView(tvHexCode)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val btnDefault = Button(this).apply {
            text = "Default"
            setOnClickListener {
                selectedDefaultMain = true
                selectedIndex = 5
                launcherIconHex = "#1976D2"
                applyNearestLauncherAlias("#1976D2", useDefaultMain = true)
                dialog.dismiss()
                Toast.makeText(
                    this@MainActivity,
                    "Default icon set. Force stop app if launcher caches old icon.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        val btnCancel = Button(this).apply {
            text = "Cancel"
            setOnClickListener { dialog.dismiss() }
        }
        val btnOk = Button(this).apply {
            text = "OK"
            setOnClickListener {
                val chosenHex = launcherIconPresets[selectedIndex].hex
                launcherIconHex = chosenHex
                applyNearestLauncherAlias(chosenHex, useDefaultMain = false)
                dialog.dismiss()
                Toast.makeText(
                    this@MainActivity,
                    "Icon colour updated to ${launcherIconPresets[selectedIndex].label}. Force stop if needed.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        btnRow.addView(btnDefault)
        btnRow.addView(btnCancel)
        btnRow.addView(btnOk)
        root.addView(btnRow)

        dialog.setContentView(root)
        dialog.show()
    }

    private fun getApkIcon(file: File): Drawable? {
        return try {
            val pm = packageManager
            val pkgInfo = pm.getPackageArchiveInfo(file.absolutePath, 0) ?: return null
            val appInfo = pkgInfo.applicationInfo ?: return null
            appInfo.sourceDir = file.absolutePath
            appInfo.publicSourceDir = file.absolutePath
            pm.getApplicationIcon(appInfo)
        } catch (_: Exception) {
            null
        }
    }

    private fun renderTxtPreview(file: File): Bitmap? {
        return try {
            val lines = file.bufferedReader().use { reader ->
                buildList { repeat(4) { add(reader.readLine() ?: return@repeat) } }
            }
            if (lines.isEmpty()) return null
            val bmp = Bitmap.createBitmap(dp(92), dp(112), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.parseColor("#1E1E26"))
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E0E0E0")
                textSize = dp(9).toFloat()
            }
            var y = dp(18).toFloat()
            lines.forEach { line ->
                canvas.drawText(line.take(18), dp(8).toFloat(), y, paint)
                y += dp(18).toFloat()
            }
            bmp
        } catch (_: Exception) {
            null
        }
    }

    private fun renderPdfPreviewWithLock(file: File): PdfPreviewResult {
        return try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { pdf ->
                    if (pdf.pageCount <= 0) return PdfPreviewResult()
                    pdf.openPage(0).use { page ->
                        val bmp = Bitmap.createBitmap(dp(144), dp(176), Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        PdfPreviewResult(bitmap = bmp, isLocked = false)
                    }
                }
            }
        } catch (_: SecurityException) {
            PdfPreviewResult(isLocked = true)
        } catch (e: Exception) {
            val msg = e.message?.lowercase(Locale.ROOT) ?: ""
            if ("password" in msg || "encrypt" in msg || "lock" in msg || "protect" in msg) {
                PdfPreviewResult(isLocked = true)
            } else {
                PdfPreviewResult()
            }
        }
    }

    private fun showTextFileViewer(file: File) {
        val content = try {
            file.inputStream().bufferedReader().use { reader ->
                val chars = CharArray(64 * 1024)
                val read = reader.read(chars)
                if (read <= 0) "" else String(chars, 0, read)
            }
        } catch (e: Exception) {
            "Could not read file: ${e.message}"
        }

        val scroll = ScrollView(this).apply {
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val tv = TextView(this).apply {
            text = content.ifEmpty { "(Empty file)" }
            textSize = 12f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(Color.parseColor("#E0E0E0"))
            setTextIsSelectable(true)
        }
        scroll.addView(tv)

        AlertDialog.Builder(this)
            .setTitle(file.name)
            .setView(scroll)
            .setPositiveButton("Close", null)
            .setNeutralButton("Open with") { _, _ ->
                try {
                    val uri = FileProvider.getUriForFile(this, "$packageName.provider", file)
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "text/plain")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(intent, "Open with"))
                } catch (_: Exception) {
                }
            }
            .show()
    }

    private fun showPdfViewerDialog(file: File) {
        val fd = try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot open PDF: ${e.message}", Toast.LENGTH_LONG).show()
            return
        }
        val renderer = try {
            PdfRenderer(fd)
        } catch (_: Exception) {
            fd.close()
            Toast.makeText(this, "PDF is locked or unsupported", Toast.LENGTH_LONG).show()
            return
        }
        if (renderer.pageCount <= 0) {
            renderer.close()
            fd.close()
            Toast.makeText(this, "PDF has no pages", Toast.LENGTH_SHORT).show()
            return
        }

        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(14), dp(12), dp(10))
            setBackgroundColor(Color.parseColor("#16161E"))
        }
        val tvPageInfo = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 15f
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnJump = TextView(this).apply {
            text = "Jump"
            setTextColor(Color.parseColor("#64B5F6"))
            paint.isFakeBoldText = true
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        val btnClose = TextView(this).apply {
            text = "✕"
            setTextColor(Color.WHITE)
            textSize = 18f
            setPadding(dp(10), dp(4), dp(6), dp(4))
            setOnClickListener { dialog.dismiss() }
        }
        topBar.addView(tvPageInfo)
        topBar.addView(btnJump)
        topBar.addView(btnClose)
        root.addView(topBar)

        val navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(14))
            setBackgroundColor(Color.parseColor("#16161E"))
        }

        val imgView = ZoomableImageView(this) {
            val vis = if (topBar.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            topBar.visibility = vis
            navBar.visibility = vis
        }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(imgView)

        var currentPage = 0
        fun renderPage(index: Int) {
            val safeIndex = index.coerceIn(0, renderer.pageCount - 1)
            currentPage = safeIndex
            ioExecutor.execute {
                if (!dialog.isShowing || isFinishing || isDestroyed) return@execute
                val bmp = try {
                    renderer.openPage(safeIndex).use { page ->
                        val w = resources.displayMetrics.widthPixels.coerceAtLeast(720)
                        val h = ((w.toFloat() / page.width.coerceAtLeast(1)) * page.height).toInt().coerceAtLeast(1)
                        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                            eraseColor(Color.WHITE)
                            page.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                } catch (_: Exception) {
                    null
                }
                runOnUiThread {
                    if (!dialog.isShowing || isFinishing || isDestroyed) return@runOnUiThread
                    if (bmp != null) {
                        imgView.setImageBitmap(bmp)
                        imgView.resetZoom()
                    }
                    tvPageInfo.text = "${file.name}  (${currentPage + 1}/${renderer.pageCount})"
                }
            }
        }

        val btnPrev = Button(this).apply {
            text = "Prev"
            setOnClickListener { if (currentPage > 0) renderPage(currentPage - 1) }
        }
        val btnNext = Button(this).apply {
            text = "Next"
            setOnClickListener { if (currentPage < renderer.pageCount - 1) renderPage(currentPage + 1) }
        }
        navBar.addView(btnPrev)
        navBar.addView(btnNext)
        root.addView(navBar)

        btnJump.setOnClickListener {
            val input = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                hint = "1 .. ${renderer.pageCount}"
            }
            AlertDialog.Builder(this)
                .setTitle("Jump to page")
                .setView(input)
                .setPositiveButton("Go") { _, _ ->
                    val target = input.text.toString().toIntOrNull()
                    if (target != null && target in 1..renderer.pageCount) {
                        renderPage(target - 1)
                    } else {
                        Toast.makeText(this, "Enter 1 to ${renderer.pageCount}", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        dialog.setOnDismissListener {
            try { renderer.close() } catch (_: Exception) {}
            try { fd.close() } catch (_: Exception) {}
        }

        dialog.setContentView(root)
        dialog.show()
        renderPage(0)
    }

    private fun applyFavSubtitle(file: File, baseText: String): CharSequence {
        if (!favPathSnapshot.contains(file.absolutePath)) return baseText
        val combined = "♥  $baseText"
        return SpannableString(combined).apply {
            setSpan(
                ForegroundColorSpan(Color.parseColor("#EF5350")),
                0, 1,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    private fun getCachedThumbnail(file: File, isVideo: Boolean): Bitmap? {
        val key = getCacheKey(file)
        memoryCache.get(key)?.let { return it }

        val diskFile = File(diskCacheDir, "$key.jpg")
        if (diskFile.exists()) {
            BitmapFactory.decodeFile(diskFile.absolutePath)?.let { bmp ->
                memoryCache.put(key, bmp)
                return bmp
            }
        }

        val bmp: Bitmap? = try {
            if (isVideo) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ThumbnailUtils.createVideoThumbnail(file, Size(144, 144), null)
                } else {
                    @Suppress("DEPRECATION")
                    ThumbnailUtils.createVideoThumbnail(file.absolutePath, MediaStore.Images.Thumbnails.MINI_KIND)
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                var sample = 1
                while (bounds.outWidth / sample > 256 || bounds.outHeight / sample > 256) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeFile(file.absolutePath, opts)
            }
        } catch (_: Exception) {
            null
        }

        if (bmp != null) {
            memoryCache.put(key, bmp)
            try {
                FileOutputStream(diskFile).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 75, out)
                }
            } catch (_: Exception) {
            }
        }
        return bmp
    }

    private fun setImageWallpaper(file: File) {
        val options = arrayOf("Home screen", "Lock screen", "Both")
        AlertDialog.Builder(this)
            .setTitle("Set as wallpaper")
            .setItems(options) { _, which ->
                val progressDialog = AlertDialog.Builder(this)
                    .setMessage("Setting wallpaper...")
                    .setCancelable(false)
                    .create()
                progressDialog.show()

                ioExecutor.execute {
                    try {
                        val wm = WallpaperManager.getInstance(this)
                        val dm = resources.displayMetrics
                        val reqW = dm.widthPixels.coerceAtLeast(720)
                        val reqH = dm.heightPixels.coerceAtLeast(1280)

                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(file.absolutePath, bounds)
                        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                            runOnUiThread {
                                progressDialog.dismiss()
                                Toast.makeText(this, "Could not decode image", Toast.LENGTH_SHORT).show()
                            }
                            return@execute
                        }

                        var sample = 1
                        while ((bounds.outWidth / sample) > reqW * 2 || (bounds.outHeight / sample) > reqH * 2) {
                            sample *= 2
                        }
                        val opts = BitmapFactory.Options().apply {
                            inSampleSize = sample
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        }
                        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts)
                        if (decoded == null) {
                            runOnUiThread {
                                progressDialog.dismiss()
                                Toast.makeText(this, "Could not decode image", Toast.LENGTH_SHORT).show()
                            }
                            return@execute
                        }

                        val bmp = if (decoded.width > reqW * 1.5f || decoded.height > reqH * 1.5f) {
                            val scale = minOf(reqW.toFloat() / decoded.width, reqH.toFloat() / decoded.height)
                            val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
                            val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
                            Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                                if (it != decoded) decoded.recycle()
                            }
                        } else {
                            decoded
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            val flags = when (which) {
                                0 -> WallpaperManager.FLAG_SYSTEM
                                1 -> WallpaperManager.FLAG_LOCK
                                else -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                            }
                            wm.setBitmap(bmp, null, true, flags)
                        } else {
                            wm.setBitmap(bmp)
                        }
                        runOnUiThread {
                            progressDialog.dismiss()
                            Toast.makeText(this, "Wallpaper updated", Toast.LENGTH_SHORT).show()
                        }
                    } catch (_: SecurityException) {
                        runOnUiThread {
                            progressDialog.dismiss()
                            try {
                                val uri = FileProvider.getUriForFile(this, "$packageName.provider", file)
                                val intent = Intent(Intent.ACTION_ATTACH_DATA).apply {
                                    setDataAndType(uri, "image/*")
                                    putExtra("mimeType", "image/*")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                startActivity(Intent.createChooser(intent, "Set as"))
                            } catch (e: Exception) {
                                Toast.makeText(this, "Wallpaper failed: ${e.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    } catch (e: Exception) {
                        runOnUiThread {
                            progressDialog.dismiss()
                            Toast.makeText(this, "Wallpaper failed: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            .show()
    }

    private fun setAudioAsRingtone(file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(this)) {
            AlertDialog.Builder(this)
                .setTitle("Allow system settings")
                .setMessage("Allow \"Modify system settings\" so this app can set ringtones.")
                .setPositiveButton("Open settings") { _, _ ->
                    try {
                        startActivity(
                            Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                                data = Uri.parse("package:$packageName")
                            }
                        )
                    } catch (_: Exception) {
                        Toast.makeText(this, "Cannot open settings", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }

        val choices = arrayOf("Phone ringtone", "Notification sound", "Alarm sound")
        AlertDialog.Builder(this)
            .setTitle("Set as")
            .setItems(choices) { _, which ->
                ioExecutor.execute {
                    try {
                        val toneType = when (which) {
                            0 -> RingtoneManager.TYPE_RINGTONE
                            1 -> RingtoneManager.TYPE_NOTIFICATION
                            else -> RingtoneManager.TYPE_ALARM
                        }
                        val uri = insertAudioIntoMediaStore(file, toneType)
                        if (uri == null) {
                            runOnUiThread {
                                Toast.makeText(this, "Could not register audio file", Toast.LENGTH_SHORT).show()
                            }
                            return@execute
                        }
                        RingtoneManager.setActualDefaultRingtoneUri(this, toneType, uri)
                        runOnUiThread {
                            Toast.makeText(this, "Updated ${choices[which].lowercase(Locale.ROOT)}", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        runOnUiThread {
                            Toast.makeText(this, "Ringtone failed: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            .show()
    }

    private fun insertAudioIntoMediaStore(file: File, toneType: Int): Uri? {
        val resolver = contentResolver
        val mime = getMimeType(file).takeIf { it.startsWith("audio/") } ?: "audio/*"
        val title = file.nameWithoutExtension.ifEmpty { file.name }

        val targetDir = when (toneType) {
            RingtoneManager.TYPE_NOTIFICATION -> Environment.DIRECTORY_NOTIFICATIONS
            RingtoneManager.TYPE_ALARM -> Environment.DIRECTORY_ALARMS
            else -> Environment.DIRECTORY_RINGTONES
        }

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val idProj = arrayOf(MediaStore.Audio.Media._ID)
            val toneValues = ContentValues().apply {
                put(MediaStore.Audio.Media.IS_RINGTONE, toneType == RingtoneManager.TYPE_RINGTONE)
                put(MediaStore.Audio.Media.IS_NOTIFICATION, toneType == RingtoneManager.TYPE_NOTIFICATION)
                put(MediaStore.Audio.Media.IS_ALARM, toneType == RingtoneManager.TYPE_ALARM)
            }

            resolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                idProj,
                "${MediaStore.MediaColumns.DATA}=?",
                arrayOf(file.absolutePath),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val uri = Uri.withAppendedPath(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        cursor.getLong(0).toString()
                    )
                    resolver.update(uri, toneValues, null, null)
                    return uri
                }
            }

            resolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                idProj,
                "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
                arrayOf(file.name, "%$targetDir%"),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val uri = Uri.withAppendedPath(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        cursor.getLong(0).toString()
                    )
                    resolver.update(uri, toneValues, null, null)
                    return uri
                }
            }

            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Audio.Media.TITLE, title)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, targetDir)
                putAll(toneValues)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
            uri
        } else {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DATA, file.absolutePath)
                put(MediaStore.MediaColumns.TITLE, title)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.IS_RINGTONE, toneType == RingtoneManager.TYPE_RINGTONE)
                put(MediaStore.Audio.Media.IS_NOTIFICATION, toneType == RingtoneManager.TYPE_NOTIFICATION)
                put(MediaStore.Audio.Media.IS_ALARM, toneType == RingtoneManager.TYPE_ALARM)
            }
            val baseUri = MediaStore.Audio.Media.getContentUriForPath(file.absolutePath) ?: return null
            resolver.delete(baseUri, "${MediaStore.MediaColumns.DATA}=?", arrayOf(file.absolutePath))
            resolver.insert(baseUri, values)
        }
    }

    private fun exportVaultBackupZip() {
        val vaultFiles = vaultDir.listFiles() ?: emptyArray()
        if (vaultFiles.isEmpty()) {
            Toast.makeText(this, "Vault is empty", Toast.LENGTH_SHORT).show()
            return
        }
        val outDir = File(Environment.getExternalStorageDirectory(), "Download").apply { mkdirs() }
        val backupZip = File(outDir, "Vault_Backup_${System.currentTimeMillis()}.zip")

        val progressDialog = AlertDialog.Builder(this)
            .setTitle("Backing up Vault")
            .setMessage("Creating ZIP backup...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        ioExecutor.execute {
            var count = 0
            try {
                ZipOutputStream(FileOutputStream(backupZip).buffered()).use { zos ->
                    fun addEntry(f: File, base: String) {
                        val entryName = if (base.isEmpty()) f.name else "$base/${f.name}"
                        if (f.isDirectory) {
                            f.listFiles()?.forEach { addEntry(it, entryName) }
                        } else {
                            zos.putNextEntry(ZipEntry(entryName))
                            FileInputStream(f).use { it.copyTo(zos, bufferSize = 64 * 1024) }
                            zos.closeEntry()
                            count++
                        }
                    }
                    vaultFiles.forEach { addEntry(it, "") }
                }
                runOnUiThread {
                    progressDialog.dismiss()
                    Toast.makeText(this, "Vault backup saved ($count files) in Download", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    progressDialog.dismiss()
                    Toast.makeText(this, "Backup failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun buildUI() {
        rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor())
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        topBarNormal = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(14), dp(12), dp(8))
        }
        btnBack = TextView(this).apply {
            text = "←"
            textSize = 22f
            setTextColor(textPrimary())
            setPadding(dp(4), dp(6), dp(14), dp(6))
            visibility = View.GONE
            setOnClickListener { onBackPressed() }
        }
        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        tvTitle = TextView(this).apply {
            text = "Storage"
            textSize = 24f
            setTextColor(textPrimary())
            paint.isFakeBoldText = true
        }
        tvPath = TextView(this).apply {
            text = ""
            textSize = 12f
            setTextColor(textSecondary())
            maxLines = 1
            visibility = View.GONE
        }
        titleBox.addView(tvTitle)
        titleBox.addView(tvPath)
        topBarNormal.addView(btnBack)
        topBarNormal.addView(titleBox)

        topBarNormal.addView(createIconBtn("🔍") { showMiSearchScreen() })
        topBarNormal.addView(createIconBtn("⚙️") { showFeatureSettingsSheet() })
        topBarNormal.addView(createIconBtn("⋮") { showTopOverflowMenu(it) })

        topBarSelection = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(14), dp(12), dp(10))
            visibility = View.GONE
            setBackgroundColor(surfaceColor())
        }
        val btnCloseSel = createIconBtn("✕") { exitSelectionMode() }
        tvSelectionCount = TextView(this).apply {
            text = "0 selected"
            textSize = 18f
            setTextColor(textPrimary())
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(8)
                rightMargin = dp(8)
            }
        }
        btnSelectAllPill = TextView(this).apply {
            text = "Select all"
            textSize = 12f
            paint.isFakeBoldText = true
            setPadding(dp(14), dp(7), dp(14), dp(7))
            setOnClickListener {
                if (displayedFiles.isNotEmpty() && selectedFiles.size == displayedFiles.size) {
                    selectedFiles.clear()
                } else {
                    selectedFiles.clear()
                    selectedFiles.addAll(displayedFiles)
                }
                updateSelectionUI()
                fileAdapter.notifyDataSetChanged()
            }
        }
        topBarSelection.addView(btnCloseSel)
        topBarSelection.addView(tvSelectionCount)
        topBarSelection.addView(btnSelectAllPill)

        rootContainer.addView(topBarNormal)
        rootContainer.addView(topBarSelection)

        pasteBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setBackgroundColor(Color.parseColor("#1E3A5F"))
            visibility = View.GONE
        }
        tvPasteInfo = TextView(this).apply {
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnPasteHere = TextView(this).apply {
            text = "PASTE HERE"
            setTextColor(Color.parseColor("#64B5F6"))
            paint.isFakeBoldText = true
            setPadding(dp(12), dp(4), dp(12), dp(4))
            setOnClickListener {
                val items = clipboardFiles.toList()
                if (items.isNotEmpty()) {
                    pasteClipboard(currentDir, isCutMode)
                }
            }
        }
        val btnCancelPaste = TextView(this).apply {
            text = "CANCEL"
            setTextColor(Color.parseColor("#EF9A9A"))
            setPadding(dp(8), dp(4), dp(4), dp(4))
            setOnClickListener {
                clipboardFiles = emptyList()
                isCutMode = false
                pasteBanner.visibility = View.GONE
            }
        }
        pasteBanner.addView(tvPasteInfo)
        pasteBanner.addView(btnPasteHere)
        pasteBanner.addView(btnCancelPaste)
        rootContainer.addView(pasteBanner)

        val contentLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }

        typeSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(6))
        }

        val storageCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(surfaceColor())
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        tvStorageSummary = TextView(this).apply {
            textSize = 12f
            setTextColor(textSecondary())
            paint.isFakeBoldText = true
        }
        pbStorageBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(Color.parseColor("#2196F3"))
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#263238"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(7)
            ).apply { topMargin = dp(6) }
        }
        storageCard.addView(tvStorageSummary)
        storageCard.addView(pbStorageBar)
        typeSection.addView(storageCard)

        val tvTypeLabel = TextView(this).apply {
            text = "Categories"
            textSize = 14f
            setTextColor(textSecondary())
            paint.isFakeBoldText = true
            setPadding(dp(6), dp(2), dp(6), dp(6))
        }
        typeSection.addView(tvTypeLabel)

        val glowingGrid = GridLayout(this).apply {
            columnCount = 4
            useDefaultMargins = false
        }
        listOf(
            Triple("Docs", R.drawable.ic_cat_docs, "#42A5F5"),
            Triple("Images", R.drawable.ic_cat_images, "#AB47BC"),
            Triple("Videos", R.drawable.ic_cat_videos, "#26C6DA"),
            Triple("Music", R.drawable.ic_cat_music, "#EC407A"),
            Triple("Archives", R.drawable.ic_cat_archives, "#FFA726"),
            Triple("APKs", R.drawable.ic_cat_apks, "#66BB6A"),
            Triple("Downloads", R.drawable.ic_cat_downloads, "#29B6F6"),
            Triple("Favourites", R.drawable.ic_cat_favourites, "#EF5350"),
            Triple("Screenshots", R.drawable.ic_cat_screenshots, "#5C6BC0"),
            Triple("Camera", R.drawable.ic_cat_camera, "#26A69A"),
            Triple("Recorder", R.drawable.ic_cat_recorder, "#7E57C2"),
            Triple("Vault", R.drawable.ic_cat_vault, "#FFCA28")
        ).forEach { (name, iconRes, glowHex) ->
            glowingGrid.addView(createGlowingCategoryTile(name, iconRes, glowHex))
        }
        typeSection.addView(glowingGrid)

        val storageHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(10), dp(6), dp(4))
        }
        val tvInternal = TextView(this).apply {
            text = "Internal storage"
            textSize = 14f
            setTextColor(textSecondary())
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnNewFolder = TextView(this).apply {
            text = "＋"
            textSize = 20f
            setTextColor(textPrimary())
            setPadding(dp(10), dp(2), dp(10), dp(2))
            setOnClickListener { showCreateFolderDialog() }
        }
        storageHeader.addView(tvInternal)
        storageHeader.addView(btnNewFolder)
        typeSection.addView(storageHeader)

        contentLayout.addView(typeSection)

        docTabsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(6), dp(12), dp(8))
        }
        docTabsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            addView(docTabsRow)
        }
        contentLayout.addView(docTabsScroll)

        tvEmptyState = TextView(this).apply {
            text = "Empty"
            textSize = 15f
            setTextColor(textSecondary())
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(48) }
        }
        contentLayout.addView(tvEmptyState)

        recyclerView = RecyclerView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            setPadding(dp(6), 0, dp(6), dp(6))
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setHasFixedSize(true)
            setItemViewCacheSize(12)
        }
        fileAdapter = FileAdapter()
        updateRecyclerLayoutManager()
        recyclerView.adapter = fileAdapter
        contentLayout.addView(recyclerView)

        rootContainer.addView(contentLayout)

        bottomNavBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(surfaceColor())
            setPadding(0, dp(8), 0, dp(10))
            gravity = Gravity.CENTER
        }
        bottomNavBar.addView(createBottomTab("🕒", "Recent") {
            activeTab = "recent"
            isCategoryView = false
            activeCategoryName = null
            docTabsScroll.visibility = View.GONE
            typeSection.visibility = View.GONE
            btnBack.visibility = View.VISIBLE
            tvTitle.text = "Recent"
            displayedFiles.clear()
            fileAdapter.notifyDataSetChanged()
            loadRecentFiles()
        })
        bottomNavBar.addView(createBottomTab("📁", "Storage") {
            activeTab = "storage"
            isCategoryView = false
            activeCategoryName = null
            docTabsScroll.visibility = View.GONE
            typeSection.visibility = View.VISIBLE
            btnBack.visibility = View.GONE
            tvTitle.text = "Storage"
            refreshStorageBar()
            loadDirectory(Environment.getExternalStorageDirectory())
        })
        rootContainer.addView(bottomNavBar)

        bottomActionBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(surfaceColor())
            setPadding(0, dp(8), 0, dp(10))
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        bottomActionBar.addView(createActionBtn("↗", "Send", textPrimary()) { shareSelected() })
        bottomActionBar.addView(createActionBtn("✂", "Cut", textPrimary()) {
            val targets = selectedFiles.toList()
            exitSelectionMode()
            openDestinationPicker(targets, moveMode = true)
        })
        bottomActionBar.addView(createActionBtn("🗑", "Delete", Color.parseColor("#FF5252")) {
            showMiDeleteBottomSheet(selectedFiles.toList())
        })
        bottomActionBar.addView(createActionBtn("⋯", "More", textPrimary()) { v ->
            showSelectionMorePopup(v)
        })
        rootContainer.addView(bottomActionBar)
    }

    private fun buildDocFilterTabs() {
        docTabsRow.removeAllViews()
        listOf("All", "DOC", "XLS", "PDF", "PPT", "Other").forEach { tab ->
            val selected = activeDocTab == tab
            val chip = TextView(this).apply {
                text = tab
                textSize = 12f
                paint.isFakeBoldText = selected
                setTextColor(if (selected) Color.WHITE else textSecondary())
                setPadding(dp(14), dp(6), dp(14), dp(6))
                background = GradientDrawable().apply {
                    setColor(if (selected) Color.parseColor("#2196F3") else surfaceColor())
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), if (selected) Color.parseColor("#2196F3") else Color.parseColor("#33FFFFFF"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = dp(8) }
                setOnClickListener {
                    activeDocTab = tab
                    buildDocFilterTabs()
                    applyDocTabFilter()
                }
            }
            docTabsRow.addView(chip)
        }
    }

    private fun matchesDocTab(file: File, tab: String): Boolean {
        val ext = file.extension.lowercase(Locale.ROOT)
        return when (tab) {
            "All" -> true
            "DOC" -> ext in setOf("doc", "docx", "rtf", "odt")
            "XLS" -> ext in setOf("xls", "xlsx", "csv", "ods")
            "PDF" -> ext == "pdf"
            "PPT" -> ext in setOf("ppt", "pptx", "odp")
            else -> ext !in setOf("doc", "docx", "rtf", "odt", "xls", "xlsx", "csv", "ods", "pdf", "ppt", "pptx", "odp")
        }
    }

    private fun applyDocTabFilter() {
        val filtered = allCategoryFiles.filter { matchesDocTab(it, activeDocTab) }
        displayedFiles = filtered.toMutableList()
        tvPath.visibility = View.GONE
        tvEmptyState.visibility = if (displayedFiles.isEmpty()) View.VISIBLE else View.GONE
        fileAdapter.notifyDataSetChanged()
    }

    private fun createIconBtn(label: String, onClick: (View) -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 20f
            setTextColor(textPrimary())
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener { onClick(it) }
        }
    }

    private fun createGlowingCategoryTile(title: String, iconRes: Int, glowHex: String): View {
        val baseGlow = Color.parseColor(glowHex)
        val strokeColor = Color.argb(140, Color.red(baseGlow), Color.green(baseGlow), Color.blue(baseGlow))
        val tintBg = if (isDarkMode) {
            Color.argb(38, Color.red(baseGlow), Color.green(baseGlow), Color.blue(baseGlow))
        } else {
            Color.WHITE
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(10), dp(4), dp(8))
            background = GradientDrawable().apply {
                setColor(tintBg)
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), strokeColor)
            }
            layoutParams = GridLayout.LayoutParams().apply {
                width = 0
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            setOnClickListener { openCategory(title) }
        }
        val iconView = ImageView(this).apply {
            setImageResource(iconRes)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply {
                bottomMargin = dp(4)
            }
        }
        val label = TextView(this).apply {
            text = title
            textSize = 11f
            setTextColor(textPrimary())
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            maxLines = 1
        }
        card.addView(iconView)
        card.addView(label)
        return card
    }

    private fun createBottomTab(icon: String, label: String, onClick: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClick() }
            addView(TextView(context).apply {
                text = icon
                textSize = 18f
                gravity = Gravity.CENTER
            })
            addView(TextView(context).apply {
                text = label
                textSize = 11f
                setTextColor(textPrimary())
                gravity = Gravity.CENTER
            })
        }
    }

    private fun createActionBtn(icon: String, label: String, color: Int, onClick: (View) -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClick(it) }
            addView(TextView(context).apply {
                text = icon
                textSize = 18f
                setTextColor(color)
                gravity = Gravity.CENTER
            })
            addView(TextView(context).apply {
                text = label
                textSize = 11f
                setTextColor(color)
                gravity = Gravity.CENTER
            })
        }
    }

    private fun updateRecyclerLayoutManager() {
        val grid = isGridForCurrentScope()
        recyclerView.layoutManager = if (grid) {
            GridLayoutManager(this, 3)
        } else {
            LinearLayoutManager(this)
        }
    }

    private fun loadDirectory(dir: File) {
        val gen = scanGeneration.incrementAndGet()
        currentDir = dir
        isCategoryView = false
        activeCategoryName = null
        updateRecyclerLayoutManager()
        docTabsScroll.visibility = View.GONE
        tvEmptyState.visibility = View.GONE
        tvPath.visibility = View.GONE
        val isRoot = dir == Environment.getExternalStorageDirectory() && activeTab == "storage"
        typeSection.visibility = if (isRoot) View.VISIBLE else View.GONE
        if (isRoot) refreshStorageBar()
        btnBack.visibility = if (isRoot) View.GONE else View.VISIBLE
        if (!isSelectionMode) {
            bottomNavBar.visibility = View.VISIBLE
        }
        displayedFiles.clear()
        fileAdapter.notifyDataSetChanged()

        ioExecutor.execute {
            if (scanGeneration.get() != gen) return@execute
            val list = dir.listFiles()?.toList() ?: emptyList()
            val counts = ConcurrentHashMap<String, Int>()
            list.asSequence().filter { it.isDirectory }.forEach { folder ->
                counts[folder.absolutePath] = folder.list()?.size ?: 0
            }
            val sorted = filterAndSort(list)
            runOnUiThread {
                if (isFinishing || isDestroyed || scanGeneration.get() != gen || currentDir != dir) return@runOnUiThread
                folderCountCache.clear()
                folderCountCache.putAll(counts)
                displayedFiles = sorted.toMutableList()
                tvEmptyState.visibility = if (displayedFiles.isEmpty()) View.VISIBLE else View.GONE
                fileAdapter.notifyDataSetChanged()
            }
        }
    }

    private fun loadRecentFiles() {
        val gen = scanGeneration.incrementAndGet()
        updateRecyclerLayoutManager()
        tvEmptyState.visibility = View.GONE
        tvPath.visibility = View.GONE
        ioExecutor.execute {
            if (scanGeneration.get() != gen) return@execute
            val result = mutableListOf<File>()
            scanQuick(Environment.getExternalStorageDirectory(), result, 2)
            val recent = result.sortedByDescending { it.lastModified() }.take(50)
            runOnUiThread {
                if (isFinishing || isDestroyed || scanGeneration.get() != gen) return@runOnUiThread
                displayedFiles = recent.toMutableList()
                tvEmptyState.visibility = if (displayedFiles.isEmpty()) View.VISIBLE else View.GONE
                fileAdapter.notifyDataSetChanged()
            }
        }
    }

    private fun openCategory(cat: String) {
        if (cat == "Vault") {
            openVault()
            return
        }
        val root = Environment.getExternalStorageDirectory()
        if (cat == "Downloads") {
            tvTitle.text = "Downloads"
            loadDirectory(File(root, "Download"))
            return
        }

        val gen = scanGeneration.incrementAndGet()
        isCategoryView = true
        activeCategoryName = cat
        updateRecyclerLayoutManager()
        typeSection.visibility = View.GONE
        btnBack.visibility = View.VISIBLE
        bottomNavBar.visibility = View.GONE
        tvEmptyState.visibility = View.GONE
        tvPath.visibility = View.GONE
        docTabsScroll.visibility = if (cat == "Docs") View.VISIBLE else View.GONE
        if (cat == "Docs") {
            activeDocTab = "All"
            buildDocFilterTabs()
        }
        displayedFiles.clear()
        fileAdapter.notifyDataSetChanged()

        if (cat == "Favourites") {
            refreshFavSnapshot()
            allCategoryFiles = favPathSnapshot.map { File(it) }.filter { it.exists() }
            displayedFiles = allCategoryFiles.toMutableList()
            tvTitle.text = "Favourites"
            tvEmptyState.visibility = if (displayedFiles.isEmpty()) View.VISIBLE else View.GONE
            fileAdapter.notifyDataSetChanged()
            return
        }

        when (cat) {
            "Camera" -> {
                val cameraDirs = listOf(File(root, "DCIM/Camera"), File(root, "DCIM"))
                val cameraPhotoExts = setOf("jpg", "jpeg", "png", "webp", "bmp")
                val cameraPrefixes = listOf("IMG_", "PXL_", "MVIMG_")
                tvTitle.text = "Camera"
                ioExecutor.execute {
                    val found = mutableListOf<File>()
                    cameraDirs.filter { it.exists() }.forEach { dir ->
                        dir.listFiles()?.forEach { f ->
                            val ext = f.extension.lowercase(Locale.ROOT)
                            val isCameraPhoto = f.isFile &&
                                ext in cameraPhotoExts &&
                                (dir.name.equals("Camera", ignoreCase = true) ||
                                    cameraPrefixes.any { f.name.startsWith(it, ignoreCase = true) }) &&
                                !f.name.startsWith("Screenshot", ignoreCase = true)
                            if (isCameraPhoto) found.add(f)
                        }
                    }
                    val sorted = filterAndSort(found.distinctBy { it.absolutePath })
                    runOnUiThread {
                        if (isFinishing || isDestroyed || scanGeneration.get() != gen || activeCategoryName != "Camera") return@runOnUiThread
                        allCategoryFiles = sorted
                        displayedFiles = sorted.toMutableList()
                        tvEmptyState.visibility = if (displayedFiles.isEmpty()) View.VISIBLE else View.GONE
                        fileAdapter.notifyDataSetChanged()
                    }
                }
            }
            "Screenshots" -> {
                val screenshotDirs = listOf(
                    File(root, "DCIM/Screenshots"),
                    File(root, "Pictures/Screenshots")
                )
                val screenRecDirs = listOf(
                    File(root, "DCIM/ScreenRecorder"),
                    File(root, "Movies/ScreenRecorder")
                )
                val imgExts = setOf("jpg", "jpeg", "png", "webp", "bmp")
                tvTitle.text = "Screenshots"
                ioExecutor.execute {
                    val found = mutableListOf<File>()
                    screenshotDirs.filter { it.exists() }.forEach { dir ->
                        dir.listFiles()?.forEach { f ->
                            if (f.isFile && imgExts.contains(f.extension.lowercase(Locale.ROOT))) found.add(f)
                        }
                    }
                    screenRecDirs.filter { it.exists() }.forEach { dir ->
                        dir.listFiles()?.forEach { f ->
                            if (f.isFile && f.extension.lowercase(Locale.ROOT) == "mp4" && f.name.startsWith("Screenrecorder", ignoreCase = true)) {
                                found.add(f)
                            }
                        }
                    }
                    listOf(File(root, "DCIM"), File(root, "Movies")).filter { it.exists() }.forEach { dir ->
                        dir.listFiles()?.forEach { f ->
                            if (f.isFile && f.extension.lowercase(Locale.ROOT) == "mp4" && f.name.startsWith("Screenrecorder", ignoreCase = true)) {
                                found.add(f)
                            }
                        }
                    }
                    val sorted = filterAndSort(found.distinctBy { it.absolutePath })
                    runOnUiThread {
                        if (isFinishing || isDestroyed || scanGeneration.get() != gen || activeCategoryName != "Screenshots") return@runOnUiThread
                        allCategoryFiles = sorted
                        displayedFiles = sorted.toMutableList()
                        tvEmptyState.visibility = if (displayedFiles.isEmpty()) View.VISIBLE else View.GONE
                        fileAdapter.notifyDataSetChanged()
                    }
                }
            }
            "Recorder" -> {
                val cameraDirs = listOf(
                    File(root, "DCIM/Camera"),
                    File(root, "DCIM"),
                    File(root, "Movies/Camera")
                )
                val cameraVideoPrefixes = listOf("VID_", "PXL_", "MVI_")
                tvTitle.text = "Camera Videos"
                ioExecutor.execute {
                    val found = mutableListOf<File>()
                    cameraDirs.filter { it.exists() }.forEach { dir ->
                        dir.listFiles()?.forEach { f ->
                            val ext = f.extension.lowercase(Locale.ROOT)
                            val isCameraVideo = f.isFile &&
                                ext in allVideoExts &&
                                !f.name.startsWith("Screenrecorder", ignoreCase = true) &&
                                (dir.name.equals("Camera", ignoreCase = true) ||
                                    cameraVideoPrefixes.any { f.name.startsWith(it, ignoreCase = true) })
                            if (isCameraVideo) found.add(f)
                        }
                    }
                    val sorted = filterAndSort(found.distinctBy { it.absolutePath })
                    runOnUiThread {
                        if (isFinishing || isDestroyed || scanGeneration.get() != gen || activeCategoryName != "Recorder") return@runOnUiThread
                        allCategoryFiles = sorted
                        displayedFiles = sorted.toMutableList()
                        tvEmptyState.visibility = if (displayedFiles.isEmpty()) View.VISIBLE else View.GONE
                        fileAdapter.notifyDataSetChanged()
                    }
                }
            }
            else -> {
                val exts = when (cat) {
                    "Docs" -> setOf("pdf", "doc", "docx", "txt", "xls", "xlsx", "ppt", "pptx", "csv", "rtf", "odt", "ods", "odp", "json", "log", "md")
                    "Images" -> setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
                    "Videos" -> allVideoExts
                    "Music" -> allAudioExts
                    "Archives" -> archiveExts
                    "APKs" -> setOf("apk")
                    else -> emptySet()
                }
                val cameraPath = File(root, "DCIM/Camera").absolutePath
                val moviesCameraPath = File(root, "Movies/Camera").absolutePath
                val dcimScreenRecPath = File(root, "DCIM/ScreenRecorder").absolutePath
                val moviesScreenRecPath = File(root, "Movies/ScreenRecorder").absolutePath
                val dcimScreenPath = File(root, "DCIM/Screenshots").absolutePath
                val picScreenPath = File(root, "Pictures/Screenshots").absolutePath
                val scanDepth = if (cat == "Videos") 4 else 3
                tvTitle.text = cat
                ioExecutor.execute {
                    val found = mutableListOf<File>()
                    scanByExt(root, exts, found, scanDepth)
                    val finalFiles = when (cat) {
                        "Videos" -> found.filter { file ->
                            val p = file.absolutePath
                            !p.startsWith(cameraPath) &&
                                !p.startsWith(moviesCameraPath) &&
                                !p.startsWith(dcimScreenRecPath) &&
                                !p.startsWith(moviesScreenRecPath) &&
                                !file.name.startsWith("Screenrecorder", ignoreCase = true) &&
                                !file.name.startsWith("VID_", ignoreCase = true)
                        }
                        "Images" -> found.filter {
                            !it.absolutePath.startsWith(dcimScreenPath) &&
                                !it.absolutePath.startsWith(picScreenPath) &&
                                !it.absolutePath.startsWith(cameraPath)
                        }
                        else -> found
                    }
                    val sorted = filterAndSort(finalFiles.distinctBy { it.absolutePath })
                    runOnUiThread {
                        if (isFinishing || isDestroyed || scanGeneration.get() != gen || activeCategoryName != cat) return@runOnUiThread
                        allCategoryFiles = sorted
                        if (cat == "Docs") {
                            applyDocTabFilter()
                        } else {
                            displayedFiles = sorted.toMutableList()
                            tvEmptyState.visibility = if (displayedFiles.isEmpty()) View.VISIBLE else View.GONE
                            fileAdapter.notifyDataSetChanged()
                        }
                    }
                }
            }
        }
    }

    private fun scanQuick(dir: File, out: MutableList<File>, depth: Int) {
        if (depth < 0) return
        dir.listFiles()?.forEach { f ->
            if (!f.name.startsWith(".")) {
                if (f.isFile) out.add(f)
                else if (f.isDirectory) scanQuick(f, out, depth - 1)
            }
        }
    }

    private fun scanByExt(dir: File, exts: Set<String>, out: MutableList<File>, depth: Int) {
        if (depth < 0) return
        dir.listFiles()?.forEach { f ->
            if (!f.name.startsWith(".")) {
                if (f.isFile && exts.contains(f.extension.lowercase(Locale.ROOT))) {
                    out.add(f)
                } else if (f.isDirectory && f.name != "Android") {
                    scanByExt(f, exts, out, depth - 1)
                }
            }
        }
    }

    private fun filterAndSort(files: List<File>): List<File> {
        val filtered = if (showHidden) files else files.filter { !it.name.startsWith(".") }
        val sorted = when (sortField) {
            "size" -> filtered.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.length() })
            "date" -> filtered.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.lastModified() })
            "type" -> filtered.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.extension.lowercase() })
            else -> filtered.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
        }
        return if (sortReverse) sorted.reversed() else sorted
    }

    private fun enterSelectionMode(file: File) {
        isSelectionMode = true
        selectedFiles.clear()
        selectedFiles.add(file)
        updateSelectionUI()
        fileAdapter.notifyDataSetChanged()
    }

    private fun exitSelectionMode() {
        isSelectionMode = false
        selectedFiles.clear()
        topBarSelection.visibility = View.GONE
        topBarNormal.visibility = View.VISIBLE
        bottomActionBar.visibility = View.GONE
        bottomNavBar.visibility = if (isCategoryView) View.GONE else View.VISIBLE
        fileAdapter.notifyDataSetChanged()
    }

    private fun updateSelectionUI() {
        topBarNormal.visibility = View.GONE
        topBarSelection.visibility = View.VISIBLE
        bottomNavBar.visibility = View.GONE
        bottomActionBar.visibility = View.VISIBLE
        tvSelectionCount.text = "${formatItemCount(selectedFiles.size)} selected"

        val allSelected = displayedFiles.isNotEmpty() && selectedFiles.size == displayedFiles.size
        btnSelectAllPill.setTextColor(if (allSelected) Color.WHITE else textPrimary())
        btnSelectAllPill.background = GradientDrawable().apply {
            setColor(if (allSelected) Color.parseColor("#2196F3") else Color.parseColor("#262632"))
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), if (allSelected) Color.parseColor("#2196F3") else Color.parseColor("#33FFFFFF"))
        }
    }

    private fun showSelectionMorePopup(anchor: View) {
        val popup = PopupMenu(this, anchor)
        val isFavView = isCategoryView && activeCategoryName == "Favourites"
        val isVaultView = currentDir == vaultDir
        val singleFolder = selectedFiles.singleOrNull()?.takeIf { it.isDirectory }
        val singleFile = selectedFiles.singleOrNull()?.takeIf { !it.isDirectory }
        val singleVideo = singleFile?.takeIf {
            it.extension.lowercase(Locale.ROOT) in allVideoExts
        }
        val singleAudio = singleFile?.takeIf {
            it.extension.lowercase(Locale.ROOT) in allAudioExts
        }

        popup.menu.add("Copy")
        if (!isVaultView) {
            popup.menu.add("Make private")
        } else {
            popup.menu.add("Remove from vault")
        }
        popup.menu.add(if (isFavView) "Remove from favourites" else "Add to favourites")
        if (singleVideo != null) popup.menu.add("Open with")
        if (singleAudio != null) popup.menu.add("Set as ringtone")
        if (singleFolder != null) {
            popup.menu.add("Change folder icon")
            if (getFolderCustomIconFile(singleFolder) != null) {
                popup.menu.add("Reset folder icon")
            }
        }
        if (selectedFiles.size == 1) popup.menu.add("Rename")
        if (selectedFiles.size > 1) popup.menu.add("Batch rename")
        popup.menu.add("Compress")
        if (selectedFiles.size == 1) popup.menu.add("Details")

        popup.setOnMenuItemClickListener { item ->
            when (item.title.toString()) {
                "Copy" -> {
                    val targets = selectedFiles.toList()
                    exitSelectionMode()
                    clipboardFiles = targets
                    isCutMode = false
                    tvPasteInfo.text = "${formatItemCount(targets.size)} ready to paste"
                    pasteBanner.visibility = View.VISIBLE
                    Toast.makeText(this, "Copied to clipboard — choose folder or tap Paste here", Toast.LENGTH_SHORT).show()
                }
                "Make private" -> moveSelectedToVault()
                "Remove from vault" -> {
                    val targets = selectedFiles.toList()
                    exitSelectionMode()
                    openDestinationPicker(targets, moveMode = true)
                }
                "Open with" -> {
                    if (singleVideo != null) {
                        exitSelectionMode()
                        openVideoWithChooser(singleVideo)
                    }
                }
                "Set as ringtone" -> {
                    if (singleAudio != null) {
                        exitSelectionMode()
                        setAudioAsRingtone(singleAudio)
                    }
                }
                "Add to favourites" -> {
                    val favs = (prefs.getStringSet("favourites", emptySet()) ?: emptySet()).toMutableSet()
                    selectedFiles.forEach { favs.add(it.absolutePath) }
                    prefs.edit().putStringSet("favourites", favs).apply()
                    refreshFavSnapshot()
                    Toast.makeText(this, "Added to favourites", Toast.LENGTH_SHORT).show()
                    exitSelectionMode()
                    fileAdapter.notifyDataSetChanged()
                }
                "Remove from favourites" -> {
                    val favs = (prefs.getStringSet("favourites", emptySet()) ?: emptySet()).toMutableSet()
                    selectedFiles.forEach { favs.remove(it.absolutePath) }
                    prefs.edit().putStringSet("favourites", favs).apply()
                    refreshFavSnapshot()
                    Toast.makeText(this, "Removed from favourites", Toast.LENGTH_SHORT).show()
                    exitSelectionMode()
                    openCategory("Favourites")
                }
                "Change folder icon" -> {
                    val folder = selectedFiles.singleOrNull()?.takeIf { it.isDirectory }
                    if (folder != null) {
                        pendingIconTargetFolder = folder
                        exitSelectionMode()
                        pickCustomIconLauncher.launch(arrayOf("image/*"))
                    }
                }
                "Reset folder icon" -> {
                    val folder = selectedFiles.singleOrNull()?.takeIf { it.isDirectory }
                    if (folder != null) {
                        clearFolderCustomIcon(folder)
                        memoryCache.remove("folder_icon_${folder.absolutePath}")
                        exitSelectionMode()
                        fileAdapter.notifyDataSetChanged()
                        Toast.makeText(this, "Reset icon for ${folder.name}", Toast.LENGTH_SHORT).show()
                    }
                }
                "Rename" -> showRenameDialog(selectedFiles.first())
                "Batch rename" -> showBatchRenameDialog(selectedFiles.toList())
                "Compress" -> compressSelected()
                "Details" -> showDetailsDialog(selectedFiles.first())
            }
            true
        }
        popup.show()
    }

    private fun showTopOverflowMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            popup.setForceShowIcon(true)
        }
        popup.menu.add("New Folder")
        popup.menu.add("Large & Duplicate Finder")
        popup.menu.add("Icon Pack")
        val iconColourItem = popup.menu.add("App icon colour").apply {
            icon = createColorSwatchDrawable(launcherIconHex, 18)
        }
        popup.menu.add("Private Vault")
        if (currentDir == vaultDir) {
            popup.menu.add("Backup Vault (ZIP)")
        }
        popup.setOnMenuItemClickListener { item ->
            when (item) {
                iconColourItem -> showAppIconColourDialog()
                else -> when (item.title.toString()) {
                    "New Folder" -> showCreateFolderDialog()
                    "Large & Duplicate Finder" -> showLargeAndDuplicateFinder()
                    "Icon Pack" -> showIconPackDialog()
                    "Private Vault" -> openVault()
                    "Backup Vault (ZIP)" -> exportVaultBackupZip()
                }
            }
            true
        }
        popup.show()
    }

    private fun getDuplicateGroups(filesOnly: List<File>): List<List<File>> {
        return filesOnly
            .filter { it.exists() && it.isFile }
            .distinctBy { it.absolutePath }
            .groupBy { "${it.name.lowercase(Locale.ROOT)}_${it.length()}" }
            .values
            .map { grp -> grp.sortedBy { it.lastModified() } }
            .filter { it.size > 1 }
            .take(15)
    }

    private fun showLargeAndDuplicateFinder() {
        val dialog = AlertDialog.Builder(this)
            .setTitle("Scanning storage...")
            .setMessage("Finding large (>100 MB) and duplicate files...")
            .setCancelable(false)
            .create()
        dialog.show()

        ioExecutor.execute {
            val allFiles = mutableListOf<File>()
            scanQuick(Environment.getExternalStorageDirectory(), allFiles, 4)
            val filesOnly = allFiles.filter { it.isFile }
            val largeFiles = filesOnly.filter { it.length() >= 100L * 1024 * 1024 }
                .sortedByDescending { it.length() }
                .take(15)
            val dupGroups = getDuplicateGroups(filesOnly)
            val extraDuplicates = dupGroups.flatMap { it.drop(1) }

            val summary = buildString {
                append("Large files (100MB+): ${largeFiles.size}\n")
                largeFiles.take(5).forEach {
                    append("• ${it.name} (${Formatter.formatFileSize(this@MainActivity, it.length())})\n")
                }
                append("\nDuplicate sets: ${dupGroups.size} (${extraDuplicates.size} extra copies)\n")
                dupGroups.take(5).forEach { grp ->
                    append("• ${grp.first().name} x${grp.size}\n")
                }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                dialog.dismiss()
                val builder = AlertDialog.Builder(this)
                    .setTitle("Storage Finder")
                    .setMessage(summary.ifBlank { "No large or duplicate files found." })
                    .setPositiveButton("OK", null)
                if (extraDuplicates.isNotEmpty()) {
                    builder.setNeutralButton("Manage duplicates") { _, _ ->
                        showDuplicateActionDialog(dupGroups)
                    }
                }
                builder.show()
            }
        }
    }

    private fun showDuplicateActionDialog(dupGroups: List<List<File>>) {
        val freshGroups = dupGroups
            .map { grp -> grp.filter { it.exists() }.sortedBy { it.lastModified() } }
            .filter { it.size > 1 }
        val extraDuplicates = freshGroups.flatMap { it.drop(1) }
        if (extraDuplicates.isEmpty()) {
            Toast.makeText(this, "No duplicate files found", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Duplicate options")
            .setMessage("Original (oldest) file is kept safe. Choose how you want to clean duplicates:")
            .setPositiveButton("Auto delete duplicates") { _, _ ->
                showMiDeleteBottomSheet(extraDuplicates)
            }
            .setNeutralButton("Choose files") { _, _ ->
                showDuplicateChooseDialog(freshGroups)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showDuplicateChooseDialog(dupGroups: List<List<File>>) {
        val allEntries = dupGroups.flatMap { grp ->
            val sorted = grp.filter { it.exists() }.sortedBy { it.lastModified() }
            sorted.mapIndexed { idx, file -> file to (idx == 0) }
        }
        if (allEntries.isEmpty()) {
            Toast.makeText(this, "No duplicate files found", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = allEntries.map { (f, isOriginal) ->
            val tag = if (isOriginal) "ORIGINAL" else "DUPLICATE"
            val sizeStr = Formatter.formatFileSize(this, f.length())
            val parentName = f.parentFile?.name ?: "Storage"
            "[$tag] ${f.name} ($sizeStr)\nFolder: $parentName"
        }.toTypedArray()
        val checked = BooleanArray(allEntries.size) { i -> !allEntries[i].second }

        AlertDialog.Builder(this)
            .setTitle("Choose files to delete")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton("Delete selected") { _, _ ->
                val toDelete = allEntries
                    .filterIndexed { index, _ -> checked[index] }
                    .map { it.first }
                    .filter { it.exists() }
                if (toDelete.isEmpty()) {
                    Toast.makeText(this, "Nothing selected", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                showMiDeleteBottomSheet(toDelete)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showBatchRenameDialog(targets: List<File>) {
        val input = EditText(this).apply { hint = "Prefix (e.g. Vacation)" }
        AlertDialog.Builder(this)
            .setTitle("Batch Rename (${targets.size} items)")
            .setView(input)
            .setPositiveButton("Rename") { _, _ ->
                val prefix = input.text.toString().trim()
                if (prefix.isEmpty()) return@setPositiveButton
                var renamed = 0
                targets.sortedBy { it.name.lowercase(Locale.ROOT) }.forEachIndexed { idx, file ->
                    val parent = file.parentFile ?: return@forEachIndexed
                    val num = String.format(Locale.ROOT, "%02d", idx + 1)
                    val newName = if (file.isDirectory) "${prefix}_$num" else {
                        val ext = file.extension
                        if (ext.isNotEmpty()) "${prefix}_$num.$ext" else "${prefix}_$num"
                    }
                    if (file.renameTo(File(parent, newName))) renamed++
                }
                exitSelectionMode()
                loadDirectory(currentDir)
                Toast.makeText(this, "Renamed $renamed items", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showFeatureSettingsSheet() {
        val sheet = BottomSheetDialog(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(24))
            background = GradientDrawable().apply {
                setColor(surfaceColor())
                cornerRadii = floatArrayOf(dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), 0f, 0f, 0f, 0f)
            }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        header.addView(TextView(this).apply {
            text = "Feature settings"
            textSize = 20f
            setTextColor(textPrimary())
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(this).apply {
            text = if (isDarkMode) "🌙" else "☀️"
            textSize = 22f
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener {
                isDarkMode = !isDarkMode
                sheet.dismiss()
                recreate()
            }
        })
        container.addView(header)

        container.addView(sheetSectionTitle("View"))
        val currentGrid = isGridForCurrentScope()
        container.addView(sheetOptionRow("Layout: ${if (currentGrid) "Grid" else "List"}", currentGrid) {
            setGridForCurrentScope(!currentGrid)
            updateRecyclerLayoutManager()
            recyclerView.recycledViewPool.clear()
            recyclerView.adapter = fileAdapter
            sheet.dismiss()
        })

        container.addView(sheetSectionTitle("Private Vault Security"))
        container.addView(sheetOptionRow("Fingerprint Unlock: ${if (useFingerprintForVault) "ON" else "OFF"}", useFingerprintForVault) {
            useFingerprintForVault = !useFingerprintForVault
            Toast.makeText(this, "Fingerprint Unlock ${if (useFingerprintForVault) "Enabled" else "Disabled"}", Toast.LENGTH_SHORT).show()
            sheet.dismiss()
        })
        container.addView(sheetOptionRow("Backup Vault to ZIP", false) {
            sheet.dismiss()
            exportVaultBackupZip()
        })

        container.addView(sheetSectionTitle("Filter"))
        listOf("name" to "Name", "size" to "Size", "date" to "Time modified", "type" to "Type").forEach { (key, label) ->
            container.addView(sheetOptionRow(label, sortField == key) {
                sortField = key
                loadDirectory(currentDir)
                sheet.dismiss()
            })
        }

        container.addView(sheetSectionTitle("Sort order"))
        container.addView(sheetOptionRow("Forward", !sortReverse) {
            sortReverse = false
            loadDirectory(currentDir)
            sheet.dismiss()
        })
        container.addView(sheetOptionRow("Reverse", sortReverse) {
            sortReverse = true
            loadDirectory(currentDir)
            sheet.dismiss()
        })

        container.addView(sheetSectionTitle("Display"))
        container.addView(sheetOptionRow("All folders", !showHidden) {
            showHidden = false
            loadDirectory(currentDir)
            sheet.dismiss()
        })
        container.addView(sheetOptionRow("Hidden system folders", showHidden) {
            showHidden = true
            loadDirectory(currentDir)
            sheet.dismiss()
        })

        sheet.setContentView(container)
        sheet.show()
    }

    private fun sheetSectionTitle(text: String) = TextView(this).apply {
        this.text = text
        textSize = 12f
        setTextColor(textSecondary())
        setPadding(0, dp(10), 0, dp(4))
    }

    private fun sheetOptionRow(label: String, checked: Boolean, onClick: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8), dp(10), dp(8), dp(10))
        setOnClickListener { onClick() }
        addView(TextView(context).apply {
            text = label
            textSize = 15f
            setTextColor(if (checked) Color.parseColor("#2196F3") else textPrimary())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (checked) {
            addView(TextView(context).apply {
                text = "✓"
                textSize = 16f
                setTextColor(Color.parseColor("#2196F3"))
            })
        }
    }

    private fun showMiDeleteBottomSheet(targets: List<File>) {
        if (targets.isEmpty()) return
        val sheet = BottomSheetDialog(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(22), dp(24), dp(24))
            background = GradientDrawable().apply {
                setColor(surfaceColor())
                cornerRadii = floatArrayOf(dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), 0f, 0f, 0f, 0f)
            }
        }
        box.addView(TextView(this).apply {
            text = "Delete?"
            textSize = 20f
            setTextColor(textPrimary())
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
        })
        box.addView(TextView(this).apply {
            text = if (targets.size == 1) "Delete \"${targets.first().name}\"?" else "Delete ${targets.size} selected items?"
            textSize = 14f
            setTextColor(textSecondary())
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(20))
        })
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val btnCancel = TextView(this).apply {
            text = "Cancel"
            textSize = 15f
            setTextColor(textPrimary())
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(8)
            }
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2C2C2C"))
                cornerRadius = dp(12).toFloat()
            }
            setOnClickListener { sheet.dismiss() }
        }
        val btnDelete = TextView(this).apply {
            text = "Delete"
            textSize = 15f
            setTextColor(Color.WHITE)
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(8)
            }
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E53935"))
                cornerRadius = dp(12).toFloat()
            }
            setOnClickListener {
                sheet.dismiss()
                ioExecutor.execute {
                    targets.forEach { it.deleteRecursively() }
                    val deletedPaths = targets.map { it.absolutePath }.toSet()
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        allCategoryFiles = allCategoryFiles.filterNot { it.absolutePath in deletedPaths }
                        displayedFiles.removeAll { it.absolutePath in deletedPaths }
                        exitSelectionMode()
                        refreshStorageBar()
                        if (isCategoryView && activeCategoryName != null) {
                            val cat = activeCategoryName!!
                            tvTitle.text = cat
                            tvEmptyState.visibility = if (displayedFiles.isEmpty()) View.VISIBLE else View.GONE
                            fileAdapter.notifyDataSetChanged()
                            openCategory(cat)
                        } else {
                            loadDirectory(currentDir)
                        }
                        Toast.makeText(this@MainActivity, "Deleted", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        btnRow.addView(btnCancel)
        btnRow.addView(btnDelete)
        box.addView(btnRow)
        sheet.setContentView(box)
        sheet.show()
    }

    private fun showIconPackDialog() {
        val options = arrayOf("Default (3D Golden)", "Minimal / Classic", "Custom (Pick Folder Icon)")
        val checked = when (iconMode) {
            "minimal" -> 1
            "custom" -> 2
            else -> 0
        }
        AlertDialog.Builder(this)
            .setTitle("Icon Pack")
            .setSingleChoiceItems(options, checked) { dialog, which ->
                when (which) {
                    0 -> {
                        iconMode = "3d"
                        fileAdapter.notifyDataSetChanged()
                    }
                    1 -> {
                        iconMode = "minimal"
                        fileAdapter.notifyDataSetChanged()
                    }
                    2 -> {
                        pendingIconTargetFolder = null
                        pickCustomIconLauncher.launch(arrayOf("image/*"))
                    }
                }
                dialog.dismiss()
            }
            .show()
    }

    private fun openVault() {
        if (!hasVaultPin()) {
            openVaultWithCustomPin()
            return
        }
        val biometricManager = BiometricManager.from(this)
        val canUseBio = useFingerprintForVault &&
            biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS

        if (canUseBio) {
            val executor = ContextCompat.getMainExecutor(this)
            val prompt = BiometricPrompt(
                this,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        loadDirectory(vaultDir)
                        updateRecyclerLayoutManager()
                        tvTitle.text = "Private Vault"
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        super.onAuthenticationError(errorCode, errString)
                        if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                            openVaultWithCustomPin()
                        }
                    }
                }
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Private Vault")
                .setSubtitle("Use your fingerprint to access hidden files")
                .setNegativeButtonText("Use PIN")
                .build()
            prompt.authenticate(info)
        } else {
            openVaultWithCustomPin()
        }
    }

    private fun openVaultWithCustomPin() {
        val isSetup = !hasVaultPin()
        val cyan = Color.parseColor("#38BDF8")
        val cyanDim = Color.parseColor("#6638BDF8")
        val muted = Color.parseColor("#9FB3C8")

        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen).apply {
            setCancelable(false)
            setCanceledOnTouchOutside(false)
        }

        var step = if (isSetup) 0 else 2
        var firstPin = ""
        val input = StringBuilder()
        var locked = false

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(68), dp(24), dp(36))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF07131D.toInt(), 0xFF0C2030.toInt(), 0xFF050B12.toInt())
            )
        }

        val tvTitlePin = TextView(this).apply {
            text = if (isSetup) "Set Vault PIN" else "Enter Passcode"
            setTextColor(Color.WHITE)
            textSize = 24f
            gravity = Gravity.CENTER
        }
        val tvSubPin = TextView(this).apply {
            text = if (isSetup) "Enter a 4-digit PIN" else " "
            setTextColor(muted)
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }

        val dotsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(28), 0, dp(42))
        }
        fun dotDrawable(filled: Boolean) = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            if (filled) setColor(cyan) else {
                setColor(Color.TRANSPARENT)
                setStroke(dp(2), cyan)
            }
        }
        val dots = (0 until 4).map {
            View(this).apply {
                val sz = dp(15)
                layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                    marginStart = dp(12)
                    marginEnd = dp(12)
                }
                background = dotDrawable(false)
            }.also { dotsRow.addView(it) }
        }

        val btnCancel = TextView(this).apply {
            text = "Cancel"
            setTextColor(cyan)
            textSize = 17f
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val btnDelete = TextView(this).apply {
            text = "Delete"
            setTextColor(cyan)
            textSize = 17f
            setPadding(dp(12), dp(12), dp(12), dp(12))
            visibility = View.INVISIBLE
        }

        fun syncDots() {
            val n = input.length
            dots.forEachIndexed { i, v -> v.background = dotDrawable(i < n) }
            btnDelete.visibility = if (n > 0) View.VISIBLE else View.INVISIBLE
        }

        fun shakeError(msg: String) {
            locked = true
            tvSubPin.text = msg
            tvSubPin.setTextColor(Color.parseColor("#FF6B6B"))
            ObjectAnimator.ofFloat(
                dotsRow, "translationX", 0f, -22f, 22f, -16f, 16f, -8f, 8f, 0f
            ).apply {
                duration = 300
                start()
            }
            dotsRow.postDelayed({
                input.clear()
                syncDots()
                tvSubPin.setTextColor(muted)
                locked = false
            }, 360)
        }

        fun onDigit(d: Char) {
            val now = SystemClock.elapsedRealtime()
            if (now < vaultLockoutUntilMs) {
                val secs = ((vaultLockoutUntilMs - now) / 1000L).coerceAtLeast(1L)
                tvSubPin.text = "Locked. Try again in ${secs}s"
                tvSubPin.setTextColor(Color.parseColor("#FF6B6B"))
                return
            }
            if (locked || input.length >= 4) return
            input.append(d)
            syncDots()
            if (input.length == 4) {
                val code = input.toString()
                input.clear()
                dotsRow.postDelayed({
                    when (step) {
                        0 -> {
                            firstPin = code
                            step = 1
                            tvTitlePin.text = "Confirm PIN"
                            tvSubPin.text = "Enter the same 4-digit PIN"
                            tvSubPin.setTextColor(muted)
                            syncDots()
                        }
                        1 -> {
                            if (code == firstPin) {
                                saveVaultPin(code)
                                dialog.dismiss()
                                loadDirectory(vaultDir)
                                updateRecyclerLayoutManager()
                                tvTitle.text = "Private Vault"
                            } else {
                                step = 0
                                firstPin = ""
                                tvTitlePin.text = "Set Vault PIN"
                                shakeError("PINs did not match")
                            }
                        }
                        else -> {
                            if (verifyVaultPin(code)) {
                                dialog.dismiss()
                                loadDirectory(vaultDir)
                                updateRecyclerLayoutManager()
                                tvTitle.text = "Private Vault"
                            } else {
                                vaultFailedAttempts++
                                if (vaultFailedAttempts >= 5) {
                                    vaultLockoutUntilMs = SystemClock.elapsedRealtime() + 30_000L
                                    vaultFailedAttempts = 0
                                    shakeError("Too many tries. Wait 30s")
                                } else {
                                    shakeError("Wrong Vault PIN (${5 - vaultFailedAttempts} left)")
                                }
                            }
                        }
                    }
                }, 130)
            }
        }

        fun makeKey(label: String): TextView = TextView(this).apply {
            text = label
            setTextColor(cyan)
            textSize = 30f
            gravity = Gravity.CENTER
            val sz = dp(78)
            layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                marginStart = dp(14)
                marginEnd = dp(14)
            }
            val circle = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x1438BDF8)
                setStroke(dp(2), cyanDim)
            }
            background = RippleDrawable(
                ColorStateList.valueOf(0x3338BDF8), circle, null
            )
            setOnClickListener { onDigit(label.first()) }
        }

        fun makeRow(vararg nums: String): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(10))
            nums.forEach { addView(makeKey(it)) }
        }

        val keypad = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(makeRow("1", "2", "3"))
            addView(makeRow("4", "5", "6"))
            addView(makeRow("7", "8", "9"))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(10))
                val sz = dp(78)
                addView(View(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                        marginStart = dp(14); marginEnd = dp(14)
                    }
                })
                addView(makeKey("0"))
                addView(View(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                        marginStart = dp(14); marginEnd = dp(14)
                    }
                })
            })
        }

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            addView(btnCancel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(btnDelete, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                gravity = Gravity.END or Gravity.BOTTOM
            })
        }

        btnCancel.setOnClickListener {
            input.clear()
            dialog.dismiss()
        }
        btnDelete.setOnClickListener {
            if (!locked && input.isNotEmpty()) {
                input.deleteCharAt(input.length - 1)
                syncDots()
            }
        }

        root.addView(tvTitlePin)
        root.addView(tvSubPin)
        root.addView(dotsRow)
        root.addView(keypad)
        root.addView(footer)

        dialog.setContentView(root)
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        syncDots()
        dialog.show()
    }

    private fun moveSelectedToVault() {
        val targets = selectedFiles.toList()
        ioExecutor.execute {
            var moved = 0
            var failed = 0

            targets.forEach { file ->
                try {
                    if (!file.exists()) {
                        failed++
                        return@forEach
                    }
                    val dest = File(vaultDir, file.name)
                    val copied = file.copyRecursively(dest, overwrite = true)
                    val verified = if (file.isDirectory) {
                        copied && dest.isDirectory
                    } else {
                        copied && dest.exists() && dest.length() == file.length()
                    }
                    if (verified) {
                        file.deleteRecursively()
                        moved++
                    } else {
                        failed++
                    }
                } catch (_: Exception) {
                    failed++
                }
            }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                exitSelectionMode()
                loadDirectory(currentDir)
                val msg = if (failed == 0) {
                    "Moved $moved to Private Vault"
                } else {
                    "Moved $moved, failed $failed (originals kept)"
                }
                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showMiSearchScreen() {
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.black)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            decorView.setBackgroundColor(Color.BLACK)
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(14), dp(22), dp(14), dp(16))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val btnBackSearch = TextView(this).apply {
            text = "←"
            textSize = 22f
            setTextColor(Color.WHITE)
            setPadding(dp(6), dp(8), dp(12), dp(8))
            setOnClickListener { dialog.dismiss() }
        }
        val searchInput = EditText(this).apply {
            hint = "Search files"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#9E9E9E"))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setSingleLine(true)
            maxLines = 1
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1F1F1F"))
                cornerRadius = dp(24).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        topRow.addView(btnBackSearch)
        topRow.addView(searchInput)
        box.addView(topRow)

        val pillColor = Color.parseColor("#1F1F1F")
        fun makePill(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(Color.WHITE)
            paint.isFakeBoldText = true
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = GradientDrawable().apply {
                setColor(pillColor)
                cornerRadius = dp(16).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                rightMargin = dp(8)
                bottomMargin = dp(8)
            }
            setOnClickListener { onClick() }
        }

        fun makeWrapRow(items: List<Pair<String, () -> Unit>>): LinearLayout {
            val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            var row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            outer.addView(row)
            var usedWidth = 0
            val maxWidth = resources.displayMetrics.widthPixels - dp(28)
            items.forEach { (label, action) ->
                val pill = makePill(label, action)
                pill.measure(0, 0)
                val w = pill.measuredWidth + dp(12)
                if (usedWidth + w > maxWidth && row.childCount > 0) {
                    row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    outer.addView(row)
                    usedWidth = 0
                }
                row.addView(pill)
                usedWidth += w
            }
            return outer
        }

        val discoverySection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        discoverySection.addView(TextView(this).apply {
            text = "Search by category"
            textSize = 14f
            setTextColor(Color.parseColor("#A8A8A8"))
            paint.isFakeBoldText = true
            setPadding(dp(4), dp(18), 0, dp(10))
        })
        discoverySection.addView(
            makeWrapRow(
                listOf(
                    "Docs" to { dialog.dismiss(); openCategory("Docs") },
                    "Images" to { dialog.dismiss(); openCategory("Images") },
                    "Videos" to { dialog.dismiss(); openCategory("Videos") },
                    "Music" to { dialog.dismiss(); openCategory("Music") },
                    "Archives" to { dialog.dismiss(); openCategory("Archives") },
                    "APKs" to { dialog.dismiss(); openCategory("APKs") },
                    "Folders" to { dialog.dismiss(); loadDirectory(Environment.getExternalStorageDirectory()) }
                )
            )
        )
        discoverySection.addView(TextView(this).apply {
            text = "Apps & folders"
            textSize = 14f
            setTextColor(Color.parseColor("#A8A8A8"))
            paint.isFakeBoldText = true
            setPadding(dp(4), dp(16), 0, dp(10))
        })
        discoverySection.addView(
            makeWrapRow(
                listOf(
                    "Screenshots" to { dialog.dismiss(); openCategory("Screenshots") },
                    "Transfers & downloads" to { dialog.dismiss(); openCategory("Downloads") },
                    "Camera" to { dialog.dismiss(); openCategory("Camera") },
                    "Recorder" to { dialog.dismiss(); openCategory("Recorder") }
                )
            )
        )
        box.addView(discoverySection)

        val searchResults = mutableListOf<File>()
        val searchAdapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val row = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }
                val icon = ImageView(this@MainActivity).apply {
                    id = View.generateViewId()
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                        rightMargin = dp(12)
                    }
                }
                val textCol = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                val tvName = TextView(this@MainActivity).apply {
                    textSize = 14f
                    setTextColor(Color.WHITE)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.MIDDLE
                }
                val tvMeta = TextView(this@MainActivity).apply {
                    textSize = 11f
                    setTextColor(Color.parseColor("#9E9E9E"))
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                textCol.addView(tvName)
                textCol.addView(tvMeta)
                row.addView(icon)
                row.addView(textCol)
                row.tag = Triple(icon, tvName, tvMeta)
                return object : RecyclerView.ViewHolder(row) {}
            }
            override fun getItemCount() = searchResults.size
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                val f = searchResults[position]
                val holderTag = holder.itemView.tag as? Triple<*, *, *>
                val icon = holderTag?.first as? ImageView ?: return
                val tvName = holderTag.second as? TextView ?: return
                val tvMeta = holderTag.third as? TextView ?: return
                tvName.text = f.name
                val extLower = f.extension.lowercase(Locale.ROOT)
                val dateStr = dateFormatter.format(Date(f.lastModified()))
                tvMeta.text = if (f.isDirectory) {
                    "Folder  |  $dateStr"
                } else {
                    val sizeStr = Formatter.formatFileSize(this@MainActivity, f.length())
                    if (extLower.isNotEmpty()) "${extLower.uppercase(Locale.ROOT)}  |  $sizeStr  |  $dateStr" else "$sizeStr  |  $dateStr"
                }
                icon.tag = f.absolutePath
                when {
                    f.isDirectory -> {
                        icon.scaleType = ImageView.ScaleType.CENTER_CROP
                        icon.setImageResource(R.drawable.ic_folder_3d)
                    }
                    extLower in listOf("jpg", "jpeg", "png", "webp", "bmp", "gif") || extLower in allVideoExts -> {
                        val isVid = extLower in allVideoExts
                        icon.scaleType = ImageView.ScaleType.CENTER_CROP
                        icon.setImageResource(if (isVid) android.R.drawable.ic_media_play else android.R.drawable.ic_menu_gallery)
                        val memBmp = memoryCache.get(getCacheKey(f))
                        if (memBmp != null) {
                            icon.setImageBitmap(memBmp)
                        } else {
                            ioExecutor.execute {
                                if (icon.tag != f.absolutePath) return@execute
                                val bmp = getCachedThumbnail(f, isVid)
                                if (bmp != null) {
                                    runOnUiThread {
                                        if (!isFinishing && !isDestroyed && dialog.isShowing && icon.tag == f.absolutePath) {
                                            icon.setImageBitmap(bmp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    extLower in allAudioExts -> {
                        icon.scaleType = ImageView.ScaleType.CENTER_INSIDE
                        icon.setImageResource(R.drawable.ic_cat_music)
                    }
                    extLower == "apk" -> {
                        icon.scaleType = ImageView.ScaleType.CENTER_INSIDE
                        val cachedApk = apkIconCache.get(f.absolutePath)
                        if (cachedApk != null) {
                            icon.setImageDrawable(cachedApk)
                        } else {
                            icon.setImageResource(R.drawable.ic_cat_apks)
                            ioExecutor.execute {
                                if (icon.tag != f.absolutePath) return@execute
                                val d = getApkIcon(f)
                                if (d != null) {
                                    apkIconCache.put(f.absolutePath, d)
                                    runOnUiThread {
                                        if (!isFinishing && !isDestroyed && dialog.isShowing && icon.tag == f.absolutePath) {
                                            icon.setImageDrawable(d)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    extLower in archiveExts -> {
                        icon.scaleType = ImageView.ScaleType.CENTER_INSIDE
                        icon.setImageResource(R.drawable.ic_cat_archives)
                    }
                    else -> {
                        icon.scaleType = ImageView.ScaleType.CENTER_INSIDE
                        icon.setImageResource(android.R.drawable.ic_menu_save)
                    }
                }
                holder.itemView.setOnClickListener {
                    val imgExts = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
                    val isImage = !f.isDirectory && extLower in imgExts
                    val searchImages = if (isImage) {
                        searchResults.filter { !it.isDirectory && it.extension.lowercase(Locale.ROOT) in imgExts }
                    } else {
                        emptyList()
                    }
                    val idx = if (isImage) {
                        searchImages.indexOfFirst { it.absolutePath == f.absolutePath }.coerceAtLeast(0)
                    } else {
                        0
                    }
                    dialog.dismiss()
                    mainHandler.post {
                        if (isFinishing || isDestroyed) return@post
                        if (isImage) {
                            showMiImageViewer(if (searchImages.isNotEmpty()) searchImages else listOf(f), idx)
                        } else {
                            openFile(f)
                        }
                    }
                }
            }
        }

        val resultsRv = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = searchAdapter
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(12)
            }
        }
        box.addView(resultsRv)

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun afterTextChanged(s: Editable?) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim()?.lowercase(Locale.ROOT) ?: ""
                searchRunnable?.let { mainHandler.removeCallbacks(it) }
                if (q.length < 2) {
                    searchResults.clear()
                    searchAdapter.notifyDataSetChanged()
                    resultsRv.visibility = View.GONE
                    discoverySection.visibility = View.VISIBLE
                    return
                }
                discoverySection.visibility = View.GONE
                resultsRv.visibility = View.VISIBLE
                searchRunnable = Runnable {
                    val gen = scanGeneration.get()
                    ioExecutor.execute {
                        if (scanGeneration.get() != gen) return@execute
                        val found = mutableListOf<File>()
                        scanByName(Environment.getExternalStorageDirectory(), q, found, 3)
                        val limited = found.take(60)
                        runOnUiThread {
                            if (isFinishing || isDestroyed || !dialog.isShowing || scanGeneration.get() != gen) return@runOnUiThread
                            searchResults.clear()
                            searchResults.addAll(limited)
                            searchAdapter.notifyDataSetChanged()
                        }
                    }
                }
                mainHandler.postDelayed(searchRunnable!!, 350L)
            }
        })

        dialog.setContentView(
            box,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        dialog.show()
    }

    private fun scanByName(dir: File, q: String, out: MutableList<File>, depth: Int) {
        if (depth < 0) return
        dir.listFiles()?.forEach { f ->
            if (!f.name.startsWith(".")) {
                if (f.name.lowercase().contains(q)) out.add(f)
                if (f.isDirectory && f.name != "Android") scanByName(f, q, out, depth - 1)
            }
        }
    }

    private fun showCreateFolderDialog(parentDir: File = currentDir, onCreated: ((File) -> Unit)? = null) {
        val input = EditText(this).apply { hint = "Folder name" }
        AlertDialog.Builder(this)
            .setTitle("New Folder")
            .setView(input)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    val created = File(parentDir, name)
                    if (created.mkdirs() || created.exists()) {
                        if (onCreated != null) onCreated(created) else loadDirectory(parentDir)
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showRenameDialog(file: File) {
        val input = EditText(this).apply { setText(file.name) }
        AlertDialog.Builder(this)
            .setTitle("Rename")
            .setView(input)
            .setPositiveButton("OK") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty()) {
                    ioExecutor.execute {
                        val ok = file.renameTo(File(file.parentFile, newName))
                        runOnUiThread {
                            if (isFinishing || isDestroyed) return@runOnUiThread
                            if (!ok) {
                                Toast.makeText(this@MainActivity, "Could not rename", Toast.LENGTH_SHORT).show()
                            }
                            exitSelectionMode()
                            loadDirectory(currentDir)
                        }
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showDetailsDialog(file: File) {
        val sizeStr = Formatter.formatFileSize(this, file.length())
        val dateStr = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.getDefault()).format(Date(file.lastModified()))
        val ext = file.extension.uppercase(Locale.ROOT).ifEmpty { "FOLDER" }
        AlertDialog.Builder(this)
            .setTitle(file.name)
            .setMessage("Type: $ext\nPath: ${file.absolutePath}\nSize: $sizeStr\nModified: $dateStr")
            .setPositiveButton("OK", null)
            .show()
    }

    private fun openDestinationPicker(files: List<File>, moveMode: Boolean) {
        if (files.isEmpty()) return
        clipboardFiles = files
        isCutMode = moveMode

        val rootDir = Environment.getExternalStorageDirectory()
        var browsedDir = if (currentDir == vaultDir) rootDir else if (currentDir.isDirectory) currentDir else rootDir
        var pickerShowHidden = false
        val isVaultDecryptOut = moveMode && files.any { it.absolutePath.startsWith(vaultDir.absolutePath) }

        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.black)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#111116"))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(18), dp(12), dp(10))
        }
        val tvHeading = TextView(this).apply {
            text = when {
                isVaultDecryptOut -> "Decrypt and save to..."
                moveMode -> "Cut to"
                else -> "Copy to"
            }
            textSize = 18f
            setTextColor(Color.WHITE)
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnToggleHidden = TextView(this).apply {
            text = "Show hidden"
            textSize = 12f
            setTextColor(Color.parseColor("#9E9E9E"))
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        val btnNewFolder = TextView(this).apply {
            text = "+ New folder"
            textSize = 13f
            setTextColor(Color.parseColor("#64B5F6"))
            setPadding(dp(8), dp(6), dp(4), dp(6))
        }
        header.addView(tvHeading)
        header.addView(btnToggleHidden)
        header.addView(btnNewFolder)
        container.addView(header)

        val tvPathPicker = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#A8A8A8"))
            setPadding(dp(14), 0, dp(14), dp(8))
        }
        container.addView(tvPathPicker)

        val folders = mutableListOf<File>()
        lateinit var refreshFolders: () -> Unit
        val adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val tv = TextView(this@MainActivity).apply {
                    textSize = 14f
                    setTextColor(Color.WHITE)
                    setPadding(dp(16), dp(14), dp(16), dp(14))
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }
                return object : RecyclerView.ViewHolder(tv) {}
            }
            override fun getItemCount() = folders.size
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                val dir = folders[position]
                val tv = holder.itemView as TextView
                tv.text = "📁  ${dir.name}"
                tv.setOnClickListener {
                    browsedDir = dir
                    refreshFolders()
                }
            }
        }

        refreshFolders = {
            val rel = browsedDir.absolutePath.removePrefix(rootDir.absolutePath).trim('/')
            tvPathPicker.text = if (rel.isEmpty()) "Storage" else "Storage > ${rel.replace('/', '>')}"
            folders.clear()
            val list = browsedDir.listFiles()
                ?.filter { it.isDirectory && (pickerShowHidden || !it.name.startsWith(".")) }
                ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            if (list != null) folders.addAll(list)
            adapter.notifyDataSetChanged()
        }

        btnToggleHidden.setOnClickListener {
            pickerShowHidden = !pickerShowHidden
            btnToggleHidden.text = if (pickerShowHidden) "Hide hidden" else "Show hidden"
            btnToggleHidden.setTextColor(
                if (pickerShowHidden) Color.parseColor("#64B5F6") else Color.parseColor("#9E9E9E")
            )
            refreshFolders()
        }

        btnNewFolder.setOnClickListener {
            showCreateFolderDialog(browsedDir) { created ->
                browsedDir = created
                refreshFolders()
            }
        }

        val rv = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            this.adapter = adapter
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        container.addView(rv)

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(10), dp(12), dp(14))
            setBackgroundColor(Color.parseColor("#181820"))
        }
        var actionTriggered = false
        val btnPaste = Button(this).apply {
            text = when {
                isVaultDecryptOut -> "Remove"
                else -> "Paste here"
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(8)
            }
            setOnClickListener {
                if (actionTriggered) return@setOnClickListener
                actionTriggered = true
                val chosenDir = browsedDir
                val move = moveMode
                if (dialog.isShowing) dialog.dismiss()
                pasteClipboard(chosenDir, move)
            }
        }
        val btnCancel = Button(this).apply {
            text = "Cancel"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(8)
            }
            setOnClickListener {
                if (actionTriggered) return@setOnClickListener
                actionTriggered = true
                clipboardFiles = emptyList()
                isCutMode = false
                pasteBanner.visibility = View.GONE
                if (dialog.isShowing) dialog.dismiss()
            }
        }
        bottomBar.addView(btnPaste)
        bottomBar.addView(btnCancel)
        container.addView(bottomBar)

        refreshFolders()
        dialog.setContentView(container)
        dialog.show()
    }

    private fun ensureTransferProgressBar(): Pair<Pair<LinearLayout, ProgressBar>, TextView> {
        transferProgressBar?.let { existing ->
            val pb = existing.findViewWithTag<ProgressBar>("pb")
            val tv = existing.findViewWithTag<TextView>("tv")
            if (pb != null && tv != null) return (existing to pb) to tv
        }

        val greenFill = Color.parseColor("#4CAF50")
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#181820"))
                setStroke(dp(1), Color.parseColor("#664CAF50"))
            }
            visibility = View.GONE
        }
        val tv = TextView(this).apply {
            tag = "tv"
            textSize = 12f
            setTextColor(Color.WHITE)
            paint.isFakeBoldText = true
        }
        val pb = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            tag = "pb"
            max = 100
            progress = 0
            progressTintList = ColorStateList.valueOf(greenFill)
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#26382C"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(8)
            ).apply { topMargin = dp(6) }
        }
        box.addView(tv)
        box.addView(pb)

        val insertIndex = rootContainer.indexOfChild(bottomNavBar)
        if (insertIndex >= 0) {
            rootContainer.addView(box, insertIndex)
        } else {
            rootContainer.addView(box)
        }
        transferProgressBar = box
        return (box to pb) to tv
    }

    private fun pasteClipboard(targetDir: File, isMove: Boolean) {
        if (isFinishing || isDestroyed) return
        val items = clipboardFiles.toList()
        if (items.isEmpty()) return
        if (!targetDir.exists()) targetDir.mkdirs()

        val isVaultOut = isMove && items.any { it.absolutePath.startsWith(vaultDir.absolutePath) }
        val (barAndPb, tvStatus) = ensureTransferProgressBar()
        val (barView, pbView) = barAndPb

        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            pasteBanner.visibility = View.GONE
            barView.visibility = View.VISIBLE
            pbView.progress = 0
            tvStatus.text = if (isVaultOut) "Removing... 0%" else "${if (isMove) "Moving" else "Copying"} 0% (0/${items.size})"
        }

        ioExecutor.execute {
            var successCount = 0
            var failCount = 0
            var lastError: String? = null

            fun copyRecursive(src: File, dst: File): Boolean {
                return if (src.isDirectory) {
                    if (!dst.exists() && !dst.mkdirs()) return false
                    val children = src.listFiles() ?: emptyArray()
                    children.all { child -> copyRecursive(child, File(dst, child.name)) }
                } else {
                    dst.parentFile?.let { if (!it.exists()) it.mkdirs() }
                    src.inputStream().use { input ->
                        dst.outputStream().use { output ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                        }
                    }
                    true
                }
            }

            items.forEachIndexed { idx, src ->
                try {
                    if (!src.exists()) {
                        failCount++
                        return@forEachIndexed
                    }
                    var dst = File(targetDir, src.name)
                    val sameLocation = dst.canonicalPath == src.canonicalPath
                    if (sameLocation) {
                        if (isMove) {
                            successCount++
                            return@forEachIndexed
                        }
                        val base = src.nameWithoutExtension.ifEmpty { src.name }
                        val ext = src.extension
                        val newName = if (ext.isNotEmpty() && !src.isDirectory) "${base}_copy.$ext" else "${base}_copy"
                        dst = File(targetDir, newName)
                    }
                    if (copyRecursive(src, dst)) {
                        if (isMove && !sameLocation && dst.exists()) {
                            src.deleteRecursively()
                        }
                        successCount++
                    } else {
                        failCount++
                    }
                } catch (e: Exception) {
                    failCount++
                    lastError = e.localizedMessage ?: e.javaClass.simpleName
                }

                val pct = (((idx + 1) * 100f) / items.size.coerceAtLeast(1)).toInt().coerceIn(1, 100)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    pbView.progress = pct
                    tvStatus.text = if (isVaultOut) {
                        "Removing... $pct%"
                    } else {
                        "${if (isMove) "Moving" else "Copying"} $pct% (${idx + 1}/${items.size}) • ${src.name}"
                    }
                }
            }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (successCount > 0) {
                    clipboardFiles = emptyList()
                    isCutMode = false
                }
                pbView.progress = 100
                tvStatus.text = if (isVaultOut) "Removed 100%" else "${if (isMove) "Moved" else "Copied"} 100%"
                mainHandler.postDelayed({
                    if (!isFinishing && !isDestroyed) barView.visibility = View.GONE
                }, 900L)

                val destLabel = if (targetDir == Environment.getExternalStorageDirectory()) "Storage" else targetDir.name
                val msg = when {
                    successCount > 0 && failCount == 0 && isVaultOut ->
                        "Moved files to $destLabel"
                    successCount > 0 && failCount == 0 ->
                        if (isMove) "Moved ${formatItemCount(successCount)} to $destLabel" else "Copied ${formatItemCount(successCount)} to $destLabel"
                    successCount > 0 ->
                        "Done $successCount, failed $failCount (${lastError ?: "check storage"})"
                    else ->
                        "Paste failed: ${lastError ?: "Permission / storage error"}"
                }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                if (targetDir != vaultDir) {
                    tvTitle.text = destLabel
                }
                refreshStorageBar()
                loadDirectory(targetDir)
            }
        }
    }

    private fun releaseAudioPlayer() {
        pausedAudioByLifecycle = false
        audioSeekRunnable?.let { mainHandler.removeCallbacks(it) }
        audioSeekRunnable = null
        try {
            audioPlayer?.stop()
            audioPlayer?.release()
        } catch (_: Exception) {
        }
        audioPlayer = null
        miniAudioBar?.let { rootContainer.removeView(it) }
        miniAudioBar = null
    }

    private fun startAudioSeekUpdater() {
        audioSeekRunnable?.let { mainHandler.removeCallbacks(it) }
        val seekBar = miniAudioBar?.findViewWithTag<SeekBar>("seek_bar") ?: return
        val tvTime = miniAudioBar?.findViewWithTag<TextView>("tv_time") ?: return
        val mp = audioPlayer ?: return

        fun formatMs(ms: Int): String {
            val sec = (ms / 1000).coerceAtLeast(0)
            return String.format(Locale.getDefault(), "%d:%02d", sec / 60, sec % 60)
        }

        val updater = object : Runnable {
            override fun run() {
                try {
                    if (mp.isPlaying) {
                        val pos = mp.currentPosition
                        seekBar.progress = pos
                        tvTime.text = formatMs(pos)
                    }
                } catch (_: Exception) {
                }
                audioSeekRunnable = this
                mainHandler.postDelayed(this, 600L)
            }
        }
        audioSeekRunnable = updater
        mainHandler.post(updater)
    }

    private fun showMiniAudioPlayer(file: File) {
        releaseAudioPlayer()

        val extTag = file.extension.lowercase(Locale.ROOT).ifEmpty { "AUDIO" }.uppercase(Locale.ROOT)
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(6), dp(8), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#16161E"))
                setStroke(dp(1), Color.parseColor("#33EC407A"))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val btnPlay = TextView(this).apply {
            tag = "btn_play"
            text = "⏸"
            textSize = 16f
            setTextColor(Color.parseColor("#EC407A"))
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }

        val tvTitleAudio = TextView(this).apply {
            text = "[$extTag] ${file.name}"
            textSize = 12f
            setTextColor(textPrimary())
            paint.isFakeBoldText = true
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(dp(106), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = dp(6)
            }
        }

        val seekBar = SeekBar(this).apply {
            tag = "seek_bar"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val tvTime = TextView(this).apply {
            tag = "tv_time"
            text = "0:00"
            textSize = 11f
            setTextColor(textSecondary())
            setPadding(dp(6), 0, dp(4), 0)
        }

        val btnRingtone = TextView(this).apply {
            text = "🔔"
            textSize = 15f
            setPadding(dp(6), dp(4), dp(4), dp(4))
            setOnClickListener { setAudioAsRingtone(file) }
        }

        val btnClose = TextView(this).apply {
            text = "✕"
            textSize = 15f
            setTextColor(textSecondary())
            setPadding(dp(6), dp(4), dp(4), dp(4))
            setOnClickListener { releaseAudioPlayer() }
        }

        bar.addView(btnPlay)
        bar.addView(tvTitleAudio)
        bar.addView(seekBar)
        bar.addView(tvTime)
        bar.addView(btnRingtone)
        bar.addView(btnClose)

        val insertIndex = rootContainer.indexOfChild(bottomNavBar).coerceAtLeast(rootContainer.childCount - 1)
        rootContainer.addView(bar, insertIndex)
        miniAudioBar = bar

        fun formatMs(ms: Int): String {
            val sec = (ms / 1000).coerceAtLeast(0)
            return String.format(Locale.getDefault(), "%d:%02d", sec / 60, sec % 60)
        }

        val mp = MediaPlayer().apply {
            try {
                setDataSource(file.absolutePath)
                prepareAsync()
                setOnPreparedListener { player ->
                    seekBar.max = player.duration.coerceAtLeast(1)
                    player.start()
                    btnPlay.text = "⏸"
                    startAudioSeekUpdater()
                }
                setOnCompletionListener {
                    btnPlay.text = "▶"
                    seekBar.progress = 0
                    tvTime.text = "0:00"
                }
                setOnErrorListener { _, _, _ ->
                    Toast.makeText(this@MainActivity, "Unsupported audio format", Toast.LENGTH_SHORT).show()
                    btnPlay.text = "▶"
                    true
                }
            } catch (_: Exception) {
                Toast.makeText(this@MainActivity, "Cannot play audio", Toast.LENGTH_SHORT).show()
            }
        }
        audioPlayer = mp

        btnPlay.setOnClickListener {
            try {
                if (mp.isPlaying) {
                    mp.pause()
                    pausedAudioByLifecycle = false
                    btnPlay.text = "▶"
                } else {
                    mp.start()
                    btnPlay.text = "⏸"
                    startAudioSeekUpdater()
                }
            } catch (_: Exception) {
            }
        }

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    try {
                        mp.seekTo(progress)
                        tvTime.text = formatMs(progress)
                    } catch (_: Exception) {
                    }
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    }

    private fun compressSelected() {
        if (selectedFiles.isEmpty()) return
        val targets = selectedFiles.toList()
        val zipFile = File(currentDir, "Archive_${System.currentTimeMillis()}.zip")
        val pb = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            setPadding(dp(24), dp(12), dp(24), dp(12))
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle("Compressing...")
            .setView(pb)
            .setCancelable(false)
            .create()
        dlg.show()

        ioExecutor.execute {
            try {
                val totalFiles = targets.count { it.isFile }.coerceAtLeast(1)
                var done = 0
                ZipOutputStream(FileOutputStream(zipFile).buffered()).use { zos ->
                    targets.forEach { f ->
                        if (f.isFile) {
                            FileInputStream(f).use { fis ->
                                zos.putNextEntry(ZipEntry(f.name))
                                fis.copyTo(zos, bufferSize = 64 * 1024)
                                zos.closeEntry()
                            }
                            done++
                            val pct = ((done * 100f) / totalFiles).toInt().coerceIn(1, 100)
                            runOnUiThread { pb.progress = pct }
                        }
                    }
                }
                runOnUiThread {
                    dlg.dismiss()
                    exitSelectionMode()
                    loadDirectory(currentDir)
                    Toast.makeText(this, "Compressed to ${zipFile.name}", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    dlg.dismiss()
                    Toast.makeText(this, "Compress failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun extractZipFile(zipFile: File) {
        val targetDir = File(zipFile.parentFile, zipFile.nameWithoutExtension.ifEmpty { "Extracted" })
        val totalBytes = zipFile.length().coerceAtLeast(1L)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(14), dp(24), dp(14))
        }
        val tvPct = TextView(this).apply {
            text = "Extracting... 0%"
            setTextColor(Color.WHITE)
        }
        val pb = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)).apply {
                topMargin = dp(8)
            }
        }
        box.addView(tvPct)
        box.addView(pb)
        val dlg = AlertDialog.Builder(this)
            .setTitle(zipFile.name)
            .setView(box)
            .setCancelable(false)
            .create()
        dlg.show()

        ioExecutor.execute {
            try {
                val targetCanonical = targetDir.canonicalPath
                val maxEntries = 2000
                val maxTotalBytes = 2L * 1024 * 1024 * 1024
                var extractedCount = 0
                var readBytes = 0L

                ZipInputStream(FileInputStream(zipFile).buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val outFile = File(targetDir, entry.name)
                        val outCanonical = outFile.canonicalPath
                        if (!outCanonical.startsWith(targetCanonical + File.separator) && outCanonical != targetCanonical) {
                            throw SecurityException("Blocked unsafe ZIP entry: ${entry.name}")
                        }
                        extractedCount++
                        if (extractedCount > maxEntries) {
                            throw IllegalStateException("ZIP has too many entries (limit: $maxEntries)")
                        }
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos ->
                                val buf = ByteArray(64 * 1024)
                                var n = zis.read(buf)
                                while (n > 0) {
                                    readBytes += n
                                    if (readBytes > maxTotalBytes) {
                                        throw IllegalStateException("ZIP exceeds safe size limit (2 GB)")
                                    }
                                    fos.write(buf, 0, n)
                                    n = zis.read(buf)
                                }
                            }
                            val pct = ((readBytes * 100f) / totalBytes).toInt().coerceIn(1, 99)
                            runOnUiThread {
                                pb.progress = pct
                                tvPct.text = "Extracting... $pct% ($extractedCount files)"
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }

                runOnUiThread {
                    pb.progress = 100
                    dlg.dismiss()
                    Toast.makeText(
                        this,
                        "Extracted $extractedCount files to ${targetDir.name}",
                        Toast.LENGTH_LONG
                    ).show()
                    if (!isCategoryView) {
                        loadDirectory(currentDir)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    dlg.dismiss()
                    Toast.makeText(this, "Extract failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun shareSelected() {
        val files = selectedFiles.filter { it.isFile }
        if (files.isEmpty()) {
            Toast.makeText(this, "Select at least one file to share", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            if (files.size == 1) {
                val first = files.first()
                val uri = FileProvider.getUriForFile(this, "$packageName.provider", first)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = getMimeType(first)
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(intent, "Send via"))
            } else {
                val uris = ArrayList<Uri>(files.size)
                val mimeTypes = mutableSetOf<String>()
                files.forEach { f ->
                    uris.add(FileProvider.getUriForFile(this, "$packageName.provider", f))
                    mimeTypes.add(getMimeType(f))
                }
                val sharedMime = if (mimeTypes.size == 1) mimeTypes.first() else "*/*"
                val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = sharedMime
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(intent, "Send ${files.size} files via"))
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot share: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun showMiVideoPlayer(file: File) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCancelable(false)
        dialog.setCanceledOnTouchOutside(false)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
        }

        val card = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.BLACK)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
            clipToOutline = true
        }

        val videoView = VideoView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(205),
                Gravity.CENTER
            )
        }
        card.addView(videoView)

        val overlay = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#55000000"))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val btnClose = TextView(this).apply {
            text = "✕"
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = dp(6)
                rightMargin = dp(6)
            }
        }
        overlay.addView(btnClose)

        val btnPlayPause = TextView(this).apply {
            text = "⏸"
            textSize = 30f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#88000000"))
            }
            layoutParams = FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER)
        }
        overlay.addView(btnPlayPause)

        val bottomControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(8))
            setBackgroundColor(Color.parseColor("#99000000"))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        }
        val tvPos = TextView(this).apply {
            text = "0:00"
            textSize = 11f
            setTextColor(Color.WHITE)
        }
        val seekBar = SeekBar(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(6)
                rightMargin = dp(6)
            }
        }
        val tvDur = TextView(this).apply {
            text = "0:00"
            textSize = 11f
            setTextColor(Color.WHITE)
        }
        bottomControls.addView(tvPos)
        bottomControls.addView(seekBar)
        bottomControls.addView(tvDur)
        overlay.addView(bottomControls)

        card.addView(overlay)

        fun fmtMs(ms: Int): String {
            val s = (ms / 1000).coerceAtLeast(0)
            return String.format(Locale.getDefault(), "%d:%02d", s / 60, s % 60)
        }

        var isSeeking = false
        val progressRunnable = object : Runnable {
            override fun run() {
                try {
                    if (dialog.isShowing && videoView.isPlaying && !isSeeking) {
                        val cur = videoView.currentPosition
                        seekBar.progress = cur
                        tvPos.text = fmtMs(cur)
                    }
                } catch (_: Exception) {
                }
                if (dialog.isShowing) mainHandler.postDelayed(this, 500L)
            }
        }

        var hideOverlayRunnable: Runnable? = null
        fun scheduleAutoHide() {
            hideOverlayRunnable?.let { mainHandler.removeCallbacks(it) }
            val r = Runnable {
                if (dialog.isShowing && videoView.isPlaying) {
                    overlay.visibility = View.GONE
                }
            }
            hideOverlayRunnable = r
            mainHandler.postDelayed(r, 2600L)
        }

        fun cleanupAndDismiss() {
            hideOverlayRunnable?.let { mainHandler.removeCallbacks(it) }
            mainHandler.removeCallbacks(progressRunnable)
            try {
                videoView.stopPlayback()
            } catch (_: Exception) {
            }
            if (dialog.isShowing) dialog.dismiss()
        }

        videoView.setVideoPath(file.absolutePath)
        videoView.setOnPreparedListener { mp ->
            mp.isLooping = false
            val dur = videoView.duration.coerceAtLeast(1)
            seekBar.max = dur
            tvDur.text = fmtMs(dur)
            videoView.start()
            btnPlayPause.text = "⏸"
            mainHandler.post(progressRunnable)
            scheduleAutoHide()
        }
        videoView.setOnCompletionListener {
            btnPlayPause.text = "▶"
            seekBar.progress = 0
            tvPos.text = "0:00"
            overlay.visibility = View.VISIBLE
        }
        videoView.setOnErrorListener { _, _, _ ->
            Toast.makeText(this, "Unsupported video format in mini player", Toast.LENGTH_SHORT).show()
            cleanupAndDismiss()
            true
        }

        btnPlayPause.setOnClickListener {
            if (videoView.isPlaying) {
                videoView.pause()
                btnPlayPause.text = "▶"
                hideOverlayRunnable?.let { mainHandler.removeCallbacks(it) }
                overlay.visibility = View.VISIBLE
            } else {
                videoView.start()
                btnPlayPause.text = "⏸"
                scheduleAutoHide()
            }
        }

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) tvPos.text = fmtMs(progress)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {
                isSeeking = true
                hideOverlayRunnable?.let { mainHandler.removeCallbacks(it) }
            }
            override fun onStopTrackingTouch(sb: SeekBar?) {
                isSeeking = false
                videoView.seekTo(seekBar.progress)
                scheduleAutoHide()
            }
        })

        btnClose.setOnClickListener { cleanupAndDismiss() }
        dialog.setOnDismissListener {
            hideOverlayRunnable?.let { mainHandler.removeCallbacks(it) }
            mainHandler.removeCallbacks(progressRunnable)
            try {
                videoView.stopPlayback()
            } catch (_: Exception) {
            }
        }

        dialog.setContentView(card)
        val dm = resources.displayMetrics
        val winWidth = (dm.widthPixels * 0.90).toInt()
        val maxX = ((dm.widthPixels - winWidth) / 2).coerceAtLeast(0)
        val maxY = (dm.heightPixels / 3).coerceAtLeast(dp(120))
        dialog.window?.apply {
            setLayout(winWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.CENTER)
        }

        var startX = 0
        var startY = 0
        var downX = 0f
        var downY = 0f
        var dragging = false

        val dragListener = View.OnTouchListener { _, ev ->
            val win = dialog.window ?: return@OnTouchListener false
            val params = win.attributes
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    downX = ev.rawX
                    downY = ev.rawY
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (abs(dx) > 12 || abs(dy) > 12) {
                        dragging = true
                        params.x = (startX + dx.toInt()).coerceIn(-maxX, maxX)
                        params.y = (startY + dy.toInt()).coerceIn(-maxY, maxY)
                        win.attributes = params
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging) {
                        if (overlay.visibility == View.VISIBLE) {
                            overlay.visibility = View.GONE
                        } else {
                            overlay.visibility = View.VISIBLE
                            scheduleAutoHide()
                        }
                    }
                    true
                }
                else -> false
            }
        }

        overlay.setOnTouchListener(dragListener)
        videoView.setOnTouchListener(dragListener)

        dialog.show()
    }

    private fun launchApkIntent(apkFile: File, useChooser: Boolean) {
        val apkUri = FileProvider.getUriForFile(this@MainActivity, "$packageName.provider", apkFile)
        val baseIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val intentToStart = if (useChooser) Intent.createChooser(baseIntent, "Open with") else baseIntent
        startActivity(intentToStart)
    }

    private fun installApk(apkFile: File) {
        if (!apkFile.exists()) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            try {
                val settingsIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:$packageName")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(settingsIntent)
                Toast.makeText(
                    this,
                    "Allow \"Install unknown apps\" for MyFileManager, then tap the APK again.",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Cannot open install settings: ${e.message}", Toast.LENGTH_LONG).show()
            }
            return
        }

        try {
            val apkUri = FileProvider.getUriForFile(this@MainActivity, "$packageName.provider", apkFile)
            val probeIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (probeIntent.resolveActivity(packageManager) != null) {
                launchApkIntent(apkFile, useChooser = false)
            } else {
                launchApkIntent(apkFile, useChooser = true)
            }
        } catch (_: Exception) {
            AlertDialog.Builder(this)
                .setTitle(apkFile.name)
                .setItems(arrayOf("Open with", "Details")) { _, which ->
                    if (which == 0) {
                        try {
                            launchApkIntent(apkFile, useChooser = true)
                        } catch (e: Exception) {
                            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    } else {
                        showDetailsDialog(apkFile)
                    }
                }
                .show()
        }
    }

    private fun openFile(file: File) {
        if (file.isDirectory) {
            loadDirectory(file)
            return
        }
        val ext = file.extension.lowercase(Locale.ROOT)
        if (ext in listOf("jpg", "jpeg", "png", "webp", "gif", "bmp")) {
            val images = displayedFiles.filter {
                it.extension.lowercase(Locale.ROOT) in listOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
            }
            val startIndex = images.indexOf(file).coerceAtLeast(0)
            showMiImageViewer(images, startIndex)
            return
        }
        if (ext in allVideoExts) {
            showMiVideoPlayer(file)
            return
        }
        if (ext in allAudioExts) {
            showMiniAudioPlayer(file)
            return
        }
        if (ext == "pdf") {
            showPdfViewerDialog(file)
            return
        }
        if (ext == "apk") {
            installApk(file)
            return
        }
        if (ext in textViewerExts) {
            showTextFileViewer(file)
            return
        }
        if (ext == "zip") {
            AlertDialog.Builder(this)
                .setTitle(file.name)
                .setItems(arrayOf("Extract here", "Open with")) { _, which ->
                    if (which == 0) {
                        extractZipFile(file)
                    } else {
                        try {
                            val uri = FileProvider.getUriForFile(this, "$packageName.provider", file)
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(uri, "application/zip")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            startActivity(Intent.createChooser(intent, "Open with"))
                        } catch (e: Exception) {
                            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
                .show()
            return
        }
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.provider", file)
            val mime = getMimeType(file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(Intent.createChooser(intent, "Open with"))
        } catch (e: Exception) {
            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun openVideoWithChooser(file: File) {
        if (!file.exists()) return
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.provider", file)
            val mime = MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(file.extension.lowercase(Locale.ROOT))
                ?.takeIf { it.startsWith("video/") } ?: "video/*"
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(viewIntent, "Open with").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(chooser)
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot open video: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun showExifDialog(file: File) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val resText = if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            "${bounds.outWidth}x${bounds.outHeight}"
        } else {
            "Unknown"
        }
        val dateStr = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.getDefault()).format(Date(file.lastModified()))
        val info = "Resolution: $resText\n" +
            "Size: ${Formatter.formatFileSize(this, file.length())}\n" +
            "Modified: $dateStr\n" +
            "Path: ${file.absolutePath}"
        AlertDialog.Builder(this)
            .setTitle(file.name)
            .setMessage(info)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showMiImageViewer(images: List<File>, startIndex: Int) {
        if (images.isEmpty()) return
        val prevNavVisibility = bottomNavBar.visibility
        val prevActionVisibility = bottomActionBar.visibility
        bottomNavBar.visibility = View.GONE
        bottomActionBar.visibility = View.GONE

        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#B3000000"))
            setPadding(0, dp(12), 0, dp(16))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        }

        val rotations = IntArray(images.size)

        val pager = ViewPager2(this).apply {
            offscreenPageLimit = 1
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                    val img = ZoomableImageView(this@MainActivity) {
                        bottomBar.visibility = if (bottomBar.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                    }.apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                    return object : RecyclerView.ViewHolder(img) {}
                }
                override fun getItemCount() = images.size
                override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                    val iv = holder.itemView as ZoomableImageView
                    val file = images[position]
                    val ext = file.extension.lowercase(Locale.ROOT)
                    iv.rotation = rotations[position].toFloat()
                    iv.resetZoom()
                    if (ext == "gif" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        try {
                            val source = ImageDecoder.createSource(file)
                            val drawable = ImageDecoder.decodeDrawable(source)
                            iv.setImageDrawable(drawable)
                            if (drawable is AnimatedImageDrawable) {
                                drawable.start()
                            }
                        } catch (_: Exception) {
                            iv.setImageBitmap(BitmapFactory.decodeFile(file.absolutePath))
                        }
                    } else {
                        val dm = resources.displayMetrics
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(file.absolutePath, bounds)
                        var sample = 1
                        while (bounds.outWidth / sample > dm.widthPixels * 2 || bounds.outHeight / sample > dm.heightPixels * 2) {
                            sample *= 2
                        }
                        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                        val bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
                        iv.setImageBitmap(bmp)
                    }
                }
            }
            registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) {
                    val rvChild = getChildAt(0) as? RecyclerView
                    val holder = rvChild?.findViewHolderForAdapterPosition(position)
                    (holder?.itemView as? ZoomableImageView)?.resetZoom()
                }
            })
            setCurrentItem(startIndex.coerceIn(0, images.lastIndex), false)
        }
        root.addView(pager)

        fun showImageMoreMenu(anchor: View, currentFile: File) {
            val popup = PopupMenu(this, anchor)
            val favSet = (prefs.getStringSet("favourites", emptySet()) ?: emptySet()).toMutableSet()
            val isFav = favSet.contains(currentFile.absolutePath)
            popup.menu.add(if (isFav) "Remove from favourites" else "Add to favourites")
            popup.menu.add("Set as wallpaper")
            popup.menu.add("Open in another app")
            popup.menu.add("Details")
            popup.setOnMenuItemClickListener { item ->
                when (item.title.toString()) {
                    "Add to favourites" -> {
                        favSet.add(currentFile.absolutePath)
                        prefs.edit().putStringSet("favourites", favSet).apply()
                        refreshFavSnapshot()
                        fileAdapter.notifyDataSetChanged()
                        Toast.makeText(this, "Added to favourites", Toast.LENGTH_SHORT).show()
                    }
                    "Remove from favourites" -> {
                        favSet.remove(currentFile.absolutePath)
                        prefs.edit().putStringSet("favourites", favSet).apply()
                        refreshFavSnapshot()
                        fileAdapter.notifyDataSetChanged()
                        Toast.makeText(this, "Removed from favourites", Toast.LENGTH_SHORT).show()
                    }
                    "Set as wallpaper" -> setImageWallpaper(currentFile)
                    "Open in another app" -> {
                        try {
                            val uri = FileProvider.getUriForFile(this, "$packageName.provider", currentFile)
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(uri, getMimeType(currentFile))
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            startActivity(Intent.createChooser(intent, "Open with"))
                        } catch (e: Exception) {
                            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                    "Details" -> showExifDialog(currentFile)
                }
                true
            }
            popup.show()
        }

        bottomBar.addView(createActionBtn("↗", "Send", Color.WHITE) {
            val f = images[pager.currentItem]
            selectedFiles.clear()
            selectedFiles.add(f)
            shareSelected()
        })
        bottomBar.addView(createActionBtn("↻", "Rotate", Color.WHITE) {
            val idx = pager.currentItem
            rotations[idx] = (rotations[idx] + 90) % 360
            pager.adapter?.notifyItemChanged(idx)
        })
        bottomBar.addView(createActionBtn("🖼", "Wallpaper", Color.WHITE) {
            setImageWallpaper(images[pager.currentItem])
        })
        bottomBar.addView(createActionBtn("🗑", "Delete", Color.parseColor("#FF5252")) {
            val f = images[pager.currentItem]
            dialog.dismiss()
            showMiDeleteBottomSheet(listOf(f))
        })
        bottomBar.addView(createActionBtn("⋯", "More", Color.WHITE) { anchor ->
            showImageMoreMenu(anchor, images[pager.currentItem])
        })
        root.addView(bottomBar)

        dialog.setOnDismissListener {
            bottomNavBar.visibility = prevNavVisibility
            bottomActionBar.visibility = prevActionVisibility
        }

        dialog.setContentView(
            root,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        dialog.show()
    }

    private fun getMimeType(file: File): String {
        val ext = file.extension.lowercase(Locale.ROOT)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    }

    override fun onBackPressed() {
        if (isSelectionMode) {
            exitSelectionMode()
            return
        }
        val root = Environment.getExternalStorageDirectory()
        if (isCategoryView || currentDir == vaultDir || activeTab != "storage") {
            isCategoryView = false
            activeCategoryName = null
            docTabsScroll.visibility = View.GONE
            tvEmptyState.visibility = View.GONE
            activeTab = "storage"
            tvTitle.text = "Storage"
            refreshStorageBar()
            loadDirectory(root)
        } else if (currentDir != root && currentDir.parentFile != null) {
            loadDirectory(currentDir.parentFile!!)
        } else {
            super.onBackPressed()
        }
    }

    inner class ZoomableImageView(ctx: Context, private val onSingleTap: () -> Unit) :
        androidx.appcompat.widget.AppCompatImageView(ctx) {
        private val matrixZoom = Matrix()
        private val baseMatrix = Matrix()
        private var saveScale = 1f
        private val minScale = 1f
        private val maxScale = 6f
        private val doubleTapScale = 2.6f
        private val last = PointF()
        private var isInitialized = false
        private var animRunnable: Runnable? = null

        private val scaleDetector = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                cancelAnim()
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                ensureBaseMatrix()
                val prevScale = saveScale
                val nextScale = (saveScale * detector.scaleFactor).coerceIn(minScale, maxScale)
                val factor = if (prevScale > 0f) nextScale / prevScale else 1f
                saveScale = nextScale
                matrixZoom.postScale(factor, factor, detector.focusX, detector.focusY)
                clampMatrix(matrixZoom, saveScale)
                imageMatrix = matrixZoom
                parent?.requestDisallowInterceptTouchEvent(saveScale > 1.02f)
                return true
            }
        })

        private val gestureDetector = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                onSingleTap()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                ensureBaseMatrix()
                if (saveScale > 1.08f) {
                    animateToMatrix(baseMatrix, 1f)
                } else {
                    val targetMatrix = Matrix(baseMatrix)
                    val factor = doubleTapScale
                    targetMatrix.postScale(factor, factor, e.x, e.y)
                    clampMatrix(targetMatrix, factor)
                    animateToMatrix(targetMatrix, factor)
                }
                return true
            }
        })

        init {
            scaleType = ScaleType.MATRIX
        }

        override fun setImageBitmap(bm: Bitmap?) {
            super.setImageBitmap(bm)
            isInitialized = false
            post { resetZoom() }
        }

        override fun setImageDrawable(drawable: Drawable?) {
            super.setImageDrawable(drawable)
            isInitialized = false
            post { resetZoom() }
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (w > 0 && h > 0) {
                isInitialized = false
                resetZoom()
            }
        }

        private fun ensureBaseMatrix(): Boolean {
            val d = drawable ?: return false
            val vw = width.toFloat()
            val vh = height.toFloat()
            val dw = d.intrinsicWidth.toFloat()
            val dh = d.intrinsicHeight.toFloat()
            if (vw <= 0f || vh <= 0f || dw <= 0f || dh <= 0f) return false

            if (!isInitialized) {
                baseMatrix.reset()
                val scale = minOf(vw / dw, vh / dh)
                val dx = (vw - dw * scale) * 0.5f
                val dy = (vh - dh * scale) * 0.5f
                baseMatrix.postScale(scale, scale)
                baseMatrix.postTranslate(dx, dy)
                isInitialized = true
            }
            return true
        }

        fun resetZoom() {
            cancelAnim()
            if (!ensureBaseMatrix()) {
                saveScale = 1f
                matrixZoom.reset()
                imageMatrix = matrixZoom
                parent?.requestDisallowInterceptTouchEvent(false)
                return
            }
            saveScale = 1f
            matrixZoom.set(baseMatrix)
            imageMatrix = matrixZoom
            parent?.requestDisallowInterceptTouchEvent(false)
        }

        private fun animateToMatrix(target: Matrix, targetScale: Float) {
            cancelAnim()
            val start = Matrix(matrixZoom)
            val startScale = saveScale
            val startTime = SystemClock.uptimeMillis()
            val duration = 150L
            val current = Matrix()
            val sVals = FloatArray(9)
            val tVals = FloatArray(9)
            start.getValues(sVals)
            target.getValues(tVals)

            val r = object : Runnable {
                override fun run() {
                    val elapsed = SystemClock.uptimeMillis() - startTime
                    val t = (elapsed.toFloat() / duration).coerceIn(0f, 1f)
                    val ease = 1f - (1f - t) * (1f - t)
                    val cVals = FloatArray(9) { i -> sVals[i] + (tVals[i] - sVals[i]) * ease }
                    current.setValues(cVals)
                    matrixZoom.set(current)
                    imageMatrix = matrixZoom
                    saveScale = startScale + (targetScale - startScale) * ease

                    if (t < 1f) {
                        animRunnable = this
                        postOnAnimation(this)
                    } else {
                        matrixZoom.set(target)
                        imageMatrix = matrixZoom
                        saveScale = targetScale
                        parent?.requestDisallowInterceptTouchEvent(saveScale > 1.03f)
                        animRunnable = null
                    }
                }
            }
            animRunnable = r
            postOnAnimation(r)
        }

        private fun cancelAnim() {
            animRunnable?.let { removeCallbacks(it) }
            animRunnable = null
        }

        private fun clampMatrix(target: Matrix = matrixZoom, scaleFactor: Float = saveScale) {
            val d = drawable ?: return
            val vw = width.toFloat()
            val vh = height.toFloat()
            val rect = RectF(0f, 0f, d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat())
            target.mapRect(rect)

            var dx = 0f
            var dy = 0f
            if (rect.width() <= vw) {
                dx = (vw - rect.width()) * 0.5f - rect.left
            } else {
                if (rect.left > 0f) dx = -rect.left
                if (rect.right < vw) dx = vw - rect.right
            }

            if (rect.height() <= vh) {
                dy = (vh - rect.height()) * 0.5f - rect.top
            } else {
                if (rect.top > 0f) dy = -rect.top
                if (rect.bottom < vh) dy = vh - rect.bottom
            }

            if (scaleFactor <= 1.02f) {
                target.set(baseMatrix)
            } else {
                target.postTranslate(dx, dy)
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            gestureDetector.onTouchEvent(event)
            scaleDetector.onTouchEvent(event)

            val isZoomed = saveScale > 1.03f
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cancelAnim()
                    last.set(event.x, event.y)
                    parent?.requestDisallowInterceptTouchEvent(isZoomed)
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    cancelAnim()
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (isZoomed && !scaleDetector.isInProgress) {
                        val dx = event.x - last.x
                        val dy = event.y - last.y
                        if (abs(dx) > 1f || abs(dy) > 1f) {
                            matrixZoom.postTranslate(dx, dy)
                            clampMatrix()
                            imageMatrix = matrixZoom
                        }
                        parent?.requestDisallowInterceptTouchEvent(true)
                    } else if (!isZoomed) {
                        parent?.requestDisallowInterceptTouchEvent(false)
                    }
                    last.set(event.x, event.y)
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (event.pointerCount <= 2) {
                        val otherIdx = if (event.actionIndex == 0) 1 else 0
                        last.set(event.getX(otherIdx), event.getY(otherIdx))
                    }
                    if (saveScale <= 1.04f) {
                        animateToMatrix(baseMatrix, 1f)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (saveScale <= 1.04f) {
                        animateToMatrix(baseMatrix, 1f)
                    } else {
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
            }
            return true
        }
    }

    inner class FileAdapter : RecyclerView.Adapter<FileAdapter.VH>() {
        inner class VH(
            val root: LinearLayout,
            val icon: ImageView,
            val badge: TextView,
            val title: TextView,
            val sub: TextView,
            val check: TextView
        ) : RecyclerView.ViewHolder(root)

        override fun getItemViewType(position: Int): Int = if (isGridForCurrentScope()) 1 else 0

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val grid = viewType == 1
            val row = LinearLayout(this@MainActivity).apply {
                orientation = if (grid) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
                gravity = if (grid) Gravity.CENTER_HORIZONTAL else Gravity.CENTER_VERTICAL
                setPadding(dp(if (grid) 6 else 12), dp(if (grid) 8 else 10), dp(if (grid) 6 else 12), dp(if (grid) 8 else 10))
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            val thumbSize = dp(if (grid) 76 else 46)
            val thumbWrap = FrameLayout(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(thumbSize, thumbSize).apply {
                    if (!grid) rightMargin = dp(14)
                }
            }
            val iv = ImageView(this@MainActivity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            val tvBadge = TextView(this@MainActivity).apply {
                textSize = 8f
                setTextColor(Color.WHITE)
                paint.isFakeBoldText = true
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(1), dp(4), dp(1))
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.END
                ).apply {
                    bottomMargin = dp(2)
                    rightMargin = dp(2)
                }
                visibility = View.GONE
            }
            val tvGridCheck = TextView(this@MainActivity).apply {
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(2), dp(4), dp(2))
                layoutParams = FrameLayout.LayoutParams(
                    dp(24),
                    dp(24),
                    Gravity.TOP or Gravity.END
                ).apply {
                    topMargin = dp(3)
                    rightMargin = dp(3)
                }
                visibility = View.GONE
            }
            thumbWrap.addView(iv)
            thumbWrap.addView(tvBadge)
            if (grid) thumbWrap.addView(tvGridCheck)

            val textBox = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = if (grid) Gravity.CENTER_HORIZONTAL else Gravity.START or Gravity.CENTER_VERTICAL
                layoutParams = if (grid) {
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(6) }
                } else {
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
            }
            val tvName = TextView(this@MainActivity).apply {
                textSize = if (grid) 12f else 15f
                setTextColor(textPrimary())
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
                if (grid) gravity = Gravity.CENTER
            }
            val tvSub = TextView(this@MainActivity).apply {
                textSize = if (grid) 10f else 12f
                setTextColor(textSecondary())
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                if (grid) gravity = Gravity.CENTER
            }
            textBox.addView(tvName)
            textBox.addView(tvSub)

            val tvListCheck = TextView(this@MainActivity).apply {
                textSize = 18f
                gravity = Gravity.CENTER
                minWidth = dp(36)
                setPadding(dp(8), 0, dp(6), 0)
            }

            row.addView(thumbWrap)
            row.addView(textBox)
            if (!grid) row.addView(tvListCheck)

            return VH(row, iv, tvBadge, tvName, tvSub, if (grid) tvGridCheck else tvListCheck)
        }

        override fun getItemCount() = displayedFiles.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val file = displayedFiles[position]
            val grid = holder.itemViewType == 1
            holder.title.text = file.name
            val dateStr = dateFormatter.format(Date(file.lastModified()))
            val isDownloadDir = file.isDirectory && file.name.equals("Download", ignoreCase = true)
            val extLower = file.extension.lowercase(Locale.ROOT)
            val extUpper = extLower.uppercase(Locale.ROOT)

            if (file.isDirectory) {
                holder.badge.visibility = View.GONE
                val count = folderCountCache[file.absolutePath] ?: 0
                val itemCountStr = formatItemCount(count)
                val baseSubText = if (grid) itemCountStr else "$dateStr  |  $itemCountStr"
                holder.sub.text = applyFavSubtitle(file, baseSubText)
                if (!grid && isDownloadDir) {
                    holder.sub.compoundDrawablePadding = dp(6)
                    holder.sub.setCompoundDrawablesRelativeWithIntrinsicBounds(
                        R.drawable.ic_download_badge, 0, 0, 0
                    )
                } else {
                    holder.sub.compoundDrawablePadding = 0
                    holder.sub.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
                }
            } else {
                holder.sub.compoundDrawablePadding = 0
                holder.sub.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
                val sizeStr = Formatter.formatFileSize(this@MainActivity, file.length())
                if (extUpper.isNotEmpty() && extUpper.length <= 5) {
                    holder.badge.text = extUpper
                    holder.badge.background = GradientDrawable().apply {
                        setColor(getExtBadgeColor(extLower))
                        cornerRadius = dp(4).toFloat()
                    }
                    holder.badge.visibility = View.VISIBLE
                    val baseSub = if (grid) sizeStr else "$dateStr  |  $extUpper  |  $sizeStr"
                    holder.sub.text = applyFavSubtitle(file, baseSub)
                } else {
                    holder.badge.visibility = View.GONE
                    val baseSub = if (grid) sizeStr else "$dateStr  |  $sizeStr"
                    holder.sub.text = applyFavSubtitle(file, baseSub)
                }
            }

            holder.icon.clearColorFilter()
            holder.icon.tag = file.absolutePath

            if (file.isDirectory) {
                holder.icon.scaleType = ImageView.ScaleType.CENTER_CROP
                val perFolderIcon = getFolderCustomIconFile(file)
                if (perFolderIcon != null) {
                    val memKey = "folder_icon_${file.absolutePath}"
                    val cached = memoryCache.get(memKey)
                    if (cached != null) {
                        holder.icon.setImageBitmap(cached)
                    } else {
                        holder.icon.setImageResource(R.drawable.ic_folder_3d)
                        ioExecutor.execute {
                            val bmp = BitmapFactory.decodeFile(perFolderIcon.absolutePath)
                            if (bmp != null) {
                                memoryCache.put(memKey, bmp)
                                runOnUiThread {
                                    if (!isFinishing && !isDestroyed && holder.icon.tag == file.absolutePath) {
                                        holder.icon.setImageBitmap(bmp)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    when (iconMode) {
                        "custom" -> {
                            val customFile = File(filesDir, "custom_folder_icon.png")
                            val cachedCustom = memoryCache.get("global_custom_folder_icon")
                            if (cachedCustom != null) {
                                holder.icon.setImageBitmap(cachedCustom)
                            } else if (customFile.exists()) {
                                holder.icon.setImageResource(R.drawable.ic_folder_3d)
                                ioExecutor.execute {
                                    val bmp = BitmapFactory.decodeFile(customFile.absolutePath)
                                    if (bmp != null) {
                                        memoryCache.put("global_custom_folder_icon", bmp)
                                        runOnUiThread {
                                            if (!isFinishing && !isDestroyed && holder.icon.tag == file.absolutePath) {
                                                holder.icon.setImageBitmap(bmp)
                                            }
                                        }
                                    }
                                }
                            } else {
                                holder.icon.setImageResource(R.drawable.ic_folder_3d)
                            }
                        }
                        "minimal" -> holder.icon.setImageResource(android.R.drawable.ic_menu_agenda)
                        else -> holder.icon.setImageResource(R.drawable.ic_folder_3d)
                    }
                }
            } else {
                val isImg = extLower in listOf("jpg", "jpeg", "png", "webp", "bmp", "gif")
                val isVid = extLower in allVideoExts
                val memKey = getCacheKey(file)
                when {
                    isImg || isVid -> {
                        holder.icon.scaleType = ImageView.ScaleType.CENTER_CROP
                        holder.icon.setImageResource(
                            if (isVid) android.R.drawable.ic_media_play else android.R.drawable.ic_menu_gallery
                        )
                        val memBmp = memoryCache.get(memKey)
                        if (memBmp != null) {
                            holder.icon.setImageBitmap(memBmp)
                        } else {
                            ioExecutor.execute {
                                if (holder.icon.tag != file.absolutePath) return@execute
                                val bmp = getCachedThumbnail(file, isVid)
                                if (bmp != null) {
                                    runOnUiThread {
                                        if (!isFinishing && !isDestroyed && holder.icon.tag == file.absolutePath) {
                                            holder.icon.setImageBitmap(bmp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    extLower in allAudioExts -> {
                        holder.icon.scaleType = ImageView.ScaleType.CENTER_INSIDE
                        holder.icon.setImageResource(R.drawable.ic_cat_music)
                    }
                    extLower == "pdf" -> {
                        val lockKey = "${memKey}_locked"
                        val isCachedLocked = prefs.getBoolean(lockKey, false)
                        val memBmp = memoryCache.get(memKey)
                        when {
                            isCachedLocked -> {
                                holder.icon.scaleType = ImageView.ScaleType.CENTER_INSIDE
                                holder.icon.setImageResource(R.drawable.ic_cat_vault)
                                holder.badge.text = "LOCKED"
                                holder.badge.visibility = View.VISIBLE
                            }
                            memBmp != null -> {
                                holder.icon.scaleType = ImageView.ScaleType.CENTER_CROP
                                holder.icon.setImageBitmap(memBmp)
                            }
                            else -> {
                                holder.icon.scaleType = ImageView.ScaleType.CENTER_CROP
                                holder.icon.setImageResource(android.R.drawable.ic_menu_save)
                                ioExecutor.execute {
                                    if (holder.icon.tag != file.absolutePath) return@execute
                                    val res = renderPdfPreviewWithLock(file)
                                    if (res.isLocked) {
                                        prefs.edit().putBoolean(lockKey, true).apply()
                                        runOnUiThread {
                                            if (!isFinishing && !isDestroyed && holder.icon.tag == file.absolutePath) {
                                                holder.icon.scaleType = ImageView.ScaleType.CENTER_INSIDE
                                                holder.icon.setImageResource(R.drawable.ic_cat_vault)
                                                holder.badge.text = "LOCKED"
                                                holder.badge.visibility = View.VISIBLE
                                            }
                                        }
                                    } else if (res.bitmap != null) {
                                        memoryCache.put(memKey, res.bitmap)
                                        runOnUiThread {
                                            if (!isFinishing && !isDestroyed && holder.icon.tag == file.absolutePath) {
                                                holder.icon.scaleType = ImageView.ScaleType.CENTER_CROP
                                                holder.icon.setImageBitmap(res.bitmap)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    extLower == "txt" -> {
                        val memBmp = memoryCache.get(memKey)
                        if (memBmp != null) {
                            holder.icon.scaleType = ImageView.ScaleType.CENTER_CROP
                            holder.icon.setImageBitmap(memBmp)
                        } else {
                            holder.icon.scaleType = ImageView.ScaleType.CENTER_INSIDE
                            holder.icon.setImageResource(R.drawable.ic_cat_docs)
                            ioExecutor.execute {
                                if (holder.icon.tag != file.absolutePath) return@execute
                                val bmp = renderTxtPreview(file)
                                if (bmp != null) {
                                    memoryCache.put(memKey, bmp)
                                    runOnUiThread {
                                        if (!isFinishing && !isDestroyed && holder.icon.tag == file.absolutePath) {
                                            holder.icon.scaleType = ImageView.ScaleType.CENTER_CROP
                                            holder.icon.setImageBitmap(bmp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    extLower == "apk" -> {
                        holder.icon.scaleType = ImageView.ScaleType.CENTER_INSIDE
                        val cachedApk = apkIconCache.get(file.absolutePath)
                        if (cachedApk != null) {
                            holder.icon.setImageDrawable(cachedApk)
                        } else {
                            holder.icon.setImageResource(R.drawable.ic_cat_apks)
                            ioExecutor.execute {
                                if (holder.icon.tag != file.absolutePath) return@execute
                                val apkDrawable = getApkIcon(file)
                                if (apkDrawable != null) {
                                    apkIconCache.put(file.absolutePath, apkDrawable)
                                    runOnUiThread {
                                        if (!isFinishing && !isDestroyed && holder.icon.tag == file.absolutePath) {
                                            holder.icon.setImageDrawable(apkDrawable)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    extLower in archiveExts -> {
                        holder.icon.scaleType = ImageView.ScaleType.CENTER_INSIDE
                        holder.icon.setImageResource(R.drawable.ic_cat_archives)
                    }
                    else -> {
                        holder.icon.scaleType = ImageView.ScaleType.CENTER_INSIDE
                        holder.icon.setImageResource(android.R.drawable.ic_menu_save)
                    }
                }
            }

            if (isSelectionMode) {
                val checked = selectedFiles.contains(file)
                holder.check.text = if (checked) "✓" else "○"
                holder.check.setTextColor(if (checked) Color.WHITE else Color.parseColor("#D0D0D8"))
                holder.check.background = if (grid) {
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(if (checked) Color.parseColor("#2196F3") else Color.parseColor("#99000000"))
                        setStroke(dp(1), if (checked) Color.parseColor("#2196F3") else Color.WHITE)
                    }
                } else {
                    null
                }
                if (!grid) {
                    holder.check.setTextColor(if (checked) Color.parseColor("#2196F3") else textSecondary())
                }
                holder.check.visibility = View.VISIBLE
            } else {
                holder.check.background = null
                if (grid) {
                    holder.check.visibility = View.GONE
                } else {
                    holder.check.text = if (file.isDirectory) "›" else ""
                    holder.check.setTextColor(textSecondary())
                    holder.check.visibility = if (file.isDirectory) View.VISIBLE else View.INVISIBLE
                }
            }

            holder.root.setOnClickListener {
                if (isSelectionMode) {
                    if (selectedFiles.contains(file)) selectedFiles.remove(file) else selectedFiles.add(file)
                    if (selectedFiles.isEmpty()) exitSelectionMode() else {
                        updateSelectionUI()
                        notifyItemChanged(position)
                    }
                } else {
                    openFile(file)
                }
            }
            holder.root.setOnLongClickListener {
                if (!isSelectionMode) enterSelectionMode(file)
                true
            }
        }
    }
}