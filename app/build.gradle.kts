import java.net.URI
import java.util.Properties

plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
}
val pushConfigured = file("google-services.json").isFile
if(pushConfigured) apply(plugin = "com.google.gms.google-services")
// Public endpoints are injected per build (-PbillingApiUrl=..., -PprivacyPolicyUrl=...); nothing secret belongs here.
val localConfiguration = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
fun publicSetting(name: String) = providers.gradleProperty(name).getOrElse(localConfiguration.getProperty(name, ""))
val billingApiUrl = publicSetting("billingApiUrl")
val privacyPolicyUrl = publicSetting("privacyPolicyUrl")
val clerkKey = publicSetting("clerkPublishableKey")
val debugPlayBillingEnabled = publicSetting("debugPlayBillingEnabled").ifBlank { "false" }.toBooleanStrict()
fun isPublicHttpsUrl(value: String) = !value.contains('"') && runCatching { URI(value) }.getOrNull()
    ?.let { it.scheme.equals("https", ignoreCase = true) && !it.host.isNullOrBlank() && it.rawUserInfo == null &&
        it.rawQuery == null && it.rawFragment == null && (it.port == -1 || it.port in 1..65535) } == true // Same rules as billingVerificationEndpoint.

android {
    namespace = "com.fadetechs.conviene"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.fadetechs.conviene"
        minSdk = 26
        targetSdk = 36
        versionCode = providers.gradleProperty("appVersionCode").getOrElse("7").toInt()
        versionName = providers.gradleProperty("appVersionName").getOrElse("1.0.6")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "BILLING_API_URL", "\"${billingApiUrl}\"")
        buildConfigField("String", "PRIVACY_POLICY_URL", "\"${privacyPolicyUrl}\"")
        buildConfigField("String", "CLERK_PUBLISHABLE_KEY", "\"${clerkKey.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
        buildConfigField("boolean", "DIRECT_DISTRIBUTION", "false")
        buildConfigField("boolean", "PUSH_CONFIGURED", pushConfigured.toString())
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildTypes {
        debug { buildConfigField("boolean", "PLAY_BILLING_ENABLED", debugPlayBillingEnabled.toString()) }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            buildConfigField("boolean", "PLAY_BILLING_ENABLED", "true")
        }
        create("direct") {
            initWith(getByName("release"))
            isDebuggable = false
            matchingFallbacks += listOf("release")
            buildConfigField("boolean", "PLAY_BILLING_ENABLED", "false")
            buildConfigField("boolean", "DIRECT_DISTRIBUTION", "true")
        }
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        // JVM OSGi descriptors from OkHttp and JSpecify are unused by Android and share this path.
        resources.excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
    }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
ksp { arg("room.schemaLocation", "$projectDir/schemas") }

// A release without its subscription server or public privacy policy cannot pass Play review or verify purchases.
// -PskipReleaseChecks=true exists only for local binary inspection (16 KB, size); never upload that build.
val checkReleaseConfiguration by tasks.registering {
    val skip = providers.gradleProperty("skipReleaseChecks").map { it.toBoolean() }.getOrElse(false)
    doLast {
        if (skip) { logger.warn("Release checks skipped: build for local inspection only, do not upload."); return@doLast }
        check(isPublicHttpsUrl(billingApiUrl)) { "Release requires -PbillingApiUrl=https://<subscription server>" }
        check(isPublicHttpsUrl(privacyPolicyUrl)) { "Release requires -PprivacyPolicyUrl=https://<public privacy policy>" }
        check(clerkKey.startsWith("pk_live_")) { "Release requires -PclerkPublishableKey=pk_live_..." }
    }
}
tasks.configureEach { if (name in setOf("preReleaseBuild", "preDirectBuild")) dependsOn(checkReleaseConfiguration) }
dependencies {
    implementation("com.google.firebase:firebase-messaging:24.1.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-service:2.9.0")
    implementation("androidx.savedstate:savedstate-ktx:1.3.0")
    implementation("androidx.navigation:navigation-compose:2.9.0")
    implementation("androidx.room:room-runtime:2.7.1")
    implementation("androidx.room:room-ktx:2.7.1")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    // First SDK release that passes a foreground Activity to Google's account selector.
    implementation("com.clerk:clerk-android-ui:1.0.13") {
        // Clerk UI does not reference this transitive SDK; Conviene has no advertising features.
        exclude(group = "com.google.android.libraries.ads.mobile.sdk", module = "ads-mobile-sdk")
    }
    // Clerk uses OkHttp 5; align Ktor's transitive SSE module instead of keeping its incompatible 4.x implementation.
    implementation(platform("com.squareup.okhttp3:okhttp-bom:5.3.2"))
    ksp("androidx.room:room-compiler:2.7.1")
    implementation("androidx.datastore:datastore-preferences:1.1.4")
    implementation("com.google.dagger:hilt-android:2.57.2")
    ksp("com.google.dagger:hilt-compiler:2.57.2")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.android.billingclient:billing-ktx:8.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    testImplementation(kotlin("test-junit"))
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.04.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:core-ktx:1.6.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
