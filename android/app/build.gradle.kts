plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

val prepareRoomMigrationTestAssets = tasks.register<Copy>("prepareRoomMigrationTestAssets") {
    from("$projectDir/schemas/com.gestiopro.app.data.local.GestionProDatabase/26.json")
    from("$projectDir/schemas/com.gestiopro.app.data.local.GestionProDatabase/27.json")
    from("$projectDir/schemas/com.gestiopro.app.data.local.GestionProDatabase/28.json")
    from("$projectDir/schemas/com.gestiopro.app.data.local.GestionProDatabase/37.json")
    from("$projectDir/schemas/com.gestiopro.app.data.local.GestionProDatabase/38.json")
    from("$projectDir/schemas/com.gestiopro.app.data.local.GestionProDatabase/39.json")
    from("$projectDir/schemas/com.gestiopro.app.data.local.GestionProDatabase/40.json")
    from("$projectDir/schemas/com.gestiopro.app.data.local.GestionProDatabase/41.json")
    from("$projectDir/schemas/com.gestiopro.app.data.local.GestionProDatabase/42.json")
    from("$projectDir/schemas/com.gestiopro.app.data.local.GestionProDatabase/43.json")
    from("$projectDir/schemas/com.gestiopro.app.data.local.GestionProDatabase/44.json")
    from("$projectDir/schemas/com.gestiopro.app.data.local.GestionProDatabase/45.json")
    from("$projectDir/schemas/com.gestiopro.app.data.local.GestionProDatabase/46.json")
    into(layout.buildDirectory.dir(
        "generated/roomMigrationTestAssets/com.gestiopro.app.data.local.GestionProDatabase"
    ))
}
// KSP exports the current Room schema during Kotlin compilation. The Android
// instrumentation test assets must be copied only after that export exists.
prepareRoomMigrationTestAssets.configure {
    dependsOn("kspDebugKotlin")
}
tasks.configureEach {
    if (name == "mergeDebugAndroidTestAssets") {
        dependsOn(prepareRoomMigrationTestAssets)
    }
}

val qaStorePath = System.getenv("QA_KEYSTORE_PATH")
val qaStorePassword = System.getenv("QA_KEYSTORE_PASSWORD")
val qaKeyAlias = System.getenv("QA_KEY_ALIAS")
val qaKeyPassword = System.getenv("QA_KEY_PASSWORD")
val hasQaSigning = !qaStorePath.isNullOrBlank() && file(qaStorePath).isFile && !qaStorePassword.isNullOrBlank() && !qaKeyAlias.isNullOrBlank() && !qaKeyPassword.isNullOrBlank()

// Production signing is deliberately independent from the QA/.sandbox keystore.
// Supply these values through a protected local environment or CI secrets only.
val playStoreKeyPath = System.getenv("PLAYSTORE_KEYSTORE_PATH")
val playStoreStorePassword = System.getenv("PLAYSTORE_KEYSTORE_PASSWORD")
val playStoreKeyAlias = System.getenv("PLAYSTORE_KEY_ALIAS")
val playStoreKeyPassword = System.getenv("PLAYSTORE_KEY_PASSWORD")
val hasPlayStoreSigning = !playStoreKeyPath.isNullOrBlank() &&
    file(playStoreKeyPath).isFile &&
    !playStoreStorePassword.isNullOrBlank() &&
    !playStoreKeyAlias.isNullOrBlank() &&
    !playStoreKeyPassword.isNullOrBlank()
val hasAnyPlayStoreSigningValue = listOf(
    playStoreKeyPath, playStoreStorePassword, playStoreKeyAlias, playStoreKeyPassword
).any { !it.isNullOrBlank() }
require(!hasAnyPlayStoreSigningValue || hasPlayStoreSigning) {
    "La firma Release está incompleta: configura los cuatro valores PLAYSTORE_* y un keystore existente."
}
require(System.getenv("REQUIRE_PLAYSTORE_SIGNING") != "true" || hasPlayStoreSigning) {
    "REQUIRE_PLAYSTORE_SIGNING=true, pero no hay una clave Release completa configurada."
}

val configuredVersionCode = System.getenv("PLAYSTORE_VERSION_CODE")
    ?: System.getenv("GITHUB_RUN_NUMBER")
    ?: "1"
val playStoreVersionCode = configuredVersionCode.toIntOrNull()
    ?: error("PLAYSTORE_VERSION_CODE debe ser un entero positivo.")
require(playStoreVersionCode > 0) { "PLAYSTORE_VERSION_CODE debe ser mayor que cero." }
val playStoreVersionName = System.getenv("PLAYSTORE_VERSION_NAME")
    ?.takeIf { it.isNotBlank() }
    ?: "0.1.0"

android {
    namespace = "com.gestiopro.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.gestiopro.app"
        minSdk = 26
        targetSdk = 36
        // A release operator pins PLAYSTORE_VERSION_CODE/NAME; CI run number is only a fallback.
        versionCode = playStoreVersionCode
        versionName = playStoreVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Supply authentic checked-in Room snapshots for every available historical
    // versions (v26-v28) and current schemas (v40-v42) at MigrationTestHelper's
    // canonical asset path. Never synthesize or edit historical schema snapshots.
    sourceSets {
        getByName("androidTest") {
            assets.srcDir(layout.buildDirectory.dir("generated/roomMigrationTestAssets"))
        }
    }

    signingConfigs {
        if (hasQaSigning) {
            create("qa") {
                storeFile = file(qaStorePath!!)
                storePassword = qaStorePassword
                keyAlias = qaKeyAlias
                keyPassword = qaKeyPassword
            }
        }
        if (hasPlayStoreSigning) {
            create("playStore") {
                storeFile = file(playStoreKeyPath!!)
                storePassword = playStoreStorePassword
                keyAlias = playStoreKeyAlias
                keyPassword = playStoreKeyPassword
            }
        }
    }

    buildTypes {
        getByName("debug") {
            // Keep QA isolated from production while allowing repeat installs with one signing key.
            applicationIdSuffix = ".sandbox"
            if (hasQaSigning) signingConfig = signingConfigs.getByName("qa")
        }
        getByName("release") {
            // Without production secrets, CI intentionally emits an unsigned review AAB.
            // Release signing is enabled only with the independent Play Store keystore.
            if (hasPlayStoreSigning) signingConfig = signingConfigs.getByName("playStore")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.01.00"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.biometric:biometric:1.1.0")
    // Google Play subscriptions; entitlement is granted only after secure backend verification.
    implementation("com.android.billingclient:billing:9.2.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("androidx.room:room-runtime:2.7.0")
    implementation("androidx.room:room-ktx:2.7.0")
    implementation("net.zetetic:sqlcipher-android:4.16.0@aar")
    implementation("androidx.sqlite:sqlite:2.4.0")
    ksp("androidx.room:room-compiler:2.7.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.room:room-testing:2.7.0")
    androidTestImplementation("androidx.work:work-testing:2.10.1")
    // Guava provides Futures helpers for WorkManager instrumentation queries.
    androidTestImplementation("com.google.guava:guava:32.1.3-android")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.01.00"))
    androidTestImplementation("androidx.compose.runtime:runtime-saveable")
}
