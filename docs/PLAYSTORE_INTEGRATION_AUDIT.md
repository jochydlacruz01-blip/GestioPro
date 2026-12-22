# Auditoría integral de integración — PrimordiaSyn

Fecha de corte: 2026-12-21  
Rama base de esta candidata: `demo-estable`  
Rama de trabajo: `integration/primordiasyn-release-candidate`

## Propósito y límites

Esta rama es un espacio aislado para consolidar y validar la futura versión de PrimordiaSyn. No autoriza ni ejecuta cambios en `main` o `playstore-production`. No se integran ramas completas por volumen o antigüedad: cada mejora debe seleccionarse por diff, compatibilidad, pruebas y ausencia de duplicados.

Queda fuera de alcance cualquier rama ajena a PrimordiaSyn/GestioPro. Los componentes de Firebase Demo deben separarse de la publicación de Play Store, sin retirar accidentalmente servicios que una arquitectura de licencias aprobada pudiera necesitar.

## Estado de ramas y propuestas revisadas

| Rama / PR | Hallazgo comprobado contra `demo-estable` | Decisión |
|---|---|---|
| `feature/cash-bank-deposits` / PR #9 | 15 commits ahead, 18 behind; diff de 8 archivos. Añade transferencias internas caja↔banco, tabla Room y migración 36→37, DAO, UI y pruebas. | Candidato a incorporar en esta rama tras repetir CI contra esta base y revisar cálculos/reportes/backup. PR #9 sigue abierto y draft; no fusionado. |
| `ui/complete-visual-pass` / PR #10 | 7 ahead, 20 behind; diff de AgendaScreen, BankTransferAccountsSettings y MainActivity. Cambios adaptativos y compartir cuentas. | Selección visual útil, pero PR #10 aparece no fusionable y sin CI confirmado. Resolver la causa antes de incorporar. |
| `ui/final-redesign-audit` | 12 ahead, 26 behind; diff limitado a workflow y MainActivity. Sus funciones de códigos de barras, SKU y paginación ya están presentes en `demo-estable`. | No copiar funcionalidades duplicadas. Comparar únicamente cambios restantes de UI y conservar el workflow v37 de la base. |
| `fix/abono-inicial-ui` | 2 ahead, 27 behind; diff de workflow y MainActivity. Abonos/saldos iniciales ya están presentes en `demo-estable`. | No copiar la función ya existente. Workflow de esa rama valida Room 36 y no es compatible sin actualización a 37. |
| `android-native` | 6 ahead, 2199 behind; cambios en entidades, base de datos y SaleMath. Base Room versión 2 frente a versión 37 en `demo-estable`. | No fusionar ni copiar entidades/migraciones. SaleMath coincide funcionalmente con la base (BigInteger, redondeo half-up y control de overflow); no hay mejora pendiente que justifique trasplante. |
| `feature/primordiasyn-settings-center` | 0 ahead, 242 behind; sin archivos exclusivos contra la base. | Ya absorbida o sin cambios exclusivos; no reimportar. |
| `feature/bank-transfer-accounts` | 0 ahead, 20 behind; sin archivos exclusivos contra la base. | Ya absorbida o sin cambios exclusivos; no reimportar. |
| `fix/six-audit-findings` | 0 ahead, 85 behind; sin archivos exclusivos contra la base. | Sin cambios exclusivos por trasladar. |
| `firebase/demo-hardening` | 51 commits ahead; contiene cambios de autenticación, entitlement, Firebase Functions y workflow de despliegue demo. | No integrar completa en Play Store. Separar lo que sea estrictamente necesario y aprobado para una arquitectura de licencia. |
| `develop` | Divergente, con documentación y un HTML legado en sus cambios exclusivos. | No integrar completa; revisar sólo cambios puntuales si aportan algo vigente. |

## Pull requests existentes

### PR #9 — caja y banco
- Head: `feature/cash-bank-deposits`; base original: `demo-estable`.
- Estado consultado: abierto, draft, mergeable.
- Añade `CashBankTransferEntity`, tabla e índice, DAO, migración Room 36→37, soporte de validación/restauración de esquema 37, pantalla para registrar depósitos/retiros y pruebas instrumentadas.
- CI del commit `d3fd82468ca72373520abf44d4050f7d282446fc` fue reportado previamente como exitoso para build Android, instrumentadas y pruebas Android 16 KB.
- Antes de incorporarlo a esta rama se debe volver a ejecutar CI sobre el head y la base actuales, y verificar que el artefacto conserva package ID, firma QA y migraciones.

### PR #10 — adaptabilidad visual
- Head: `ui/complete-visual-pass`; base original: `demo-estable`.
- Estado consultado: abierto, draft, no mergeable.
- Incluye adaptación de Agenda a pantallas estrechas, botones/espaciado, compartir cuenta bancaria y FlowRow para filtros rápidos.
- No marcar listo ni fusionar hasta resolver el estado no mergeable y obtener CI verde.

## Hallazgos técnicos de la base `demo-estable`

### Android / publicación
- `applicationId`: `com.gestiopro.app`.
- `minSdk`: 26; `targetSdk`: 36; `compileSdk`: 36.
- Debug añade `.sandbox`, por lo que QA Debug queda aislada como `com.gestiopro.app.sandbox`; Release conserva `com.gestiopro.app`.
- `versionCode` depende de `GITHUB_RUN_NUMBER` o usa 1 localmente; `versionName` actual: `0.1.0`.
- El manifiesto declara `com.android.vending.BILLING`.
- La salida de publicación debe ser AAB Release firmado con la clave de producción independiente de la clave QA; no usar APK Debug como artefacto de Play Store.

### Room / respaldos
- La base declara Room versión 37 y el workflow de `demo-estable` valida el snapshot 37.
- PR #9 añade migración 36→37 para transferencias caja↔banco y actualiza DatabaseTransfer y pruebas de restauración.
- Mantener una cadena secuencial de migraciones y verificar tanto apertura normal como importación/restauración de respaldos cifrados. No copiar esquemas Room 36 ni migraciones de la rama antigua.

### Firebase Demo y licencia Play
- `android/app/build.gradle.kts` aplica Google Services sólo si existe `google-services.json`, pero incluye actualmente Firebase Auth, Firestore y Functions como dependencias generales.
- `FirebaseDemoLicenseCard.kt` es una interfaz separada de licencia Demo. La dependencia no debe llegar al paquete Release si no forma parte de la arquitectura aprobada de Play Store.
- El transporte `PlayBillingGateway` existe, pero la documentación confirma que no está conectado a la interfaz principal, no hay endpoint backend desplegado ni reconciliación autoritativa y el cliente no concede ni restaura entitlement.
- No afirmar que la prueba de 30 días, compras, renovaciones, restauraciones o licencias están operativas.
- Antes de retirar Firebase, determinar si la autenticación Firebase es requisito del backend de licencias propuesto. No quitar dependencias a ciegas: separar Firebase Demo del producto y decidir explícitamente si se conserva otro proveedor de identidad/backend.
- No activar cobros ni crear productos/precios sin aprobación expresa. No exigir habilitar facturación de Google Cloud como condición para compilar o subir el AAB.

## Matriz de integración pendiente

| Área | Trabajo necesario | Evidencia de cierre |
|---|---|---|
| Caja↔banco | Incorporar PR #9 en esta rama; revisar saldo, historial, reportes, respaldo/restauración y que transferencias no se cuenten como ventas/ingresos/gastos/utilidad. | CI completo, pruebas DAO e instrumentadas, migración 36→37 y restauración 24–37 verificadas. |
| UI adaptable | Resolver PR #10; revisar pantallas pequeñas/tablet y cambios de Agenda/cuentas/filtros. | Diff aprobado, mergeable, CI verde; sin cambios de negocio involuntarios. |
| UI completa | Inventario de pantallas y estados, navegación, overflow, teclado, orientación, tablet/teléfono y tema PrimordiaSyn original. | Auditoría visual completa en emuladores y después validación física Xiaomi cuando se declare UI cerrada. |
| Ventas/caja | Reproducir venta de producto de producción con precio editado y verificar que el importe se refleje en caja; revisar descuentos, abonos, pagos mixtos y devoluciones. | Pruebas unitarias/DAO/instrumentadas con importes y saldos reconciliados. |
| Inventario | Corregir porcentaje/indicador de disponibilidad para 1, 2 y 5 unidades, stock mínimo y múltiples productos. | Pruebas de límites y visualización coherente; no inferir disponibilidad sólo del número de productos. |
| Reportes/WhatsApp | Corregir duplicación de venta en reporte y mostrar importe final descontado en mensaje WhatsApp. | Exportaciones PDF/CSV y mensaje verificados con datos controlados. |
| Costos adicionales | Confirmar que delivery/costo extra opcional se sume a factura pero no al costo unitario del inventario. | Pruebas de total, margen y costo de existencias. |
| Proveedores | Auditar saldos iniciales, facturas, abonos, reversos, vencimientos, días de atraso y auxiliar exportable. | Conciliación CxP con movimientos de prueba y exportación PDF/CSV. |
| Moneda | Mantener DOP por defecto para negocios existentes y validar USD en UI, reportes, WhatsApp, respaldo y restauración. | Pruebas de ida/vuelta y persistencia. |
| Backup/restore | Verificar migraciones, cifrado, recuperación interrumpida, integridad y restauración sobre instalación limpia. | Instrumentadas verdes y prueba de backup/restore antes de publicar. |
| Seguridad | Revisar SQLCipher, exportaciones/compartición, permisos, autenticación, secretos, firma y dependencias. | Auditoría sin secretos en repo/APK, revisión de permisos y reporte de dependencias. |
| Firebase Demo | Quitar del artefacto de Play Store las pantallas/funciones/dependencias exclusivas Demo una vez validado el reemplazo de identidad/licencia. | Inspección del árbol de dependencias y del AAB Release; no Firebase Demo UI ni endpoints Demo en producción. |
| Play Billing | Conectar UI, backend seguro, verificación Play Developer API, RTDN, restauración, grace period, reembolso/revocación y modo offline. | Pruebas de licencia en track interno con testers; backend operativo y seguridad validada. |
| Play Console | Completar cuenta/desarrollador, ficha, icono, capturas, clasificación, Data Safety, política de privacidad, soporte y productos de suscripción cuando se aprueben. | Checklist de Play Console completo y revisión de políticas. |
| Release | Configurar firma AAB, versionado, R8/proguard, permisos, target API, 16 KB, artefacto reproducible y rollback. | AAB firmado, hash, commit y versionCode vinculados; CI y pruebas finales verdes. |

## Secuencia segura propuesta

1. Mantener esta rama aislada y actualizar auditoría con evidencia.
2. Resolver PR #9 y traer caja↔banco a esta candidata; volver a ejecutar CI.
3. Resolver PR #10 y seleccionar sólo los cambios visuales no duplicados.
4. Revisar pantallas y corregir los defectos funcionales ya identificados sin alterar datos existentes.
5. Separar Firebase Demo de la versión Play; decidir y terminar la arquitectura real de licencias antes de habilitar compras.
6. Completar auditorías de Room, respaldos, seguridad, moneda, ventas, inventario, proveedores y exportaciones.
7. Ejecutar CI completo, pruebas unitarias/instrumentadas, pruebas Android 16 KB, AAB Release firmado y QA controlado.
8. Sólo después de aprobación explícita, preparar el PR final hacia la rama de publicación. `main` y `playstore-production` permanecen intactas hasta entonces.

## Criterio de aceptación

No se declara lista para Play Store mientras exista cualquiera de estos puntos: PR crítico sin integrar, CI rojo/ausente, migración o restauración no verificada, defectos P0/P1 abiertos, Firebase Demo incluido en Release sin aprobación, compra/licencia anunciada sin backend funcional, AAB sin firma de producción validada o ficha/políticas de Play Console incompletas.


## Actualización de verificación y estado de integración (2026-12-21)

- Se creó `integration/primordiasyn-release-candidate` desde `demo-estable`.
- Se añadió este documento de auditoría en un commit aislado. La comparación de la candidata contra `demo-estable` muestra únicamente este documento; no se modificó lógica de la aplicación.
- Se retargeteó el PR #9 desde `demo-estable` a `integration/primordiasyn-release-candidate`. Sigue abierto y en borrador, y GitHub lo reporta `mergeable_state=clean`. No se ha fusionado.
- El head de PR #9 es `d3fd82468ca72373520abf44d4050f7d282446fc`. Existe un run de GitHub Actions #1979 (ID `50951414705`) con conclusión `success`, pero fue generado antes del cambio de base. Debe confirmarse un run posterior al retarget antes de fusionar.
- PR #10 tiene `mergeable_state=dirty` en GitHub: existen conflictos de merge pendientes. No hay runs de Actions asociados al head `8a982b8631f6ffbbb6df41358bff2c9d080a4516`. No retargetear ni integrar hasta resolver los conflictos y validar CI.
- `demo-estable` está 700 commits por delante de `playstore-production` (86 archivos diferentes en la comparación). Por eso esta candidata es un banco de integración/auditoría, no una autorización para volcar todo el contenido sobre producción. La consolidación final debe revisar los 86 archivos y conservar únicamente lo que corresponda a la versión aprobada.
- La comparación entre `main` y `playstore-production` muestra divergencia (la rama de publicación tiene 1,529 commits exclusivos y está 12 commits detrás de `main`). No resolver esa divergencia mediante merge masivo.

## Bloqueos actuales

1. PR #9: esperar CI nuevo sobre la base candidata; después revisar el diff final y fusionar sólo en la candidata.
2. PR #10: identificar y resolver conflictos de los tres archivos del PR; ejecutar CI; sólo entonces evaluar integración selectiva.
3. Firebase Demo: verificar dependencias transitivas y puntos de entrada antes de retirar la pantalla y librerías demo de Release. Play Billing sigue sin backend ni flujo conectado.
4. Defectos funcionales previamente reportados (ventas/caja, porcentaje de inventario, duplicación de reportes, importe final con descuento en WhatsApp y costo extra de entrega) requieren pruebas/reproducción y corrección independiente.
5. El cierre Play Store requiere AAB Release firmado con la clave de producción, versionCode/commit/hash trazables, políticas/ficha completas y track interno. No hay evidencia en esta auditoría de que estos elementos estén cerrados.


## Seguimiento de CI para la candidata (2026-12-21)

- Se habilitaron los disparadores `push` y `pull_request` para `integration/**` en el workflow Android de esta rama candidata.
- Se actualizó el workflow de `feature/cash-bank-deposits` para que la preparación de la firma QA también contemple PRs dirigidos a `integration/primordiasyn-release-candidate`. Esto evita que el job intente firmar con una keystore no creada.
- Ese ajuste produjo el nuevo head de PR #9: `e46b8ae5871966544f9fbe484f5c635547eacc5a`.
- Al corte de esta actualización no aparece todavía un run de Actions para ese nuevo SHA y GitHub muestra temporalmente `mergeable_state=unknown` mientras recalcula. Por tanto, PR #9 no debe fusionarse todavía.
- El run #1979 (ID `50951414705`) del SHA anterior `d3fd824...` sí terminó correctamente en los jobs `android-build`, `android-instrumented-tests` y `android-16kb-runtime-tests`; incluyó pruebas unitarias, lint, schema 37, APK Debug, AAB Release sin firmar y comprobaciones de alineación 16 KB. Este run no sustituye la validación del nuevo SHA.
