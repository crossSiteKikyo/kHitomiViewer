package com.example.khitomiviewer.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBarItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.khitomiviewer.viewmodel.OnlineListViewModel
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.example.khitomiviewer.Screen
import com.example.khitomiviewer.repository.online.FeedMode
import kotlinx.coroutines.launch

@Composable
fun BottomBar(navController: NavHostController, verticalScrollState: ScrollState) {
    val coroutineScope = rememberCoroutineScope()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: return
    // A tag opened from the library can have its own search on top of the home entry.
    val onlineEntry = remember(navBackStackEntry) { navController.getBackStackEntry(Screen.Online.route) }
    val activity = LocalActivity.current as ComponentActivity
    val online: OnlineListViewModel = viewModel(onlineEntry, factory = activity.defaultViewModelProviderFactory)

    Row(
        modifier = Modifier
            .navigationBarsPadding()
            .height(50.dp)
    ) {
        @Composable
        fun destination(screen: Screen, route: String = screen.route) {
            val selected = currentRoute == screen.route
            NavigationBarItem(
                selected = selected,
                icon = { Icon(screen.icon, contentDescription = screen.title) },
                onClick = {
                    if (!selected) {
                        navController.navigate(route)
                        coroutineScope.launch { verticalScrollState.scrollTo(0) }
                    }
                }
            )
        }

        destination(Screen.MyGallery, Screen.MyGallery.createRoute())
        destination(Screen.MyTag, Screen.MyTag.createRoute())
        @Composable
        fun feedButton(subscription: Boolean) {
            val isSubscription = online.mode == FeedMode.SUBSCRIPTIONS
            val selected = currentRoute == Screen.Online.route && isSubscription == subscription
            NavigationBarItem(
                selected = selected,
                icon = {
                    if (subscription) Icon(Icons.Outlined.Subscriptions, "구독")
                    else Icon(Screen.Online.icon, "홈")
                },
                onClick = {
                    if (selected) {
                        online.refresh()
                        return@NavigationBarItem
                    }
                    if (subscription) online.select(FeedMode.SUBSCRIPTIONS) else online.selectHome()
                    if (currentRoute != Screen.Online.route) {
                        navController.popBackStack(Screen.Online.route, inclusive = false)
                        coroutineScope.launch { verticalScrollState.scrollTo(0) }
                    }
                }
            )
        }
        feedButton(subscription = false)
        feedButton(subscription = true)
        destination(Screen.Menu)
    }
}
