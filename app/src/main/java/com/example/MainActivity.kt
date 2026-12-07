package com.example

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.billing.BillingManager
import com.example.billing.PendingPurchaseVerification
import com.example.data.local.VaultDatabase
import com.example.data.local.WeeklySentimentRepository
import com.example.data.model.InputSource
import com.example.data.model.PatternCategory
import com.example.data.model.PlanTier
import com.example.data.remote.AiAnalyzerRepository
import com.example.data.remote.VaultSyncRepository
import com.example.data.remote.configureAppCheck
import com.example.security.CryptoVaultEngine
import com.example.ui.AnalyzeScreen
import com.example.ui.AuthScreen
import com.example.ui.DailyDigestAndCoachScreen
import com.example.ui.MainViewModel
import com.example.ui.PulseDashboardScreen
import com.example.ui.VaultCheckingScreen
import com.example.ui.VaultGateState
import com.example.ui.VaultProScreen
import com.example.ui.VaultUnlockScreen
import com.example.ui.WeeklySentimentViewModel
import com.example.ui.theme.HavenToneTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val ROUTE_PULSE = "pulse"
const val ROUTE_ANALYZE = "analyze"
const val ROUTE_DIGEST = "digest"
const val ROUTE_VAULT = "vault"

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val Destinations = listOf(
    NavDestination(ROUTE_PULSE, R.string.nav_pulse, Icons.Filled.Insights, Icons.Outlined.Insights, "nav_pulse"),
    NavDestination(ROUTE_ANALYZE, R.string.nav_analyze, Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_analyze"),
    NavDestination(ROUTE_DIGEST, R.string.nav_digest, Icons.Filled.Psychology, Icons.Outlined.Psychology, "nav_digest"),
    NavDestination(ROUTE_VAULT, R.string.nav_vault, Icons.Filled.Lock, Icons.Outlined.Lock, "nav_vault")
)

class MainActivity : ComponentActivity() {

    private val sharedTextState = mutableStateOf("")
    private val sharedImageUriState = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure App Check with launch intent before any Compose UI, ViewModel, or Firebase call
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        extractShareIntent(intent)

        setContent {
            HavenToneTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppNavigation(
                        incomingSharedText = sharedTextState.value,
                        incomingSharedImageUri = sharedImageUriState.value,
                        onClearIncomingText = { sharedTextState.value = "" },
                        onClearIncomingImage = { sharedImageUriState.value = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractShareIntent(intent)
    }

    private fun extractShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val type = intent.type.orEmpty()
        if (type.startsWith("text/")) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!sharedText.isNullOrBlank()) {
                sharedTextState.value = sharedText
            }
        } else if (type.startsWith("image/")) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (uri != null) {
                sharedImageUriState.value = uri
            }
        }
    }
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

fun performSafeSignOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onCleanupBeforeSignOut: () -> Unit,
    onComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                onCleanupBeforeSignOut()
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onComplete()
            }
        }
    }
}

@Composable
fun AppNavigation(
    incomingSharedText: String,
    incomingSharedImageUri: Uri?,
    onClearIncomingText: () -> Unit,
    onClearIncomingImage: () -> Unit,
    auth: FirebaseAuth = Firebase.auth
) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedVaultShell(
                currentUserId = uid,
                userEmail = user.email,
                incomingSharedText = incomingSharedText,
                incomingSharedImageUri = incomingSharedImageUri,
                onClearIncomingText = onClearIncomingText,
                onClearIncomingImage = onClearIncomingImage
            )
        }
    }
}

@Composable
private fun AuthenticatedVaultShell(
    currentUserId: String,
    userEmail: String?,
    incomingSharedText: String,
    incomingSharedImageUri: Uri?,
    onClearIncomingText: () -> Unit,
    onClearIncomingImage: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var pendingVerification by remember { mutableStateOf<PendingPurchaseVerification?>(null) }
    val billingManager = remember(context, currentUserId) {
        BillingManager(
            context = context,
            userIdProvider = { currentUserId },
            onPurchaseNeedsVerification = { submission ->
                pendingVerification = submission
            }
        )
    }

    DisposableEffect(billingManager) {
        onDispose { billingManager.endConnection() }
    }

    val viewModel: MainViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) as Application
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val dao = VaultDatabase.getInstance(app).vaultDao()
                val crypto = CryptoVaultEngine()
                val syncRepo = VaultSyncRepository(db, dao, crypto, app)
                val aiRepo = AiAnalyzerRepository()
                MainViewModel(syncRepo, aiRepo, billingManager, currentUserId)
            }
        }
    )

    val weeklySentimentViewModel: WeeklySentimentViewModel = viewModel(
        key = "weekly_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) as Application
                val dao = VaultDatabase.getInstance(app).vaultDao()
                val weeklyRepo = WeeklySentimentRepository(dao)
                WeeklySentimentViewModel(weeklyRepo, currentUserId)
            }
        }
    )

    LaunchedEffect(pendingVerification) {
        val submission = pendingVerification ?: return@LaunchedEffect
        viewModel.onPurchaseNeedsServerVerification(submission)
        pendingVerification = null
    }

    val vaultGateState by viewModel.vaultGateState.collectAsStateWithLifecycle()
    val vaultError by viewModel.vaultError.collectAsStateWithLifecycle()

    when (vaultGateState) {
        VaultGateState.Checking -> VaultCheckingScreen()

        VaultGateState.NeedsSetup -> VaultUnlockScreen(
            isFirstSetup = true,
            errorMessage = vaultError,
            onCreatePassphrase = { pass, quick -> viewModel.setupNewPassphrase(pass, quick) },
            onUnlockPassphrase = { _, _ -> },
            onSignOut = {
                performSafeSignOut(
                    credentialManager = credentialManager,
                    scope = scope,
                    onCleanupBeforeSignOut = { viewModel.prepareSignOutCleanup() }
                )
            }
        )

        VaultGateState.NeedsUnlock -> VaultUnlockScreen(
            isFirstSetup = false,
            errorMessage = vaultError,
            onCreatePassphrase = { _, _ -> },
            onUnlockPassphrase = { pass, quick -> viewModel.unlockWithPassphrase(pass, quick) },
            onSignOut = {
                performSafeSignOut(
                    credentialManager = credentialManager,
                    scope = scope,
                    onCleanupBeforeSignOut = { viewModel.prepareSignOutCleanup() }
                )
            }
        )

        VaultGateState.Unlocked -> {
            UnlockedSanctuaryScaffold(
                viewModel = viewModel,
                weeklySentimentViewModel = weeklySentimentViewModel,
                userEmail = userEmail,
                incomingSharedText = incomingSharedText,
                incomingSharedImageUri = incomingSharedImageUri,
                onClearIncomingText = onClearIncomingText,
                onClearIncomingImage = onClearIncomingImage,
                onSignOut = {
                    performSafeSignOut(
                        credentialManager = credentialManager,
                        scope = scope,
                        onCleanupBeforeSignOut = { viewModel.prepareSignOutCleanup() }
                    )
                }
            )
        }
    }
}

@Composable
private fun UnlockedSanctuaryScaffold(
    viewModel: MainViewModel,
    weeklySentimentViewModel: WeeklySentimentViewModel,
    userEmail: String?,
    incomingSharedText: String,
    incomingSharedImageUri: Uri?,
    onClearIncomingText: () -> Unit,
    onClearIncomingImage: () -> Unit,
    onSignOut: () -> Unit
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: ROUTE_PULSE

    val snackbarHostState = remember { SnackbarHostState() }
    val syncStatusMessage by viewModel.syncStatusMessage.collectAsStateWithLifecycle()

    val threads by viewModel.threads.collectAsStateWithLifecycle()
    val analyses by viewModel.analyses.collectAsStateWithLifecycle()
    val dailySummaries by viewModel.dailySummaries.collectAsStateWithLifecycle()
    val coachingSessions by viewModel.coachingSessions.collectAsStateWithLifecycle()
    val recommendations by viewModel.coachingRecommendations.collectAsStateWithLifecycle()
    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val entitlementState by viewModel.entitlementState.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val selectedThreadFilterId by viewModel.selectedThreadFilterId.collectAsStateWithLifecycle()
    val selectedRangeDays by viewModel.selectedRangeDays.collectAsStateWithLifecycle()
    val liveToneState by viewModel.liveToneState.collectAsStateWithLifecycle()
    val analysisRunState by viewModel.analysisRunState.collectAsStateWithLifecycle()
    val digestRunState by viewModel.digestRunState.collectAsStateWithLifecycle()
    val coachingRunState by viewModel.coachingRunState.collectAsStateWithLifecycle()
    val billingStatus by viewModel.billingStatus.collectAsStateWithLifecycle()
    val billingMessage by viewModel.billingMessage.collectAsStateWithLifecycle()
    val sharedDraftText by viewModel.sharedDraftText.collectAsStateWithLifecycle()
    val sharedInputSource by viewModel.sharedInputSource.collectAsStateWithLifecycle()
    val weeklySentimentState by weeklySentimentViewModel.uiState.collectAsStateWithLifecycle()
    val weeklySeriesMode by weeklySentimentViewModel.seriesMode.collectAsStateWithLifecycle()
    val weeklyActionMessage by weeklySentimentViewModel.actionMessage.collectAsStateWithLifecycle()

    var sharedImageUriState by remember { mutableStateOf<Uri?>(null) }
    var preselectedCoachPattern by remember { mutableStateOf<PatternCategory?>(null) }
    var preselectedCoachQuote by remember { mutableStateOf("") }

    fun navigateSingleTop(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(incomingSharedText) {
        if (incomingSharedText.isNotBlank()) {
            viewModel.setSharedInput(incomingSharedText, InputSource.SHARE)
            onClearIncomingText()
            navigateSingleTop(ROUTE_ANALYZE)
        }
    }

    LaunchedEffect(incomingSharedImageUri) {
        if (incomingSharedImageUri != null) {
            sharedImageUriState = incomingSharedImageUri
            onClearIncomingImage()
            navigateSingleTop(ROUTE_ANALYZE)
        }
    }

    LaunchedEffect(syncStatusMessage) {
        val msg = syncStatusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSyncStatusMessage()
    }

    LaunchedEffect(weeklyActionMessage) {
        val msg = weeklyActionMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        weeklySentimentViewModel.clearActionMessage()
    }

    val planTier = entitlementState.tier
    val todayKey = remember {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    }
    val dailyUsed = if (userProfile?.lastAnalysisDate == todayKey) {
        userProfile?.dailyAnalysesCount?.toInt() ?: 0
    } else 0

    val pendingSyncCount = remember(threads, analyses, dailySummaries, coachingSessions) {
        threads.count { it.pendingSync } +
            analyses.count { it.pendingSync } +
            dailySummaries.count { it.pendingSync } +
            coachingSessions.count { it.pendingSync }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
    ) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        Destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateSingleTop(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
                    ) {
                        Destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateSingleTop(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_PULSE
                    ) {
                        composable(ROUTE_PULSE) {
                            PulseDashboardScreen(
                                threads = threads,
                                analyses = analyses,
                                weeklySentimentState = weeklySentimentState,
                                weeklySeriesMode = weeklySeriesMode,
                                selectedThreadFilterId = selectedThreadFilterId,
                                selectedRangeDays = selectedRangeDays,
                                planTier = planTier,
                                isOnline = isOnline,
                                onSelectThreadFilter = viewModel::setThreadFilter,
                                onSelectRangeDays = viewModel::setRangeDays,
                                onSelectWeeklySeriesMode = weeklySentimentViewModel::setSeriesMode,
                                onLogWeeklyCheckIn = weeklySentimentViewModel::logWeeklyCheckIn,
                                onDeleteWeeklyEntry = weeklySentimentViewModel::deleteWeekEntry,
                                onRefreshWeeklySentiment = weeklySentimentViewModel::refreshFromAnalyses,
                                onSyncNow = viewModel::refreshConnectivityAndSync,
                                onNavigateToAnalyze = { navigateSingleTop(ROUTE_ANALYZE) },
                                onNavigateToPro = { navigateSingleTop(ROUTE_VAULT) },
                                onPracticePattern = { pattern, quote ->
                                    preselectedCoachPattern = pattern
                                    preselectedCoachQuote = quote
                                    navigateSingleTop(ROUTE_DIGEST)
                                }
                            )
                        }
                        composable(ROUTE_ANALYZE) {
                            AnalyzeScreen(
                                threads = threads,
                                planTier = planTier,
                                dailyUsedCount = dailyUsed,
                                sharedDraftText = sharedDraftText,
                                sharedInputSource = sharedInputSource,
                                sharedImageUri = sharedImageUriState,
                                liveToneState = liveToneState,
                                analysisRunState = analysisRunState,
                                onConsumeSharedDraft = viewModel::consumeSharedDraftText,
                                onConsumeSharedImageUri = { sharedImageUriState = null },
                                onTextChangedForLiveTone = viewModel::onMessageTextChangedForLiveTone,
                                onCreateThread = viewModel::createThread,
                                onRunAnalysis = viewModel::runConversationAnalysis,
                                onUpgradeClick = { navigateSingleTop(ROUTE_VAULT) },
                                onPracticePattern = { pattern, quote ->
                                    preselectedCoachPattern = pattern
                                    preselectedCoachQuote = quote
                                    navigateSingleTop(ROUTE_DIGEST)
                                }
                            )
                        }
                        composable(ROUTE_DIGEST) {
                            val exportContext = LocalContext.current
                            DailyDigestAndCoachScreen(
                                analyses = analyses,
                                dailySummaries = dailySummaries,
                                recommendations = recommendations,
                                coachingSessions = coachingSessions,
                                planTier = planTier,
                                digestRunState = digestRunState,
                                coachingRunState = coachingRunState,
                                preselectedCoachPattern = preselectedCoachPattern,
                                preselectedCoachQuote = preselectedCoachQuote,
                                onConsumePreselectedCoach = {
                                    preselectedCoachPattern = null
                                    preselectedCoachQuote = ""
                                },
                                onGenerateDailyDigest = viewModel::generateDailyDigest,
                                onSubmitCoachingPractice = { rec, draft ->
                                    val pattern = rec.matchedPattern
                                        ?: rec.template.targetedCategories.first()
                                    val quote = preselectedCoachQuote.ifBlank { rec.sampleQuoteFromHistory }
                                    viewModel.submitCoachingPractice(rec.template, pattern, quote, draft)
                                },
                                onResetCoachingState = viewModel::resetCoachingState,
                                onExportReflectionReport = {
                                    val markdown = viewModel.buildExportableReflectionMarkdown()
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "HavenTone Reflection Report")
                                        putExtra(Intent.EXTRA_TEXT, markdown)
                                    }
                                    exportContext.startActivity(
                                        Intent.createChooser(shareIntent, "Export HavenTone Report")
                                    )
                                },
                                onUpgradeClick = { navigateSingleTop(ROUTE_VAULT) }
                            )
                        }
                        composable(ROUTE_VAULT) {
                            VaultProScreen(
                                userEmail = userEmail,
                                profile = userProfile,
                                entitlement = entitlementState,
                                billingStatus = billingStatus,
                                billingMessage = billingMessage,
                                isOnline = isOnline,
                                pendingSyncCount = pendingSyncCount,
                                onLaunchPurchase = viewModel::launchSubscriptionPurchase,
                                onRefreshPurchases = viewModel::refreshPurchases,
                                onToggleAutoScrub = viewModel::setAutoScrubRawText,
                                onRotatePassphrase = viewModel::rotatePassphrase,
                                onLockVaultNow = viewModel::lockVaultNow,
                                onSyncNow = viewModel::refreshConnectivityAndSync,
                                onSignOut = onSignOut
                            )
                        }
                    }
                }
            }
        }
    }
}
