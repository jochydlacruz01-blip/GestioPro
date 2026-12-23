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

El workflow de Android acepta una ejecución manual de firma únicamente cuando se ejecuta desde la rama `playstore-production`. Para habilitarla, el titular debe crear en **Settings → Secrets and variables → Actions** los siguientes Repository/Environment Secrets, preferiblemente asociados a un Environment protegido llamado `playstore-production`:

- `PLAYSTORE_KEYSTORE_BASE64`: contenido Base64 del archivo JKS/PKCS12 de carga.
- `PLAYSTORE_KEYSTORE_PASSWORD`: contraseña del almacén.
- `PLAYSTORE_KEY_ALIAS`: alias de la clave de carga.
- `PLAYSTORE_KEY_PASSWORD`: contraseña de la clave.

No enviar estos valores por el chat ni guardarlos en el repositorio. La clave se decodifica en `$RUNNER_TEMP`, con permisos restrictivos, y se elimina al terminar el runner efímero. El workflow falla si falta un secreto o si el alias/contraseña no abren el almacén.

Después de configurar los secretos, ejecutar **GestiónPro Android → Run workflow** desde `playstore-production` y proporcionar:
- `version_code`: entero mayor que el último versionCode aceptado por Play Console.
- `version_name`: versión comercial confirmada.

El workflow exige firma en esa ejecución, construye el AAB Release con el paquete de producción, verifica la firma y publica un artefacto privado de CI con el AAB, certificado y SHA-256. Las ejecuciones normales siguen produciendo únicamente el AAB sin firmar para revisión.

El paso de firma no crea ni recupera la clave. El titular debe generarla y custodiarla fuera de GitHub, confirmar la huella del certificado y configurar la opción de Play App Signing en Play Console. La cuenta de Play Console y la clave real no se han verificado desde este repositorio.
