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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.mahiro.journal.core.Boot
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.Features
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.Person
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
import uk.mahiro.journal.ui.screens.ShadeScreen
import uk.mahiro.journal.ui.screens.AlertsScreen
import uk.mahiro.journal.ui.screens.OwnUnitScreen
import uk.mahiro.journal.ui.screens.OwnSubstanceScreen
import uk.mahiro.journal.ui.screens.SaferScreen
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
        Boot.settingsAgain(applicationContext)
        // The account the app once signed in to is gone; what it kept on the phone goes with it.
        applicationContext.deleteSharedPreferences("account")
        applicationContext.deleteSharedPreferences("watch")
        // A lock that asks again after so long out of sight.
        lifecycle.addObserver(LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) Vault.hidden()
            if (e == Lifecycle.Event.ON_START) Vault.shown()
        })
        // Made again, it has the intent it was first opened with, which has been followed already.
        if (savedInstanceState == null) uk.mahiro.journal.outside.Arrive.take(intent)
        // The session going on, outside the app: worked out again whenever the journal, the lock,
        // the language or the feature changes, a moment after the last change.
        lifecycleScope.launch {
            snapshotFlow { listOf(Journal.data, Features.on(uk.mahiro.journal.outside.LiveUpdate.FEATURE), Vault.on, Vault.shut, Words.lang, Store.theme) }
                .collectLatest {
                    delay(400)
                    withContext(Dispatchers.Default) {
                        runCatching { uk.mahiro.journal.outside.LiveUpdate.refresh(applicationContext) }
                        runCatching { uk.mahiro.journal.outside.Widgets.previews(applicationContext) }
                    }
                }
        }
        setContent { App() }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        uk.mahiro.journal.outside.Arrive.take(intent)
    }

    override fun onStart() {
        super.onStart()
        // A notification allowed or forbidden in the phone's settings while the app was away.
        lifecycleScope.launch(Dispatchers.Default) { runCatching { uk.mahiro.journal.outside.LiveUpdate.refresh(applicationContext) } }
    }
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
        withContext(Dispatchers.IO) { Boot.all(context) }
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
                    Boot.openPrivate(context)
                    Vault.opened()
                }
                else {
                    // Where the reader is outlives the phone being turned, and a change of language; in a new one the pages themselves are drawn again.
                    val nav = rememberSaveable(saver = Nav.Saver) { Nav(if (Journal.data.ingestions.isEmpty()) Tab.Search else Tab.Journal) }
                    // Where a widget or a notification asked the app to open, once it's through the intro.
                    LaunchedEffect(uk.mahiro.journal.outside.Arrive.pending, Store.onboarded) {
                        if (Store.onboarded) uk.mahiro.journal.outside.Arrive.go(nav)
                    }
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
                                    is Screen.Guide -> SaferScreen(screen.which)
                                    is Screen.SettingsPage -> when (screen.which) {
                                        "medicines" -> MedicinesScreen()
                                        "features" -> FeaturesScreen()
                                        "privacy" -> PrivacyScreen()
                                        "migrate" -> MigrateScreen()
                                        "lock-after" -> LockAfterScreen()
                                        "language" -> LanguageScreen()
                                        "appearance" -> AppearanceScreen()
                                        "shade" -> ShadeScreen()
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
