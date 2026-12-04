package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.StudioTab
import com.example.ui.StudioViewModel
import com.example.ui.screens.ColabSetupScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.theme.AlhanStudioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AlhanStudioTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    AlhanStudioRoot()
                }
            }
        }
    }
}

@Composable
fun AlhanStudioRoot(
    viewModel: StudioViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    if (uiState.activeTab != StudioTab.STUDIO) {
        BackHandler {
            viewModel.selectTab(StudioTab.STUDIO)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                NavigationBarItem(
                    selected = uiState.activeTab == StudioTab.STUDIO,
                    onClick = { viewModel.selectTab(StudioTab.STUDIO) },
                    modifier = Modifier.testTag("nav_studio"),
                    icon = {
                        Icon(
                            imageVector = if (uiState.activeTab == StudioTab.STUDIO) {
                                Icons.Filled.GraphicEq
                            } else {
                                Icons.Outlined.GraphicEq
                            },
                            contentDescription = stringResource(R.string.tab_studio)
                        )
                    },
                    label = { Text(stringResource(R.string.tab_studio)) }
                )

                NavigationBarItem(
                    selected = uiState.activeTab == StudioTab.HISTORY,
                    onClick = { viewModel.selectTab(StudioTab.HISTORY) },
                    modifier = Modifier.testTag("nav_history"),
                    icon = {
                        BadgedBox(
                            badge = {
                                if (uiState.sessionHistory.isNotEmpty()) {
                                    Badge { Text("${uiState.sessionHistory.size}") }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (uiState.activeTab == StudioTab.HISTORY) {
                                    Icons.Filled.LibraryMusic
                                } else {
                                    Icons.Outlined.LibraryMusic
                                },
                                contentDescription = stringResource(R.string.tab_history)
                            )
                        }
                    },
                    label = { Text(stringResource(R.string.tab_history)) }
                )

                NavigationBarItem(
                    selected = uiState.activeTab == StudioTab.COLAB,
                    onClick = { viewModel.selectTab(StudioTab.COLAB) },
                    modifier = Modifier.testTag("nav_colab"),
                    icon = {
                        Icon(
                            imageVector = if (uiState.activeTab == StudioTab.COLAB) {
                                Icons.Filled.CloudQueue
                            } else {
                                Icons.Outlined.CloudQueue
                            },
                            contentDescription = stringResource(R.string.tab_colab)
                        )
                    },
                    label = { Text(stringResource(R.string.tab_colab)) }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (uiState.activeTab) {
                StudioTab.STUDIO -> StudioScreen(
                    uiState = uiState,
                    playbackState = playbackState,
                    onSelectPreset = viewModel::selectPreset,
                    onUpdateLyrics = viewModel::updateLyrics,
                    onAppendStructureTag = viewModel::appendStructureTag,
                    onUpdateArabicPrompt = viewModel::updateArabicPrompt,
                    onUpdateEnglishPrompt = viewModel::updateEnglishPromptOverride,
                    onUpdateDuration = viewModel::updateDuration,
                    onSelectEngineMode = viewModel::selectEngineMode,
                    onOpenColabSetup = { viewModel.selectTab(StudioTab.COLAB) },
                    onGenerateClick = viewModel::generateMusic,
                    onTogglePlay = viewModel::togglePlayTrack,
                    onSeekFraction = viewModel::seekToFraction,
                    onExportWav = viewModel::exportWav,
                    onExportMidi = viewModel::exportMidi,
                    onExportMp3 = viewModel::exportMp3,
                    onShareTrack = viewModel::shareTrack
                )

                StudioTab.HISTORY -> HistoryScreen(
                    tracks = uiState.sessionHistory,
                    playbackState = playbackState,
                    onTogglePlay = viewModel::togglePlayTrack,
                    onSeekFraction = viewModel::seekToFraction,
                    onExportWav = viewModel::exportWav,
                    onExportMidi = viewModel::exportMidi,
                    onExportMp3 = viewModel::exportMp3,
                    onShareTrack = viewModel::shareTrack,
                    onGoToStudio = { viewModel.selectTab(StudioTab.STUDIO) }
                )

                StudioTab.COLAB -> ColabSetupScreen(
                    uiState = uiState,
                    onUpdateColabUrl = viewModel::updateColabUrl,
                    onTestConnection = viewModel::testColabConnection,
                    onCopySnippetFeedback = {
                        viewModel.showMessage("تم نسخ كود Google Colab إلى الحافظة!")
                    }
                )
            }
        }
    }
}
