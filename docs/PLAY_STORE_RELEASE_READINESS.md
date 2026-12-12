# PrimordiaSyn — preparación de lanzamiento Google Play

Estado: preparación previa; NO autoriza publicación.
Rama de trabajo: `playstore-production`
Paquete previsto: `com.gestiopro.app`

Este documento separa las tareas que pueden completarse en el repositorio de las que dependen de Play Console, del titular legal o de servicios externos. No se deben marcar como completadas por inferencia.

## Hechos técnicos revisados

- `applicationId`: `com.gestiopro.app`.
- `namespace`: `com.gestiopro.app`.
- `minSdk`: 26.
- `targetSdk`: 36.
- `compileSdk`: 36.
- `versionCode`: 1 (valor actual de desarrollo; requiere incremento/definición para el primer lanzamiento).
- `versionName`: `0.1.0` (valor actual de desarrollo; no asumir que es la versión comercial final).
- La variante Debug añade el sufijo `.sandbox`; no debe publicarse.
- El AAB Release generado en CI es sin firma y solo sirve para revisión técnica.
- Billing Library 9.2.1 y el transporte `PlayBillingGateway` están incorporados, pero no hay concesión de licencia ni verificación backend implementadas.
- El Centro de ayuda y la identificación `JIDR-v01` están incorporados en el código; su prueba física sigue pendiente.

## Trabajo realizable sin cuenta de Play Console

- [ ] Revisar y corregir las declaraciones de privacidad para que coincidan con el comportamiento del AAB final.
- [ ] Completar inventario de dependencias transitivas, permisos del Manifest combinado y tráfico de red de Release.
- [ ] Preparar política de privacidad como borrador legal, sin publicar una URL ficticia ni inventar titular/contacto.
- [ ] Revisar la ficha de tienda y retirar afirmaciones no demostradas.
- [ ] Preparar lista de capturas de pantallas reales sin datos de clientes, ventas ni información fiscal.
- [ ] Revisar accesibilidad, orientación, tamaños de pantalla y estados vacíos/errores en dispositivos físicos.
- [ ] Completar pruebas de regresión de base de datos, respaldo/restauración, ventas, inventario, cuentas por cobrar/pagar y flujo de efectivo.
- [ ] Corregir los defectos demostrados y volver a ejecutar CI.
- [ ] Definir versión de lanzamiento solo cuando el contenido funcional quede congelado.
- [ ] Preparar el procedimiento de firma segura y custodia de claves fuera del repositorio.

## Bloqueos externos que no deben simularse

- Crear y configurar la aplicación en Play Console.
- Definir producto, base plan, precio, regiones y oferta gratuita de 30 días.
- Implementar backend seguro de identidad y verificación de compras mediante Google Play Developer API.
- Configurar RTDN/Cloud Pub/Sub y probar renovaciones, cancelaciones, reembolsos, revocaciones y período de gracia.
- Aceptar las declaraciones legales y de distribución que correspondan al titular.
- Cargar y probar el AAB firmado en un track interno.
- Completar Data safety, clasificación de contenido, público objetivo, acceso a la aplicación y demás formularios de Play Console.

## Datos que no se deben inventar

No completar con datos ficticios el nombre legal del titular, dirección, correo de privacidad/soporte, URL pública de privacidad, precios, períodos comerciales ni credenciales. Los datos personales o legales deben ser confirmados por el titular antes de publicar.

## Criterio de salida

PrimordiaSyn solo puede considerarse lista para revisión de lanzamiento cuando:
1. CI está verde sobre el commit exacto candidato.
2. Las pruebas físicas y de regresión del candidato están documentadas.
3. La privacidad y seguridad coinciden con el AAB Release final.
4. La licencia funciona de extremo a extremo o se retira cualquier promesa/flujo de suscripción de la versión que se vaya a distribuir.
5. El AAB está firmado correctamente y supera las pruebas del track interno.
6. La ficha, capturas, política y declaraciones están completas y aprobadas por el titular.

Hasta entonces, no publicar, no firmar ni reemplazar la aplicación instalada con datos reales.
