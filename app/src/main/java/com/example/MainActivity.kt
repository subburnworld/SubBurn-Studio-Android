package com.example

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.StudioPreferences
import com.example.data.local.ThemeMode
import com.example.ui.navigation.SubBurnNavGraph
import com.example.ui.theme.SubBurnStudioTheme
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as SubBurnApplication).container

        setContent {
            val prefs by container.preferencesRepository.preferencesFlow
                .collectAsStateWithLifecycle(initialValue = StudioPreferences())

            val baseContext = LocalContext.current
            val baseConfig = LocalConfiguration.current
            val localizedContext = remember(prefs.appLanguage, baseContext) {
                val locale = Locale.forLanguageTag(prefs.appLanguage.tag)
                val config = Configuration(baseConfig).apply {
                    setLocale(locale)
                    setLayoutDirection(locale)
                }
                val resContext = baseContext.createConfigurationContext(config)
                LocalizedActivityContextWrapper(baseContext, resContext)
            }

            val darkTheme = when (prefs.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalActivityResultRegistryOwner provides this@MainActivity,
                LocalOnBackPressedDispatcherOwner provides this@MainActivity,
            ) {
                SubBurnStudioTheme(darkTheme = darkTheme) {
                    SubBurnNavGraph(container = container, preferences = prefs)
                }
            }
        }
    }
}

private class LocalizedActivityContextWrapper(
    base: Context,
    private val localizedResourcesContext: Context,
) : ContextWrapper(base) {
    override fun getResources(): Resources = localizedResourcesContext.resources
}
