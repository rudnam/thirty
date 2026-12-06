package com.rudnam.thirty.feature.today.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.rudnam.thirty.core.designsystem.component.Page
import com.rudnam.thirty.feature.today.TodayDestination
import kotlinx.serialization.Serializable

/** Today: the app's first page once someone is signed in. */
@Serializable
data object TodayRoute

/** [banners]: the app's notices (a newer build, the demo), shown at the top of the day. */
fun NavGraphBuilder.todayScreen(onThread: () -> Unit, onSettings: () -> Unit, banners: @Composable () -> Unit) {
    composable<TodayRoute> { Page { TodayDestination(onThread, onSettings, banners) } }
}
