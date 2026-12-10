@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package uk.mahiro.journal

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.Features
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.Person
import uk.mahiro.journal.core.Lang
import uk.mahiro.journal.core.Store
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.ui.AppShell
import uk.mahiro.journal.ui.BreaksAtExtreme
import uk.mahiro.journal.ui.Motion
import uk.mahiro.journal.ui.Nav
import uk.mahiro.journal.ui.OyamaTheme
import uk.mahiro.journal.ui.Screen
import uk.mahiro.journal.ui.Tab
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.screens.DisclaimerScreen
import uk.mahiro.journal.ui.screens.AlertsScreen
import uk.mahiro.journal.ui.screens.OwnUnitScreen
import uk.mahiro.journal.ui.screens.OwnSubstanceScreen
import uk.mahiro.journal.ui.screens.GuideScreen
import uk.mahiro.journal.ui.screens.OwnUnitsScreen
import uk.mahiro.journal.ui.screens.OwnSubstancesScreen
import uk.mahiro.journal.ui.screens.CurveColoursScreen
import uk.mahiro.journal.ui.screens.EmergencyScreen
import uk.mahiro.journal.ui.screens.HistoryScreen
import uk.mahiro.journal.ui.screens.LockAfterScreen
import uk.mahiro.journal.ui.screens.MigrateScreen
import uk.mahiro.journal.ui.screens.AppearanceScreen
import uk.mahiro.journal.ui.screens.LanguageScreen
import uk.mahiro.journal.ui.screens.StructureScreen
import uk.mahiro.journal.ui.screens.LockScreen
import uk.mahiro.journal.ui.screens.EssayScreen
import uk.mahiro.journal.ui.screens.PrivacyScreen
import uk.mahiro.journal.core.Vault
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import uk.mahiro.journal.ui.screens.ProductScreen
import uk.mahiro.journal.ui.screens.MedicinesScreen
import uk.mahiro.journal.ui.screens.FeaturesScreen
import uk.mahiro.journal.ui.screens.JournalScreen
import uk.mahiro.journal.ui.screens.KindScreen
import uk.mahiro.journal.ui.screens.LogScreen
import uk.mahiro.journal.ui.screens.MixScreen
import uk.mahiro.journal.ui.screens.Onboarding
import uk.mahiro.journal.ui.screens.SavedScreen
import uk.mahiro.journal.ui.screens.SearchScreen
import uk.mahiro.journal.ui.screens.SessionScreen
import uk.mahiro.journal.ui.screens.SettingsScreen
import uk.mahiro.journal.ui.screens.SubstanceScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Store.open(applicationContext)
        Features.open(applicationContext)
        Vault.open(applicationContext)
        // The account the app once signed in to is gone; what it kept on the phone goes with it.
        applicationContext.deleteSharedPreferences("account")
        applicationContext.deleteSharedPreferences("watch")
        // A lock that asks again after so long out of sight.
        lifecycle.addObserver(LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) Vault.hidden()
            if (e == Lifecycle.Event.ON_START) Vault.shown()
        })
        setContent { App() }
    }
}

/** What the lock seals, read once it's open. */
private fun openPrivate(context: android.content.Context) {
    Store.openSealed()
    Person.open(context)
    Journal.open(context.filesDir)
}

@Composable
fun App() {
    val context = LocalContext.current.applicationContext
    val dark = when (Store.theme) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    // The bars' icons are the opposite of the page they lie over, whichever theme was chosen here.
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? ComponentActivity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    var ready by remember { mutableStateOf(Catalogue.ready) }
    LaunchedEffect(Unit) {
        if (ready) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val read = { path: String -> context.assets.open(path).bufferedReader().use { it.readText() } }
            Words.speak(Lang.of(Store.langTag) ?: Lang.device(), read)
            if (!Vault.shut) openPrivate(context)
            Catalogue.open(read)
        }
        ready = true
    }
    // With the lock on, the app's own preview among recent apps shows nothing.
    LaunchedEffect(Vault.on) {
        if (android.os.Build.VERSION.SDK_INT >= 33) (view.context as? ComponentActivity)?.setRecentsScreenshotEnabled(!Vault.on)
    }
    OyamaTheme(dark) {
        Surface(Modifier.fillMaxSize(), color = m.surfaceContainer) {
            BreaksAtExtreme {
            Crossfade(ready, animationSpec = Motion.effects(), label = "ready") { open ->
                if (!open) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                else if (Vault.shut) LockScreen {
                    openPrivate(context)
                    Vault.opened()
                }
                else {
                    // Where the reader is outlives a change of language; the pages themselves are drawn again in the new one.
                    val nav = remember { Nav(if (Journal.data.ingestions.isEmpty()) Tab.Search else Tab.Journal) }
                    key(Words.lang) {
                        Crossfade(Store.onboarded, animationSpec = Motion.effects(), label = "intro") { through ->
                            if (!through) Onboarding()
                            else AppShell(nav) { screen ->
                                when (screen) {
                                    Screen.Journal -> JournalScreen()
                                    Screen.Search -> SearchScreen()
                                    is Screen.Mix -> MixScreen(screen.ids)
                                    Screen.Saved -> SavedScreen()
                                    Screen.Settings -> SettingsScreen()
                                    is Screen.Substance -> SubstanceScreen(screen.id)
                                    is Screen.Kind -> KindScreen(screen.id)
                                    is Screen.Structure -> StructureScreen(screen.id)
                                    is Screen.Session -> SessionScreen(screen.id)
                                    is Screen.History -> HistoryScreen(screen.id)
                                    is Screen.Product -> ProductScreen(screen)
                                    is Screen.Log -> LogScreen(screen)
                                    Screen.Emergency -> EmergencyScreen()
                                    is Screen.OwnUnit -> OwnUnitScreen(screen)
                                    is Screen.OwnSubstance -> OwnSubstanceScreen(screen.name)
                                    is Screen.Guide -> GuideScreen(screen.which)
                                    is Screen.SettingsPage -> when (screen.which) {
                                        "medicines" -> MedicinesScreen()
                                        "features" -> FeaturesScreen()
                                        "privacy" -> PrivacyScreen()
                                        "migrate" -> MigrateScreen()
                                        "lock-after" -> LockAfterScreen()
                                        "language" -> LanguageScreen()
                                        "appearance" -> AppearanceScreen()
                                        "essay" -> EssayScreen()
                                        "alerts" -> AlertsScreen()
                                        "units" -> OwnUnitsScreen()
                                        "substances" -> OwnSubstancesScreen()
                                        "colours" -> CurveColoursScreen()
                                        else -> DisclaimerScreen()
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
}
