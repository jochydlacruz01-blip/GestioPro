# Auditoría técnica de privacidad y seguridad — PrimordiaSyn

Estado: revisión estática parcial del código en `playstore-production`. No equivale a una auditoría de seguridad independiente ni a validación del AAB Release.

## Alcance revisado

- `android/app/build.gradle.kts`
- `android/app/src/main/AndroidManifest.xml`
- `android/app/src/main/res/xml/data_extraction_rules.xml`
- `android/app/src/main/res/xml/product_photo_paths.xml`
- `android/app/src/main/java/com/gestiopro/app/data/local/BackupEncryption.kt`
- `android/app/src/main/java/com/gestiopro/app/data/local/GestionProDatabase.kt` (puntos de inicialización SQLCipher)
- `android/app/src/main/java/com/gestiopro/app/BusinessProfile.kt`
- `android/app/src/main/java/com/gestiopro/app/billing/PlayBillingGateway.kt`

## Hallazgos confirmados en el código

1. **Identidad/build:** `applicationId` y `namespace` son `com.gestiopro.app`; minSdk 26, compileSdk 36, targetSdk 36, versionCode 1 y versionName 0.1.0. Debug agrega el sufijo `.sandbox` y `-sandbox`.
2. **Backup automático:** el manifiesto declara `allowBackup=false` y `fullBackupContent=false`. Las reglas de extracción excluyen root, database, shared preferences y files tanto de cloud backup como de device transfer.
3. **Red en claro:** `usesCleartextTraffic=false`.
4. **Componentes declarados:** FileProvider no exportado y con concesión URI; DeviceAuthenticationActivity no exportada; MainActivity exportada como launcher.
5. **Fotos:** FileProvider expone únicamente el directorio privado `files/product_images/` mediante sus rutas declaradas.
6. **Base de datos y claves:** `DatabaseEncryption` genera una clave aleatoria de 32 bytes para SQLCipher; la envuelve con AES-256-GCM mediante una clave del Android Keystore y guarda únicamente IV y ciphertext en preferencias privadas. Si falta o no valida el material de clave, el código falla de forma cerrada en vez de crear otra clave y sobrescribir la base existente. Room abre la base con SQLCipher. La migración de SQLite plano a cifrado verifica la copia y usa un archivo rollback con recuperación por fases.
7. **Respaldos manuales:** `BackupEncryption` describe cifrado autenticado AES-GCM y derivación de clave desde contraseña del usuario; la contraseña no debe registrarse ni persistirse. El código actual exige exactamente seis caracteres alfanuméricos para cifrar nuevos respaldos y conserva compatibilidad de lectura con contraseñas heredadas de 6 a 64 caracteres.
8. **Perfil del negocio:** `BusinessProfile` usa SharedPreferences privadas (`MODE_PRIVATE`) para nombre, propietario, teléfono, WhatsApp, dirección, correo e identificación fiscal. No se ha demostrado que esos campos estén cifrados con SQLCipher.
9. **Diagnóstico de respaldo:** se detectó un `Log.e` en la ruta de exportación que registra rutas absolutas del archivo de origen y destino, espacio disponible y la excepción completa. No se observó registro de la contraseña, pero conviene retirar las rutas locales y evitar volcar detalles internos en Logcat de Release.
10. **Limpieza de migración:** al completar la migración se elimina el archivo rollback plano con `File.delete()`. En almacenamiento flash, borrar un archivo no garantiza borrado físico seguro; no debe prometerse borrado irrecuperable de datos antiguos.
11. **Billing:** `PlayBillingGateway` consulta el producto y compras y puede iniciar el flujo de Play. Su documentación y código indican que no concede entitlement ni hace acknowledgement; el token debe verificarse en un backend de confianza antes de habilitar funciones pagadas.

## Riesgos y trabajo pendiente

- **Prioridad media — logs de respaldo:** retirar de logs de Release las rutas absolutas y detalles de excepción; conservar mensajes de error genéricos y códigos de diagnóstico no sensibles.
- **Prioridad alta — perfil comercial:** evaluar migración de datos sensibles de SharedPreferences a almacenamiento cifrado o documentar con precisión su protección real. No cambiar el almacenamiento sin pruebas de migración que preserven los datos existentes.
- **Prioridad alta — suscripciones:** no activar compras ni conceder acceso premium hasta implementar verificación de compra en backend, gestión de estados, acknowledgement seguro, restauración y pruebas de renovación/cancelación.
- **Prioridad alta — contraseña de respaldo:** evaluar formalmente si el requisito actual de seis caracteres alfanuméricos ofrece resistencia suficiente. Cualquier cambio debe mantener compatibilidad de restauración y probar respaldos antiguos; no modificarlo en esta revisión.
- **Dependencias — automatización presente:** el workflow `android.yml` genera `releaseRuntimeClasspath` y publica un artefacto de inventario de dependencias (retención configurada de 1 día); también intenta enviar el grafo Gradle a GitHub Dependency Graph. Aún falta descargar y revisar el inventario correspondiente a una ejecución concreta de CI y confirmar el resultado del envío del grafo.
- **Manifiesto — automatización presente:** el workflow valida el conjunto exacto de permisos del manifiesto combinado Release. Debe conservarse y revisar el resultado de la ejecución candidata; esta validación no sustituye la revisión de todos los componentes y metadatos del manifiesto.
- **Pendiente — red:** medir el tráfico de red del artefacto Release en escenarios de uso y revisar destinos, certificados y datos transmitidos.
- **Pendiente — artefacto:** analizar el AAB Release definitivo, su firma, alineación y contenido; el manifiesto fuente no sustituye esta inspección.
- **Pendiente — legal:** completar responsable, jurisdicción, correo, público objetivo y revisión legal antes de publicar la política.

## Límites de esta revisión

No se inspeccionó ni ejecutó un AAB Release en esta revisión; no se realizó análisis dinámico de red, pentest, revisión legal ni prueba física nueva. No se declara que la aplicación esté lista para publicación. No se modificó código de la aplicación ni se tocaron datos de usuarios.

## Siguiente orden de trabajo

1. Revisar la implementación completa de `DatabaseEncryption` y las migraciones de almacenamiento.
2. Descargar y revisar el artefacto `primordiasyn-release-dependency-inventory` de una ejecución CI concreta; confirmar el envío del grafo de dependencias.
3. Corregir el log de diagnóstico sensible y probarlo; analizar el manifiesto combinado y el tráfico de red de un AAB Release candidato.
4. Mantener la verificación de compras bloqueada hasta disponer de backend real y configuración de Play Console.
