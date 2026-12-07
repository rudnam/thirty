package com.rudnam.thirty.feature.thread.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.rudnam.thirty.core.designsystem.component.Page
import com.rudnam.thirty.feature.thread.ThreadDestination
import com.rudnam.thirty.core.ui.Tab
import kotlinx.serialization.Serializable

/** The thread, a tab beside today. */
@Serializable
data object ThreadRoute

fun NavGraphBuilder.threadScreen(onTab: (Tab) -> Unit) {
    composable<ThreadRoute> { Page { ThreadDestination(onTab) } }
}
