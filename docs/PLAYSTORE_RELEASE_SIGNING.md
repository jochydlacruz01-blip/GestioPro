# Firma de producción de PrimordiaSyn

Este procedimiento prepara el build Release para usar una clave de publicación independiente de la clave QA/.sandbox. No contiene claves, contraseñas ni credenciales.

## Variables requeridas

Configurar únicamente en el entorno protegido que ejecuta Gradle:

- `PLAYSTORE_KEYSTORE_PATH`: ruta local al archivo JKS/PKCS12.
- `PLAYSTORE_KEYSTORE_PASSWORD`: contraseña del almacén.
- `PLAYSTORE_KEY_ALIAS`: alias de la clave.
- `PLAYSTORE_KEY_PASSWORD`: contraseña de la clave.
- `PLAYSTORE_VERSION_CODE`: entero positivo asignado para esa publicación.
- `PLAYSTORE_VERSION_NAME`: versión visible, por ejemplo `1.0.0`.
- `REQUIRE_PLAYSTORE_SIGNING=true`: hace fallar la configuración si falta la firma completa.

Si no se proporcionan variables de firma, Gradle mantiene el comportamiento de CI de generar un AAB Release sin firmar para auditoría. Si se proporciona solo una parte de las variables, Gradle falla para evitar una configuración ambigua.

## Reglas de custodia

1. La clave de publicación debe ser exclusiva de PrimordiaSyn y distinta de la clave QA.
2. Mantener al menos dos copias cifradas de recuperación en ubicaciones controladas por el titular.
3. No guardar el JKS/PKCS12, contraseñas, archivos JSON de cuentas de servicio ni claves privadas en Git, adjuntos públicos, APK, logs o artefactos de CI.
4. En CI, usar secretos protegidos y un entorno de publicación con aprobación; no exponerlos a builds de pull requests externos.
5. Verificar huella SHA-256 del certificado y conservarla en un registro seguro del titular.
6. No cambiar ni reemplazar la clave después de subir el primer AAB a Play Console sin seguir el procedimiento oficial de rotación de clave de firma.

## Versionado

Para cada publicación, establecer explícitamente `PLAYSTORE_VERSION_CODE` y `PLAYSTORE_VERSION_NAME`. El número de ejecución de GitHub Actions solo es un fallback para builds de validación y no debe decidir el versionado comercial.

## Estado

La configuración Gradle admite ahora firma Release protegida y versionado fijado. No se ha generado ni guardado una clave de producción y el AAB auditado de CI permanece sin firmar. Antes de crear el primer AAB firmado, confirmar que Play Console está creado, que el package `com.gestiopro.app` está reservado y que el titular ha guardado de forma segura la clave y su recuperación.

## Flujo protegido de GitHub Actions

La firma se ejecuta mediante un tag de publicación creado sobre un commit ya integrado en `playstore-production`. Esto evita habilitar firma desde ramas de desarrollo o PR y no requiere modificar `main`.

Configurar en GitHub **Settings → Environments → playstore-production** un entorno protegido con aprobación del titular y estos Environment Secrets:

- `PLAYSTORE_KEYSTORE_BASE64`: archivo JKS/PKCS12 de carga codificado en Base64.
- `PLAYSTORE_KEYSTORE_PASSWORD`: contraseña del almacén.
- `PLAYSTORE_KEY_ALIAS`: alias de la clave de carga.
- `PLAYSTORE_KEY_PASSWORD`: contraseña de la clave.

No enviar estos valores por el chat ni guardarlos en el repositorio. El workflow comprueba que el commit del tag sea ancestro de `playstore-production`, decodifica la clave en `$RUNNER_TEMP` con permisos restrictivos, exige los cuatro secretos y falla si el almacén/alias no se pueden abrir.

Cuando el titular haya confirmado que el versionCode supera el último registrado en Play Console, crear un tag con el formato:

`primordiasyn-play-v1.0.0+123`

En ese ejemplo, `1.0.0` es `versionName` y `123` es `versionCode`. Sustituir ambos por los valores aprobados para la publicación. La creación del tag dispara el workflow protegido; el entorno puede requerir aprobación antes de acceder a la clave.

El workflow ejecuta pruebas unitarias, lint Release, genera el AAB firmado, verifica firma, package `com.gestiopro.app`, targetSdk 36, configuración de alineación 16 KB y conserva el certificado y SHA-256 junto al AAB como artefacto privado de CI.

El workflow no crea ni recupera la clave. El titular debe generarla y custodiarla fuera de GitHub, conservar una copia de recuperación cifrada, confirmar la huella del certificado y configurar Play App Signing en Play Console. No se ha generado ni configurado ninguna clave real desde este repositorio.
