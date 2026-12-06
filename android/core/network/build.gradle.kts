// The server's API (the API table in the repository's README.md): requests, answers, and signing them in as the app.
plugins {
    alias(libs.plugins.thirty.android.library)
    alias(libs.plugins.thirty.hilt)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * The server the app talks to: thirty.server in gradle.properties, or
 * -Pthirty.server=https://… for another (a local server, say).
 */
val server: String = providers.gradleProperty("thirty.server").orNull ?: error("thirty.server is missing from gradle.properties")

android {
    namespace = "com.rudnam.thirty.core.network"
    buildFeatures.buildConfig = true
    defaultConfig {
        buildConfigField("String", "SERVER", "\"${server.trimEnd('/')}\"")
    }
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:datastore"))
    implementation(libs.kotlinx.coroutines.android)
    api(libs.kotlinx.serialization.json)
    api(libs.retrofit.core)
    implementation(libs.retrofit.kotlinx.serialization)
    api(libs.okhttp)
    implementation(libs.androidx.core.ktx)
}
