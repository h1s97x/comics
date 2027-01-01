package com.zenkit.comics.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zenkit.comics.ui.theme.LocalComicsPalette

@Composable
fun ComicsApp(viewModel: ComicsViewModel) {
    val palette = LocalComicsPalette.current
    val shelf by viewModel.shelf.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val openBookId by viewModel.openBookId.collectAsState()
    val reader by viewModel.reader.collectAsState()
    val route by viewModel.route.collectAsState()
    val sourcesState by viewModel.sources.collectAsState()
    val onlineSearch by viewModel.onlineSearch.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    val folderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) viewModel.importTree(uri)
    }
    val archiveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importArchive(uri)
    }
    val sourceFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importSourceFile(uri)
    }
    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) viewModel.exportBackup(uri)
    }
    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importBackup(uri)
    }

    LaunchedEffect(shelf.message) {
        val message = shelf.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeMessage()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        if (openBookId != null) {
            ReaderScreen(
                viewModel = viewModel,
                state = reader,
                settings = settings.reader,
                onBack = { viewModel.closeReader() },
                downloads = downloads,
            )
        } else if (route is AppRoute.Sources) {
            SourcesScreen(
                viewModel = viewModel,
                state = sourcesState,
                onPickFile = {
                    sourceFileLauncher.launch(
                        arrayOf(
                            "application/json",
                            "text/json",
                            "text/plain",
                            "application/octet-stream",
                        ),
                    )
                },
                onBack = { viewModel.closeSources() },
            )
        } else if (route is AppRoute.OnlineSearch) {
            OnlineSearchScreen(
                viewModel = viewModel,
                state = onlineSearch,
                downloads = downloads,
                onBack = { viewModel.closeOnlineSearch() },
            )
        } else {
            ShelfScreen(
                viewModel = viewModel,
                state = shelf,
                settings = settings,
                onImportFolder = { folderLauncher.launch(null) },
                onOpenSources = { viewModel.openSources() },
                onExportBackup = { exportBackupLauncher.launch("zenkit-comics-backup.json") },
                onImportBackup = {
                    importBackupLauncher.launch(
                        arrayOf(
                            "application/json",
                            "text/json",
                            "text/plain",
                            "application/octet-stream",
                        ),
                    )
                },
                onImportArchive = {
                    archiveLauncher.launch(
                        arrayOf(
                            "application/zip",
                            "application/x-cbz",
                            "application/vnd.comicbook+zip",
                            "application/x-zip-compressed",
                            "application/vnd.rar",
                            "application/x-rar-compressed",
                            "application/x-cbr",
                            "application/vnd.comicbook-rar",
                            "application/x-7z-compressed",
                            "application/x-cb7",
                            "application/epub+zip",
                            "application/octet-stream",
                        ),
                    )
                },
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(16.dp),
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = palette.snackbar,
                contentColor = palette.onSnackbar,
            )
        }
    }
}
