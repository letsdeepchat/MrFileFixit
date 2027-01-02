package com.mrfilefixit.app.navigation

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.window.core.layout.WindowSizeClass
import com.mrfilefixit.app.BuildConfig
import com.mrfilefixit.app.R
import com.mrfilefixit.app.help.HelpScreen
import com.mrfilefixit.app.home.HomeScreen
import com.mrfilefixit.app.home.HomeTool
import com.mrfilefixit.app.more.MoreScreen
import com.mrfilefixit.app.more.OpenFileTypes
import com.mrfilefixit.app.more.rememberOpenFileAction
import com.mrfilefixit.app.rating.RatingDialog
import com.mrfilefixit.app.rating.openPlayListing
import com.mrfilefixit.app.recent.LocalRecentServices
import com.mrfilefixit.app.recent.RecentFileScreen
import com.mrfilefixit.app.recent.RecentHistoryScreen
import com.mrfilefixit.app.recent.SavedFileSnackbar
import com.mrfilefixit.app.settings.PrivacyPolicyScreen
import com.mrfilefixit.app.settings.SettingsScreen
import com.mrfilefixit.app.support.SponsorScreen
import com.mrfilefixit.app.support.SupportScreen
import com.mrfilefixit.app.viewer.OpenRequest
import com.mrfilefixit.app.walkthrough.WalkthroughScreen
import com.mrfilefixit.core.domain.recent.RecentFeature
import com.mrfilefixit.core.ui.components.bounceOnChange
import com.mrfilefixit.core.ui.components.brandSelectionPill
import com.mrfilefixit.core.ui.navigation.InnerScreenTracker
import com.mrfilefixit.core.ui.navigation.SwipePolicy
import com.mrfilefixit.core.ui.navigation.SwipeableTabs
import com.mrfilefixit.core.ui.share.findActivity
import com.mrfilefixit.core.ui.theme.LocalBrandColors
import com.mrfilefixit.feature.exam.ui.ExamListDetail
import com.mrfilefixit.feature.files.R as FilesR
import com.mrfilefixit.feature.files.manager.FileManagerRoute
import com.mrfilefixit.feature.files.manager.MediaLibraryRoute
import com.mrfilefixit.feature.files.manager.fileManagerScreens
import com.mrfilefixit.feature.files.zip.ZipRoute
import com.mrfilefixit.feature.files.zip.zipScreen
import com.mrfilefixit.feature.image.ui.ImageRoute
import com.mrfilefixit.feature.image.ui.ImageTab
import com.mrfilefixit.feature.image.ui.imageScreen
import com.mrfilefixit.feature.ocr.ui.OcrRoute
import com.mrfilefixit.feature.ocr.ui.ocrScreen
import com.mrfilefixit.feature.pdf.ui.PdfListDetail
import com.mrfilefixit.feature.pdf.ui.PdfRoute
import com.mrfilefixit.feature.pdf.ui.pdfScreen
import com.mrfilefixit.feature.player.MiniPlayerBar
import com.mrfilefixit.feature.resume.ui.ResumeTab
import com.mrfilefixit.feature.scan.ui.ScanTab
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** The five main tabs, side by side in one pager. */
@Serializable
data object MainTabsRoute

@Serializable
data object SettingsRoute

@Serializable
data object SupportRoute

@Serializable
data object HelpRoute

/** The full privacy policy, read offline from the app's assets. */
@Serializable
data object PrivacyPolicyRoute

/** Resume & Biodata, opened from Home. Used to be a tab; it is the same screen. */
@Serializable
data object ResumeHubRoute

/** Exam forms (picker and exam flow), opened from Home. Used to be a tab; it is the same screen. */
@Serializable
data object ExamsRoute

/** Every Recent Changes entry, opened from "More" under the Home list and from the More tab. */
@Serializable
data object RecentHistoryRoute

/** One recent file: preview, Share, Save again, and Edit in the tool it came from. */
@Serializable
data class RecentFileRoute(val id: String)

/** Become a Sponsor, opened from Support the developer. */
@Serializable
data object SponsorRoute

/**
 * [label] is the full name used on home cards; [shortLabel] is the one-word caption for the navigation bar. Five items
 * give each one 64 dp at 320 dp, so captions never wrap and every target is well over 48 dp.
 */
enum class TopLevelDestination(
    val icon: ImageVector,
    @StringRes val label: Int,
    @StringRes val shortLabel: Int,
) {
    // Priority order, also used for the swipe order: the three core tools, then More.
    HOME(Icons.Filled.Home, R.string.nav_home, R.string.nav_home),
    SCAN(Icons.Filled.DocumentScanner, R.string.nav_scan, R.string.nav_scan),
    IMAGE(Icons.Filled.Image, R.string.nav_image, R.string.nav_image_short),
    PDF(Icons.Filled.PictureAsPdf, R.string.nav_pdf, R.string.nav_pdf_short),
    MORE(Icons.Filled.GridView, R.string.nav_more, R.string.nav_more),
}

/** Tools that are screens of their own rather than tabs (opened from Home). */
enum class MoreTool(val icon: ImageVector, @StringRes val label: Int) {
    RESUME(Icons.Filled.Description, R.string.nav_resume),
    EXAM(Icons.Filled.Badge, R.string.nav_exam),
    ZIP(Icons.Filled.FolderZip, FilesR.string.zip_title),
}

/**
 * The app shell with the first-time walkthrough on top. The shell stays in place underneath, so showing the
 * walkthrough again from Help loses nothing.
 */
@Composable
fun MffApp(
    firstRun: Boolean,
    onWalkthroughDone: () -> Unit,
    ratingPromptDue: Boolean,
    onRatingAnswered: (openedStore: Boolean) -> Unit,
    openRequest: OpenRequest? = null,
    onOpenRequestHandled: () -> Unit = {},
) {
    val navController = rememberNavController()
    // A file handed over by the viewer opens in its tool on top of the tabs; Back returns to the tabs.
    LaunchedEffect(openRequest) {
        val request = openRequest ?: return@LaunchedEffect
        when (request.tool) {
            OpenRequest.Tool.IMAGE -> navController.navigate(ImageRoute(uris = listOf(request.uri)))
            OpenRequest.Tool.PDF -> navController.navigate(PdfRoute(uris = listOf(request.uri)))
        }
        onOpenRequestHandled()
    }
    val pagerState = rememberPagerState { TopLevelDestination.entries.size }
    val scope = rememberCoroutineScope()
    var replay by rememberSaveable { mutableStateOf(false) }
    val walkthrough = firstRun || replay
    val closeWalkthrough = {
        replay = false
        onWalkthroughDone()
    }
    Box {
        AppShell(
            navController = navController,
            pagerState = pagerState,
            scope = scope,
            covered = walkthrough,
            onShowWalkthrough = { replay = true },
            ratingPromptDue = ratingPromptDue,
            onRatingAnswered = onRatingAnswered,
        )
        if (walkthrough) {
            WalkthroughScreen(
                onDone = closeWalkthrough,
                onOpenTool = { tool ->
                    closeWalkthrough()
                    navController.popBackStack(MainTabsRoute, inclusive = false)
                    scope.showTab(pagerState, tool.ordinal)
                },
                showSponsor = SUPPORT_ENABLED,
            )
        }
    }
}

/**
 * App shell. [NavigationSuiteScaffold] picks a bottom bar on phones and a navigation rail on tablets and
 * foldables. The five main tabs live in one swipeable pager ([SwipeableTabs]) that follows the bar and drives
 * it; Settings, Help, Support, text recognition and tools opened from an exam are pushed on top with a back button.
 */
@Suppress("LongParameterList")
@Composable
private fun AppShell(
    navController: NavHostController,
    pagerState: PagerState,
    scope: CoroutineScope,
    covered: Boolean,
    onShowWalkthrough: () -> Unit,
    ratingPromptDue: Boolean,
    onRatingAnswered: (openedStore: Boolean) -> Unit,
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val selected = selectedTab(destination, pagerState)
    // Five labels fit at normal text sizes. With large text (130% and up) they would be cut off, so only the selected
    // item keeps its label and the others are read out from their icons' descriptions.
    val adaptiveInfo = currentWindowAdaptiveInfo()
    val layoutType = navigationLayout(adaptiveInfo)
    val shortRail = layoutType == NavigationSuiteType.NavigationRail &&
        !adaptiveInfo.windowSizeClass.isHeightAtLeastBreakpoint(TALL_RAIL_DP)
    val largeText = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val compactLabels = largeText || shortRail
    // With large text even the selected tab's label no longer fits (it showed as "Ho…" at 200%), and on a phone held
    // sideways it would push the last tab off the rail. So every tab is an icon, read out by its description, and the
    // selected one is marked by its pill.
    val iconsOnly = largeText
    // Every tap on a tab plays the icon's press animation (the bar does not expose its press state).
    val taps = remember { mutableStateMapOf<TopLevelDestination, Int>() }
    val services = LocalRecentServices.current
    val feature = currentFeature(destination, selected)
    LaunchedEffect(feature) { services.onFeatureShown(feature) }
    // The selected tab's pill is the brand blue + light pink blend (drawn by brandSelectionPill), so the bar's own
    // indicator is transparent.
    val brand = LocalBrandColors.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val navColors = NavigationSuiteDefaults.itemColors(
        navigationBarItemColors = NavigationBarItemDefaults.colors(
            indicatorColor = Color.Transparent,
            selectedIconColor = brand.onBadge,
            unselectedIconColor = muted,
        ),
        navigationRailItemColors = NavigationRailItemDefaults.colors(
            indicatorColor = Color.Transparent,
            selectedIconColor = brand.onBadge,
            unselectedIconColor = muted,
        ),
    )
    NavigationSuiteScaffold(
        layoutType = layoutType,
        // Exposes test tags as resource ids so UiAutomator (Baseline Profile, Macrobenchmark) can find them.
        // While the walkthrough covers the shell, screen readers must not reach what is behind it.
        modifier = if (covered) {
            Modifier.clearAndSetSemantics {}
        } else {
            Modifier.semantics { testTagsAsResourceId = true }
        },
        navigationSuiteItems = {
            TopLevelDestination.entries.forEach { top ->
                item(
                    selected = selected == top,
                    onClick = {
                        taps[top] = (taps[top] ?: 0) + 1
                        // From a pushed screen, go back to the tabs first.
                        if (destination?.hasRoute(MainTabsRoute::class) == false) {
                            navController.popBackStack(MainTabsRoute, inclusive = false)
                        }
                        scope.showTab(pagerState, top.ordinal)
                    },
                    icon = {
                        val description = stringResource(top.label)
                            .takeIf { iconsOnly || (compactLabels && selected != top) }
                        Icon(
                            top.icon,
                            contentDescription = description,
                            modifier = Modifier
                                .bounceOnChange(taps[top] ?: 0)
                                .brandSelectionPill(selected == top),
                        )
                    },
                    colors = navColors,
                    alwaysShowLabel = !compactLabels,
                    label = if (iconsOnly) {
                        null
                    } else {
                        {
                            Text(
                                stringResource(top.shortLabel),
                                style = NavLabelStyle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    modifier = Modifier.testTag("nav_${top.name.lowercase()}"),
                )
            }
        },
    ) {
        // The navigation bar sits below this content. Telling the screens inside that the window's bottom insets
        // up to the bar are already taken stops imePadding() from adding the bar's height again when the keyboard
        // opens, which pushed fields up and left an empty band above the keyboard (resume location field).
        val density = LocalDensity.current
        var belowContent by remember { mutableStateOf(0.dp) }
        Column {
            Box(Modifier.weight(1f)) {
                NavHost(
                    navController = navController,
                    startDestination = MainTabsRoute,
                    modifier = Modifier
                        .onGloballyPositioned { coordinates ->
                            val rootHeight = coordinates.findRootCoordinates().size.height
                            val gap = (rootHeight - coordinates.boundsInWindow().bottom).coerceAtLeast(0f)
                            belowContent = with(density) { gap.toDp() }
                        }
                        .consumeWindowInsets(PaddingValues(bottom = belowContent)),
                ) {
                    composable<MainTabsRoute> {
                        MainTabs(navController, pagerState, scope, covered, ratingPromptDue, onRatingAnswered)
                    }
                    // Exam shortcuts open the tool on its own screen with the exam's limits; Back returns to the exam.
                    imageScreen(onOpenOcr = { navController.openOcr() }, onExit = { navController.popBackStack() })
                    pdfScreen(onOpenOcr = { navController.openOcr() }, onExit = { navController.popBackStack() })
                    ocrScreen(onBack = { navController.popBackStack() })
                    zipScreen(onBack = { navController.popBackStack() })
                    fileManagerScreens(
                        onBack = { navController.popBackStack() },
                        onOpenFileManager = { navController.navigate(FileManagerRoute()) { launchSingleTop = true } },
                    )
                    composable<SettingsRoute> {
                        SettingsScreen(
                            onBack = { navController.popBackStack() },
                            onOpenHelp = { navController.navigate(HelpRoute) { launchSingleTop = true } },
                            onOpenSupport = { navController.navigate(SupportRoute) { launchSingleTop = true } }
                                .takeIf { SUPPORT_ENABLED },
                            onOpenPrivacyPolicy = {
                                navController.navigate(PrivacyPolicyRoute) { launchSingleTop = true }
                            },
                        )
                    }
                    composable<PrivacyPolicyRoute> { PrivacyPolicyScreen(onBack = { navController.popBackStack() }) }
                    composable<HelpRoute> {
                        HelpScreen(
                            onBack = { navController.popBackStack() },
                            onShowWalkthrough = onShowWalkthrough,
                            onOpenSponsor = { navController.navigate(SponsorRoute) { launchSingleTop = true } }
                                .takeIf { SUPPORT_ENABLED },
                        )
                    }
                    if (SUPPORT_ENABLED) {
                        composable<SupportRoute> {
                            SupportScreen(
                                onBack = { navController.popBackStack() },
                                onBecomeSponsor = { navController.navigate(SponsorRoute) { launchSingleTop = true } },
                            )
                        }
                        composable<SponsorRoute> { SponsorScreen(onBack = { navController.popBackStack() }) }
                    }
                    composable<ResumeHubRoute> { ResumeTab(onBack = { navController.popBackStack() }) }
                    composable<ExamsRoute> {
                        ExamListDetail(
                            onPrepareInImageTools = { examId, kind -> navController.openExamImages(examId, kind.name) },
                            onCompressPdf = { minKb, maxKb -> navController.openExamCompress(minKb, maxKb) },
                            onBack = { navController.popBackStack() },
                        )
                    }
                    composable<RecentHistoryRoute> {
                        RecentHistoryScreen(
                            onBack = { navController.popBackStack() },
                            onOpen = { id -> navController.navigate(RecentFileRoute(id)) { launchSingleTop = true } },
                        )
                    }
                    composable<RecentFileRoute> { entry ->
                        RecentFileScreen(
                            id = entry.toRoute<RecentFileRoute>().id,
                            onBack = { navController.popBackStack() },
                            onEditImage = { uri -> navController.navigate(ImageRoute(uris = listOf(uri))) },
                            onEditPdf = { uri -> navController.navigate(PdfRoute(uris = listOf(uri))) },
                            onExtractText = { uri -> navController.openOcr(listOf(uri)) },
                        )
                    }
                }
                SavedFileSnackbar(Modifier.align(Alignment.BottomCenter))
            }
            // What plays or is paused, on every screen, right above the bottom bar.
            MiniPlayerBar()
        }
    }
}

/**
 * A bottom bar on phones held upright, a rail at the side whenever the window is wide. The library default keeps the
 * bottom bar on a phone held sideways (its height is "compact"), where the bar and the top bar then leave only a thin
 * strip for the screen; the rail gives that height back. A half-folded (tabletop) phone keeps the library's choice.
 */
private fun navigationLayout(info: WindowAdaptiveInfo): NavigationSuiteType = when {
    info.windowPosture.isTabletop -> NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(info)
    info.windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) ->
        NavigationSuiteType.NavigationRail
    else -> NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(info)
}

@Suppress("LongParameterList")
@Composable
private fun MainTabs(
    navController: NavHostController,
    pagerState: PagerState,
    scope: CoroutineScope,
    covered: Boolean,
    ratingPromptDue: Boolean,
    onRatingAnswered: (openedStore: Boolean) -> Unit,
) {
    val trackers = remember { List(TopLevelDestination.entries.size) { InnerScreenTracker() } }
    val current = pagerState.currentPage
    val backTarget = SwipePolicy.backTarget(current, trackers[current].isInner, TopLevelDestination.HOME.ordinal)
    // Registered before the pages, so a page's own back handling (inner screens) always wins.
    BackHandler(enabled = backTarget != null && !covered) { backTarget?.let { scope.showTab(pagerState, it) } }
    val onHomeRoot = SwipePolicy.asksToExit(current, trackers[current].isInner, TopLevelDestination.HOME.ordinal)
    HomeDialogs(
        active = onHomeRoot && !covered,
        // Not while a swipe or a tab change is still moving through Home.
        ratingPromptDue = ratingPromptDue && pagerState.settledPage == TopLevelDestination.HOME.ordinal,
        onRatingAnswered = onRatingAnswered,
    )
    val openViewer = rememberOpenFileAction(OpenFileTypes.DOCUMENTS)
    SwipeableTabs(pagerState, trackers) { page ->
        when (TopLevelDestination.entries[page]) {
            TopLevelDestination.HOME -> HomeScreen(
                onOpen = { tool ->
                    when (tool) {
                        // The same tab as in the bottom bar, so Back returns to Home as it does from there.
                        HomeTool.SCAN -> scope.showTab(pagerState, TopLevelDestination.SCAN.ordinal)
                        HomeTool.IMAGE -> scope.showTab(pagerState, TopLevelDestination.IMAGE.ordinal)
                        HomeTool.PDF -> scope.showTab(pagerState, TopLevelDestination.PDF.ordinal)
                        HomeTool.VIDEO -> navController.navigate(
                            MediaLibraryRoute(audio = false),
                        ) { launchSingleTop = true }
                        HomeTool.MUSIC -> navController.navigate(
                            MediaLibraryRoute(audio = true),
                        ) { launchSingleTop = true }
                        HomeTool.VIEWER -> openViewer()
                        HomeTool.ZIP -> navController.openMoreTool(MoreTool.ZIP)
                        HomeTool.RESUME -> navController.openMoreTool(MoreTool.RESUME)
                        HomeTool.EXAM -> navController.openMoreTool(MoreTool.EXAM)
                    }
                },
                onOpenFiles = { route -> navController.navigate(route) { launchSingleTop = true } },
                onOpenSettings = { navController.navigate(SettingsRoute) { launchSingleTop = true } },
                onOpenSupport = { navController.navigate(SupportRoute) { launchSingleTop = true } }
                    .takeIf { SUPPORT_ENABLED },
                onOpenRecent = { id -> navController.navigate(RecentFileRoute(id)) { launchSingleTop = true } },
                onOpenRecentHistory = { navController.navigate(RecentHistoryRoute) { launchSingleTop = true } },
            )
            TopLevelDestination.PDF -> PdfListDetail(PdfRoute(), onOpenOcr = { navController.openOcr() })
            TopLevelDestination.IMAGE -> ImageTab(onOpenOcr = { navController.openOcr() })
            TopLevelDestination.SCAN -> ScanTab(onOpenOcr = { navController.openOcr(it) })
            TopLevelDestination.MORE -> MoreScreen(
                onOpenSupport = { navController.navigate(SupportRoute) { launchSingleTop = true } }
                    .takeIf { SUPPORT_ENABLED },
                onOpenSponsor = { navController.navigate(SponsorRoute) { launchSingleTop = true } }
                    .takeIf { SUPPORT_ENABLED },
                onOpenHelp = { navController.navigate(HelpRoute) { launchSingleTop = true } },
                onOpenPrivacyPolicy = { navController.navigate(PrivacyPolicyRoute) { launchSingleTop = true } },
                onOpenSettings = { navController.navigate(SettingsRoute) { launchSingleTop = true } },
            )
        }
    }
}

/**
 * What Home may ask, one at a time: whether to exit when Back is pressed, and, once some results have been saved or
 * shared, for a rating. Home is the neutral moment for that: the user has just left a tool.
 */
@Composable
private fun HomeDialogs(active: Boolean, ratingPromptDue: Boolean, onRatingAnswered: (openedStore: Boolean) -> Unit) {
    val context = LocalContext.current
    var askingExit by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = active) { askingExit = true }
    when {
        !active -> Unit
        askingExit -> ExitDialog(
            onExit = {
                askingExit = false
                // Same as Android's own Back on a home screen: work open in other tabs is still there on return.
                context.findActivity()?.moveTaskToBack(true)
            },
            onStay = { askingExit = false },
        )
        ratingPromptDue -> RatingDialog(
            onRate = { onRatingAnswered(context.openPlayListing()) },
            onNotNow = { onRatingAnswered(false) },
        )
    }
}

/**
 * The bar item to highlight: the pager's tab, or the tab a pushed screen belongs to. Settings, Support, Sponsor, Help
 * and the privacy policy belong to More; the tools on Home (Resume, Exams, ZIP, players, File Manager) to Home.
 */
private fun selectedTab(destination: NavDestination?, pagerState: PagerState): TopLevelDestination? = when {
    destination == null || destination.hasRoute(MainTabsRoute::class) ->
        TopLevelDestination.entries[pagerState.targetPage]
    destination.hasRoute(ImageRoute::class) -> TopLevelDestination.IMAGE
    destination.hasRoute(PdfRoute::class) -> TopLevelDestination.PDF
    moreRoutes.any { destination.hasRoute(it) } -> TopLevelDestination.MORE
    homeRoutes.any { destination.hasRoute(it) } -> TopLevelDestination.HOME
    else -> TopLevelDestination.entries[pagerState.currentPage]
}

/** Screens that belong to the More tab. */
private val moreRoutes = listOf(
    SettingsRoute::class,
    SupportRoute::class,
    SponsorRoute::class,
    HelpRoute::class,
    PrivacyPolicyRoute::class,
)

/** Screens opened from the Home grid and its Recent changes. */
private val homeRoutes = listOf(
    ResumeHubRoute::class,
    ExamsRoute::class,
    ZipRoute::class,
    FileManagerRoute::class,
    MediaLibraryRoute::class,
    RecentHistoryRoute::class,
    RecentFileRoute::class,
)

/** The tool on screen, so files saved or shared from it are tagged in Recent Changes. Null outside the tools. */
private fun currentFeature(destination: NavDestination?, selected: TopLevelDestination?): RecentFeature? = when {
    destination == null -> null
    destination.hasRoute(ImageRoute::class) -> RecentFeature.IMAGE
    destination.hasRoute(PdfRoute::class) -> RecentFeature.PDF
    destination.hasRoute(OcrRoute::class) -> RecentFeature.OCR
    destination.hasRoute(ResumeHubRoute::class) -> RecentFeature.RESUME
    destination.hasRoute(ExamsRoute::class) -> RecentFeature.EXAM
    destination.hasRoute(MainTabsRoute::class) -> when (selected) {
        TopLevelDestination.SCAN -> RecentFeature.SCAN
        TopLevelDestination.IMAGE -> RecentFeature.IMAGE
        TopLevelDestination.PDF -> RecentFeature.PDF
        else -> null
    }
    else -> null
}

/** Neighbouring tabs slide in; farther ones jump, so the pages in between are not built for nothing. */
private fun CoroutineScope.showTab(pagerState: PagerState, page: Int) {
    launch {
        if (abs(page - pagerState.currentPage) <= 1) {
            pagerState.animateScrollToPage(page)
        } else {
            pagerState.scrollToPage(page)
        }
    }
}

private fun NavHostController.openOcr(uris: List<String> = emptyList()) {
    navigate(OcrRoute(uris)) { launchSingleTop = true }
}

private fun NavHostController.openMoreTool(tool: MoreTool) {
    when (tool) {
        MoreTool.RESUME -> navigate(ResumeHubRoute) { launchSingleTop = true }
        MoreTool.EXAM -> navigate(ExamsRoute) { launchSingleTop = true }
        MoreTool.ZIP -> navigate(ZipRoute()) { launchSingleTop = true }
    }
}

/** Exam shortcuts open the tool on its own screen with the exam's limits; Back returns to the exam. */
private fun NavHostController.openExamImages(examId: String, document: String) {
    navigate(ImageRoute(examId = examId, document = document)) { launchSingleTop = true }
}

private fun NavHostController.openExamCompress(minKb: Int, maxKb: Int) {
    navigate(PdfRoute(tool = PDF_COMPRESS, minKb = minKb, maxKb = maxKb)) { launchSingleTop = true }
}

private const val PDF_COMPRESS = "COMPRESS"

private const val LARGE_FONT_SCALE = 1.3f

/** Below this window height the rail shows only the selected tab's label, so all five tabs fit. */
private const val TALL_RAIL_DP = 480

/** 11 sp medium with slight tracking: readable, and short enough that every caption stays on one line. */
private val NavLabelStyle = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp)

/** The Support screen (UPI and PayPal) is on unless the build passes -Pmff.donations=false. */
private val SUPPORT_ENABLED = BuildConfig.DONATIONS_ENABLED
