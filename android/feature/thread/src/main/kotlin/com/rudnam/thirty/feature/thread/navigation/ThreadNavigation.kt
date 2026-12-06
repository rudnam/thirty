package com.rudnam.thirty.feature.thread.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.rudnam.thirty.core.designsystem.component.Page
import com.rudnam.thirty.feature.thread.ThreadDestination
import kotlinx.serialization.Serializable

/** The thread, opened from today. */
@Serializable
data object ThreadRoute

fun NavGraphBuilder.threadScreen(onBack: () -> Unit) {
    composable<ThreadRoute> { Page { ThreadDestination(onBack) } }
}
