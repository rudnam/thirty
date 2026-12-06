// Repositories: what the screens ask for. They read the phone's copy and keep it in step with the server.
plugins {
    alias(libs.plugins.thirty.android.library)
    alias(libs.plugins.thirty.hilt)
}

android { namespace = "com.rudnam.thirty.core.data" }

dependencies {
    api(project(":core:model"))
    api(project(":core:datastore"))
    implementation(project(":core:common"))
    implementation(project(":core:database"))
    implementation(project(":core:network"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    // The outbox goes out in the background, even with the app closed (OutboxWorker).
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    // Updates of a copy installed from the Play Store, from Play (PlayStoreUpdates).
    implementation(libs.play.app.update)
    testImplementation(project(":core:testing"))
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.androidx.room.runtime)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.retrofit.kotlinx.serialization)
}
