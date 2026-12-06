package com.rudnam.thirty.core.ui

import android.content.ActivityNotFoundException
import android.content.Context
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.net.toUri
import java.util.Locale

/** The app's language now: the phone's, or the one picked for the app in Android's settings. */
val currentLocale: Locale
    @Composable @ReadOnlyComposable
    get() = LocalConfiguration.current.locales[0]

/** Opens a web page in a Custom Tab: the phone's browser, over the app. */
fun Context.openWeb(url: String) {
    try {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this, url.toUri())
    } catch (_: ActivityNotFoundException) {
        // No browser at all: nothing to open it with.
    }
}
