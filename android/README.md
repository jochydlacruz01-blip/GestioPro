# GestiónPro Android

Native Android application scaffold using Kotlin and Jetpack Compose.

## Current scope
- Native launcher activity and responsive dashboard shell.
- No production data persistence or financial operations are connected yet.
- The dashboard currently displays placeholders, not live business totals.

## Build requirements
- JDK 17
- Android SDK 35
- Gradle 8.9 compatible wrapper (to be added and verified in the build environment)

## Build
From this directory, once a Gradle wrapper is installed:
`./gradlew :app:assembleDebug`

Do not distribute this scaffold as a finished APK. Database, business rules, authentication, backup/restore, signing, and device testing remain pending.
