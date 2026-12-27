// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import gg.neighbor.musedive.museDive
import gg.neighbor.musedive.ui.theme.LocalPalette
import gg.neighbor.musedive.ui.theme.MuseDiveTheme

/** The app's one activity: setup until the essentials are done, then home, details and pairing. */
class MainActivity : ComponentActivity() {
    /** Bumped on every resume, so screens re-read the live setup state after a trip to Settings. */
    private val resumes = mutableIntStateOf(0)

    /** Bumped when the cursor panel asks to open Provider AI directly. */
    private val openProviderRequests = mutableIntStateOf(0)

    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(Language.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra(EXTRA_OPEN_PROVIDER, false) == true) {
            openProviderRequests.intValue++
        }
        setContent {
            MuseDiveTheme {
                Box(Modifier.fillMaxSize().background(LocalPalette.current.paper).safeDrawingPadding()) {
                    Root(resumes.intValue, openProviderRequests.intValue)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumes.intValue++
        museDive.status.appInFront.value = true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_PROVIDER, false)) {
            openProviderRequests.intValue++
        }
    }

    override fun onPause() {
        museDive.status.appInFront.value = false
        super.onPause()
    }

    companion object {
        const val EXTRA_OPEN_PROVIDER = "gg.neighbor.musedive.OPEN_PROVIDER"
    }
}

enum class Screen { SETUP, HOME, DETAILS, PAIRING, PROVIDER, PHONE_MODE }

@Composable
private fun Root(resumes: Int, openProviderRequests: Int) {
    val context = LocalContext.current
    val holder = rememberSaveableStateHolder()
    val paired by context.museDive.pairing.paired.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    val setup = remember(resumes, refresh) { SetupState.read(context) }.copy(paired = paired)
    var screen by rememberSaveable { mutableStateOf(if (setup.essentials && context.museDive.prefs.setupStep == null) Screen.HOME else Screen.SETUP) }
    var returnTo by rememberSaveable { mutableStateOf(Screen.HOME) }
    var providerReturn by rememberSaveable { mutableStateOf(Screen.HOME) }
    // One tap from Home into Mode HP Saja auto-starts cursor + Dive + panel;
    // returning from Provider AI must not restart what the owner turned off.
    var phoneAutoLaunch by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(openProviderRequests) {
        if (openProviderRequests > 0) {
            providerReturn = Screen.PHONE_MODE
            phoneAutoLaunch = false
            screen = Screen.PROVIDER
        }
    }
    BackHandler(enabled = screen == Screen.DETAILS || screen == Screen.PAIRING || screen == Screen.PROVIDER || screen == Screen.PHONE_MODE) {
        screen = when (screen) {
            Screen.PAIRING -> returnTo
            Screen.PROVIDER -> providerReturn
            else -> Screen.HOME
        }
    }
    val openPair = {
        returnTo = screen
        screen = Screen.PAIRING
    }
    when (screen) {
        Screen.SETUP -> holder.SaveableStateProvider("guide") {
            Onboarding(resumes, onPair = openPair, onDone = {
                context.museDive.prefs.setupStep = null
                holder.removeState("guide")
                refresh++
                screen = Screen.HOME
            })
        }
        Screen.HOME -> HomeScreen(setup, onDetails = { screen = Screen.DETAILS },
            onSetup = { screen = Screen.SETUP }, onPair = openPair,
            onProvider = { providerReturn = Screen.HOME; screen = Screen.PROVIDER },
            onPhoneMode = { phoneAutoLaunch = true; screen = Screen.PHONE_MODE })
        Screen.DETAILS -> DetailsScreen(setup, onBack = { screen = Screen.HOME },
            onPair = openPair, onSetup = { screen = Screen.SETUP })
        Screen.PAIRING -> PairingScreen(onBack = { screen = returnTo })
        Screen.PROVIDER -> ProviderScreen(onBack = { screen = providerReturn })
        Screen.PHONE_MODE -> PhoneModeScreen(onBack = { screen = Screen.HOME },
            onProvider = { providerReturn = Screen.PHONE_MODE; phoneAutoLaunch = false; screen = Screen.PROVIDER },
            autoLaunch = phoneAutoLaunch,
            onAutoLaunchConsumed = { phoneAutoLaunch = false })
    }
}
