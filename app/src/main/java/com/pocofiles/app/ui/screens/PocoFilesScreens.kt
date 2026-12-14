package com.pocofiles.app.ui.screens

import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.pocofiles.app.data.local.AiProviderType
import com.pocofiles.app.data.model.FileCategory
import com.pocofiles.app.data.model.FileItem
import com.pocofiles.app.data.model.SortMode
import com.pocofiles.app.ui.components.CompactStorageRingCard
import com.pocofiles.app.ui.components.FileRowCard
import com.pocofiles.app.ui.components.FileThumbnailBadge
import com.pocofiles.app.ui.components.HyperBottomActionBar
import com.pocofiles.app.ui.components.HyperTopBar
import com.pocofiles.app.ui.components.formatFileSize
import com.pocofiles.app.ui.components.formatShortDate
import com.pocofiles.app.ui.theme.LocalHyperColors
import com.pocofiles.app.ui.viewmodel.ClipboardMode
import com.pocofiles.app.ui.viewmodel.PocoFilesViewModel
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PocoFilesMainScreen(
    viewModel: PocoFilesViewModel
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val pinnedFolders by viewModel.pinnedFolders.collectAsState()
    val trashEntries by viewModel.trashEntries.collectAsState()
    val hyperColors = LocalHyperColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showOverflowMenu by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showBatchRenameDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showMoreSelectionSheet by remember { mutableStateOf(false) }

    val inFolderOrCategory = uiState.currentDirectoryPath != null || uiState.activeCategoryFilter != null

    BackHandler(enabled = inFolderOrCategory || uiState.selectedPaths.isNotEmpty() || uiState.isSearchActive) {
        viewModel.navigateUpOrBack()
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            if (inFolderOrCategory) {
                val title = when {
                    uiState.currentDirectoryPath != null -> {
                        val f = File(uiState.currentDirectoryPath!!)
                        if (f.absolutePath == viewModel.rootStoragePath) "Interner Speicher" else f.name
                    }
                    uiState.activeCategoryFilter != null -> uiState.activeCategoryFilter!!.label
                    else -> "PocoFiles"
                }
                HyperTopBar(
                    title = title,
                    canNavigateUp = true,
                    isSearchActive = uiState.isSearchActive,
                    searchQuery = uiState.searchQuery,
                    selectedCount = uiState.selectedPaths.size,
                    onNavigateUp = { viewModel.navigateUpOrBack() },
                    onSearchToggle = { viewModel.toggleSearchActive(it) },
                    onSearchQueryChange = { viewModel.updateSearchQuery(it) },
                    onClearSelection = { viewModel.clearSelection() },
                    onSelectAll = { viewModel.selectAllInCurrentList() },
                    onOpenOverflowMenu = { showOverflowMenu = true }
                )
            } else if (uiState.selectedPaths.isNotEmpty()) {
                HyperTopBar(
                    title = "PocoFiles",
                    canNavigateUp = false,
                    isSearchActive = false,
                    searchQuery = "",
                    selectedCount = uiState.selectedPaths.size,
                    onNavigateUp = {},
                    onSearchToggle = {},
                    onSearchQueryChange = {},
                    onClearSelection = { viewModel.clearSelection() },
                    onSelectAll = { viewModel.selectAllInCurrentList() },
                    onOpenOverflowMenu = { showOverflowMenu = true }
                )
            } else {
                // Feste zwei Haupt-Tabs („Zuletzt“ und „Speicher“) wie bei Xiaomi
                val pagerState = rememberPagerState(initialPage = uiState.currentTab, pageCount = { 2 })
                LaunchedEffect(uiState.currentTab) {
                    if (pagerState.currentPage != uiState.currentTab) {
                        pagerState.animateScrollToPage(uiState.currentTab)
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .statusBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 6.dp, top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TabRow(
                            selectedTabIndex = uiState.currentTab,
                            containerColor = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        ) {
                            Tab(
                                selected = uiState.currentTab == 0,
                                onClick = {
                                    viewModel.selectTab(0)
                                    scope.launch { pagerState.animateScrollToPage(0) }
                                },
                                text = { Text("Zuletzt", style = MaterialTheme.typography.titleMedium) }
                            )
                            Tab(
                                selected = uiState.currentTab == 1,
                                onClick = {
                                    viewModel.selectTab(1)
                                    scope.launch { pagerState.animateScrollToPage(1) }
                                },
                                text = { Text("Speicher", style = MaterialTheme.typography.titleMedium) }
                            )
                        }
                        IconButton(onClick = { viewModel.setSettingsSheetVisible(true) }) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Einstellungen",
                                tint = hyperColors.textPrimary
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = hyperColors.divider)
                }
            }
        },
        bottomBar = {
            HyperBottomActionBar(
                visible = uiState.selectedPaths.isNotEmpty(),
                selectedCount = uiState.selectedPaths.size,
                onShare = { viewModel.shareSelected() },
                onMove = { viewModel.stageClipboard(ClipboardMode.MOVE) },
                onCopy = { viewModel.stageClipboard(ClipboardMode.COPY) },
                onRename = {
                    if (uiState.selectedPaths.size == 1) showRenameDialog = true
                    else showBatchRenameDialog = true
                },
                onDelete = { showDeleteConfirmDialog = true },
                onMore = { showMoreSelectionSheet = true }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (inFolderOrCategory) {
                FolderAndCategoryListView(
                    viewModel = viewModel,
                    files = viewModel.getFilteredVisibleFiles(),
                    selectedPaths = uiState.selectedPaths,
                    sortMode = settings.sortMode,
                    isDragMode = settings.sortMode == SortMode.CUSTOM && uiState.currentDirectoryPath != null
                )
            } else {
                val pagerState = rememberPagerState(initialPage = uiState.currentTab, pageCount = { 2 })
                LaunchedEffect(pagerState.currentPage) {
                    if (pagerState.currentPage != uiState.currentTab) {
                        viewModel.selectTab(pagerState.currentPage)
                    }
                }
                LaunchedEffect(uiState.currentTab) {
                    if (pagerState.currentPage != uiState.currentTab) {
                        pagerState.animateScrollToPage(uiState.currentTab)
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    when (page) {
                        0 -> RecentVisualTabContent(
                            recentFiles = uiState.recentFiles,
                            selectedPaths = uiState.selectedPaths,
                            onItemClick = { viewModel.openFileItem(it) },
                            onItemLongPress = { viewModel.toggleSelection(it.path) }
                        )
                        else -> StorageHomeTabContent(
                            viewModel = viewModel,
                            breakdown = uiState.storageBreakdown,
                            pinnedFolders = pinnedFolders,
                            clipboardActive = uiState.clipboard.paths.isNotEmpty(),
                            canUndoOrganize = uiState.canUndoOrganize
                        )
                    }
                }
            }

            // Laufender Fortschritts-Overlay
            if (uiState.operationProgress.isRunning) {
                Surface(
                    color = hyperColors.cardElevated,
                    shape = MaterialTheme.shapes.medium,
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(12.dp)
                        .fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = uiState.operationProgress.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = hyperColors.textPrimary
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = uiState.operationProgress.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = hyperColors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        val prog = uiState.operationProgress.progress
                        if (prog != null) {
                            LinearProgressIndicator(
                                progress = { prog.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            // Overflow Menü
            DropdownMenu(
                expanded = showOverflowMenu,
                onDismissRequest = { showOverflowMenu = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Neuer Ordner") },
                    leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                    onClick = {
                        showOverflowMenu = false
                        showNewFolderDialog = true
                    }
                )
                DropdownMenuItem(
                    text = { Text("Neue Textdatei") },
                    leadingIcon = { Icon(Icons.Rounded.FileCopy, null) },
                    onClick = {
                        showOverflowMenu = false
                        showNewFileDialog = true
                    }
                )
                if (uiState.clipboard.paths.isNotEmpty()) {
                    DropdownMenuItem(
                        text = { Text("Hier einfügen (${uiState.clipboard.paths.size})") },
                        onClick = {
                            showOverflowMenu = false
                            viewModel.pasteClipboard()
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Auto-Strukturierer (Vorschau)") },
                    leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null) },
                    onClick = {
                        showOverflowMenu = false
                        viewModel.runSmartOrganizeAnalysis()
                    }
                )
                if (uiState.canUndoOrganize) {
                    DropdownMenuItem(
                        text = { Text("Strukturierung rückgängig") },
                        leadingIcon = { Icon(Icons.Rounded.Undo, null) },
                        onClick = {
                            showOverflowMenu = false
                            viewModel.undoLastOrganize()
                        }
                    )
                }
                if (uiState.currentDirectoryPath != null) {
                    DropdownMenuItem(
                        text = { Text("Ordner auf GitHub hochladen") },
                        leadingIcon = { Icon(Icons.Rounded.CloudUpload, null) },
                        onClick = {
                            showOverflowMenu = false
                            viewModel.openGitHubUploadForFolder(uiState.currentDirectoryPath)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Ordner anpinnen") },
                        leadingIcon = { Icon(Icons.Rounded.PushPin, null) },
                        onClick = {
                            showOverflowMenu = false
                            viewModel.pinSelectedFolder()
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Sortierung: ${settings.sortMode.label}") },
                    leadingIcon = { Icon(Icons.Rounded.Sort, null) },
                    onClick = {
                        showOverflowMenu = false
                        val modes = SortMode.entries
                        val nextMode = modes[(modes.indexOf(settings.sortMode) + 1) % modes.size]
                        viewModel.setSortMode(nextMode)
                    }
                )
                DropdownMenuItem(
                    text = { Text("Ordnergrößen analysieren") },
                    leadingIcon = { Icon(Icons.Rounded.DonutLarge, null) },
                    onClick = {
                        showOverflowMenu = false
                        viewModel.openFolderSizeAnalyzer()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Duplikate finden") },
                    onClick = {
                        showOverflowMenu = false
                        viewModel.openDuplicateFinder()
                    }
                )
                DropdownMenuItem(
                    text = { Text(if (uiState.wifiServerUrl != null) "WLAN-Server stoppen" else "WLAN-HTTP-Server starten") },
                    leadingIcon = { Icon(Icons.Rounded.Wifi, null) },
                    onClick = {
                        showOverflowMenu = false
                        viewModel.toggleWifiHttpServer()
                    }
                )
            }
        }
    }

    // Dialoge
    if (showNewFolderDialog) {
        SingleInputDialog(
            title = "Neuer Ordner",
            label = "Ordnername",
            confirmText = "Erstellen",
            onDismiss = { showNewFolderDialog = false },
            onConfirm = {
                viewModel.createFolder(it)
                showNewFolderDialog = false
            }
        )
    }

    if (showNewFileDialog) {
        SingleInputDialog(
            title = "Neue Datei",
            label = "Dateiname (z. B. notes.md)",
            confirmText = "Anlegen",
            onDismiss = { showNewFileDialog = false },
            onConfirm = {
                viewModel.createFile(it)
                showNewFileDialog = false
            }
        )
    }

    if (showRenameDialog) {
        val currentName = uiState.selectedPaths.firstOrNull()?.let { File(it).name }.orEmpty()
        SingleInputDialog(
            title = "Umbenennen",
            label = "Neuer Name",
            initialValue = currentName,
            confirmText = "Speichern",
            onDismiss = { showRenameDialog = false },
            onConfirm = {
                viewModel.renameSingleSelected(it)
                showRenameDialog = false
            }
        )
    }

    if (showBatchRenameDialog) {
        SingleInputDialog(
            title = "Stapel-Umbenennen (${uiState.selectedPaths.size})",
            label = "Präfix (z. B. Projekt)",
            confirmText = "Umbenennen",
            onDismiss = { showBatchRenameDialog = false },
            onConfirm = {
                viewModel.batchRenameSelected(it)
                showBatchRenameDialog = false
            }
        )
    }

    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = { Text("Auswahl löschen?") },
            text = {
                Text(
                    if (settings.useTrashBin)
                        "${uiState.selectedPaths.size} Elemente in den Papierkorb verschieben?"
                    else
                        "${uiState.selectedPaths.size} Elemente endgültig löschen?"
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.deleteSelected()
                    showDeleteConfirmDialog = false
                }) { Text("Löschen") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) { Text("Abbrechen") }
            }
        )
    }

    // Weitere Aktionen aus Auswahl-Leiste
    if (showMoreSelectionSheet) {
        ModalBottomSheet(onDismissRequest = { showMoreSelectionSheet = false }) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Weitere Aktionen", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                ListActionRow("Als ZIP packen", Icons.Rounded.FolderZip) {
                    showMoreSelectionSheet = false
                    viewModel.zipSelected()
                }
                val firstPath = uiState.selectedPaths.firstOrNull()
                val firstFile = firstPath?.let { File(it) }
                if (firstFile != null && firstFile.isFile && firstFile.extension.equals("zip", true)) {
                    ListActionRow("ZIP entpacken & öffnen", Icons.Rounded.FolderZip) {
                        showMoreSelectionSheet = false
                        viewModel.extractZipFile(firstFile.toItem(), openExtractedFolder = true)
                    }
                }
                if (firstFile != null && firstFile.isDirectory) {
                    ListActionRow("Ordner auf GitHub hochladen", Icons.Rounded.CloudUpload) {
                        showMoreSelectionSheet = false
                        viewModel.openGitHubUploadForFolder(firstFile.absolutePath)
                    }
                }
                if (firstFile != null) {
                    ListActionRow("Details & MD5/SHA-256", Icons.Rounded.InsertDriveFile) {
                        showMoreSelectionSheet = false
                        viewModel.openDetailsSheet(firstFile.toItem())
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Auto-Strukturierer Vorschau-Dialog
    uiState.organizePlan?.let { plan ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissOrganizePlan() },
            title = { Text("Auto-Strukturierer Vorschau") },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = plan.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = hyperColors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.height(280.dp)) {
                        itemsIndexed(plan.moves) { idx, move ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.toggleOrganizeMoveSelection(idx) }
                                    .padding(vertical = 4.dp)
                            ) {
                                Checkbox(
                                    checked = move.selected,
                                    onCheckedChange = { viewModel.toggleOrganizeMoveSelection(idx) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = move.fileName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "-> ${move.suggestedSubFolder} (${move.reason})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = hyperColors.textSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.applyOrganizePlan() }) {
                    Text("Ausführen (${plan.moves.count { it.selected }})")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissOrganizePlan() }) {
                    Text("Abbrechen")
                }
            }
        )
    }

    // GitHub Folder Uploader Sheet
    uiState.githubUploadFolderPath?.let { folderPath ->
        GitHubUploadSheet(
            viewModel = viewModel,
            folderPath = folderPath,
            token = settings.githubToken,
            defaultOwner = settings.githubDefaultOwner,
            repos = uiState.githubRepos,
            isLoadingRepos = uiState.isLoadingRepos,
            uploadResult = uiState.lastGitHubUploadResult,
            onDismiss = { viewModel.closeGitHubUpload() }
        )
    }

    // Details Sheet (inkl. MD5/SHA-256)
    uiState.inspectedFileForDetails?.let { detailItem ->
        val ctx = LocalContext.current
        AlertDialog(
            onDismissRequest = { viewModel.closeDetailsSheet() },
            title = { Text("Eigenschaften", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Name: ${detailItem.name}", style = MaterialTheme.typography.bodyMedium)
                    Text("Pfad: ${detailItem.path}", style = MaterialTheme.typography.bodySmall, color = hyperColors.textSecondary)
                    Text("Größe: ${formatFileSize(ctx, detailItem.sizeBytes)}", style = MaterialTheme.typography.bodyMedium)
                    Text("Geändert: ${formatShortDate(detailItem.lastModifiedMs)}", style = MaterialTheme.typography.bodyMedium)
                    if (!detailItem.isDirectory) {
                        Text(
                            text = "MD5: ${uiState.detailsHashes.first.ifBlank { "Berechne..." }}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                        )
                        Text(
                            text = "SHA-256: ${uiState.detailsHashes.second.ifBlank { "Berechne..." }}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.closeDetailsSheet() }) { Text("OK") }
            }
        )
    }

    // Code-Editor
    uiState.openedCodeFile?.let { codeItem ->
        CodeEditorDialog(
            fileItem = codeItem,
            onSave = { content -> viewModel.saveCodeFileContent(codeItem.path, content) },
            onDismiss = { viewModel.closeCodeEditor() }
        )
    }

    // Bild- / Video- / Audio-Viewer
    uiState.openedMediaFile?.let { mediaItem ->
        MediaViewerDialog(
            fileItem = mediaItem,
            onDismiss = { viewModel.closeMediaViewer() }
        )
    }

    // APK-Inspektor
    uiState.inspectedApk?.let { apkInfo ->
        val ctx = LocalContext.current
        AlertDialog(
            onDismissRequest = { viewModel.closeApkInspector() },
            title = { Text(apkInfo.appName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Paket: ${apkInfo.packageName}", style = MaterialTheme.typography.bodyMedium)
                    Text("Version: ${apkInfo.versionName} (${apkInfo.versionCode})", style = MaterialTheme.typography.bodyMedium)
                    Text("Größe: ${formatFileSize(ctx, apkInfo.fileSizeBytes)}", style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.installApk(apkInfo.apkPath)
                    viewModel.closeApkInspector()
                }) { Text("Installieren") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        viewModel.backupApk(apkInfo.apkPath)
                        viewModel.closeApkInspector()
                    }) { Text("Backup") }
                    TextButton(onClick = { viewModel.closeApkInspector() }) { Text("Schließen") }
                }
            }
        )
    }

    // Ordnergrößen-Analysator Sheet
    if (uiState.showFolderSizeSheet) {
        val ctx = LocalContext.current
        ModalBottomSheet(onDismissRequest = { viewModel.closeFolderSizeAnalyzer() }) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Ordnergrößen-Analysator", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.height(320.dp)) {
                    items(uiState.folderSizeEntries) { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.closeFolderSizeAnalyzer()
                                    viewModel.openFolder(entry.folderPath)
                                }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.folderName, style = MaterialTheme.typography.titleSmall)
                                Text("${entry.itemCount} Dateien", style = MaterialTheme.typography.bodySmall, color = hyperColors.textSecondary)
                            }
                            Text(
                                text = formatFileSize(ctx, entry.sizeBytes),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }

    // Duplikat-Finder Sheet
    if (uiState.showDuplicatesSheet) {
        val ctx = LocalContext.current
        ModalBottomSheet(onDismissRequest = { viewModel.closeDuplicateFinder() }) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Duplikate (SHA-256)", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                if (uiState.duplicateGroups.isEmpty()) {
                    Text("Keine Duplikate gefunden oder Scan läuft...", style = MaterialTheme.typography.bodyMedium, color = hyperColors.textSecondary)
                } else {
                    LazyColumn(modifier = Modifier.height(340.dp)) {
                        items(uiState.duplicateGroups) { grp ->
                            Surface(
                                color = hyperColors.cardElevated,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = "${grp.files.size}x identisch • je ${formatFileSize(ctx, grp.fileSizeBytes)}",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    grp.files.forEach { f ->
                                        Text(
                                            text = f.path,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = hyperColors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Papierkorb Sheet
    if (uiState.showTrashSheet) {
        ModalBottomSheet(onDismissRequest = { viewModel.setTrashSheetVisible(false) }) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Papierkorb (${trashEntries.size})", style = MaterialTheme.typography.titleMedium)
                    if (trashEntries.isNotEmpty()) {
                        TextButton(onClick = { viewModel.emptyTrash() }) {
                            Text("Leeren")
                        }
                    }
                }
                LazyColumn(modifier = Modifier.height(300.dp)) {
                    items(trashEntries) { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(entry.originalPath, style = MaterialTheme.typography.bodySmall, color = hyperColors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { viewModel.restoreTrashEntry(entry) }) {
                                Icon(Icons.Rounded.RestoreFromTrash, contentDescription = "Wiederherstellen")
                            }
                        }
                    }
                }
            }
        }
    }

    // Einstellungen Sheet (GitHub Token, KI-API-Key, Versteckte Dateien, Papierkorb)
    if (uiState.showSettingsSheet) {
        SettingsBottomSheet(
            viewModel = viewModel,
            showHidden = settings.showHiddenFiles,
            useTrash = settings.useTrashBin,
            githubToken = settings.githubToken,
            githubOwner = settings.githubDefaultOwner,
            aiProvider = settings.aiProvider,
            aiApiKey = settings.aiApiKey,
            wifiServerUrl = uiState.wifiServerUrl,
            onDismiss = { viewModel.setSettingsSheetVisible(false) }
        )
    }
}

/**
 * Kompakter „Speicher“-Tab: Speicher-Ring, 2x3 Kategorien-Raster, angepinnte Ordner & erster Ordner-Einstieg.
 */
@Composable
private fun StorageHomeTabContent(
    viewModel: PocoFilesViewModel,
    breakdown: com.pocofiles.app.data.model.StorageBreakdown?,
    pinnedFolders: List<com.pocofiles.app.data.local.PinnedFolderEntity>,
    clipboardActive: Boolean,
    canUndoOrganize: Boolean
) {
    val hyperColors = LocalHyperColors.current

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "storage_ring") {
            CompactStorageRingCard(breakdown = breakdown)
        }

        if (clipboardActive) {
            item(key = "clipboard_paste_banner") {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Elemente in Zwischenablage",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Button(
                            onClick = { viewModel.pasteClipboard(viewModel.rootStoragePath) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text("Hier einfügen", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // Festes, kompaktes 2x3 Kategorien-Raster
        item(key = "categories_2x3") {
            val categories = listOf(
                Triple(FileCategory.IMAGES, Icons.Rounded.Image, hyperColors.photosColor),
                Triple(FileCategory.VIDEOS, Icons.Rounded.VideoFile, hyperColors.videosColor),
                Triple(FileCategory.AUDIO, Icons.Rounded.AudioFile, hyperColors.audioColor),
                Triple(FileCategory.DOCUMENTS, Icons.Rounded.Description, hyperColors.docsColor),
                Triple(FileCategory.APKS, Icons.Rounded.Android, hyperColors.apksColor),
                Triple(FileCategory.ARCHIVES, Icons.Rounded.Archive, hyperColors.archivesColor)
            )

            Surface(
                color = hyperColors.cardBackground,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (row in 0..1) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (col in 0..2) {
                                val (cat, icon, tint) = categories[row * 3 + col]
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { viewModel.openCategory(cat) }
                                        .padding(vertical = 6.dp, horizontal = 4.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(tint.copy(alpha = 0.14f))
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = cat.label,
                                            tint = tint,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = cat.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = hyperColors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Angepinnte Ordner (falls vorhanden)
        if (pinnedFolders.isNotEmpty()) {
            item(key = "pinned_section") {
                Surface(
                    color = hyperColors.cardBackground,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Angepinnt",
                            style = MaterialTheme.typography.labelLarge,
                            color = hyperColors.textSecondary
                        )
                        pinnedFolders.forEach { pinned ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { viewModel.openFolder(pinned.folderPath) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = pinned.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = hyperColors.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { viewModel.unpinFolder(pinned.folderPath) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text("Lösen", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Erster direkter Ordner-Einstieg auf den internen Speicher
        item(key = "primary_storage_folder") {
            Surface(
                color = hyperColors.cardBackground,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { viewModel.openFolder(viewModel.rootStoragePath) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(hyperColors.folderYellow.copy(alpha = 0.16f))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = hyperColors.folderYellow,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Interner Speicher",
                            style = MaterialTheme.typography.titleSmall,
                            color = hyperColors.textPrimary
                        )
                        Text(
                            text = viewModel.rootStoragePath,
                            style = MaterialTheme.typography.bodySmall,
                            color = hyperColors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (canUndoOrganize) {
                        TextButton(onClick = { viewModel.undoLastOrganize() }) {
                            Text("Undo", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Visueller „Zuletzt“-Tab: Gruppiert nach „Heute“, „Gestern“ und „Älter“ mit Bild-/Video-Vorschaukarten.
 */
@Composable
private fun RecentVisualTabContent(
    recentFiles: List<FileItem>,
    selectedPaths: Set<String>,
    onItemClick: (FileItem) -> Unit,
    onItemLongPress: (FileItem) -> Unit
) {
    val context = LocalContext.current
    val hyperColors = LocalHyperColors.current

    val now = Calendar.getInstance()
    val todayKey = now.get(Calendar.YEAR) * 1000 + now.get(Calendar.DAY_OF_YEAR)
    val yesterdayKey = todayKey - 1

    fun dayBucket(ms: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = ms }
        val key = cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
        return when (key) {
            todayKey -> "Heute"
            yesterdayKey -> "Gestern"
            else -> "Älter"
        }
    }

    val grouped = remember(recentFiles) {
        recentFiles.groupBy { dayBucket(it.lastModifiedMs) }
    }
    val sections = listOf("Heute", "Gestern", "Älter").filter { grouped[it]?.isNotEmpty() == true }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        sections.forEach { sectionTitle ->
            val itemsInSection = grouped[sectionTitle].orEmpty()
            val mediaCards = itemsInSection.filter {
                it.category == FileCategory.IMAGES || it.category == FileCategory.VIDEOS
            }
            val otherItems = itemsInSection.filterNot {
                it.category == FileCategory.IMAGES || it.category == FileCategory.VIDEOS
            }

            item(key = "header_$sectionTitle") {
                Text(
                    text = sectionTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = hyperColors.textSecondary,
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                )
            }

            if (mediaCards.isNotEmpty()) {
                item(key = "visual_grid_$sectionTitle") {
                    val rows = mediaCards.chunked(3)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        rows.forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rowItems.forEach { mediaItem ->
                                    val isSel = selectedPaths.contains(mediaItem.path)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(92.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(hyperColors.cardBackground)
                                            .clickable { onItemClick(mediaItem) }
                                    ) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context)
                                                .data(File(mediaItem.path))
                                                .size(260, 220)
                                                .crossfade(100)
                                                .build(),
                                            contentDescription = mediaItem.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (mediaItem.category == FileCategory.VIDEOS) {
                                            Surface(
                                                color = Color.Black.copy(alpha = 0.65f),
                                                shape = RoundedCornerShape(6.dp),
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(4.dp)
                                            ) {
                                                Text(
                                                    text = "VIDEO",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        if (isSel) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                                            )
                                        }
                                    }
                                }
                                repeat(3 - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            items(otherItems, key = { it.path }) { item ->
                FileRowCard(
                    item = item,
                    isSelected = selectedPaths.contains(item.path),
                    isSelectionMode = selectedPaths.isNotEmpty(),
                    isDragMode = false,
                    onClick = { onItemClick(item) },
                    onLongPress = { onItemLongPress(item) },
                    onToggleSelect = { onItemLongPress(item) }
                )
            }
        }
    }
}

@Composable
private fun FolderAndCategoryListView(
    viewModel: PocoFilesViewModel,
    files: List<FileItem>,
    selectedPaths: Set<String>,
    sortMode: SortMode,
    isDragMode: Boolean
) {
    val hyperColors = LocalHyperColors.current
    var dragFromIndex by remember { mutableStateOf<Int?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "sort_status_bar") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${files.size} Elemente • ${sortMode.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = hyperColors.textSecondary
                )
                Row {
                    TextButton(
                        onClick = { viewModel.toggleSortAscending() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("Richtung", style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(
                        onClick = { viewModel.runSmartOrganizeAnalysis() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("Strukturieren", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        itemsIndexed(files, key = { _, item -> item.path }) { index, item ->
            FileRowCard(
                item = item,
                isSelected = selectedPaths.contains(item.path),
                isSelectionMode = selectedPaths.isNotEmpty(),
                isDragMode = isDragMode,
                onClick = { viewModel.openFileItem(item) },
                onLongPress = { viewModel.toggleSelection(item.path) },
                onToggleSelect = { viewModel.toggleSelection(item.path) },
                onDragStart = { dragFromIndex = index },
                onDragDelta = { deltaFloat ->
                    val startIdx = dragFromIndex ?: index
                    val targetIdx = (startIdx + deltaFloat.toInt()).coerceIn(0, (files.size - 1).coerceAtLeast(0))
                    if (targetIdx != startIdx) {
                        viewModel.reorderCustomItems(startIdx, targetIdx)
                        dragFromIndex = targetIdx
                    }
                },
                onDragEnd = { dragFromIndex = null }
            )
        }
    }
}

@Composable
private fun SingleInputDialog(
    title: String,
    label: String,
    initialValue: String = "",
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(text) }) { Text(confirmText) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}

@Composable
private fun ListActionRow(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.width(12.dp))
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GitHubUploadSheet(
    viewModel: PocoFilesViewModel,
    folderPath: String,
    token: String,
    defaultOwner: String,
    repos: List<com.pocofiles.app.data.github.GitHubRepoSummary>,
    isLoadingRepos: Boolean,
    uploadResult: com.pocofiles.app.data.github.GitHubUploadResult?,
    onDismiss: () -> Unit
) {
    val folderFile = remember(folderPath) { File(folderPath) }
    var newRepoName by remember { mutableStateOf(folderFile.name.replace(Regex("[^a-zA-Z0-9._-]"), "-")) }
    var createNewRepo by remember { mutableStateOf(repos.isEmpty()) }
    var isPrivate by remember { mutableStateOf(true) }
    var branch by remember { mutableStateOf("main") }
    var commitMsg by remember { mutableStateOf("Upload '${folderFile.name}' via PocoFiles") }
    var selectedRepo by remember(repos) { mutableStateOf(repos.firstOrNull()) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Auf GitHub hochladen", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Ordner: ${folderFile.absolutePath}",
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (token.isBlank()) {
                Text(
                    text = "Bitte zuerst in den Einstellungen einen GitHub Personal Access Token hinterlegen.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            } else if (uploadResult != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Upload erfolgreich!", style = MaterialTheme.typography.titleSmall)
                        Text("Repo: ${uploadResult.repoFullName}", style = MaterialTheme.typography.bodySmall)
                        Text("Dateien: ${uploadResult.uploadedFilesCount}", style = MaterialTheme.typography.bodySmall)
                        Text("Commit: ${uploadResult.commitSha.take(8)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { createNewRepo = false },
                        modifier = Modifier.weight(1f)
                    ) { Text("Bestehendes Repo") }
                    OutlinedButton(
                        onClick = { createNewRepo = true },
                        modifier = Modifier.weight(1f)
                    ) { Text("Neues Repo") }
                }

                if (createNewRepo) {
                    OutlinedTextField(
                        value = newRepoName,
                        onValueChange = { newRepoName = it },
                        label = { Text("Neuer Repository-Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Privates Repository", modifier = Modifier.weight(1f))
                        Switch(checked = isPrivate, onCheckedChange = { isPrivate = it })
                    }
                } else {
                    if (isLoadingRepos) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        LazyColumn(modifier = Modifier.height(120.dp)) {
                            items(repos) { repo ->
                                val active = selectedRepo?.full_name == repo.full_name
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                        .clickable {
                                            selectedRepo = repo
                                            branch = repo.default_branch.ifBlank { "main" }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(repo.full_name, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = branch,
                    onValueChange = { branch = it },
                    label = { Text("Branch") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = commitMsg,
                    onValueChange = { commitMsg = it },
                    label = { Text("Commit-Nachricht") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        if (createNewRepo) {
                            viewModel.createGitHubRepoAndUpload(
                                repoName = newRepoName,
                                isPrivate = isPrivate,
                                branch = branch,
                                commitMessage = commitMsg
                            )
                        } else {
                            val chosen = selectedRepo ?: return@Button
                            val owner = chosen.full_name.substringBefore("/").ifBlank { defaultOwner }
                            viewModel.startGitHubFolderUpload(
                                owner = owner,
                                repo = chosen.name,
                                branch = branch,
                                commitMessage = commitMsg
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Ordner rekursiv hochladen")
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CodeEditorDialog(
    fileItem: FileItem,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var content by remember(fileItem.path) { mutableStateOf("") }
    LaunchedEffect(fileItem.path) {
        content = withContext(Dispatchers.IO) {
            runCatching { File(fileItem.path).readText(Charsets.UTF_8) }.getOrDefault("")
        }
    }
    val lines = remember(content) { content.lines().size.coerceAtLeast(1) }
    val lineNumbersText = remember(lines) { (1..lines).joinToString("\n") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(fileItem.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconButton(onClick = { onSave(content) }) {
                    Icon(Icons.Rounded.Save, contentDescription = "Speichern")
                }
            }
        },
        text = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
            ) {
                Text(
                    text = lineNumbersText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                    color = LocalHyperColors.current.textSecondary,
                    modifier = Modifier.padding(top = 10.dp, end = 6.dp)
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                    modifier = Modifier.fillMaxSize()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(content); onDismiss() }) { Text("Speichern & Schließen") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Schließen") }
        }
    )
}

@Composable
private fun MediaViewerDialog(
    fileItem: FileItem,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(fileItem.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp)
                    .background(Color.Black, RoundedCornerShape(12.dp))
            ) {
                if (fileItem.category == FileCategory.VIDEOS || fileItem.category == FileCategory.AUDIO) {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                val controller = MediaController(ctx)
                                controller.setAnchorView(this)
                                setMediaController(controller)
                                setVideoURI(Uri.fromFile(File(fileItem.path)))
                                start()
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(File(fileItem.path))
                            .crossfade(150)
                            .build(),
                        contentDescription = fileItem.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .pointerInput(Unit) {
                                detectTransformGestures { _, _, zoom, _ ->
                                    scale = (scale * zoom).coerceIn(1f, 5f)
                                }
                            }
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Schließen") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsBottomSheet(
    viewModel: PocoFilesViewModel,
    showHidden: Boolean,
    useTrash: Boolean,
    githubToken: String,
    githubOwner: String,
    aiProvider: AiProviderType,
    aiApiKey: String,
    wifiServerUrl: String?,
    onDismiss: () -> Unit
) {
    var ghTokenInput by remember(githubToken) { mutableStateOf(githubToken) }
    var ghOwnerInput by remember(githubOwner) { mutableStateOf(githubOwner) }
    var selectedAi by remember(aiProvider) { mutableStateOf(aiProvider) }
    var aiKeyInput by remember(aiApiKey) { mutableStateOf(aiApiKey) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            item {
                Text("PocoFiles Einstellungen", style = MaterialTheme.typography.titleMedium)
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Versteckte Dateien anzeigen (.)", modifier = Modifier.weight(1f))
                    Switch(checked = showHidden, onCheckedChange = { viewModel.toggleShowHiddenFiles(it) })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Papierkorb (.pocofiles_trash) nutzen", modifier = Modifier.weight(1f))
                    Switch(checked = useTrash, onCheckedChange = { viewModel.toggleUseTrashBin(it) })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            viewModel.setTrashSheetVisible(true)
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Papierkorb") }
                    OutlinedButton(
                        onClick = { viewModel.toggleWifiHttpServer() },
                        modifier = Modifier.weight(1f)
                    ) { Text(if (wifiServerUrl != null) "WLAN aus" else "WLAN-Server") }
                }
                if (wifiServerUrl != null) {
                    Text("Aktiv: $wifiServerUrl", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            item {
                HorizontalDivider()
                Text("GitHub Ordner-Upload", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = ghTokenInput,
                    onValueChange = { ghTokenInput = it },
                    label = { Text("GitHub Personal Access Token") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ghOwnerInput,
                    onValueChange = { ghOwnerInput = it },
                    label = { Text("Standard-Owner / Username (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.saveGitHubConfig(ghTokenInput, ghOwnerInput) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("GitHub-Daten speichern") }
            }
            item {
                HorizontalDivider()
                Text("Auto-Strukturierer KI (optional)", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AiProviderType.entries.forEach { prov ->
                        TextButton(onClick = { selectedAi = prov }) {
                            Icon(
                                imageVector = if (selectedAi == prov) Icons.Rounded.Check else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(prov.label)
                        }
                    }
                }
                OutlinedTextField(
                    value = aiKeyInput,
                    onValueChange = { aiKeyInput = it },
                    label = { Text("${selectedAi.label} API-Key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.saveAiConfig(selectedAi, aiKeyInput) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("KI-Key speichern") }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

private fun File.toItem(): FileItem {
    val ext = if (isDirectory) "" else extension.lowercase()
    return FileItem(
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
