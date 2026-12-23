# PrimordiaSyn — demostración de 30 días y licenciamiento para Google Play

Estado: diseño de publicación; no activa cobros ni bloqueos todavía.

## Decisión de producto

PrimordiaSyn ofrecerá un período de demostración de 30 días. Al terminar, el cliente necesitará una licencia activa para continuar usando las funciones de gestión.

Para una aplicación distribuida por Google Play, el camino predeterminado recomendado es una suscripción de Google Play Billing con una fase de prueba gratuita de 30 días. La fase gratuita debe estar asociada al producto de suscripción y ser aceptada explícitamente por el usuario. Google Play administra la elegibilidad, el método de pago, el inicio y la conversión/cancelación del período de prueba.

Importante: una prueba gratuita de suscripción puede requerir un método de pago válido y, si el usuario no cancela antes de terminar, se inicia el cobro recurrente según los términos mostrados por Google Play. La pantalla de oferta debe explicar duración, precio posterior, frecuencia, renovación automática y cómo cancelar. No se debe describir como una prueba sin cobro posterior.

No se fija precio, periodicidad comercial ni nombre definitivo del plan en este documento. Deben definirse en Play Console antes de habilitar compras.

## Reglas obligatorias de experiencia

1. No iniciar una prueba sin consentimiento explícito.
2. No reiniciar los 30 días al reinstalar, borrar datos o cambiar la fecha del teléfono. La elegibilidad y el estado comercial deben depender de Google Play y de la validación de compra, no de un contador local manipulable.
3. Mostrar días restantes y estado de licencia con información sincronizada.
4. Cuando termine el acceso, bloquear nuevas operaciones comerciales, pero conservar el acceso de solo lectura a los datos propios y permitir exportar y crear respaldos.
5. Nunca borrar, sobrescribir ni cifrar de nuevo los datos del negocio por vencimiento de licencia.
6. Restaurar el acceso cuando Google Play confirme una compra o renovación válida.
7. Reconocer cancelación, reembolso, revocación, período de gracia y problemas de pago conforme al estado que reporte Google Play.
8. Incluir un acceso claro a la administración/cancelación de la suscripción de Google Play.
9. No almacenar claves privadas, secretos de API ni credenciales de firma en el repositorio o dentro del APK.

## Arquitectura técnica prevista

- Android: Google Play Billing Library para consultar productos, lanzar el flujo de compra y consultar compras existentes.
- Validación: verificar el token de compra en un servicio backend seguro mediante Google Play Developer API; no confiar únicamente en una respuesta local o en preferencias de Android.
- Entitlement: el backend devuelve estado, producto, fecha de expiración y derechos; la aplicación conserva una caché firmada/validada para tolerar desconexiones breves.
- Reconciliación: volver a consultar compras al iniciar sesión/abrir la app, al volver de Play Store y cuando se recupere la conectividad. Procesar notificaciones del desarrollador en tiempo real (RTDN) en backend.
- Offline: permitir un período de tolerancia razonable usando el último entitlement verificado; al no poder validar, no convertir automáticamente la licencia en vencida ni bloquear datos. La política exacta de tolerancia se definirá con el backend.
- Seguridad: usar HTTPS, validar el paquete y producto esperado, proteger tokens y evitar que un identificador de dispositivo sea el único mecanismo de licencia.

## Tratamiento del vencimiento

El vencimiento cambia el permiso de uso, no la propiedad de los datos. La pantalla de licencia debe ofrecer:
- estado y fecha de finalización;
- botón para revisar/activar el plan mediante Google Play;
- enlace a administración de suscripciones;
- acceso de solo lectura al negocio;
- exportación y respaldo de los datos.

No debe existir un bloqueo que impida recuperar los datos locales o crear un respaldo.

## Trabajo pendiente antes de implementar compras reales

- Definir el precio y la periodicidad (mensual/anual) y aprobar el nombre del producto.
- Confirmar si la oferta será una suscripción auto-renovable con 30 días gratis o una licencia no recurrente. Son modelos distintos y no deben mezclarse.
- Crear productos y fase de prueba en Play Console.
- Configurar un proyecto backend, cuenta de servicio y permisos mínimos para Play Developer API; guardar secretos fuera del repositorio.
- Implementar y probar compra, restauración, cancelación, reembolso, revocación, período de gracia, pérdida de conectividad y cambio de dispositivo.
- Definir el contacto de soporte y publicar la política de privacidad y los términos definitivos.
- Probar con licencias de prueba en un track interno de Play antes de producción.

## Estado comprobado del repositorio

La rama Android de publicación utiliza el identificador `com.gestiopro.app`, `minSdk 26` y `targetSdk 36`. El repositorio contiene un transporte Android aislado (`PlayBillingGateway`) para consultar el producto, iniciar el flujo de compra con un `offerToken` vigente y consultar suscripciones existentes; también contiene un autenticador Google Credential Manager/Firebase aislado. Ninguno está conectado a la interfaz principal. No existe todavía endpoint backend desplegado ni reconciliación autoritativa, y el cliente no concede licencias ni reconoce compras. Por tanto, no debe anunciarse todavía que la prueba de 30 días, la compra/restauración integral o las licencias ya funcionan.

La APK Debug no es el artefacto de publicación. La publicación requiere un AAB Release firmado, validación en Play Console y pruebas de compra en el track correspondiente.
