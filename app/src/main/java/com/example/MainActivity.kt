package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storefront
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.DealRadarViewModel
import com.example.ui.screens.BundlesScreen
import com.example.ui.screens.DealDetailsSheet
import com.example.ui.screens.DealsScreen
import com.example.ui.screens.UpdateDialog
import com.example.worker.BundleHuntWorker
import com.example.worker.UpdateCheckWorker
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StoresScreen
import com.example.ui.screens.WatchesAndSavedScreen
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.DealRadarTheme
import com.example.ui.theme.OneUiSurface
import com.example.ui.theme.SamsungBlue
import com.example.ui.theme.SamsungBlueContainer
import kotlinx.serialization.Serializable

@Serializable
object DealsRoute

@Serializable
object BundlesRoute

@Serializable
object WatchesRoute

@Serializable
object StoresRoute

@Serializable
object SettingsRoute

data class BottomTabItem<T : Any>(
    val route: T,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    private val viewModel: DealRadarViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleUpdateIntent(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.BLACK),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.BLACK)
        )
        setContent {
            DealRadarTheme {
                DealRadarRoot(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleUpdateIntent(intent)
    }

    /** The "يتوفر تحديث جديد للتطبيق" notification opens the app straight into the update dialog. */
    private fun handleUpdateIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(BundleHuntWorker.EXTRA_OPEN_BUNDLES, false) == true) {
            intent.removeExtra(BundleHuntWorker.EXTRA_OPEN_BUNDLES)
            viewModel.requestOpenBundles()
        }
        if (intent?.getBooleanExtra(UpdateCheckWorker.EXTRA_OPEN_UPDATE, false) == true) {
            intent.removeExtra(UpdateCheckWorker.EXTRA_OPEN_UPDATE)
            viewModel.openUpdateDialogFromNotification()
        }
    }
}

@Composable
fun DealRadarRoot(viewModel: DealRadarViewModel = viewModel()) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val dealsFeedState by viewModel.dealsFeedState.collectAsStateWithLifecycle()
    val filteredDeals by viewModel.filteredDeals.collectAsStateWithLifecycle()
    val stores by viewModel.stores.collectAsStateWithLifecycle()
    val watches by viewModel.watches.collectAsStateWithLifecycle()
    val savedDeals by viewModel.savedDeals.collectAsStateWithLifecycle()
    val selectedWatchForChart by viewModel.selectedWatchForChart.collectAsStateWithLifecycle()
    val selectedWatchHistory by viewModel.selectedWatchHistory.collectAsStateWithLifecycle()
    val testingStoreIds by viewModel.testingStoreIds.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.uiBannerMessage.collectAsStateWithLifecycle()
    val bundlesState by viewModel.bundlesState.collectAsStateWithLifecycle()
    val filteredBundles by viewModel.filteredBundles.collectAsStateWithLifecycle()
    val selectedDeal by viewModel.selectedDeal.collectAsStateWithLifecycle()
    val selectedBundle by viewModel.selectedBundle.collectAsStateWithLifecycle()
    val bundlePricing by viewModel.bundlePricing.collectAsStateWithLifecycle()
    val selectedDealHistory by viewModel.selectedDealHistory.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val showUpdateDialog by viewModel.showUpdateDialog.collectAsStateWithLifecycle()
    val bundleFeed by viewModel.bundleFeed.collectAsStateWithLifecycle()
    val feedBundles by viewModel.feedBundles.collectAsStateWithLifecycle()
    val isHuntingBundles by viewModel.isHuntingBundles.collectAsStateWithLifecycle()
    val openBundlesRequest by viewModel.openBundlesRequest.collectAsStateWithLifecycle()

    // Ask once for notification permission (Android 13+); a denial is respected and never crashes.
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* result is read again wherever notifications are posted */ }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val prefs = context.getSharedPreferences("ui_prefs", android.content.Context.MODE_PRIVATE)
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted && !prefs.getBoolean("asked_notifications", false)) {
                prefs.edit().putBoolean("asked_notifications", true).apply()
                runCatching { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
        }
    }

    LaunchedEffect(bannerMessage) {
        bannerMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBannerMessage()
        }
    }

    val tabs = remember {
        listOf(
            BottomTabItem(
                route = DealsRoute,
                labelRes = R.string.nav_deals,
                selectedIcon = Icons.Rounded.LocalOffer,
                unselectedIcon = Icons.Outlined.LocalOffer,
                testTag = "nav_tab_deals"
            ),
            BottomTabItem(
                route = BundlesRoute,
                labelRes = R.string.nav_bundles,
                selectedIcon = Icons.Rounded.Inventory2,
                unselectedIcon = Icons.Outlined.Inventory2,
                testTag = "nav_tab_bundles"
            ),
            BottomTabItem(
                route = WatchesRoute,
                labelRes = R.string.nav_watches,
                selectedIcon = Icons.Rounded.Bookmark,
                unselectedIcon = Icons.Outlined.BookmarkBorder,
                testTag = "nav_tab_watches"
            ),
            BottomTabItem(
                route = StoresRoute,
                labelRes = R.string.nav_stores,
                selectedIcon = Icons.Rounded.Storefront,
                unselectedIcon = Icons.Outlined.Storefront,
                testTag = "nav_tab_stores"
            ),
            BottomTabItem(
                route = SettingsRoute,
                labelRes = R.string.nav_settings,
                selectedIcon = Icons.Rounded.Settings,
                unselectedIcon = Icons.Outlined.Settings,
                testTag = "nav_tab_settings"
            )
        )
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

    val navigateToTab: (Any) -> Unit = { targetRoute ->
        navController.navigate(targetRoute) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(openBundlesRequest) {
        if (openBundlesRequest) {
            runCatching { navigateToTab(BundlesRoute) }
            viewModel.consumeOpenBundlesRequest()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = AmoledBlack,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = OneUiSurface,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        tabs.forEach { tab ->
                            val selected = currentDest?.hasRoute(tab.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = SamsungBlue,
                                    selectedTextColor = SamsungBlue,
                                    indicatorColor = SamsungBlueContainer
                                ),
                                modifier = Modifier.testTag(tab.testTag)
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
                if (useRail) {
                    NavigationRail(containerColor = OneUiSurface) {
                        tabs.forEach { tab ->
                            val selected = currentDest?.hasRoute(tab.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = SamsungBlue,
                                    selectedTextColor = SamsungBlue,
                                    indicatorColor = SamsungBlueContainer
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = DealsRoute
                    ) {
                        composable<DealsRoute> {
                            DealsScreen(
                                state = dealsFeedState,
                                deals = filteredDeals,
                                onQueryChange = viewModel::updateQueryInput,
                                onMaxPriceChange = viewModel::updateMaxPriceInput,
                                onToggleStrictMode = viewModel::toggleStrictMode,
                                onSearch = viewModel::searchDeals,
                                onCancelSearch = viewModel::cancelSearch,
                                onQuickSuggestion = viewModel::searchWithQuickSuggestion,
                                onSelectCategory = viewModel::selectCategory,
                                onFilterCategory = viewModel::filterByCategory,
                                onSelectOrigin = viewModel::selectOriginFilter,
                                onSelectBadgeFilter = viewModel::selectBadgeFilter,
                                onSelectSort = viewModel::selectSort,
                                onWatchCurrentQuery = viewModel::watchCurrentQuery,
                                onOpenDeal = { viewModel.openDealDetails(it) },
                                onToggleSaveDeal = viewModel::toggleSaveDeal
                            )
                        }
                        composable<BundlesRoute> {
                            BundlesScreen(
                                state = bundlesState,
                                searchResults = filteredBundles,
                                feed = bundleFeed,
                                feedBundles = feedBundles,
                                isHunting = isHuntingBundles,
                                intervalHours = settings.bundleIntervalHours,
                                onVisible = viewModel::onBundlesTabVisible,
                                onQueryChange = viewModel::updateBundleQuery,
                                onSearch = viewModel::searchBundles,
                                onCancelSearch = viewModel::cancelBundleSearch,
                                onClearSearch = viewModel::clearBundleSearch,
                                onRefreshFeed = { viewModel.refreshBundleFeed(manual = true) },
                                onSelectOrigin = viewModel::selectBundleOrigin,
                                onSelectKind = viewModel::selectBundleKind,
                                onSelectCategory = viewModel::selectBundleCategory,
                                onSelectInterval = viewModel::setBundleInterval,
                                onOpenBundle = { viewModel.openDealDetails(it.deal, it) },
                                onToggleSave = viewModel::toggleSaveDeal
                            )
                        }
                        composable<WatchesRoute> {
                            WatchesAndSavedScreen(
                                watches = watches,
                                savedDeals = savedDeals,
                                selectedWatchForChart = selectedWatchForChart,
                                selectedWatchHistory = selectedWatchHistory,
                                onSaveWatch = viewModel::saveWatch,
                                onToggleWatchEnabled = viewModel::toggleWatchEnabled,
                                onDeleteWatch = viewModel::deleteWatch,
                                onOpenHistoryChart = viewModel::openWatchHistoryChart,
                                onCloseHistoryChart = viewModel::closeWatchHistoryChart,
                                onRunCheckNow = viewModel::runImmediateBackgroundCheck,
                                onRemoveSavedDeal = viewModel::removeSavedDeal
                            )
                        }
                        composable<StoresRoute> {
                            StoresScreen(
                                stores = stores,
                                activeSearchQuery = dealsFeedState.queryInput,
                                testingStoreIds = testingStoreIds,
                                buildLiveSearchUrl = viewModel::buildLiveSearchUrl,
                                onToggleStore = viewModel::setStoreEnabled,
                                onUpdateShipping = viewModel::updateStoreShipping,
                                onTestStore = viewModel::testStore,
                                onAddCustomStore = viewModel::addCustomStore,
                                onDeleteCustomStore = viewModel::deleteCustomStore,
                                onSetStoresEnabled = viewModel::setStoresEnabled
                            )
                        }
                        composable<SettingsRoute> {
                            SettingsScreen(
                                settings = settings,
                                updateState = updateState,
                                onCheckUpdate = { viewModel.checkForUpdate(showDialog = false) },
                                onOpenUpdateDialog = { viewModel.openUpdateDialog() },
                                onIntervalChange = viewModel::updateCheckInterval,
                                onWifiOnlyChange = viewModel::setWifiOnly,
                                onBatteryNotLowChange = viewModel::setBatteryNotLow,
                                onAddMutedWord = viewModel::addMutedWord,
                                onRemoveMutedWord = viewModel::removeMutedWord,
                                onUpdateAliExpressTrust = viewModel::updateAliExpressTrust,
                                onUpdateCustomsRate = viewModel::updateCustomsRate,
                                onBundleIntervalChange = viewModel::setBundleInterval,
                                onBundleNotificationsChange = viewModel::setBundleNotifications,
                                onToggleInterestCategory = viewModel::setInterestCategoryEnabled,
                                onAddCustomInterest = viewModel::addCustomInterest,
                                onRemoveCustomInterest = viewModel::removeCustomInterest,
                                onExportJson = viewModel::exportBackupJson,
                                onImportJson = viewModel::importBackupJson
                            )
                        }
                    }
                }
            }
        }
    }

    selectedDeal?.let { deal ->
        DealDetailsSheet(
            deal = deal,
            bundle = selectedBundle?.takeIf { it.deal.uiKey == deal.uiKey },
            history = selectedDealHistory,
            customsRatePercent = settings.customsRatePercent,
            isPricingParts = bundlePricing,
            onRecheckParts = viewModel::recheckBundlePrices,
            onDismiss = viewModel::closeDealDetails,
            onWatchPrice = viewModel::watchDeal,
            onToggleSave = viewModel::toggleSaveDeal
        )
    }

    if (showUpdateDialog) {
        UpdateDialog(
            state = updateState,
            onDismiss = viewModel::dismissUpdateDialog,
            onRetry = { viewModel.checkForUpdate(showDialog = true) },
            onDownload = viewModel::downloadUpdate,
            onCancelDownload = viewModel::cancelDownload,
            onMessage = viewModel::showMessage
        )
    }
}
