# Contrato backend — suscripción de PrimordiaSyn

Estado: especificación técnica; no hay backend desplegado ni credenciales configuradas.

## Identidad del producto

- Android applicationId: `com.gestiopro.app`
- Subscription product ID propuesto en Android: `primordiasyn_subscription`
- Biblioteca Android: Google Play Billing Library 9.2.1.
- Oferta prevista: fase de prueba gratuita de 30 días asociada a un base plan auto-renovable. La oferta y el precio real se configuran en Play Console; no se codifica un precio en Android.
- No fijar los IDs definitivos de base plan/offer hasta crearlos en Play Console. Android debe seleccionar un offerToken devuelto por ProductDetails para el usuario elegible.

## Endpoint de verificación propuesto

`POST /v1/google-play/subscriptions/verify`

Autenticación: Firebase ID token en `Authorization: Bearer <token>`. El servidor valida firma, issuer, audience, expiración y revocación; la identidad se deriva exclusivamente del `uid` verificado. No aceptar un identificador de cuenta/negocio enviado por el cliente.

Request implementado en el contrato OpenAPI (`docs/PLAY_BILLING_VERIFY_API.yaml`):
- `purchaseToken`: único campo del cuerpo JSON. Tratarlo como secreto; TLS obligatorio; no escribirlo en logs.
- El servidor fija `packageName` en `com.gestiopro.app` y valida el `productId` obtenido de Google Play contra `primordiasyn_subscription`; ninguno se acepta desde el cliente.

El backend:
1. Verifica la identidad del usuario/negocio.
2. Llama a Google Play Developer API `purchases.subscriptionsv2.get` con package name y purchase token.
3. Comprueba producto, estado, fechas, acknowledgement y vínculo con tokens anteriores cuando aplique.
4. Impide asociar el mismo token a múltiples negocios/cuentas.
5. Asocia el token de forma única al `uid` autenticado; solicitudes repetidas del mismo propietario son idempotentes y un token de otro propietario se rechaza.
6. Reconoce y procesa la compra una sola vez. Acknowledges una nueva compra dentro del plazo requerido, preferiblemente desde backend y sólo después de validar el estado con Google Play.
7. Guarda un registro mínimo auditable y devuelve el entitlement actual.

Response conceptual:
- `entitlement`: `ACTIVE`, `CANCELLED_UNTIL_EXPIRY`, `GRACE_PERIOD`, `ON_HOLD`, `PAUSED`, `EXPIRED`, `PENDING` o `UNKNOWN`.
- `productId`
- `expiryTime` (UTC ISO-8601)
- `autoRenewEnabled`
- `isFreeTrial` (derivado del offerPhase de Google Play)
- `serverTime` (UTC ISO-8601)
- `readOnlyMode` (solo política de producto; nunca eliminar ni impedir exportar datos).

El backend debe ser la autoridad de licencia. El cliente nunca debe activar premium basándose únicamente en el callback local de BillingClient, una fecha local, preferencias o el reloj del teléfono.

## Notificaciones de ciclo de vida

Configurar Google Play Real-time Developer Notifications (RTDN) mediante Cloud Pub/Sub. El receptor debe autenticar/validar el mensaje, deduplicar messageId/evento, volver a consultar `subscriptionsv2.get` y actualizar el entitlement. No confiar únicamente en el cuerpo RTDN como fuente de verdad.

Cubrir compras, renovaciones, cancelaciones, expiraciones, reembolsos/revocaciones, pausas, reanudaciones, grace period, account hold, cambios de plan y resuscripciones. Mantener acceso durante grace period si Google reporta ese estado; retirar acceso de pago durante account hold/expired según el estado verificado.

## Reglas de la aplicación Android

- Consultar ProductDetails en vivo; no guardar ProductDetails para reutilizarlos en compras posteriores.
- Mostrar los precios y la periodicidad desde `pricingPhases` devueltos por Play. Nunca escribir importes fijos en código ni documentación comercial.
- Ofrecer la prueba gratuita solo cuando Google Play devuelve un offerToken elegible. Si no existe oferta elegible, mostrar la opción disponible sin prueba y las condiciones exactas.
- No inventar un contador de 30 días local. El período de prueba empieza con la compra reconocida por Google Play, no con la primera apertura de la app.
- Enviar el purchaseToken al backend por HTTPS; no registrarlo, no incluirlo en crash reports y no exponerlo en UI.
- Consultar compras existentes al conectar y al volver a primer plano; enviar los tokens para reconciliación del servidor.
- No conceder acceso por estado `PENDING`.
- Reconocer la compra sólo después de verificación; backend preferido.
- Si no se puede verificar temporalmente, conservar el último entitlement válido durante la política de tolerancia definida por backend; no expirar licencias por cambio del reloj local.
- La pantalla de gestión de suscripción debe abrir el centro de suscripciones de Google Play para el package correspondiente.

## Reglas de datos al vencer

El vencimiento nunca borra la base de datos, fotos, perfil, ventas, saldos, inventario ni respaldos. La política prevista es limitar nuevas operaciones de escritura y mantener consulta, exportación y respaldo. Definir con claridad qué funciones quedan disponibles y probarlas.

## Pruebas obligatorias antes de habilitar el producto

- Usuario elegible ve fase gratuita de 30 días y precio posterior localizado desde Play.
- Usuario no elegible no ve ni puede reclamar la prueba gratuita.
- Compra aprobada y verificada habilita acceso.
- Compra pendiente no habilita acceso.
- Cierre/reapertura, reinstalación y segundo dispositivo recuperan entitlement del servidor.
- Cancelación durante prueba conserva acceso hasta el fin de la prueba y no cobra después si la cancelación se completa antes de renovación.
- Renovación y cancelación al final del período.
- Grace period mantiene acceso; account hold y expiración lo retiran según API.
- Reembolso/revocación retira entitlement.
- Sin red, fecha manual adelantada/atrasada y backend temporalmente caído no corrompen datos ni habilitan indebidamente compras.
- Token repetido o asociado a otra cuenta se rechaza.
- Restaurar licencia en un nuevo dispositivo con la misma cuenta.
- Sandbox/licencia de prueba y track interno; no probar compras reales en la cuenta del desarrollador.

## Bloqueos externos

No se puede completar la integración de extremo a extremo sin:
- Cuenta de Play Console con aplicación creada y permisos de suscripciones.
- Crear el producto y un base plan auto-renovable; configurar la oferta de prueba gratuita de 30 días y regiones.
- Decidir si el plan será mensual, anual o ambos y fijar precios regionales en Play Console.
- Cuenta de servicio segura con permisos mínimos de Google Play Developer API.
- Proyecto backend, almacenamiento seguro de tokens/entitlements y RTDN/Cloud Pub/Sub.
- Sistema de identidad/cuenta de negocio para vincular una suscripción con los datos del negocio.

No guardar JSON de cuenta de servicio, claves privadas, refresh tokens ni secretos en Git, Gradle, APK, CI logs o documentos públicos.
