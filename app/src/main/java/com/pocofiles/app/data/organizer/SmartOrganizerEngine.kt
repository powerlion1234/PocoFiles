package com.pocofiles.app.data.organizer

import android.content.Context
import android.content.pm.PackageManager
import androidx.exifinterface.media.ExifInterface
import com.pocofiles.app.data.local.AiProviderType
import com.pocofiles.app.data.model.FileCategory
import com.pocofiles.app.data.model.FileItem
import com.pocofiles.app.data.repository.FileRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ProposedMove(
    val sourcePath: String,
    val fileName: String,
    val suggestedSubFolder: String,
    val reason: String,
    val selected: Boolean = true
)

data class AppliedMoveRecord(
    val currentPath: String,
    val originalPath: String
)

data class OrganizePlan(
    val targetDirectoryPath: String,
    val usedAi: Boolean,
    val summary: String,
    val moves: List<ProposedMove>
)

/**
 * Kontextbasierter Auto-Strukturierer:
 * Analysiert Dateinamen, Zeitstempel-Cluster, EXIF-Daten (Kamera vs. Screenshot vs. Messenger),
 * Text/Schlüsselwörter in Dokumenten/PDFs, APK-Paketnamen sowie optional eine KI-API
 * (Gemini / OpenAI / Claude). Erzeugt immer einen Vorschau-Plan mit Rückgängig-Historie.
 */
class SmartOrganizerEngine(
    private val context: Context,
    private val repository: FileRepository,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val lastUndoStack = ArrayDeque<List<AppliedMoveRecord>>()

    fun canUndo(): Boolean = lastUndoStack.isNotEmpty()

    suspend fun generatePlan(
        directoryPath: String,
        aiProvider: AiProviderType = AiProviderType.GEMINI,
        aiApiKey: String = ""
    ): OrganizePlan = withContext(Dispatchers.IO) {
        val dir = File(directoryPath)
        val candidates = dir.listFiles()
            ?.filter { it.isFile && !it.name.startsWith(".") }
            ?.map { it.toFileItem() }
            .orEmpty()

        if (candidates.isEmpty()) {
            return@withContext OrganizePlan(
                targetDirectoryPath = directoryPath,
                usedAi = false,
                summary = "Keine Dateien zum Strukturieren gefunden.",
                moves = emptyList()
            )
        }

        // 1. Zeitstempel-Cluster erkennen (Dateien innerhalb von 45 Minuten am selben Tag)
        val clusterWindowMs = 45L * 60L * 1000L
        val sortedByTime = candidates.sortedBy { it.lastModifiedMs }
        val clusterMap = mutableMapOf<String, String>()
        var currentCluster = mutableListOf<FileItem>()

        fun flushCluster(cluster: List<FileItem>) {
            if (cluster.size >= 3) {
                val dateLabel = SimpleDateFormat("yyyy-MM-dd", Locale.GERMANY)
                    .format(Date(cluster.first().lastModifiedMs))
                val folderName = "Ereignis_${dateLabel}_(${cluster.size}_Dateien)"
                cluster.forEach { clusterMap[it.path] = folderName }
            }
        }

        for (item in sortedByTime) {
            if (currentCluster.isEmpty()) {
                currentCluster.add(item)
            } else {
                val prev = currentCluster.last()
                val sameDay = SimpleDateFormat("yyyyMMdd", Locale.GERMANY).format(Date(prev.lastModifiedMs)) ==
                    SimpleDateFormat("yyyyMMdd", Locale.GERMANY).format(Date(item.lastModifiedMs))
                if (sameDay && (item.lastModifiedMs - prev.lastModifiedMs) <= clusterWindowMs) {
                    currentCluster.add(item)
                } else {
                    flushCluster(currentCluster)
                    currentCluster = mutableListOf(item)
                }
            }
        }
        flushCluster(currentCluster)

        // 2. Kontext-Metadaten für jede Datei ermitteln
        val enrichedHints = candidates.map { item ->
            val hint = analyzeFileContext(item, clusterMap[item.path])
            item to hint
        }

        // 3. Optional KI-Vorschlag anfordern, wenn API-Key hinterlegt ist
        if (aiApiKey.isNotBlank()) {
            val aiMoves = runCatching {
                queryAiForStructure(
                    provider = aiProvider,
                    apiKey = aiApiKey.trim(),
                    folderName = dir.name,
                    itemsWithHints = enrichedHints
                )
            }.getOrNull()

            if (!aiMoves.isNullOrEmpty()) {
                val validNames = candidates.associateBy { it.name }
                val mapped = aiMoves.mapNotNull { (fileName, subFolder, reason) ->
                    val match = validNames[fileName] ?: return@mapNotNull null
                    val cleanFolder = sanitizeFolderName(subFolder)
                    ProposedMove(
                        sourcePath = match.path,
                        fileName = match.name,
                        suggestedSubFolder = cleanFolder,
                        reason = "KI ($aiProvider): $reason",
                        selected = true
                    )
                }
                if (mapped.isNotEmpty()) {
                    return@withContext OrganizePlan(
                        targetDirectoryPath = directoryPath,
                        usedAi = true,
                        summary = "${mapped.size} Dateien kontextbasiert mit ${aiProvider.label} analysiert.",
                        moves = mapped
                    )
                }
            }
        }

        // 4. Deterministische kontextbasierte Heuristik (EXIF, Cluster, Dokument-Keywords, APK)
        val heuristicMoves = enrichedHints.map { (item, contextInfo) ->
            ProposedMove(
                sourcePath = item.path,
                fileName = item.name,
                suggestedSubFolder = sanitizeFolderName(contextInfo.first),
                reason = contextInfo.second,
                selected = true
            )
        }

        OrganizePlan(
            targetDirectoryPath = directoryPath,
            usedAi = false,
            summary = "${heuristicMoves.size} Dateien nach EXIF, Zeit-Cluster, Inhalt & Typ gruppiert.",
            moves = heuristicMoves
        )
    }

    private fun analyzeFileContext(item: FileItem, clusterFolder: String?): Pair<String, String> {
        val file = File(item.path)
        val lowerName = item.name.lowercase(Locale.GERMANY)

        // APK-Paketname extrahieren
        if (item.category == FileCategory.APKS && item.extension == "apk") {
            val pkgInfo = runCatching {
                context.packageManager.getPackageArchiveInfo(item.path, PackageManager.GET_ACTIVITIES)
            }.getOrNull()
            val pkgName = pkgInfo?.packageName
            if (!pkgName.isNullOrBlank()) {
                val prefix = pkgName.substringBefore('.').replaceFirstChar { it.uppercase(Locale.GERMANY) }
                return "APKs/$prefix" to "APK-Paket: $pkgName"
            }
            return "APKs/Installationspakete" to "Android APK-Datei"
        }

        // Bilder: EXIF / Screenshot / Messenger prüfen
        if (item.category == FileCategory.IMAGES) {
            if (lowerName.contains("screenshot") || lowerName.startsWith("scr_") || lowerName.contains("bildschirmfoto")) {
                return "Bilder/Screenshots" to "Dateiname weist auf Screenshot hin"
            }
            if (lowerName.startsWith("img-20") && lowerName.contains("-wa")) {
                return "Bilder/Messenger_WhatsApp" to "WhatsApp-Bildmuster erkannt"
            }
            if (item.extension in setOf("jpg", "jpeg", "webp", "heic", "heif", "dng")) {
                val exifInfo = readExifSummary(file)
                if (exifInfo != null) {
                    return "Bilder/Kamera_${exifInfo.first}" to "EXIF: ${exifInfo.second}"
                }
            }
            if (clusterFolder != null) {
                return "Bilder/$clusterFolder" to "Zeitstempel-Cluster mit weiteren Dateien"
            }
            return "Bilder/Allgemein" to "Bilddatei ohne Kamera-EXIF"
        }

        // Dokumente / Text / PDF auf Schlüsselwörter prüfen
        if (item.category == FileCategory.DOCUMENTS || item.extension == "pdf") {
            val sampleText = extractTextSample(file)
            val combined = "$lowerName ${sampleText.lowercase(Locale.GERMANY)}"
            return when {
                containsAny(combined, listOf("rechnung", "invoice", "mwst", "ust", "zahlungsziel", "betrag", "iban")) ->
                    "Dokumente/Rechnungen_Finanzen" to "Schluesselwoerter fuer Rechnung/Finanzen erkannt"
                containsAny(combined, listOf("vertrag", "kuendigung", "kündigung", "agb", "police", "vereinbarung", "unterschrift")) ->
                    "Dokumente/Vertraege_Recht" to "Schluesselwoerter fuer Vertrag/Recht erkannt"
                containsAny(combined, listOf("ticket", "boarding", "buchung", "hotel", "flug", "bahn", "reservierung")) ->
                    "Dokumente/Reisen_Tickets" to "Schluesselwoerter fuer Buchung/Reise erkannt"
                containsAny(combined, listOf("resume", "lebenslauf", "bewerbung", "zeugnis", "cv")) ->
                    "Dokumente/Karriere_Bewerbung" to "Schluesselwoerter fuer Bewerbung/Lebenslauf erkannt"
                else -> "Dokumente/Sonstige_Dokumente" to "Dokument ohne spezifisches Themen-Keyword"
            }
        }

        if (clusterFolder != null) {
            return clusterFolder to "Zeitstempel-Cluster (${item.category.label})"
        }

        return when (item.category) {
            FileCategory.VIDEOS -> "Videos/Clips" to "Videodatei"
            FileCategory.AUDIO -> "Audio/Aufnahmen_Musik" to "Audiodatei"
            FileCategory.ARCHIVES -> "Archive/Pakete" to "Archivdatei (.${item.extension})"
            else -> "Sonstiges/${item.extension.ifBlank { "Dateien" }.uppercase(Locale.GERMANY)}" to "Kategorie ${item.category.label}"
        }
    }

    private fun readExifSummary(file: File): Pair<String, String>? {
        return runCatching {
            val exif = ExifInterface(file)
            val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim().orEmpty()
            val dateTime = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
            val yearMonth = dateTime?.take(7)?.replace(":", "-")
            if (model.isNotBlank() || yearMonth != null) {
                val safeModel = model.ifBlank { "Foto" }.replace(Regex("[\\:*?\"<>|]"), "_")
                val folderSuffix = if (yearMonth != null) "${safeModel}_$yearMonth" else safeModel
                folderSuffix to "${model.ifBlank { "Kamera" }} (${dateTime ?: "ohne Datum"})"
            } else {
                null
            }
        }.getOrNull()
    }

    private fun extractTextSample(file: File): String {
        if (!file.exists() || !file.isFile) return ""
        val ext = file.extension.lowercase(Locale.ROOT)
        if (ext in setOf("txt", "md", "csv", "json", "xml", "log", "kt", "py", "sh")) {
            return runCatching {
                file.bufferedReader(Charsets.UTF_8).use { reader ->
                    val chars = CharArray(1500)
                    val read = reader.read(chars)
                    if (read > 0) String(chars, 0, read) else ""
                }
            }.getOrDefault("")
        }
        if (ext == "pdf") {
            return runCatching {
                val bytes = file.inputStream().use { input ->
                    val buf = ByteArray(16384)
                    val n = input.read(buf)
                    if (n > 0) buf.copyOf(n) else ByteArray(0)
                }
                String(bytes, Charsets.ISO_8859_1)
                    .replace(Regex("[^\\p{Print}\n]"), " ")
                    .take(1500)
            }.getOrDefault("")
        }
        return ""
    }

    private fun containsAny(haystack: String, needles: List<String>): Boolean =
        needles.any { haystack.contains(it) }

    private fun sanitizeFolderName(raw: String): String {
        return raw.split("/")
            .map { part ->
                part.trim()
                    .replace(Regex("[\\:*?\"<>|]"), "_")
                    .ifBlank { "Allgemein" }
            }
            .joinToString("/")
    }

    private fun queryAiForStructure(
        provider: AiProviderType,
        apiKey: String,
        folderName: String,
        itemsWithHints: List<Pair<FileItem, Pair<String, String>>>
    ): List<Triple<String, String, String>> {
        val listingText = itemsWithHints.take(60).joinToString("\n") { (item, hint) ->
            "- name=\"${item.name}\", size=${item.sizeBytes}B, hint=\"${hint.first} (${hint.second})\""
        }

        val prompt = buildString {
            appendLine("Du bist ein Datei-Strukturierungs-Assistent fuer den Ordner \"$folderName\".")
appendLine("Analysiere die folgenden Dateien und schlage sinnvolle thematische Unterordner vor.")
            appendLine("Antworte AUSSCHLIESSLICH mit einem gueltigen JSON-Array ohne Markdown-Codebloecke.")
            appendLine("Format pro Element: {\"fileName\":\"...\",\"folder\":\"Unterordner/Name\",\"reason\":\"kurzer Grund auf Deutsch\"}")
appendLine("Dateien:")
            appendLine(listingText)
        }

        val rawResponse = when (provider) {
            AiProviderType.GEMINI -> callGemini(apiKey, prompt)
            AiProviderType.OPENAI -> callOpenAi(apiKey, prompt)
            AiProviderType.CLAUDE -> callClaude(apiKey, prompt)
        }

        val cleanedJson = rawResponse
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val startIdx = cleanedJson.indexOf('[')
        val endIdx = cleanedJson.lastIndexOf(']')
        if (startIdx < 0 || endIdx <= startIdx) return emptyList()
        val jsonArrayStr = cleanedJson.substring(startIdx, endIdx + 1)

        val arr = json.parseToJsonElement(jsonArrayStr).jsonArray
        return arr.mapNotNull { el ->
            val obj = el.jsonObject
            val fName = obj["fileName"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val folder = obj["folder"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val reason = obj["reason"]?.jsonPrimitive?.content ?: "KI-Vorschlag"
            Triple(fName, folder, reason)
        }
    }

    private fun callGemini(apiKey: String, prompt: String): String {
        val bodyStr = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", prompt) })
                    })
                })
            })
        }.toString()

        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
            .post(bodyStr.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val txt = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Gemini API Fehler (${resp.code})")
            val root = json.parseToJsonElement(txt).jsonObject
            return root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("content")?.jsonObject
                ?.get("parts")?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("text")?.jsonPrimitive?.content.orEmpty()
        }
    }

    private fun callOpenAi(apiKey: String, prompt: String): String {
        val bodyStr = buildJsonObject {
            put("model", "gpt-4o-mini")
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", prompt)
                })
            })
        }.toString()

        val req = Request.Builder()
            .url("https://api.openai.com/v1/chat/completions")
            .addHeader("Authorization", "Bearer $apiKey")
            .post(bodyStr.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val txt = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("OpenAI API Fehler (${resp.code})")
            val root = json.parseToJsonElement(txt).jsonObject
            return root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("message")?.jsonObject
                ?.get("content")?.jsonPrimitive?.content.orEmpty()
        }
    }

    private fun callClaude(apiKey: String, prompt: String): String {
        val bodyStr = buildJsonObject {
            put("model", "claude-3-5-haiku-latest")
            put("max_tokens", 2048)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", prompt)
                })
            })
        }.toString()

        val req = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .post(bodyStr.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val txt = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Claude API Fehler (${resp.code})")
            val root = json.parseToJsonElement(txt).jsonObject
            return root["content"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("text")?.jsonPrimitive?.content.orEmpty()
        }
    }

    suspend fun applyPlan(plan: OrganizePlan): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val activeMoves = plan.moves.filter { it.selected }
            val appliedRecords = mutableListOf<AppliedMoveRecord>()
            val baseDir = File(plan.targetDirectoryPath)

            for (move in activeMoves) {
                val srcFile = File(move.sourcePath)
                if (!srcFile.exists() || !srcFile.isFile) continue
                val destFolder = File(baseDir, move.suggestedSubFolder)
                if (!destFolder.exists()) destFolder.mkdirs()

                val moveResult = repository.moveItems(
                    sourcePaths = listOf(srcFile.absolutePath),
                    destinationDirPath = destFolder.absolutePath
                )
                if (moveResult.isSuccess) {
                    val movedFile = File(destFolder, srcFile.name)
                    if (movedFile.exists()) {
                        appliedRecords.add(
                            AppliedMoveRecord(
                                currentPath = movedFile.absolutePath,
                                originalPath = srcFile.absolutePath
                            )
                        )
                    }
                }
            }

            if (appliedRecords.isNotEmpty()) {
                lastUndoStack.addLast(appliedRecords)
            }
            appliedRecords.size
        }
    }

    suspend fun undoLastOrganize(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val lastBatch = lastUndoStack.removeLastOrNull() ?: return@runCatching 0
            var restoredCount = 0
            for (rec in lastBatch.reversed()) {
                val current = File(rec.currentPath)
                val original = File(rec.originalPath)
                if (!current.exists()) continue
                original.parentFile?.mkdirs()
                val res = repository.moveItems(
                    sourcePaths = listOf(current.absolutePath),
                    destinationDirPath = original.parentFile!!.absolutePath
                )
                if (res.isSuccess) {
                    restoredCount++
                }
            }
            restoredCount
        }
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
