# GestiónPro Android

Aplicación nativa Android con Kotlin, Jetpack Compose y Room.

## Estado
La rama `playstore-production` amplía el esquema Room mediante migraciones explícitas. Las operaciones, consultas, pruebas de migración y respaldo/restauración forman parte del trabajo de preparación de producción.

## Build de validación
- JDK 17
- Android Gradle Plugin 8.11.1
- Gradle 8.13
- Android SDK 36 (Android 16)
- Kotlin 2.0.21 / KSP 2.0.21-1.0.28

La CI ejecuta pruebas unitarias, compilación de pruebas instrumentadas, Android Lint y genera una APK Debug para pruebas internas. La suite instrumentada se ejecuta en emulador Android 16. Esa APK no es una entrega de Google Play.

## Publicación
La publicación requiere un Android App Bundle (AAB) release firmado, pruebas reales, política de privacidad, declaración de Seguridad de datos y configuración de Play Console. Las claves de firma no se guardarán en el repositorio.
