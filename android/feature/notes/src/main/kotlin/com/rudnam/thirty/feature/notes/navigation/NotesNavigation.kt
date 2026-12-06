package com.rudnam.thirty.feature.notes.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.rudnam.thirty.core.designsystem.component.Page
import com.rudnam.thirty.feature.notes.NotesDestination
import kotlinx.serialization.Serializable

/** The notes: the app's first page once someone is signed in. */
@Serializable
data object NotesRoute

/** [banners]: the app's notices (a newer build, the demo), shown above the list. */
fun NavGraphBuilder.notesScreen(onOpenSettings: () -> Unit, banners: @Composable () -> Unit) {
    composable<NotesRoute> { Page { NotesDestination(onOpenSettings, banners) } }
}
