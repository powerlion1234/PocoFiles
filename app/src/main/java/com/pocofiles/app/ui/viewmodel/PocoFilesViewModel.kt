package com.pocofiles.app.ui.viewmodel

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.pocofiles.app.data.github.GitHubFolderUploader
import com.pocofiles.app.data.github.GitHubRepoSummary
import com.pocofiles.app.data.github.GitHubUploadResult
import com.pocofiles.app.data.local.AiProviderType
import com.pocofiles.app.data.local.AppSettings
import com.pocofiles.app.data.local.PinnedFolderEntity
import com.pocofiles.app.data.local.PocoFilesDatabase
import com.pocofiles.app.data.local.SettingsDataStore
import com.pocofiles.app.data.local.TrashEntryEntity
import com.pocofiles.app.data.model.FileCategory
import com.pocofiles.app.data.model.FileItem
import com.pocofiles.app.data.model.OperationProgress
import com.pocofiles.app.data.model.SortMode
import com.pocofiles.app.data.model.StorageBreakdown
import com.pocofiles.app.data.organizer.OrganizePlan
import com.pocofiles.app.data.organizer.SmartOrganizerEngine
import com.pocofiles.app.data.repository.FileRepository
import com.pocofiles.app.data.tools.ApkInspectionInfo
import com.pocofiles.app.data.tools.DuplicateGroup
import com.pocofiles.app.data.tools.FolderSizeEntry
import com.pocofiles.app.data.tools.PowerToolsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class ClipboardMode { COPY, MOVE }

data class ClipboardState(
    val paths: List<String> = emptyList(),
    val mode: ClipboardMode = ClipboardMode.COPY
)

data class MainUiState(
    val currentTab: Int = 1, // 0 = Zuletzt, 1 = Speicher
    val currentDirectoryPath: String? = null, // null = Startseite, sonst Ordner-Modus
    val activeCategoryFilter: FileCategory? = null,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val directoryFiles: List<FileItem> = emptyList(),
    val recentFiles: List<FileItem> = emptyList(),
    val storageBreakdown: StorageBreakdown? = null,
    val selectedPaths: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    val clipboard: ClipboardState = ClipboardState(),
    val operationProgress: OperationProgress = OperationProgress(),
    val snackbarMessage: String? = null,

    // GitHub Upload State
    val githubUploadFolderPath: String? = null,
    val githubRepos: List<GitHubRepoSummary> = emptyList(),
    val isLoadingRepos: Boolean = false,
    val lastGitHubUploadResult: GitHubUploadResult? = null,

    // Auto-Strukturierer State
    val organizePlan: OrganizePlan? = null,
    val canUndoOrganize: Boolean = false,

    // Viewer / Code-Editor / APK-Inspektor / Details / PowerTools
    val inspectedFileForDetails: FileItem? = null,
    val detailsHashes: Pair<String, String> = "" to "",
    val openedCodeFile: FileItem? = null,
    val openedMediaFile: FileItem? = null,
    val inspectedApk: ApkInspectionInfo? = null,
    val folderSizeEntries: List<FolderSizeEntry> = emptyList(),
    val showFolderSizeSheet: Boolean = false,
    val duplicateGroups: List<DuplicateGroup> = emptyList(),
    val showDuplicatesSheet: Boolean = false,
    val wifiServerUrl: String? = null,
    val showSettingsSheet: Boolean = false,
    val showTrashSheet: Boolean = false
)

class PocoFilesViewModel(
    private val context: Context,
    private val repository: FileRepository,
    private val settingsStore: SettingsDataStore,
    private val githubUploader: GitHubFolderUploader,
    private val smartOrganizer: SmartOrganizerEngine,
    private val powerTools: PowerToolsEngine
) : ViewModel() {
    private var dirLoadJob: Job? = null
    private var categoryLoadJob: Job? = null

    val rootStoragePath: String = repository.rootStoragePath

    val settings: StateFlow<AppSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val pinnedFolders: StateFlow<List<PinnedFolderEntity>> = repository.observePinnedFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashEntries: StateFlow<List<TrashEntryEntity>> = repository.observeTrashEntries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        refreshStorageAndRecent()
        viewModelScope.launch {
            combine(
                _uiState,
                settings
            ) { state, cfg ->
                Triple(state.currentDirectoryPath, state.activeCategoryFilter, cfg)
            }.collect { (dirPath, category, cfg) ->
                if (dirPath != null) {
                    loadDirectory(dirPath, cfg)
                } else if (category != null) {
                    loadCategoryFiles(category, cfg)
                }
            }
        }
    }

    fun selectTab(tabIndex: Int) {
        _uiState.update { it.copy(currentTab = tabIndex, selectedPaths = emptySet()) }
        if (tabIndex == 0) {
            refreshRecent()
        } else {
            refreshStorage()
        }
    }

    fun openFolder(path: String) {
        _uiState.update {
            it.copy(
                currentDirectoryPath = path,
                activeCategoryFilter = null,
                selectedPaths = emptySet(),
                isSearchActive = false,
                searchQuery = ""
            )
        }
    }

    fun openCategory(category: FileCategory) {
        _uiState.update {
            it.copy(
                currentDirectoryPath = null,
                activeCategoryFilter = category,
                selectedPaths = emptySet(),
                isSearchActive = false,
                searchQuery = ""
            )
        }
    }

    /**
     * System-Zurück-Geste: geht im Ordner-Modus einen Ordner hoch oder verlässt Kategorie/Suche.
     */
    fun navigateUpOrBack(): Boolean {
        val st = _uiState.value
        if (st.selectedPaths.isNotEmpty()) {
            _uiState.update { it.copy(selectedPaths = emptySet()) }
            return true
        }
        if (st.isSearchActive) {
            _uiState.update { it.copy(isSearchActive = false, searchQuery = "") }
            return true
        }
        val currentPath = st.currentDirectoryPath
        if (currentPath != null) {
            val currentFile = File(currentPath)
            val rootFile = File(rootStoragePath)
            if (currentFile.absolutePath != rootFile.absolutePath && currentFile.parentFile != null) {
                openFolder(currentFile.parentFile!!.absolutePath)
            } else {
                _uiState.update { it.copy(currentDirectoryPath = null, selectedPaths = emptySet()) }
            }
            return true
        }
        if (st.activeCategoryFilter != null) {
            _uiState.update { it.copy(activeCategoryFilter = null, directoryFiles = emptyList()) }
            return true
        }
        return false
    }

    fun toggleSearchActive(active: Boolean) {
        _uiState.update {
            it.copy(
                isSearchActive = active,
                searchQuery = if (!active) "" else it.searchQuery
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun toggleSelection(path: String) {
        _uiState.update { state ->
            val next = state.selectedPaths.toMutableSet()
            if (!next.add(path)) {
                next.remove(path)
            }
            state.copy(selectedPaths = next)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedPaths = emptySet()) }
    }

    fun selectAllInCurrentList() {
        val visiblePaths = getFilteredVisibleFiles().map { it.path }.toSet()
        _uiState.update { it.copy(selectedPaths = visiblePaths) }
    }

    fun getFilteredVisibleFiles(): List<FileItem> {
        val st = _uiState.value
        val q = st.searchQuery.trim()
        if (q.isEmpty()) return st.directoryFiles
        return st.directoryFiles.filter { it.name.contains(q, ignoreCase = true) }
    }

    private fun loadDirectory(path: String, cfg: AppSettings) {
        dirLoadJob?.cancel()
        dirLoadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val list = withContext(Dispatchers.IO) {
                repository.listFiles(
                    directoryPath = path,
                    sortMode = cfg.sortMode,
                    ascending = cfg.sortAscending,
                    showHidden = cfg.showHiddenFiles
                )
            }
            _uiState.update { it.copy(directoryFiles = list, isLoading = false) }
        }
    }

    private fun loadCategoryFiles(category: FileCategory, cfg: AppSettings) {
        categoryLoadJob?.cancel()
        categoryLoadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val sorted = withContext(Dispatchers.IO) {
                val matched = ArrayList<FileItem>(256)
                fun scan(dir: File, depth: Int) {
                    if (depth > 4) return
                    val children = dir.listFiles() ?: return
                    for (child in children) {
                        if (!cfg.showHiddenFiles && child.name.startsWith(".")) continue
                        if (child.isDirectory) {
                            scan(child, depth + 1)
                        } else {
                            val item = child.toFileItem()
                            if (category == FileCategory.ALL || item.category == category) {
                                matched.add(item)
                            }
                        }
                    }
                }
                scan(File(rootStoragePath), 0)
                matched.sortedByDescending { it.lastModifiedMs }
            }
            _uiState.update { it.copy(directoryFiles = sorted, isLoading = false) }
        }
    }

    fun refreshStorage() {
        viewModelScope.launch {
            val breakdown = repository.getStorageBreakdown()
            _uiState.update { it.copy(storageBreakdown = breakdown) }
        }
    }

    fun refreshRecent() {
        viewModelScope.launch {
            val recents = repository.getRecentFiles(
                limit = 80,
                includeHidden = settings.value.showHiddenFiles
            )
            _uiState.update { it.copy(recentFiles = recents) }
        }
    }

    fun refreshStorageAndRecent() {
        refreshStorage()
        refreshRecent()
    }

    fun refreshCurrentList() {
        val st = _uiState.value
        val cfg = settings.value
        if (st.currentDirectoryPath != null) {
            loadDirectory(st.currentDirectoryPath, cfg)
        } else if (st.activeCategoryFilter != null) {
            loadCategoryFiles(st.activeCategoryFilter, cfg)
        }
    }

    fun refreshCurrentView() {
        val st = _uiState.value
        val cfg = settings.value
        if (st.currentDirectoryPath != null) {
            loadDirectory(st.currentDirectoryPath, cfg)
        } else if (st.activeCategoryFilter != null) {
            loadCategoryFiles(st.activeCategoryFilter, cfg)
        }
        refreshStorageAndRecent()
    }

    // Drag & Drop Reihenfolge
    fun reorderCustomItems(fromIndex: Int, toIndex: Int) {
        val currentList = _uiState.value.directoryFiles.toMutableList()
        if (fromIndex !in currentList.indices || toIndex !in currentList.indices || fromIndex == toIndex) {
            return
        }
        val movedItem = currentList.removeAt(fromIndex)
        currentList.add(toIndex, movedItem)
        _uiState.update { it.copy(directoryFiles = currentList) }

        val parentDir = _uiState.value.currentDirectoryPath ?: return
        viewModelScope.launch {
            settingsStore.setSortMode(SortMode.CUSTOM)
            repository.saveCustomOrder(parentDir, currentList)
        }
    }

    fun setSortMode(mode: SortMode) {
        viewModelScope.launch {
            settingsStore.setSortMode(mode)
        }
    }

    fun toggleSortAscending() {
        viewModelScope.launch {
            settingsStore.setSortAscending(!settings.value.sortAscending)
        }
    }

    fun toggleShowHiddenFiles(show: Boolean) {
        viewModelScope.launch {
            settingsStore.setShowHiddenFiles(show)
        }
    }

    fun toggleUseTrashBin(useTrash: Boolean) {
        viewModelScope.launch {
            settingsStore.setUseTrashBin(useTrash)
        }
    }

    // Basis-Aktionen
    fun createFolder(name: String) {
        val parent = _uiState.value.currentDirectoryPath ?: rootStoragePath
        viewModelScope.launch {
            repository.createFolder(parent, name)
                .onSuccess {
                    _uiState.update { it.copy(snackbarMessage = "Ordner erstellt: $name") }
                    refreshCurrentView()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Fehler beim Erstellen") }
                }
        }
    }

    fun createFile(name: String, initialContent: String = "") {
        val parent = _uiState.value.currentDirectoryPath ?: rootStoragePath
        viewModelScope.launch {
            repository.createFile(parent, name, initialContent)
                .onSuccess {
                    _uiState.update { it.copy(snackbarMessage = "Datei erstellt: $name") }
                    refreshCurrentView()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Fehler beim Erstellen") }
                }
        }
    }

    fun renameSingleSelected(newName: String) {
        val targetPath = _uiState.value.selectedPaths.firstOrNull() ?: return
        viewModelScope.launch {
            repository.renameItem(targetPath, newName)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            selectedPaths = emptySet(),
                            snackbarMessage = "Umbenannt in: $newName"
                        )
                    }
                    refreshCurrentView()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Umbenennen fehlgeschlagen") }
                }
        }
    }

    fun batchRenameSelected(prefix: String, startIndex: Int = 1) {
        val paths = _uiState.value.selectedPaths.toList()
        if (paths.isEmpty()) return
        viewModelScope.launch {
            var counter = startIndex
            var okCount = 0
            for (p in paths) {
                val f = File(p)
                if (!f.exists()) continue
                val extSuffix = if (!f.isDirectory && f.extension.isNotBlank()) ".${f.extension}" else ""
                val newName = "${prefix}_${counter}$extSuffix"
                if (repository.renameItem(p, newName).isSuccess) {
                    okCount++
                    counter++
                }
            }
            _uiState.update {
                it.copy(
                    selectedPaths = emptySet(),
                    snackbarMessage = "$okCount Elemente stapelweise umbenannt"
                )
            }
            refreshCurrentView()
        }
    }

    fun stageClipboard(mode: ClipboardMode) {
        val paths = _uiState.value.selectedPaths.toList()
        if (paths.isEmpty()) return
        _uiState.update {
            it.copy(
                clipboard = ClipboardState(paths = paths, mode = mode),
                selectedPaths = emptySet(),
                snackbarMessage = if (mode == ClipboardMode.COPY)
                    "${paths.size} Elemente zum Kopieren vorgemerkt"
                else
                    "${paths.size} Elemente zum Verschieben vorgemerkt"
            )
        }
    }

    fun pasteClipboard(targetDirPath: String? = null) {
        val clip = _uiState.value.clipboard
        if (clip.paths.isEmpty()) return
        val dest = targetDirPath ?: _uiState.value.currentDirectoryPath ?: rootStoragePath
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    operationProgress = OperationProgress(
                        isRunning = true,
                        title = if (clip.mode == ClipboardMode.COPY) "Kopiere Elemente..." else "Verschiebe Elemente...",
                        detail = "Ziel: $dest"
                    )
                )
            }
            val result = if (clip.mode == ClipboardMode.COPY) {
                repository.copyItems(clip.paths, dest)
            } else {
                repository.moveItems(clip.paths, dest)
            }
            result.onSuccess { count ->
                _uiState.update {
                    it.copy(
                        clipboard = ClipboardState(),
                        operationProgress = OperationProgress(),
                        snackbarMessage = "$count Elemente verarbeitet"
                    )
                }
                refreshCurrentView()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        operationProgress = OperationProgress(),
                        snackbarMessage = err.message ?: "Vorgang fehlgeschlagen"
                    )
                }
            }
        }
    }

    fun deleteSelected() {
        val paths = _uiState.value.selectedPaths.toList()
        if (paths.isEmpty()) return
        _uiState.update { it.copy(selectedPaths = emptySet()) }
        viewModelScope.launch {
            val useTrash = settings.value.useTrashBin
            repository.deleteItems(paths, useTrash = useTrash)
                .onSuccess { count ->
                    _uiState.update {
                        it.copy(
                            selectedPaths = emptySet(),
                            snackbarMessage = if (useTrash)
                                "$count Elemente in Papierkorb verschoben"
                            else
                                "$count Elemente gelöscht"
                        )
                    }
                    refreshCurrentView()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Löschen fehlgeschlagen") }
                }
        }
    }

    fun pinSelectedFolder() {
        val path = _uiState.value.selectedPaths.firstOrNull() ?: _uiState.value.currentDirectoryPath ?: return
        viewModelScope.launch {
            repository.pinFolder(path)
            _uiState.update {
                it.copy(
                    selectedPaths = emptySet(),
                    snackbarMessage = "Ordner auf Startseite angepinnt"
                )
            }
        }
    }

    fun unpinFolder(path: String) {
        viewModelScope.launch {
            repository.unpinFolder(path)
            _uiState.update { it.copy(snackbarMessage = "Anheftung entfernt") }
        }
    }

    fun shareSelected() {
        val paths = _uiState.value.selectedPaths.toList()
        if (paths.isEmpty()) return
        val authority = "${context.packageName}.fileprovider"
        val uris = paths.mapNotNull { p ->
            val f = File(p)
            if (f.exists() && f.isFile) {
                FileProvider.getUriForFile(context, authority, f)
            } else null
        }
        if (uris.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Keine teilbaren Dateien ausgewählt") }
            return
        }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        context.startActivity(Intent.createChooser(intent, "Teilen mit").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openDetailsSheet(item: FileItem) {
        _uiState.update { it.copy(inspectedFileForDetails = item, detailsHashes = "" to "") }
        if (!item.isDirectory) {
            viewModelScope.launch {
                val hashes = repository.computeHashes(item.path)
                _uiState.update { it.copy(detailsHashes = hashes) }
            }
        }
    }

    fun closeDetailsSheet() {
        _uiState.update { it.copy(inspectedFileForDetails = null) }
    }

    // ZIP & Entpacken
    fun zipSelected() {
        val paths = _uiState.value.selectedPaths.toList()
        if (paths.isEmpty()) return
        val baseDir = _uiState.value.currentDirectoryPath?.let { File(it) } ?: File(paths.first()).parentFile ?: File(rootStoragePath)
        val zipName = if (paths.size == 1) "${File(paths.first()).nameWithoutExtension}.zip" else "Archiv_${System.currentTimeMillis()}.zip"
        val outZip = File(baseDir, zipName)

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    operationProgress = OperationProgress(
                        isRunning = true,
                        title = "Erstelle ZIP-Archiv...",
                        detail = outZip.name
                    )
                )
            }
            repository.zipItems(paths, outZip)
                .onSuccess { created ->
                    _uiState.update {
                        it.copy(
                            selectedPaths = emptySet(),
                            operationProgress = OperationProgress(),
                            snackbarMessage = "ZIP erstellt: ${created.name}"
                        )
                    }
                    refreshCurrentView()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            operationProgress = OperationProgress(),
                            snackbarMessage = err.message ?: "ZIP fehlgeschlagen"
                        )
                    }
                }
        }
    }

    fun extractZipFile(zipItem: FileItem, openExtractedFolder: Boolean = true) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    operationProgress = OperationProgress(
                        isRunning = true,
                        title = "Entpacke ZIP-Archiv...",
                        detail = zipItem.name
                    )
                )
            }
            repository.extractZip(zipItem.path)
                .onSuccess { extractedDir ->
                    _uiState.update {
                        it.copy(
                            selectedPaths = emptySet(),
                            operationProgress = OperationProgress(),
                            snackbarMessage = "Entpackt nach: ${extractedDir.name}"
                        )
                    }
                    if (openExtractedFolder) {
                        openFolder(extractedDir.absolutePath)
                    } else {
                        refreshCurrentView()
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            operationProgress = OperationProgress(),
                            snackbarMessage = err.message ?: "Entpacken fehlgeschlagen"
                        )
                    }
                }
        }
    }

    // Datei öffnen (Code-Editor, Medien-Viewer, APK-Inspektor)
    fun openFileItem(item: FileItem) {
        if (item.isDirectory) {
            openFolder(item.path)
            return
        }
        val ext = item.extension.lowercase()
        when {
            ext == "zip" -> extractZipFile(item, openExtractedFolder = true)
            ext == "apk" -> viewModelScope.launch {
                val info = powerTools.inspectApk(item.path)
                _uiState.update { it.copy(inspectedApk = info) }
            }
            ext in setOf("txt", "json", "xml", "kt", "kts", "py", "sh", "md", "csv", "log", "yml", "yaml") -> {
                _uiState.update { it.copy(openedCodeFile = item) }
            }
            item.category == FileCategory.IMAGES || item.category == FileCategory.VIDEOS || item.category == FileCategory.AUDIO -> {
                _uiState.update { it.copy(openedMediaFile = item) }
            }
            else -> {
                val authority = "${context.packageName}.fileprovider"
                val uri = FileProvider.getUriForFile(context, authority, File(item.path))
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "*/*")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(intent) }
                    .onFailure { _uiState.update { it.copy(snackbarMessage = "Kein passendes Programm gefunden") } }
            }
        }
    }

    fun saveCodeFileContent(filePath: String, content: String) {
        viewModelScope.launch {
            runCatching {
                File(filePath).writeText(content, Charsets.UTF_8)
            }.onSuccess {
                _uiState.update { it.copy(snackbarMessage = "Datei gespeichert") }
                refreshCurrentView()
            }.onFailure {
                _uiState.update { it.copy(snackbarMessage = "Speichern fehlgeschlagen") }
            }
        }
    }

    fun closeCodeEditor() {
        _uiState.update { it.copy(openedCodeFile = null) }
    }

    fun closeMediaViewer() {
        _uiState.update { it.copy(openedMediaFile = null) }
    }

    fun closeApkInspector() {
        _uiState.update { it.copy(inspectedApk = null) }
    }

    fun backupApk(apkPath: String) {
        viewModelScope.launch {
            powerTools.backupApk(apkPath)
                .onSuccess { outFile ->
                    _uiState.update { it.copy(snackbarMessage = "APK gesichert: ${outFile.parentFile?.name}/${outFile.name}") }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "APK-Backup fehlgeschlagen") }
                }
        }
    }

    fun installApk(apkPath: String) {
        val file = File(apkPath)
        if (!file.exists()) return
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
            .onFailure { _uiState.update { it.copy(snackbarMessage = "Installation konnte nicht gestartet werden") } }
    }

    // GitHub Folder Uploader
    fun openGitHubUploadForFolder(folderPath: String? = null) {
        val targetFolder = folderPath
            ?: _uiState.value.selectedPaths.firstOrNull()?.takeIf { File(it).isDirectory }
            ?: _uiState.value.currentDirectoryPath
            ?: rootStoragePath

        _uiState.update {
            it.copy(
                githubUploadFolderPath = targetFolder,
                lastGitHubUploadResult = null,
                selectedPaths = emptySet()
            )
        }
        loadGitHubRepos()
    }

    fun closeGitHubUpload() {
        _uiState.update { it.copy(githubUploadFolderPath = null) }
    }

    fun loadGitHubRepos() {
        val token = settings.value.githubToken
        if (token.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingRepos = true) }
            githubUploader.listUserRepos(token)
                .onSuccess { repos ->
                    _uiState.update { it.copy(githubRepos = repos, isLoadingRepos = false) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingRepos = false,
                            snackbarMessage = err.message ?: "Repos konnten nicht geladen werden"
                        )
                    }
                }
        }
    }

    fun createGitHubRepoAndUpload(
        repoName: String,
        isPrivate: Boolean,
        branch: String = "main",
        commitMessage: String? = null
    ) {
        val folderPath = _uiState.value.githubUploadFolderPath ?: return
        val token = settings.value.githubToken
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    operationProgress = OperationProgress(
                        isRunning = true,
                        title = "Erstelle GitHub-Repo...",
                        detail = repoName
                    )
                )
            }
            githubUploader.createRepo(token = token, repoName = repoName, isPrivate = isPrivate)
                .onSuccess { createdRepo ->
                    val owner = createdRepo.full_name.substringBefore("/")
                    val name = createdRepo.name
                    startGitHubFolderUpload(
                        owner = owner,
                        repo = name,
                        branch = branch,
                        commitMessage = commitMessage,
                        folderPathOverride = folderPath
                    )
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            operationProgress = OperationProgress(),
                            snackbarMessage = err.message ?: "Repo-Erstellung fehlgeschlagen"
                        )
                    }
                }
        }
    }

    fun startGitHubFolderUpload(
        owner: String,
        repo: String,
        branch: String = "main",
        commitMessage: String? = null,
        folderPathOverride: String? = null
    ) {
        val folderPath = folderPathOverride ?: _uiState.value.githubUploadFolderPath ?: return
        val token = settings.value.githubToken
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    operationProgress = OperationProgress(
                        isRunning = true,
                        title = "Lade Ordner auf GitHub hoch...",
                        detail = "$owner/$repo ($branch)",
                        progress = 0f
                    )
                )
            }
            githubUploader.uploadFolderRecursively(
                token = token,
                owner = owner,
                repo = repo,
                localFolderPath = folderPath,
                branch = branch,
                commitMessage = commitMessage,
                onProgress = { current, total, statusText ->
                    val frac = if (total > 0) current.toFloat() / total.toFloat() else null
                    _uiState.update {
                        it.copy(
                            operationProgress = OperationProgress(
                                isRunning = true,
                                title = "GitHub Upload ($current/$total)",
                                detail = statusText,
                                progress = frac
                            )
                        )
                    }
                }
            ).onSuccess { res ->
                _uiState.update {
                    it.copy(
                        operationProgress = OperationProgress(),
                        lastGitHubUploadResult = res,
                        snackbarMessage = "${res.uploadedFilesCount} Dateien in ${res.repoFullName} hochgeladen"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        operationProgress = OperationProgress(),
                        snackbarMessage = err.message ?: "GitHub Upload fehlgeschlagen"
                    )
                }
            }
        }
    }

    // Auto-Strukturierer
    fun runSmartOrganizeAnalysis(directoryPath: String? = null) {
        val targetDir = directoryPath ?: _uiState.value.currentDirectoryPath ?: rootStoragePath
        val cfg = settings.value
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    operationProgress = OperationProgress(
                        isRunning = true,
                        title = "Analysiere Ordnerstruktur...",
                        detail = File(targetDir).name
                    )
                )
            }
            val plan = smartOrganizer.generatePlan(
                directoryPath = targetDir,
                aiProvider = cfg.aiProvider,
                aiApiKey = cfg.aiApiKey
            )
            _uiState.update {
                it.copy(
                    operationProgress = OperationProgress(),
                    organizePlan = plan,
                    canUndoOrganize = smartOrganizer.canUndo()
                )
            }
        }
    }

    fun toggleOrganizeMoveSelection(index: Int) {
        val currentPlan = _uiState.value.organizePlan ?: return
        val updatedMoves = currentPlan.moves.mapIndexed { idx, move ->
            if (idx == index) move.copy(selected = !move.selected) else move
        }
        _uiState.update { it.copy(organizePlan = currentPlan.copy(moves = updatedMoves)) }
    }

    fun dismissOrganizePlan() {
        _uiState.update { it.copy(organizePlan = null) }
    }

    fun applyOrganizePlan() {
        val plan = _uiState.value.organizePlan ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    organizePlan = null,
                    operationProgress = OperationProgress(
                        isRunning = true,
                        title = "Strukturiere Dateien...",
                        detail = "${plan.moves.count { it.selected }} Verschiebungen"
                    )
                )
            }
            smartOrganizer.applyPlan(plan)
                .onSuccess { movedCount ->
                    _uiState.update {
                        it.copy(
                            operationProgress = OperationProgress(),
                            canUndoOrganize = smartOrganizer.canUndo(),
                            snackbarMessage = "$movedCount Dateien strukturiert"
                        )
                    }
                    refreshCurrentView()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            operationProgress = OperationProgress(),
                            snackbarMessage = err.message ?: "Strukturierung fehlgeschlagen"
                        )
                    }
                }
        }
    }

    fun undoLastOrganize() {
        viewModelScope.launch {
            smartOrganizer.undoLastOrganize()
                .onSuccess { restored ->
                    _uiState.update {
                        it.copy(
                            canUndoOrganize = smartOrganizer.canUndo(),
                            snackbarMessage = if (restored > 0) "$restored Dateien zurückgelegt" else "Nichts zum Rückgängigmachen"
                        )
                    }
                    refreshCurrentView()
                }
        }
    }

    // Power-Tools: Ordnergrößen, Duplikate, WLAN-Server, Papierkorb, Einstellungen
    fun openFolderSizeAnalyzer(dirPath: String? = null) {
        val target = dirPath ?: _uiState.value.currentDirectoryPath ?: rootStoragePath
        _uiState.update { it.copy(showFolderSizeSheet = true, folderSizeEntries = emptyList()) }
        viewModelScope.launch {
            val entries = powerTools.analyzeFolderSizes(target)
            _uiState.update { it.copy(folderSizeEntries = entries) }
        }
    }

    fun closeFolderSizeAnalyzer() {
        _uiState.update { it.copy(showFolderSizeSheet = false) }
    }

    fun openDuplicateFinder() {
        _uiState.update { it.copy(showDuplicatesSheet = true, duplicateGroups = emptyList()) }
        viewModelScope.launch {
            val groups = powerTools.findDuplicates(rootStoragePath)
            _uiState.update { it.copy(duplicateGroups = groups) }
        }
    }

    fun closeDuplicateFinder() {
        _uiState.update { it.copy(showDuplicatesSheet = false) }
    }

    fun toggleWifiHttpServer() {
        val currentUrl = _uiState.value.wifiServerUrl
        if (currentUrl != null) {
            powerTools.stopHttpServer()
            _uiState.update { it.copy(wifiServerUrl = null, snackbarMessage = "WLAN-Server gestoppt") }
        } else {
            val serveDir = _uiState.value.currentDirectoryPath ?: rootStoragePath
            val url = runCatching { powerTools.startHttpServer(serveDir) }.getOrNull()
            if (url != null) {
                _uiState.update { it.copy(wifiServerUrl = url, snackbarMessage = "WLAN-Server aktiv: $url") }
            } else {
                _uiState.update { it.copy(snackbarMessage = "WLAN-Server konnte nicht gestartet werden") }
            }
        }
    }

    fun saveGitHubConfig(token: String, defaultOwner: String) {
        viewModelScope.launch {
            settingsStore.setGitHubConfig(token, defaultOwner)
            _uiState.update { it.copy(snackbarMessage = "GitHub-Zugangsdaten gespeichert") }
        }
    }

    fun saveAiConfig(provider: AiProviderType, apiKey: String) {
        viewModelScope.launch {
            settingsStore.setAiConfig(provider, apiKey)
            _uiState.update { it.copy(snackbarMessage = "KI-Konfiguration gespeichert") }
        }
    }

    fun setSettingsSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showSettingsSheet = visible) }
    }

    fun setTrashSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showTrashSheet = visible) }
    }

    fun restoreTrashEntry(entry: TrashEntryEntity) {
        viewModelScope.launch {
            repository.restoreFromTrash(entry)
                .onSuccess {
                    _uiState.update { it.copy(snackbarMessage = "Wiederhergestellt: ${entry.fileName}") }
                    refreshCurrentView()
                }
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            repository.emptyTrash()
            _uiState.update { it.copy(snackbarMessage = "Papierkorb geleert") }
            refreshStorage()
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        powerTools.stopHttpServer()
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val appContext = context.applicationContext
                    val db = PocoFilesDatabase.getInstance(appContext)
                    val repo = FileRepository(
                        context = appContext,
                        customOrderDao = db.customOrderDao(),
                        pinnedFolderDao = db.pinnedFolderDao(),
                        trashDao = db.trashDao()
                    )
                    val prefs = SettingsDataStore(appContext)
                    val gh = GitHubFolderUploader()
                    val organizer = SmartOrganizerEngine(appContext, repo)
                    val tools = PowerToolsEngine(appContext, repo)
                    return PocoFilesViewModel(appContext, repo, prefs, gh, organizer, tools) as T
                }
            }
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
        childCount = 0
    )
}
