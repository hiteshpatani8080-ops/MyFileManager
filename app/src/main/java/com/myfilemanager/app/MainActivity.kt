package com.myfilemanager.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PointF
import android.graphics.drawable.GradientDrawable
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.Size
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MainActivity : AppCompatActivity() {

    private val prefs by lazy { getSharedPreferences("my_fm_prefs", Context.MODE_PRIVATE) }
    private val ioExecutor = Executors.newFixedThreadPool(4)

    private var currentDir: File = Environment.getExternalStorageDirectory()
    private var displayedFiles: MutableList<File> = mutableListOf()
    private val selectedFiles: MutableSet<File> = mutableSetOf()
    private var isSelectionMode = false
    private var isCategoryExpanded = false
    private var activeTab = "storage" // "recent" or "storage"

    // Clipboard for Copy / Move
    private var clipboardFiles: List<File> = emptyList()
    private var isCutMode = false

    // Preferences
    private var isGridView: Boolean
        get() = prefs.getBoolean("is_grid_view", false)
        set(v) = prefs.edit().putBoolean("is_grid_view", v).apply()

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

    // Vault
    private val vaultDir: File by lazy { File(filesDir, "private_vault").apply { mkdirs() } }
    private var vaultPin: String?
        get() = prefs.getString("vault_pin", null)
        set(v) = prefs.edit().putString("vault_pin", v).apply()

    // Root UI
    private lateinit var rootContainer: LinearLayout
    private lateinit var topBarNormal: LinearLayout
    private lateinit var topBarSelection: LinearLayout
    private lateinit var tvSelectionCount: TextView
    private lateinit var tvTitle: TextView
    private lateinit var tvPath: TextView
    private lateinit var typeSection: LinearLayout
    private lateinit var tvMoreToggle: TextView
    private lateinit var extraCategoryGrid: GridLayout
    private lateinit var recyclerView: RecyclerView
    private lateinit var bottomNavBar: LinearLayout
    private lateinit var bottomActionBar: LinearLayout
    private lateinit var pasteBanner: LinearLayout
    private lateinit var tvPasteInfo: TextView

    private lateinit var fileAdapter: FileAdapter

    // Custom Icon Picker Launcher
    private val pickCustomIconLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.openInputStream(uri)?.use { input ->
                    val outFile = File(filesDir, "custom_folder_icon.png")
                    FileOutputStream(outFile).use { output -> input.copyTo(output) }
                }
                iconMode = "custom"
                fileAdapter.notifyDataSetChanged()
                Toast.makeText(this, "Custom folder icon applied!", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Failed to load icon: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(
            if (isDarkMode) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        )
        super.onCreate(savedInstanceState)

        checkStoragePermission()
        buildUI()
        setContentView(rootContainer)
        loadDirectory(currentDir)
    }

    private fun checkStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(intent)
                } catch (e: Exception) {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            }
        }
    }

    // Color Helpers based on Theme
    private fun bgColor() = if (isDarkMode) Color.parseColor("#000000") else Color.parseColor("#F5F5F5")
    private fun surfaceColor() = if (isDarkMode) Color.parseColor("#1A1A1A") else Color.parseColor("#FFFFFF")
    private fun textPrimary() = if (isDarkMode) Color.parseColor("#FFFFFF") else Color.parseColor("#111111")
    private fun textSecondary() = if (isDarkMode) Color.parseColor("#9E9E9E") else Color.parseColor("#666666")
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun buildUI() {
        rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor())
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // 1. Top Bar (Normal Mode)
        topBarNormal = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(12), dp(10))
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
            text = currentDir.absolutePath
            textSize = 12f
            setTextColor(textSecondary())
            maxLines = 1
        }
        titleBox.addView(tvTitle)
        titleBox.addView(tvPath)
        topBarNormal.addView(titleBox)

        val btnSearch = createIconBtn("🔍") { showMiSearchScreen() }
        val btnSettings = createIconBtn("⚙️") { showFeatureSettingsSheet() }
        val btnMore = createIconBtn("⋮") { showTopOverflowMenu(it) }
        topBarNormal.addView(btnSearch)
        topBarNormal.addView(btnSettings)
        topBarNormal.addView(btnMore)

        // 2. Top Bar (Selection Mode — only on Long Press)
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
            }
        }
        val btnSelectAll = createIconBtn("☑") {
            if (selectedFiles.size == displayedFiles.size) {
                selectedFiles.clear()
            } else {
                selectedFiles.addAll(displayedFiles)
            }
            updateSelectionUI()
            fileAdapter.notifyDataSetChanged()
        }
        topBarSelection.addView(btnCloseSel)
        topBarSelection.addView(tvSelectionCount)
        topBarSelection.addView(btnSelectAll)

        rootContainer.addView(topBarNormal)
        rootContainer.addView(topBarSelection)

        // Paste Banner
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
            setOnClickListener { performPaste() }
        }
        val btnCancelPaste = TextView(this).apply {
            text = "CANCEL"
            setTextColor(Color.parseColor("#EF9A9A"))
            setPadding(dp(8), dp(4), dp(4), dp(4))
            setOnClickListener {
                clipboardFiles = emptyList()
                pasteBanner.visibility = View.GONE
            }
        }
        pasteBanner.addView(tvPasteInfo)
        pasteBanner.addView(btnPasteHere)
        pasteBanner.addView(btnCancelPaste)
        rootContainer.addView(pasteBanner)

        // Scrollable Middle Area
        val contentLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }

        // 3. Type Grid Section
        typeSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(8))
        }
        val typeHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(8))
        }
        val tvTypeLabel = TextView(this).apply {
            text = "Type"
            textSize = 14f
            setTextColor(textSecondary())
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        tvMoreToggle = TextView(this).apply {
            text = "More ▼"
            textSize = 13f
            setTextColor(textSecondary())
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnClickListener {
                isCategoryExpanded = !isCategoryExpanded
                extraCategoryGrid.visibility = if (isCategoryExpanded) View.VISIBLE else View.GONE
                text = if (isCategoryExpanded) "More ▲" else "More ▼"
            }
        }
        typeHeader.addView(tvTypeLabel)
        typeHeader.addView(tvMoreToggle)
        typeSection.addView(typeHeader)

        // Default 4 Tiles
        val defaultGrid = GridLayout(this).apply {
            columnCount = 2
            useDefaultMargins = false
        }
        listOf(
            Triple("Docs", "📄", "#F5A623"),
            Triple("Images", "🖼️", "#FF6B6B"),
            Triple("Videos", "🎬", "#7C5CFF"),
            Triple("Music", "🎵", "#2ECC71")
        ).forEach { (name, emoji, tint) ->
            defaultGrid.addView(createCategoryTile(name, emoji, tint))
        }
        typeSection.addView(defaultGrid)

        // Extra 8 Tiles (Total 12 Categories)
        extraCategoryGrid = GridLayout(this).apply {
            columnCount = 2
            visibility = View.GONE
        }
        listOf(
            Triple("Archives", "🗜️", "#3B82F6"),
            Triple("APKs", "🤖", "#22C55E"),
            Triple("Transfers & downloads", "⬇️", "#0EA5E9"),
            Triple("Favourites", "❤️", "#EF4444"),
            Triple("Screenshots", "✂️", "#38BDF8"),
            Triple("Camera", "📷", "#6366F1"),
            Triple("Recorder", "🎙️", "#F43F5E"),
            Triple("Private Vault", "🔒", "#EAB308")
        ).forEach { (name, emoji, tint) ->
            extraCategoryGrid.addView(createCategoryTile(name, emoji, tint))
        }
        typeSection.addView(extraCategoryGrid)

        // Internal storage header + '+' Create Folder
        val storageHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(10), dp(4), dp(4))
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

        // 4. File RecyclerView
        recyclerView = RecyclerView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            setPadding(dp(6), 0, dp(6), dp(6))
            clipToPadding = false
        }
        fileAdapter = FileAdapter()
        updateRecyclerLayoutManager()
        recyclerView.adapter = fileAdapter
        contentLayout.addView(recyclerView)

        rootContainer.addView(contentLayout)

        // 5. Normal Bottom Navigation Bar (Recent | Storage)
        bottomNavBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(surfaceColor())
            setPadding(0, dp(8), 0, dp(10))
            gravity = Gravity.CENTER
        }
        bottomNavBar.addView(createBottomTab("🕒", "Recent") {
            activeTab = "recent"
            typeSection.visibility = View.GONE
            tvTitle.text = "Recent"
            loadRecentFiles()
        })
        bottomNavBar.addView(createBottomTab("📁", "Storage") {
            activeTab = "storage"
            typeSection.visibility = View.VISIBLE
            tvTitle.text = "Storage"
            loadDirectory(Environment.getExternalStorageDirectory())
        })
        rootContainer.addView(bottomNavBar)

        // 6. Contextual Long-Press Action Bar
        bottomActionBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(surfaceColor())
            setPadding(0, dp(8), 0, dp(10))
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        bottomActionBar.addView(createActionBtn("↗", "Send", textPrimary()) { shareSelected() })
        bottomActionBar.addView(createActionBtn("📁", "Move", textPrimary()) {
            clipboardFiles = selectedFiles.toList()
            isCutMode = true
            exitSelectionMode()
            pasteBanner.visibility = View.VISIBLE
            tvPasteInfo.text = "Move ${clipboardFiles.size} item(s)"
        })
        bottomActionBar.addView(createActionBtn("🗑", "Delete", Color.parseColor("#FF5252")) {
            showMiDeleteBottomSheet(selectedFiles.toList())
        })
        bottomActionBar.addView(createActionBtn("⋯", "More", textPrimary()) { v ->
            showSelectionMorePopup(v)
        })
        rootContainer.addView(bottomActionBar)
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

    private fun createCategoryTile(title: String, emoji: String, accentHex: String): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                setColor(surfaceColor())
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.parseColor("#2A2A2A"))
            }
            layoutParams = GridLayout.LayoutParams().apply {
                width = 0
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            setOnClickListener { openCategory(title) }
        }
        val iconBadge = TextView(this).apply {
            text = emoji
            textSize = 20f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor(accentHex))
                cornerRadius = dp(10).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                rightMargin = dp(10)
            }
        }
        val label = TextView(this).apply {
            text = title
            textSize = 13f
            setTextColor(textPrimary())
            paint.isFakeBoldText = true
            maxLines = 2
        }
        card.addView(iconBadge)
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
        recyclerView.layoutManager = if (isGridView) {
            GridLayoutManager(this, 3)
        } else {
            LinearLayoutManager(this)
        }
    }

    private fun loadDirectory(dir: File) {
        currentDir = dir
        tvPath.text = dir.absolutePath
        typeSection.visibility = if (dir == Environment.getExternalStorageDirectory() && activeTab == "storage") {
            View.VISIBLE
        } else {
            View.GONE
        }
        val list = dir.listFiles()?.toList() ?: emptyList()
        displayedFiles = filterAndSort(list).toMutableList()
        fileAdapter.notifyDataSetChanged()
    }

    private fun loadRecentFiles() {
        tvPath.text = "Recent files"
        val result = mutableListOf<File>()
        scanQuick(Environment.getExternalStorageDirectory(), result, 2)
        displayedFiles = result.sortedByDescending { it.lastModified() }.take(50).toMutableList()
        fileAdapter.notifyDataSetChanged()
    }

    private fun openCategory(cat: String) {
        if (cat == "Private Vault") {
            openVaultWithCustomPin()
            return
        }
        if (cat == "Favourites") {
            val favs = prefs.getStringSet("favourites", emptySet()) ?: emptySet()
            displayedFiles = favs.map { File(it) }.filter { it.exists() }.toMutableList()
            tvTitle.text = "Favourites"
            tvPath.text = "${displayedFiles.size} items"
            typeSection.visibility = View.GONE
            fileAdapter.notifyDataSetChanged()
            return
        }
        val root = Environment.getExternalStorageDirectory()
        when (cat) {
            "Transfers & downloads" -> loadDirectory(File(root, "Download"))
            "Screenshots" -> loadDirectory(File(root, "Pictures/Screenshots"))
            "Camera" -> loadDirectory(File(root, "DCIM/Camera"))
            "Recorder" -> loadDirectory(File(root, "Recordings"))
            else -> {
                val exts = when (cat) {
                    "Docs" -> setOf("pdf", "doc", "docx", "txt", "xls", "xlsx", "ppt", "pptx")
                    "Images" -> setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
                    "Videos" -> setOf("mp4", "mkv", "avi", "mov", "3gp", "webm")
                    "Music" -> setOf("mp3", "wav", "m4a", "flac", "ogg", "aac")
                    "Archives" -> setOf("zip", "rar", "7z", "tar", "gz")
                    "APKs" -> setOf("apk")
                    else
