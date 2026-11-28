package com.lifepad.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.content.Intent
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.compose.rememberNavController
import androidx.hilt.navigation.compose.hiltViewModel
import com.lifepad.app.navigation.LifepadNavHost
import com.lifepad.app.components.LifepadBackground
import com.lifepad.app.security.PinLockScreen
import com.lifepad.app.security.PinSetupScreen
import com.lifepad.app.security.PinViewModel
import com.lifepad.app.security.SecurityManager
import com.lifepad.app.ui.theme.LifepadTheme
import com.lifepad.app.util.DraftStore
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

private enum class AppState {
    NEEDS_PIN_SETUP,
    LOCKED,
    UNLOCKED,
    NEEDS_PASSPHRASE_RECOVERY
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var securityManager: SecurityManager

    @Inject
    lateinit var draftStore: DraftStore

    private var appState by mutableStateOf(AppState.UNLOCKED)
    private var pendingRoute by mutableStateOf<String?>(null)

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* result ignored */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appState = determineAppState()
        pendingRoute = intent?.getStringExtra(EXTRA_NAV_ROUTE)
        maybeRequestNotificationPermission()
        enableEdgeToEdge()
        setContent {
            LifepadTheme {
                val snackbarHostState = remember { SnackbarHostState() }
                Scaffold(
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
                ) { padding ->
                    Box(modifier = Modifier.padding(padding)) {
                        // Re-check lock state when activity resumes (e.g., returning from background)
                        val lifecycleOwner = LocalLifecycleOwner.current
                        DisposableEffect(lifecycleOwner) {
                        val observer = LifecycleEventObserver { _, event ->
                            when (event) {
                                Lifecycle.Event.ON_STOP -> {
                                    // Make sure every pending draft (open editor, wizard, etc.)
                                    // is on disk before the OS can kill the process.
                                    runCatching { draftStore.flushAll() }
                                    securityManager.setLastBackgroundTime(System.currentTimeMillis())
                                    securityManager.setNeedsLock()
                                }
                                Lifecycle.Event.ON_RESUME -> {
                                    val newState = determineAppState()
                                    if (newState != AppState.UNLOCKED) {
                                        appState = newState
                                    }
                                }
                                else -> {}
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }

                    when (appState) {
                        AppState.NEEDS_PIN_SETUP -> {
                            PinSetupScreen(
                                onPinSet = {
                                    securityManager.clearNeedsLock()
                                    appState = AppState.UNLOCKED
                                }
                            )
                        }
                        AppState.LOCKED -> {
                            PinLockScreen(
                                onUnlocked = {
                                    securityManager.clearNeedsLock()
                                    appState = AppState.UNLOCKED
                                }
                            )
                        }
                        AppState.NEEDS_PASSPHRASE_RECOVERY -> {
                            val pinViewModel: PinViewModel = hiltViewModel()
                            var recoveryFailed by remember { mutableStateOf(false) }
                            PinLockScreen(
                                onUnlocked = {
                                    // PIN verified, now recover the passphrase
                                    if (pinViewModel.recoverPassphrase()) {
                                        val intent = Intent(this@MainActivity, MainActivity::class.java).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                        }
                                        startActivity(intent)
                                        Process.killProcess(Process.myPid())
                                    } else {
                                        // Recovery failed (wrong PIN or corrupted backup)
                                        recoveryFailed = true
                                    }
                                },
                                showCancel = false
                            )
                            LaunchedEffect(recoveryFailed) {
                                if (recoveryFailed) {
                                    snackbarHostState.showSnackbar("Passphrase recovery failed. Please try again.")
                                    recoveryFailed = false
                                }
                            }
                        }
                        AppState.UNLOCKED -> {
                            MainContent(
                                route = pendingRoute,
                                onRouteHandled = { pendingRoute = null }
                            )
                        }
                    }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingRoute = intent.getStringExtra(EXTRA_NAV_ROUTE)
    }

    private fun maybeRequestNotificationPermission() {
        // Android 13+ requires runtime permission for any notification to show.
        // Without this, ALL reminders are silently dropped — which is why nothing
        // ever rang for the user.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun determineAppState(): AppState {
        if (BuildConfig.DEBUG && System.getProperty("lifepad.skipPin") == "true") {
            return AppState.UNLOCKED
        }
        return when {
            securityManager.needsPassphraseRecovery() -> AppState.NEEDS_PASSPHRASE_RECOVERY
            !securityManager.isPinSet() -> AppState.NEEDS_PIN_SETUP
            securityManager.shouldLockAfterBackground() -> AppState.LOCKED
            else -> AppState.UNLOCKED
        }
    }

    @Composable
    private fun MainContent(
        route: String?,
        onRouteHandled: () -> Unit
    ) {
        val navController = rememberNavController()
        androidx.compose.runtime.LaunchedEffect(route) {
            if (!route.isNullOrBlank()) {
                navController.navigate(route)
                onRouteHandled()
            }
        }
        Scaffold(
            containerColor = Color.Transparent,
        ) { padding ->
            LifepadBackground {
                LifepadNavHost(
                    navController = navController,
                    modifier = Modifier.padding(padding)
                )
            }
        }
    }

    companion object {
        const val EXTRA_NAV_ROUTE = "extra_nav_route"
    }
}
