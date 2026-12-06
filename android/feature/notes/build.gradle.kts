// The example feature: a list of notes, added and deleted offline too. Copy it for a feature of your own.
plugins {
    alias(libs.plugins.thirty.android.feature)
}

android { namespace = "com.rudnam.thirty.feature.notes" }

dependencies {
    testImplementation(libs.robolectric)
}
