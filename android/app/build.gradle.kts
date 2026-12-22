plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Firebase config is supplied locally for the Demo app; CI remains buildable without
// private/local project configuration until the repository secret is provisioned.
if (file("google-services.json").isFile) {
    apply(plugin = "com.google.gms.google-services")
    // Firebase configuration is for the .sandbox Debug app only; never process it for production Release.
    tasks.configureEach {
        if (name == "processReleaseGoogleServices") {
            enabled = false
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

val prepareRoomMigrationTestAssets = tasks.register<Copy>("prepareRoomMigrationTestAssets") {
    from("$projectDir/schemas/com.gestiopro.app.data.local.GestionProDatabase/26.json")
    into(layout.buildDirectory.dir(
        "generated/roomMigrationTestAssets/com.gestiopro.app.data.local.GestionProDatabase"
    ))
}
tasks.named("preBuild").configure {
    dependsOn(prepareRoomMigrationTestAssets)
}

val qaStorePath = System.getenv("QA_KEYSTORE_PATH")
val qaStorePassword = System.getenv("QA_KEYSTORE_PASSWORD")
val qaKeyAlias = System.getenv("QA_KEY_ALIAS")
val qaKeyPassword = System.getenv("QA_KEY_PASSWORD")
val hasQaSigning = !qaStorePath.isNullOrBlank() && file(qaStorePath).isFile && !qaStorePassword.isNullOrBlank() && !qaKeyAlias.isNullOrBlank() && !qaKeyPassword.isNullOrBlank()

android {
    namespace = "com.gestiopro.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.gestiopro.app"
        minSdk = 26
        targetSdk = 36
        // GitHub run numbers increase on every CI build, allowing Android to update in place.
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The v28 fixture already lives in src/androidTest/assets. Add only the missing
    // historical v26 snapshot through a generated asset directory to avoid duplicate
    // v28.json collisions while preserving MigrationTestHelper's canonical lookup path.
    sourceSets {
        getByName("androidTest") {
            assets.srcDir(layout.buildDirectory.dir("generated/roomMigrationTestAssets"))
        }
    }

    if (hasQaSigning) {
        signingConfigs {
            create("qa") {
                storeFile = file(qaStorePath!!)
                storePassword = qaStorePassword
                keyAlias = qaKeyAlias
                keyPassword = qaKeyPassword
            }
        }
    }

    buildTypes {
        getByName("debug") {
            // Keep QA isolated from production while allowing repeat installs with one signing key.
            applicationIdSuffix = ".sandbox"
            if (hasQaSigning) signingConfig = signingConfigs.getByName("qa")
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
    // Firebase identity and one-time demo licensing are confined to the .sandbox Debug variant.
    debugImplementation(platform("com.google.firebase:firebase-bom:34.19.0"))
    debugImplementation("com.google.firebase:firebase-auth")
    debugImplementation("com.google.firebase:firebase-firestore")
    debugImplementation("com.google.firebase:firebase-functions")
    // Credential Manager is used only by the Firebase Demo sign-in screen in Debug.
    debugImplementation("androidx.credentials:credentials:1.3.0")
    debugImplementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    debugImplementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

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
