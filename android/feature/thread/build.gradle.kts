plugins {
    alias(libs.plugins.thirty.android.feature)
}

android { namespace = "com.rudnam.thirty.feature.thread" }

dependencies {
    testImplementation(libs.robolectric)
}
