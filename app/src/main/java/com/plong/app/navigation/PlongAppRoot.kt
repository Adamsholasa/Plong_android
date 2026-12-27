package com.plong.app.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.plong.core.designsystem.components.AuroraBackground
import com.plong.core.designsystem.components.LiquidGlassPillShape
import com.plong.core.designsystem.components.LiquidGlassSurface
import com.plong.core.designsystem.components.LiquidGlassTier
import com.plong.core.designsystem.components.PlongLogo
import com.plong.core.designsystem.motion.PlongMotionTokens
import com.plong.core.designsystem.motion.tactilePress
import com.plong.core.designsystem.theme.PlongTheme
import com.plong.feature.cooler.CoolerScreen
import com.plong.feature.dashboard.DashboardScreen
import com.plong.feature.deepclean.CompressPhotosScreen
import com.plong.feature.deepclean.DeepCleanScreen
import com.plong.feature.deepclean.DuplicatesScreen
import com.plong.feature.deepclean.StorageAnalyzerScreen
import com.plong.feature.settings.HistoryScreen
import com.plong.feature.settings.OemTipsScreen
import com.plong.feature.settings.OnboardingScreen
import com.plong.feature.settings.PermissionsScreen
import com.plong.feature.settings.SettingsScreen
import com.plong.feature.settings.ShizukuGuideScreen
import com.plong.feature.settings.TrashScreen
import com.plong.feature.settings.WhitelistScreen
import com.plong.feature.sosmed.SosmedScreen

object PlongRoutes {
    const val ONBOARDING = "onboarding"
    const val DASHBOARD = "dashboard"
    const val SOSMED = "sosmed"
    const val DEEP_CLEAN = "deepclean"
    const val DEEP_CLEAN_ANALYZER = "deepclean/analyzer"
    const val DEEP_CLEAN_DUPLICATES = "deepclean/duplicates"
    const val DEEP_CLEAN_COMPRESS = "deepclean/compress"
    const val COOLER = "cooler"
    const val SETTINGS = "settings"
    const val SETTINGS_SHIZUKU = "settings/shizuku"
    const val SETTINGS_PERMISSIONS = "settings/permissions"
    const val SETTINGS_TRASH = "settings/trash"
    const val SETTINGS_WHITELIST = "settings/whitelist"
    const val SETTINGS_HISTORY = "settings/history"
    const val SETTINGS_OEM_TIPS = "settings/oem-tips"
}

private enum class GlassNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    DASHBOARD(PlongRoutes.DASHBOARD, "Beranda", Icons.Rounded.Dashboard),
    SOSMED(PlongRoutes.SOSMED, "Sosmed", Icons.Rounded.Forum),
    DEEP_CLEAN(PlongRoutes.DEEP_CLEAN, "Deep Clean", Icons.Rounded.CleaningServices),
    COOLER(PlongRoutes.COOLER, "Pendingin", Icons.Rounded.DeviceThermostat),
}

@Composable
fun PlongAppRoot(
    isPreferencesLoaded: Boolean = true,
    hasCompletedOnboarding: Boolean = true,
    navController: NavHostController = rememberNavController(),
) {
    if (!isPreferencesLoaded) {
        AuroraBackground {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                PlongLogo(size = 88.dp)
            }
        }
        return
    }

    val startDestination = remember {
        if (hasCompletedOnboarding) PlongRoutes.DASHBOARD else PlongRoutes.ONBOARDING
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: startDestination
    val showGlassBar = GlassNavTab.entries.any { it.route == currentRoute }
    val mainTabRoutes = remember { GlassNavTab.entries.map { it.route }.toSet() }
    val reducedMotion = PlongTheme.isReducedMotion

    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    AuroraBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
        ) {
            NavHost(
                navController = navController,
                startDestination = startDestination,
                enterTransition = {
                    val isTabSwitch = initialState.destination.route in mainTabRoutes &&
                        targetState.destination.route in mainTabRoutes
                    if (isTabSwitch || reducedMotion) {
                        EnterTransition.None
                    } else {
                        slideInHorizontally(
                            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                            initialOffsetX = { (it * 0.06f).toInt() },
                        )
                    }
                },
                exitTransition = {
                    ExitTransition.None
                },
                popEnterTransition = {
                    val isTabSwitch = initialState.destination.route in mainTabRoutes &&
                        targetState.destination.route in mainTabRoutes
                    if (isTabSwitch || reducedMotion) {
                        EnterTransition.None
                    } else {
                        slideInHorizontally(
                            animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                            initialOffsetX = { -(it * 0.06f).toInt() },
                        )
                    }
                },
                popExitTransition = {
                    ExitTransition.None
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                composable(PlongRoutes.ONBOARDING) {
                    OnboardingScreen(
                        onFinished = {
                            navController.navigate(PlongRoutes.DASHBOARD) {
                                popUpTo(PlongRoutes.ONBOARDING) { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                    )
                }
                composable(PlongRoutes.DASHBOARD) {
                    DashboardScreen(
                        onOpenSosmed = { navigateToTab(PlongRoutes.SOSMED) },
                        onOpenDeepClean = { navigateToTab(PlongRoutes.DEEP_CLEAN) },
                        onOpenCooler = { navigateToTab(PlongRoutes.COOLER) },
                        onOpenSettings = { navController.navigate(PlongRoutes.SETTINGS) },
                    )
                }
                composable(PlongRoutes.SOSMED) {
                    SosmedScreen()
                }
                composable(PlongRoutes.DEEP_CLEAN) {
                    DeepCleanScreen(
                        onOpenAnalyzer = { navController.navigate(PlongRoutes.DEEP_CLEAN_ANALYZER) },
                        onOpenDuplicates = { navController.navigate(PlongRoutes.DEEP_CLEAN_DUPLICATES) },
                        onOpenCompress = { navController.navigate(PlongRoutes.DEEP_CLEAN_COMPRESS) },
                    )
                }
                composable(PlongRoutes.DEEP_CLEAN_ANALYZER) {
                    StorageAnalyzerScreen(
                        onBack = { navController.popBackStack() },
                        onNavigateToDeepCleanFilter = { navController.popBackStack() },
                        onNavigateToSosmed = { navigateToTab(PlongRoutes.SOSMED) },
                    )
                }
                composable(PlongRoutes.DEEP_CLEAN_DUPLICATES) {
                    DuplicatesScreen(
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(PlongRoutes.DEEP_CLEAN_COMPRESS) {
                    CompressPhotosScreen(
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(PlongRoutes.COOLER) {
                    CoolerScreen()
                }
                composable(PlongRoutes.SETTINGS) {
                    SettingsScreen(
                        onBack = { navController.popBackStack() },
                        onOpenShizukuGuide = { navController.navigate(PlongRoutes.SETTINGS_SHIZUKU) },
                        onOpenPermissions = { navController.navigate(PlongRoutes.SETTINGS_PERMISSIONS) },
                        onOpenTrash = { navController.navigate(PlongRoutes.SETTINGS_TRASH) },
                        onOpenWhitelist = { navController.navigate(PlongRoutes.SETTINGS_WHITELIST) },
                        onOpenHistory = { navController.navigate(PlongRoutes.SETTINGS_HISTORY) },
                        onOpenOemTips = { navController.navigate(PlongRoutes.SETTINGS_OEM_TIPS) },
                    )
                }
                composable(PlongRoutes.SETTINGS_TRASH) {
                    TrashScreen(
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(PlongRoutes.SETTINGS_PERMISSIONS) {
                    PermissionsScreen(
                        onBack = { navController.popBackStack() },
                        onOpenShizukuGuide = { navController.navigate(PlongRoutes.SETTINGS_SHIZUKU) },
                    )
                }
                composable(PlongRoutes.SETTINGS_SHIZUKU) {
                    ShizukuGuideScreen(
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(PlongRoutes.SETTINGS_WHITELIST) {
                    WhitelistScreen(
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(PlongRoutes.SETTINGS_HISTORY) {
                    HistoryScreen(
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(PlongRoutes.SETTINGS_OEM_TIPS) {
                    OemTipsScreen(
                        onBack = { navController.popBackStack() },
                    )
                }
            }

            if (showGlassBar) {
                PlongGlassBottomBar(
                    currentRoute = currentRoute,
                    onSelectTab = navigateToTab,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun PlongGlassBottomBar(
    currentRoute: String,
    onSelectTab: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = GlassNavTab.entries
    val selectedIndex = tabs.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)
    val reducedMotion = PlongTheme.isReducedMotion

    LiquidGlassSurface(
        tier = LiquidGlassTier.NAV_BAR,
        shape = LiquidGlassPillShape,
        modifier = modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
        ) {
            val tabWidth = maxWidth / tabs.size
            val indicatorOffset by animateDpAsState(
                targetValue = tabWidth * selectedIndex,
                animationSpec = PlongMotionTokens.springOrReducedFade(
                    reducedMotion = reducedMotion,
                    springSpec = PlongMotionTokens.expressiveSpring(),
                ),
                label = "GlassBarPillOffset",
            )

            // Elastic sliding pill indicator
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(tabWidth)
                    .height(50.dp)
                    .clip(LiquidGlassPillShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { tab ->
                    val selected = currentRoute == tab.route
                    val interactionSource = remember { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .clip(LiquidGlassPillShape)
                            .tactilePress(interactionSource)
                            .semantics {
                                role = Role.Tab
                                contentDescription = tab.label
                            }
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onSelectTab(tab.route) },
                            )
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(21.dp),
                        )
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
