# PrimordiaSyn — auditoría de privacidad y Seguridad de los datos de Google Play

**Estado: BORRADOR INTERNO — no publicar ni copiar todavía a Play Console.**  
**Fecha de revisión:** 10/12/2026  
**Rama revisada:** `playstore-production`

Este documento registra hechos observados en el código y las verificaciones pendientes. No es una declaración legal final ni sustituye la confirmación del responsable del negocio.

## 1. Hechos comprobados en el código fuente

- La aplicación Android usa Room para clientes, proveedores, productos, ventas, compras, pagos, movimientos de inventario, devoluciones, cierres y producción.
- La base de datos se protege con SQLCipher; la clave de la base se envuelve mediante AES-GCM con una clave alojada en Android Keystore (`DatabaseEncryption.kt`).
- El respaldo portátil se cifra con AES-256-GCM; deriva la clave desde el PIN mediante PBKDF2-HMAC-SHA256 con 600.000 iteraciones (`BackupEncryption.kt`). El usuario elige dónde guardar o desde dónde restaurar el archivo.
- Las fotografías de productos se guardan en el almacenamiento privado de la aplicación y se comparten mediante `FileProvider` con permiso temporal de lectura.
- El perfil del negocio incluye nombre comercial, propietario, teléfono, WhatsApp, dirección, correo y RNC/identificación fiscal. Actualmente se guarda en preferencias privadas de la aplicación (`BusinessProfile.kt`); no está dentro de la base SQLCipher ni cifrado por la capa de la aplicación.
- La aplicación puede abrir WhatsApp o WhatsApp Business mediante una acción iniciada por el usuario para compartir recibos/mensajes o fotos de productos. El contenido enviado queda sujeto a los servicios y políticas del proveedor externo.
- La autenticación biométrica/credencial del dispositivo se solicita mediante Android BiometricPrompt; la aplicación no recibe ni almacena huellas ni plantillas biométricas.
- El Manifest fuente no declara permisos Android. Falta confirmar el Manifest combinado de Release después de incorporar las dependencias.
- Las dependencias directas declaradas incluyen AndroidX/Jetpack Compose, Room, KSP, SQLCipher y Google Play Billing Library 9.2.1 para preparar suscripciones. Billing se comunica con Google Play para consultar ofertas y procesar compras; la verificación de licencias debe completarse en un backend seguro. No se observan SDKs directos de anuncios, analítica o atribución en `android/app/build.gradle.kts`; falta revisar el árbol transitivo final.

## 2. Datos que el producto trata localmente

| Categoría | Ejemplos | Uso |
|---|---|---|
| Datos de clientes y proveedores | Nombre, documento, teléfono, dirección | Operaciones comerciales y saldos |
| Datos financieros/comerciales | Ventas, compras, pagos, abonos, deudas, gastos, cierres | Gestión, caja y reportes |
| Inventario y producción | Productos, costos, cantidades, lotes y consumos | Control de existencias y producción |
| Perfil del negocio | Propietario, teléfono, WhatsApp, dirección, correo, identificación fiscal | Identificación y configuración |
| Fotografías | Imágenes asociadas a productos | Catálogo y compartir productos |
| Datos de autenticación | Estado de autenticación del dispositivo | Restringir acceso local |

La tabla es una descripción funcional del almacenamiento local, no una declaración de que estos datos se transmitan a un servidor.

## 3. Flujos externos observados

1. **WhatsApp:** el usuario inicia la acción de compartir. En el caso de recibos, el mensaje puede contener datos del cliente y operaciones. En el caso de fotos, se entrega una URI temporal y el nombre del producto.
2. **Selector de documentos de Android:** el usuario elige el proveedor/ubicación para guardar o abrir un respaldo cifrado.
3. **Selector de fotografías:** el usuario elige una imagen que la aplicación copia al almacenamiento privado.

No se ha identificado un backend propio en los archivos revisados. No declarar todavía «no recopilamos ni compartimos datos» hasta completar el inventario de dependencias transitivas, el Manifest combinado y una prueba de tráfico de la versión Release.

## 4. Riesgos y verificaciones pendientes

- [ ] Revisar dependencias transitivas de `releaseRuntimeClasspath` y licencias de terceros.
- [ ] Confirmar el Manifest combinado de Release y todas las declaraciones de permisos.
- [ ] Ejecutar prueba de tráfico en dispositivo/emulador para confirmar que no hay transmisiones automáticas no documentadas.
- [ ] Revisar el tratamiento y retención de datos en preferencias privadas del perfil del negocio.
- [ ] Revisar logs, errores y exportaciones para garantizar que no se registren PIN, claves, datos fiscales ni información de clientes.
- [ ] Completar el formulario Data safety con los flujos comprobados y las políticas de WhatsApp/proveedores externos.
- [ ] Preparar una política de privacidad pública, accesible por URL HTTPS y coherente con el comportamiento final.
- [ ] Confirmar el responsable legal del tratamiento, domicilio/país y correo de contacto.
- [ ] Confirmar si habrá publicidad, analítica, cuentas en la nube, sincronización o servicios de terceros en la versión que se publicará. El código actual revisado no evidencia esos módulos.
- [ ] Confirmar edades/usuarios objetivo y clasificación de contenido en Play Console.

## 5. Información que debe confirmar el responsable antes de publicar

- Nombre legal del titular/desarrollador que será responsable de la aplicación.
- Correo público de privacidad/soporte.
- Dirección o domicilio comercial requerido por la política aplicable.
- País/jurisdicción y si se tratarán datos de menores.
- Si el producto final seguirá siendo exclusivamente local y sin cuentas, publicidad, analítica ni sincronización en la nube.
- URL pública donde se alojará la política de privacidad.

## 6. Regla de publicación

No marcar la sección Seguridad de los datos como completada ni publicar una URL de política de privacidad ficticia. Las declaraciones deben coincidir con el AAB Release y con todos los SDKs incluidos en él.


## 7. Cambio en preparación para suscripciones (2026-12-11)

Se incorporó la dependencia Google Play Billing Library 9.2.1 y una clase de transporte `PlayBillingGateway`. Esta clase consulta el producto y las compras existentes, permite iniciar el flujo de compra con el `offerToken` vigente y entrega callbacks de compra. No concede acceso premium ni reconoce compras por sí sola. Los tokens deben validarse en el backend antes de habilitar funciones de pago. El Manifest combinado y el inventario de dependencias deben volver a auditarse después de integrar el flujo completo.

## 8. Evidencia técnica adicional del candidato (2026-12-23)

La ejecución de CI posterior a la integración de la candidata, sobre el commit `fc7e9134731bccc1ec7611f9174d9911fb88e4f5`, generó el inventario de `releaseRuntimeClasspath` y validó el Manifest combinado de Release. Evidencia: workflow run `51447883327`.

### Dependencias y SDK

- Se confirma Google Play Billing Library 9.2.1.
- Se confirma Google Play Services Code Scanner 16.1.0.
- El árbol incluye transitivamente Firebase Components y Firebase Encoders asociados al escáner; no son los servicios Firebase Demo.
- El workflow comprobó la ausencia de Firebase Auth, Firestore y Functions en el runtime Release.
- En el inventario revisado no se identificaron SDKs de anuncios, analítica, atribución o crash reporting por los nombres de módulos habituales. Esta observación no reemplaza la prueba de tráfico ni una revisión de comportamiento de cada SDK.

### Permisos del Manifest combinado de Release

La lista exacta aceptada por CI fue:

- `INTERNET` y `ACCESS_NETWORK_STATE`: conectividad requerida por servicios de Google Play/Billing y componentes integrados.
- `POST_NOTIFICATIONS`: notificaciones de recordatorios de agenda.
- `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE` y `WAKE_LOCK`: soporte de ejecución y programación de tareas/recordatorios.
- `USE_BIOMETRIC` y `USE_FINGERPRINT`: autenticación local mediante el sistema biométrico del dispositivo.
- `com.android.vending.BILLING`: compras y suscripciones de Google Play.
- `com.gestiopro.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`: permiso interno generado por AndroidX para receptores no exportados.

La lista fue comprobada en el Manifest combinado, pero debe repetirse contra el AAB firmado definitivo; el workflow de firma incorpora esa comprobación.

### Conclusión de privacidad

La evidencia mejora el inventario técnico, pero **Data safety sigue pendiente**. No se ha realizado una captura completa de tráfico de red del AAB Release ni se ha confirmado el comportamiento final de Billing, Google Play Services y los proveedores externos al compartir datos. Tampoco se han confirmado el titular legal, el correo de privacidad/soporte ni la URL HTTPS pública de la política. No presentar la aplicación como «no recopila datos» ni enviar una declaración final a Play Console hasta cerrar esos puntos.

### Revisión del contenido compartido con WhatsApp

La inspección de `BusinessProfile.kt` y de los puntos de llamada en `MainActivity.kt` confirma que el usuario puede iniciar el envío de mensajes, catálogos, facturas, cobros y recibos. En la factura se construye un mensaje que puede incluir nombre del cliente, nombre y datos de contacto del negocio, dirección, identificación fiscal/RNC, correo, referencia y fecha de venta, detalle de productos/servicios, subtotal, descuento, entrega, total, importe pagado, balance y vencimiento. El mensaje se entrega mediante un intent de compartir o una URL `wa.me` dirigida al número guardado.

Este flujo implica transferencia de datos a otra aplicación/servicio cuando el usuario pulsa la acción de compartir. La política de Google Play aclara que el envío de datos desde una app a otra app instalada en el dispositivo puede contar como «sharing» en Data safety aunque no exista una transmisión directa desde la app al servidor del desarrollador. Por tanto, no clasificar automáticamente esos datos como «no compartidos». La declaración final debe incluir los tipos de datos realmente contenidos en cada mensaje y su propósito, y debe coincidir con el comportamiento visible y la política de privacidad.
