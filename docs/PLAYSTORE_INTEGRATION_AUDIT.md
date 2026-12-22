# Estado vigente de consolidación — 2026-12-22

Esta sección sustituye los estados anteriores de la cabecera. El resto del documento conserva el historial; para el estado actual prevalecen esta sección, el PR #11 y los resultados de CI citados.

## Ramas y trazabilidad

- Proyecto: PrimordiaSyn / `jochydlacruz01-blip/GestioPro`.
- Rama única autorizada para publicación: `playstore-production`, SHA `f9741fe3b8c2ab08befc26bd99159ab1b5b8c3e3`; no modificada.
- Candidata: `integration/primordiasyn-release-candidate`, HEAD `14baf13773670a5d5dd0588525148d7b475ce946`.
- PR #11: `integration/primordiasyn-release-candidate` → `playstore-production`; abierto, draft, no mergeado.
- Delta actual: 729 commits ahead, 0 behind; 86 archivos diferentes.
- `main` permanece intacta en `12cbfc82119ca545769122f833145b43fcbe8c70`.
- `develop` y `enterprise-development` están excluidas y no se incorporan.
- Se crearon puntos de recuperación antes de cambios de CI, perfil/factura y aislamiento de pruebas: `backup/primordiasyn-candidate-98897ad`, `backup/primordiasyn-candidate-05ec515`, `backup/primordiasyn-candidate-d1169b0`, `backup/primordiasyn-candidate-2874d82` y `backup/primordiasyn-candidate-14baf137`.

## Clasificación de ramas

| Rama | Decisión actual | Motivo |
|---|---|---|
| `demo-estable` | YA INCORPORADA / superada | 0 ahead, 16 behind de la candidata. |
| `feature/cash-bank-deposits` | YA INCORPORADA | Entidad, migración 36→37, DAO, UI y pruebas ya existen en candidata; no copiar sus commits divergentes. |
| `feature/bank-transfer-accounts` | YA INCORPORADA | 0 commits exclusivos respecto a candidata. |
| `feature/primordiasyn-settings-center` | YA INCORPORADA | 0 commits exclusivos respecto a candidata. |
| `ui/complete-visual-pass` | YA INCORPORADA | Agenda adaptativa, campos, FlowRow y cuentas de transferencia están presentes; no reimportar. |
| `ui/final-redesign-audit` | YA INCORPORADA | Mejoras de diálogos, formularios, sidebar y selectores ya están presentes en versión posterior. |
| `fix/abono-inicial-ui` | YA INCORPORADA | Texto de abono inicial está presente con padding y espaciado mejorados. |
| `fix/six-audit-findings` | YA INCORPORADA | 0 commits exclusivos respecto a candidata. |
| `firebase/demo-hardening` | PENDIENTE / no integrar a Release | Mejora funciones Demo y trial, pero añade gate de licencia Firebase en arranque Android, App Check/configuración Google Services y workflow de despliegue; requiere flavors Demo/Release y pruebas de producto. |
| `android-native` | RECHAZAR | Divergente/obsoleta: 6 ahead, 2215 behind; no copiar. |
| `release/playstore-readiness` | YA INCORPORADA | Idéntica a `playstore-production`. |
| `release/playstore-readiness-full` | DUPLICADA | Repite el delta de `ui/complete-visual-pass`. |
| `develop` / `enterprise-development` | EXCLUIDAS | No pertenecen al flujo de PrimordiaSyn. |

## Correcciones y riesgos descubiertos durante la auditoría

- Se restauró una regresión: el editor del perfil había perdido el campo RNC y el mensaje de factura WhatsApp había dejado de incluirlo. Se restauraron edición, persistencia y salida del RNC; se añadió una aserción a `ReportExportTest`.
- Se detectó que algunas pruebas instrumentadas podían borrar preferencias reales o restaurar respaldos sobre la base de datos instalada. Se aislaron contexto, Room, archivos, preferencias, WorkManager y caché; las pruebas que usan Room en memoria ya no cierran la instancia global de la aplicación.
- El editor de transferencias caja↔banco registra movimientos internos sin afectar ventas, compras, gastos o utilidad. Las pruebas instrumentadas verifican saldos y neutralidad de reportes. Sin embargo, `CashBankTransferEntity` no guarda ID de cuenta bancaria; las operaciones no están conciliadas por cuenta individual. Selección de banco por operación, pagos mixtos por cuenta y conciliación individual siguen pendientes.
- El reporte de movimientos tiene una prueba que exige una sola fila por venta y que el abono inicial no aparezca como cobro duplicado. Otra prueba verifica descuento, delivery, cobros mixtos y stock; delivery se incluye en la factura y no aumenta el costo bruto del inventario.
- Room candidata es v37. La cadena de migraciones está registrada consecutivamente desde 1→2 hasta 36→37. La evidencia instrumentada más reciente cubre el fixture Room 28→37 y algunas tablas/índices nuevos; no demuestra aún pruebas con datos representativos desde cada versión 1–27 ni validación exhaustiva de todas las columnas/índices y relaciones.
- Respaldo/restauración cubre cifrado, fotos, perfil y comprobaciones SQLite/FK; falta un ciclo exhaustivo de restauración cifrada con todos los tipos de datos y fixtures históricos.
- Firebase Demo sigue visible desde el centro de configuración y sus dependencias están en el módulo Android general. `activateDemoLicense` en el código base usa App Check no obligatorio. No se ha demostrado aislamiento del AAB Release. No eliminar dependencias a ciegas ni desplegar Demo.
- El backend Play Billing tiene contratos, validación de tokens y RTDN, y pruebas PostgreSQL; no hay integración Android `BillingClient` conectada a la UI ni backend desplegado/credenciales de producción. No anunciar trial, compra, restauración, renovación ni licencias operativas.
- Defectos que aún requieren QA funcional/manual en dispositivo: flujo de venta de producto creado por receta/producción después de editar precio y su reflejo en caja; semántica final del indicador de disponibilidad/salud de inventario; conciliación por cuentas bancarias individuales; auditoría completa de proveedores/fechas de vencimiento. No se declara cerrada ninguna incidencia sin prueba correspondiente.

## CI y artefactos — actualizado 22 dic 2026

Validación completa del HEAD `3c682336f1ddadb2a03c2d328248975747ee7fa9`:

- Android Push run `50973416091`: SUCCESS.
- Android Pull Request run `50973425393`: SUCCESS.
- En ambos runs terminaron SUCCESS los jobs `android-build`, `android-instrumented-tests` y `android-16kb-runtime-tests`.
- Android Build ejecutó unit tests, compilación de instrumentadas, exportación/verificación Room, Android Lint, inventario de dependencias, APK Debug QA, ZIP/ELF 16 KB, AAB Release sin firma, auditoría de permisos del manifiesto y Bundletool con alineación PAGE_ALIGNMENT_16K.
- Los emuladores instrumentados Android 16 y Android 15 con páginas de 16 KB terminaron SUCCESS. No se reportan fallos de infraestructura en estos dos runs.
- Backend Billing PR run `50973425286`: SUCCESS.
- Firebase Demo PR run `50973425381`: SUCCESS; pruebas únicamente, sin despliegue.
- Artefactos del Android PR run: `primordiasyn-unsigned-release-aab` (23,263,550 bytes), `primordiasyn-release-dependency-inventory`, Room schemas, unit-test reports, instrumentación Android 16, runtime Android 15 16 KB y APK Debug QA. Los artefactos expiran el 23 dic 2026.
- El AAB de revisión fue validado por Bundletool y 16 KB, pero es **unsigned / review-only**. No existe AAB Release firmado con la clave propia de PrimordiaSyn.
- `applicationId` Release: `com.gestiopro.app`; Debug conserva sufijo `.sandbox`; `minSdk 26`, `targetSdk 36`, `versionName 0.1.0`. Falta fijar versionCode/versionName comerciales y configurar firma Release propia.

## Estado de publicación

**NO APTO PARA PUBLICACIÓN.** CI Android y Backend/Demo están verdes para el HEAD citado, pero no equivalen a aprobación integral de Release. Siguen pendientes separación efectiva Firebase Demo/Release, migración/restauración histórica exhaustiva, QA funcional de caja/inventario/proveedores, conciliación bancaria individual, Billing de extremo a extremo si se decide ofrecer suscripciones, firma propia y AAB firmado, privacidad/Data Safety y ficha Play Console. No fusionar PR #11. `playstore-production` y `main` permanecen sin cambios.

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

- El workflow Android valida `push` en ramas de trabajo PrimordiaSyn y `pull_request` dirigido a `playstore-production`, `demo-estable` o `integration/**`; se retiró `main` del filtro de PR para mantenerlo fuera del circuito de consolidación.
- Se actualizó el workflow de `feature/cash-bank-deposits` para que la preparación de la firma QA también contemple PRs dirigidos a `integration/primordiasyn-release-candidate`. Esto evita que el job intente firmar con una keystore no creada.
- Ese ajuste produjo el nuevo head de PR #9: `e46b8ae5871966544f9fbe484f5c635547eacc5a`.
- Al corte de esta actualización no aparece todavía un run de Actions para ese nuevo SHA y GitHub muestra temporalmente `mergeable_state=unknown` mientras recalcula. Por tanto, PR #9 no debe fusionarse todavía.
- El run #1979 (ID `50951414705`) del SHA anterior `d3fd824...` sí terminó correctamente en los jobs `android-build`, `android-instrumented-tests` y `android-16kb-runtime-tests`; incluyó pruebas unitarias, lint, schema 37, APK Debug, AAB Release sin firmar y comprobaciones de alineación 16 KB. Este run no sustituye la validación del nuevo SHA.


## Actualización de auditoría y CI — 2026-12-21 (evidencia posterior)

Esta sección **sustituye los estados históricos contradictorios** de PR #9 y de CI que aparecen en las actualizaciones anteriores. Los registros anteriores se conservan como historial.

### Estado de ramas y commits consultados

| Rama | Último commit consultado |
|---|---|
| `playstore-production` | `f9741fe3b8c2ab08befc26bd99159ab1b5b8c3e3` |
| `integration/primordiasyn-release-candidate` | `42c71e7b22afe849a07f4b2da080eae55528b461` |
| `demo-estable` | `c588e8b9d1306a0880ef49d7609bbd8c19d2670f` |
| `feature/cash-bank-deposits` | `e46b8ae5871966544f9fbe484f5c635547eacc5a` |
| `feature/bank-transfer-accounts` | `95b235216f9087467cef6f35964d0528723e3c1d` |
| `feature/primordiasyn-settings-center` | `8e5729b9988533b7432221a16eb449007c1e6e14` |
| `ui/complete-visual-pass` | `8a982b8631f6ffbbb6df41358bff2c9d080a4516` |
| `ui/final-redesign-audit` | `004c8e2a0cefed2779b3602aa632605db1452e9c` |
| `fix/abono-inicial-ui` | `35bb569fb02b81adc75bae8e7e8050589b3ed669` |
| `fix/six-audit-findings` | `f0c2c23d371df3befe946b94e08192c0fc1eac8f` |
| `firebase/demo-hardening` | `98d90f7f0c384f5fbf6ee375bddd54124289330f` |
| `develop` | `401163e27c855363faf6edec99e732b05a31e6e8` |
| `android-native` | `107bab8ef12cf01b7aed75704527f3825d8ddcc8` |
| `release/playstore-readiness-full` | `8a982b8631f6ffbbb6df41358bff2c9d080a4516` |
| `release/playstore-readiness` | `f9741fe3b8c2ab08befc26bd99159ab1b5b8c3e3` |
| `main` | `12cbfc82119ca545769122f833145b43fcbe8c70` |

La rama `enterprise-development` se excluye completamente y no se comparó ni integró.

### Estado de ramas contra la candidata

| Rama | Diferencia contra candidata | Clasificación actual |
|---|---|---|
| `feature/cash-bank-deposits` | Sin cambios exclusivos pendientes; el PR #9 ya está integrado. | YA INCORPORADA |
| `feature/bank-transfer-accounts` | 0 ahead / 25 behind; sin archivos exclusivos. | YA INCORPORADA / OBSOLETA |
| `feature/primordiasyn-settings-center` | 0 ahead / 247 behind; sin archivos exclusivos. La candidata tiene una versión posterior del centro de configuración. | YA INCORPORADA / OBSOLETA |
| `ui/complete-visual-pass` | 7 ahead / 25 behind; tres archivos: AgendaScreen, BankTransferAccountsSettings y MainActivity. | YA INCORPORADA EN LO VISUAL; NO FUSIONAR PR #10 |
| `ui/final-redesign-audit` | 12 ahead / 31 behind; workflow y MainActivity. | INTEGRAR SELECTIVAMENTE SÓLO SI APARECE UN CAMBIO VISUAL NUEVO |
| `fix/abono-inicial-ui` | 2 ahead / 32 behind; workflow y MainActivity. | YA INCORPORADA EN LO FUNCIONAL; NO COPIAR WORKFLOW VIEJO |
| `fix/six-audit-findings` | 0 ahead / 90 behind; sin archivos exclusivos. | YA INCORPORADA / OBSOLETA |
| `firebase/demo-hardening` | 51 ahead / 5 behind; 15 archivos exclusivos, incluidos policy, App Check, Functions y workflow Demo. | PENDIENTE DE AUDITORÍA DE SEGURIDAD; NO INTEGRAR A PRODUCCIÓN |
| `develop` | Divergente; 7 commits exclusivos y 2,230 detrás. Cambios exclusivos: HTML legado y documentos. | RECHAZAR COMO FUENTE DE CÓDIGO DE APP |
| `android-native` | Divergente; 6 commits exclusivos y 2,204 detrás. Cambios en entidades, Room, SaleMath y workflow antiguos. | RECHAZAR CÓDIGO OBSOLETO |
| `release/playstore-readiness-full` | Mismo delta visual de tres archivos de PR #10. | DUPLICADA DE UI/COMPLETE-VISUAL-PASS |
| `release/playstore-readiness` | Idéntica a `playstore-production`. | YA INCORPORADA / SIN CAMBIOS |

### PR #9 y CI posterior al merge

- PR #9 fue fusionado mediante squash **únicamente en** `integration/primordiasyn-release-candidate`.
- Commit de integración: `42c71e7b22afe849a07f4b2da080eae55528b461`.
- No se modificaron `main` ni `playstore-production`.
- El workflow posterior al merge, run #1981 / ID `50957703350`, terminó con éxito en los tres trabajos principales:
  - `android-build`: success.
  - `android-instrumented-tests` (Android 16): success.
  - `android-16kb-runtime-tests` (Android 15, imagen 16 KB): success.
- Android Build incluyó unit tests, compilación instrumentada, verificación del snapshot Room, Lint, inventario de dependencias, APK Debug, AAB Release sin firmar, revisión de permisos del manifiesto y Bundletool con PAGE_ALIGNMENT_16K.
- El AAB producido es **unsigned / review-only**; no es publicable.

### PR #10: auditoría selectiva, sin merge

- PR #10 sigue abierto, en draft, base `demo-estable`, head `ui/complete-visual-pass`, SHA `8a982b8631f6ffbbb6df41358bff2c9d080a4516`; GitHub informa `mergeable=false`.
- La comparación del contenido de archivos confirmó que los ajustes de agenda para pantallas estrechas y el FlowRow de filtros ya están presentes en la candidata.
- `BankTransferAccountsSettings.kt` tiene el mismo blob SHA en candidata y rama UI: `2e9b5578dba5898b6775cf5322f43a35a90196e6`.
- No se requiere cherry-pick ni merge para esos ajustes visuales.
- La rama contiene además compartir datos de cuenta por WhatsApp mediante Intent. Es comportamiento funcional, no sólo visual; no se propone como nueva integración visual. La presencia de ese código en la candidata queda marcada para revisión funcional independiente.

### Room 28 → 37 y respaldos

- Producción permanece en Room 28; candidata en Room 37.
- Inspección estática de `GestionProDatabase.kt`: migraciones consecutivas 1→2 hasta 36→37 registradas.
- `DatabaseTransfer.kt` en candidata declara compatibilidad de respaldo entre esquemas 24 y 37, y valida tablas/campos condicionales para esquemas posteriores.
- Pruebas instrumentadas existentes recorren migraciones 28→36 sobre fixture Room 28, prueban 36→37 por separado, y verifican que las 36 migraciones estén registradas.
- **Pendiente crítico:** ejecutar una validación integral desde fixture v28 hasta el esquema Room v37 final con comprobación completa de entidades, índices, foreign keys y datos representativos; ejecutar también backup cifrado/restauración de extremo a extremo entre esos esquemas. La evidencia actual no basta para declarar cerrado el upgrade de producción.

### Firebase Demo y Play Billing

- La candidata declara Firebase Auth, Firestore y Functions como dependencias generales del módulo; no se observó separación por product flavors en el Gradle actual. El comentario que dice “aislado” no demuestra aislamiento del Release.
- `firebase/demo-hardening` añade reglas Firestore default-deny, política de entitlement, App Check Play Integrity y cambios en Functions. Son cambios relevantes para Demo, pero no se integran automáticamente en producción.
- La dependencia Play Billing 9.2.1 y el permiso `com.android.vending.BILLING` están presentes. También existe `PlayBillingGateway`, que envuelve `BillingClient`, consulta el producto/oferta, lanza el flujo y consulta compras existentes; el mismo archivo existe sin cambios en `playstore-production`. No está conectado a la interfaz ni al backend de verificación, no concede entitlements y no reconoce compras en la aplicación.
- El backend de verificación/RTDN está en el repositorio, pero el README confirma que no se ha provisionado infraestructura y requiere credenciales/servicios operativos. Por tanto, trial, compra, renovación, restauración y revocación no se consideran funcionales en producción.

### Estado de publicación y ramas protegidas

- La comparación de `playstore-production` contra la candidata muestra 705 commits de diferencia y 86 archivos modificados. Requiere revisión por archivo/área; no autoriza un merge global.
- Último SHA consultado de `playstore-production`: `f9741fe3b8c2ab08befc26bd99159ab1b5b8c3e3`.
- Último SHA consultado de `main`: `12cbfc82119ca545769122f833145b43fcbe8c70`.
- Ninguna de estas dos ramas fue modificada durante esta auditoría.
- El módulo no configura firma Release de producción en el archivo Gradle consultado. No existe evidencia de AAB firmado con la clave PrimordiaSyn.
- `applicationId` es `com.gestiopro.app`, Debug usa sufijo `.sandbox`, targetSdk 36 y versionName `0.1.0`; versionCode depende de GITHUB_RUN_NUMBER o usa 1 local.

### Clasificación global actual

**NO APTO PARA PUBLICACIÓN.** La candidata tiene CI Android verde y mejoras de caja/banco integradas, pero siguen abiertos: migración/restore integral v28→v37, separación Firebase Demo/Release, implementación y despliegue real de Billing, validación funcional de reportes/ventas/inventario/proveedores, firma AAB de producción y checklist Play Console. No crear ni fusionar el PR definitivo hacia `playstore-production` hasta cerrar esos bloqueos y obtener aprobación explícita.


## Actualización de auditoría contra la rama de publicación — 2026-12-21 (verificación adicional)

### Comparación directa con `playstore-production`

- Rama de publicación consultada: `playstore-production`, SHA `f9741fe3b8c2ab08befc26bd99159ab1b5b8c3e3`.
- Candidata consultada: `integration/primordiasyn-release-candidate`, SHA `7aa4298d1c01a3b77469014bb62de2562979d0a6`.
- La candidata está 706 commits por delante y 0 detrás de producción.
- El diff directo contiene 86 archivos: 41 Android (incluidas pruebas), 27 backend, 8 Firebase Demo, 6 documentación, 3 workflows y 1 .gitignore.
- No se ha ejecutado ningún merge ni escritura sobre `playstore-production` o `main`.

### Procedencia y clasificación reforzada

| Rama | Comparación directa con producción | Clasificación / decisión |
|---|---:|---|
| `demo-estable` | 700 ahead / 0 behind | Referencia funcional PrimordiaSyn; no fusionar por separado porque la candidata ya la contiene y añade cambios posteriores. |
| `integration/primordiasyn-release-candidate` | 706 ahead / 0 behind | Candidata; mantener como banco de integración hasta cerrar bloqueos. |
| `feature/cash-bank-deposits` | 698 ahead / 0 behind | YA INCORPORADA en candidata por PR #9; no reimportar. |
| `feature/bank-transfer-accounts` | 680 ahead / 0 behind | YA INCORPORADA / obsoleta frente a candidata; no reimportar. |
| `feature/primordiasyn-settings-center` | 458 ahead / 0 behind | YA INCORPORADA en versión posterior de candidata; no reimportar. |
| `ui/complete-visual-pass` | Revisada en PR #10; candidata contiene los ajustes visuales pertinentes | YA INCORPORADA en lo visual; PR #10 no se fusiona completo por incluir cambio funcional WhatsApp y estar no mergeable. |
| `ui/final-redesign-audit` | 686 ahead / 0 behind | INTEGRAR SELECTIVAMENTE sólo si el diff puntual contiene UI PrimordiaSyn aún ausente; no copiar workflow antiguo ni duplicados. |
| `fix/abono-inicial-ui` | 675 ahead / 0 behind | YA INCORPORADA en la candidata en lo funcional; no copiar workflow obsoleto. |
| `fix/six-audit-findings` | 615 ahead / 0 behind | YA INCORPORADA / no hay cambios exclusivos pendientes frente a candidata según comparación anterior. |
| `firebase/demo-hardening` | 751 ahead / 0 behind | PENDIENTE de aislamiento y auditoría de seguridad; no integrar en el Release Play automáticamente. |
| `android-native` | Divergente: 6 ahead / 1499 behind | RECHAZAR como fuente de integración; código nativo/Room antiguo y obsoleto frente a candidata. |

### Exclusión absoluta de proyectos ajenos

La rama `develop` queda fuera de la consolidación y no se utiliza como fuente, referencia, comparación funcional ni destino de cherry-picks: corresponde a otro proyecto y la regla del propietario es integrar exclusivamente PrimordiaSyn. También queda excluida `enterprise-development`. Ningún archivo, commit, workflow, configuración o funcionalidad de esos proyectos se copiará a PrimordiaSyn. Si la procedencia de un cambio no puede probarse como PrimordiaSyn, se excluye hasta aclararla.

### Evidencia CI PR #9

Se consultó directamente el run #1981, ID `50957703350`. Los jobs `android-build`, `android-instrumented-tests` y `android-16kb-runtime-tests` finalizaron `success`. El job Android Build incluye unit tests, compilación instrumentada, Room schema export, Lint, inventario de dependencias, APK Debug, AAB Release sin firmar, auditoría de manifiesto/permisos y validación Bundletool de páginas de 16 KB. Los jobs instrumentados ejecutaron emulador Android 16 y Android 15 con imagen 16 KB.

Esta evidencia valida el commit de integración PR #9, no convierte automáticamente el último commit documental de candidata en un build validado. No se encontró run de Actions asociado al SHA documental `7aa4298d1c01a3b77469014bb62de2562979d0a6` al consultarlo.

### Decisión de consolidación

No se crea todavía el PR definitivo hacia `playstore-production` ni se ejecuta merge: permanecen pendientes las pruebas integrales Room v28→v37 y backup cifrado/restauración, el aislamiento efectivo de Firebase Demo respecto al Release, el cierre de los defectos funcionales y la implementación/despliegue real de Billing si se desea ofrecer suscripciones. También falta la firma de producción y la validación del AAB firmado y la ficha Play Console.

Estado global: **NO APTO PARA PUBLICACIÓN**. La rama de publicación permanece intacta; la candidata y el documento de auditoría son los únicos elementos de trabajo de esta fase.
## Verificación posterior — CI de la migración Room 28→37

- Commit probado: `d0fe42ccc18952a147aa8feec89ea652518408c9`.
- Workflow run #1984: https://github.com/jochydlacruz01-blip/GestioPro/actions/runs/50962258096 — **success**.
- Jobs aprobados: `android-build`, `android-instrumented-tests` (emulador Android 16) y `android-16kb-runtime-tests` (emulador Android 15 con páginas de 16 KB).
- Pasos del job Android Build completados: unit tests, compilación de instrumented tests, validación/exportación de esquema Room, Android Lint, inventario de dependencias, Debug APK QA, verificación ZIP/ELF 16 KB, Release AAB sin firma para revisión, auditoría de permisos del manifiesto, validación Bundletool y carga de artefactos de revisión.
- La prueba instrumentada ampliada recorrió 28→37 y verificó el historial de ajustes iniciales, tabla e índice de transferencias y `PRAGMA integrity_check = ok`.
- El run #1983 fue cancelado por solapamiento de ejecuciones; no se cuenta como aprobado. El run #1984 posterior completó correctamente los tres jobs.
- El commit documental actualiza el estado, no modifica código de aplicación; el resultado CI anterior cubre el último cambio de código de la candidata.
- Comparación vigente contra `playstore-production`: 0 commits behind y 86 archivos diferentes. Se omite el contador `ahead` porque las actualizaciones documentales de esta auditoría también avanzan la candidata. La rama de publicación no fue modificada.
- Sigue pendiente revisión/decisión de producción de los componentes Firebase Demo y Play Billing backend; la existencia de pruebas/contratos no demuestra despliegue, vinculación real de Play Console ni compras operativas.



## Inventario verificable de ramas contra producción — snapshot 22 dic 2026

Base comparada: `playstore-production` en `f9741fe3b8c2ab08befc26bd99159ab1b5b8c3e3`. Los conteos de commits/archivos describen el grafo Git y no significan que todo el delta deba integrarse. Los SHA son los heads observados durante esta auditoría.

| Rama | Último commit observado | Ahead | Behind | Archivos | Clasificación / tratamiento |
|---|---|---:|---:|---:|---|
| `demo-estable` | `c588e8b9d1306a0880ef49d7609bbd8c19d2670f` | 700 | 0 | 85 | YA INCORPORADA en la candidata; referencia de estabilidad, no merge completo. |
| `integration/primordiasyn-release-candidate` | `4e686c3c0b6b15c5fcd90794f695c7933795c583` | 735 | 0 | 86 | CANDIDATA; PR #11 draft. |
| `feature/cash-bank-deposits` | `e46b8ae5871966544f9fbe484f5c635547eacc5a` | 698 | 0 | 85 | YA INCORPORADA selectivamente en candidata; no importar rama completa. |
| `feature/bank-transfer-accounts` | `95b235216f9087467cef6f35964d0528723e3c1d` | 680 | 0 | 85 | YA INCORPORADA en candidata. |
| `feature/primordiasyn-settings-center` | `8e5729b9988533b7432221a16eb449007c1e6e14` | 458 | 0 | 65 | YA INCORPORADA en candidata. |
| `ui/complete-visual-pass` | `8a982b8631f6ffbbb6df41358bff2c9d080a4516` | 687 | 0 | 85 | YA INCORPORADA selectivamente; no importar cambios funcionales duplicados. |
| `ui/final-redesign-audit` | `004c8e2a0cefed2779b3602aa632605db1452e9c` | 686 | 0 | 84 | YA INCORPORADA selectivamente; workflow histórico no se copia. |
| `fix/abono-inicial-ui` | `35bb569fb02b81adc75bae8e7e8050589b3ed669` | 675 | 0 | 84 | YA INCORPORADA en candidata. |
| `fix/six-audit-findings` | `f0c2c23d371df3befe946b94e08192c0fc1eac8f` | 615 | 0 | 84 | YA INCORPORADA en candidata. |
| `firebase/demo-hardening` | `98d90f7f0c384f5fbf6ee375bddd54124289330f` | 751 | 0 | 91 | PENDIENTE; no incorporar a Release hasta separar Demo/Release y verificar flujos. |
| `develop` | `401163e27c855363faf6edec99e732b05a31e6e8` | 7 | 1525 | 3 | EXCLUIDA por pertenecer a otro proyecto; comparación solo de metadatos, sin inspección ni integración de código. |
| `android-native` | `107bab8ef12cf01b7aed75704527f3825d8ddcc8` | 6 | 1499 | 6 | RECHAZAR: divergente y obsoleta. |
| `enterprise-development` | `11ccdf8573413ece72a0c14b5bc4f5875d6d1305` | 90 | 2 | 48 | EXCLUIDA expresamente; comparación solo de metadatos, sin inspección ni integración de código. |
| `release/playstore-readiness` | `f9741fe3b8c2ab08befc26bd99159ab1b5b8c3e3` | 0 | 0 | 0 | IDÉNTICA a producción. |
| `release/playstore-readiness-full` | `8a982b8631f6ffbbb6df41358bff2c9d080a4516` | 687 | 0 | 85 | DUPLICADA de `ui/complete-visual-pass`; no integrar aparte. |

La rama `main` se mantuvo en `12cbfc82119ca545769122f833145b43fcbe8c70`. Producción se mantuvo en `f9741fe3b8c2ab08befc26bd99159ab1b5b8c3e3`. No se ha modificado ninguna de las dos.

El snapshot registra el inventario solicitado y evita interpretar los grandes conteos ahead como autorización para integrar. La decisión de integración sigue basada en diffs y pruebas por archivo/cambio, no en el número de commits.


## Inspección independiente del AAB de revisión — 22 dic 2026

Se descargó el artefacto `primordiasyn-unsigned-release-aab` del run Android PR `50973425393` (artifact ID `17512172280`) y se inspeccionó el ZIP/AAB:

- Archivo interno: `app-release.aab`, 23,610,434 bytes.
- SHA-256 del AAB: `d15fe06850d7e42ed977f1a8cd8cc083e34060e44cd4efc5619e92fe6fc50d17`.
- `jarsigner -verify` reporta explícitamente `jar is unsigned`; no hay certificado de firma de producción. Es un artefacto de revisión, no publicable.
- `BUNDLE-METADATA/com.android.tools.build.libraries/dependencies.pb` contiene dependencias Firebase Authentication, Firestore y Functions, además de Play Billing. Esto confirma que Firebase permanece en el grafo de dependencias del AAB Release; la separación Demo/Release no está resuelta.
- Bundletool y la comprobación de alineación 16 KB ya finalizaron SUCCESS en CI. Esta inspección local adicional confirma el estado de firma y la composición de dependencias; no sustituye la inspección de manifiesto por Bundletool.
- Artefacto ZIP de Actions expira el 23 dic 2026; conservar el hash y el vínculo al run como trazabilidad.

Conclusión: el artefacto confirma dos bloqueos independientes para publicación: firma Release propia inexistente y Firebase incluido en dependencias del Release sin una decisión/aislamiento demostrado. No modificar ni eliminar Firebase a ciegas.


## Reanudación de consolidación y auditoría selectiva — 22 dic 2026

### Aislamiento Firebase Demo integrado en candidata
- PR #12, `Aislar Firebase Demo fuera del Release de PrimordiaSyn`, se integró mediante squash únicamente en `integration/primordiasyn-release-candidate`.
- Commit de integración: `38c469e06bd55a0e4985336516974d03634ac7c2`.
- Commit origen PR #12: `f725b8e5bfe16f00c8dff39c60bccebe33f0fc8a`; 7 archivos cambiados, 58 adiciones y 19 eliminaciones.
- El código Firebase Demo Auth/Firestore/Functions y Credential Manager se limita a Debug; las pantallas y autenticador de Demo están en source set Debug, con stub de Release. El panel Demo se condiciona a DEBUG.
- Run PR #12 `51038163070`: SUCCESS en los tres jobs Android. Android 16 instrumented, Android 15 runtime 16 KB, unit tests, compilación instrumentada, Room schema, Lint, guard de dependencias Release, Debug APK, AAB unsigned, auditoría de permisos, alineación ZIP/ELF y Bundletool finalizaron correctamente.
- Se inspeccionó el artefacto `primordiasyn-unsigned-release-aab` del run #51038163070. ZIP de artefacto descargado: 18,627,785 bytes; AAB interno `app-release.aab`: 18,917,345 bytes; SHA-256 `572af84e1fef6d001f9e317e16a0af38d6e7d0f90da90d08adc29e87bc2e515e`.
- `jarsigner -verify` devuelve `jar is unsigned`; este AAB es únicamente de revisión y no se puede publicar.
- El inventario `releaseRuntimeClasspath` del mismo run no contiene `firebase-auth`, `firebase-firestore` ni `firebase-functions`. Conserva `firebase-components`, `firebase-encoders`, `firebase-encoders-proto`, `firebase-encoders-json` y `firebase-annotations` como dependencias transitivas del lector de códigos / ML Kit; no son los SDK de autenticación, Firestore o Functions de Demo.
- El control de permisos del manifiesto y Bundletool pasó. La firma de producción sigue ausente.
- Punto de recuperación creado antes de la siguiente actualización documental: `backup/primordiasyn-candidate-post-firebase-isolation`, desde el commit `38c469e06bd55a0e4985336516974d03634ac7c2`.

### Revisión comparativa individual de ramas
- `feature/cash-bank-deposits` — **YA INCORPORADA**. El editor de depósitos/retiros internos y su callback ya existen en MainActivity de la candidata. La candidata conserva el paginado de movimientos y pruebas Room 28→37 que la rama antigua no contiene. Los blobs de entidades, DAO, DB y DatabaseTransfer ya habían sido cotejados; no se importan commits ni workflow antiguos.
- `ui/complete-visual-pass` — **YA INCORPORADA**. La candidata ya tiene la disposición adaptativa de Agenda, FlowRow para rangos rápidos y el mismo blob de `BankTransferAccountsSettings.kt` (incluida la acción de compartir cuenta). La comparación encontró cambios antiguos que eliminan restricciones de texto/ellipsis y reemplazan columnas adaptativas por filas, potencialmente comprimiendo controles en teléfonos; no se copian. PR #10 continúa draft y no se integra.
- `ui/final-redesign-audit` — **YA INCORPORADA / no importar delta obsoleto**. La rama conserva variantes antiguas de MainActivity y workflow. En el diff aparecen regresiones relativas a la candidata: pérdida del editor caja↔banco, botones de reembolso en fila sin adaptación a pantallas estrechas y eliminación de algunos estados vacíos/controles de altura desplazables. No se copia el archivo completo ni el workflow.
- `fix/abono-inicial-ui` — **YA INCORPORADA**. La candidata muestra el helper de abono inicial con espaciado y padding más claros que la rama histórica. No se copia el workflow ni la versión antigua de MainActivity.
- `feature/bank-transfer-accounts`, `feature/primordiasyn-settings-center`, `fix/six-audit-findings` — **YA INCORPORADAS** según comparación previa; no se detecta cambio exclusivo que justifique integración.
- `firebase/demo-hardening` — **PENDIENTE / mantener separado**. PR #8 sigue draft sobre `demo-estable`. CI actual de ese head `98d90f7f0c384f5fbf6ee375bddd54124289330f`: Android run `50931769668` y Firebase Demo run `50931769943` ambos SUCCESS. Sin embargo, su gate de licencia exige UID Firebase y entitlement ACTIVE antes de inicializar contenido/base de datos; es una protección del Demo que no debe entrar al Release de Play. App Check enforcement sigue configurable y no está activado hasta completar el registro del proveedor. No hay despliegue ni validación real con la app Demo configurada. Mantener PR #8 separado; no integrar su bloqueo global en producción.
- `android-native` — **RECHAZAR** como fuente por divergencia/antigüedad.
- `develop` y `enterprise-development` — **EXCLUIDAS**; no inspeccionar ni incorporar su código.
- `demo-estable` — referencia funcional, no rama de publicación.

### CI posterior a la integración Firebase
- La integración PR #12 disparó el run push `51041363005` sobre `38c469e06bd55a0e4985336516974d03634ac7c2`.
- En la última consulta, Android Build, Android 16 instrumented y Android 15/16 KB seguían `in_progress`; no se contabiliza como aprobado todavía. El resultado SUCCESS de PR #12 valida el commit origen; el run push valida el merge commit de candidata y debe completarse antes de cerrar este punto.
- `playstore-production` permanece en `f9741fe3b8c2ab08befc26bd99159ab1b5b8c3e3`; `main` permanece intacta en su SHA documentado. PR #11 continúa draft y sin merge.
- Estado de publicación: **NO APTO PARA PUBLICACIÓN**. Siguen pendientes firma de producción, AAB firmado, integración real de Play Billing y validación de compras, cobertura exhaustiva de migraciones/backups históricos, pruebas físicas actuales de exportación PDF/CSV, ficha y cumplimiento de Play Console.


### Cierre CI push y verificación independiente del artefacto — 22 dic 2026
- Run push `51041363005` para commit `38c469e06bd55a0e4985336516974d03634ac7c2`: los tres jobs terminaron SUCCESS: `android-build`, `android-instrumented-tests` (Android 16) y `android-16kb-runtime-tests` (Android 15 16 KB). No quedan jobs fallidos ni en ejecución.
- Artefactos conservados por Actions (expiran 23 dic 2026): AAB unsigned artifact ID `17540071653`; inventario Release ID `17539888622`; diagnósticos Android 16 ID `17539889823`; diagnósticos Android 15 16 KB ID `17541065141`; esquemas Room ID `17539268961`; reportes unitarios ID `17538154418`; Debug APK ID `17539852158`.
- AAB descargado desde ese run y verificado localmente: ZIP del artefacto 18,627,748 bytes; AAB interno 18,917,345 bytes; SHA-256 del AAB `39d8605661e35e7968754842e96c7f5495e9773a4e8b580ef93b4d2c952d93bd`. `jarsigner -verify` confirma `jar is unsigned`; revisión solamente, no publicable.
- El inventario `releaseRuntimeClasspath` confirma que Release incluye `com.android.billingclient:billing:9.2.1`, pero no demuestra integración funcional: la inspección de código previa no encontró `BillingClient`, `PurchasesUpdatedListener`, `launchBillingFlow` ni consulta de productos en Android. Firebase Auth, Firestore y Functions no están presentes en el runtime Release; los únicos módulos Firebase listados son componentes/encoders/annotations transitivos del escáner/ML Kit.
- CI del commit de integración y artefacto coinciden; no hay evidencia de firma de producción ni de transacciones Billing end-to-end.
- Comparación actual de candidata con producción: 739 commits ahead, 0 behind; 86 archivos diferentes en el snapshot de GitHub. El contador ahead incluye commits históricos y documentación; no equivale a 739 mejoras nuevas ni a permiso para merge.
- `playstore-production` permanece en `f9741fe3b8c2ab08befc26bd99159ab1b5b8c3e3`; `main` permanece intacta. PR #11 sigue draft y sin merge.


### Auditoría ampliada de Room y respaldos — límites de cobertura
- Room declara esquema actual v37 y la lista de migraciones registra 36 saltos consecutivos 1→2 hasta 36→37; existe una prueba explícita que verifica los 36 enlaces.
- El artefacto de esquemas exportados del run push contiene solo snapshots 26, 27, 28 y 37. No hay snapshots exportados 1–25 ni 29–36 en el artefacto.
- `DatabaseTransfer` acepta backups de base de datos desde v24 hasta v37. Por tanto, los esquemas 1–23 no están admitidos como backups de restauración por este importador, aunque la cadena Room de instalación enumera migraciones 1→37.
- Pruebas instrumentadas encontradas: migraciones puntuales 12→13 hasta 27→28; migración secuencial 28→37 con verificación de datos, tabla/índice de auditoría de saldos, tabla de transferencias internas e `integrity_check`; pruebas de respaldo legacy v24 y v25; además de un test v8→37 que construye una base desde esquema actual y la rebobina eliminando columnas/tablas. Este último comprueba ejecución de la cadena, pero no sustituye una fixture real exportada de Room v8.
- La suite no demuestra con fixtures históricas independientes todos los puntos de partida 1–37, ni todos los caminos reales de backup cifrado por cada versión admitida. Tampoco prueba exhaustivamente cada entidad, columna, índice, FK y dato de negocio desde cada esquema antiguo.
- El test de backup completo verifica una ida/vuelta de base, perfil del negocio y fotos; otros tests comprueban SQLCipher, pin incorrecto, payload inválido, integridad SQLite y recuperación interrumpida. Aun así, no se debe describir la compatibilidad histórica como exhaustiva.
- Decisión: **Room y respaldo pasan el CI actual, pero la auditoría histórica completa permanece PENDIENTE**. No reconstruir ni descartar bases de usuarios. Se requiere ampliar fixtures representativas v24–v37 (y clarificar si se deben admitir backups anteriores a v24) antes de elevar el estado de publicación.


### Configuración de identidad y versión Release observada
- `namespace` y `applicationId` de producción: `com.gestiopro.app`.
- Debug añade `.sandbox`, resultando `com.gestiopro.app.sandbox`; la separación del identificador está configurada.
- Nombre visible: `PrimordiaSyn`.
- `minSdk=26`, `compileSdk=36`, `targetSdk=36`.
- `versionName=0.1.0`; `versionCode` toma `GITHUB_RUN_NUMBER` en CI y cae a 1 localmente. Antes de publicar debe fijarse y verificar una secuencia de versión de producción, no reutilizar el fallback local.
- El build script configura firma solo para Debug QA si existen credenciales/keystore; no declara signingConfig de Release. El AAB Release de CI es unsigned, como se verificó.
- El manifiesto declara BILLING y POST_NOTIFICATIONS, FileProvider no exportado, cleartext deshabilitado y backup de Android deshabilitado. La auditoría automatizada de permisos/manifest pasó.
- Google Play Billing SDK 9.2.1 y permiso BILLING están presentes, pero no hay implementación de cliente ni validación end-to-end; no anunciar trial de 30 días ni licencias.


### Corrección de precisión — verificación del HEAD actual `313090c9187f4bf500c51c72dec17e7b61e88e24` — 22 dic 2026
- La revisión actual del código confirma que `PlayBillingGateway.kt` sí contiene un transporte Android real de Google Play Billing: conexión, consulta de producto/ofertas, lanzamiento del flujo y consulta de suscripciones existentes. Por tanto, la afirmación histórica anterior de que no existía `BillingClient` era demasiado amplia y queda corregida.
- El gateway no está conectado desde `MainActivity.kt` ni desde `PrimordiaSynSettingsCenter.kt`; no se encontró flujo UI que lo invoque, ni envío de tokens al backend desde la app. Tampoco hay evidencia de acknowledge/entitlement posterior a verificación, ni prueba end-to-end de compra, restauración, renovación, cancelación, reembolso o revocación. El gateway declara expresamente que no concede entitlement ni confirma compras. **Billing sigue incompleto y no se anuncia como operativo.**
- Firebase Demo sí está aislado por variante en el HEAD actual: Auth, Firestore, Functions y Credential Manager están declarados como `debugImplementation`; la tarjeta real vive en `src/debug` y `src/release` contiene un stub sin llamadas Firebase. `PrimordiaSynSettingsCenter` invoca la tarjeta, pero la resolución de fuente selecciona la implementación Debug o el stub Release. El job CI `Verify Release excludes Firebase Demo SDKs` finalizó SUCCESS en el run PR `51045911791`.
- Estado CI del HEAD documental `313090c...`: run PR `51045911791` finalizado SUCCESS en `android-build`, `android-instrumented-tests` (Android 16) y `android-16kb-runtime-tests` (Android 15 con páginas 16 KB). Los jobs Backend Billing `51045911756` y Firebase Demo `51045911763` también finalizaron SUCCESS; Firebase Demo ejecuta tests, no despliegue.
- La corrección anterior no cambia los bloqueos: fixtures históricos exhaustivos de Room/backups pendientes, integración Billing end-to-end pendiente, firma Release propia/AAB firmado ausentes, QA física reciente de PDF/CSV pendiente y checklist Play Console incompleto. PR #11 continúa draft y sin merge.


### Resultado definitivo CI del HEAD `9adcf07ec716edc2010e1ce4d6a24f090487a03b` — 22 dic 2026
- Run Android PR `51047790430`: `android-build` SUCCESS; `android-instrumented-tests` SUCCESS; `android-16kb-runtime-tests` SUCCESS.
- Run Firebase Demo `51047790535`: `test-demo-license-service` SUCCESS.
- Run Billing Backend `51047790370`: `backend-unit-and-postgres-tests` SUCCESS.
- Estos resultados validan los pipelines automatizados ejecutados en CI. No equivalen a QA física, despliegue de servicios, transacciones reales de Play Billing, fixtures históricos completos de Room ni firma/publicación del AAB.


### Inspección independiente del AAB y grafo Release — run `51047790430` — 22 dic 2026
- Artefacto descargado: `primordiasyn-unsigned-release-aab` (ID `17543470648`). AAB extraído: 18,917,347 bytes; SHA-256 `5ee37f2da728981b94cbafc0b75e3b268a80005f83d7cd6ee3cadec3bc903f8d`.
- `jarsigner -verify` devuelve `jar is unsigned`; el AAB no está firmado y no es publicable.
- Inventario runtime Release descargado (artifact `17541004246`, archivo `primordiasyn-release-runtime-dependencies.txt`). No contiene `firebase-auth`, `firebase-firestore` ni `firebase-functions`. Sí conserva `firebase-components` y encoders transitivos asociados a ML Kit, además de `com.android.billingclient:billing:9.2.1`.
- Hash del ZIP del AAB artifact: `9521a134b534d4f71cdaf88a2524c6b5407b7c2557f02bc079bf80356f672804`; hash del ZIP del inventario: `e1d6caf1764c97d6851aeabf16afbf468f428dc245d18c85c68110bbccfc5b7f`.
- La inspección independiente confirma el guard de Firebase Release y la ausencia de firma. Billing SDK está en runtime, pero la integración comercial end-to-end sigue pendiente.

---

## Revisión de cierre y estado real de candidata — 22 dic 2026 (corte posterior)

Esta sección prevalece sobre cualquier SHA, conteo de commits/archivos o resultado de CI anterior que aparezca en el historial de este documento.

### Identidad exacta del corte

- HEAD de `integration/primordiasyn-release-candidate`: `5d5ad482d6c86370d88000d793410d7fe89699db`.
- Base `playstore-production`: `f9741fe3b8c2ab08befc26bd99159ab1b5b8c3e3`.
- Comparación: 751 commits ahead, 0 behind, 90 archivos cambiados.
- PR #11 sigue abierto, Draft, `mergeable=true`, no mergeado.
- No se modificó `playstore-production` ni `main`; no se realizó merge.

### Validación automatizada confirmada para este HEAD

- Android workflow run `51121055167`: SUCCESS.
  - `android-build`: SUCCESS.
  - `android-instrumented-tests`: SUCCESS.
  - `android-16kb-runtime-tests`: SUCCESS.
  - `commit-room-schemas`: SKIPPED.
  - `Publish resolved Gradle dependency graph`: SKIPPED.
- Billing Backend run `51121055044`: SUCCESS (`backend-unit-and-postgres-tests`).
- Firebase Demo run `51121055219`: SUCCESS (`test-demo-license-service`); no deployment.
- Los tres runs pertenecen al HEAD indicado. Los dos jobs omitidos no se contabilizan como validaciones ejecutadas.
- El estado combinado de commit no expone status contexts adicionales. La validación se basa en las conclusiones de los workflow runs/jobs, no en asumir checks inexistentes.

### Revisión funcional adicional del código vigente

- **Caja / venta de producto de producción o receta:** el flujo de UI crea el encabezado, líneas de venta y cobro inicial dentro de la transacción Room. El reporte de caja suma los registros de `payments` y otros cobros según método de pago. El precio editado se persiste en `products.priceCents`; las líneas de venta guardan una instantánea de `unitPriceCents`. La inspección estática no reproduce ni descarta el caso reportado de producto producido, precio editado y reflejo en caja. No se encontró una prueba instrumentada específica que cubra la secuencia completa de producción → editar precio → vender → comprobar caja. Incidencia sigue abierta para prueba E2E en dispositivo/DB aislada.
- **Indicador de inventario:** el panel actual presenta salud de inventario por cantidad de productos evaluados, no porcentaje de unidades físicas disponibles. Los productos sin demanda positiva quedan como “no evaluados”; los que tienen demanda se clasifican según punto de reposición y agotamiento. Por tanto, el porcentaje no debe interpretarse como porcentaje de unidades disponibles. El comportamiento requiere aclarar etiqueta/definición con QA y contrastar con el caso real del Xiaomi; no se alteró el cálculo sin confirmar el indicador que debe mostrar el producto.
- **Transferencias bancarias:** las transferencias internas caja↔banco reconcilian los saldos agregados y las pruebas verifican que no se contabilicen como venta, compra o gasto. La entidad vigente no vincula el movimiento a una cuenta bancaria individual; conciliación por cuenta específica sigue pendiente.
- **Proveedores:** existen saldos iniciales y estados de cuenta, pero la auditoría de fechas de vencimiento, días vencidos, abonos/reversiones y exportación auxiliar requiere pruebas funcionales de extremo a extremo y no queda certificada por el CI actual.
- **Diagnóstico de transacciones:** el guardado registra en Logcat tipo, etapa, clases de excepción, identificador de operación y stack trace. El mensaje no incluye expresamente nombre de cliente, producto ni importe, pero el stack trace completo y mensajes de excepción pueden revelar detalles internos; no se declara sanitización completa ni se modificó sin pruebas.
- **Comunicaciones externas y privacidad:** la inspección sigue siendo estática. No se ha ejecutado captura dinámica de DNS/TLS/hosts del AAB Release bajo escenarios reales. Política pública HTTPS, Data Safety definitiva, datos legales del responsable y prueba dinámica siguen pendientes.

### Criterio de cierre

La candidata está consolidada en cuanto a ramas seleccionadas, trazabilidad y CI exitoso para el HEAD anterior. No se marca como cerrada la incidencia de caja tras producción/precio, la semántica de inventario, conciliación por cuenta bancaria, auditoría funcional de proveedores ni captura dinámica de comunicaciones porque no hay evidencia reproducible que lo demuestre. No se debe resolver por cambios especulativos en lógica financiera, Room o inventario. Los siguientes cambios de código deberán incluir pruebas de regresión específicas y volver a ejecutar los workflows Android, Billing y Firebase que resulten afectados.
