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

        topBarNormal.addView(createIconBtn("🔍") { showMiSearchScreen() })
        topBarNormal.addView(createIconBtn("⚙️") { showFeatureSettingsSheet() })
        topBarNormal.addView(createIconBtn("⋮") { showTopOverflowMenu(it) })

        // 2. Top Bar (Selection Mode)
        topBarSelection = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(14), dp(12), dp(10))
            visibility = View.GONE
