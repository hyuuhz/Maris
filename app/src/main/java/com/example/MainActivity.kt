package com.example

import android.content.Context
import android.media.AudioManager
import android.net.ConnectivityManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.data.ai.AiEconomyPreferences
import com.example.data.ai.CompanionAiService
import com.example.data.ai.MariSeedPreferences
import com.example.data.audio.AudioCacheManager
import com.example.data.firebase.configureAppCheck
import com.example.data.model.AppThemeOption
import com.example.data.model.MaleVoice
import com.example.data.model.UiState
import com.example.data.repository.CompanionRepository
import com.example.ui.auth.AuthPreferences
import com.example.ui.auth.AuthScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.MemoriesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VoiceChatScreen
import com.example.ui.theme.ParaMariTheme
import com.example.ui.theme.ThemePreferences
import com.example.ui.viewmodel.CompanionViewModel
import com.example.ui.viewmodel.LiveVoiceViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private const val ROUTE_CHAT = "chat"
private const val ROUTE_VOICE = "voice"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_MEMORIES = "memories"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModels
        configureAppCheck(this, intent)

        // Resolve cached session & pre-warm Firestore right away so returning users skip login wait
        val initialUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        if (initialUser != null) {
            AuthPreferences.markSignedIn(this, initialUser.uid)
        }
        val prewarmedFirestore = runCatching {
            val databaseId = applicationContext.getString(R.string.firestore_database_id)
            FirebaseFirestore.getInstance(databaseId)
        }.getOrNull()

        val initialTheme = ThemePreferences.load(this)
        applySystemBarStyle(initialTheme.isDark)

        setContent {
            var activeTheme by remember { mutableStateOf(initialTheme) }
            var lastAppliedDark by remember { mutableStateOf(initialTheme.isDark) }

            LaunchedEffect(activeTheme.isDark) {
                if (activeTheme.isDark != lastAppliedDark) {
                    lastAppliedDark = activeTheme.isDark
                    applySystemBarStyle(activeTheme.isDark)
                }
            }

            ParaMariTheme(themeOption = activeTheme) {
                AppContent(
                    initialUser = initialUser,
                    prewarmedFirestore = prewarmedFirestore,
                    selectedTheme = activeTheme,
                    onThemeChanged = { newTheme ->
                        ThemePreferences.save(this@MainActivity, newTheme)
                        activeTheme = newTheme
                    }
                )
            }
        }
    }

    private fun applySystemBarStyle(isDark: Boolean) {
        if (isDark) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            )
        } else {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.light(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT
                ),
                navigationBarStyle = SystemBarStyle.light(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT
                )
            )
        }
    }
}

@Composable
private fun AppContent(
    initialUser: FirebaseUser?,
    prewarmedFirestore: FirebaseFirestore?,
    selectedTheme: AppThemeOption,
    onThemeChanged: (AppThemeOption) -> Unit
) {
    val context = LocalContext.current
    var currentUser by remember { mutableStateOf(initialUser) }

    DisposableEffect(Unit) {
        val auth = Firebase.auth
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            val nextUser = firebaseAuth.currentUser
            currentUser = nextUser
            if (nextUser != null) {
                AuthPreferences.markSignedIn(context, nextUser.uid)
            }
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = {
                val signedInUser = Firebase.auth.currentUser
                if (signedInUser != null) {
                    AuthPreferences.markSignedIn(context, signedInUser.uid)
                }
                currentUser = signedInUser
            }
        )
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedApp(
                currentUserId = uid,
                prewarmedFirestore = prewarmedFirestore,
                selectedTheme = selectedTheme,
                onThemeChanged = onThemeChanged
            )
        }
    }
}

@Composable
private fun AuthenticatedApp(
    currentUserId: String,
    prewarmedFirestore: FirebaseFirestore?,
    selectedTheme: AppThemeOption,
    onThemeChanged: (AppThemeOption) -> Unit
) {
    val context = LocalContext.current
    val sharedRepository = remember(context, prewarmedFirestore) {
        val db = prewarmedFirestore ?: FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
        CompanionRepository(db)
    }
    val sharedAiService = remember { CompanionAiService() }

    val companionViewModel: CompanionViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                CompanionViewModel(
                    repository = sharedRepository,
                    aiService = sharedAiService,
                    audioCache = AudioCacheManager(app),
                    currentUserId = currentUserId,
                    audioManager = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager,
                    connectivityManager = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager,
                    tempCacheDir = app.cacheDir,
                    themePrefs = ThemePreferences.prefs(app),
                    economyPrefs = AiEconomyPreferences.prefs(app),
                    seedPrefs = MariSeedPreferences.prefs(app)
                )
            }
        }
    )

    val liveVoiceViewModel: LiveVoiceViewModel = viewModel(
        key = "live_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                LiveVoiceViewModel(
                    repository = sharedRepository,
                    aiService = sharedAiService,
                    currentUserId = currentUserId,
                    audioManager = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                )
            }
        }
    )

    val navController = rememberNavController()
    val profile by companionViewModel.profileState.collectAsStateWithLifecycle()
    val messagesState by companionViewModel.messagesState.collectAsStateWithLifecycle()
    val memoriesState by companionViewModel.memoriesState.collectAsStateWithLifecycle()
    val showPaymentSheet by companionViewModel.showPaymentSheet.collectAsStateWithLifecycle()
    val isQuotaReached by companionViewModel.isQuotaReached.collectAsStateWithLifecycle()
    val isProcessingPayment by companionViewModel.isProcessingPayment.collectAsStateWithLifecycle()
    val paymentSuccessMessage by companionViewModel.paymentSuccessMessage.collectAsStateWithLifecycle()

    LaunchedEffect(profile?.themeOption) {
        val rawTheme = profile?.themeOption ?: return@LaunchedEffect
        val syncedTheme = AppThemeOption.fromName(rawTheme)
        if (syncedTheme != selectedTheme) {
            ThemePreferences.save(context, syncedTheme)
            onThemeChanged(syncedTheme)
        }
    }

    fun navigateSingleTop(route: String) {
        if (navController.currentBackStackEntry?.destination?.route != route) {
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
    }

    fun popBackIfOn(expectedRoute: String) {
        if (navController.currentBackStackEntry?.destination?.route == expectedRoute) {
            navController.popBackStack()
        }
    }

    NavHost(
        navController = navController,
        startDestination = ROUTE_CHAT,
        enterTransition = {
            slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { fullWidth -> fullWidth / 5 } +
                fadeIn(tween(220))
        },
        exitTransition = {
            slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { fullWidth -> -fullWidth / 10 } +
                fadeOut(tween(180))
        },
        popEnterTransition = {
            slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { fullWidth -> -fullWidth / 6 } +
                fadeIn(tween(220))
        },
        popExitTransition = {
            slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { fullWidth -> fullWidth / 5 } +
                fadeOut(tween(180))
        }
    ) {
        composable(ROUTE_CHAT) {
            ChatScreen(
                viewModel = companionViewModel,
                onOpenVoiceChat = { navigateSingleTop(ROUTE_VOICE) },
                onOpenSettings = { navigateSingleTop(ROUTE_SETTINGS) },
                onOpenMemories = { navigateSingleTop(ROUTE_MEMORIES) }
            )
        }

        composable(
            route = ROUTE_VOICE,
            enterTransition = { fadeIn(tween(240)) },
            exitTransition = { fadeOut(tween(180)) },
            popEnterTransition = { fadeIn(tween(220)) },
            popExitTransition = { fadeOut(tween(180)) }
        ) {
            val memories = (memoriesState as? UiState.Success)?.data.orEmpty()
            val recentHistory = (messagesState as? UiState.Success)?.data.orEmpty()
            val voice = profile?.preferredVoice ?: MaleVoice.UMBRIEL.apiName

            VoiceChatScreen(
                liveViewModel = liveVoiceViewModel,
                memories = memories,
                recentHistory = recentHistory,
                preferredVoiceName = voice,
                onNavigateBackToChat = { popBackIfOn(ROUTE_VOICE) }
            )
        }

        composable(ROUTE_SETTINGS) {
            SettingsScreen(
                viewModel = companionViewModel,
                selectedTheme = selectedTheme,
                onThemeSelected = onThemeChanged,
                onBack = { popBackIfOn(ROUTE_SETTINGS) },
                onOpenMemories = { navigateSingleTop(ROUTE_MEMORIES) }
            )
        }

        composable(ROUTE_MEMORIES) {
            MemoriesScreen(
                viewModel = companionViewModel,
                onBack = { popBackIfOn(ROUTE_MEMORIES) }
            )
        }
    }

    if (showPaymentSheet) {
        com.example.ui.components.QuotaPaymentSheet(
            profile = profile,
            isQuotaReached = isQuotaReached,
            isProcessing = isProcessingPayment,
            successMessage = paymentSuccessMessage,
            onConfirmPlan = { plan ->
                liveVoiceViewModel.clearQuotaFlag()
                companionViewModel.completeQuotaPayment(plan)
            },
            onDismiss = { companionViewModel.dismissPaymentSheet() }
        )
    }
}
