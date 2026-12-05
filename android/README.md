# GestiónPro Android

Aplicación nativa Android con Kotlin, Jetpack Compose y Room.

## Estado
La rama `playstore-production` amplía el esquema Room desde la versión 1 a la 2 mediante una migración explícita. Se han definido tablas para proveedores, compras, pagos a proveedores, movimientos de inventario, devoluciones de ventas y cierres mensuales. La definición de tablas no significa que los flujos de interfaz estén completos: las operaciones, consultas, pruebas de migración y respaldo/restauración siguen siendo parte del trabajo de producción.

## Build de validación
- JDK 17
- Android Gradle Plugin 8.7.3
- Gradle 8.9
- Android SDK 35

La CI ejecuta pruebas unitarias, Android Lint y genera una APK debug para pruebas internas. Esa APK no es una entrega de Google Play.

## Publicación
La publicación requiere un AAB release firmado, pruebas reales, política de privacidad, declaración de Seguridad de datos y configuración de Play Console. Las claves de firma no se guardarán en el repositorio.
