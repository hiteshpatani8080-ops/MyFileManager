package com.myfilemanager.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var recyclerFiles: RecyclerView
    private lateinit var tvTitle: TextView
    private lateinit var tvPath: TextView
    private lateinit var btnBack: ImageButton
    private lateinit var btnNewFolder: ImageButton
    private lateinit var gridCategories: View

    private var currentDir: File = Environment.getExternalStorageDirectory()
    private val fileList = mutableListOf<File>()
    private lateinit var adapter: FileAdapter
    private var showingCategory = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        recyclerFiles = findViewById(R.id.recyclerFiles)
        tvTitle = findViewById(R.id.tvTitle)
        tvPath = findViewById(R.id.tvPath)
        btnBack = findViewById(R.id.btnBack)
        btnNewFolder = findViewById(R.id.btnNewFolder)
        gridCategories = findViewById(R.id.gridCategories)

        adapter = FileAdapter(fileList, onClick = { file ->
            if (file.isDirectory) {
                showingCategory = false
                loadDirectory(file)
            } else {
                showFileOptions(file)
            }
        }, onLongClick = { file ->
            showFileOptions(file)
        })

        recyclerFiles.layoutManager = LinearLayoutManager(this)
        recyclerFiles.adapter = adapter

        btnBack.setOnClickListener {
            navigateBack()
        }

        btnNewFolder.setOnClickListener {
            showCreateFolderDialog()
        }

        setupCategories()
        setupTabs()

        if (hasStoragePermission()) {
            loadDirectory(currentDir)
        } else {
            requestStoragePermission()
        }
    }

    override fun onResume() {
        super.onResume()
        if (hasStoragePermission() && !showingCategory) {
            loadDirectory(currentDir)
        }
    }

    private fun hasStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
            } catch (e: Exception) {
                val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                startActivity(intent)
            }
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ),
                100
            )
        }
    }

    private fun setupCategories() {
        val root = Environment.getExternalStorageDirectory()
        findViewById<View>(R.id.catDocs).setOnClickListener {
            showFilteredFiles("Docs", listOf("pdf", "doc", "docx", "txt", "xls", "xlsx", "ppt", "pptx"))
        }
        findViewById<View>(R.id.catImages).setOnClickListener {
            showFilteredFiles("Images", listOf("jpg", "jpeg", "png", "webp", "gif"))
        }
        findViewById<View>(R.id.catVideos).setOnClickListener {
            showFilteredFiles("Videos", listOf("mp4", "mkv", "avi", "mov", "3gp"))
        }
        findViewById<View>(R.id.catMusic).setOnClickListener {
            showFilteredFiles("Music", listOf("mp3", "wav", "m4a", "flac", "ogg"))
        }
        findViewById<View>(R.id.catArchives).setOnClickListener {
            showFilteredFiles("Archives (ZIP)", listOf("zip", "rar", "7z", "tar", "gz"))
        }
        findViewById<View>(R.id.catApks).setOnClickListener {
            showFilteredFiles("APKs", listOf("apk"))
        }
        findViewById<View>(R.id.catDownloads).setOnClickListener {
            val dl = File(root, "Download")
            if (dl.exists()) loadDirectory(dl) else Toast.makeText(this, "Download folder not found", Toast.LENGTH_SHORT).show()
        }
        findViewById<View>(R.id.catCamera).setOnClickListener {
            val cam = File(root, "DCIM/Camera")
            if (cam.exists()) loadDirectory(cam) else Toast.makeText(this, "Camera folder not found", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupTabs() {
        val tabRecent = findViewById<TextView>(R.id.tabRecent)
        val tabStorage = findViewById<TextView>(R.id.tabStorage)

        tabRecent.setOnClickListener {
            tabRecent.setTextColor(0xFFFFFFFF.toInt())
            tabStorage.setTextColor(0xFF888888.toInt())
            showRecentFiles()
        }
        tabStorage.setOnClickListener {
            tabStorage.setTextColor(0xFFFFFFFF.toInt())
            tabRecent.setTextColor(0xFF888888.toInt())
            showingCategory = false
            loadDirectory(Environment.getExternalStorageDirectory())
        }
    }

    private fun loadDirectory(dir: File) {
        currentDir = dir
        val root = Environment.getExternalStorageDirectory()
        val isRoot = dir.absolutePath == root.absolutePath

        gridCategories.visibility = if (isRoot) View.VISIBLE else View.GONE
        btnBack.visibility = if (isRoot) View.GONE else View.VISIBLE
        tvTitle.text = if (isRoot) "Storage" else dir.name
        tvPath.text = if (isRoot) "Internal storage" else dir.absolutePath.replace(root.absolutePath, "Internal storage")

        val items = dir.listFiles()?.toList().orEmpty()
            .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })

        fileList.clear()
        fileList.addAll(items)
        adapter.notifyDataSetChanged()
    }

    private fun showFilteredFiles(title: String, extensions: List<String>) {
        if (!hasStoragePermission()) {
            requestStoragePermission()
            return
        }
        showingCategory = true
        gridCategories.visibility = View.GONE
        btnBack.visibility = View.VISIBLE
        tvTitle.text = title
        tvPath.text = "Scanning storage..."

        Thread {
            val results = mutableListOf<File>()
            scanFiles(Environment.getExternalStorageDirectory(), extensions.toSet(), results, 0)
            results.sortByDescending { it.lastModified() }
            runOnUiThread {
                tvPath.text = "${results.size} items found"
                fileList.clear()
                fileList.addAll(results.take(300))
                adapter.notifyDataSetChanged()
            }
        }.start()
    }

    private fun showRecentFiles() {
        if (!hasStoragePermission()) {
            requestStoragePermission()
            return
        }
        showingCategory = true
        gridCategories.visibility = View.GONE
        btnBack.visibility = View.VISIBLE
        tvTitle.text = "Recent"
        tvPath.text = "Loading recent files..."

        Thread {
            val results = mutableListOf<File>()
            scanAllFiles(Environment.getExternalStorageDirectory(), results, 0)
            results.sortByDescending { it.lastModified() }
            runOnUiThread {
                tvPath.text = "Latest ${results.take(100).size} files"
                fileList.clear()
                fileList.addAll(results.take(100))
                adapter.notifyDataSetChanged()
            }
        }.start()
    }

    private fun scanFiles(dir: File, exts: Set<String>, out: MutableList<File>, depth: Int) {
        if (depth > 5 || dir.name.startsWith(".") || dir.name == "Android") return
        val list = dir.listFiles() ?: return
        for (f in list) {
            if (f.isDirectory) {
                scanFiles(f, exts, out, depth + 1)
            } else if (exts.contains(f.extension.lowercase())) {
                out.add(f)
            }
        }
    }

    private fun scanAllFiles(dir: File, out: MutableList<File>, depth: Int) {
        if (depth > 4 || dir.name.startsWith(".") || dir.name == "Android") return
        val list = dir.listFiles() ?: return
        for (f in list) {
            if (f.isDirectory) {
                scanAllFiles(f, out, depth + 1)
            } else {
                out.add(f)
            }
        }
    }

    private fun navigateBack() {
        val root = Environment.getExternalStorageDirectory()
        if (showingCategory) {
            showingCategory = false
            loadDirectory(currentDir)
        } else if (currentDir.absolutePath != root.absolutePath && currentDir.parentFile != null) {
            loadDirectory(currentDir.parentFile!!)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val root = Environment.getExternalStorageDirectory()
        if (showingCategory || currentDir.absolutePath != root.absolutePath) {
            navigateBack()
        } else {
            super.onBackPressed()
        }
    }

    private fun showCreateFolderDialog() {
        val input = EditText(this).apply { hint = "Folder name" }
        AlertDialog.Builder(this)
            .setTitle("New Folder")
            .setView(input)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    val newDir = File(currentDir, name)
                    if (newDir.mkdirs()) {
                        loadDirectory(currentDir)
                        Toast.makeText(this, "Folder created", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "Failed to create folder", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showFileOptions(file: File) {
        val options = mutableListOf<String>()
        if (!file.isDirectory && file.extension.lowercase() == "zip") {
            options.add("Unzip Here")
        }
        options.add("Compress to ZIP")
        options.add("Rename")
        options.add("Delete")

        AlertDialog.Builder(this)
            .setTitle(file.name)
            .setItems(options.toTypedArray()) { _, which ->
                when (options[which]) {
                    "Unzip Here" -> unzipFile(file, file.parentFile ?: currentDir)
                    "Compress to ZIP" -> zipFile(file)
                    "Rename" -> showRenameDialog(file)
                    "Delete" -> confirmDelete(file)
                }
            }
            .show()
    }

    private fun showRenameDialog(file: File) {
        val input = EditText(this).apply { setText(file.name) }
        AlertDialog.Builder(this)
            .setTitle("Rename")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty()) {
                    val target = File(file.parentFile, newName)
                    if (file.renameTo(target)) {
                        loadDirectory(currentDir)
                        Toast.makeText(this, "Renamed", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmDelete(file: File) {
        AlertDialog.Builder(this)
            .setTitle("Delete ${file.name}?")
            .setPositiveButton("Delete") { _, _ ->
                val ok = if (file.isDirectory) file.deleteRecursively() else file.delete()
                if (ok) {
                    Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show()
                    loadDirectory(currentDir)
                } else {
                    Toast.makeText(this, "Delete failed", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun zipFile(source: File) {
        val parent = source.parentFile ?: currentDir
        val outZip = File(parent, "${source.nameWithoutExtension}.zip")
        Toast.makeText(this, "Compressing...", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                ZipOutputStream(BufferedOutputStream(FileOutputStream(outZip))).use { zos ->
                    addFileToZip(source, source.name, zos)
                }
                runOnUiThread {
                    Toast.makeText(this, "Created ${outZip.name}", Toast.LENGTH_SHORT).show()
                    loadDirectory(currentDir)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "ZIP error: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun addFileToZip(file: File, entryName: String, zos: ZipOutputStream) {
        if (file.isDirectory) {
            val children = file.listFiles() ?: return
            for (child in children) {
                addFileToZip(child, "$entryName/${child.name}", zos)
            }
        } else {
            val entry = ZipEntry(entryName)
            zos.putNextEntry(entry)
            BufferedInputStream(FileInputStream(file)).use { bis ->
                bis.copyTo(zos)
            }
            zos.closeEntry()
        }
    }

    private fun unzipFile(zip: File, destParent: File) {
        val targetDir = File(destParent, zip.nameWithoutExtension)
        targetDir.mkdirs()
        Toast.makeText(this, "Extracting...", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                ZipInputStream(BufferedInputStream(FileInputStream(zip))).use { zis ->
                    var entry: ZipEntry? = zis.nextEntry
                    while (entry != null) {
                        val outFile = File(targetDir, entry.name)
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
                                zis.copyTo(bos)
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
                runOnUiThread {
                    Toast.makeText(this, "Extracted to ${targetDir.name}", Toast.LENGTH_SHORT).show()
                    loadDirectory(currentDir)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Unzip error: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }
}

class FileAdapter(
    private val items: List<File>,
    private val onClick: (File) -> Unit,
    private val onLongClick: (File) -> Unit
) : RecyclerView.Adapter<FileAdapter.VH>() {

    private val dateFmt = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val tvIcon: TextView = view.findViewById(R.id.tvIcon)
        val tvName: TextView = view.findViewById(R.id.tvName)
        val tvDetails: TextView = view.findViewById(R.id.tvDetails)
        val tvArrow: TextView = view.findViewById(R.id.tvArrow)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_file, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val file = items[position]
        holder.tvName.text = file.name
        val dateStr = dateFmt.format(Date(file.lastModified()))

        if (file.isDirectory) {
            val count = file.listFiles()?.size ?: 0
            holder.tvIcon.text = "📁"
            holder.tvDetails.text = "$dateStr | $count items"
            holder.tvArrow.visibility = View.VISIBLE
        } else {
            holder.tvIcon.text = when (file.extension.lowercase()) {
                "zip", "rar", "7z" -> "🗜️"
                "jpg", "jpeg", "png", "webp" -> "🖼️"
                "mp4", "mkv", "avi" -> "🎬"
                "mp3", "wav", "m4a" -> "🎵"
                "apk" -> "🤖"
                "pdf", "doc", "docx", "txt" -> "📄"
                else -> "📎"
            }
            holder.tvDetails.text = "$dateStr | ${formatSize(file.length())}"
            holder.tvArrow.visibility = View.GONE
        }

        holder.itemView.setOnClickListener { onClick(file) }
        holder.itemView.setOnLongClickListener {
            onLongClick(file)
            true
        }
    }

    override fun getItemCount(): Int = items.size

    private fun formatSize(bytes: Long): String {
        return when {
            bytes >= 1_073_741_824 -> String.format("%.1f GB", bytes / 1_073_741_824.0)
            bytes >= 1_048_576 -> String.format("%.1f MB", bytes / 1_048_576.0)
            bytes >= 1024 -> String.format("%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}
