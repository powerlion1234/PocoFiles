package com.pocofiles.app.data.github

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

@Serializable
data class GitHubRepoSummary(
    val id: Long = 0L,
    val name: String,
    val full_name: String,
    val private: Boolean = false,
    val html_url: String = "",
    val default_branch: String = "main"
)

data class GitHubUploadResult(
    val repoFullName: String,
    val repoHtmlUrl: String,
    val commitSha: String,
    val uploadedFilesCount: Int
)

/**
 * Lädt einen kompletten lokalen Ordner inklusive aller Unterordner über die
 * GitHub Git Data API (Blobs -> Tree -> Commit -> Ref) in einem einzigen Commit hoch.
 */
class GitHubFolderUploader(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val apiBase = "https://api.github.com"

    suspend fun listUserRepos(token: String): Result<List<GitHubRepoSummary>> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(token.isNotBlank()) { "GitHub Personal Access Token fehlt" }
                val req = Request.Builder()
                    .url("$apiBase/user/repos?per_page=100&sort=updated")
                    .addHeader("Authorization", "Bearer $token")
                    .addHeader("Accept", "application/vnd.github+json")
                    .addHeader("X-GitHub-Api-Version", "2022-11-28")
                    .get()
                    .build()

                client.newCall(req).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error("GitHub API Fehler (${resp.code}): ${extractErrorMessage(bodyStr)}")
                    }
                    json.decodeFromString<List<GitHubRepoSummary>>(bodyStr)
                }
            }
        }

    suspend fun createRepo(
        token: String,
        repoName: String,
        description: String = "Hochgeladen mit PocoFiles",
        isPrivate: Boolean = true
    ): Result<GitHubRepoSummary> = withContext(Dispatchers.IO) {
        runCatching {
            require(token.isNotBlank()) { "GitHub Personal Access Token fehlt" }
            val cleanName = repoName.trim()
            require(cleanName.isNotBlank()) { "Repository-Name darf nicht leer sein" }

            val payload = buildJsonObject {
                put("name", cleanName)
                put("description", description)
                put("private", isPrivate)
                put("auto_init", true)
            }.toString()

            val req = Request.Builder()
                .url("$apiBase/user/repos")
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Accept", "application/vnd.github+json")
                .addHeader("X-GitHub-Api-Version", "2022-11-28")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("Repo-Erstellung fehlgeschlagen (${resp.code}): ${extractErrorMessage(bodyStr)}")
                }
                json.decodeFromString<GitHubRepoSummary>(bodyStr)
            }
        }
    }

    suspend fun uploadFolderRecursively(
        token: String,
        owner: String,
        repo: String,
        localFolderPath: String,
        branch: String = "main",
        commitMessage: String? = null,
        remoteSubPathPrefix: String = "",
        onProgress: (current: Int, total: Int, statusText: String) -> Unit = { _, _, _ -> }
    ): Result<GitHubUploadResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(token.isNotBlank()) { "GitHub Token fehlt" }
            val rootFolder = File(localFolderPath)
            require(rootFolder.exists() && rootFolder.isDirectory) {
                "Ordner existiert nicht: $localFolderPath"
            }

            val allFiles = collectAllFiles(rootFolder)
            require(allFiles.isNotEmpty()) { "Der ausgewählte Ordner enthält keine Dateien." }

            onProgress(0, allFiles.size, "Lese Branch-Status ($branch)...")
            val latestCommitSha = getOrInitBranchCommitSha(token, owner, repo, branch)
            val baseTreeSha = getCommitTreeSha(token, owner, repo, latestCommitSha)

            val treeEntries = mutableListOf<JsonObject>()
            val cleanPrefix = remoteSubPathPrefix.trim().trim('/')

            allFiles.forEachIndexed { index, file ->
                val relPath = file.relativeTo(rootFolder).invariantSeparatorsPath
                val gitPath = if (cleanPrefix.isNotEmpty()) "$cleanPrefix/$relPath" else relPath
                onProgress(index + 1, allFiles.size, "Lade Blob hoch: $gitPath")

                val blobSha = createBlobFromFile(token, owner, repo, file)
                treeEntries.add(
                    buildJsonObject {
                        put("path", gitPath)
                        put("mode", "100644")
                        put("type", "blob")
                        put("sha", blobSha)
                    }
                )
            }

            onProgress(allFiles.size, allFiles.size, "Erstelle Git-Tree...")
            val newTreeSha = createTree(token, owner, repo, baseTreeSha, treeEntries)

            val msg = commitMessage?.takeIf { it.isNotBlank() }
                ?: "Upload folder '${rootFolder.name}' via PocoFiles"
            onProgress(allFiles.size, allFiles.size, "Erstelle Commit...")
            val newCommitSha = createCommit(token, owner, repo, msg, newTreeSha, latestCommitSha)

            onProgress(allFiles.size, allFiles.size, "Aktualisiere Branch '$branch'...")
            updateBranchRef(token, owner, repo, branch, newCommitSha)

            GitHubUploadResult(
                repoFullName = "$owner/$repo",
                repoHtmlUrl = "https://github.com/$owner/$repo",
                commitSha = newCommitSha,
                uploadedFilesCount = allFiles.size
            )
        }
    }

    private fun collectAllFiles(root: File): List<File> {
        val list = mutableListOf<File>()
        fun walk(dir: File) {
            dir.listFiles()?.sortedBy { it.name.lowercase() }?.forEach { child ->
                if (child.isDirectory) {
                    walk(child)
                } else if (child.isFile) {
                    list.add(child)
                }
            }
        }
        walk(root)
        return list
    }

    private fun getOrInitBranchCommitSha(
        token: String,
        owner: String,
        repo: String,
        branch: String
    ): String {
        val refUrl = "$apiBase/repos/$owner/$repo/git/ref/heads/$branch"
        val req = Request.Builder()
            .url(refUrl)
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("X-GitHub-Api-Version", "2022-11-28")
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (resp.isSuccessful) {
                val obj = json.parseToJsonElement(bodyStr).jsonObject
                return obj["object"]?.jsonObject?.get("sha")?.jsonPrimitive?.content
                    ?: error("Commit-SHA konnte nicht aus Ref gelesen werden")
            }
            // Falls ein leeres Repo ohne initialen Commit vorliegt, einmalige README-Initialisierung
            if (resp.code == 404 || resp.code == 409) {
                initEmptyRepoWithReadme(token, owner, repo, branch)
                return getOrInitBranchCommitSha(token, owner, repo, branch)
            }
            error("Branch '$branch' Abruf fehlgeschlagen (${resp.code}): ${extractErrorMessage(bodyStr)}")
        }
    }

    private fun initEmptyRepoWithReadme(
        token: String,
        owner: String,
        repo: String,
        branch: String
    ) {
        val contentB64 = Base64.encodeToString(
            "# $repo\n\nInitialisiert mit PocoFiles.\n".toByteArray(Charsets.UTF_8),
            Base64.NO_WRAP
        )
        val payload = buildJsonObject {
            put("message", "Initial commit via PocoFiles")
            put("content", contentB64)
            put("branch", branch)
        }.toString()

        val req = Request.Builder()
            .url("$apiBase/repos/$owner/$repo/contents/README.md")
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("X-GitHub-Api-Version", "2022-11-28")
            .put(payload.toRequestBody(jsonMediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val err = resp.body?.string().orEmpty()
                error("Repository-Initialisierung fehlgeschlagen (${resp.code}): ${extractErrorMessage(err)}")
            }
        }
    }

    private fun getCommitTreeSha(
        token: String,
        owner: String,
        repo: String,
        commitSha: String
    ): String {
        val req = Request.Builder()
            .url("$apiBase/repos/$owner/$repo/git/commits/$commitSha")
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("X-GitHub-Api-Version", "2022-11-28")
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("Commit-Details fehlgeschlagen (${resp.code}): ${extractErrorMessage(bodyStr)}")
            }
            val obj = json.parseToJsonElement(bodyStr).jsonObject
            return obj["tree"]?.jsonObject?.get("sha")?.jsonPrimitive?.content
                ?: error("Base-Tree-SHA fehlt")
        }
    }

    private fun createBlobFromFile(
        token: String,
        owner: String,
        repo: String,
        file: File
    ): String {
        val base64Content = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
        val payload = buildJsonObject {
            put("content", base64Content)
            put("encoding", "base64")
        }.toString()

        val req = Request.Builder()
            .url("$apiBase/repos/$owner/$repo/git/blobs")
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("X-GitHub-Api-Version", "2022-11-28")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("Blob-Upload für '${file.name}' fehlgeschlagen (${resp.code}): ${extractErrorMessage(bodyStr)}")
            }
            return json.parseToJsonElement(bodyStr).jsonObject["sha"]?.jsonPrimitive?.content
                ?: error("Blob-SHA fehlt")
        }
    }

    private fun createTree(
        token: String,
        owner: String,
        repo: String,
        baseTreeSha: String,
        entries: List<JsonObject>
    ): String {
        val treeArray: JsonArray = buildJsonArray {
            entries.forEach { add(it) }
        }
        val payload = buildJsonObject {
            put("base_tree", baseTreeSha)
            put("tree", treeArray)
        }.toString()

        val req = Request.Builder()
            .url("$apiBase/repos/$owner/$repo/git/trees")
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("X-GitHub-Api-Version", "2022-11-28")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("Git-Tree konnte nicht erstellt werden (${resp.code}): ${extractErrorMessage(bodyStr)}")
            }
            return json.parseToJsonElement(bodyStr).jsonObject["sha"]?.jsonPrimitive?.content
                ?: error("New-Tree-SHA fehlt")
        }
    }

    private fun createCommit(
        token: String,
        owner: String,
        repo: String,
        message: String,
        treeSha: String,
        parentCommitSha: String
    ): String {
        val payload = buildJsonObject {
            put("message", message)
            put("tree", treeSha)
            put("parents", buildJsonArray { add(JsonPrimitive(parentCommitSha)) })
        }.toString()

        val req = Request.Builder()
            .url("$apiBase/repos/$owner/$repo/git/commits")
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("X-GitHub-Api-Version", "2022-11-28")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("Commit konnte nicht erstellt werden (${resp.code}): ${extractErrorMessage(bodyStr)}")
            }
            return json.parseToJsonElement(bodyStr).jsonObject["sha"]?.jsonPrimitive?.content
                ?: error("Commit-SHA fehlt")
        }
    }

    private fun updateBranchRef(
        token: String,
        owner: String,
        repo: String,
        branch: String,
        commitSha: String
    ) {
        val payload = buildJsonObject {
            put("sha", commitSha)
            put("force", false)
        }.toString()

        val req = Request.Builder()
            .url("$apiBase/repos/$owner/$repo/git/refs/heads/$branch")
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("X-GitHub-Api-Version", "2022-11-28")
            .patch(payload.toRequestBody(jsonMediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("Branch-Update fehlgeschlagen (${resp.code}): ${extractErrorMessage(bodyStr)}")
            }
        }
    }

    private fun extractErrorMessage(body: String): String {
        return runCatching {
            json.parseToJsonElement(body).jsonObject["message"]?.jsonPrimitive?.content
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: body.take(160)
    }
}
