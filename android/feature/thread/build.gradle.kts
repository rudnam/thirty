// The thread: the days read back like a diary, a month at a time.
plugins {
    alias(libs.plugins.thirty.android.feature)
}

android { namespace = "com.rudnam.thirty.feature.thread" }

dependencies {
    testImplementation(libs.robolectric)
}
