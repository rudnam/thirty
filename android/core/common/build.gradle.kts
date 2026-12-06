// Small things every layer shares: coroutine dispatchers, the app-wide scope and the clock.
plugins {
    alias(libs.plugins.thirty.android.library)
    alias(libs.plugins.thirty.hilt)
}

android { namespace = "com.rudnam.thirty.core.common" }

dependencies {
    implementation(libs.kotlinx.coroutines.android)
}
