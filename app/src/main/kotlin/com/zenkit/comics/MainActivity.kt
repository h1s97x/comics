package com.zenkit.comics

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.zenkit.comics.domain.ThemeMode
import com.zenkit.comics.ui.ComicsApp
import com.zenkit.comics.ui.ComicsViewModel
import com.zenkit.comics.ui.theme.ComicsTheme

class MainActivity : ComponentActivity() {
    private val viewModel: ComicsViewModel by viewModels {
        viewModelFactory {
            initializer {
                val container = (application as ComicsApplication).container
                ComicsViewModel(
                    repository = container.repository,
                    importer = container.importer,
                    settingsStore = container.settingsStore,
                    imageLoader = container.imageLoader,
                    savedStateHandle = createSavedStateHandle(),
                    sourceRepository = container.sourceRepository,
                    sourceEngine = container.sourceEngine,
                    onlineCache = container.onlineCache,
                    backupService = container.backupService,
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val settings by viewModel.settings.collectAsState()
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            ComicsTheme(darkTheme = darkTheme) {
                ComicsApp(viewModel)
            }
        }
    }

    /** 音量键翻页：仅在阅读页且开启「音量键翻页」时拦截，其余场景交回系统调节音量。 */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && viewModel.handleVolumeKey(event.keyCode)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onStop() {
        super.onStop()
        viewModel.flushProgress()
    }
}
