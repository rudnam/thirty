// The phone's days (the source of truth for timing), and the ones changed here not sent yet (Room).
plugins {
    alias(libs.plugins.thirty.android.library)
    alias(libs.plugins.thirty.android.room)
    alias(libs.plugins.thirty.hilt)
}

android { namespace = "com.rudnam.thirty.core.database" }

dependencies {
    api(project(":core:model"))
    implementation(libs.kotlinx.coroutines.android)
}
