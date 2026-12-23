package com.eyeshot.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.core.designsystem.theme.EyeShotTheme
import com.eyeshot.core.navigation.Navigator
import com.eyeshot.core.navigation.Route
import com.eyeshot.feature.explore.exploreScreen
import com.eyeshot.feature.home.homeScreen
import com.eyeshot.feature.projects.projectScreens
import com.eyeshot.feature.recreate.recreateScreens
import com.eyeshot.feature.references.referenceScreens
import com.eyeshot.feature.settings.settingsScreens
import com.eyeshot.feature.shootmode.shootModeScreen
import com.eyeshot.feature.shotlibrary.shotLibraryScreens
import kotlin.reflect.KClass

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent { EyeShotTheme { EyeShotRoot() } }
    }
}

private data class Tab(val route: Route, val routeClass: KClass<*>, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val tabs = listOf(
    Tab(Route.Home, Route.Home::class, "Home", Icons.Outlined.Home, Icons.Rounded.Home),
    Tab(Route.Explore(), Route.Explore::class, "Explore", Icons.Outlined.Explore, Icons.Rounded.Explore),
    Tab(Route.Recreate, Route.Recreate::class, "Recreate", Icons.Outlined.AutoAwesomeMotion, Icons.Rounded.AutoAwesomeMotion),
    Tab(Route.Projects, Route.Projects::class, "Projects", Icons.Outlined.MovieFilter, Icons.Rounded.MovieFilter),
    Tab(Route.Settings, Route.Settings::class, "Settings", Icons.Outlined.Tune, Icons.Rounded.Tune),
)

private class AppNavigator(private val nav: NavHostController) : Navigator {
    override fun navigate(route: Route) {
        val tab = tabs.firstOrNull { it.routeClass.isInstance(route) && route !is Route.Explore }
        if (tab != null) navigateTab(route) else nav.navigate(route) { launchSingleTop = true }
    }

    fun navigateTab(route: Route) = nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    override fun back() { if (!nav.popBackStack()) Unit }
}

private fun NavDestination?.isTab(tab: Tab): Boolean = this?.hierarchy?.any { it.hasRoute(tab.routeClass) } == true

@Composable
fun EyeShotRoot() {
    val nav = rememberNavController()
    val navigator = remember(nav) { AppNavigator(nav) }
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val showBar = tabs.any { destination.isTab(it) }

    Scaffold(
        containerColor = Color.Black,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            AnimatedVisibility(showBar, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                NavigationBar(containerColor = Color(0xF20A0A0C), tonalElevation = 0.dp) {
                    tabs.forEach { tab ->
                        val selected = destination.isTab(tab)
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigator.navigateTab(tab.route) },
                            icon = { Icon(if (selected) tab.selectedIcon else tab.icon, tab.label) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color.Black, indicatorColor = EyeColors.Amber,
                                selectedTextColor = EyeColors.Amber, unselectedIconColor = EyeColors.Muted, unselectedTextColor = EyeColors.Muted,
                            ),
                        )
                    }
                }
            }
        },
    ) { inner ->
        NavHost(
            navController = nav,
            startDestination = Route.Home,
            modifier = Modifier.fillMaxSize().background(Color.Black).padding(inner).consumeWindowInsets(inner),
            enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 12 } },
            exitTransition = { fadeOut(tween(180)) },
            popEnterTransition = { fadeIn(tween(220)) },
            popExitTransition = { fadeOut(tween(180)) + slideOutHorizontally(tween(240)) { it / 12 } },
        ) {
            homeScreen(navigator)
            exploreScreen(navigator)
            shotLibraryScreens(navigator)
            recreateScreens(navigator)
            shootModeScreen(navigator)
            projectScreens(navigator)
            settingsScreens(navigator)
            referenceScreens(navigator)
        }
    }
}
