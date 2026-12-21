package com.myfilemanager.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.github.junrar.Junrar
import net.lingala.zip4j.ZipFile
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor

class MainActivity : AppCompatActivity() {

    private lateinit var tvTitle: TextView
    private lateinit var tvPath: TextView
    private lateinit var tvStorageLabel: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var etSearch: EditText
    private lateinit var btnSearch: ImageButton
    private lateinit var btnSort: ImageButton
    private lateinit var btnViewToggle: ImageButton
    private lateinit var btnMenu: ImageButton
    private lateinit var btnNewFolder: ImageButton
    private lateinit var btnToggleMore: TextView
    private lateinit var btnGroupByType: TextView
    private lateinit var rvCategories: RecyclerView
    private lateinit var rvFiles: RecyclerView

    private lateinit var btnActionSend: View
    private lateinit var btnActionCopy: View
    private lateinit var btnActionMove: View
    private lateinit var btnActionDelete: View
    private lateinit var btnActionMore: View

    private val prefs by lazy { getSharedPreferences("fm_prefs", Context.MODE_PRIVATE) }

    private var currentDir: File = Environment.getExternalStorageDirectory()
    private val vaultDir: File
        get() = File(Environment.getExternalStorageDirectory(), ".MyHiddenVault")

    private var allFiles: List<File> = emptyList()
    private var displayedFiles: List<File> = emptyList()
    private val selectedFiles = linkedSetOf<File>()

    private var clipboardFiles: List<File> = emptyList()
    private var isMoveOperation = false

    private var sortMode = 0 // 0: Name, 1: Date, 2: Size, 3: Type
    private var showHidden = false
    private var isCategoryExpanded = true
    private var isGridView = false
    private var inVaultMode = false

    private var iconSizeDp = 44 // 34: Small, 44: Medium, 56: Large
    private var activeIconPack = "default" // default, minimal, or package name

    private lateinit var fileAdapter: FileAdapter
    private lateinit var categoryAdapter: CategoryAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        applySavedTheme()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        loadSettings()
        bindViews()
        setupRecyclerViews()
        setupListeners()
        setupBackNavigation()

        checkAndRequestPermissions()
    }

    private fun applySavedTheme() {
        when (prefs.getInt("theme_mode", 0)) {
            1 -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            2 -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            else -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        }
    }

    private fun loadSettings() {
        showHidden = prefs.getBoolean("show_hidden", false)
        iconSizeDp = prefs.getInt("icon_size_dp", 44)
        activeIconPack = prefs.getString("icon_pack", "default") ?: "default"
        sortMode = prefs.getInt("sort_mode", 0)
    }

    private fun bindViews() {
        tvTitle = findViewById(R.id.tvTitle)
        tvPath = findViewById(R.id.tvPath)
        tvStorageLabel = findViewById(R.id.tvStorageLabel)
        tvEmpty = findViewById(R.id.tvEmpty)
        etSearch = findViewById(R.id.etSearch)
        btnSearch = findViewById(R.id.btnSearch)
        btnSort = findViewById(R.id.btnSort)
        btnViewToggle = findViewById(R.id.btnViewToggle)
        btnMenu = findViewById(R.id.btnMenu)
        btnNewFolder = findViewById(R.id.btnNewFolder)
        btnToggleMore = findViewById(R.id.btnToggleMore)
        btnGroupByType = findViewById(R.id.btnGroupByType)
        rvCategories = findViewById(R.id.rvCategories)
        rvFiles = findViewById(R.id.rvFiles)

        btnActionSend = findViewById(R.id.btnActionSend)
        btnActionCopy = findViewById(R.id.btnActionCopy)
        btnActionMove = findViewById(R.id.btnActionMove)
        btnActionDelete = findViewById(R.id.btnActionDelete)
        btnActionMore = findViewById(R.id.btnActionMore)
    }

    private fun setupRecyclerViews() {
        val categories = listOf(
            CategoryItem("Images", android.R.drawable.ic_menu_gallery, "image"),
            CategoryItem("Videos", android.R.drawable.ic_media_play, "video"),
            CategoryItem("Music", android.R.drawable.ic_lock_silent_mode_off, "audio"),
            CategoryItem("Docs", android.R.drawable.ic_menu_edit, "doc"),
            CategoryItem("APKs", android.R.drawable.ic_menu_manage, "apk"),
            CategoryItem("Archives", android.R.drawable.ic_menu_save, "archive"),
            CategoryItem("Download", android.R.drawable.stat_sys_download_done, "download"),
            CategoryItem("Vault", android.R.drawable.ic_lock_lock, "vault")
        )

        categoryAdapter = CategoryAdapter(categories) { item ->
            when (item.key) {
                "download" -> {
                    inVaultMode = false
                    loadDirectory(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
                }
                "vault" -> openPrivateVault()
                else -> showCategoryFiles(item.title, item.key)
            }
        }
        rvCategories.layoutManager = GridLayoutManager(this, 4)
        rvCategories.adapter = categoryAdapter

        fileAdapter = FileAdapter(
            onItemClick = { file ->
                if (selectedFiles.isNotEmpty()) {
                    toggleSelection(file)
                } else if (file.isDirectory) {
                    loadDirectory(file)
                } else {
                    openOrExtractFile(file)
                }
            },
            onItemLongClick = { file ->
                toggleSelection(file)
            }
        )
        rvFiles.layoutManager = LinearLayoutManager(this)
        rvFiles.adapter = fileAdapter
    }

    private fun setupListeners() {
        btnSearch.setOnClickListener {
            if (etSearch.visibility == View.VISIBLE) {
                etSearch.visibility = View.GONE
                etSearch.text.clear()
                filterFiles("")
            } else {
                etSearch.visibility = View.VISIBLE
                etSearch.requestFocus()
            }
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterFiles(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        btnSort.setOnClickListener { showSortMenu(it) }
        btnGroupByType.setOnClickListener {
            sortMode = 3
            prefs.edit().putInt("sort_mode", sortMode).apply()
            applySortAndDisplay()
            Toast.makeText(this, "Grouped by Type", Toast.LENGTH_SHORT).show()
        }

        btnViewToggle.setOnClickListener {
            isGridView = !isGridView
            rvFiles.layoutManager = if (isGridView) {
                GridLayoutManager(this, 3)
            } else {
                LinearLayoutManager(this)
            }
            fileAdapter.notifyDataSetChanged()
        }

        btnToggleMore.setOnClickListener {
            isCategoryExpanded = !isCategoryExpanded
            rvCategories.visibility = if (isCategoryExpanded) View.VISIBLE else View.GONE
            btnToggleMore.text = if (isCategoryExpanded) "More ▲" else "More ▼"
        }

        btnNewFolder.setOnClickListener { showCreateFolderDialog() }
        btnMenu.setOnClickListener { showMainMenu(it) }

        btnActionSend.setOnClickListener { shareSelectedFiles() }
        btnActionCopy.setOnClickListener { prepareClipboard(false) }
        btnActionMove.setOnClickListener { prepareClipboard(true) }
        btnActionDelete.setOnClickListener { confirmDeleteSelected() }
        btnActionMore.setOnClickListener { showMoreActionMenu(it) }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    selectedFiles.isNotEmpty() -> {
                        selectedFiles.clear()
                        fileAdapter.notifyDataSetChanged()
                        updateTitle()
                    }
                    etSearch.visibility == View.VISIBLE -> {
                        etSearch.visibility = View.GONE
                        etSearch.text.clear()
                        filterFiles("")
                    }
                    inVaultMode -> {
                        inVaultMode = false
                        loadDirectory(Environment.getExternalStorageDirectory())
                    }
                    currentDir.absolutePath != Environment.getExternalStorageDirectory().absolutePath &&
                            currentDir.parentFile != null -> {
                        loadDirectory(currentDir.parentFile!!)
                    }
                    else -> finish()
                }
            }
        })
    }

    private fun checkAndRequestPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(intent)
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            } else {
                loadDirectory(currentDir)
            }
        } else {
            val perms = arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
            if (perms.any { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }) {
                ActivityCompat.requestPermissions(this, perms, 1001)
            } else {
                loadDirectory(currentDir)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
            loadDirectory(currentDir)
        }
    }

    private fun loadDirectory(dir: File) {
        if (!dir.exists() || !dir.isDirectory) return
        currentDir = dir
        selectedFiles.clear()
        tvPath.text = dir.absolutePath
        tvStorageLabel.text = if (inVaultMode) "Private Vault" else "Internal storage"

        val list = dir.listFiles()?.filter {
            showHidden || inVaultMode || !it.name.startsWith(".")
        } ?: emptyList()

        allFiles = list
        applySortAndDisplay()
        updateTitle()
    }

    private fun applySortAndDisplay() {
        val sorted = when (sortMode) {
            1 -> allFiles.sortedWith(compareByDescending<File> { it.isDirectory }.thenByDescending { it.lastModified() })
            2 -> allFiles.sortedWith(compareByDescending<File> { it.isDirectory }.thenByDescending { it.length() })
            3 -> allFiles.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { getFileTypeRank(it) }.thenBy { it.name.lowercase() })
            else -> allFiles.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
        }
        displayedFiles = sorted
        fileAdapter.notifyDataSetChanged()
        tvEmpty.visibility = if (displayedFiles.isEmpty()) View.VISIBLE else View.GONE
        rvFiles.visibility = if (displayedFiles.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun filterFiles(query: String) {
        displayedFiles = if (query.isBlank()) {
            allFiles
        } else {
            allFiles.filter { it.name.contains(query, ignoreCase = true) }
        }
        fileAdapter.notifyDataSetChanged()
        tvEmpty.visibility = if (displayedFiles.isEmpty()) View.VISIBLE else View.GONE
        rvFiles.visibility = if (displayedFiles.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun getFileTypeRank(file: File): Int {
        if (file.isDirectory) return 0
        val ext = file.extension.lowercase()
        return when {
            ext in listOf("jpg", "jpeg", "png", "webp", "gif") -> 1
            ext in listOf("mp4", "mkv", "avi", "mov", "3gp") -> 2
            ext in listOf("mp3", "m4a", "wav", "flac", "ogg") -> 3
            ext in listOf("pdf", "doc", "docx", "txt", "xls", "xlsx", "ppt") -> 4
            ext in listOf("zip", "rar", "7z", "tar") -> 5
            ext == "apk" -> 6
            else -> 7
        }
    }

    private fun showCategoryFiles(title: String, key: String) {
        inVaultMode = false
        val root = Environment.getExternalStorageDirectory()
        val matched = mutableListOf<File>()
        root.walkTopDown().maxDepth(4).onEnter { !it.name.startsWith(".") && it.name != "Android" }.forEach { f ->
            if (f.isFile) {
                val ext = f.extension.lowercase()
                val ok = when (key) {
                    "image" -> ext in listOf("jpg", "jpeg", "png", "webp", "gif")
                    "video" -> ext in listOf("mp4", "mkv", "avi", "mov")
                    "audio" -> ext in listOf("mp3", "m4a", "wav", "flac", "ogg")
                    "doc" -> ext in listOf("pdf", "doc", "docx", "txt", "xls", "xlsx")
                    "apk" -> ext == "apk"
                    "archive" -> ext in listOf("zip", "rar", "7z")
                    else -> false
                }
                if (ok) matched.add(f)
            }
        }
        allFiles = matched
        tvPath.text = "Category: $title"
        tvStorageLabel.text = title
        applySortAndDisplay()
    }

    private fun toggleSelection(file: File) {
        if (selectedFiles.contains(file)) selectedFiles.remove(file) else selectedFiles.add(file)
        fileAdapter.notifyDataSetChanged()
        updateTitle()
    }

    private fun updateTitle() {
        tvTitle.text = if (selectedFiles.isEmpty()) {
            if (inVaultMode) "Private Vault" else "Storage"
        } else {
            "${selectedFiles.size} selected"
        }
    }

    private fun openOrExtractFile(file: File) {
        val ext = file.extension.lowercase()
        if (ext == "zip" || ext == "rar") {
            AlertDialog.Builder(this)
                .setTitle(file.name)
                .setItems(arrayOf("Extract Here", "Open With...")) { _, which ->
                    if (which == 0) extractArchive(file) else openFileExternally(file)
                }.show()
        } else {
            openFileExternally(file)
        }
    }

    private fun openFileExternally(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Open with"))
        } catch (e: Exception) {
            Toast.makeText(this, "No app found to open this file", Toast.LENGTH_SHORT).show()
        }
    }

    private fun extractArchive(file: File) {
        val outDir = File(file.parentFile, file.nameWithoutExtension)
        if (!outDir.exists()) outDir.mkdirs()

        if (file.extension.equals("zip", true)) {
            try {
                val zipFile = ZipFile(file)
                if (zipFile.isEncrypted) {
                    val input = EditText(this).apply { hint = "Enter ZIP password" }
                    AlertDialog.Builder(this)
                        .setTitle("Password Required")
                        .setView(input)
                        .setPositiveButton("Extract") { _, _ ->
                            try {
                                zipFile.setPassword(input.text.toString().toCharArray())
                                zipFile.extractAll(outDir.absolutePath)
                                Toast.makeText(this, "Extracted!", Toast.LENGTH_SHORT).show()
                                loadDirectory(currentDir)
                            } catch (ex: Exception) {
                                Toast.makeText(this, "Wrong password or error", Toast.LENGTH_SHORT).show()
                            }
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else {
                    zipFile.extractAll(outDir.absolutePath)
                    Toast.makeText(this, "Extracted!", Toast.LENGTH_SHORT).show()
                    loadDirectory(currentDir)
                }
            } catch (e: Exception) {
                Toast.makeText(this, "ZIP extract failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        } else if (file.extension.equals("rar", true)) {
            try {
                Junrar.extract(file, outDir)
                Toast.makeText(this, "RAR extracted!", Toast.LENGTH_SHORT).show()
                loadDirectory(currentDir)
            } catch (e: Exception) {
                Toast.makeText(this, "RAR extract failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun shareSelectedFiles() {
        val targets = if (selectedFiles.isEmpty()) return else selectedFiles.filter { it.isFile }
        if (targets.isEmpty()) {
            Toast.makeText(this, "Select file(s) to send", Toast.LENGTH_SHORT).show()
            return
        }
        val uris = ArrayList(targets.map {
            FileProvider.getUriForFile(this, "$packageName.fileprovider", it)
        })
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_STREAM, uris[0])
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        startActivity(Intent.createChooser(intent, "Send via"))
    }

    private fun prepareClipboard(move: Boolean) {
        if (selectedFiles.isEmpty()) {
            if (clipboardFiles.isNotEmpty()) pasteClipboardHere()
            else Toast.makeText(this, "Select file(s) first", Toast.LENGTH_SHORT).show()
            return
        }
        clipboardFiles = selectedFiles.toList()
        isMoveOperation = move
        selectedFiles.clear()
        fileAdapter.notifyDataSetChanged()
        updateTitle()
        Toast.makeText(this, if (move) "Ready to Move — go to folder & tap Move/More" else "Ready to Copy — go to folder & tap Copy/More", Toast.LENGTH_LONG).show()
    }

    private fun pasteClipboardHere() {
        var count = 0
        for (src in clipboardFiles) {
            val dest = File(currentDir, src.name)
            try {
                if (isMoveOperation) {
                    if (src.renameTo(dest)) count++
                    else {
                        src.copyRecursively(dest, overwrite = true)
                        src.deleteRecursively()
                        count++
                    }
                } else {
                    src.copyRecursively(dest, overwrite = true)
                    count++
                }
            } catch (_: Exception) {}
        }
        clipboardFiles = emptyList()
        Toast.makeText(this, "$count item(s) done", Toast.LENGTH_SHORT).show()
        loadDirectory(currentDir)
    }

    private fun confirmDeleteSelected() {
        if (selectedFiles.isEmpty()) {
            Toast.makeText(this, "Select item(s) to delete", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Delete ${selectedFiles.size} item(s)?")
            .setMessage("This cannot be undone.")
            .setPositiveButton("Delete") { _, _ ->
                selectedFiles.forEach { it.deleteRecursively() }
                selectedFiles.clear()
                loadDirectory(currentDir)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showCreateFolderDialog() {
        val input = EditText(this).apply { hint = "Folder name" }
        AlertDialog.Builder(this)
            .setTitle("New Folder")
            .setView(input)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    val f = File(currentDir, name)
                    if (f.mkdirs()) loadDirectory(currentDir)
                    else Toast.makeText(this, "Could not create folder", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openPrivateVault() {
        val executor: Executor = ContextCompat.getMainExecutor(this)
        val biometricPrompt = BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                if (!vaultDir.exists()) {
                    vaultDir.mkdirs()
                    File(vaultDir, ".nomedia").createNewFile()
                }
                inVaultMode = true
                loadDirectory(vaultDir)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                Toast.makeText(applicationContext, "Auth failed: $errString", Toast.LENGTH_SHORT).show()
            }
        })

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Private Vault")
            .setSubtitle("Unlock with Fingerprint or Screen Lock")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            .build()

        biometricPrompt.authenticate(promptInfo)
    }

    private fun showSortMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add("Name")
            menu.add("Date")
            menu.add("Size")
            menu.add("Type (Grouped)")
            setOnMenuItemClickListener { item ->
                sortMode = when (item.title.toString()) {
                    "Date" -> 1
                    "Size" -> 2
                    "Type (Grouped)" -> 3
                    else -> 0
                }
                prefs.edit().putInt("sort_mode", sortMode).apply()
                applySortAndDisplay()
                true
            }
            show()
        }
    }

    private fun showMoreActionMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            if (clipboardFiles.isNotEmpty()) menu.add("Paste Here (${clipboardFiles.size})")
            if (selectedFiles.size == 1) {
                menu.add("Rename")
                menu.add("Properties")
            }
            if (selectedFiles.isNotEmpty()) menu.add("Move to Private Vault")
            menu.add("Select All")
            setOnMenuItemClickListener { item ->
                when (item.title.toString()) {
                    "Rename" -> showRenameDialog(selectedFiles.first())
                    "Properties" -> showPropertiesDialog(selectedFiles.first())
                    "Move to Private Vault" -> moveToVault()
                    "Select All" -> {
                        selectedFiles.addAll(displayedFiles)
                        fileAdapter.notifyDataSetChanged()
                        updateTitle()
                    }
                    else -> if (item.title.startsWith("Paste")) pasteClipboardHere()
                }
                true
            }
            show()
        }
    }

    private fun moveToVault() {
        if (!vaultDir.exists()) {
            vaultDir.mkdirs()
            File(vaultDir, ".nomedia").createNewFile()
        }
        selectedFiles.forEach { src ->
            val dest = File(vaultDir, src.name)
            if (!src.renameTo(dest)) {
                src.copyRecursively(dest, overwrite = true)
                src.deleteRecursively()
            }
        }
        selectedFiles.clear()
        Toast.makeText(this, "Moved to Private Vault", Toast.LENGTH_SHORT).show()
        loadDirectory(currentDir)
    }

    private fun showRenameDialog(file: File) {
        val input = EditText(this).apply { setText(file.name) }
        AlertDialog.Builder(this)
            .setTitle("Rename")
            .setView(input)
            .setPositiveButton("Rename") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty()) {
                    file.renameTo(File(file.parentFile, newName))
                    loadDirectory(currentDir)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showPropertiesDialog(file: File) {
        val sizeStr = formatSize(file.length())
        val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(file.lastModified()))
        AlertDialog.Builder(this)
            .setTitle(file.name)
            .setMessage("Path: ${file.absolutePath}\nSize: $sizeStr\nModified: $dateStr")
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showMainMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add("Theme (Light / Dark / System)")
            menu.add("Icon Size (Small / Medium / Large)")
            menu.add("Icon Pack")
            menu.add(if (showHidden) "Hide Hidden Files" else "Show Hidden Files")
            menu.add("Private Vault")
            setOnMenuItemClickListener { item ->
                when (item.title.toString()) {
                    "Theme (Light / Dark / System)" -> showThemeDialog()
                    "Icon Size (Small / Medium / Large)" -> showIconSizeDialog()
                    "Icon Pack" -> showIconPackDialog()
                    "Private Vault" -> openPrivateVault()
                    else -> {
                        showHidden = !showHidden
                        prefs.edit().putBoolean("show_hidden", showHidden).apply()
                        loadDirectory(currentDir)
                    }
                }
                true
            }
            show()
        }
    }

    private fun showThemeDialog() {
        val options = arrayOf("System Default", "Light Mode", "Dark Mode (AMOLED)")
        val current = prefs.getInt("theme_mode", 0)
        AlertDialog.Builder(this)
            .setTitle("Choose Theme")
            .setSingleChoiceItems(options, current) { dialog, which ->
                prefs.edit().putInt("theme_mode", which).apply()
                applySavedTheme()
                dialog.dismiss()
            }.show()
    }

    private fun showIconSizeDialog() {
        val options = arrayOf("Small", "Medium", "Large")
        val values = intArrayOf(34, 44, 56)
        val current = values.indexOf(iconSizeDp).coerceAtLeast(1)
        AlertDialog.Builder(this)
            .setTitle("Icon Size")
            .setSingleChoiceItems(options, current) { dialog, which ->
                iconSizeDp = values[which]
                prefs.edit().putInt("icon_size_dp", iconSizeDp).apply()
                fileAdapter.notifyDataSetChanged()
                dialog.dismiss()
            }.show()
    }

    private fun showIconPackDialog() {
        val packs = mutableListOf("Default (3D Golden)", "Minimal / Classic")
        val packKeys = mutableListOf("default", "minimal")

        // Detect installed third-party Icon Packs (ADW/Nova intents, offline)
        val pm = packageManager
        val intent = Intent("org.adw.launcher.THEMES")
        val resolveInfos = pm.queryIntentActivities(intent, 0)
        for (info in resolveInfos) {
            val label = info.loadLabel(pm).toString()
            val pkg = info.activityInfo.packageName
            if (!packKeys.contains(pkg)) {
                packs.add("$label (Installed)")
                packKeys.add(pkg)
            }
        }

        val currentIdx = packKeys.indexOf(activeIconPack).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Icon Pack")
            .setSingleChoiceItems(packs.toTypedArray(), currentIdx) { dialog, which ->
                activeIconPack = packKeys[which]
                prefs.edit().putString("icon_pack", activeIconPack).apply()
                fileAdapter.notifyDataSetChanged()
                Toast.makeText(this, "Applied: ${packs[which]}", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }.show()
    }

    private fun formatSize(bytes: Long): String {
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> String.format(Locale.getDefault(), "%.1f KB", bytes / 1024.0)
            bytes < 1024 * 1024 * 1024 -> String.format(Locale.getDefault(), "%.1f MB", bytes / (1024.0 * 1024.0))
            else -> String.format(Locale.getDefault(), "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }

    data class CategoryItem(val title: String, val iconRes: Int, val key: String)

    inner class CategoryAdapter(
        private val items: List<CategoryItem>,
        private val onClick: (CategoryItem) -> Unit
    ) : RecyclerView.Adapter<CategoryAdapter.VH>() {

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val icon: ImageView = v.findViewById(R.id.ivGridIcon)
            val name: TextView = v.findViewById(R.id.tvGridName)
            val count: TextView = v.findViewById(R.id.tvGridCount)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_grid_image, parent, false)
            return VH(v)
        }

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.icon.setImageResource(item.iconRes)
            holder.name.text = item.title
            holder.count.visibility = View.GONE
            holder.itemView.setOnClickListener { onClick(item) }
        }
    }

    inner class FileAdapter(
        private val onItemClick: (File) -> Unit,
        private val onItemLongClick: (File) -> Unit
    ) : RecyclerView.Adapter<FileAdapter.VH>() {

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val cbSelect: CheckBox = v.findViewById(R.id.cbSelect)
            val ivIcon: ImageView = v.findViewById(R.id.ivIcon)
            val tvName: TextView = v.findViewById(R.id.tvName)
            val tvInfo: TextView = v.findViewById(R.id.tvInfo)
            val ivArrow: ImageView = v.findViewById(R.id.ivArrow)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_file, parent, false)
            return VH(v)
        }

        override fun getItemCount() = displayedFiles.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val file = displayedFiles[position]
            holder.tvName.text = file.name

            val sizePx = (iconSizeDp * resources.displayMetrics.density).toInt()
            holder.ivIcon.layoutParams.width = sizePx
            holder.ivIcon.layoutParams.height = sizePx
            holder.ivIcon.requestLayout()

            val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(file.lastModified()))
            if (file.isDirectory) {
                val count = file.listFiles()?.size ?: 0
                holder.tvInfo.text = "$count items • $dateStr"
                holder.ivArrow.visibility = View.VISIBLE
                holder.ivIcon.setImageResource(android.R.drawable.ic_menu_myplaces)
                holder.ivIcon.setColorFilter(
                    ContextCompat.getColor(
                        this@MainActivity,
                        if (activeIconPack == "minimal") R.color.icon_tint else R.color.accent_gold
                    )
                )
            } else {
                holder.tvInfo.text = "${formatSize(file.length())} • $dateStr"
                holder.ivArrow.visibility = View.GONE
                holder.ivIcon.clearColorFilter()

                val ext = file.extension.lowercase()
                if (ext in listOf("jpg", "jpeg", "png", "webp")) {
                    val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
                    val bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
                    if (bmp != null) holder.ivIcon.setImageBitmap(bmp)
                    else holder.ivIcon.setImageResource(android.R.drawable.ic_menu_gallery)
                } else {
                    holder.ivIcon.setImageResource(android.R.drawable.ic_menu_agenda)
                    holder.ivIcon.setColorFilter(ContextCompat.getColor(this@MainActivity, R.color.icon_tint))
                }
            }

            val isSelected = selectedFiles.contains(file)
            holder.cbSelect.visibility = if (selectedFiles.isNotEmpty()) View.VISIBLE else View.GONE
            holder.cbSelect.isChecked = isSelected

            holder.itemView.setOnClickListener { onItemClick(file) }
            holder.itemView.setOnLongClickListener {
                onItemLongClick(file)
                true
            }
        }
    }
}
