plugins {
    alias(libs.plugins.thirty.android.feature)
}

android { namespace = "com.rudnam.thirty.feature.today" }

dependencies {
    testImplementation(libs.robolectric)
}
