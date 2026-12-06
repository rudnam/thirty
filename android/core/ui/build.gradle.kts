// Pieces of screen that know the app's models: pages, times in the app's language, the server's messages.
plugins {
    alias(libs.plugins.thirty.android.library.compose)
}

android { namespace = "com.rudnam.thirty.core.ui" }

dependencies {
    api(project(":core:model"))
    api(project(":core:designsystem"))
    api(project(":core:data"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.browser)
}
