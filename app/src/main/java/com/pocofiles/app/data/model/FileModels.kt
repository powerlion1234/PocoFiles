package com.pocofiles.app.data.model

import java.io.File

enum class FileCategory(val label: String) {
    ALL("Alle"),
    IMAGES("Bilder"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Dokumente"),
    APKS("APKs"),
    ARCHIVES("Archive"),
    OTHER("Sonstiges")
}

enum class SortMode(val label: String) {
    NAME("Name"),
    DATE("Datum"),
    SIZE("Größe"),
    TYPE("Typ"),
    CUSTOM("Benutzerdefiniert (Drag & Drop)")
}

data class FileItem(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val extension: String,
    val category: FileCategory,
    val isHidden: Boolean,
    val childCount: Int = 0
) {
    fun toFile(): File = File(path)
}

data class StorageBreakdown(
    val totalBytes: Long,
    val freeBytes: Long,
    val usedBytes: Long,
    val photosBytes: Long,
    val videosBytes: Long,
    val audioBytes: Long,
    val docsBytes: Long,
    val apksBytes: Long,
    val archivesBytes: Long,
    val otherBytes: Long
)

data class OperationProgress(
    val isRunning: Boolean = false,
    val title: String = "",
    val detail: String = "",
    val progress: Float? = null,
    val completedMessage: String? = null,
    val errorMessage: String? = null
)
