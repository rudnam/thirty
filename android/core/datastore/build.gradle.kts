// What the app keeps on the phone outside the database: the session, and the user's preferences.
plugins {
    alias(libs.plugins.thirty.android.library)
    alias(libs.plugins.thirty.hilt)
}

android { namespace = "com.rudnam.thirty.core.datastore" }

dependencies {
    implementation(project(":core:common"))
    api(project(":core:model"))
    api(libs.androidx.datastore.preferences)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.ext.junit)
}
