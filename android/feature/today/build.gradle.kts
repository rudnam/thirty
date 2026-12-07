// Today: choosing what (and when), the half hour, the one line after, and the calm finished state.
plugins {
    alias(libs.plugins.thirty.android.feature)
}

android { namespace = "com.rudnam.thirty.feature.today" }

dependencies {
    // Asking for notifications, the first time a reminder or the time-up alert is wanted.
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    testImplementation(libs.robolectric)
}
