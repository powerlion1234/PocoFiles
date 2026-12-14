package com.pocofiles.app.data.repository

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import com.pocofiles.app.data.local.CustomOrderDao
import com.pocofiles.app.data.local.CustomOrderEntity
import com.pocofiles.app.data.local.PinnedFolderDao
import com.pocofiles.app.data.local.PinnedFolderEntity
import com.pocofiles.app.data.local.TrashDao
import com.pocofiles.app.data.local.TrashEntryEntity
import com.pocofiles.app.data.model.FileCategory
import com.pocofiles.app.data.model.FileItem
import com.pocofiles.app.data.model.SortMode
import com.pocofiles.app.data.model.StorageBreakdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class FileRepository(
    private val context: Context,
    private val customOrderDao: CustomOrderDao,
    private val pinnedFolderDao: PinnedFolderDao,
    private val trashDao: TrashDao
) {
    val rootStoragePath: String
        get() = Environment.getExternalStorageDirectory().absolutePath

    val trashDir: File
        get() = File(Environment.getExternalStorageDirectory(), ".pocofiles_trash").apply {
            if (!exists()) mkdirs()
        }

    fun observePinnedFolders(): Flow<List<PinnedFolderEntity>> =
        pinnedFolderDao.observePinnedFolders()

    fun observeTrashEntries(): Flow<List<TrashEntryEntity>> =
        trashDao.observeTrash()

    suspend fun pinFolder(folderPath: String, displayName: String? = null) =
        withContext(Dispatchers.IO) {
            val f = File(folderPath)
            val name = displayName?.takeIf { it.isNotBlank() } ?: f.name.ifBlank { "Interner Speicher" }
            pinnedFolderDao.pinFolder(
                PinnedFolderEntity(
                    folderPath = f.absolutePath,
                    displayName = name,
                    pinnedAtMs = System.currentTimeMillis()
                )
            )
        }

    suspend fun unpinFolder(folderPath: String) = withContext(Dispatchers.IO) {
        pinnedFolderDao.unpinFolder(folderPath)
    }

    suspend fun listFiles(
        directoryPath: String,
        sortMode: SortMode = SortMode.NAME,
        ascending: Boolean = true,
        showHidden: Boolean = false
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val dir = File(directoryPath)
        if (!dir.exists() || !dir.isDirectory) return@withContext emptyList()

        val rawFiles = dir.listFiles()?.toList().orEmpty()
            .filter { file ->
                if (!showHidden && file.name.startsWith(".")) return@filter false
                if (file.absolutePath == trashDir.absolutePath) return@filter false
                true
            }

        val items = rawFiles.map { it.toFileItem() }

        if (sortMode == SortMode.CUSTOM) {
            val savedOrder = customOrderDao.getOrderForParent(dir.absolutePath)
            val indexMap = savedOrder.associate { it.filePath to it.sortIndex }
            return@withContext items.sortedWith { a, b ->
                val idxA = indexMap[a.path]
                val idxB = indexMap[b.path]
                when {
                    idxA != null && idxB != null -> idxA.compareTo(idxB)
                    idxA != null -> -1
                    idxB != null -> 1
                    a.isDirectory != b.isDirectory -> if (a.isDirectory) -1 else 1
                    else -> a.name.compareTo(b.name, ignoreCase = true)
                }
            }
        }

        val comparator: Comparator<FileItem> = when (sortMode) {
            SortMode.NAME -> compareBy<FileItem> { !it.isDirectory }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }

            SortMode.DATE -> compareBy<FileItem> { !it.isDirectory }
                .thenBy { it.lastModifiedMs }

            SortMode.SIZE -> compareBy<FileItem> { !it.isDirectory }
                .thenBy { if (it.isDirectory) it.childCount.toLong() else it.sizeBytes }

            SortMode.TYPE -> compareBy<FileItem> { !it.isDirectory }
                .thenBy { it.extension }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }

            SortMode.CUSTOM -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        }

        val sorted = items.sortedWith(comparator)
        if (ascending) sorted else sorted.reversed()
    }

    /**
     * Persistiert die neue Reihenfolge nach Drag & Drop in der Room-Datenbank.
     */
    suspend fun saveCustomOrder(parentFolderPath: String, orderedItems: List<FileItem>) =
        withContext(Dispatchers.IO) {
            val normalizedParent = File(parentFolderPath).absolutePath
            val entities = orderedItems.mapIndexed { idx, item ->
                CustomOrderEntity(
                    filePath = item.path,
                    parentFolderPath = normalizedParent,
                    sortIndex = idx
                )
            }
            customOrderDao.clearOrderForParent(normalizedParent)
            customOrderDao.upsertAll(entities)
        }

    /**
     * Liefert kürzlich geänderte Dateien (z.B. für den visuellen „Zuletzt“-Tab).
     */
    suspend fun getRecentFiles(
        limit: Int = 80,
        includeHidden: Boolean = false
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val result = mutableListOf<FileItem>()
        val roots = listOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
        ).filter { it != null && it.exists() && it.isDirectory }

        fun scan(dir: File, depth: Int) {
            if (depth > 4) return
            val children = dir.listFiles() ?: return
            for (child in children) {
                if (!includeHidden && child.name.startsWith(".")) continue
                if (child.isDirectory) {
                    scan(child, depth + 1)
                } else {
                    result.add(child.toFileItem())
                }
            }
        }

        roots.forEach { scan(it, 0) }
        result.sortedByDescending { it.lastModifiedMs }.take(limit)
    }

    /**
     * Berechnet Gesamtspeicher, freien Speicher sowie Kategoriegrößen über MediaStore + Filesystem.
     */
    suspend fun getStorageBreakdown(): StorageBreakdown = withContext(Dispatchers.IO) {
        val stat = StatFs(Environment.getExternalStorageDirectory().absolutePath)
        val totalBytes = stat.blockCountLong * stat.blockSizeLong
        val freeBytes = stat.availableBlocksLong * stat.blockSizeLong
        val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)

        val photosBytes = queryMediaStoreSize(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        val videosBytes = queryMediaStoreSize(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        val audioBytes = queryMediaStoreSize(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)

        var docsBytes = 0L
        var apksBytes = 0L
        var archivesBytes = 0L

        val docExts = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "rtf")
        val archiveExts = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")

        fun walkExtSizes(dir: File, depth: Int) {
            if (depth > 5) return
            val children = dir.listFiles() ?: return
            for (c in children) {
                if (c.name.startsWith(".") && c.absolutePath != trashDir.absolutePath) continue
                if (c.isDirectory) {
                    walkExtSizes(c, depth + 1)
                } else {
                    val len = c.length()
                    when (c.extension.lowercase(Locale.ROOT)) {
                        "apk" -> apksBytes += len
                        in archiveExts -> archivesBytes += len
                        in docExts -> docsBytes += len
                    }
                }
            }
        }

        walkExtSizes(Environment.getExternalStorageDirectory(), 0)

        val knownCategorized = photosBytes + videosBytes + audioBytes + docsBytes + apksBytes + archivesBytes
        val otherBytes = (usedBytes - knownCategorized).coerceAtLeast(0L)

        StorageBreakdown(
            totalBytes = totalBytes,
            freeBytes = freeBytes,
            usedBytes = usedBytes,
            photosBytes = photosBytes,
            videosBytes = videosBytes,
            audioBytes = audioBytes,
            docsBytes = docsBytes,
            apksBytes = apksBytes,
            archivesBytes = archivesBytes,
            otherBytes = otherBytes
        )
    }

    private fun queryMediaStoreSize(uri: android.net.Uri): Long {
        var sum = 0L
        val projection = arrayOf(MediaStore.MediaColumns.SIZE)
        runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                if (sizeIdx >= 0) {
                    while (cursor.moveToNext()) {
                        sum += cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                }
            }
        }
        return sum
    }

    suspend fun createFolder(parentPath: String, name: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val target = File(parentPath, name.trim())
                require(name.isNotBlank()) { "Ordnername darf nicht leer sein" }
                require(!target.exists()) { "Element existiert bereits" }
                if (!target.mkdirs()) error("Ordner konnte nicht erstellt werden")
                target
            }
        }

    suspend fun createFile(parentPath: String, name: String, initialContent: String = ""): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val target = File(parentPath, name.trim())
                require(name.isNotBlank()) { "Dateiname darf nicht leer sein" }
                require(!target.exists()) { "Datei existiert bereits" }
                target.writeText(initialContent, Charsets.UTF_8)
                target
            }
        }

    suspend fun renameItem(sourcePath: String, newName: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val source = File(sourcePath)
                val trimmed = newName.trim()
                require(trimmed.isNotBlank()) { "Name darf nicht leer sein" }
                val dest = File(source.parentFile, trimmed)
                require(!dest.exists()) { "Zielname existiert bereits" }
                if (!source.renameTo(dest)) error("Umbenennen fehlgeschlagen")
                customOrderDao.deleteByPath(source.absolutePath)
                dest
            }
        }

    suspend fun copyItems(sourcePaths: List<String>, destinationDirPath: String): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val destDir = File(destinationDirPath)
                if (!destDir.exists()) destDir.mkdirs()
                var count = 0
                for (path in sourcePaths) {
                    val src = File(path)
                    if (!src.exists()) continue
                    val target = uniqueDestinationFile(destDir, src.name)
                    copyRecursivelyInternal(src, target)
                    count++
                }
                count
            }
        }

    suspend fun moveItems(sourcePaths: List<String>, destinationDirPath: String): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val destDir = File(destinationDirPath)
                if (!destDir.exists()) destDir.mkdirs()
                var count = 0
                for (path in sourcePaths) {
                    val src = File(path)
                    if (!src.exists()) continue
                    if (src.parentFile?.absolutePath == destDir.absolutePath) continue
                    val target = uniqueDestinationFile(destDir, src.name)
                    if (!src.renameTo(target)) {
                        copyRecursivelyInternal(src, target)
                        src.deleteRecursively()
                    }
                    customOrderDao.deleteByPath(src.absolutePath)
                    count++
                }
                count
            }
        }

    suspend fun deleteItems(
        paths: List<String>,
        useTrash: Boolean
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var count = 0
            for (path in paths) {
                val file = File(path)
                if (!file.exists()) continue
                if (useTrash && file.absolutePath != trashDir.absolutePath) {
                    val trashTarget = File(trashDir, "${System.currentTimeMillis()}_${file.name}")
                    val moved = file.renameTo(trashTarget) || run {
                        copyRecursivelyInternal(file, trashTarget)
                        file.deleteRecursively()
                    }
                    if (moved) {
                        trashDao.insertTrash(
                            TrashEntryEntity(
                                trashFilePath = trashTarget.absolutePath,
                                originalPath = file.absolutePath,
                                fileName = file.name,
                                deletedAtMs = System.currentTimeMillis(),
                                sizeBytes = calculateSizeRecursive(trashTarget)
                            )
                        )
                        count++
                    }
                } else {
                    if (file.deleteRecursively()) {
                        customOrderDao.deleteByPath(file.absolutePath)
                        count++
                    }
                }
            }
            count
        }
    }

    suspend fun restoreFromTrash(entry: TrashEntryEntity): Result<Boolean> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trashFile = File(entry.trashFilePath)
                if (!trashFile.exists()) {
                    trashDao.removeTrashEntry(entry.trashFilePath)
                    return@runCatching false
                }
                val origFile = File(entry.originalPath)
                origFile.parentFile?.mkdirs()
                val dest = if (origFile.exists()) {
                    uniqueDestinationFile(origFile.parentFile ?: File(rootStoragePath), origFile.name)
                } else {
                    origFile
                }
                val ok = trashFile.renameTo(dest) || run {
                    copyRecursivelyInternal(trashFile, dest)
                    trashFile.deleteRecursively()
                }
                if (ok) {
                    trashDao.removeTrashEntry(entry.trashFilePath)
                }
                ok
            }
        }

    suspend fun emptyTrash(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            trashDir.listFiles()?.forEach { it.deleteRecursively() }
            trashDao.clearAll()
        }
    }

    suspend fun zipItems(sourcePaths: List<String>, outputZipFile: File): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                outputZipFile.parentFile?.mkdirs()
                ZipOutputStream(BufferedOutputStream(FileOutputStream(outputZipFile))).use { zos ->
                    for (path in sourcePaths) {
                        val root = File(path)
                        if (!root.exists()) continue
                        addToZip(zos, root, root.name)
                    }
                }
                outputZipFile
            }
        }

    private fun addToZip(zos: ZipOutputStream, file: File, entryName: String) {
        if (file.isDirectory) {
            val cleanDirName = if (entryName.endsWith("/")) entryName else "$entryName/"
            zos.putNextEntry(ZipEntry(cleanDirName))
            zos.closeEntry()
            file.listFiles()?.forEach { child ->
                addToZip(zos, child, "$cleanDirName${child.name}")
            }
        } else {
            zos.putNextEntry(ZipEntry(entryName))
            BufferedInputStream(FileInputStream(file)).use { bis ->
                bis.copyTo(zos)
            }
            zos.closeEntry()
        }
    }

    suspend fun extractZip(zipFilePath: String, destinationDirPath: String? = null): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val zipFile = File(zipFilePath)
                require(zipFile.exists() && zipFile.isFile) { "ZIP-Datei nicht gefunden" }
                val baseDir = destinationDirPath?.let { File(it) }
                    ?: File(zipFile.parentFile, zipFile.nameWithoutExtension)
                val targetDir = uniqueDestinationDir(baseDir)
                targetDir.mkdirs()

                val canonicalTarget = targetDir.canonicalPath
                ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                    var entry: ZipEntry? = zis.nextEntry
                    while (entry != null) {
                        val outFile = File(targetDir, entry.name)
                        // Zip-Slip-Schutz
                        if (!outFile.canonicalPath.startsWith(canonicalTarget + File.separator) &&
                            outFile.canonicalPath != canonicalTarget
                        ) {
                            throw SecurityException("Unsicherer ZIP-Pfad blockiert: ${entry.name}")
                        }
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
                targetDir
            }
        }

    suspend fun computeHashes(filePath: String): Pair<String, String> = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.exists() || file.isDirectory) return@withContext "" to ""
        val md5 = MessageDigest.getInstance("MD5")
        val sha256 = MessageDigest.getInstance("SHA-256")
        BufferedInputStream(FileInputStream(file)).use { bis ->
            val buf = ByteArray(8192)
            var read = bis.read(buf)
            while (read != -1) {
                md5.update(buf, 0, read)
                sha256.update(buf, 0, read)
                read = bis.read(buf)
            }
        }
        md5.digest().toHex() to sha256.digest().toHex()
    }

    fun calculateSizeRecursive(file: File): Long {
        if (!file.exists()) return 0L
        if (!file.isDirectory) return file.length()
        var total = 0L
        file.listFiles()?.forEach { child ->
            total += calculateSizeRecursive(child)
        }
        return total
    }

    private fun copyRecursivelyInternal(src: File, dst: File) {
        if (src.isDirectory) {
            if (!dst.exists()) dst.mkdirs()
            src.listFiles()?.forEach { child ->
                copyRecursivelyInternal(child, File(dst, child.name))
            }
        } else {
            dst.parentFile?.mkdirs()
            FileInputStream(src).use { input ->
                FileOutputStream(dst).use { output ->
                    input.copyTo(output)
                }
            }
        }
    }

    private fun uniqueDestinationFile(parent: File, baseName: String): File {
        var candidate = File(parent, baseName)
        if (!candidate.exists()) return candidate
        val dotIdx = baseName.lastIndexOf('.')
        val namePart = if (dotIdx > 0) baseName.substring(0, dotIdx) else baseName
        val extPart = if (dotIdx > 0) baseName.substring(dotIdx) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(parent, "${namePart}_($counter)$extPart")
            counter++
        }
        return candidate
    }

    private fun uniqueDestinationDir(baseDir: File): File {
        if (!baseDir.exists()) return baseDir
        var counter = 1
        var candidate = File(baseDir.parentFile, "${baseDir.name}_($counter)")
        while (candidate.exists()) {
            counter++
            candidate = File(baseDir.parentFile, "${baseDir.name}_($counter)")
        }
        return candidate
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    fun File.toFileItem(): FileItem {
        val ext = if (isDirectory) "" else extension.lowercase(Locale.ROOT)
        val cat = if (isDirectory) FileCategory.OTHER else categorizeExtension(ext)
        val count = if (isDirectory) (listFiles()?.size ?: 0) else 0
        return FileItem(
            path = absolutePath,
            name = name,
            isDirectory = isDirectory,
            sizeBytes = if (isDirectory) 0L else length(),
            lastModifiedMs = lastModified(),
            extension = ext,
            category = cat,
            isHidden = name.startsWith("."),
            childCount = count
        )
    }

    companion object {
        private val imageExts = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp", "dng")
        private val videoExts = setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "m4v")
        private val audioExts = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus")
        private val docExts = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "json", "xml", "kt", "py", "sh")
        private val archiveExts = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")

        fun categorizeExtension(ext: String): FileCategory = when (ext.lowercase(Locale.ROOT)) {
            in imageExts -> FileCategory.IMAGES
            in videoExts -> FileCategory.VIDEOS
            in audioExts -> FileCategory.AUDIO
            in docExts -> FileCategory.DOCUMENTS
            "apk", "xapk", "apks" -> FileCategory.APKS
            in archiveExts -> FileCategory.ARCHIVES
            else -> FileCategory.OTHER
        }
    }
}
