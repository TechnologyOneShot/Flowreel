package com.flowreel.app.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState

private data class BottomNavItem(
    val destination: FlowreelDestination,
    val label: String,
    val icon: ImageVector,
    val unselectedIcon: ImageVector,
)

private val bottomNavItems = listOf(
    BottomNavItem(FlowreelDestination.Home, "Home", Icons.Filled.Home, Icons.Outlined.Home),
    BottomNavItem(FlowreelDestination.Explore, "Explore", Icons.Filled.Explore, Icons.Outlined.Explore),
    BottomNavItem(FlowreelDestination.Subscriptions, "Following", Icons.Filled.Subscriptions, Icons.Outlined.Subscriptions),
    BottomNavItem(FlowreelDestination.Library, "Library", Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary),
    BottomNavItem(FlowreelDestination.Profile, "Profile", Icons.Filled.AccountCircle, Icons.Outlined.AccountCircle),
)

/**
 * Section 5/35 — uses `saveState`/`restoreState` so switching tabs preserves
 * each tab's own back stack and scroll position instead of reloading it.
 */
@Composable
fun FlowreelBottomBar(navController: NavHostController) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    NavigationBar {
        bottomNavItems.forEach { item ->
            val selected = currentDestination?.hierarchy?.any { it.route == item.destination.route } == true
            NavigationBarItem(
                selected = selected,
                onClick = {
                    navController.navigate(item.destination.route) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = { Icon(if (selected) item.icon else item.unselectedIcon, contentDescription = item.label) },
                label = { Text(item.label) },
            )
        }
    }
}
