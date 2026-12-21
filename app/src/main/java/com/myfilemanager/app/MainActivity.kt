package com.myfilemanager.app

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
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
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.card.MaterialCardView
import java.io.*
import java.text.SimpleDateFormat
import java.util.*
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var recyclerFiles: RecyclerView
    private lateinit var tvTitle: TextView
    private lateinit var tvPath: TextView
    private lateinit var btnBack: ImageButton
    private lateinit var btnSearch: ImageButton
    private lateinit var btnNewFolder: ImageButton
    private lateinit var btnOptions: ImageButton
    private lateinit var etSearch: EditText
    private lateinit var layoutPasteBar: LinearLayout
    private lateinit var tvPasteInfo: TextView
    private lateinit var btnCancelPaste: TextView
    private lateinit var btnPasteHere: TextView
    private lateinit var gridCategories: GridLayout
    private lateinit var tabRecent: TextView
    private lateinit var tabStorage: TextView

    private var currentDir: File = Environment.getExternalStorageDirectory()
    private var displayedFiles: MutableList<File> = mutableListOf()
    private var allCurrentFiles: List<File> = emptyList()

    private var isGridView = false
    private var showHidden = false
    private var sortMode = 0 // 0=Name, 1=Date, 2=Size, 3=Type
    private var isRecentMode = false

    private var clipboardFile: File? = null
    private var isCutOperation = false

    private val prefs by lazy { getSharedPreferences("folder_colors", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        recyclerFiles = findViewById(R.id.recyclerFiles)
        tvTitle = findViewById(R.id.tvTitle)
        tvPath = findViewById(R.id.tvPath)
        btnBack = findViewById(R.id.btnBack)
        btnSearch = findViewById(R.id.btnSearch)
        btnNewFolder = findViewById(R.id.btnNewFolder)
        btnOptions = findViewById(R.id.btnOptions)
        etSearch = findViewById(R.id.etSearch)
        layoutPasteBar = findViewById(R.id.layoutPasteBar)
        tvPasteInfo = findViewById(R.id.tvPasteInfo)
        btnCancelPaste = findViewById(R.id.btnCancelPaste)
        btnPasteHere = findViewById(R.id.btnPasteHere)
        gridCategories = findViewById(R.id.gridCategories)
        tabRecent = findViewById(R.id.tabRecent)
        tabStorage = findViewById(R.id.tabStorage)

        checkStoragePermission()
        setupButtons()
        setupCategories()
        loadDirectory(currentDir)
    }

    private fun checkStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                    intent.data = Uri.parse("package:$packageName")
                    startActivity(intent)
                } catch (e: Exception) {
                    val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    startActivity(intent)
                }
            }
        }
    }

    private fun setupButtons() {
        btnBack.setOnClickListener {
            if (isRecentMode) {
                isRecentMode = false
                gridCategories.visibility = View.VISIBLE
                loadDirectory(currentDir)
            } else {
                currentDir.parentFile?.let { parent ->
                    if (parent.canRead()) {
                        loadDirectory(parent)
                    }
                }
            }
        }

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

        btnNewFolder.setOnClickListener { showCreateFolderDialog() }
        btnOptions.setOnClickListener { showOptionsDialog() }

        btnCancelPaste.setOnClickListener {
            clipboardFile = null
            layoutPasteBar.visibility = View.GONE
        }

        btnPasteHere.setOnClickListener {
            val src = clipboardFile ?: return@setOnClickListener
            val dest = File(currentDir, src.name)
            try {
                if (isCutOperation) {
                    if (!src.renameTo(dest)) {
                        copyRecursive(src, dest)
                        src.deleteRecursively()
                    }
                    Toast.makeText(this, "Moved!", Toast.LENGTH_SHORT).show()
                } else {
                    copyRecursive(src, dest)
                    Toast.makeText(this, "Copied!", Toast.LENGTH_SHORT).show()
                }
                clipboardFile = null
                layoutPasteBar.visibility = View.GONE
                loadDirectory(currentDir)
            } catch (e: Exception) {
                Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }

        tabRecent.setOnClickListener {
            isRecentMode = true
            gridCategories.visibility = View.GONE
            tabRecent.setTextColor(Color.parseColor("#4F8EF7"))
            tabStorage.setTextColor(Color.parseColor("#888888"))
            loadRecentFiles()
        }

        tabStorage.setOnClickListener {
            isRecentMode = false
            gridCategories.visibility = View.VISIBLE
            tabStorage.setTextColor(Color.parseColor("#4F8EF7"))
            tabRecent.setTextColor(Color.parseColor("#888888"))
            loadDirectory(Environment.getExternalStorageDirectory())
        }
    }

    private fun setupCategories() {
        findViewById<MaterialCardView>(R.id.catDocs).setOnClickListener {
            loadCategoryFiles(listOf("pdf", "doc", "docx", "txt", "xls", "xlsx", "ppt"), "Docs")
        }
        findViewById<MaterialCardView>(R.id.catImages).setOnClickListener {
            loadCategoryFiles(listOf("jpg", "jpeg", "png", "webp", "gif"), "Images", forceGrid = true)
        }
        findViewById<MaterialCardView>(R.id.catVideos).setOnClickListener {
            loadCategoryFiles(listOf("mp4", "mkv", "avi", "mov", "3gp"), "Videos", forceGrid = true)
        }
        findViewById<MaterialCardView>(R.id.catMusic).setOnClickListener {
            loadCategoryFiles(listOf("mp3", "wav", "m4a", "flac", "ogg"), "Music")
        }
        findViewById<MaterialCardView>(R.id.catArchives).setOnClickListener {
            loadCategoryFiles(listOf("zip", "rar", "7z", "tar", "gz"), "Archives")
        }
        findViewById<MaterialCardView>(R.id.catApks).setOnClickListener {
            loadCategoryFiles(listOf("apk"), "APKs")
        }
        findViewById<MaterialCardView>(R.id.catDownloads).setOnClickListener {
            val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (dl.exists()) loadDirectory(dl)
        }
        findViewById<MaterialCardView>(R.id.catCamera).setOnClickListener {
            val cam = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Camera")
            if (cam.exists()) loadDirectory(cam)
        }
    }

    private fun loadDirectory(dir: File) {
        currentDir = dir
        val rootPath = Environment.getExternalStorageDirectory().absolutePath
        btnBack.visibility = if (dir.absolutePath == rootPath) View.GONE else View.VISIBLE
        gridCategories.visibility = if (dir.absolutePath == rootPath && !isRecentMode) View.VISIBLE else View.GONE
        tvTitle.text = if (dir.absolutePath == rootPath) "Storage" else dir.name
        tvPath.text = dir.absolutePath.replace(rootPath, "Internal storage")

        val list = dir.listFiles()?.toList() ?: emptyList()
        allCurrentFiles = list.filter { showHidden || !it.name.startsWith(".") }
        applySortAndDisplay()
    }

    private fun loadCategoryFiles(extensions: List<String>, title: String, forceGrid: Boolean = false) {
        isRecentMode = true
        gridCategories.visibility = View.GONE
        btnBack.visibility = View.VISIBLE
        tvTitle.text = title
        tvPath.text = "Scanning..."
        if (forceGrid) isGridView = true

        val found = mutableListOf<File>()
        val root = Environment.getExternalStorageDirectory()
        scanFiles(root, extensions, found, 0)
        allCurrentFiles = found
        tvPath.text = "${found.size} items"
        applySortAndDisplay()
    }

    private fun loadRecentFiles() {
        tvTitle.text = "Recent"
        tvPath.text = "Latest files"
        val found = mutableListOf<File>()
        scanRecent(Environment.getExternalStorageDirectory(), found, 0)
        allCurrentFiles = found.sortedByDescending { it.lastModified() }.take(80)
        applySortAndDisplay()
    }

    private fun scanFiles(dir: File, exts: List<String>, out: MutableList<File>, depth: Int) {
        if (depth > 4 || out.size > 300) return
        val files = dir.listFiles() ?: return
        for (f in files) {
            if (!showHidden && f.name.startsWith(".")) continue
            if (f.isDirectory) {
                if (f.name != "Android") scanFiles(f, exts, out, depth + 1)
            } else {
                val ext = f.extension.lowercase(Locale.getDefault())
                if (exts.contains(ext)) out.add(f)
            }
        }
    }

    private fun scanRecent(dir: File, out: MutableList<File>, depth: Int) {
        if (depth > 3 || out.size > 200) return
        val files = dir.listFiles() ?: return
        for (f in files) {
            if (!showHidden && f.name.startsWith(".")) continue
            if (f.isDirectory) {
                if (f.name != "Android") scanRecent(f, out, depth + 1)
            } else {
                out.add(f)
            }
        }
    }

    private fun filterFiles(query: String) {
        displayedFiles = if (query.isBlank()) {
            sortList(allCurrentFiles).toMutableList()
        } else {
            sortList(allCurrentFiles.filter { it.name.contains(query, ignoreCase = true) }).toMutableList()
        }
        updateAdapter()
    }

    private fun sortList(list: List<File>): List<File> {
        val comparator = when (sortMode) {
            1 -> compareByDescending<File> { it.isDirectory }.thenByDescending { it.lastModified() }
            2 -> compareByDescending<File> { it.isDirectory }.thenByDescending { it.length() }
            3 -> compareByDescending<File> { it.isDirectory }.thenBy { it.extension.lowercase() }
            else -> compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() }
        }
        return list.sortedWith(comparator)
    }

    private fun applySortAndDisplay() {
        displayedFiles = sortList(allCurrentFiles).toMutableList()
        updateAdapter()
    }

    private fun updateAdapter() {
        recyclerFiles.layoutManager = if (isGridView) GridLayoutManager(this, 4) else LinearLayoutManager(this)
        recyclerFiles.adapter = FileAdapter(displayedFiles)
    }

    private fun showOptionsDialog() {
        val options = arrayOf(
            if (isGridView) "Switch to List View" else "Switch to Grid View",
            if (showHidden) "Hide Hidden Files" else "Show Hidden Files",
            "Sort by Name",
            "Sort by Date",
            "Sort by Size",
            "Sort by Type"
        )
        AlertDialog.Builder(this)
            .setTitle("View & Sort")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> { isGridView = !isGridView; updateAdapter() }
                    1 -> { showHidden = !showHidden; loadDirectory(currentDir) }
                    2 -> { sortMode = 0; applySortAndDisplay() }
                    3 -> { sortMode = 1; applySortAndDisplay() }
                    4 -> { sortMode = 2; applySortAndDisplay() }
                    5 -> { sortMode = 3; applySortAndDisplay() }
                }
            }.show()
    }

    private fun showCreateFolderDialog() {
        val input = EditText(this)
        input.hint = "Folder name"
        AlertDialog.Builder(this)
            .setTitle("New Folder")
            .setView(input)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    val newDir = File(currentDir, name)
                    if (newDir.mkdir()) loadDirectory(currentDir)
                    else Toast.makeText(this, "Could not create folder", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showFileActions(file: File) {
        val actions = mutableListOf("Copy", "Cut / Move", "Rename", "Delete", "Share")
        if (file.isDirectory) {
            actions.add("Set Folder Color")
            actions.add("ZIP Folder")
        } else {
            if (isImage(file)) actions.add("Edit Image (Rotate/Resize/Crop)")
            if (file.extension.equals("zip", true)) actions.add("Unzip Here")
            else actions.add("Compress to ZIP")
        }
        actions.add(if (file.name.startsWith(".")) "Unhide File" else "Hide File")

        AlertDialog.Builder(this)
            .setTitle(file.name)
            .setItems(actions.toTypedArray()) { _, which ->
                when (actions[which]) {
                    "Copy" -> {
                        clipboardFile = file
                        isCutOperation = false
                        tvPasteInfo.text = "Copy: ${file.name}"
                        layoutPasteBar.visibility = View.VISIBLE
                    }
                    "Cut / Move" -> {
                        clipboardFile = file
                        isCutOperation = true
                        tvPasteInfo.text = "Move: ${file.name}"
                        layoutPasteBar.visibility = View.VISIBLE
                    }
                    "Rename" -> showRenameDialog(file)
                    "Delete" -> {
                        AlertDialog.Builder(this)
                            .setTitle("Delete?")
                            .setMessage("Delete ${file.name} permanently?")
                            .setPositiveButton("Delete") { _, _ ->
                                file.deleteRecursively()
                                loadDirectory(currentDir)
                            }
                            .setNegativeButton("Cancel", null).show()
                    }
                    "Share" -> shareFile(file)
                    "Set Folder Color" -> showFolderColorPicker(file)
                    "Hide File" -> {
                        val hidden = File(file.parentFile, ".${file.name}")
                        if (file.renameTo(hidden)) loadDirectory(currentDir)
                    }
                    "Unhide File" -> {
                        val visible = File(file.parentFile, file.name.removePrefix("."))
                        if (file.renameTo(visible)) loadDirectory(currentDir)
                    }
                    "Edit Image (Rotate/Resize/Crop)" -> showImageEditorDialog(file)
                    "ZIP Folder", "Compress to ZIP" -> {
                        val zipFile = File(file.parentFile, "${file.nameWithoutExtension}.zip")
                        zipFileOrFolder(file, zipFile)
                        loadDirectory(currentDir)
                    }
                    "Unzip Here" -> {
                        unzipFile(file, currentDir)
                        loadDirectory(currentDir)
                    }
                }
            }.show()
    }

    private fun showFolderColorPicker(folder: File) {
        val names = arrayOf("Yellow (Default)", "Blue", "Red", "Green", "Purple", "Orange", "Cyan", "Pink")
        val colors = arrayOf("#FACC15", "#3B82F6", "#EF4444", "#22C55E", "#A855F7", "#F97316", "#06B6D4", "#EC4899")
        AlertDialog.Builder(this)
            .setTitle("Choose Folder Color")
            .setItems(names) { _, which ->
                prefs.edit().putString(folder.absolutePath, colors[which]).apply()
                recyclerFiles.adapter?.notifyDataSetChanged()
            }.show()
    }

    private fun showImageEditorDialog(file: File) {
        val options = arrayOf("Rotate 90° Right", "Resize to 50% (Chhota)", "Square Center Crop")
        AlertDialog.Builder(this)
            .setTitle("Edit Image")
            .setItems(options) { _, which ->
                try {
                    val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return@setItems
                    val result: Bitmap = when (which) {
                        0 -> {
                            val m = Matrix().apply { postRotate(90f) }
                            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                        }
                        1 -> Bitmap.createScaledBitmap(bmp, bmp.width / 2, bmp.height / 2, true)
                        else -> {
                            val size = minOf(bmp.width, bmp.height)
                            val x = (bmp.width - size) / 2
                            val y = (bmp.height - size) / 2
                            Bitmap.createBitmap(bmp, x, y, size, size)
                        }
                    }
                    val outFile = File(file.parentFile, "edited_${file.name}")
                    FileOutputStream(outFile).use { fos ->
                        result.compress(Bitmap.CompressFormat.JPEG, 92, fos)
                    }
                    Toast.makeText(this, "Saved: ${outFile.name}", Toast.LENGTH_SHORT).show()
                    loadDirectory(currentDir)
                } catch (e: Exception) {
                    Toast.makeText(this, "Edit failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }.show()
    }

    private fun showVideoPreview(file: File) {
        val videoView = VideoView(this)
        videoView.setVideoURI(Uri.fromFile(file))
        val mc = MediaController(this)
        mc.setAnchorView(videoView)
        videoView.setMediaController(mc)
        videoView.start()
        AlertDialog.Builder(this)
            .setTitle(file.name)
            .setView(videoView)
            .setPositiveButton("Close") { d, _ -> videoView.stopPlayback(); d.dismiss() }
            .setNeutralButton("Open External") { _, _ -> openFileExternal(file) }
            .show()
    }

    private fun showRenameDialog(file: File) {
        val input = EditText(this)
        input.setText(file.name)
        AlertDialog.Builder(this)
            .setTitle("Rename")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty()) {
                    file.renameTo(File(file.parentFile, newName))
                    loadDirectory(currentDir)
                }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun openFileExternal(file: File) {
        try {
            val uri = Uri.fromFile(file)
            val ext = file.extension.lowercase(Locale.getDefault())
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "No app found to open this file", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareFile(file: File) {
        try {
            val uri = Uri.fromFile(file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_STREAM, uri)
            }
            startActivity(Intent.createChooser(intent, "Share"))
        } catch (e: Exception) {
            Toast.makeText(this, "Share failed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun copyRecursive(src: File, dest: File) {
        if (src.isDirectory) {
            dest.mkdirs()
            src.listFiles()?.forEach { child ->
                copyRecursive(child, File(dest, child.name))
            }
        } else {
            src.inputStream().use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }
    }

    private fun zipFileOrFolder(src: File, zipOutFile: File) {
        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipOutFile))).use { zos ->
            zipHelper(src, src.name, zos)
        }
        Toast.makeText(this, "ZIP created: ${zipOutFile.name}", Toast.LENGTH_SHORT).show()
    }

    private fun zipHelper(file: File, entryName: String, zos: ZipOutputStream) {
        if (file.isDirectory) {
            file.listFiles()?.forEach { child ->
                zipHelper(child, "$entryName/${child.name}", zos)
            }
        } else {
            zos.putNextEntry(ZipEntry(entryName))
            FileInputStream(file).use { it.copyTo(zos) }
            zos.closeEntry()
        }
    }

    private fun unzipFile(zipFile: File, targetDir: File) {
        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val outFile = File(targetDir, entry.name)
                if (entry.isDirectory) outFile.mkdirs()
                else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { zis.copyTo(it) }
                }
                entry = zis.nextEntry
            }
        }
        Toast.makeText(this, "Unzipped!", Toast.LENGTH_SHORT).show()
    }

    private fun isImage(f: File) = listOf("jpg", "jpeg", "png", "webp", "gif").contains(f.extension.lowercase())
    private fun isVideo(f: File) = listOf("mp4", "mkv", "avi", "mov", "3gp").contains(f.extension.lowercase())

    private fun formatSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format("%.1f MB", mb)
        return String.format("%.2f GB", mb / 1024.0)
    }

    inner class FileAdapter(private val items: List<File>) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        override fun getItemViewType(position: Int) = if (isGridView) 1 else 0

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == 1) {
                GridVH(inflater.inflate(R.layout.item_grid_image, parent, false))
            } else {
                ListVH(inflater.inflate(R.layout.item_file, parent, false))
            }
        }

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val file = items[position]
            if (holder is GridVH) {
                if (isImage(file) || isVideo(file)) {
                    Glide.with(this@MainActivity).load(file).centerCrop().into(holder.ivThumb)
                } else {
                    holder.ivThumb.setImageResource(
                        if (file.isDirectory) android.R.drawable.ic_menu_agenda else android.R.drawable.ic_menu_info_details
                    )
                    if (file.isDirectory) {
                        val c = prefs.getString(file.absolutePath, "#FACC15") ?: "#FACC15"
                        holder.ivThumb.setColorFilter(Color.parseColor(c))
                    } else {
                        holder.ivThumb.clearColorFilter()
                    }
                }
                holder.itemView.setOnClickListener { onItemClick(file) }
                holder.itemView.setOnLongClickListener { showFileActions(file); true }
            } else if (holder is ListVH) {
                holder.tvName.text = file.name
                val dateStr = SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date(file.lastModified()))
                holder.tvInfo.text = if (file.isDirectory) {
                    "${file.list()?.size ?: 0} items • $dateStr"
                } else {
                    "${formatSize(file.length())} • $dateStr"
                }

                if (file.isDirectory) {
                    holder.ivIcon.setImageResource(android.R.drawable.ic_menu_agenda)
                    val c = prefs.getString(file.absolutePath, "#FACC15") ?: "#FACC15"
                    holder.ivIcon.setColorFilter(Color.parseColor(c))
                    holder.ivIcon.scaleType = ImageView.ScaleType.CENTER_INSIDE
                } else if (isImage(file) || isVideo(file)) {
                    holder.ivIcon.clearColorFilter()
                    holder.ivIcon.scaleType = ImageView.ScaleType.CENTER_CROP
                    holder.ivIcon.setPadding(0, 0, 0, 0)
                    Glide.with(this@MainActivity).load(file).centerCrop().into(holder.ivIcon)
                } else {
                    holder.ivIcon.clearColorFilter()
                    holder.ivIcon.setImageResource(android.R.drawable.ic_menu_save)
                    holder.ivIcon.scaleType = ImageView.ScaleType.CENTER_INSIDE
                }

                holder.itemView.setOnClickListener { onItemClick(file) }
                holder.itemView.setOnLongClickListener { showFileActions(file); true }
                holder.btnMore.setOnClickListener { showFileActions(file) }
            }
        }

        private fun onItemClick(file: File) {
            if (file.isDirectory) loadDirectory(file)
            else if (isVideo(file)) showVideoPreview(file)
            else openFileExternal(file)
        }
    }

    class ListVH(v: View) : RecyclerView.ViewHolder(v) {
        val ivIcon: ImageView = v.findViewById(R.id.ivIcon)
        val tvName: TextView = v.findViewById(R.id.tvName)
        val tvInfo: TextView = v.findViewById(R.id.tvInfo)
        val btnMore: ImageButton = v.findViewById(R.id.btnMore)
    }

    class GridVH(v: View) : RecyclerView.ViewHolder(v) {
        val ivThumb: ImageView = v.findViewById(R.id.ivThumb)
    }
}
