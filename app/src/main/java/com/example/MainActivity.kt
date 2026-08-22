package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.MainViewModel
import com.example.ui.components.BiometricLockScreen
import com.example.ui.components.LanguageSelectorBottomSheet
import com.example.ui.components.TranscriptionDetailDialog
import com.example.ui.screens.AudioImportScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.LanguageModelsScreen
import com.example.ui.screens.LiveDictationScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MyApplicationTheme

enum class ScreenTab(
    val title: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    DICTATE("Dictate", Icons.Filled.Mic, Icons.Outlined.Mic, "tab_dictate"),
    IMPORT("Import", Icons.Filled.AudioFile, Icons.Outlined.AudioFile, "tab_import"),
    HISTORY("History", Icons.Filled.History, Icons.Outlined.History, "tab_history"),
    MODELS("Models", Icons.Filled.Language, Icons.Outlined.Language, "tab_models"),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "tab_settings")
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            MyApplicationTheme {
                val isAppUnlocked by viewModel.isAppUnlocked.collectAsStateWithLifecycle()
                val securityPin by viewModel.securityPin.collectAsStateWithLifecycle()

                if (!isAppUnlocked) {
                    BiometricLockScreen(
                        onUnlocked = { viewModel.unlockApp() },
                        correctPin = securityPin
                    )
                } else {
                    MainAppContent(viewModel = viewModel)
                }
            }
        }
    }
}

@Composable
fun MainAppContent(viewModel: MainViewModel) {
    var currentTab by remember { mutableStateOf(ScreenTab.DICTATE) }
    val showLanguagePicker by viewModel.showLanguagePicker.collectAsStateWithLifecycle()
    val inspectedItem by viewModel.inspectedItem.collectAsStateWithLifecycle()
    val languageModels by viewModel.languageModels.collectAsStateWithLifecycle()
    val selectedLangCode by viewModel.selectedLanguageCode.collectAsStateWithLifecycle()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            NavigationBar(
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .testTag("main_bottom_nav"),
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp
            ) {
                ScreenTab.values().forEach { tab ->
                    val isSelected = currentTab == tab
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = { currentTab = tab },
                        icon = {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.title
                            )
                        },
                        label = { Text(text = tab.title, style = MaterialTheme.typography.labelSmall) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        modifier = Modifier.testTag(tab.testTag)
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedContent(
                targetState = currentTab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "ScreenTransition"
            ) { targetScreen ->
                when (targetScreen) {
                    ScreenTab.DICTATE -> LiveDictationScreen(
                        viewModel = viewModel,
                        onNavigateToSettings = { currentTab = ScreenTab.SETTINGS }
                    )
                    ScreenTab.IMPORT -> AudioImportScreen(viewModel = viewModel)
                    ScreenTab.HISTORY -> HistoryScreen(viewModel = viewModel)
                    ScreenTab.MODELS -> LanguageModelsScreen(viewModel = viewModel)
                    ScreenTab.SETTINGS -> SettingsScreen(viewModel = viewModel)
                }
            }
        }
    }

    // Modal Bottom Sheet for Language Picker
    if (showLanguagePicker) {
        LanguageSelectorBottomSheet(
            models = languageModels,
            selectedCode = selectedLangCode,
            onSelectLanguage = { viewModel.selectLanguage(it) },
            onNavigateToModelManager = { currentTab = ScreenTab.MODELS },
            onDismiss = { viewModel.setShowLanguagePicker(false) }
        )
    }

    // Modal Inspection Dialog for a Transcript Item
    inspectedItem?.let { item ->
        TranscriptionDetailDialog(
            item = item,
            onDismiss = { viewModel.closeItemDetail() },
            onSaveEdit = { viewModel.updateTranscription(it) },
            onDelete = { viewModel.deleteTranscription(it) },
            onToggleFavorite = { viewModel.toggleFavorite(it) },
            onCopyText = { /* Toast handled */ },
            onExportTxt = { viewModel.exportToTxt(it) },
            onExportPdf = { viewModel.exportToPdf(it) }
        )
    }
}
