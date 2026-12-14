package com.pocofiles.app.data.tools

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.wifi.WifiManager
import com.pocofiles.app.data.model.FileItem
import com.pocofiles.app.data.repository.FileRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.io.PrintWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLConnection
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale

data class FolderSizeEntry(
    val folderPath: String,
    val folderName: String,
    val sizeBytes: Long,
    val itemCount: Int
)

data class DuplicateGroup(
    val sha256: String,
    val fileSizeBytes: Long,
    val files: List<FileItem>
)

data class ApkInspectionInfo(
    val apkPath: String,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val fileSizeBytes: Long,
    val icon: Drawable?
)

class PowerToolsEngine(
    private val context: Context,
    private val repository: FileRepository
) {
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var isServerRunning: Boolean = false

    suspend fun analyzeFolderSizes(directoryPath: String): List<FolderSizeEntry> =
        withContext(Dispatchers.IO) {
            val dir = File(directoryPath)
            if (!dir.exists() || !dir.isDirectory) return@withContext emptyList()

            dir.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.map { sub ->
                    val totalSize = repository.calculateSizeRecursive(sub)
                    val count = sub.walkTopDown().filter { it.isFile }.count()
                    FolderSizeEntry(
                        folderPath = sub.absolutePath,
                        folderName = sub.name,
                        sizeBytes = totalSize,
                        itemCount = count
                    )
                }
                ?.sortedByDescending { it.sizeBytes }
                .orEmpty()
        }

    suspend fun findDuplicates(rootPath: String, maxDepth: Int = 5): List<DuplicateGroup> =
        withContext(Dispatchers.IO) {
            val root = File(rootPath)
            if (!root.exists() || !root.isDirectory) return@withContext emptyList()

            val allFiles = mutableListOf<File>()
            fun walk(dir: File, depth: Int) {
                if (depth > maxDepth) return
                dir.listFiles()?.forEach { f ->
                    if (f.name.startsWith(".")) return@forEach
                    if (f.isDirectory) walk(f, depth + 1)
                    else if (f.isFile && f.length() > 0L) allFiles.add(f)
                }
            }
            walk(root, 0)

            val bySize = allFiles.groupBy { it.length() }.filter { it.value.size > 1 }
            val resultGroups = mutableListOf<DuplicateGroup>()

            for ((size, sameSizeFiles) in bySize) {
                val byHash = sameSizeFiles.groupBy { file ->
                    sha256Of(file)
                }.filter { it.value.size > 1 }

                for ((hash, dupes) in byHash) {
                    resultGroups.add(
                        DuplicateGroup(
                            sha256 = hash,
                            fileSizeBytes = size,
                            files = dupes.map { it.toFileItem() }.sortedBy { it.path }
                        )
                    )
                }
            }

            resultGroups.sortedByDescending { it.fileSizeBytes * (it.files.size - 1) }
        }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).buffered().use { input ->
            val buf = ByteArray(8192)
            var read = input.read(buf)
            while (read != -1) {
                digest.update(buf, 0, read)
                read = input.read(buf)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun inspectApk(apkPath: String): ApkInspectionInfo? = withContext(Dispatchers.IO) {
        val file = File(apkPath)
        if (!file.exists() || !file.isFile) return@withContext null
        val pm = context.packageManager
        val pkgInfo = pm.getPackageArchiveInfo(
            apkPath,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_ACTIVITIES
        ) ?: return@withContext null

        val appInfo = pkgInfo.applicationInfo
        appInfo?.sourceDir = apkPath
        appInfo?.publicSourceDir = apkPath

        val appName = appInfo?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() }
            ?: file.nameWithoutExtension
        val icon = appInfo?.loadIcon(pm)
        val versionCode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }

        ApkInspectionInfo(
            apkPath = apkPath,
            appName = appName,
            packageName = pkgInfo.packageName,
            versionName = pkgInfo.versionName ?: "1.0",
            versionCode = versionCode,
            fileSizeBytes = file.length(),
            icon = icon
        )
    }

    suspend fun backupApk(apkPath: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(apkPath)
            require(src.exists()) { "APK nicht gefunden" }
            val backupDir = File(repository.rootStoragePath, "Download/PocoFiles_APK_Backups")
            if (!backupDir.exists()) backupDir.mkdirs()
            val target = File(backupDir, src.name)
            src.copyTo(target, overwrite = true)
            target
        }
    }

    fun getLocalWifiIpAddress(): String? {
        return runCatching {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val ipInt = wifiManager.connectionInfo?.ipAddress ?: 0
            if (ipInt == 0) null else {
                val bytes = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(ipInt).array()
                InetAddress.getByAddress(bytes).hostAddress
            }
        }.getOrNull()
    }

    fun startHttpServer(serveDirectoryPath: String, port: Int = 8080): String {
        stopHttpServer()
        val rootDir = File(serveDirectoryPath)
        val socket = ServerSocket(port)
        serverSocket = socket
        isServerRunning = true

        Thread {
            while (isServerRunning && !socket.isClosed) {
                runCatching {
                    val client = socket.accept()
                    handleHttpClient(client, rootDir)
                }
            }
        }.apply {
            isDaemon = true
            start()
        }

        val ip = getLocalWifiIpAddress() ?: "127.0.0.1"
        return "http://$ip:$port"
    }

    fun stopHttpServer() {
        isServerRunning = false
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun handleHttpClient(socket: Socket, rootDir: File) {
        socket.use { sock ->
            val input = sock.getInputStream().bufferedReader()
            val requestLine = input.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val rawPath = URLDecoder.decode(parts[1].substringBefore("?"), "UTF-8")
            val relPath = rawPath.trimStart('/')
            val target = if (relPath.isEmpty()) rootDir else File(rootDir, relPath)

            if (!target.canonicalPath.startsWith(rootDir.canonicalPath)) {
                sendTextResponse(sock.getOutputStream(), 403, "Forbidden", "403 Forbidden")
                return
            }

            if (!target.exists()) {
                sendTextResponse(sock.getOutputStream(), 404, "Not Found", "404 Not Found")
                return
            }

            if (target.isDirectory) {
                val entries = target.listFiles()?.sortedWith(
                    compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) }
                ).orEmpty()

                val rowsHtml = buildString {
                    if (target.canonicalPath != rootDir.canonicalPath) {
                        val parentRel = target.parentFile
                            ?.relativeTo(rootDir)
                            ?.invariantSeparatorsPath
                            ?.let { if (it == ".") "" else "/$it" } ?: ""
                        append("<li><a href=\"$parentRel/\">.. (Uebergeordneter Ordner)</a></li>")
                    }
                    for (entry in entries) {
                        val entryRel = entry.relativeTo(rootDir).invariantSeparatorsPath
                        val suffix = if (entry.isDirectory) "/" else ""
                        val sizeText = if (entry.isDirectory) "Ordner" else "${entry.length() / 1024} KB"
                        append("<li><a href=\"/$entryRel$suffix\">${entry.name}$suffix</a> — $sizeText</li>")
                    }
                }

                val html = buildString {
                    appendLine("<!DOCTYPE html>")
                    appendLine("<html lang=\"de\"><head><meta charset=\"utf-8\"><title>PocoFiles WLAN-Server</title>")
                    appendLine("<style>body{font-family:sans-serif;background:#111;color:#eee;padding:20px}a{color:#3b82f6;text-decoration:none}li{margin:8px 0}</style>")
                    appendLine("</head><body><h2>PocoFiles WLAN-Freigabe: ${target.name.ifBlank { "/" }}</h2><ul>$rowsHtml</ul></body></html>")
                }
                sendTextResponse(sock.getOutputStream(), 200, "OK", html, "text/html; charset=utf-8")
            } else {
                val mime = URLConnection.guessContentTypeFromName(target.name) ?: "application/octet-stream"
                val out = sock.getOutputStream()
                val writer = PrintWriter(out, false)
                writer.print("HTTP/1.1 200 OK\r\n")
                writer.print("Content-Type: $mime\r\n")
                writer.print("Content-Length: ${target.length()}\r\n")
                writer.print("Content-Disposition: attachment; filename=\"${target.name}\"\r\n")
                writer.print("Connection: close\r\n\r\n")
                writer.flush()

                FileInputStream(target).use { fis ->
                    BufferedOutputStream(out).use { bos ->
                        fis.copyTo(bos)
                        bos.flush()
                    }
                }
            }
        }
    }

    private fun sendTextResponse(
        out: OutputStream,
        code: Int,
        status: String,
        body: String,
        contentType: String = "text/plain; charset=utf-8"
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val writer = PrintWriter(out, false)
        writer.print("HTTP/1.1 $code $status\r\n")
        writer.print("Content-Type: $contentType\r\n")
        writer.print("Content-Length: ${bytes.size}\r\n")
        writer.print("Connection: close\r\n\r\n")
        writer.flush()
        out.write(bytes)
        out.flush()
    }
}


private fun File.toFileItem(): com.pocofiles.app.data.model.FileItem {
    val ext = if (isDirectory) "" else extension.lowercase()
    return com.pocofiles.app.data.model.FileItem(
        path = absolutePath,
        name = name,
        isDirectory = isDirectory,
        sizeBytes = if (isDirectory) 0L else length(),
        lastModifiedMs = lastModified(),
        extension = ext,
        category = com.pocofiles.app.data.repository.FileRepository.categorizeExtension(ext),
        isHidden = name.startsWith("."),
        childCount = if (isDirectory) (listFiles()?.size ?: 0) else 0
    )
}
