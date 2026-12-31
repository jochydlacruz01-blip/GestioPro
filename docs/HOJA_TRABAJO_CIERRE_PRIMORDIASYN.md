# Hoja maestra de trabajo — cierre de PrimordiaSyn

**Rama de publicación:** `playstore-production` (protegida; no modificar durante esta auditoría).  
**Rama de trabajo actual:** `fix/cash-bank-transfer-reversal-ui`, PR #37 → `integration/primordiasyn-release-candidate-2026-12-24`.  
**Repositorio:** `jochydlacruz01-blip/GestioPro`  
**Regla:** esta hoja es el registro único de pendientes, correcciones, pruebas y evidencias. Actualizarla en cada lote de trabajo. No marcar como terminado sin evidencia reproducible.

## Estado vigente — 2026-12-30 (corte de cierre CI)

- HEAD de PR #37: `c57b3e0717361190df2ae783e0b615bd8d2ce21c`; PR abierta, Draft, `mergeable=true`, no fusionada. El diff contra la base contiene 26 archivos; el conteo acumulado de commits/archivos no equivale a funcionalidades nuevas.
- CI completo del commit de código `4693883a38661e7ce3173b44c9deda48663f8908`: run `52861407042` — **SUCCESS** en `android-build`, `android-instrumented-tests` (Android 16) y `android-16kb-runtime-tests` (Android 15/16 KB).
- CI del HEAD documental intermedio `14e87fb9b05e853959dee190afb0be23ed5d541d`: run `52864803266` — **SUCCESS** en los tres jobs Android.
- CI del HEAD actual `c57b3e0717361190df2ae783e0b615bd8d2ce21c`: run `52864842420` — **SUCCESS** en `android-build`, `android-instrumented-tests` (Android 16) y `android-16kb-runtime-tests` (Android 15/16 KB). El job de publicación del grafo de dependencias aparece `SKIPPED` por condición del workflow y no se cuenta como validación ejecutada.
- En el build del HEAD actual pasaron unit tests, compilación de instrumentadas, Room schema v46, Lint, inventario de dependencias Release, guard de Firebase Demo, APK Debug, auditoría del Manifest, AAB Release sin firma, Bundletool y alineación de 16 KB. El AAB es sólo de revisión; no está firmado ni publicado.
- Room actual: **v46**; snapshots 44–46 versionados. Las pruebas de backup/restore cubren datos de negocio, pagos, devoluciones, inventario, producción, cuentas DOP/USD, aperturas, ledger y transferencias/reversiones, conservando monedas históricas NULL.
- Reversiones bancarias: conservan el original, validan cuentas/monedas, reconcilian movimientos compensatorios en reintentos, bloquean doble reversión y no ofrecen reversión para referencias huérfanas, importes no positivos o monedas no verificadas.
- Historial bancario: las pruebas verifican deduplicación por origen + referencia, colisiones de IDs entre tablas, saldo independiente del ledger por cuenta y conciliación de reversión cuando el período incluye únicamente la reversión. Las operaciones históricas sin cuenta identificable permanecen separadas y no se distribuyen ni se mezclan con cuentas.
- Corrección contable de devoluciones de proveedor: las devoluciones válidas con importe positivo y settlement reconocido reducen compras incluso si el encabezado histórico no tiene líneas; encabezados incompletos o settlement inválido quedan excluidos. Los reembolsos pendientes no se cuentan como entrada de efectivo hasta completarse. CI de esta corrección: runs `52775519284` y `52775643086`, SUCCESS.
- Producción: se evita mostrar ganancia estimada cuando precio y costo no tienen moneda coincidente o falta costo unitario. No se realiza conversión ni se modifica fórmula contable.
- Convivencia PR #39: comparación estática de los dos hunks de `MainActivity.kt` confirma que los cambios son compatibles conceptualmente, pero requieren una composición explícita si se decide integrarlos más adelante: conservar el `LaunchedEffect` dependiente de moneda/fechas de PR #37 y sus consultas de aperturas/historial legacy; mantener `bankAccounts` para selectores operativos y cargar por separado `bankAccountsForManagement` mediante `activeBankAccountsForManagement()` para el panel administrativo. La prueba de cuenta legacy sin número de PR #39 es complementaria. **No se copiaron commits ni código de PR #39; ambas PR permanecen separadas.** Su CI propio y su QA física no se consideran aprobados por el CI de PR #37.
- Review threads de PR #37: ninguno registrado en la consulta actual.
- Pendiente externo a CI: QA física aislada en Xiaomi y tableta Samsung, especialmente historial, reversión, cuentas, saldos y aperturas por moneda. No se declara aprobada sin ejecución real en los dispositivos.
- Alcance adicional: los cambios de `ProductionModuleEditor.kt` son complementarios y no pertenecen directamente al objetivo bancario; se mantienen identificados como posible separación de alcance, sin retirarlos a ciegas por su relación con snapshots y validaciones de moneda.
- PR #37 no se fusiona todavía. No modificar `main` ni `playstore-production`, no integrar PR #39, no reconstruir DB ni hacer backfill, no firmar ni publicar AAB.


## Referencia histórica

Los registros y tablas que siguen documentan lotes anteriores (principalmente del 10–11 de diciembre). Se conservan para trazabilidad, pero sus ramas, versiones Room, SHAs, runs y estados P0/P1 no describen por sí solos la situación actual. Para el estado operativo prevalece la sección vigente anterior.

## Leyenda

- **CONFIRMADO**: usuario o CI aporta evidencia directa.
- **CORREGIDO + CI**: cambio en código y regresión automatizada aprobada.
- **PENDIENTE**: requiere inspección, corrección o prueba.
- **BLOQUEADO FÍSICO**: requiere dispositivo real; no se simula como aprobado.

## A. Correcciones ya cerradas

| ID | Área | Resultado | Evidencia |
|---|---|---|---|
| DONE-01 | Venta mixta | **CONFIRMADO por el usuario como resuelto**. Retirar el error `length=0; index=0` de pendientes. | Confirmación explícita del usuario, 2026-12-10. Mantener regresión, no exigir repetición sin motivo. |
| DONE-02 | KPI ventas del día | **CORREGIDO + CI**. Las anulaciones de ventas creadas en días anteriores ya no reducen ventas del día actual. | Commit `a84e6725e6c5e1fa4039f096358fd889ebf589ed`; test actualizado en `c159da695f59f1301d9c897cac1aba3ce79c19f8`; CI #881 aprobado. |
| DONE-03 | Anulación de gastos | **CORREGIDO + CI**. Rechaza una fecha de anulación anterior a la fecha original. | Commit `a84e6725e6c5e1fa4039f096358fd889ebf589ed`; test de regresión en `c159da695f59f1301d9c897cac1aba3ce79c19f8`; CI #881 aprobado. |
| DONE-04 | Backups y restauración | Usuario confirmó creación y restauración de respaldo reciente y antiguo. | Evidencia comunicada por el usuario; mantener pruebas de extremos y compatibilidad. |
| DONE-05 | WhatsApp | Usuario confirmó funcionamiento de mensajes. | Evidencia comunicada por el usuario; conservar regresiones por tipo de mensaje. |
| DONE-06 | Rotación | Usuario informó que la rotación funciona en una prueba física. | No generalizar a todos los formularios ni a muerte real del proceso. |
| DONE-07 | Compra mixta | Usuario informó funcionamiento correcto. | Confirmación física comunicada; conservar regresión. |
| DONE-08 | Anulación repetida de compra | Test instrumentado `cancellingAnUnpaidPurchaseRestoresStockAndCostOnlyOnce` aprobado. | CI #889 run `48535211507`; stock/costo y movimiento no se duplican. |
| DONE-09 | Reintento de ajuste manual de inventario | Test instrumentado `retryingSameManualStockAdjustmentOperationDoesNotApplyInventoryTwice` aprobado. | Operación usa ID persistente y solo genera un movimiento ADJUSTMENT. CI #? run `48548233141`. |

## B. Pendientes de corrección y auditoría

| ID | Prioridad | Área | Trabajo requerido | Criterio de cierre |
|---|---|---|---|---|
| P0-01 | P0 | Idempotencia / duplicados | **PARCIAL**: devoluciones y abonos/pagos CxC/CxP cubiertos con claves estables y pruebas; venta/compra principal conserva `operationId`; anulación repetida de compra ya cubierta por test. Falta cerrar anulaciones restantes y otros formularios/movimientos con reintentos. | Operación repetida no duplica movimientos, saldos ni existencias; pruebas DAO/instrumentadas para cada operación. |
| P0-02 | P0 | Integridad transaccional | Auditar atomicidad entre documento, pagos, ledger, inventario y CxC/CxP; no mostrar éxito si falla persistencia. | Fallo inducido deja datos íntegros y UI informa error; pruebas de rollback. |
| P0-03 | P0 | CxC / pagos | **PARCIAL**: idempotencia de abonos y saldo/historial comprobados; existen pruebas de apertura, reversión y reportes. Falta repasar sobrepagos, pagos iniciales mixtos y nombres/recibos en historial de ventas y abonos. | Saldos no negativos ni duplicados; historial y reportes concilian. |
| P0-04 | P0 | CxP / proveedores | **PARCIAL**: idempotencia de pagos y pruebas de reversión/clasificación efectivo-transferencia aprobadas. Falta revisar pagos iniciales, reembolsos y anulaciones de compra extremo a extremo. | Saldo proveedor y caja/banco se actualizan una sola vez y por medio correcto. |
| P0-05 | P0 | Caja y bancos | **PARCIAL, con suite DAO amplia aprobada**: efectivo separado de transferencias; aperturas, cobros/pagos, reversos, gastos anulados y devoluciones se concilian en pruebas. Falta prueba física aislada y revisión de depósitos/operaciones no cubiertas. | Efectivo separado de banco; cada flujo aparece en el libro correcto y totaliza con el ledger. |
| P1-01 | P1 | Inventario | Verificar venta descuenta una vez, compra suma, devolución buena restituye, dañada no restituye, anulación y ajustes conservan trazabilidad. | Existencia y movimientos antes/después cuadran; nunca negativo ni duplicado. |
| P1-02 | P1 | Costos y ganancias | Revisar costo promedio/COGS, descuentos, devoluciones, ventas anuladas y utilidad neta. | Cálculos reconciliados con casos de referencia y reportes. |
| P1-03 | P1 | Reportes | Revisar ventas día/semana/mes, netas, ganancias, inventario entrada/salida, CxC/CxP y antigüedad de deuda. | Totales de UI, DAO, CSV y PDF coinciden para el mismo período. |
| P1-04 | P1 | Cierres | Revisar cierres mensuales, devoluciones, cancelaciones, operaciones retroactivas e inmutabilidad del histórico. | Cierre conserva valores; operaciones en período cerrado se rechazan según regla. |
| P1-05 | P1 | Producción de helados | Revisar módulo opcional, historial al desactivar, consumo de ingredientes, costos y entrada de producto terminado al inventario. | Activar/desactivar no pierde historial; producción y venta mueven existencias una sola vez. |
| P1-06 | P1 | Backups / migraciones | Revisar esquemas históricos, integridad, fotos, perfil, clave local, fallos/interrupciones y recuperación. | Pruebas automatizadas y sandbox físico; producción y respaldo original permanecen intactos. |
| P1-07 | P1 | Base de datos | Auditar claves foráneas, índices, IDs, migraciones y consultas de conciliación. | Integridad SQLite/Room y relaciones verificadas; sin migraciones destructivas. |
| P2-01 | P2 | Seguridad | Auditar cifrado SQLCipher, Android Keystore, autenticación/biometría, bloqueo al volver a primer plano y exportaciones. | Pruebas automatizadas más casos físicos SEC-01…SEC-10. |
| P2-02 | P2 | Recuperación de formularios | Revisar `rememberSaveable`/estado retenido, rotación, segundo plano y muerte real del proceso; incluir editor de ingredientes. | Campos y selección sobreviven a recreación; pruebas de proceso y rotación. |
| P2-03 | P2 | Errores y UX | Revisar mensajes persistentes, doble autenticación, carga, navegación, filtros y recuperación tras fallo. | Sin bloqueos ni mensajes obsoletos; pruebas de UI y regresión. |
| P2-04 | P2 | Identidad visual | Sustituir referencias visibles Nexora/GestioPro por PrimordiaSyn donde corresponda; pulir dashboard, tarjetas, gráficos, botones y formularios con azul-cian. | Búsqueda de strings y revisión visual consistente; no alterar package ID ni datos. |
| P2-05 | P2 | Documentación | Mantener esta hoja y la validación física alineadas con esquema, commits, suite CI y pruebas comunicadas. | Documentos actualizados en el mismo lote que cierre tareas. |

## C. Validación automatizada

| ID | Prueba | Estado |
|---|---|---|
| CI-01 | Unit tests | **APROBADO en CI run `48548233141` (commit `29a35c8`)** |
| CI-02 | Compilación de instrumented tests | **APROBADO en CI run `48548233141`** |
| CI-03 | Android Lint | **APROBADO en CI run `48548233141`** |
| CI-04 | Ensamblado APK Debug | **APROBADO en CI run `48548233141`** |
| CI-05 | Instrumentadas Android 15 | **APROBADO en CI run `48548233141`** |
| CI-06 | Verificar que APK corresponde al commit probado y conservar hash/metadata del artefacto | **PARCIAL**: artefacto Debug `gestiopro-android-debug` generado por run `48528224028` del commit `2ebbde2`; pendiente extraer SHA-256 interno del APK y metadata/versionName/versionCode. |
| CI-07 | Regresión completa después de cada lote de correcciones | **OBLIGATORIO** |

## D. Validación física

| ID | Prueba | Estado |
|---|---|---|
| PHY-01 | Respaldo reciente y restauración | **CONFIRMADO por usuario** |
| PHY-02 | Restauración de respaldo antiguo | **CONFIRMADO por usuario** |
| PHY-03 | WhatsApp | **CONFIRMADO por usuario** |
| PHY-04 | Rotación de pantalla | **CONFIRMADO en prueba comunicada; cobertura de formularios restantes pendiente** |
| PHY-05 | Venta mixta | **CONFIRMADO por usuario como resuelto** |
| PHY-06 | Compra mixta | **CONFIRMADO por usuario** |
| PHY-07 | SEC-01…SEC-10: cifrado, bloqueo, recuperación, interrupción y segundo dispositivo | **BLOQUEADO FÍSICO / por caso** |
| PHY-08 | CSV/PDF, caja/banco, CxC/CxP, devoluciones y producción con copia aislada | **PENDIENTE de evidencias por caso** |
| PHY-09 | Confirmar producción intacta después de Sandbox | **PENDIENTE de evidencia final** |

## E. Secuencia obligatoria de ejecución

1. Confirmar el estado de la rama y CI antes de editar.
2. Inspeccionar implementación y pruebas actuales; no asumir que un hallazgo histórico sigue vigente.
3. Corregir por lotes pequeños, empezando por P0; agregar regresiones en el mismo lote.
4. Ejecutar unit tests, compilación de instrumentadas, Lint, APK Debug y suite Android 15.
5. Si CI falla, corregir el fallo antes de iniciar otro lote.
6. Actualizar esta hoja con commit, archivos, pruebas y resultado.
7. Continuar P1 y P2; no saltar pendientes por conveniencia.
8. Ejecutar pruebas físicas pendientes sólo en Sandbox/copia aislada, preservando producción y respaldos.
9. Verificar APK/commit/hash y documentación.
10. Emitir informe final con tres estados separados: código/CI, validación física y aptitud para distribución.

## F. Condiciones de cierre global

PrimordiaSyn no se declara terminado hasta que:
- no queden pendientes P0/P1 sin resolver o justificación explícita;
- todas las correcciones tengan pruebas de regresión;
- CI esté verde sobre el commit final;
- artefacto APK se vincule inequívocamente con ese commit;
- los casos físicos críticos estén aprobados o enumerados como bloqueos explícitos;
- producción y respaldos permanezcan intactos;
- la hoja y la documentación describan exactamente el estado real.

**Última actualización:** 2026-12-11 (UTC). Código de referencia `69450a994eb66dd0eb2741ba1610c226cd6d2e4b`; CI #969 run `48684382676` aprobada.

## Lote de idempotencia: aperturas de caja/banco y gastos — validado por CI

- Se conserva un identificador de operación en los formularios de apertura de caja, apertura bancaria y gasto; el identificador solo se renueva tras guardar correctamente.
- El DAO rechaza reintentos con el mismo identificador para evitar filas duplicadas.
- Se añadió la prueba instrumentada `retryingSameOpeningBalancesAndExpenseDoesNotCreateDuplicates`, que repite cada operación y comprueba que exista una sola vez.
- La prueba quedó correctamente ubicada dentro de `GestionProDaoInstrumentedTest` en el commit `62eb5f5a96caccff0cdd09a9ecbdc210a05a12d6`.
- CI Android run [48559453790](https://github.com/jochydlacruz01-blip/GestioPro/actions/runs/48559453790): **SUCCESS**. Android build y pruebas instrumentadas Android 15 completados correctamente.
- Este resultado valida compilación y ejecución automatizada; no sustituye la prueba física de flujos de caja/banco/gastos en el dispositivo real.


## Lote de idempotencia: abonos de clientes y pagos a proveedores — CI aprobado

- Commit de implementación DAO: `bad4e58b1cdf18d36be321cfa32690db5936187f`.
- Commit de prueba instrumentada: `83a27d7e426a40359c495331c7b1fe6efcd2691d`.
- El DAO comprueba referencias externas existentes en `registerPayment` y `registerSupplierPayment`; la UI conserva una clave de operación estable para evitar aplicar dos veces el mismo abono/pago.
- Prueba instrumentada: `retryingSameCustomerAndSupplierPaymentDoesNotApplyBalanceTwice`.
- CI #899, run `48561381713`, intento 2: **SUCCESS** sobre commit `83a27d7e426a40359c495331c7b1fe6efcd2691d`. Pruebas unitarias, compilación instrumentada, Lint, APK Debug y suite instrumentada Android 15 aprobados. El job instrumentado ejecutó 140 pruebas sin fallos.
- Artefacto Debug `gestiopro-android-debug`, ID `16414212067`, generado desde ese mismo commit. Digest SHA-256 del ZIP: `500145bd673a0f0e38abbd35e00e51e965ce767cc39ee32bf5b339603a292e79`. Este digest corresponde al ZIP del artefacto, no al APK interno.
- La falla inicial de resolución de KSP no se reprodujo en el reintento; no se cambió la versión del plugin.
- Estado: corrección y regresión automatizada aprobadas. Sigue pendiente validación física aislada de pagos y conciliación completa de caja/banco; no equivale a cierre de P0-03/P0-04/P0-05.

**Última actualización:** 2026-12-10. Rama `playstore-production`; commit de código `83a27d7e426a40359c495331c7b1fe6efcd2691d`; CI #899 run `48561381713`, intento 2, **SUCCESS**.


## Refuerzo de idempotencia de pagos de saldos iniciales — CI #901 aprobado

- Commit de código y prueba: `879ea64cec9daf6e5701926028622b6a717c9ed6`.
- Se añadieron comprobaciones explícitas de referencias externas repetidas en `registerCustomerOpeningBalancePayment` y `registerSupplierOpeningBalancePayment`.
- Se amplió `retryingSameCustomerAndSupplierPaymentDoesNotApplyBalanceTwice` para cubrir reintentos de abonos/pagos a saldos iniciales, además de los pagos de facturas.
- CI run `48565752901`, intento 1: **SUCCESS**. Jobs `android-build` y `android-instrumented-tests` aprobados; incluye pruebas unitarias, compilación de instrumentadas, Lint, ensamblado APK Debug y ejecución de pruebas en emulador Android 15.
- Artefacto `gestiopro-android-debug`, ID `16415366633`, digest SHA-256 del ZIP `6544911c5d2e391861ab9aadc972aba56c69799c67fc36b1e561b0a7ff3488ed`. Digest del ZIP, no del APK interno.
- La validación automatizada no sustituye la prueba física de cobros/pagos con datos de prueba.

## Auditoría P0 — atomicidad y conciliación de caja/bancos (revisión de código y pruebas existentes)

Revisado en el commit `879ea64cec9daf6e5701926028622b6a717c9ed6`:

- `createSaleWithInitialPayment` y `createPurchaseWithInitialPayment` están bajo transacciones Room; los pagos iniciales y los cambios de inventario/saldos se revierten juntos ante error.
- Pruebas instrumentadas existentes verifican rollback de ventas multiproducto, compras multiproducto, cobro inicial fallido y pago inicial fallido de compra, además de reintento correcto de venta/compra parcial.
- `periodReport` clasifica cobros y pagos a proveedores por efectivo/transferencia e incluye pagos de saldos iniciales. `periodTransactionsPage` presenta los pagos a proveedores como egresos de efectivo cuando el método es efectivo.
- `bankBalanceAt` / `bankMovementsBetween` incluyen cobros, pagos a proveedores, abonos de saldos iniciales, gastos, devoluciones y reversiones por transferencia.
- La prueba `cashSupplierAdvanceAppearsAsCashOutflowAndSupplierPaymentMovement` verifica que un abono de RD$25.00 (2,500 centavos) a proveedor se contabilice como egreso de efectivo y aparezca con el nombre del proveedor. La prueba de reversión de saldos iniciales comprueba la conciliación de los saldos de efectivo/banco tras reversar movimientos.
- Resultado de auditoría de código: no se detectó en estas rutas una omisión del abono a proveedor en el flujo de efectivo. La incidencia histórica reportada por el usuario requiere confirmación física con un escenario aislado antes de cerrarla.
- Estado P0: revisión estática y cobertura automatizada favorables; no declarar P0-02/P0-05 cerrados hasta completar los escenarios restantes y la validación física.

**Última actualización:** 2026-12-10. Rama `playstore-production`; commit `879ea64cec9daf6e5701926028622b6a717c9ed6`; CI #901 run `48565752901`, **SUCCESS**.


### Cobertura adicional verificada para P0-03/P0-04

En la suite instrumentada ya existente (mismo commit validado por CI #901) también se verificó:
- Sobrepago de CxC: se rechaza un abono superior al saldo y el saldo/historial permanecen intactos (`openingStockSaleAndPaymentKeepInventoryAndReceivableInSync`).
- Sobrepago de CxP: se rechaza un pago superior al saldo y el saldo/historial permanecen intactos (`supplierPaymentsUpdatePayableAndKeepPaymentHistory`).
- Saldos iniciales de clientes/proveedores: pruebas de sobrepago, referencia duplicada, reversión y conciliación de estados de cuenta.
- Referencias externas únicas en entidades Room para pagos de ventas, pagos de compras y abonos/pagos de saldos iniciales; las restricciones únicas respaldan la protección frente a reintentos concurrentes.

**Clasificación:** cobertura automatizada favorable para validaciones de saldo y duplicados. Aún falta comprobar los flujos completos desde formularios/UI, recibos, fechas retroactivas y validación física; P0-03/P0-04 siguen abiertos hasta esa comprobación.


### Revisión de devoluciones y anulaciones de compras/ventas — revisión estática

En `GestionProDao.kt`, commit `879ea64cec9daf6e5701926028622b6a717c9ed6`:
- `createPurchaseReturn` y `createSaleReturn` están protegidas por `@Transaction`; validan líneas únicas, pertenencia a la factura, cantidades acumuladas, importe proporcional y disponibilidad de inventario antes de consolidar movimientos y saldos.
- Las devoluciones a proveedor en modalidad crédito no pueden superar CxP; los reembolsos no pueden superar lo efectivamente pagado.
- Las devoluciones de venta en modalidad crédito no pueden superar CxC; los reembolsos no pueden superar lo cobrado.
- Las anulaciones de venta/compra solo aceptan operaciones sin pagos ni devoluciones, y revierten inventario dentro de la misma transacción.
- No se modificó código en este subbloque porque la revisión estática no mostró una inconsistencia que justificara un cambio sin una prueba de regresión concreta.
- Pendiente: completar una matriz de pruebas de devoluciones parciales repetidas, devoluciones mixtas por varias líneas, devoluciones en efectivo/transferencia/crédito, reversión financiera y conciliación con ledger; validar también en UI.

**Estado:** revisión estática favorable; P0-02/P0-04/P1-01 permanecen abiertos hasta completar matriz automatizada y pruebas físicas.


## Lote P1 — devoluciones, costos, ganancias y exportación de reportes

Revisión realizada sobre `playstore-production`, código en commit `879ea64cec9daf6e5701926028622b6a717c9ed6`.

### Devoluciones e inventario

La suite instrumentada existente cubre más escenarios de los que se habían reflejado en el resumen anterior:
- Devoluciones parciales de ventas y compras; varias líneas en una devolución.
- Devoluciones repetidas/reintentos: se rechaza la misma operación y no se duplica el movimiento.
- Productos buenos (`restock`) y dañados; el producto dañado no vuelve a existencias.
- Devolución de ventas con descuento: el importe reembolsable se calcula sobre el neto proporcional, no sobre el bruto.
- Redondeo de devoluciones parciales sucesivas para que el total no exceda el neto de la línea.
- Rechazo de reembolsos superiores a lo cobrado y devoluciones a crédito superiores al saldo pendiente.
- Productos archivados conservan trazabilidad y pueden recibir la devolución histórica correspondiente.
- Las rutas `createSaleReturn` y `createPurchaseReturn` se ejecutan en transacción Room; cambios de inventario, costo, cabecera, detalle y saldo se confirman o revierten juntos.

### Costos y utilidad

- Las líneas de venta guardan el costo histórico (`unitCostCents` y `costSnapshotKnown`) para calcular COGS sin depender del costo actual del producto.
- La devolución restock reingresa mercancía al costo histórico de venta y recalcula el costo promedio ponderado; las líneas dañadas no reponen stock.
- `periodProfit` considera ventas netas de descuento, COGS histórico, devoluciones y reversión de anulaciones en el período en que ocurrieron.
- Si existen líneas sin costo histórico confiable, el reporte marca la utilidad como no disponible en lugar de presentar una cifra engañosa.
- Pruebas existentes verifican costo promedio después de devoluciones, costo histórico, anulaciones dentro del mismo período y anulaciones entre períodos; los cierres históricos permanecen inmutables.

### PDF y CSV

Revisados `MainActivity.kt`, `ReportExport.kt` y `ReportExportTest.kt`:
- PDF y CSV vuelven a consultar DAO para el mismo rango seleccionado antes de exportar, evitando depender de un estado visual anterior.
- Ambos usan `periodCashBreakdown` para compartir conceptos e importes del desglose de caja.
- El PDF pagina el detalle por bloques, divide texto largo y crea páginas adicionales; CSV recorre el detalle en bloques de 500 filas hasta completar el período.
- CSV incluye resumen, detalle, impacto en caja/saldos, auxiliares de inventario y antigüedad de CxC.
- Pruebas unitarias existentes cubren escapes CSV, protección contra fórmulas de hoja de cálculo, montos negativos numéricos, desgloses de caja compartidos, paginación y ajuste de texto PDF.
- Limitación detectada: la consistencia del resumen se verifica con pruebas unitarias del generador CSV y helper compartido; no se encontró en esta revisión una prueba automatizada que renderice y compare el PDF final contra el CSV. Tampoco se ejecutó exportación física en el Xiaomi.

### Estado de cierre

- P1-01 Inventario/devoluciones: **cobertura DAO amplia; falta validación física y comprobación E2E de formularios/exportación**.
- P1-02 Costos/ganancias: **cálculos y regresiones cubiertos; falta cotejo de casos reales aislados y cierre físico**.
- P1-03 Reportes: **generadores y paginación revisados; falta comparación de archivos PDF/CSV reales y prueba física**.
- No se cambió lógica de negocio en este lote: la revisión no identificó un defecto concreto que justificara modificar cálculos ya cubiertos por regresiones sin primero reproducirlo.


## Lote adicional — historial de producción y cierres mensuales

### Producción propia (P1-05)

- Hallazgo UI: al desactivar el módulo, la pantalla mostraba solo el aviso de módulo desactivado; los lotes seguían guardados en Room, pero el historial quedaba oculto.
- Corrección en `MainActivity.kt`: cuando el módulo está desactivado, se mantiene bloqueada la captura de nuevos lotes, pero ahora se muestra el historial previamente guardado (producto, cantidad, costo unitario/total, modalidad, fecha y notas). No se borra ni modifica ningún lote.
- Commit: `96523dd7b3ef63d5c5ac632d00a1b1cbb7077101`.
- La persistencia/consumo de ingredientes, costo de receta, actualización del producto terminado y protección de reintento ya cuentan con prueba instrumentada `recipeProductionConsumesIngredientsAndAddsFinishedStockAtCalculatedCostAtomically`; la producción rápida y el costo promedio tienen prueba independiente.
- CI #903, run `48569369421`, sobre el commit anterior: **en ejecución al momento de esta actualización**. No declarar la nueva UI validada hasta resultado verde.

### Cierres mensuales (P1-04)

Revisión de `closePeriod` y regresiones instrumentadas:
- Solo permite cerrar meses terminados; valida formato del mes y fecha real de cierre, rechaza fechas malformadas, retroactivas dentro del mes y futuras.
- El cierre captura ventas, cobros, CxC, compras, pagos, CxP, utilidad y flujo de caja exclusivamente efectivo; transferencias no inflan ni reducen el efectivo físico.
- El cierre mensual es único por mes y se almacena como snapshot inmutable.
- Los movimientos retroactivos (incluidos gastos y saldos iniciales) en un mes cerrado se rechazan; las anulaciones posteriores se registran en la fecha real de anulación sin reescribir el cierre histórico.
- Hay pruebas instrumentadas para apertura/cambio/borrado de saldos iniciales en meses cerrados, flujo de caja sin transferencias, fecha de cierre inválida, gastos retroactivos, devoluciones a proveedor y anulación entre períodos.
- Estado: revisión y cobertura automatizada favorables; falta validar UI/flujo físico y revisar que todas las rutas mutadoras apliquen `requireOpenPeriod`.

**Última actualización de auditoría:** commit de código `96523dd7b3ef63d5c5ac632d00a1b1cbb7077101`; CI #903 run `48569369421`: **SUCCESS**. Rama autorizada `playstore-production`.

### Revisión de rutas mutadoras en períodos cerrados — nuevo hallazgo y corrección

- La revisión de todos los métodos DAO que escriben movimientos encontró una excepción: `createProductWithOpeningStock` registraba el producto y su movimiento `OPENING_BALANCE` sin comprobar `requireOpenPeriod`.
- Riesgo: podía introducir inventario inicial retroactivo en un mes ya cerrado, dejando el snapshot mensual intacto pero permitiendo un movimiento contable/inventario en ese período.
- Corrección: ahora valida `requireOpenPeriod(product.updatedAt)` antes de insertar el producto o su movimiento. La operación permanece atómica.
- Prueba de regresión añadida: `openingStockCannotBeRegisteredRetroactivelyInAClosedMonth`; cierra el mes anterior e intenta registrar un producto con existencia inicial fechada dentro de ese mes. Debe fallar y no dejar ni producto ni movimiento.
- Commit DAO: `7b4c44ea7174ff05693baa669996c6518d367e1c`.
- Commit de prueba y HEAD de `playstore-production`: `d2ae30ba5c1aba4f9bb4240f39abddde75cd7224`.
- CI #904, run `48571958273`: **PENDIENTE** al actualizar esta hoja; no declarar corrección validada por CI hasta que finalice unit tests, Lint, APK Debug y suite instrumentada Android 15.
- Este hallazgo se clasifica como corrección preventiva P1-04/P1-07. No modifica datos existentes ni afecta cierres históricos.


### Resultado CI #904 — validación de inventario inicial y períodos cerrados

- Run `48571958273` finalizó con **SUCCESS** en ambos jobs: `android-build` y `android-instrumented-tests`.
- `android-build`: unit tests, compilación de instrumented tests, Android Lint, ensamblado APK Debug y carga del artefacto completados correctamente.
- `android-instrumented-tests`: suite instrumentada ejecutada en emulador Android 15 y finalizada correctamente.
- Por tanto, la regresión `openingStockCannotBeRegisteredRetroactivelyInAClosedMonth` queda validada por CI #904. Esto no sustituye la prueba física en el Xiaomi.
- Rama de trabajo: `playstore-production`. No se publicó release ni se tocó `main`.


### Resultado CI #904 y revisión estructural Room — 10/12/2026

**CI #904**
- Run `48571958273`: **SUCCESS** en `android-build` y `android-instrumented-tests`.
- Pasaron unit tests, compilación de pruebas instrumentadas, Android Lint, APK Debug y suite instrumentada en emulador Android 15.
- La regresión `openingStockCannotBeRegisteredRetroactivelyInAClosedMonth` queda validada por CI. La prueba física en Xiaomi sigue pendiente.

**Esquema y migraciones Room (revisión estática)**
- Base de datos en versión 26; se registran migraciones consecutivas 1→2 hasta 25→26 tanto en apertura normal como en migración de respaldo. No se observó un salto de versión sin ruta en el registro revisado.
- Se revisaron las entidades y sus relaciones: ventas/detalles/pagos, compras/detalles/pagos, devoluciones y líneas, movimientos de inventario y producción/consumos declaran claves foráneas; las relaciones de cabecera/detalle usan CASCADE donde corresponde y las referencias de historial/producto/cliente/proveedor usan RESTRICT para proteger trazabilidad.
- Se observaron índices de consulta y restricciones únicas para SKU/documentos, cierres por mes, referencias externas de pagos, reversión única y operationId de producción. La migración 25→26 crea el índice `products.supplierId` que requiere la entidad actual.
- **Brecha de aseguramiento identificada (P1-07):** `exportSchema = false` y en el árbol revisado no existe una suite de pruebas de migración Room; solo aparece una prueba de política de inicialización. Por ello, CI verde valida la versión actual, pero no demuestra por sí solo que bases reales de cada versión histórica migren correctamente ni que todos los esquemas SQL antiguos coincidan con el modelo Room 26.
- No se cambió el esquema ni se alteraron datos: la revisión fue estática. Siguiente acción: preparar pruebas instrumentadas de migración desde versiones históricas representativas (incluyendo 1, 22, 23, 24 y 25), comprobar `PRAGMA foreign_key_check`, índices únicos y consultas críticas después de migrar, y habilitar exportación de esquemas Room con snapshots versionados antes de modificar la configuración de compilación.
- Estado P1-07: **revisión estática realizada; pruebas de migración histórica pendientes**. No declarar migraciones históricas certificadas.


### Lote de pruebas de migración Room 24→26 — 10/12/2026

- Para cerrar parcialmente la brecha P1-07 se habilitó visibilidad interna (solo módulo) de las migraciones 24→25 y 25→26 para pruebas instrumentadas; no se cambió el SQL de producción ni la versión Room.
- Nueva prueba `migrationTwentyFourToTwentyFiveAddsUniqueReversalIndexes`: construye tablas aisladas con el esquema previo, ejecuta la migración y verifica la columna `reversalOfPaymentId` y los índices únicos en pagos de saldos iniciales de clientes/proveedores.
- Nueva prueba `migrationTwentyFiveToTwentySixCreatesProductSupplierIndex`: verifica que se cree el índice `products.supplierId` y que repetir la migración no duplique el índice.
- Commits: acceso de prueba `1446b2fb0e524f75940c0df09de2949eff96783c`; pruebas `86635d224e782a87c224d8bd4eb3375fa1b138db`.
- Estas pruebas cubren dos transiciones recientes, no toda la historia 1→26. Migraciones históricas anteriores y validación de datos reales siguen pendientes. No se tocaron bases de usuario ni datos reales.
- CI de este lote: **pendiente** hasta ejecutar unit tests, Lint, APK Debug y Android 15 instrumented suite.


### Resultado CI #906 — migraciones Room 24→26 — 10/12/2026

- Run `48576843728`, commit de pruebas `86635d224e782a87c224d8bd4eb3375fa1b138db`: **SUCCESS**.
- `android-build`: unit tests, compilación de pruebas instrumentadas, Android Lint, ensamblado APK Debug y carga del artefacto completados correctamente.
- `android-instrumented-tests`: suite instrumentada ejecutada en emulador Android 15 y finalizada correctamente.
- Quedan aprobadas por CI las pruebas `migrationTwentyFourToTwentyFiveAddsUniqueReversalIndexes` y `migrationTwentyFiveToTwentySixCreatesProductSupplierIndex`.
- La cobertura aún no certifica migraciones 1→23 ni valida una base histórica completa; no se debe interpretar como certificación integral de migraciones Room.

**Referencia:** rama `playstore-production`; HEAD documental anterior `c6a18204867ed44732261db272cfddbf34345070`; CI #906 run `48576843728`, **SUCCESS**.


### Lote P1-07 — migración Room 23→24 y resultado CI #906

- CI #906, run `48576843728`, commit `86635d224e782a87c224d8bd4eb3375fa1b138db`: **SUCCESS** en `android-build` y `android-instrumented-tests`; Android 15 instrumented suite aprobada. Quedan validadas las pruebas 24→25 y 25→26.
- Se amplió la cobertura a la transición 23→24: la prueba `migrationTwentyThreeToTwentyFourCreatesOpeningBalancePaymentTables` verifica ambas tablas de pagos de saldos iniciales, columnas, valor predeterminado del método de pago, índices únicos de referencia externa, claves foráneas RESTRICT y tolerancia al reintento.
- Se hizo visible como `internal` la migración 23→24 exclusivamente para probarla; no se modificó su SQL de producción.
- Commits del lote: `8ea2cf5b28afc59b0ffc40094f6b70eb4f029b7f` (visibilidad de migración) y `0261c745b9b8b6f898dced69f4c88174a53fc49c` (prueba).
- CI #907, run `48580809256`, sobre el commit intermedio, quedó **cancelado** al llegar el siguiente push; no representa fallo de pruebas. CI #908, run `48580824212`, sobre el commit final de pruebas `0261c745b9b8b6f898dced69f4c88174a53fc49c`: **SUCCESS** en `android-build` y `android-instrumented-tests`; unit tests, compilación instrumentada, Lint, APK Debug y suite Android 15 aprobaron. La prueba 23→24 queda validada por CI.
- La cobertura sigue siendo de transiciones aisladas, no de una base completa histórica desde versión 1. Pendiente ampliar fixtures históricos y activar exportación de esquemas Room con snapshots reales.


### Seguimiento 10/12/2026 — CI #908 confirmado

- Se comprobó el cierre del run `48580824212` (#908): ambos jobs terminaron **SUCCESS**. El test `migrationTwentyThreeToTwentyFourCreatesOpeningBalancePaymentTables` quedó aprobado en emulador Android 15.
- Cobertura instrumentada aislada aprobada: Room 23→24, 24→25 y 25→26. No equivale todavía a migración end-to-end desde una copia real de una base antigua.
- Próxima brecha técnica: construir fixtures representativos con datos previos y comprobar conservación de filas, relaciones, índices y `PRAGMA foreign_key_check`, además de evaluar exportación de esquemas.


### Lote P1-07 — migración Room 22→23 — 10/12/2026

- Se añadió `migrationTwentyTwoToTwentyThreeCreatesBankOpeningBalanceAndIndex`, que verifica la creación de `bank_opening_balances`, sus columnas y el índice compuesto `businessDate, createdAt`; también comprueba que la migración pueda repetirse sin duplicar el índice.
- La migración 22→23 se expuso como `internal` solo para permitir su prueba instrumentada; no se modificó el SQL de producción.
- Commits: `d2272ad19a2cfb30f9c98c77789b17d98d995138` (visibilidad) y `1ddc77493ec0a93736fbe539eb75ce72cd3163a2` (prueba).
- CI #909, run `48582750932`, fue creado para el commit intermedio `d2272ad` y se observó en ejecución durante el registro; el commit final de pruebas es posterior. Verificar el run asociado al SHA `1ddc774` y su resultado antes de dar esta prueba por aprobada.
- CI #908, run `48580824212`: **SUCCESS**; valida la prueba 23→24 y las pruebas 24→25 y 25→26.


### Seguimiento 10/12/2026 — CI #912 y migración Room 20→21

- CI #912, run `48587956580`, sobre la prueba de migración 21→22: **SUCCESS** en `android-build` y `android-instrumented-tests`.
- `android-build`: unit tests, compilación instrumentada, Android Lint, ensamblado de APK Debug y carga del artefacto completados correctamente.
- `android-instrumented-tests`: suite ejecutada en emulador Android 15 y finalizada correctamente. La prueba `migrationTwentyOneToTwentyTwoAddsOpeningBalancesWithSafeDefaults` queda validada por CI.
- Para 20→21, se expuso `MIGRATION_20_21` como `internal` exclusivamente para pruebas; el SQL de producción no cambió.
- Se añadió `migrationTwentyToTwentyOneAddsAdditionalCostAndPreservesExistingProductionBatch`: crea un lote con el esquema v20, ejecuta la migración, comprueba que todos los datos anteriores sobreviven, que `additionalCostCents` inicia en cero y que puede guardarse/recuperarse un costo adicional.
- Commits: visibilidad de migración `6f72b1a4775368df5272a47a2027200d271bf3a5`; prueba `8c6c2379f433f6dbd7b6e59a641b82f48e07dc4c`.
- La prueba 20→21 está incorporada en `playstore-production`, pero su CI todavía no aparece asociado al commit al momento de esta actualización. **No marcarla como aprobada** hasta comprobar el run.
- No se cambió la lógica de producción, no se tocaron bases reales, no se publicó release ni se modificó `main`.


## Migración Room 17→18 — CI #920 aprobado

- Rama verificada: `playstore-production`; HEAD `19d0d7614d7564957b266c3c20d52350cfcb4beb`.
- La migración agrega `paymentMethod` NOT NULL con valor predeterminado `Sin clasificar` a `sales_returns` y `purchase_returns`.
- Prueba instrumentada `migrationSeventeenToEighteenAddsReturnPaymentMethodsAndPreservesRows`: conserva registros heredados y sus importes/forma de liquidación, y comprueba el valor predeterminado de la nueva columna.
- CI #920, run `48602576952`, commit `19d0d7614d7564957b266c3c20d52350cfcb4beb`: **SUCCESS**.
- Jobs aprobados: `android-build` (unit tests, compilación instrumentada, Android Lint, APK Debug y artefactos) y `android-instrumented-tests` (suite en emulador Android 15).
- CI #919 corresponde al commit intermedio `3f4a215d` y quedó cancelado; no es el resultado de cierre. El resultado válido es #920.
- Estado: migración 17→18 **CORREGIDA + PRUEBA + CI APROBADO**. No equivale a validación física ni a cierre global de migraciones.
- Siguiente revisión autorizada: migración 16→17, que actualmente sigue privada y carece de prueba específica de preservación de filas.

**Última actualización:** 2026-12-10. Rama `playstore-production`; HEAD `19d0d7614d7564957b266c3c20d52350cfcb4beb`; CI #920 run `48602576952`, **SUCCESS**.


## Migración Room 16→17 — CI #922 aprobado

- Rama `playstore-production`; commit probado `61d8a614f8af47275ca920ea97e87751b0ff4dcb`.
- `MIGRATION_16_17` añade `paymentMethod` NOT NULL con valor predeterminado `Sin clasificar` a `payments` y `supplier_payments`.
- Prueba instrumentada `migrationSixteenToSeventeenAddsPaymentMethodsAndPreservesRows`: crea filas heredadas sintéticas, ejecuta la migración y verifica que importes, notas y referencias externas se conservan y que el método nuevo queda clasificado como `Sin clasificar`.
- CI #922, run `48606303680`: **SUCCESS**. `android-build` aprobó pruebas unitarias, compilación instrumentada, Android Lint y APK Debug; `android-instrumented-tests` aprobó ejecución en emulador Android 15.
- Estado: migración 16→17 **CORREGIDA + PRUEBA + CI APROBADO**. No representa validación física ni cierre global del historial de Room.
- Siguiente migración a auditar: 14→15 (`period_closings.supplierRefundsCents`).

**Última actualización:** 2026-12-10. Rama `playstore-production`; commit probado `61d8a614f8af47275ca920ea97e87751b0ff4dcb`; CI #922 run `48606303680`, **SUCCESS**.


## Migración Room 16→17 — CI #922 aprobado

- Rama `playstore-production`; commit probado `61d8a614f8af47275ca920ea97e87751b0ff4dcb`.
- La migración agrega `paymentMethod` a `payments` y `supplier_payments`, NOT NULL y con valor predeterminado `Sin clasificar`.
- Prueba `migrationSixteenToSeventeenAddsPaymentMethodsAndPreservesRows`: verifica que los cobros y pagos heredados conservan importes, notas y referencias externas, y reciben el método predeterminado.
- CI #922, run `48606303680`: **SUCCESS**. Jobs `android-build` y `android-instrumented-tests` aprobados; unit tests, compilación instrumentada, Android Lint, APK Debug y ejecución de la suite en emulador Android 15 completados.
- Estado: migración 16→17 **CORREGIDA + PRUEBA + CI APROBADO**. No equivale a validación física ni a cierre global de migraciones.





## Migraciones Room 13→14 a 15→16 — estado de cierre

- **15→16:** prueba reforzada `migrationFifteenToSixteenToleratesExistingCostSnapshotColumnsAndPreservesRows`, commit `abe4f8f296ecce06ca5d5fbef310f18053fcd465`; CI #925 run `48615154743`, intento 2: **SUCCESS**, ambos jobs aprobados (build/Lint/unitarias/APK Debug y suite instrumentada en emulador Android 15).
- **14→15:** prueba `migrationFourteenToFifteenAddsSupplierRefundsAndPreservesClosingRows`, commit `d45d2234602c140190344af4ff7670add07d844b`; CI #924 run `48608948019`: **SUCCESS**, ambos jobs aprobados.
- **13→14:** se expuso `MIGRATION_13_14` como `internal` solo para cobertura instrumentada (commit `d1bb652cd0fd2a52a9b78506eb140dff0ddcaf3c`). Se añadió `migrationThirteenToFourteenCreatesPurchaseReturnsSchemaIndexesAndForeignKeys` (commit `6b0afd920c01d94df75c3bdc2d6e9f822f373738`), con datos sintéticos para validar tablas de devoluciones de compras, preservación de registros insertados, cinco índices, cuatro relaciones FK y reejecución sin duplicados.
- El workflow iniciado para el commit de visibilidad `d1bb652` fue cancelado por la actualización posterior; **no cubrió la prueba añadida en `6b0afd9`**. Por tanto 13→14 sigue **pendiente de CI**, no aprobada.
- Estado general: 14→15 y 15→16 aprobadas por CI; 13→14 prueba añadida y pendiente de ejecución CI. No equivale a validación física ni al cierre de todas las migraciones.
- Siguiente paso: disparar/verificar CI sobre el HEAD que contiene ambos cambios y resolver cualquier fallo antes de avanzar a 12→13.

**Última actualización:** 2026-12-10. Rama `playstore-production`; último commit de código `6b0afd920c01d94df75c3bdc2d6e9f822f373738`.


## Seguimiento 10/12/2026 — migración Room 13→14 aprobada por CI #928

- Rama: `playstore-production`; commit exacto probado: `23b1afa1af535d482e1396171a962235d40f39d0`. HEAD de la rama comprobado y coincide con el SHA del workflow.
- CI #928, run `48626325637`: **SUCCESS**.
- Job `android-build` (`149437924588`): SUCCESS; unit tests, compilación de instrumentadas, Android Lint, ensamblado APK Debug y carga de artefacto completados.
- Job `android-instrumented-tests` (`149437923954`): SUCCESS; suite ejecutada en emulador Android 15.
- Se corrige el aislamiento del fixture 13→14 para retirar tablas preexistentes de Room v26 y recrear únicamente el esquema histórico sintético necesario. La prueba `migrationThirteenToFourteenCreatesPurchaseReturnsSchemaIndexesAndForeignKeys` queda **APROBADA POR CI**.
- No se tocaron datos reales, no se publicó release y no se modificó `main`.
- Siguiente paso: auditar y añadir cobertura instrumentada específica para Room 12→13; no asumir validado el resto de migraciones 1→26.

**Última actualización:** 2026-12-10. Rama `playstore-production`; CI #928 run `48626325637`, SUCCESS.


## Seguimiento — Producción propia: claridad de errores y CI #929

- CI #929, run `48628934922`, sobre el HEAD anterior `2fcc7fab0099463f00ee7042190451c7a51ed013`: **SUCCESS**. Los jobs de compilación/pruebas y pruebas instrumentadas terminaron correctamente.
- Hallazgo confirmado en `ProductionModuleEditor.kt`: la validación de cantidad se mostraba inmediatamente debajo de «Notas del lote», aunque las notas son opcionales y aceptan texto libre. Esto hacía parecer que el campo de notas era el problema.
- Corrección UI: el error ahora se presenta como un bloque general «No se pudo completar el registro», separado semánticamente del campo de notas. No se modifican parseo, cálculos, inventario, persistencia ni datos.
- La corrección está en el commit de código indicado por GitHub; **CI de esta corrección pendiente**. No declarar validada hasta que el workflow del nuevo commit termine en SUCCESS.
- Pendiente reproducir con el usuario el flujo exacto (Producción rápida o Por receta) y validar el guardado en dispositivo físico. No se tocaron datos reales, no se publicó release y no se modificó `main`.


### Resultado CI #930 — claridad de errores en Producción — 10/12/2026

- Run `48632371787`, commit de código `d21e9f4e895123292b5a3749bfc4adca62e65c17`: **SUCCESS**.
- Jobs `android-build` y `android-instrumented-tests`: ambos **SUCCESS**.
- Queda validada por CI la corrección visual que separa los errores de guardado del campo «Notas del lote». El parseo, los costos, el inventario y la persistencia no fueron modificados.
- La rama contiene después un commit documental `8e683072b9e40ed56ee9c84dc508adbc9636cc3f`; no cambia el código probado.
- Siguiente revisión: reproducir el guardado en el modo utilizado por el usuario y, si persiste el bloqueo, obtener el mensaje exacto y revisar el requisito específico. Prueba física pendiente.
- No se tocaron datos reales, no se publicó release y no se modificó `main`.

## Seguimiento — Producción propia: identificación del campo de cantidad

- Se detectó que el mismo validador genérico se utilizaba para la cantidad fabricada y para la cantidad de ingrediente. El aviso no permitía identificar cuál de los dos campos debía corregirse.
- Cambio en `ProductionModuleEditor.kt`: ahora el mensaje identifica expresamente «cantidad fabricada» o «cantidad utilizada del ingrediente». El campo «Notas del lote» continúa siendo texto libre y opcional.
- Se hizo visible el parser para pruebas unitarias y se añadieron pruebas para decimal con coma, tres decimales y mensaje específico ante una cantidad inválida.
- Commits: implementación `4352a4e5c037e5d20761c46445961ff8a82341ab`; pruebas `54463c81e246a801ea789f0fd7c93dc9c9439a33`.
- **CI pendiente** para el HEAD que incluye ambos cambios. No afirmar todavía que el bloqueo original quedó resuelto; esta mejora permite identificar con precisión el campo que falla.
- No se modificaron cálculos de costos, DAO, inventario ni datos reales. No se cambió de rama, no se tocó `main` y no se publicó release.

## Confirmación del usuario — Producción propia por receta — 10/12/2026

- El usuario confirma que «Notas del lote» ya acepta texto libre.
- El usuario confirma que el flujo de producción en modo «Por receta» ya permite completar el proceso y que el bloqueo al registrar producción quedó corregido según su prueba.
- Registrar como validación funcional reportada por el usuario; no etiquetar como prueba física ni como aprobación integral del módulo sin confirmación explícita del dispositivo y sin cubrir casos límite.
- CI #933, run `48635939562`, commit de código `54463c81e246a801ea789f0fd7c93dc9c9439a33`: primer intento falló en `android-instrumented-tests` por resolución del plugin KSP (`com.google.devtools.ksp:2.0.21-1.0.28` no encontrado en repositorios); `android-build` sí terminó SUCCESS. Se reejecutó únicamente el job instrumentado; segundo intento en curso al actualizar esta nota. No declarar CI aprobado hasta que finalice.
- Siguiente revisión de código: validar errores de «Otros costos del lote» (el preview actualmente convierte silenciosamente un importe inválido en cero) y revisar inicialización de producto/ingrediente cuando la lista de productos se carga después de la primera composición. Después continuar con pruebas de atomicidad/rollback de producción.
- Sin cambios en DAO, costos, inventario ni datos reales durante esta revisión. No se cambió de rama, no se tocó `main` y no se publicó release.

## Seguimiento — producción propia: costos adicionales y carga diferida — 10/12/2026

- Revisión del flujo confirmó que el inventario se carga de forma asíncrona en `GestionProApp`; el editor de producción puede componerse inicialmente con una lista vacía. Se agregó inicialización de producto terminado e ingrediente cuando llega la lista, únicamente si la selección estaba vacía, preservando selecciones ya realizadas.
- Se corrigió la validación visual de «Otros costos del lote»: un importe inválido ya no queda presentado silenciosamente como RD$0.00 en el cálculo estimado; el campo muestra el error y el total estimado se oculta hasta corregirlo. La validación al guardar sigue activa.
- Parser de dinero expuesto como `internal` para pruebas. Añadidas pruebas para coma decimal, dos decimales y rechazo de más de dos decimales.
- Commits: implementación `40bdd2ca4c97cfdaf0e09d16224d5fefd0676390`; pruebas `9955e2514f78f4cf955a06693781d8993c9e3301`.
- CI #933 run `48635939562`: compilación/unit tests/Lint/APK Debug SUCCESS; el primer intento instrumentado no pudo resolver KSP; reejecución en curso y luego cancelada por commits posteriores. CI #934 run `48641732256` quedó cancelado al llegar la actualización de pruebas. CI #935 run `48641738208`, sobre el commit de pruebas, quedó en cola al actualizar esta nota. **CI de los nuevos cambios pendiente**.
- Hallazgo DAO: `registerProductionBatch` está anotado con `@Transaction` y realiza validaciones antes de escribir; luego inserta lote/consumos, descuenta ingredientes, actualiza stock/costo del producto terminado y registra movimientos. Falta una prueba instrumentada de fallo intermedio que demuestre rollback completo; no se ha alterado el DAO.
- Validación del usuario: producción por receta y notas del lote ya funcionan según confirmación explícita; no equivale a certificación física integral ni a prueba de rollback.
- Sin cambios en datos reales, `main` o publicación. Rama autorizada: `playstore-production`.

## Cobertura añadida — rollback transaccional de producción — 10/12/2026

- Se agregó la prueba instrumentada `recipeProductionRollsBackEveryWriteWhenFinishedStockUpdateFails` en commit `325cc5be43a71b496a24e0c222785fd459ece9f4`.
- La prueba instala un trigger SQLite temporal que fuerza un error al actualizar el producto terminado, después de que el flujo ya insertó el lote/consumos y descontó el ingrediente. Verifica que Room revierta stock de ingrediente, stock/costo del producto terminado, lote, consumos y movimientos de inventario.
- El trigger existe únicamente en la base en memoria del test; no toca datos reales ni modifica el DAO.
- CI #935 run `48641738208`: la compilación aún estaba en ejecución y el job instrumentado fue cancelado por una actualización posterior. No se declara aprobado.
- El nuevo test quedó añadido; pendiente confirmar que el workflow correspondiente al commit `325cc5b` lo ejecute y termine SUCCESS. Si falla, inspeccionar logs y ajustar antes de darlo por cubierto.


## Seguimiento — CI #936: fallo de compilación y corrección — 10/12/2026

- CI #936, run `48641884108`, commit `325cc5be43a71b496a24e0c222785fd459ece9f4`: **FAILURE** en ambos jobs. La causa concreta fue `Unresolved reference 'LaunchedEffect'` en `ProductionModuleEditor.kt:89`; el import de Compose Runtime no estaba presente.
- La suite Android 15 no llegó a ejecutar pruebas: falló durante `compileDebugKotlin`. No se considera fallo de la lógica de rollback ni aprobación de la prueba.
- Corrección aplicada en `ProductionModuleEditor.kt`: se añadió el import explícito `androidx.compose.runtime.LaunchedEffect`. Commit: `1e3366cce91d26aec2a931a3b5719fdcdef8a311`, exclusivamente en `playstore-production`.
- Estado de CI para el commit correctivo: **PENDIENTE**. Debe verificarse el workflow completo (unit tests, compilación instrumentada, Lint, APK Debug y ejecución Android 15) antes de cerrar este lote.
- No se modificaron DAO, datos reales, configuración de firma ni `main`; no se publicó ninguna versión.


## Auditoría de publicación y CI #937 — 10/12/2026

### CI #937 / run `48643430279`
- Commit probado: `1e3366cce91d26aec2a931a3b5719fdcdef8a311`.
- `android-build`: **SUCCESS** (pruebas unitarias, compilación de instrumentadas, Lint y APK Debug completados).
- Primer intento de `android-instrumented-tests`: **FAILURE antes de ejecutar pruebas**, por resolución del plugin KSP `2.0.21-1.0.28` no encontrado en los repositorios configurados. El emulador Android 15 sí inició. Se reintentó únicamente el job fallido; el reintento estaba **EN EJECUCIÓN** al actualizar este registro. No atribuir este fallo a una prueba funcional.

### Hallazgos de preparación Play
- `android/app/build.gradle.kts`: `applicationId=com.gestiopro.app`, `minSdk=26`, `compileSdk=35`, `targetSdk=35`, `versionCode=1`, `versionName=0.1.0`.
- **BLOQUEADOR de publicación nueva:** Google Play exige desde el 31/08/2026 que las aplicaciones nuevas y actualizaciones apunten a Android 16 / API 36 o superior. El proyecto actualmente apunta a API 35. Fuente oficial: https://support.google.com/googleplay/android-developer/answer/11926878?hl=es-PR . La migración a API 36 requiere revisar compatibilidad/AGP, cambios de comportamiento y pruebas; no se cambió targetSdk a ciegas.
- El archivo Gradle revisado sólo configura explícitamente el tipo `debug`; no se encontró configuración explícita de firma de `release`, minificación/R8 ni generación/validación de AAB en el fragmento auditado. **Pendiente** auditar y configurar con credenciales seguras aportadas por el propietario; no crear ni alterar claves.
- La rama `playstore-production` aparece sin protección de rama ni checks requeridos. **Riesgo de control de cambios**; no se modificó la configuración del repositorio.
- El Manifest usa `allowBackup=false`, `fullBackupContent=false`, `usesCleartextTraffic=false`; requiere revisar coherencia con el mecanismo de backup propio, reglas de extracción y declaración de datos antes de publicar.

No se cambió applicationId, versionCode, targetSdk, firma ni configuración release en esta revisión. No se generó AAB firmado ni se publicó nada.


## Actualización de requisitos Play Store — migración API 36 — 10/12/2026

### CI #937 cerrado
- Run `48643430279`, commit de código `1e3366cce91d26aec2a931a3b5719fdcdef8a311`: **SUCCESS** en ambos jobs.
- `android-build`: unit tests, compilación instrumentada, Android Lint y APK Debug aprobados.
- `android-instrumented-tests`: ejecución instrumentada en emulador Android 15 aprobada. La prueba de rollback de producción queda incluida en el conjunto ejecutado.

### Cambios de configuración para el requisito API 36
- Google Play exige desde el 31/08/2026 API 36 o superior para nuevas apps y actualizaciones (fuente oficial: https://support.google.com/googleplay/android-developer/answer/11926878?hl=es-PR).
- Se actualizó `android/app/build.gradle.kts`: `compileSdk=36`, `targetSdk=36`. Se conservaron `applicationId=com.gestiopro.app`, `minSdk=26`, `versionCode=1`, `versionName=0.1.0`; no se tocaron datos ni firma.
- Se actualizó Android Gradle Plugin a `8.11.1` y CI a Gradle `8.13`, manteniendo Kotlin `2.0.21` y KSP `2.0.21-1.0.28`. AGP 8.11 soporta API 36 y requiere Gradle 8.13 según la matriz oficial: https://developer.android.com/build/releases/about-agp.
- CI migrada a emulador Android 16 / API 36. **Pendiente**: confirmar workflow posterior a estos cambios; no declarar migración validada hasta que ambos jobs terminen SUCCESS.
- Commits de configuración: AGP `45532216b448c68d977dfc4e078d4b3ff7b69662`; SDK `59130ed99f7931bbbbe7b61bfafce6d8617c7632`; workflow `1086d6e847357229272e57f84ccd3f6a992faf1d`; documentación Android `19119e08a72994c9d897b304cc0eaadafe4a3910`.

### Hallazgos de publicación todavía abiertos
- No existe Gradle Wrapper versionado en `android/gradle/wrapper`; CI instala Gradle directamente. Revisar incorporación segura del wrapper para builds reproducibles locales/Android Studio.
- El build aún no define un flujo release/AAB firmado verificable; no crear ni cambiar claves sin autorización del propietario.
- Rama sin protección ni checks obligatorios; requiere decisión/configuración de administración del repositorio.
- Privacidad y cumplimiento Play: completar política pública, formulario Data safety, clasificación de contenido, público objetivo, anuncios (si aplica), acceso/revisión de app, ficha de tienda y declaración de permisos según el comportamiento real.
- API 36 requiere regresión de cambios de comportamiento Android 16, especialmente compatibilidad de UI/edge-to-edge, navegación, permisos, notificaciones y flujos de archivos/compartición. Validar en emulador API 36 y dispositivo físico.
- El Manifest desactiva backup de Android y excluye explícitamente bases de datos, preferencias y archivos de extracción/transferencia. Esto parece coherente con el backup propio cifrado, pero falta revisar el flujo de exportación/restauración y explicar al usuario cómo recuperar datos al cambiar de dispositivo.

### Estado de cierre
- CI #937 Android 15: **APROBADO**.
- Migración de configuración a API 36: **APLICADA, CI PENDIENTE**.
- Aptitud para publicación: **NO APTO TODAVÍA** hasta CI API 36, validación física, AAB release, seguridad/privacidad y checklist Play Console.
- Sin publicación, sin cambios en `main`, sin cambios de credenciales/firma ni datos reales.


### Revisión estática Android 16 / UI y navegación — 10/12/2026
- Fuente oficial de cambios dirigidos a API 36: https://developer.android.com/about/versions/16/behavior-changes-16 .
- Android 16 elimina la posibilidad de excluir edge-to-edge y activa navegación predictiva; además, en pantallas con smallest width >=600dp ignora restricciones antiguas de orientación/relación de aspecto y exige comprobar layouts adaptables.
- Inspección estática de `MainActivity.kt`: se usa Material 3 `Scaffold` con `innerPadding` aplicado al contenido; no se encontraron referencias a `BackHandler`, `onBackPressed`, `WindowCompat`, `setDecorFitsSystemWindows` ni exclusión edge-to-edge explícita. El layout cambia a sidebar cuando `screenWidthDp >= 840`; el modo ancho está contemplado, pero aún requiere prueba visual y funcional en Android 16 con ventana >=600dp y en teléfono.
- No se aplicó parche de UI a ciegas. Casos obligatorios para cierre: barra de estado/navegación no tapa formularios, teclado no tapa acciones, navegación atrás predictiva desde cada pantalla, cambio de orientación/ventana, sidebar en tablet y navegación inferior en teléfono.
- El proyecto no declara una orientación fija en el Manifest revisado. La app debe demostrar que formularios, tablas y reportes siguen utilizables al redimensionar/rotar en dispositivos de pantalla grande.
- En el código principal se encontraron nombres internos heredados `NexoraWelcomeIntro`, `NexoraSidebar` y `NexoraFinancialChart`; no son evidencia de texto visible. Pendiente búsqueda global de recursos/textos visibles Nexora/GestioPro antes de la ficha de tienda.
- El Manifest principal no declara permisos Android; usa FileProvider no exportado y tráfico cleartext desactivado. Esto es una observación estática, no una auditoría completa de SDKs, privacidad ni tratamiento de datos.


### Requisito de compatibilidad de páginas de memoria de 16 KB — 10/12/2026
- Google Play exige que las apps con código nativo soporten dispositivos de 16 KB; la documentación oficial indica que las apps dirigidas a API 35+ deben ser compatibles y que desde 01/02/2027 no se podrán publicar actualizaciones que no lo sean: https://developer.android.com/guide/practices/page-sizes .
- PrimordiaSyn incluye SQLCipher Android `net.zetetic:sqlcipher-android:4.16.0@aar`, por lo que el APK contiene código nativo y no se puede clasificar como Kotlin-only. Zetetic declara soporte 16 KB desde SQLCipher Android 4.6.1: https://www.zetetic.net/blog/2025/06/26/sqlcipher-for-android-16kb-page-size-support/ .
- La versión declarada 4.16.0 supera esa versión mínima, lo cual es una buena señal, pero **no certifica el paquete final**: se debe inspeccionar el APK/AAB release y todos los `.so` transitivos, comprobar ELF LOAD alignment y ZIP alignment 16 KB, y ejecutar en emulador/dispositivo configurado con `PAGE_SIZE=16384`.
- AGP 8.11.1 ya supera el mínimo 8.5.1 de empaquetado documentado por Android; no se debe añadir `useLegacyPackaging` sin evidencia de que alguna biblioteca lo requiera.
- Estado: **PENDIENTE DE EVIDENCIA DEL ARTEFACTO**. No se afirma compatibilidad certificada todavía.


### Cierre CI #941 y actualización Compose BOM — 10/12/2026
- Run #941 `48652045746`, commit `19119e08a72994c9d897b304cc0eaadafe4a3910`: **SUCCESS** en ambos jobs.
- `android-build`: unit tests, compilación instrumentada, lint y APK Debug completados.
- `android-instrumented-tests`: suite instrumentada ejecutada correctamente en emulador Android 16 / API 36.
- La migración AGP 8.11.1 + Gradle 8.13 + SDK 36 queda validada por CI en ese commit.
- Se corrigió la versión del Compose BOM para respetar el objetivo técnico previamente establecido: `androidx.compose:compose-bom:2026.01.00` en implementación y androidTest. Commit `e925ac5162d0688081e01bd4f9c7b24c9ac0f045`.
- CI #942, run `48655108502`, commit `e925ac5...`: en ejecución al momento de esta actualización; no se declara aún compatible el nuevo BOM hasta que termine.
- Fuente oficial para BOM: https://developer.android.com/develop/ui/compose/bom . Compose BOM coordina versiones de librerías Compose; no actualiza por sí solo Kotlin Compose Compiler, que sigue alineado con Kotlin 2.0.21 en este proyecto.

### Próximas tareas de desarrollo priorizadas
1. Cerrar CI #942 con Compose BOM 2026.01.00.
2. Incorporar verificación automática de bibliotecas nativas y alineación de 16 KB sobre artefactos de prueba, sin generar ni firmar release.
3. Completar pruebas de comportamiento Android 16 y UI adaptable en móvil/tablet.
4. Auditar todo el flujo de AAB release sin introducir secretos ni credenciales en el repositorio.
5. Completar privacidad/Data safety y revisión de dependencias/permisos.
6. Pruebas físicas de regresión en el dispositivo del usuario antes de declarar candidata a publicación.


### Verificación automática de 16 KB añadida a CI — 10/12/2026
- Se añadió al workflow un paso que inspecciona la APK Debug de validación: ejecuta `zipalign -c -P 16 -v 4`, extrae bibliotecas `.so`, exige que existan bibliotecas nativas y comprueba que cada segmento ELF `LOAD` tenga alineación mínima `0x4000`.
- Commit del workflow: `a334e0699faf947473c8365c6b14cf614ebe11a9`.
- Run #943 `48655248417` quedó pendiente/en cola al registrar este cambio. La verificación 16 KB **no está aprobada** hasta que el paso se ejecute satisfactoriamente.
- Este control verifica alineación del APK Debug y no sustituye el análisis del AAB release ni la prueba en dispositivo/emulador con tamaño de página 16 KB.


### Cierre de CI #942/#943 — Compose BOM y alineación 16 KB — 10/12/2026
- CI #942, run `48655108502`, commit `e925ac5162d0688081e01bd4f9c7b24c9ac0f045`: terminó **CANCELLED**. No se considera aprobado. El log de Android Lint muestra un fallo de Gradle al ejecutar `:app:mergeDebugResources` porque no pudo eliminar archivos del directorio incremental (archivos abiertos o archivos nuevos durante la limpieza); no muestra un diagnóstico de lint de código. El job instrumentado también fue cancelado.
- CI #943, run `48655248417`, commit `a334e0699faf947473c8365c6b14cf614ebe11a9`: **SUCCESS en ambos jobs**. Incluye Compose BOM `2026.01.00`, unit tests, compilación de androidTest, Android Lint, APK Debug, pruebas instrumentadas Android 16/API 36 y el paso `Verify 16 KB ZIP and native ELF alignment`.
- El resultado #943 posterior valida el BOM y el control de alineación del APK Debug en el código que contiene esos cambios; no transforma el run #942 cancelado en aprobado.
- La rama consultada sigue siendo `playstore-production`, HEAD `96ff620f8c9dc72e05aebbe181b845b1ed1047dd`; aparece sin protección (`protected=false`). No se cambió la rama ni se tocó `main`.
- Alcance de la verificación 16 KB: APK Debug y bibliotecas nativas incluidas en ese artefacto. Aún falta repetir la inspección sobre el AAB release y ejecutar una prueba con tamaño de página de 16 KB.
- No se publicaron artefactos, no se alteraron claves, firma ni datos reales.

### Siguiente bloque de auditoría — persistencia y migraciones
- La base Room declara versión 26 y mantiene migraciones explícitas desde 1→2 hasta 25→26; la ruta de apertura normal y la ruta de migración de respaldos registran la cadena completa.
- Hallazgo de mantenibilidad/garantía: `exportSchema = false`; no se generan esquemas Room versionados para revisar diferencias estructurales automáticamente. La validación de respaldo comprueba tablas/columnas críticas y `foreign_key_check`, pero no sustituye una suite de migración que abra fixtures reales de cada versión histórica.
- Se debe añadir/confirmar cobertura de migración de versiones antiguas representativas (especialmente 23→24→25→26 y 24→25→26), con filas históricas y relaciones conservadas, en almacenamiento aislado de pruebas. No ejecutar migraciones sobre la base real del usuario durante la auditoría.
- Se revisará también el mecanismo de exportación/importación de respaldos cifrados y el comportamiento ante interrupción, archivo truncado, contraseña incorrecta y fallo al reemplazar base/fotos. Los tests instrumentados actuales cubren varios de estos escenarios, pero se debe cerrar el mapa de cobertura antes de declarar el subsistema terminado.


### Resultado de inspección adicional — migraciones, restauración y marca — 10/12/2026
- La suite instrumentada contiene pruebas específicas para cada migración 12→13 hasta 25→26 y un fixture genuino de base v8 que se vuelve a abrir mediante Room para recorrer la cadena hasta v26 y comprobar el recálculo de cierres históricos. También hay pruebas de recuperación tras interrupciones, restauración de backup cifrado completo, backup SQLite antiguo, perfil inválido, PIN incorrecto y preservación de fotos/perfil.
- La restauración de un respaldo ejecuta `migrateBackupFile` antes de validar el esquema final; por tanto, el límite `MIN_SUPPORTED_SCHEMA_VERSION=24` de `DatabaseTransfer.validate` se aplica después de la migración en el flujo de restore. El verificador de respaldo se usa al terminar una exportación nueva, no como paso previo del flujo de restauración.
- Cobertura que todavía conviene ampliar: fixtures de las versiones 1–7 y una prueba de extremo a extremo de restauración desde un archivo histórico real anonimizado. No se debe obtener ni usar información real del usuario para crear fixtures; generar datos sintéticos.
- La base mantiene `exportSchema=false`. No provoca por sí sola una pérdida de datos, pero impide conservar snapshots de esquema Room para comparar cambios de entidades/índices en CI. Queda como mejora prioritaria: activar exportación de esquemas con ubicación KSP versionada y añadir los JSON generados sólo después de comprobar que corresponden a la versión 26 y que el build los reproduce.
- Barrido de `MainActivity.kt`: las cadenas visibles encontradas usan «PrimordiaSyn»; las coincidencias «Nexora» restantes son nombres internos de funciones privadas (`NexoraWelcomeIntro`, `NexoraSidebar`, `NexoraFinancialChart`), no texto mostrado al usuario. El Manifest declara la etiqueta «PrimordiaSyn», no se encontró un archivo `strings.xml` en la ruta estándar. No cambiar `applicationId=com.gestiopro.app` ni el nombre interno de la base durante el cambio de marca, para no romper identidad de Play Store ni datos existentes.
- El Manifest principal no declara permisos Android y mantiene `usesCleartextTraffic=false`; el FileProvider está `exported=false`. Esto reduce superficie declarada, pero aún falta inventario completo de dependencias transitivas, SDKs, Data safety y política de privacidad basada en los flujos reales.
- No se aplicaron cambios funcionales al DAO ni a la base de datos en esta inspección. CI #943 permanece como evidencia de compilación, lint y pruebas instrumentadas aprobadas; no equivale a pruebas físicas ni a validación de AAB.


### Inicio de cierre integral de bloqueos de publicación — 10/12/2026
- Se habilitó Room schema export: `GestionProDatabase.exportSchema=true`; KSP dirige los JSON a `android/app/schemas`. CI exige el snapshot `com.gestiopro.app.data.local.GestionProDatabase/26.json` y lo publica como artefacto. **Pendiente:** obtener el primer JSON generado y añadirlo al repositorio como snapshot versionado; confirmar en CI que la ruta coincide.
- CI amplía la validación de Release: `lintRelease`, `bundleRelease` sin firma, verificación ZIP del AAB y comprobación de todos los ELF nativos del AAB con LOAD alignment mínimo `0x4000`. El artefacto se etiqueta explícitamente como unsigned/review only. No usa ni requiere credenciales de firma. **Pendiente:** run completo verde y revisión del AAB generado; esto no es un paquete publicable firmado.
- CI añade un control del Manifest combinado de Release para detectar cualquier permiso Android introducido por dependencias. **Pendiente:** comprobar que el output del merger está en la ruta esperada y que la política de permisos no bloquea el build por una declaración legítima que deba auditarse.
- Se creó `docs/PRIVACIDAD_SEGURIDAD_DATOS_PRIMORDIASYN.md` como auditoría interna (no política legal/publicable). Registra los datos locales, SQLCipher/Keystore, backups AES-GCM, preferencias privadas del perfil, uso iniciado por el usuario de WhatsApp/selector de archivos, dependencias directas y verificaciones pendientes.
- Hallazgo para revisión de privacidad: el perfil comercial (incluidos teléfono, dirección, correo e identificación fiscal) se guarda en SharedPreferences privadas de la app, fuera de la base SQLCipher. No cambiar el formato ni migrar datos sin pruebas de compatibilidad y plan de recuperación.
- El código fuente del Manifest no declara permisos. La revisión final requiere comprobar el Manifest combinado y el árbol transitivo Release; no se declara todavía que no exista transmisión por dependencias.
- Runs disparados por los commits de configuración: #944 (`48658887359`) quedó atascado en estado in_progress sin pasos/logs recuperables; #945–#947 fueron cancelados al llegar commits posteriores. #948 (`48659228072`, commit `afa59be`) quedó pending en la última consulta. No se contabiliza ninguno de esos runs como éxito. CI #943 sigue siendo la última aprobación completa del build Debug/instrumentación/16 KB.
- Bloqueos que dependen del titular y no se pueden inventar: responsable legal y datos de contacto para política de privacidad, URL HTTPS pública, confirmación de modelo de datos/servicios y respuestas de Play Console (audiencia, clasificación, Data safety); acceso administrativo para proteger la rama; custodia de clave de firma y acceso a Play Console. No publicar ni rellenar declaraciones por inferencia.
- Los commits de código/configuración recientes están limitados a `playstore-production`; sin cambios en `main`, sin firma, sin publicación y sin acceso a datos reales.


### Diagnóstico y corrección de CI #948 — 10/12/2026
- Run `48659228072`, commit probado `afa59be91ce67e219f370dcea657f019f4e0e5d9`: las pruebas instrumentadas Android 16 terminaron **SUCCESS**. En el job Android Build también aprobaron unit tests, compilación de androidTest, exportación del esquema Room v26, lint Debug, APK Debug, alineación 16 KB de ZIP/ELF en APK, `lintRelease` y `bundleRelease` sin firma.
- El único paso que falló fue la auditoría del Manifest combinado: detectó tres permisos reales añadidos por BiometricPrompt/AndroidX: `android.permission.USE_BIOMETRIC`, `android.permission.USE_FINGERPRINT` y `com.gestiopro.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. El control anterior rechazaba cualquier permiso y era demasiado estricto; el log no demuestra que sean permisos peligrosos ni que deban eliminarse.
- Se corrigió el workflow en `playstore-production` mediante una lista permitida exacta para esos tres permisos. El control ahora falla si aparece cualquier permiso adicional o falta alguno esperado. Commit del workflow: `fa7be81c678c9e6f9a278f2ea66e078d309c9d3b`. **Pendiente:** validar esta corrección en una nueva CI; no declarar aprobado todavía.
- Por el fallo del paso de Manifest, las etapas posteriores del run #948 (validación AAB y publicación de artefactos CI) quedaron omitidas. No se obtuvo aún un AAB revisado ni el snapshot Room como artefacto descargable.
- Advertencias no bloqueantes observadas en compilación: varias APIs Kotlin/Android marcadas deprecated y los runners reportaron avisos de deprecación para `actions/setup-java@v4` / Node 20. No son fallos del build, pero se registran para saneamiento posterior.
- Estado actual confirmado de la rama: `playstore-production`, HEAD `dc7c9b2bbebbc9020b1e2a3449af66cc965ae7aa` al momento de la consulta; sin protección de rama (`protected=false`). No se tocó `main` ni se publicaron builds.


### Ajuste del workflow y snapshot Room obtenido — 10/12/2026
- El primer ajuste de allowlist se corrigió inmediatamente para que `printf '%s\\n'` genere separadores de línea reales; la versión revisada del workflow ya muestra el escape correcto al leer el archivo. Commit: `424c39805dedfe9e18f5d43f4fcf242b8d4df869`.
- Se disparó CI #950, run `48662878380`, para validar el workflow corregido. Estado al actualizar esta hoja: pendiente/en cola; no se cuenta como aprobado.
- El artefacto `primordiasyn-room-schemas` de CI #948 se generó correctamente (ZIP 4,099 bytes) y contiene `com.gestiopro.app.data.local.GestionProDatabase/26.json` de 70,799 bytes, versión 26, identityHash `883e60cfe6c7e5f55b2291dfad11caff`. Se inspeccionó su cabecera y estructura. Falta incorporar el JSON completo al repositorio como snapshot versionado; el artefacto temporal no sustituye ese commit.


### Validación adicional del AAB — Bundletool 1.18.3 — 10/12/2026
- Se añadió un paso de CI posterior a la inspección ZIP/ELF del AAB Release: descarga Bundletool `1.18.3` desde el release oficial, verifica SHA-256 fijado (`a099cfa1543f55593bc2ed16a70a7c67fe54b1747bb7301f37fdfd6d91028e29`), ejecuta `bundletool validate` y exige `PAGE_ALIGNMENT_16K` en `bundletool dump config`.
- Cambio del workflow en `playstore-production`: commit `25df8684bcc68cbb3846fe85ca7f93234d52cec2`. El resultado sigue **PENDIENTE de CI**; no se ha validado aún un AAB final.
- El run #948 ya confirmó que KSP exporta el snapshot Room v26 y lo conserva como artefacto, pero el job falló antes de producir artefacto AAB. El JSON de 70,799 bytes está disponible dentro del artefacto CI; falta versionarlo en el repositorio.


### CI #951 aprobado y siguiente fase de 16 KB — 10/12/2026
- CI #951, run `48663060609`, commit `25df8684bcc68cbb3846fe85ca7f93234d52cec2`: **ambos jobs SUCCESS**. Android Build aprobó unit tests, compilación androidTest, exportación Room v26, Lint Debug, APK Debug, ZIP/ELF 16 KB, `lintRelease`, `bundleRelease`, allowlist de Manifest Release, validación Bundletool 1.18.3 y requisito `PAGE_ALIGNMENT_16K`. Instrumentadas Android 16 también aprobaron.
- Artefacto AAB unsigned Release generado: `primordiasyn-unsigned-release-aab`, 16,973,592 bytes, SHA-256 del ZIP de artefacto `0974b27d03214e985095cc0b2658d1388766e39c894eb6da102e721efbf4b3d0`. Es un AAB **sin firma**, únicamente para revisión; no es publicable.
- Artefacto Room v26 generado: `primordiasyn-room-schemas`, ZIP 4,099 bytes; contiene `26.json` de 70,799 bytes. El esquema fue inspeccionado desde el artefacto. Se añadió un job separado que, tras concluir los demás jobs, versionará automáticamente el snapshot generado en `playstore-production`; evita que el push de ese snapshot cancele las pruebas que aún estén ejecutándose.
- Se añadió un job específico de ejecución en Android 15 con imagen experimental `google_apis_ps16k` x86_64. Antes de las instrumentadas exige `adb shell getconf PAGE_SIZE = 16384` y desactiva el modo de compatibilidad 16 KB para que las bibliotecas incompatibles no pasen inadvertidas. La fuente oficial Android indica que el entorno debe confirmar 16384 y recomienda probar el comportamiento real de la app, no solo la alineación estática: https://developer.android.com/guide/practices/page-sizes . Referencia adicional de la acción de emulador: https://github.com/ReactiveCircus/android-emulator-runner/releases (target `google_apis_ps16k` soportado desde v2.35.0).
- Cambios del workflow: `ae7bb439848f2abf8a2ef04622f1601bed82ce8a` y `5af9ce2997fc03da117f16ac7bf69ae4a240040f`. **Pendiente CI**: el job nuevo 16 KB runtime y la serialización/commit del snapshot Room todavía no se han ejecutado en una CI completa.
- No se debe considerar la compatibilidad runtime 16 KB cerrada hasta que el job nuevo demuestre page size 16384, compatibilidad desactivada y todas las pruebas instrumentadas aprobadas.



### Diagnóstico CI #954 y endurecimiento de validaciones — 10/12/2026
- CI #954, run `48668267315`, commit `fccab6566764f6110935b06f0ea4d900f7e40a4f`: `android-build` **SUCCESS**; el job `commit-room-schemas` **SUCCESS** y descargó/versionó el snapshot Room generado. Los jobs de instrumentación Android 16 y Android 15 16 KB fallaron por causas distintas de la lógica funcional de la app:
  - Android 16: Gradle no pudo resolver el plugin KSP `2.0.21-1.0.28` desde los repositorios configurados. Se registra como fallo de resolución de dependencia/red del runner; requiere repetir con caché de dependencias escribible y comprobar si es transitorio.
  - Android 15 16 KB: el emulador inició y reportó SDK 35, pero `adb shell getconf PAGE_SIZE` devolvió salida vacía; la comprobación falló antes de instalar o ejecutar las pruebas. Por tanto, aún no hay evidencia runtime 16 KB.
- Se actualizó el workflow en el commit `44f64af5569a1d903fb010591673a7659b36ebec`: se habilitó caché Gradle escribible en los jobs de emulador y se robusteció la lectura del tamaño de página con espera del dispositivo y fallback a `KernelPageSize` de `/proc/self/smaps`, que debe confirmar 16 kB. **Pendiente:** CI de este commit y revisar sus logs antes de aceptar el fallback como evidencia.
- La hoja de cierre se mantiene en esta rama; no se tocaron `main`, datos reales, firma ni publicación. El estado de rama antes del último ajuste era `playstore-production`; la protección de rama seguía desactivada (`protected=false`).
- No se atribuye el fallo de resolución KSP a una regresión de código sin una reproducción. No se considera aprobada la instrumentación Android 16 ni la prueba runtime 16 KB en CI #954.

## Seguimiento CI #955 — corrección del script 16 KB (10-12-2026)
- Android build, pruebas unitarias, compilación de instrumentadas, lint, AAB unsigned y validación Bundletool/16 KB: SUCCESS.
- Instrumentadas Android 16: SUCCESS.
- Android 15 16 KB runtime: FAILED por sintaxis del script del workflow, no por fallo de la app. El runner ejecutó el bloque condicional multilínea como una orden sh -c incompleta y terminó con “expecting fi”; el emulador sí arrancó y reportó API 35.
- Corrección aplicada en .github/workflows/android.yml: condicional de detección de tamaño de página compactado en una sola línea para evitar el problema de interpretación del script por la acción del emulador.
- Commit de corrección: 26a39df9c5b18b2efbc8e8acbc6b4584aa5561d9 en playstore-production. Pendiente comprobar el nuevo CI; todavía no existe evidencia de runtime 16 KB aprobado.


## Seguimiento CI #960 — diagnóstico de prueba runtime 16 KB (10-12-2026)
- Run #960 `48676071279`, commit `10fd41eac0edf87a1f136593ffa07ccfca659e2a`: **FAILURE global**.
- `android-build`: **SUCCESS**. Pasaron unit tests, compilación instrumentada, exportación Room v26, Lint Debug, APK Debug, alineación ZIP/ELF 16 KB, `lintRelease`, AAB Release sin firma, allowlist de Manifest, validación Bundletool 1.18.3 y carga de artefactos unsigned.
- `android-instrumented-tests`: **SUCCESS** en emulador Android 16/API 36.
- `commit-room-schemas`: **SUCCESS**; snapshot Room descargado y versionado por el job.
- `android-16kb-runtime-tests`: **FAILURE antes de instalar/ejecutar PrimordiaSyn**. El emulador Android 15 API 35 `google_apis_ps16k` arrancó, pero el comando `adb exec-out cat /proc/self/auxv` produjo un archivo sin entrada `AT_PAGESZ`; el parser devolvió valor vacío. No es un fallo funcional de la app y tampoco constituye evidencia de tamaño de página 16 KB.
- Se descarta el método de lectura actual de `/proc/self/auxv`. No se debe sustituir por un valor fijo ni relajar el control. Próxima corrección: medir `getpagesize()/sysconf(_SC_PAGESIZE)` desde el propio proceso instrumentado de PrimordiaSyn en el emulador 16 KB, o usar un mecanismo Android documentado que informe el tamaño real del proceso; luego desactivar compatibilidad y ejecutar la suite instrumentada.
- Commit probado conserva los controles estáticos del APK/AAB y el AAB unsigned; no está firmado ni es publicable. No se tocó `main`, no se modificaron datos reales ni credenciales.
- Estado de cierre: build y pruebas Android 16 aprobados en este commit; runtime 16 KB sigue **PENDIENTE**. La CI global no está verde.


## Seguimiento CI #969 — runtime Android 15 de 16 KB aprobado (11-12-2026)

- Rama: `playstore-production`; commit: `69450a994eb66dd0eb2741ba1610c226cd6d2e4b` (`Give Android 15 16 KB emulator enough memory for instrumentation`).
- Run #969, ID `48684382676`: **SUCCESS global**. Jobs `android-build`, `android-instrumented-tests`, `android-16kb-runtime-tests` y `commit-room-schemas`: **SUCCESS**.
- El job de build aprobó pruebas unitarias, compilación de instrumentadas, exportación Room, Android Lint, APK Debug, ZIP/ELF alignment 16 KB, lintRelease, AAB Release sin firma, allowlist del Manifest y validación Bundletool 1.18.3 con `PAGE_ALIGNMENT_16K`.
- La suite instrumentada Android 15 16 KB produjo XML con **156 pruebas, 0 fallos, 0 errores y 0 omitidas**. Incluye el test `PageSizeRuntimeInstrumentedTest.applicationProcessRunsWithSixteenKilobyteKernelPages`: **PASSED**, que verifica 16.384 bytes desde el proceso instrumentado de PrimordiaSyn.
- Android 16 instrumentadas: **SUCCESS**. Pruebas de fotos, recuperación/restauración y formularios también figuran aprobadas en el diagnóstico de Android 15.
- El emulador requirió aumentar memoria a 4096 MB tras el OOM de #968. La causa de #968 fue presión de memoria del emulador, no un fallo confirmado de migración Room. El ajuste está en `.github/workflows/android.yml`.
- Artefacto AAB de este run: `primordiasyn-unsigned-release-aab`, ID `16474176468`, ZIP SHA-256 `8ebffd21150f821c6dd4a2cb8dc79e563d44d68ab90b6df357ae569f3133ba5f`. Es un AAB **sin firma**, para revisión; no es publicable ni se ha subido a Play Console. El hash indicado es del ZIP del artefacto, no del AAB interno.
- Se corrige la interpretación anterior de #968: el test histórico v8 quedó interrumpido por el proceso terminado por lowmemorykiller; no se observó una excepción de migración. En #969 la suite completa pasa.
- Estado: se cierra el bloqueo de CI runtime 16 KB en este commit. Esto no cierra la auditoría funcional completa, las validaciones físicas pendientes, privacidad/listing ni configuración de firma. No se tocó `main`, no se publicaron builds y no se accedió a datos reales.


## Auditoría de integración de estados de cuenta y auxiliares CxC/inventario — revisión estática (11-12-2026)

Revisión sobre `playstore-production`, commit de código `69450a994eb66dd0eb2741ba1610c226cd6d2e4b`:

- La pantalla de estado de cuenta carga `customerAccountStatement` / `supplierAccountStatement`; consulta también el historial de abonos/pagos de saldo inicial para reconocer reversiones. La UI muestra cargos, abonos/créditos y saldo acumulado, e informa que saldos iniciales y sus abonos se presentan separados de facturas.
- El DAO `receivablesAging(today)` combina facturas abiertas y saldos iniciales de clientes, descuenta los abonos de saldo inicial registrados hasta el final del día consultado y calcula días vencidos usando la fecha de vencimiento. Existe una prueba instrumentada que comprueba saldo inicial, pagos acumulados y días de atraso.
- El auxiliar de inventario consulta `inventoryMovementsReport` por rango semiabierto de fechas y genera CSV; el filtro opcional por producto y la ordenación cronológica están implementados en DAO.
- La pantalla de reportes vuelve a consultar los datos al exportar, limpia resultados previos al cambiar el rango y comunica explícitamente cuando el auxiliar no contiene movimientos o CxC no tiene registros pendientes.
- No se identificó en esta pasada una omisión evidente entre estas llamadas UI y DAO. Esto es revisión estática; no demuestra que el usuario haya probado los archivos CSV ni la conciliación completa en dispositivo físico.
- Próximo trabajo: revisar la matriz de pruebas de fechas límite (vencimiento hoy/ayer, abonos el mismo día y posteriores, saldo inicial sin fecha, reversión), verificar el contenido CSV y contrastar totales del auxiliar con estados de cuenta. Mantener P0-03/P1-03 abiertos hasta completar pruebas y evidencia física.

**Estado:** integración estática revisada; sin cambio de código en este subbloque porque no apareció un defecto reproducible que justificara modificar lógica financiera.


## Regresión CxC — límites de vencimiento (11-12-2026)

- Se añadió a `GestionProDaoInstrumentedTest` la prueba `receivablesAgingTreatsDueTodayAsCurrentAndYesterdayAsOneDayOverdue`.
- Comprueba con datos sintéticos que una factura vencida ayer refleja 1 día de atraso; una factura que vence hoy, mañana o carece de fecha de vencimiento no se marca como vencida.
- Cambio de pruebas en commit `59b4b389078829ad4a8f3ac011bc7a5656c17ad3`, rama `playstore-production`.
- **Pendiente:** ejecutar CI y confirmar que la prueba se ejecuta en emulador. Esta adición no equivale a validación física ni cierra P0-03/P1-03. La revisión de abonos con fecha de corte y conciliación del CSV sigue pendiente.


## Exportación CxC — estados CSV y resultado CI #970 (11-12-2026)

- Se añadió prueba unitaria `receivablesCsvDistinguishesDueTodayFromFutureAndUndatedInvoices`: verifica que el CSV distinga `Vence hoy`, `Al día` y `Sin fecha de vencimiento`. Commit: `40e6dde163dc806401df0d7da0833b80302227b2`.
- CI #970 (`48686223591`) terminó en **failure**, pero el fallo no fue una aserción ni compilación del código: el job instrumentado Android 16 se detuvo al descargar el paquete Android Emulator por `Error on ZipFile unknown archive`; el emulador nunca llegó a arrancar y Gradle `connectedDebugAndroidTest` no se ejecutó.
- En ese mismo run, `android-build` y `android-16kb-runtime-tests` terminaron SUCCESS; el fallo instrumental queda clasificado como infraestructura/descarga SDK, no como prueba funcional aprobada o fallida.
- El nuevo test unitario de CSV y el test instrumentado de límites de vencimiento quedan **pendientes de ejecución verificable** en una CI posterior. No se cierra conciliación ni P0-03/P1-03.


## Registro de continuidad — CI #971 y conciliación de libros (2026-12-10)

- Rama: `playstore-production`; commit probado: `40e6dde163dc806401df0d7da0833b80302227b2`.
- CI #971 / run `48687440755`: **SUCCESS global**. Jobs `android-build`, `android-instrumented-tests`, `android-16kb-runtime-tests` y `commit-room-schemas`: SUCCESS.
- Quedaron ejecutados los unit tests (incluida la nueva regresión CSV CxC para vence hoy, futuro y sin vencimiento), pruebas instrumentadas Android 16 y Android 15 con páginas de 16 KB, Lint, APK Debug, AAB Release sin firma y validación Bundletool/alineación 16 KB.
- El fallo #970 fue infraestructura de descarga del emulador Android (archivo ZIP inválido); #971 lo superó y completó ambos grupos de instrumentadas. No se cuenta #970 como fallo funcional.
- Revisión estática adicional de `GestionProDao.kt`: el libro bancario incluye cobros y abonos de saldos iniciales de clientes, pagos a proveedores y abonos a saldos iniciales de proveedores, gastos/anulaciones y devoluciones; separa movimientos por transferencia y calcula saldo acumulado. El libro de caja/operaciones incluye abonos y pagos de saldos iniciales con impacto efectivo solo cuando el método es efectivo. La pantalla carga ambos libros por páginas y limpia datos del período anterior antes de recargar.
- Esta revisión confirma presencia de rutas SQL/UI, **no** conciliación física de movimientos reales ni verificación de CSV/PDF en dispositivo. P0-05, P1-03 y PHY-08 permanecen abiertos hasta pruebas controladas.
- Siguiente lote: auditar idempotencia y atomicidad de las operaciones restantes (P0-01/P0-02), con foco en reversos de ventas/devoluciones y pagos iniciales; agregar pruebas de rollback solo donde la cobertura actual no lo demuestre.


## Prueba adicional de atomicidad — devolución a proveedor (2026-12-10)

- Commit de prueba: `351b55292a710bf15ee6e6d2034f913197892faa` en `playstore-production`.
- Se agregó `supplierReturnStockFailureRollsBackEarlierProductAndLedgerChanges` a `GestionProDaoInstrumentedTest.kt`.
- Escenario sintético: una devolución a proveedor intenta descontar inventario de dos productos; el primer producto tiene existencias y el segundo no. La prueba exige que la transacción revierta el primer descuento y su movimiento, mantenga el total/saldo de la compra y no inserte la devolución.
- La prueba está **añadida pero pendiente de CI**; no se considera aprobada hasta que Android instrumented tests la ejecuten y pasen.


## Resultado CI #972 — atomicidad de devolución a proveedor (2026-12-11)

- Rama de ejecución: `playstore-production`; commit de código probado: `351b55292a710bf15ee6e6d2034f913197892faa`.
- CI #972 / run `48689296323`: **SUCCESS global**. Jobs `android-build`, `android-instrumented-tests`, `android-16kb-runtime-tests` y `commit-room-schemas`: SUCCESS.
- Android 15 16 KB ejecutó 158 pruebas instrumentadas: **0 fallos, 0 omitidas**. Android 16 ejecutó 159 pruebas: **0 fallos, 1 omitida**; la omitida es la comprobación específica de tamaño de página 16 KB, que corresponde al entorno Android 15 dedicado. Build, unit tests, Lint, APK Debug, AAB Release unsigned, allowlist de Manifest, Bundletool 1.18.3 y validación `PAGE_ALIGNMENT_16K`: SUCCESS.
- La nueva regresión `supplierReturnStockFailureRollsBackEarlierProductAndLedgerChanges` está incluida en el código del commit probado y la suite instrumentada completó sin fallos. Los logs resumidos de Actions no publican el nombre de cada test individual; por ello se registra como suite aprobada sobre el commit que contiene la prueba, no como informe XML individual por método.
- Artefacto AAB generado únicamente para revisión: unsigned, no firmado y no publicable. No se subió a Play Console.
- La rama avanzó después del run por el commit documental `56a8cd1072bec3354bf91b796e8f85e3395f5ddc`; el código probado sigue siendo `351b552...`. La rama continúa sin protección (`protected=false`).
- Resultado: regresión de atomicidad añadida y CI global aprobada. No cierra toda la matriz P0 ni la validación física de devoluciones, caja/banco y reportes.

**Última actualización:** 2026-12-11. CI #972 run `48689296323`, SUCCESS.


## Revisión de configuración y privacidad — 2026-12-11

Rama revisada: `playstore-production`.

- Configuración Android observada en `android/app/build.gradle.kts`: `applicationId=com.gestiopro.app`, `minSdk=26`, `compileSdk=36`, `targetSdk=36`, `versionCode=1`, `versionName=0.1.0`. El build Debug agrega el sufijo `.sandbox`, evitando instalar la compilación de pruebas encima de la aplicación de producción.
- Manifest fuente: etiqueta PrimordiaSyn, `allowBackup=false`, `usesCleartextTraffic=false`, Activity principal exportada como launcher y FileProvider no exportado con concesión temporal de URI. No declara permisos Android explícitos. La aprobación CI del Manifest combinado Release y su allowlist sigue siendo la evidencia de Release disponible.
- `data_extraction_rules.xml` excluye root, bases de datos, preferencias y archivos tanto de cloud backup como de device transfer. Esto es coherente con el respaldo manual cifrado y evita confiar la copia de datos comerciales al backup automático de Android.
- Perfil del negocio (`BusinessProfile.kt`) guarda nombre comercial, propietario, teléfono, WhatsApp, dirección, correo e identificación fiscal en preferencias privadas de la app, no en SQLCipher. Es almacenamiento privado del sandbox Android, pero no tiene cifrado de campo propio. Debe permanecer explícito en Data safety y en la política; cualquier migración a almacenamiento cifrado requiere diseñar y probar lectura/migración de datos existentes y restauración de respaldos, por lo que no se cambia a ciegas.
- El código de respaldo confirma cifrado portátil AES-256-GCM con PBKDF2-HMAC-SHA256 y 600.000 iteraciones; el formato antiguo SQLite plano se admite por compatibilidad. La restauración de esos respaldos ya fue confirmada físicamente por el usuario; la compatibilidad debe seguir protegida por pruebas de regresión.
- Dependencias directas de producción observadas: AndroidX/Compose, Room, SQLCipher y AndroidX SQLite; no se declararon SDK directos de anuncios/analítica en el archivo Gradle revisado. **El inventario transitivo de Release y la prueba de tráfico siguen pendientes**, por lo que no se declara ausencia total de transmisión o recopilación.
- `versionCode=1` no se modifica sin conocer el historial de publicación en Play Console. Si ya existió una versión publicada con ese código, habrá que incrementarlo antes de cargar una actualización.
- No se encontraron en este lote datos que permitan completar titular legal, correo público de privacidad/soporte, domicilio/jurisdicción ni URL HTTPS de política. Son bloqueos externos que no deben inventarse.

**Conclusión de este lote:** configuración base y flujos de almacenamiento revisados; no se detectó motivo para cambiar el código de forma preventiva. Continúan abiertos el inventario transitivo, tráfico Release, Data safety, política pública, datos legales del titular, protección de rama, firma de Release y validaciones físicas/funcionales restantes.

## Corrección de idempotencia — apertura de caja desde Reportes (2026-12-11)

- En la revisión de ambas pantallas de flujo de efectivo se encontró que la apertura de caja de la sección **Reportes** recibía `operationId`, pero construía `CashOpeningBalanceEntity` con un UUID nuevo. Eso anulaba la protección de reintentos del DAO en esa ruta y podía crear aperturas duplicadas si se repetía el guardado después de un resultado incierto.
- Se corrigió `MainActivity.kt` para reutilizar el identificador estable `operationId`, igual que la pantalla de Flujo de efectivo y la apertura bancaria.
- El DAO ya tiene la prueba instrumentada `retryingSameOpeningBalancesAndExpenseDoesNotCreateDuplicates`, que verifica que repetir una misma referencia de apertura de caja/banco no inserte duplicados. La corrección de UI debe pasar CI antes de marcarse como cerrada.
- Commit de código: `5158c96c6ff096c16e29111f4cc8da6830abf4d7`, rama `playstore-production`.
- Estado: **CORREGIDO EN CÓDIGO / CI PENDIENTE**. No se ha hecho prueba física de esta ruta. Mantener P0-01 abierto hasta CI y prueba aislada de flujo de caja.

## Auditoría funcional-financiera — verificación de rutas existentes (2026-12-11)

- Se revisaron entidades, DAO, pantallas y pruebas de saldos iniciales, CxC, CxP, pagos/abonos, caja/banco, inventario y producción.
- Los saldos iniciales de clientes y proveedores tienen pagos separados, validación de sobrepago, fecha mínima, idempotencia, historial, estado de cuenta y reversión compensatoria. Los reportes descuentan abonos/reversiones y clasifican efectivo frente a transferencia.
- CxC incluye facturas y saldos iniciales en el auxiliar de antigüedad; la prueba cubre vencimiento ayer/hoy/mañana y fecha ausente. El CSV también distingue esos estados.
- CxP mantiene facturas y saldo inicial por separado, pagos trazables, estados de cuenta y totales de período. No se encontró una función simétrica `payablesAging` con días vencidos para proveedores; la lista de compras pendientes se ordena por fecha de vencimiento. Registrar como mejora funcional a decidir, no como defecto de saldo.
- Inventario cuenta con libro de movimientos y pruebas de conciliación entre existencias y movimientos, devoluciones, anulaciones, ajustes y rollback multiproducto.
- Producción por receta y rápida registra consumos, costo ponderado y entradas de producto terminado en transacción; pruebas cubren costo, reintento y rollback. El usuario ya confirmó físicamente que producción por receta y notas libres funcionan.
- CI #972 ejecutó 158 instrumentadas en Android 15 16 KB (0 fallos, 0 omitidas) y 159 en Android 16 (0 fallos, 1 omitida: el test específico de tamaño de página, reservado al emulador Android 15 16 KB).
- Esta revisión no demuestra conciliación física ni exportaciones CSV/PDF probadas en el teléfono. P0-01/P0-02/P0-03/P0-04/P0-05 y PHY-08 siguen abiertos hasta ejecutar CI sobre el commit de corrección y las pruebas controladas pendientes.

## Actualización de continuidad — CI #973 y siguiente lote (2026-12-11)

- Rama actual confirmada: `playstore-production`.
- HEAD actual al revisar: `368ab4dc3018a621ffa8bee0c2cab1bf570a93f7` (commit documental: “Record cash opening idempotency fix and financial audit”).
- CI #973 / run `48691548069`: **SUCCESS global** sobre el commit de código `5158c96c6ff096c16e29111f4cc8da6830abf4d7`. Los cuatro jobs terminaron SUCCESS: `android-build`, `android-instrumented-tests`, `android-16kb-runtime-tests` y `commit-room-schemas`.
- El job de build completó unit tests, compilación de instrumentadas, verificación de esquema Room, Android Lint, APK Debug, AAB Release unsigned, auditoría de permisos del Manifest combinado y validación Bundletool/alineación 16 KB. Los jobs instrumentados Android 16 y Android 15 16 KB finalizaron SUCCESS.
- Con esto, la corrección de idempotencia de apertura de caja desde Reportes queda **CORREGIDA + CI**. Sigue pendiente la comprobación física aislada de esa ruta y la conciliación final de caja.
- La rama continúa sin protección configurada (`protected=false`); la activación de reglas/branch protection requiere permisos administrativos del repositorio. No se cambia en este lote.
- La referencia de la hoja anterior a CI #972/commit `351b552` se conserva como evidencia histórica; el estado más reciente es CI #973/commit `5158c96` y HEAD documental `368ab4d`.

### Hallazgo concreto pendiente — auxiliar de antigüedad de CxP

- El DAO ya expone `ReceivableAgingRow` y `receivablesAging(today)`, y la pantalla Reportes carga/exporta el auxiliar de CxC.
- Para proveedores existe `openPayables()` y estado de cuenta individual, pero no se encontró una estructura ni consulta equivalente `PayableAgingRow` / `payablesAging(today)` con días vencidos y saldo pendiente por proveedor.
- Trabajo siguiente: crear auxiliar simétrico de CxP que incluya facturas pendientes y saldos iniciales, pagos/reversiones aplicados, fecha de vencimiento, días vencidos y proveedor; añadir exportación CSV y pruebas para vencido/hoy/futuro/sin fecha, abonos parciales y saldos iniciales. No alterar saldos contables ni el cálculo de caja/banco.
- Clasificación: mejora funcional P1-03; aún no implementada ni probada.

### Mejora aprobada para diseño — cargos adicionales opcionales en ventas

- Requisito confirmado por el usuario: sección completamente opcional y desactivada por defecto. Si no se activa, la venta se registra exactamente como hoy, sin cargos automáticos ni campos obligatorios adicionales.
- Si se activa, permitir uno o varios conceptos e importes (por ejemplo Delivery, transporte, empaque u otro), visibles en el detalle y total de factura.
- Los cargos no son líneas de producto, no descuentan inventario y no alteran costo/ganancia bruta de los productos. Deben participar correctamente en total facturado, pagos y CxC, y quedar separados en reportes.
- Se requiere migración Room no destructiva, respaldo/restauración, anulaciones y política explícita de reembolso; no implementar mediante productos ficticios ni `sale_lines`.
- Estado: **REQUISITO DEFINIDO / NO IMPLEMENTADO**. Se ejecutará después de cerrar el auxiliar de CxP y con pruebas de migración, cobro, CxC, anulación y devolución.

**Última actualización de esta hoja:** 2026-12-11. Rama `playstore-production`; CI #973 run `48691548069` SUCCESS sobre `5158c96c6ff096c16e29111f4cc8da6830abf4d7`; HEAD documental `368ab4dc3018a621ffa8bee0c2cab1bf570a93f7`.

## Comprobación de ejecución y matriz financiera — revisión adicional (2026-12-11)

### Ejecución CI #973 comprobada directamente en GitHub Actions

- Run `48691548069`: estado `completed`, conclusión `success`, rama `playstore-production`, SHA probado `5158c96c6ff096c16e29111f4cc8da6830abf4d7`.
- Jobs consultados individualmente: `android-build` SUCCESS, `android-instrumented-tests` SUCCESS, `android-16kb-runtime-tests` SUCCESS y `commit-room-schemas` SUCCESS. No hay jobs fallidos ni cancelados en el último intento.
- La rama después avanzó por documentación, no por cambios funcionales: HEAD `d7b260c80ce2ec9e18f4cc310946e3098464fe5d`. No se debe confundir HEAD documental con el SHA de código ejecutado en CI.

### Auditoría de cobertura automatizada revisada en el código de pruebas

- **Saldos iniciales:** pruebas de alta/edición/limpieza, bloqueo en períodos cerrados, historial, límites de sobrepago, fechas, reversión compensatoria y reintentos idempotentes.
- **CxC:** facturas y saldo inicial, abonos, antigüedad con vencido/hoy/futuro y ausencia de fecha, saldo de dashboard y reportes al cierre del período.
- **CxP:** facturas y saldo inicial, pagos parciales, historial, abonos/reversiones, devoluciones, anticipos a proveedores y conciliación con el flujo de caja.
- **Caja y banco:** separación efectivo/transferencia/no clasificado, apertura de caja/banco, saldo disponible, alias históricos de efectivo, reversos y exclusión de transferencias del efectivo físico.
- **Inventario:** conciliación libro-stock, movimientos paginados, venta/compra, ajustes, devoluciones, cancelaciones, costo promedio, idempotencia y rollback multiproducto.
- **Producción:** producción por receta y rápida, consumo de ingredientes, entrada de producto terminado, costo promedio, atomicidad/rollback y neutralidad en caja/CxC/CxP.
- Las pruebas citadas existen en `GestionProDaoInstrumentedTest.kt` y la suite instrumentada de CI #973 terminó SUCCESS. Esto demuestra ejecución de la suite en los emuladores configurados; no equivale a validación física de cada caso ni demuestra por sí solo todos los importes en el dispositivo real.

### Hallazgo funcional que permanece abierto

- CxC ya tiene auxiliar de antigüedad en DAO y pantalla de Reportes.
- CxP todavía no tiene auxiliar equivalente por proveedor: faltan filas con saldo, fecha de compra/vencimiento, abonos, días vencidos y estado de saldo inicial. `openPayables()` solo lista facturas pendientes y no sustituye un auxiliar consolidado.
- Próximo cambio funcional propuesto: añadir `PayableAgingRow` y `payablesAging(today)`, con filas de facturas pendientes y saldos iniciales, excluir pagos posteriores a la fecha de corte, descontar abonos/reversiones según el ledger, mostrar proveedor/fecha/días vencidos y exportar CSV. Debe tener pruebas sintéticas para vencido/hoy/futuro/sin fecha, abonos parciales, reversión, saldo inicial y proveedor sin saldo. No requiere migración Room porque se calcula desde tablas existentes.
- No se ha modificado código funcional en esta revisión; se registra como siguiente lote para evitar afirmar una corrección antes de implementarla y pasar CI.

### Validación física y límites

- Las confirmaciones previas del usuario sobre backup/restauración, WhatsApp, rotación, producción por receta/notas libres y venta mixta se mantienen como evidencia reportada por usuario, con sus límites ya documentados.
- La prueba física de caja desde Reportes, conciliación integral de efectivo/transferencias, exportaciones y matriz completa de CxP siguen pendientes de confirmación en dispositivo.
- No se han tocado datos reales, firmado ni publicado artefactos.

**Estado de esta revisión:** ejecución CI #973 verificada; cobertura automatizada financiera inspeccionada; hallazgo de CxP definido; implementación del auxiliar de CxP pendiente.


## Implementación inicial — auxiliar de antigüedad de CxP (2026-12-11)

- Se añadió `PayableAgingRow` y `GestionProDao.payablesAging(today)` en el DAO, calculando desde las tablas existentes `purchases`, `supplier_payments`, `suppliers` y `supplier_opening_balance_payments`.
- El auxiliar incluye facturas pendientes por proveedor y saldos iniciales; calcula abonos netos con corte a la fecha solicitada, incluyendo apuntes compensatorios negativos/reversiones sin editar ni borrar los registros originales. Los pagos posteriores a la fecha de corte no reducen el saldo de ese corte.
- Incluye fecha de compra, vencimiento, total, abonado, saldo, días de atraso, proveedor y tipo de registro. Vencimiento hoy no es atraso; fecha futura no es atraso; facturas sin `dueAt` quedan explícitamente sin fecha. El saldo inicial toma `openingBalanceAt` y, si no existe, la fecha de creación del proveedor, de forma equivalente al auxiliar CxC.
- Se integró la carga del auxiliar en Reportes, agrupación por proveedor, resumen de cartera vencida y exportación CSV. No se añadió entidad, columna, tabla ni migración Room. No se escriben ni recalculan saldos históricos.
- Commits de implementación en `playstore-production`: DAO/modelo `a35248a88f9a36adada43320d0a8223406657516`; pantalla y CSV `5a790515bfb9aa670d83ff90c4a647871903ef13`; carga en Reportes `95c5fe84f69a6f0e3d144f7eef0b1284c5282418`; prueba instrumentada `41d3eaa83a039011b18af8419debeb463b25de5b`.
- La nueva prueba `payablesAgingIncludesSupplierInvoicesOpeningBalancesAndDatedReversals` cubre factura vencida con abono parcial y reversión, pago posterior al corte, vencimiento hoy/mañana, factura sin vencimiento y saldo inicial con abono y reversión compensatoria.
- **Estado:** implementación escrita y prueba agregada; **CI/compilación todavía pendientes**. No se declara aprobada hasta ejecutar build y suite instrumentada. La exportación CSV está integrada en la pantalla; su archivo todavía requiere prueba de ejecución en dispositivo.
- **Sin migración Room. Sin modificación de saldos históricos. Sin acceso a datos reales. Sin firma ni publicación.**


### Reversión de abonos de facturas de proveedor

- Se añadió `reverseSupplierPayment(paymentId, reversedAt, reason)`: valida el pago original, evita doble reversión mediante referencia compensatoria única, exige fecha no anterior al pago y período abierto, y agrega un movimiento negativo sin borrar ni editar el pago original. Actualiza el saldo vigente de la compra dentro de la misma transacción.
- El auxiliar `payablesAging` suma ese movimiento negativo al libro de pagos y lo refleja en el abonado neto/saldo pendiente a la fecha de corte.
- Commit DAO: `f9d77870abcda27af4d9d528f18f00cdbe554689`; prueba instrumentada actualizada para usar el método real de reversión: `35b01edeb17183c29a0968278c1e2c228ddedee0`.
- La reversión de saldos iniciales de proveedor continúa usando el mecanismo compensatorio preexistente `reverseSupplierOpeningBalancePayment`.
- **Pendiente:** CI debe compilar y ejecutar la nueva prueba. La prueba de exportación CSV y la revisión física en Xiaomi 15 Pro siguen pendientes.


## Actualización de auditoría y CI — 2026-12-11

- **CI #979 / run `48695055665` — APROBADO globalmente** para el lote de CxP, incluido el commit de prueba `35b01edeb17183c29a0968278c1e2c228ddedee0`. Los cuatro jobs terminaron SUCCESS: `android-build` (`149681106412`), `android-instrumented-tests` (`149681108213`), `android-16kb-runtime-tests` (`149681111348`) y `commit-room-schemas` (`149684354225`).
- Evidencia del job instrumentado Android 16: 159 pruebas iniciadas; el registro muestra una prueba omitida por condición del entorno y cero fallos; finalizó con BUILD SUCCESSFUL. El job Android 15 de página de 16 KB finalizó 159 pruebas, cero omitidas y cero fallos. El job de build aprobó unitarias, compilación instrumentada, Room schema, Lint, APK Debug, AAB Release sin firma, auditoría de permisos del manifiesto y alineación 16 KB del AAB.
- La prueba de CxP con reversión real se integró antes de CI #979. Se considera **CORREGIDA + CI**, no validación física; la pantalla/CSV todavía requieren prueba real en Xiaomi 15 Pro con datos sintéticos.

### Revisión preliminar de seguridad y publicación

- `applicationId` sigue siendo `com.gestiopro.app`; `minSdk=26`, `targetSdk=36`, `compileSdk=36`, `versionCode=1`, `versionName=0.1.0`. El target API 36 cumple el requisito de nuevas apps que entra en vigor el 31-08-2026. No incrementar versión hasta definir el primer paquete de publicación y verificar que no exista un release previo.
- El manifiesto declara `allowBackup=false`, `fullBackupContent=false`, exclusión de datos en cloud/device transfer y `usesCleartextTraffic=false`; no declara permisos Android en el manifiesto principal. FileProvider está no exportado y con concesión URI temporal. La auditoría del manifiesto del CI #979 pasó.
- La base Room usa SQLCipher; la clave aleatoria se envuelve con AES-GCM y Android Keystore (`DatabaseEncryption`). El respaldo portátil cifra con AES-GCM y PBKDF2-HMAC-SHA256 (600.000 iteraciones), incluye perfil/fotos, verifica el archivo guardado y conserva restauración transaccional. Mantener pruebas físicas de recuperación y de PIN incorrecto/archivo alterado.
- **Bloqueador Play Store P0:** no se ha localizado una política de privacidad pública y accesible ni una ruta/enlace de privacidad dentro de la app. Google Play exige política publicada, accesible desde la ficha y desde la aplicación, incluso si la app no accede a datos sensibles; además exige completar Data safety y mantener coherencia entre ambos. La app procesa datos financieros/de contacto de clientes y datos del negocio localmente y permite compartir recibos/mensajes con WhatsApp, por lo que la declaración debe describir con precisión almacenamiento local, exportaciones/respaldos, uso de WhatsApp, destinatarios y retención. No inventar nombre legal, correo de privacidad ni URL; requerir datos verificados del desarrollador antes de publicar el documento.
- **Bloqueadores de publicación aún abiertos:** datos del desarrollador/contacto de privacidad y URL pública; política de privacidad in-app; formulario Data safety; ficha Play Store (descripción corta/larga, categoría, icono, capturas, gráfico destacado y correo de soporte); clasificación de contenido, audiencia/target age y declaraciones de anuncios; acceso a Play Console, prueba cerrada requerida según tipo/cuenta y revisión de políticas; firma final/AAB firmado y versionado. No firmar ni subir el AAB sin autorización expresa.
- `versionCode=1` es adecuado como candidato inicial solo si no se ha publicado antes este `applicationId`; verificarlo en Play Console antes de fijar el release. El CI genera AAB unsigned deliberadamente; no hay evidencia de paquete firmado ni de carga en Play Console.
- La hoja maestra anterior conserva tareas funcionales P0/P1/P2. No se declara PrimordiaSyn lista para producción ni para Play Store hasta cerrar esas tareas y obtener validación física y de Play Console.

**Restricciones preservadas:** solo `playstore-production`; `main` intacta; sin migración innecesaria por CxP; sin manipular datos reales ni respaldos reales; sin firma, subida ni publicación.


### Seguridad — diagnóstico de respaldo

- En `DatabaseEncryption`, el error de ATTACH DATABASE podía propagar a la interfaz rutas privadas, métricas de almacenamiento y hasta 6.000 caracteres de stack trace. Se cambió el mensaje visible por uno genérico que confirma que el original permanece intacto; el detalle técnico queda únicamente en Logcat para diagnóstico local.
- Commit: `1f1b88253e28b86f01304a7027bc5a5be4c22736`. **Pendiente CI de este commit**; no se considera cerrado hasta que compile y pase regresión.
- La revisión estática confirma SQLCipher con clave envuelta por AES-GCM/Android Keystore, respaldo portable autenticado AES-GCM + PBKDF2, exclusión de Android Auto Backup y ausencia de permisos en el manifiesto principal. No sustituye pruebas físicas de PIN incorrecto, archivo alterado, pérdida de clave, interrupción y recuperación.
- No se cambia la política de bloqueo de sesión: el estado autenticado se conserva al pasar a segundo plano normal y se vuelve a bloquear tras recreación real del proceso, comportamiento que debe seguir cubierto por prueba física.


### CI #980 — cierre de ajuste de seguridad (2026-12-11)

- Run `48696888339` (#980), asociado al commit de seguridad `1f1b88253e28b86f01304a7027bc5a5be4c22736`: **SUCCESS global**.
- Jobs completados correctamente: `android-instrumented-tests` (`149686267338`), `android-build` (`149686267602`), `android-16kb-runtime-tests` (`149686267628`) y `commit-room-schemas` (`149689349249`).
- El cambio de mensaje de error del respaldo queda **compilado y cubierto por CI**. Esto no sustituye la prueba física de fallos de almacenamiento/restauración en Xiaomi 15 Pro.
- La rama de trabajo sigue siendo exclusivamente `playstore-production`; no se ha firmado ni publicado ningún artefacto.

### Siguiente bloque de auditoría — CxC y conciliación

- Continuar revisión de antigüedad de CxC, abonos, reversiones, saldos iniciales y efecto de anulaciones/devoluciones sobre el auxiliar y estado de cuenta.
- Contrastar el saldo del auxiliar con el estado de cuenta y los totales de Reportes usando fixtures sintéticos; verificar corte temporal, vencimiento y ausencia de doble contabilización.
- Revisar después la conciliación caja/banco y los movimientos de inventario asociados a ventas, compras, devoluciones y producción.
- No modificar saldos históricos ni introducir migraciones salvo que una carencia funcional demostrada lo haga imprescindible.


### CxC — implementación de reversión de abonos de facturas (validación CI pendiente)

- Se implementó `reverseSalePayment(...)` en el DAO como movimiento compensatorio negativo; no se modifica ni elimina el cobro original y no se agrega tabla ni migración Room.
- La operación valida período abierto, motivo obligatorio, cobro original positivo, fecha no anterior al original, ausencia de reversión previa, venta existente/no anulada y saldo suficiente. Actualiza saldo pagado, deuda y estado de factura dentro de transacción.
- El estado de cuenta de cliente ahora diferencia `Abono` de `Reversión de abono`, reflejando débito/ crédito compensatorio. Se habilitó la acción desde la pantalla de estado de cuenta y se impide usar un movimiento negativo como recibo de WhatsApp.
- Se agregó prueba instrumentada `reversingSalePaymentAppendsCompensatingEntryAndRestoresReceivable`: comprueba conservación del cobro original, asiento compensatorio, saldo de factura, auxiliar CxC, aging, prevención de doble reversión y conciliación de saldo/movimientos bancarios con transferencia.
- La prueba y los cambios están en `playstore-production`; último commit de prueba `20f9816e65bf18f82fc2cec2873a09ee24618b65`. **CI #990 / run `48698601024` aparece pendiente** al momento de esta actualización; no afirmar compilación ni tests aprobados hasta obtener resultado final.
- Pendiente tras CI: revisar comportamiento con efectivo además de transferencia, reversiones en período distinto, ventas anuladas y reporte mensual; ejecutar prueba física en Xiaomi 15 Pro antes de cerrar CxC.


### Conciliación financiera — revisión de reversión CxC

- La consulta de caja y el saldo bancario calculan el flujo sumando los importes del ledger de pagos; el asiento compensatorio negativo reduce el saldo de la misma vía de pago. Se añadió aserción instrumentada específica para transferencia (saldo bancario neto cero tras cobro y reversión).
- La vista de movimientos bancarios no usa un tipo de operación específico para reversión de cobros, pero conserva el detalle de la nota del asiento compensatorio; la prueba localiza ese movimiento por el detalle y comprueba impacto neto cero. Revisar posteriormente si conviene etiquetarlo explícitamente en la UI sin alterar el modelo persistido.
- No se tocaron saldos reales, datos de usuarios, historial ni esquemas Room.

### CI #991 — validación de CxC y conciliación bancaria (2026-12-11)

- Run `48698615728`, commit probado `20f9816e65bf18f82fc2cec2873a09ee24618b65`: **SUCCESS global**.
- Jobs aprobados: `android-16kb-runtime-tests` (`149692966168`), `android-instrumented-tests` (`149692966563`), `android-build` (`149692966755`) y `commit-room-schemas` (`149695570665`).
- Queda validada por CI la prueba instrumentada de reversión de abono CxC y conciliación bancaria con transferencia, incluida en ese commit. Esto no equivale a validación física en Xiaomi 15 Pro ni cierra todos los escenarios de caja/banco.
- El HEAD actual de `playstore-production` es `2a517c0b33461637101f03f5f031e20ac0cbb05d`, un commit posterior de documentación; la ejecución #991 probó su commit padre `20f9816e65bf18f82fc2cec2873a09ee24618b65`, no el HEAD documental.
- No se ha generado ni publicado APK/AAB de producción, ni se ha firmado un lanzamiento.

### Próxima auditoría funcional prioritaria

- CxP: revisar si la reversión de abonos de facturas de proveedores está accesible desde el estado de cuenta y el historial, no solo implementada en DAO; comprobar que la reversión se identifica en la interfaz y en reportes.
- Añadir pruebas de conciliación de reversión de pago a proveedor con efectivo y transferencia, incluyendo antigüedad de CxP y saldo pendiente, antes de modificar pantallas.
- Mantener las pruebas con datos sintéticos y evitar migraciones Room mientras las tablas actuales permitan asientos compensatorios.


### CI #995 — reversión de pagos CxP (2026-12-11)

- Run `48700100697`, commit probado `2794d17d6e9f5e16f13790c3bcc942953279094c`: **SUCCESS global**.
- Jobs aprobados: `android-16kb-runtime-tests` (`149699266163`), `android-build` (`149699266404`), `android-instrumented-tests` (`149699266460`) y `commit-room-schemas` (`149701997075`).
- El cambio habilita reversión de pagos de facturas de proveedores desde el estado de cuenta, identifica los asientos negativos como `Reversión de pago`, los presenta como débito, reconoce los originales ya revertidos y bloquea una segunda reversión.
- La prueba instrumentada comprueba el saldo de factura, historial original + compensatorio, estado de cuenta, antigüedad de CxP y protección contra duplicados. La validación corresponde al commit indicado; no es prueba física en Xiaomi 15 Pro.
- No se realizaron migraciones Room, cambios de rama, publicación ni firma de release.

### Próxima auditoría: conciliación CxP por medio de pago

- Ampliar la prueba de reversión de pago a proveedor para verificar por separado efectivo y transferencia, incluyendo caja, saldo bancario y movimientos visibles.
- Confirmar el tratamiento de reversión de pagos en reportes financieros y cortes por fecha.
- Mantener datos sintéticos; no ejecutar pruebas sobre el libro real del usuario.


### CI #997 — conciliación CxP en caja y banco (2026-12-11)

- Run `48701716463`, commit probado `9c5b40dfd19d03cc6ee41d33700a40ab1c5b16ff`: **SUCCESS global**.
- Jobs aprobados: `android-instrumented-tests` (`149702708652`), `android-build` (`149702709085`), `android-16kb-runtime-tests` (`149702709091`) y `commit-room-schemas` (`149704918847`).
- La consulta de movimientos bancarios ahora etiqueta claramente los asientos negativos como `Reversión de pago a proveedor` y conserva el impacto compensatorio correcto.
- La prueba instrumentada verifica que reversar un pago por transferencia restaura el saldo bancario y deja dos movimientos con impacto neto cero; también comprueba que reversar un pago en efectivo restaura el total de pagos a proveedor y el efectivo disponible. Se mantienen las comprobaciones de CxP/antigüedad.
- El workflow también compiló el AAB de release **sin firmar** y validó manifiesto/permisos y alineación 16 KB; el artefacto se genera solo para revisión. No se firmó ni subió a Play Console.
- Sin migraciones Room ni uso de datos reales. La rama de trabajo sigue siendo `playstore-production`.

### Siguiente bloque — auditoría de reportes e inventario

- Revisar de extremo a extremo que ventas, compras, devoluciones, ajustes y producción creen exactamente un movimiento de inventario y que las reversiones/anulaciones compensen sin borrar historial.
- Conciliar cantidades y costo de inventario con kardex, existencias, reportes de entrada/salida y costo de ventas usando fixtures sintéticos.
- Contrastar los reportes de caja, banco, ventas, cobros CxC, pagos CxP y ganancias por rangos de fechas, incluidos límites de día/mes y asientos compensatorios.
- No declarar cierre funcional hasta completar CI y pruebas físicas pendientes; no generar ni publicar release firmado sin autorización expresa.


### CI #998 — conciliación de kardex y compatibilidad Android (2026-12-11)

- Run `48702628810`, commit probado `20715bc3f832dee27ad3a6fbda8c925134d356d5`: **SUCCESS global**.
- Jobs aprobados: `android-instrumented-tests` (`149705745214`), `android-16kb-runtime-tests` (`149705745441`), `android-build` (`149705745673`) y `commit-room-schemas` (job completado correctamente).
- La prueba de kardex contrasta el reporte de movimientos con el conjunto de asientos persistidos, comprueba identificadores únicos, continuidad de saldos y coincidencia del saldo final con la existencia del producto.
- La inspección de DAO y pruebas instrumentadas confirma cobertura existente para devoluciones de ventas y compras: topes por cantidad/importe acumulado, costo histórico, existencias disponibles, transacciones atómicas, reversión de saldos, reembolsos en efectivo/transferencia, corte entre períodos y prevención de duplicados. Se reutiliza esa cobertura; no se duplican pruebas sin una brecha demostrada.
- El manifiesto principal mantiene `allowBackup=false`, `usesCleartextTraffic=false`, sin permisos Android declarados y con `FileProvider` no exportado y concesión temporal de URI. Esto no sustituye la revisión de SDKs/dependencias ni el formulario Data safety.
- No se cambió el esquema Room ni se usaron datos reales. Rama `playstore-production`; sin firma ni publicación.

### Próxima fase — revisión de privacidad y superficie de seguridad

- Auditar dependencias/SDKs, flujos de datos, exportación/compartición de archivos, almacenamiento de credenciales y controles de sesión para preparar una declaración Data safety verificable.
- Confirmar si existe una pantalla/enlace de privacidad dentro de la aplicación; sigue abierto el bloqueo de política pública y datos legales verificados del desarrollador.
- No crear política con datos de contacto inventados ni declarar prácticas de terceros sin evidencia de dependencias y comportamiento.


### Auditoría de autenticación y almacenamiento local — revisión estática

- `MainActivity` bloquea el acceso hasta confirmar el bloqueo seguro del dispositivo mediante `BiometricPrompt` (biometría o credencial del dispositivo). La sesión se conserva en cambios de configuración y durante el selector externo; un reinicio real del proceso vuelve a iniciar bloqueada. La actividad de autenticación no está exportada.
- Esta protección depende de la seguridad configurada en Android; no equivale a cuentas independientes, roles comerciales ni licencia remota por usuario/dispositivo.
- La base Room está protegida con SQLCipher; su clave aleatoria se envuelve con AES-GCM mediante una clave de Android Keystore. El flujo de migración cifra una copia verificada y conserva ruta de recuperación ante interrupciones.
- Los respaldos portátiles usan AES-GCM autenticado y PBKDF2-HMAC-SHA256 (600.000 iteraciones); el formato heredado SQLite sin cifrar se admite explícitamente para recuperar respaldos antiguos. Mantener esta compatibilidad documentada y no tratar esos archivos heredados como respaldos nuevos seguros.
- La configuración Gradle inspeccionada declara dependencias directas de AndroidX/Compose/Room, SQLCipher y pruebas; no se observó SDK directo de publicidad/analítica ni permiso `INTERNET` en el manifiesto principal. Completar inventario de dependencias transitivas y manifiesto fusionado antes de Data safety.
- La aplicación no tiene actualmente evidencia de un servicio/backend de licencias. Por tanto, no se debe prometer demostración temporal revocable en línea ni implementar validación remota como si ya existiera infraestructura. Esa función requeriría definir y aprobar un backend, tratamiento de datos, conectividad y costos.
- Sin cambios de código ni permisos en esta revisión. La política pública, el enlace de privacidad dentro de la app y Data safety siguen bloqueando la publicación; requieren información verificada del desarrollador y revisión completa de los flujos de datos.


### Inventario preliminar de flujos de datos y compartición — revisión estática

- Rama comprobada: `playstore-production`; HEAD previo a esta nota: `5386cb25bee169a188242fc5024b6a64c47eebc0`. No se cambió de rama.
- Revisados manifiestos principal y debug, reglas de extracción, configuración Gradle, `MainActivity`, `BusinessProfile`, `ProductPhotoSharing`, `DatabaseTransfer`, cifrado y exportación de reportes.
- El manifiesto principal no declara permisos Android; `allowBackup=false`, las reglas de extracción excluyen root/database/shared preferences/files para cloud backup y device transfer, `usesCleartextTraffic=false`, y el `FileProvider` está `exported=false` con concesión temporal de lectura. La configuración de fotos limita el proveedor a `files/product_images/`.
- Los datos del negocio (nombre, propietario, teléfono, WhatsApp, dirección, correo y RNC) y los datos operativos se guardan localmente. Los respaldos portátiles son iniciados por el usuario mediante selector de documentos del sistema; la app cifra, escribe y vuelve a leer/verificar el archivo seleccionado. Los reportes PDF/CSV también se guardan en el destino que el usuario elige.
- Compartición voluntaria con WhatsApp: si el usuario solicita enviar un recibo/mensaje, el número del destinatario y el texto se incorporan a un enlace `https://wa.me/` abierto mediante `ACTION_VIEW`; si no hay teléfono, se abre el selector de compartir con el texto. Para publicar una foto de producto en Estado, se entrega la imagen privada y el nombre del producto a WhatsApp/WhatsApp Business mediante `ACTION_SEND` y URI temporal de lectura. Esto debe reflejarse en la explicación de privacidad y en el análisis Data safety; no equivale a recopilación silenciosa por PrimordiaSyn.
- En las dependencias directas declaradas no aparecen SDKs de anuncios, analítica, Firebase, Crashlytics, Retrofit u OkHttp. La revisión estática de fuentes de producción encontró integraciones explícitas de WhatsApp, pero no encontró clientes HTTP/SDK de analítica en los archivos revisados. No se declara todavía que la app no comparta ningún dato: falta resolver dependencias transitivas y el manifiesto fusionado de cada variante.
- `product_photo_paths.xml` limita el acceso del proveedor a fotos privadas del producto. El flujo de respaldo/restore contiene manejo de temporales y recuperación ante interrupciones; se mantiene como revisión de código, no como nueva prueba física.
- Pendientes que permanecen abiertos: obtener e inspeccionar manifiesto fusionado y árbol completo de dependencias resueltas desde CI; completar matriz por categoría de datos, destino y finalidad; localizar/implementar enlace de política de privacidad dentro de la app y política pública con datos legales verificados. No se inventan identidad legal, contacto ni URL.
- Sin cambios de código, permisos, esquema Room, datos reales, firma ni publicación en este lote. Esta nota es documentación de revisión estática y no una certificación Data safety ni aprobación Play Store.


### Resultado del control CI sobre el manifiesto fusionado de release

- Se inspeccionó el paso `Audit merged release manifest permissions` del workflow `.github/workflows/android.yml`.
- CI #998 (run `48702628810`) ejecutó `lintRelease` y `bundleRelease` y completó satisfactoriamente la auditoría del manifiesto fusionado de release.
- La lista permitida exacta comprobada por el workflow es: `android.permission.USE_BIOMETRIC`, `android.permission.USE_FINGERPRINT` y `com.gestiopro.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. El propio control documenta que corresponden a compatibilidad de BiometricPrompt y permiso de receptor AndroidX protegido por firma.
- No se encontró permiso `INTERNET` en esa lista de permisos fusionados; la revisión de código también localizó compartición iniciada por el usuario con WhatsApp mediante enlace `wa.me` y `ACTION_SEND`. Esto no debe confundirse con que PrimordiaSyn recolecte o transmita datos en segundo plano.
- Límite: el workflow verifica el conjunto de permisos, no genera un inventario completo de dependencias transitivas ni una declaración Data safety. Esos dos puntos siguen pendientes antes de completar la ficha de privacidad.


### Corrección del recibo de venta compartido por WhatsApp

- Detectada una omisión de presentación: el mensaje de factura/recibo mostraba el importe total guardado, pero no desglosaba subtotal y descuento; por ello el cliente no podía identificar con claridad cuánto debía pagar después del descuento.
- En `MainActivity.kt`, el resumen del mensaje ahora muestra subtotal, descuento aplicado como importe negativo cuando existe, **TOTAL FINAL A PAGAR** usando `sale.totalCents`, pagado y saldo pendiente.
- La modificación es exclusivamente de presentación del recibo. No cambia `SaleEntity`, el cálculo de descuento, los movimientos de inventario, pagos, caja, ganancias ni CxC.
- Commit: `a32fac496796b5331e2eeb9977b304db65590143`.
- CI #999 run `48706060876`: iniciado para este commit; resultado pendiente al registrar esta nota.
- Pendiente validación física en Xiaomi 15 Pro: crear una venta con descuento, enviar factura por WhatsApp y confirmar que el cliente vea el subtotal, descuento y total final correctos. No se declara validada físicamente todavía.


### Delivery opcional en ventas y compatibilidad de respaldos — auditoría en curso

- Rama: `playstore-production`. No se cambió de rama, no se tocó `main`, no se creó PR ni se publicó release.
- Se incorporó `deliveryCents` a `SaleEntity` con valor por defecto cero y migración Room 26→27. Las ventas históricas conservan su subtotal, descuento, total y saldo; el cargo nuevo solo se aplica a ventas que lo indiquen.
- En `Registrar venta` se añadió el control opcional **Venta con delivery**. Desactivado por defecto; al activarlo permite introducir el cargo, lo suma al total/pendiente y lo separa en el recibo de WhatsApp. El formulario de compra no aplica delivery.
- El DAO valida que el cargo no sea negativo y que `totalCents = subtotalCents - discountCents + deliveryCents`. El recibo muestra Delivery como concepto separado. No se añadió el cargo al costo de producto ni al cálculo de ganancia bruta de líneas de producto.
- Prueba instrumentada añadida para persistencia del cargo y total; prueba de migración comprueba que las ventas históricas quedan con delivery cero y que la migración se puede ejecutar de nuevo sin duplicar la columna.
- CI #1007, run `48706607002`, compiló correctamente, pero fallaron pruebas instrumentadas de restauración: unas rutas de respaldo ya tenían la columna aunque conservaban una versión interna anterior, y `DatabaseTransfer` todavía rechazaba el esquema 27. No se declara éxito de pruebas.
- Correcciones aplicadas: migración 26→27 idempotente mediante inspección de `PRAGMA table_info(sales)`; `DatabaseTransfer` ahora acepta esquema 27; se amplió la prueba para ejecutar la migración dos veces.
- Último CI observado para el lote corregido: run `48709064680` (commit de código `1b0e270d8ea64749b850df2c30ca450487d14e44`) quedó en cola al momento de esta nota. Confirmar resultado final y todos los jobs antes de declarar validación.
- Pendiente prueba física en Xiaomi 15 Pro: venta con delivery activado y desactivado, comprobar total, saldo/CxC, caja o banco según forma de pago y recibo WhatsApp. No instalar APK anterior ni declarar validación física antes de esa comprobación.

### Alertas de inventario — revisión de comportamiento

- El inventario ya dispone de umbral calculado por producto a partir de ventas netas de los últimos 90 días, plazo de entrega del proveedor y días de seguridad configurables (valores iniciales 7 y 7 días). El punto de pedido se calcula con la demanda diaria; agotado se cuenta por separado cuando la existencia es cero.
- El dashboard ya muestra métricas de productos activos, bajo stock y agotados. Se mejoró la lista de inventario para que cada producto activo muestre una señal visible **STOCK BAJO** o **AGOTADO**, calculada con la misma demanda y configuración del dashboard.
- Se añadió prueba unitaria para verificar que el umbral de alerta responde a cambios en plazo de entrega y días de seguridad. La actualización de la demanda se realiza junto con la carga/recarga de datos de la pantalla.
- Estas son alertas visibles dentro del dashboard e inventario; no se afirma que existan notificaciones push o avisos del sistema Android.
- Validación automatizada pendiente junto con CI #1012/run `48709064680`; confirmar que compilación, pruebas unitarias e instrumentadas pasan. Después revisar en dispositivo que la alerta cambie al vender, comprar y registrar devoluciones.


### Conciliación de Delivery en reportes y CxC — 2026-12-11

- CI #1014 aprobó la corrección anterior de restauración Room v27: pruebas instrumentadas Android 16, Android 15/16 KB, build, unit tests, Lint, manifiesto y AAB sin firmar.
- La auditoría de extremo a extremo detectó que el cargo Delivery se guardaba en la venta, pero faltaba en algunos agregados históricos y auxiliares.
- Corregido en `GestionProDao.kt`: ventas netas de Reportes, cancelaciones, ventas mensuales, CxC del período, antigüedad, estado de cuenta del cliente, movimientos detallados de Reportes y KPI de ventas del día ahora usan `subtotal - descuento + delivery`.
- El detalle del movimiento de venta identifica el cargo como concepto separado. Las cancelaciones revierten el total completo de la factura, incluido Delivery.
- Se conserva deliberadamente el cálculo de utilidad bruta basado en líneas de producto y costo histórico: el cargo de Delivery no se convierte en ingreso de producto ni altera el margen bruto de los artículos.
- Prueba instrumentada ampliada para verificar factura de RD$95.00 (subtotal RD$100.00, descuento RD$10.00, Delivery RD$5.00), Reportes, CxC, antigüedad, estado de cuenta, ventas mensuales, KPI diario, detalle del movimiento y utilidad bruta sin inflar por Delivery.
- Commits: conciliación DAO `bbef55e69b0fc20114596fc76d2cc6af86637338`; prueba de conciliación `c7765cbd2a9dfc9d8794261c0587264b07e7a156`.
- CI #1015 corresponde al commit DAO y CI #1016 al commit con prueba ampliada; ambos deben revisarse antes de declarar este bloque aprobado. No declarar validación física.
- Pendiente: verificar la conciliación de Delivery en caja/banco y recibo WhatsApp en Xiaomi 15 Pro con una venta sintética; comparar también exportación PDF/CSV. No usar datos reales.

### Conciliación Delivery — resultado CI #1016 y auditoría de exportaciones (11-12-2026)

- CI #1016, run `48721507455`, sobre el commit de pruebas `c7765cbd2a9dfc9d8794261c0587264b07e7a156`: **SUCCESS**. Aprobados los jobs Android 16 instrumentado, Android 15 con páginas de 16 KB, build/unit tests, Lint, manifiesto fusionado, AAB sin firmar y validación Bundletool/16 KB. CI #1015 fue cancelado al ser sustituido por #1016; no se considera un fallo funcional.
- La rama consultada sigue siendo `playstore-production`; su HEAD observado fue `edc8445ce9bee9fbe59f5aed28208d8c590eb192`. No se cambió de rama ni se modificó `main`.
- Revisión estática de exportación: el PDF vuelve a consultar `periodReport`, `periodProfit` y `periodTransactionsPage` para el mismo rango; el CSV hace lo mismo y pagina el detalle. Como el DAO ya incluye `deliveryCents` en ventas netas y movimientos, el importe y el detalle de Delivery deben aparecer en el detalle exportado. El resumen PDF/CSV utiliza el agregado `salesCents`, que también incluye Delivery.
- Revisión estática de caja: `periodReport` separa cobros recibidos de ventas facturadas y clasifica los cobros por efectivo, transferencia y no clasificado. Por diseño, el Delivery facturado no se suma directamente a caja/banco; solo entra al registrarse un pago. Los reembolsos se clasifican aparte por medio de pago.
- **Pendiente de evidencia:** prueba controlada con datos sintéticos que registre una venta con Delivery y cobro en efectivo, otra con transferencia y una devolución/reembolso; contrastar saldo de caja/banco, detalle, PDF y CSV. La inspección del código no equivale a generar/abrir archivos en el Xiaomi 15 Pro.
- **Pendiente físico:** validar en Xiaomi 15 Pro el control Delivery activado/desactivado, total, CxC, cobro, recibo WhatsApp y exportaciones. No usar datos reales ni instalar un APK antiguo.
- La reversión/devolución de artículos valida cantidades e importes contra líneas de producto; no se ha implementado ni confirmado una devolución independiente del cargo de Delivery. No ofrecer esa capacidad como existente.
- El CI aprobó un AAB **sin firmar** para revisión automatizada; no se firmó ni publicó ningún paquete.

### Corrección de actividades duplicadas en ventas de contado (11-12-2026)

- Evidencia del usuario: en "Últimas actividades", una venta de cliente ocasional aparecía como dos filas con el mismo importe y minuto: `Venta` y `Cobro / abono` con nota `Pago inicial`. No eran dos ventas almacenadas: la consulta mostraba por separado la factura y el cobro inicial.
- DAO corregido en `recentBusinessActivities`: el cobro original marcado `Pago inicial` se integra visualmente en la fila `Venta`, mostrando método de pago y entrada de efectivo cuando corresponde. Se conserva el evento separado para abonos posteriores y reversiones.
- Prueba instrumentada añadida: `recentActivitiesCombinesInitialSalePaymentButKeepsLaterCollectionsSeparate`, cubre pago inicial en efectivo y abono posterior por transferencia.
- Commit DAO: `342b1145cb163f036d33bac3b33ef7e70f5e43ca`.
- Commit de prueba: `f8033d9d3e4af137315fa5713fcfe569d3990206`.
- CI #1017 (`48724258413`) fue sustituido/cancelado por la ejecución del commit de prueba; CI #1018 (`48724263104`) estaba pendiente al registrar esta nota. No declarar la corrección aprobada hasta que #1018 finalice correctamente.
- El cambio afecta únicamente a la presentación de "Últimas actividades"; no elimina ni altera pagos, facturas, CxC, caja, bancos o reportes financieros.


### Auditoría de preparación para Google Play — 11-12-2026

- Se revisó configuración Android en android/app/build.gradle.kts: applicationId=com.gestiopro.app, minSdk=26, targetSdk=36, versionCode=1, versionName=0.1.0; no se modificaron identidad, firma ni versiones.
- El manifiesto principal mantiene allowBackup=false, usesCleartextTraffic=false, sin permisos Android declarados directamente y con FileProvider no exportado, concesión temporal de URI y rutas limitadas a files/product_images/.
- Las reglas Android de extracción excluyen root, bases de datos, preferencias y archivos tanto de cloud backup como de device transfer. Los respaldos portátiles siguen siendo un flujo iniciado por el usuario y cifrado por la aplicación; no confundir con Auto Backup del sistema.
- El workflow Android tenía permiso global contents: write, aunque solo el job que publica snapshots Room necesita escritura. Se redujo el permiso predeterminado a contents: read; el job commit-room-schemas conserva su permiso explícito contents: write. Commit de mínimo privilegio: cefdb0e35b30d891c88af2cd62ef5db25d5e5db2.
- CI #1019 (run 48766872828, commit cded00a6f6d64ba673f0cae2e890b0d02ae96485) terminó FAILURE en build/unit tests y ambos jobs instrumentados. Los logs no estuvieron disponibles mediante la descarga de GitHub durante esta revisión; no atribuir causa raíz sin recuperar los reportes/artifacts. La corrección de actividades duplicadas permanece NO APROBADA.
- Bloqueantes Play Store no resueltos: definir y publicar URL de política de privacidad accesible públicamente; completar la sección Data safety con inventario final de SDKs/dependencias transitivas y flujos de datos; confirmar identidad/contacto legal del desarrollador; completar ficha, clasificación de contenido, audiencia/target age, declaraciones de anuncios y capturas/icono. No inventar datos legales ni marcar declaraciones de consola sin confirmación.
- La revisión de dependencias directas no encontró SDK de anuncios/analítica ni cliente HTTP explícito; esto no basta para afirmar que no existen transferencias en dependencias transitivas. El manifiesto fusionado del release y el grafo runtime completo deben volver a revisarse antes de llenar Data safety.
- No hay permiso INTERNET en el manifiesto principal observado; los mensajes WhatsApp se lanzan mediante intents/URL externa y requieren declarar con precisión el comportamiento en privacidad y Data safety. No asumir que WhatsApp es un SDK integrado.
- No se cambió applicationId, firma, versión, target SDK ni se generó/publicó un paquete firmado. No se tocaron datos reales ni backups reales.


### Corrección SQL de actividades recientes — 11-12-2026

- Recuperados los logs de CI #1019/#1020: la compilación fallaba por dos errores de SQL en `GestionProDao.kt`: doble `WHERE` en `periodTransactionsPage` y referencias a `payments.reversalOfPaymentId`, columna que no existe en `PaymentEntity`.
- Corregido el filtro de `periodTransactionsPage`: ahora combina el rango de fechas y la exclusión del pago inicial en una sola cláusula `WHERE`.
- Corregida la identificación del pago inicial en `recentBusinessActivities`: usa el importe positivo y la nota normalizada `Pago inicial`; no consulta una columna inexistente. Los abonos posteriores y las reversiones negativas permanecen visibles.
- Commit: `28c58eff8a74f3ed4973dc73f7fa7b5a50517019`.
- CI #1021, run `48768004593`, terminó **SUCCESS** sobre el commit `28c58eff8a74f3ed4973dc73f7fa7b5a50517019`. Los cuatro jobs `android-build`, `android-instrumented-tests`, `android-16kb-runtime-tests` y `commit-room-schemas` finalizaron correctamente. Queda aprobada la corrección por CI; la comprobación visual en Xiaomi 15 Pro sigue pendiente.
- El fallo de CI #1020 también quedó explicado por los mismos errores SQL; el cambio de permisos mínimos del workflow no fue la causa técnica de la compilación.

### Preparación de ficha de Google Play — borrador técnico

**Nombre propuesto:** PrimordiaSyn.

**Descripción breve propuesta:** Gestiona ventas, compras, inventario, cobros, pagos y reportes de tu negocio desde un solo lugar.

**Descripción completa propuesta:**

PrimordiaSyn ayuda a organizar las operaciones diarias de pequeños negocios desde un dispositivo Android.

Funciones principales:
- Registra ventas y compras, con detalle de productos, descuentos y cargos de delivery.
- Controla existencias, movimientos de inventario y alertas de reposición.
- Consulta cuentas por cobrar y por pagar, saldos pendientes, vencimientos, abonos y reversiones.
- Revisa ingresos, cobros, gastos, pagos a proveedores y movimientos de caja y banco.
- Consulta reportes de ventas, compras, ganancias e inventario y exporta información en formatos disponibles dentro de la aplicación.
- Envía recibos y mensajes mediante WhatsApp cuando el usuario elige esa acción.
- Crea y restaura copias de seguridad cifradas iniciadas por el usuario.
- Protege el acceso mediante la autenticación biométrica o credencial configurada en el dispositivo.
- Incluye herramientas opcionales para registrar producción propia.

La disponibilidad de determinadas funciones depende de la configuración y los datos introducidos por el usuario. El usuario es responsable de verificar sus registros, respaldos y obligaciones contables o fiscales.

**Pendiente antes de aprobar el texto:** confirmar que la descripción coincide con la versión final probada; revisar límites de caracteres y traducciones en Play Console. No afirmar sincronización en nube, facturación fiscal electrónica, integración bancaria automática ni funciones no implementadas.

### Revisión preliminar de iconografía y activos

- El manifiesto usa `@mipmap/ic_launcher` y el adaptive icon actual reutiliza un vector de tienda/mostrador genérico; no comunica claramente la identidad PrimordiaSyn.
- Hay icono de launcher vectorial, pero no se ha verificado que exista el icono de alta resolución independiente exigido para la ficha de Play ni el gráfico de funciones de 1024×500.
- No se deben fabricar capturas promocionales que aparenten ser pantallas reales. Las capturas finales deben tomarse de la versión candidata validada en dispositivo y mostrar las funciones reales sin datos personales ni comerciales.
- La clasificación de contenido se obtiene completando el cuestionario IARC de Play Console; no se debe asignar una clasificación manual sin contestarlo. Audiencia objetivo y anuncios también requieren declaración veraz en Play Console.

### Bloqueos que requieren datos o acciones del titular

- Identidad legal verificada ante Google: debe coincidir exactamente con los documentos y el perfil personal de Play Console. El usuario indicó el nombre `Isaíasdr`; pendiente confirmar que sea la forma legal aceptada por Google.
- Perfil público previsto y confirmado por el usuario: nombre de desarrollador **PrimordiaSyn** y correo público de contacto **joch ydlacruz01@gmail.com**. Hacerlo visible en Google Play es una decisión explícita del titular; no implica que el correo se haya configurado ya en Play Console.
- URL pública definitiva de la política: requiere contenido aprobado y alojamiento HTTPS accesible mundialmente, sin inicio de sesión.
- Acceso del titular a Play Console para completar declaraciones de anuncios, audiencia, clasificación IARC y cargar ficha/activos.
- Prueba física pendiente de Delivery (activación/desactivación, totales, CxC, cobro en efectivo/transferencia, WhatsApp y exportaciones) y regresiones restantes en Xiaomi 15 Pro. No se declara superada por pruebas CI.


### Confirmación del perfil público de desarrollador — 11-12-2026

- El titular confirmó que la cuenta de Google Play será de tipo **personal**.
- Confirmó como marca/nombre público de desarrollador **PrimordiaSyn**.
- Confirmó expresamente que desea mostrar **joch ydlacruz01@gmail.com** como correo público de contacto.
- Esta configuración queda registrada para preparar la ficha; no se ha accedido ni modificado Play Console. Google puede mostrar también los datos legales verificados que correspondan a una cuenta personal, por lo que el nombre público no sustituye la identidad legal exigida por Google.
- Antes de completar el perfil, verificar que el nombre legal introducido por el titular coincide exactamente con la documentación aceptada por Google. No inferir ni alterar el nombre legal.


### Recibo de venta por WhatsApp con descuento — 11-12-2026

- Se añadió al mensaje la línea **“Subtotal después del descuento”**, calculada como `subtotalCents - discountCents`, inmediatamente después del importe del descuento. Se conserva la línea separada de delivery y el total final existente.
- Commit: `09f06051a1ab593eee777dbb34b0600b32dd4dec`.
- CI #1022, run `48769535957`, terminó **SUCCESS**: android-build, pruebas instrumentadas, runtime 16 KB y Room schemas.
- Pendiente: prueba física de una venta con descuento y revisión del mensaje recibido en WhatsApp en Xiaomi 15 Pro. No afirmar todavía validación visual en dispositivo.

### Revisión de consistencia de reportes — siguiente bloque

- Se revisó la implementación de exportación CSV: ventas netas, cobros, compras netas, pagos a proveedores, reembolsos, gastos, flujo neto de efectivo, saldo inicial y efectivo disponible, utilidad estimada y saldos actuales CxC/CxP. También hay exportaciones específicas de movimientos de inventario, antigüedad de CxC y detalle de transacciones.
- El cálculo de flujo físico de caja separa explícitamente efectivo de transferencias; el reporte bancario mantiene un ledger separado para transferencias. Esta separación debe mantenerse en cambios futuros.
- La revisión estática no sustituye pruebas sintéticas de conciliación de caja/banco ni pruebas físicas de PDF/CSV. Pendiente contrastar un conjunto de fixtures con: cobro en efectivo, cobro por transferencia, abono a proveedor por ambos medios, gasto, anulación, devolución a cliente y reembolso de proveedor; comprobar que cada movimiento impacte únicamente el ledger correspondiente.


### Conciliación P0 de caja/banco — contraste de cobertura existente (11-12-2026)

- Se confirmó directamente por API que la rama sigue siendo `playstore-production`, HEAD `82205cb9ddc9eb402a0af9993718d57240bb0c19`. Es un commit documental cuyo padre es el commit de código `09f06051a1ab593eee777dbb34b0600b32dd4dec`; no hay cambios de código posteriores en esta rama.
- CI #1022, run `48769535957`, corresponde al lote de recibo WhatsApp con descuento y terminó **SUCCESS**. Los cuatro jobs `android-build`, `android-instrumented-tests`, `android-16kb-runtime-tests` y `commit-room-schemas` constan como `completed/success`.
- Se inspeccionaron los DAO y la suite instrumentada actuales. Ya existe cobertura específica para:
  - `periodReportSeparatesCashNonCashAndUnclassifiedPaymentsAndExpenses`: cobros y pagos de proveedor en efectivo/transferencia, gastos de ambos medios y clasificación de importes.
  - `bankBalanceSeparatesTransferMovementsFromCash`: saldo inicial bancario, cobro y pago por transferencia, gasto, devolución al cliente, anulación de gasto y reembolso de proveedor; comprueba saldo bancario y que esas operaciones no se mezclen con el efectivo.
  - `cashSupplierAdvanceAppearsAsCashOutflowAndSupplierPaymentMovement`: abono a proveedor en efectivo, nombre del proveedor y egreso de caja.
  - `cashSaleInitialTransferIsVisibleInBankWithoutOpeningBalance`: pago inicial por transferencia visible en el libro bancario sin apertura previa.
  - `saleRefundCashImpactUsesActualRefundPaymentMethod`: reembolso de venta clasificado por el medio real de devolución.
  - `voidedCashExpenseLedgerReconcilesWithCashAvailable`: gasto anulado, saldo físico y suma del ledger.
  - `crossPeriodSaleAndSupplierRefundsReconcileCashAndOpenBalances`: cierre de período, devoluciones de venta/proveedor en efectivo, CxC/CxP y saldo de caja reconciliado.
  - `reversingOpeningBalancePaymentsReconcilesCashBankAndAccountLedgers`: reversiones de saldos iniciales y conciliación de caja, banco y cuentas.
- La revisión de SQL confirma que el ledger bancario incluye cobros y abonos de clientes, pagos y reversiones a proveedores, gastos y anulaciones, reembolsos a clientes y reembolsos de proveedores, filtrados por transferencia. El detalle de transacciones asigna impacto de efectivo solo a métodos efectivo/cash; los movimientos por transferencia no inflan caja.
- **Resultado de este bloque:** no se encontró una omisión concreta que justifique modificar DAO a ciegas. La cobertura automatizada existente es amplia y el lote de código más reciente está aprobado por CI. No se declara conciliación global cerrada: faltan una ejecución integrada adicional que cruce ambos ledgers en el mismo escenario y, sobre todo, la validación física aislada en Xiaomi 15 Pro. También siguen pendientes PDF/CSV físicos y WhatsApp con descuento/Delivery.
- No se modificó código, no se ejecutaron pruebas con datos reales, no se cambió de rama, no se tocó `main`, no se firmó ni publicó ningún paquete.


### Prueba integrada de conciliación caja + banco (11-12-2026)

- Se añadió a `GestionProDaoInstrumentedTest.kt` el caso `cashAndBankLedgersReconcileTogetherAcrossMixedMovementsAndVoids`, commit `1967cac6b134a305e3fee8895a677541faaab786`.
- Escenario totalmente sintético: apertura de caja RD$1,000.00 y banco RD$2,000.00; cobros mixtos, abonos a proveedor mixtos, un gasto en efectivo anulado, un gasto por transferencia, devoluciones a cliente y reembolsos de proveedor por ambos medios.
- Aserciones esperadas: caja termina en RD$1,040.00 (variación +RD$40.00); banco termina en RD$2,060.00 (variación +RD$60.00). Se verifica que el gasto en efectivo no aparezca en el libro bancario y que el gasto por transferencia no afecte el ledger de caja, además de las sumas por tipo de operación del informe.
- **Estado:** prueba añadida al repositorio, pero todavía no hay ejecución CI asociada visible para este commit; no afirmar que compila o pasa hasta obtener el resultado del workflow. Si falla, corregir a partir del log real.
- No se usaron datos reales ni se cambió de rama; no se generó ni firmó APK/AAB de release.


### Revisión estática adicional de exportaciones PDF/CSV (11-12-2026)

- Se verificó en `MainActivity.kt` que PDF y CSV vuelven a consultar `periodReport` y `periodProfit` para el mismo rango seleccionado antes de exportar, evitando depender de cifras antiguas que aún estuvieran en pantalla.
- PDF: incluye resumen, desglose de caja compartido con el CSV, saldos de caja si hay apertura configurada, utilidad marcada como no disponible si los costos no son fiables y detalle paginado de operaciones. El texto largo del detalle usa `wrapPdfReportText`.
- CSV: incluye resumen mensual y detalle paginado (500 registros por página), con neutralización de fórmulas en columnas de texto. Se revisaron también los exportadores auxiliares de inventario, CxC y CxP.
- La suite `ReportExportTest.kt` contiene pruebas de importes, desglose efectivo, CxC aging, inventario, paginación, comillas, caracteres y neutralización de fórmulas. No se encontró una omisión estática concreta que requiera modificar el exportador.
- **Pendiente:** abrir los archivos PDF y CSV generados en un dispositivo real, revisar legibilidad, totales y filas completas; esta revisión de código no sustituye esa prueba.
- La prueba integrada de caja/banco quedó en el workflow run `48783209043`; al documentar este punto el workflow seguía en ejecución, sin fallos reportados todavía.


### CI caja/banco: corrección de expectativa del fixture (11-12-2026)

- Run anterior `48783209043`: `android-build` y `commit-room-schemas` SUCCESS; `android-instrumented-tests` y `android-16kb-runtime-tests` FAILURE por el mismo test integrado `cashAndBankLedgersReconcileTogetherAcrossMixedMovementsAndVoids`.
- Causa confirmada en el log: el test esperaba un impacto bancario neto de RD$60.00 (6,000 centavos), pero el ledger calculó RD$30.00 (3,000 centavos). No era un fallo de compilación ni un error de ejecución SQL.
- Revisión aritmética del escenario sintético: transferencia cobrada 15,000 - pago proveedor 7,000 - gasto transferencia 3,000 - devolución a cliente 6,000 + reembolso proveedor 4,000 = **3,000 centavos**. La anulación del gasto de efectivo no pertenece al banco.
- Corregidas únicamente las expectativas del test: impacto bancario neto 3,000 y saldo final banco 203,000 (apertura 200,000 + neto 3,000). No se modificó la lógica productiva del ledger.
- Commit de corrección: `8b86a037476bc8ae61ec5dd982a22609113844dc`, rama `playstore-production`.
- CI del commit correctivo: pendiente de ejecución/resultado. No declarar aprobada la reconciliación hasta que ambos jobs instrumentados pasen.


### Segunda corrección del test integrado caja/banco (11-12-2026)

- CI `48786829024`: compilación Android y Room schemas SUCCESS; ambos jobs instrumentados fallaron en el mismo test por `expected:<6> but was:<5>`.
- Causa: el test contaba seis movimientos bancarios, pero dos de los seis cobros/pagos de la fixture eran en efectivo y no deben aparecer en el ledger bancario. La fixture contiene exactamente cinco movimientos de transferencia: cobro cliente, pago proveedor, gasto, devolución cliente y reembolso proveedor.
- Se corrigió únicamente el número esperado de filas de 6 a 5. Se conservan las aserciones de neto bancario +3,000 centavos y saldo final 203,000 centavos.
- Commit correctivo: `baeaa83faa7c3f6e04e5732108eb5ac3f2e903c9`, rama `playstore-production`.
- Nuevo CI del commit: pendiente. La lógica productiva no se modificó.


### Tercera corrección de expectativas del ledger bancario — 11-12-2026

- CI run `48788596704` terminó con `android-build` y `commit-room-schemas` en SUCCESS, pero fallaron las dos suites instrumentadas (Android 16 y Android 15 16 KB).
- Los logs mostraron dos expectativas intercambiadas: el test integrado esperaba 6 filas y recibió 5; el test `bankBalanceSeparatesTransferMovementsFromCash` esperaba 5 y recibió 6.
- Causa confirmada en el SQL de `bankMovementsBetween`: la anulación de un gasto bancario por transferencia genera una segunda fila compensatoria (`Anulación de gasto`). Por eso el escenario independiente que anula ese gasto contiene 6 filas. El escenario integrado anula un gasto en efectivo, que no debe entrar al banco, y contiene 5 filas.
- Corregidas solo las expectativas de los dos tests, sin cambiar DAO ni lógica productiva. Commit: `37cc32d0ab63a3fda4335ac2a2b3ba9a8a6ebbf6`, rama `playstore-production`.
- Nuevo CI pendiente. Mantener bloqueada la aceptación de conciliación hasta que ambos jobs instrumentados pasen.


## Auditoría adicional de reportes — 11/12/2026

- Hallazgo: el detalle paginado compartido por PDF y CSV consolidaba el pago inicial dentro de la fila de venta y ocultaba su fila de cobro independiente, pero asignaba `cashImpactCents = 0` a la venta. Por tanto, el detalle mostraba correctamente el total de la venta pero omitía el impacto en efectivo del pago inicial.
- Corrección en `GestionProDao.periodTransactionsPage`: la fila de venta ahora suma únicamente los pagos iniciales positivos cuyo método es efectivo/cash. Los abonos posteriores continúan como operaciones separadas y las transferencias no se contabilizan como efectivo.
- Prueba instrumentada añadida: `periodReportDetailIncludesInitialCashPaymentInSaleCashImpact`; verifica pago inicial en efectivo de RD$60.00 y abono posterior por transferencia de RD$10.00.
- Commits: `5e6d68e` (corrección DAO), `8cec62c` (prueba instrumentada).
- Estado CI: pendiente de ejecución tras estos commits.
- Validación física PDF/CSV en Xiaomi 15 Pro: pendiente; no declarar completada hasta abrir los archivos exportados en el dispositivo.

## QA digital — exportaciones, descuentos, delivery, CxC y deduplicación (2026-12-11)

- Alcance de esta pasada: revisión estática de ReportExport.kt, GestionProDao.kt, MainActivity.kt, ReportExportTest.kt y GestionProDaoInstrumentedTest.kt; lectura de logs de CI. No se usaron datos reales ni se hizo validación física.
- CSV: los importes se convierten desde centavos con BigDecimal.valueOf(cents, 2); cantidades de inventario conservan tres decimales; celdas de texto se entrecomillan y duplican comillas; entradas con prefijos de fórmula (=, +, -, @) se neutralizan. Se cubren saldos negativos, nulos/fechas ausentes, vencimiento/mora, referencias con comas/comillas y detalle de operaciones.
- PDF/CSV: ambos reconsultan resumen y detalle para el mismo rango antes de escribir. CSV pagina detalle de 500 filas; PDF pagina en bloques de 6 y usa ajuste de texto para contenido largo. El PDF incluye resumen y detalle; no se certifica que el archivo físico abra en el teléfono.
- Reporte detalle/caja: el pago inicial en efectivo se consolida en la fila de Venta como impacto de caja; los abonos posteriores permanecen como filas Cobro. La consulta agrupa las líneas de venta por ID para impedir que un JOIN de múltiples productos multiplique el importe. La agregación financiera usa subconsultas independientes para evitar multiplicación de importes por joins entre pagos/líneas.
- WhatsApp descuento/delivery: la plantilla actual muestra subtotal, descuento, subtotal después del descuento, delivery separado, total final, pagado y saldo. La venta calcula total = subtotal - descuento + delivery; valida descuento no superior al subtotal y delivery no negativo. No hay una prueba unitaria dedicada a la cadena completa de WhatsApp; esta pasada verificó la construcción estática y un escenario aritmético de referencia.
- Delivery/CxC: test instrumentado existente verifica persistencia del cargo, total, saldo, reporte, aging CxC, estado de cuenta, ventas mensuales, dashboard y detalle. Caso de referencia: subtotal RD$100.00, descuento RD$10.00, delivery RD$5.00 => total/CxC RD$95.00.
- Duplicados: el detalle agrupa ventas por s.id; excluye pagos iniciales positivos de la rama Cobro y los suma solo al impacto de caja de la Venta. Un abono posterior conserva fila propia. Una venta y su anulación pueden figurar como dos eventos distintos si ambos ocurrieron en el rango; no son dos ventas duplicadas.
- CI #1028 (run 48792763305, SHA 8cec62c57a7c71eb8e75eb0f83b417ba7d34bf70): android-build/unit/lint/compilación instrumentada/AAB unsigned correctos; Android 16 y Android 15 16 KB fallaron en la nueva prueba periodReportDetailIncludesInitialCashPaymentInSaleCashImpact. La aserción defectuosa comparaba el ID del pago (referencia de la fila Cobro) con el ID de la venta, por lo que esperaba una fila que el modelo de datos no genera. Se corrigió únicamente el test en commit 61aca406a37357d4ebe52301d66c319744707e67: ahora comprueba que el pago inicial no se repite como Cobro y que el abono posterior sí aparece con RD$10.00. Reejecución CI pendiente.
- CI #1027 (run 48792754022): cancelada; no se considera aprobación.
- Límites pendientes: ejecutar CI sobre la corrección; prueba unitaria dedicada de plantilla WhatsApp; reconciliación adicional de devoluciones/anulaciones y ventas de varios productos; abrir PDF/CSV en el Xiaomi 15 Pro por la noche, fuera del alcance digital solicitado.

**Estado QA digital:** CSV y lógica de exportación revisados estáticamente con cobertura unitaria existente; cálculos de descuento/delivery comprobados por fórmula y cobertura DAO; deduplicación revisada en SQL. No marcar exportación física, mensaje recibido en WhatsApp ni cierre completo de reportes como validados hasta la evidencia correspondiente.

## Cierre de brechas QA digital de reportes y factura WhatsApp — 2026-12-11

- CI #1029 (run 48795068677, commit 61aca406a37357d4ebe52301d66c319744707e67) completó SUCCESS en android-build, instrumented tests Android 16, runtime Android 15 16 KB y Room schemas. La corrección de la aserción de pago inicial quedó validada.
- Factura WhatsApp extraída a función pura saleInvoiceMessage en ReportExport.kt y conectada desde MainActivity. Valida subtotal no negativo, descuento dentro de subtotal, delivery no negativo, total exacto = subtotal - descuento + delivery, pagado dentro del total y saldo = total - pagado. Incluye nombre/cliente, referencia completa, fecha, detalle, descuento, subtotal después del descuento, delivery, total, pagado, saldo y vencimiento.
- Pruebas unitarias añadidas para venta con descuento + delivery + abono parcial, venta totalmente pagada sin descuento/delivery, referencia/fecha/detalle y rechazo de descuento/delivery/total inconsistentes.
- Exportaciones: función exclusiveReportDateRange valida rango inclusivo y devuelve intervalo DAO semiabierto [inicio, fin+1); usada por exportaciones PDF y CSV. Se rechazan rangos invertidos.
- PDF: resumen ahora envuelve etiquetas y valores largos en vez de dibujarlos encima; detalle conserva y envuelve la referencia completa, no solo los primeros 12 caracteres. Paginación de 6 registros por consulta y salto de página por altura se mantienen. Se conserva la consulta de resumen/detalle para el mismo rango.
- CSV: todas las secciones ahora emiten registros con CRLF RFC-4180; encabezados y detalle siguen escapando comillas y delimitando celdas; importes desde centavos con BigDecimal; inventario en milésimas; textos no confiables neutralizan prefijos de fórmula, manteniendo celdas numéricas negativas como números.
- Pruebas unitarias nuevas: rango inclusivo de un día y fin de mes, rechazo de rango invertido, CRLF/precisión decimal, límite de paginación 499/500 y factura WhatsApp completa.
- Pruebas instrumentadas nuevas/reforzadas: venta de dos líneas debe producir una sola fila financiera de venta con total intacto y pago inicial consolidado; venta/compra original y sus anulaciones deben mostrarse como eventos distintos, manteniendo neto financiero cero en el mismo período.
- Delivery/CxC: test existente confirma persistencia de delivery, total, saldo, aging, estado de cuenta, ventas mensuales, dashboard y detalle; confirma que delivery no aumenta utilidad bruta de productos. Escenario: 100.00 - 10.00 + 5.00 = 95.00.
- Conciliación caja/banco existente: fixture sintético integra cobros, pagos a proveedor, gastos y anulaciones, devoluciones a clientes y reembolsos de proveedores; caja RD$1,040.00 y banco RD$2,030.00 contra saldos iniciales RD$1,000.00 y RD$2,000.00, respectivamente. Transferencias quedan fuera de caja.
- Commits de implementación/cobertura en playstore-production: adf52fce5a9463ead5d2438aa3878abd6ce9984b (formatter); d0248c0bca9b0075a94b8f0a96a18b95fca63f75 (integración UI); 30f08fd6032b88fc47105326c99be43ea703ff53 (rango exportación); 90ee1e67bc810185a3fc199ac302383003d7f8cc (PDF); ca1876191a54e73f7162613b6698c52b4016a689 y 6b48f186a66126727c6876ebc9d4dfb2cee02860 (CSV CRLF); 27c2e36a7b252db7aa5f4f82f92a303d57300afb y 9ed3a6e8e947171bd49041f8ed33fb87e0550ce0 (pruebas unitarias); 1a78e93eae31164d6a54c769e33a2136dc3defde y fd1232e3a5fcab07052e1e24aaf39811f57df14a (pruebas DAO); 8e8c4a989a6b8725a7726fd5ed0d6045b5ebe2d7 y c361fa30ef8d48b914e5d34d19504d99b9b96cfb (referencia completa).
- CI #1041 (run 48797532331) quedó cancelada por la llegada de commits sucesivos; no cuenta como aprobación. CI #1042 (run 48797570909, SHA 9ed3a6e8e947171bd49041f8ed33fb87e0550ce0) quedó sustituida por los commits posteriores. Esperar CI del último commit c361fa30ef8d48b914e5d34d19504d99b9b96cfb para declarar estas nuevas modificaciones verificadas.
- Verificación física posterior (no bloqueante y fuera de esta autorización): abrir PDF/CSV en el Xiaomi 15 Pro y revisar el contenido/renderizado físico; comprobar que WhatsApp abre y permite enviar el texto generado. Ninguna corrección digital depende de estas comprobaciones.

**Estado:** correcciones de código y pruebas digitales aplicadas en playstore-production. No se cambió applicationId, firma, versionado ni datos reales; no se publicó ni se generó release firmado.

## Correcciones CI #1044 — 2026-12-11

- Diagnóstico confirmado en run 48797957581: compilación de producción correcta, pero ReportExportTest.kt no compilaba por comillas escapadas de forma incorrecta y por comparar los dos caracteres literales `\\r\\n` en vez de CRLF real.
- Se corrigieron las cuatro aserciones CSV para validar `\r\n` real y el campo entrecomillado RFC-4180 `"2026-12"`.
- La prueba instrumentada periodReportDetailIncludesInitialCashPaymentInSaleCashImpact insertaba SaleLineEntity con productId=`product-1` sin crear el producto padre. Se agregó el fixture mediante createProductWithOpeningStock antes de insertar las líneas. No se desactivaron claves foráneas ni validaciones Room; se conserva la comprobación de una sola fila de venta, total, detalle de ambas líneas, impacto de caja y abonos.
- Cambios aplicados exclusivamente en `playstore-production`; no se tocaron datos reales, esquema/migraciones, firma, versionado, main ni publicación.
- Commits de corrección: `5b3185916b525b2ad996b5cdaf25ad1ca81b678b` (aserciones CSV) y `66c32d88c6afcd37b66130374c4470c74e4a454e` (fixture FK). El CI posterior debe determinar la aceptación; hasta entonces, commit no aprobado.


## Resultado de correcciones CI #1044 — 2026-12-11

- CI #1046, run `48801222608`, asociada al commit de código `66c32d88c6afcd37b66130374c4470c74e4a454e`: **SUCCESS**.
- Jobs completados correctamente: `android-build` (incluye unit tests, compilación instrumentada, Room schema, Lint, APK Debug, verificaciones 16 KB, AAB unsigned y auditoría de manifest); `android-instrumented-tests` (emulador Android 16); `android-16kb-runtime-tests` (emulador Android 15 con páginas de 16 KB); `commit-room-schemas`.
- Las dos correcciones quedan verificadas: aserciones CSV con comillas/CRLF reales y fixture de producto padre para respetar la FK de `SaleLineEntity`. No se desactivó ninguna validación.
- La aprobación aplica al commit probado y a los jobs enumerados; no equivale a cierre global de reportes ni a validación física de PDF/CSV en Xiaomi 15 Pro.
- Los cambios siguen en `playstore-production`; no se modificó `main`, no se tocaron datos reales, no se firmó ni publicó release.
- Siguiente bloque de auditoría: continuar P0-02 (atomicidad y rollback de operaciones compuestas) con inspección de DAO y pruebas de fallo inducido antes de modificar lógica.

**Estado:** lote de correcciones CI #1044 **CORREGIDO + CI APROBADA**. CI #1046 run `48801222608`, commit `66c32d88c6afcd37b66130374c4470c74e4a454e`.


## Auditoría P0-02 — atomicidad y rollback DAO (11-12-2026)

- Tras CI #1046 aprobada, se inspeccionó el DAO actual `android/app/src/main/java/com/gestiopro/app/data/local/GestionProDao.kt` y la suite `GestionProDaoInstrumentedTest.kt`, sin editar lógica productiva.
- Las operaciones compuestas principales están anotadas con `@Transaction`: `createSaleWithLines`, `createPurchaseWithLines`, `createSaleReturn`, `createPurchaseReturn`, `registerPayment` y `registerSupplierPayment`. La compra con pago inicial además encapsula inventario/documento/pago en la transacción.
- Se verificó cobertura instrumentada de fallo inducido/validación tardía:
  - `failedMultiProductSaleRollsBackEveryEarlierStockMutation`: el segundo producto sin stock no deja venta, líneas ni movimiento, y restaura el stock del primero.
  - `failedMultiProductPurchaseRollsBackEarlierStockAndCostChanges`: producto archivado en segunda línea no deja compra/detalle/movimiento ni modifica stock/costo del primero.
  - `failedInitialPaymentRollsBackSaleAndInventory`: fecha inválida del pago inicial revierte venta, detalle, pago e inventario.
  - `invalidSecondLineInSaleReturnLeavesAllProductsAndLedgerUnchanged`: línea inválida revierte la devolución completa y sus movimientos.
  - `supplierReturnStockFailureRollsBackEarlierProductAndLedgerChanges`: falta de stock en segundo producto revierte los cambios previos de la devolución al proveedor.
  - `partialPurchaseWithInitialPaymentIsAtomicAndRetryDoesNotDuplicateRows` y `partialSaleWithInitialPaymentIsAtomicAndRetryDoesNotDuplicateRows`: cubren fallos posteriores a escrituras, reintento y ausencia de duplicados.
  - Producción tiene además una prueba con trigger SQLite que fuerza fallo después de consumir ingredientes y comprueba restauración de ingredientes, stock terminado, costo y lote.
- Resultado de esta inspección: existe cobertura sustancial de rollback DAO y no se encontró un defecto concreto que justifique alterar transacciones a ciegas. Se evita modificar lógica que ya está protegida por regresiones.
- P0-02 permanece **PARCIAL**: esta lectura confirma atomicidad en DAO para los casos listados, pero aún falta auditar que cada formulario/UI traduzca correctamente errores de persistencia, no muestre éxito prematuro y preserve el estado para reintentar; también falta cobertura de fallo inducido en los caminos de cancelación/reversión financiera menos frecuentes.
- Próxima acción: rastrear los puntos de guardado en `MainActivity.kt` y confirmar que el feedback de éxito ocurre únicamente después de completar el DAO; añadir regresión solo si se demuestra una brecha.
- Sin cambios de código en este bloque; rama `playstore-production`, sin datos reales, sin cambio de rama, sin tocar `main` ni publicar.



### P0-02 — primer rastreo de confirmaciones UI (11-12-2026)

- Se rastrearon los callbacks de guardado en `MainActivity.kt` para venta con pago inicial, compra con pago inicial, devolución de venta, devolución a proveedor y producción.
- En los cinco flujos revisados, el mensaje de éxito y el incremento de `refresh` aparecen después de que termina la llamada suspendida al DAO en `Dispatchers.IO`; no se detectó un éxito anticipado antes de persistir.
- Venta: `createSaleWithInitialPayment(...)` precede a “Venta registrada; inventario descontado”.
- Compra: `createPurchaseWithInitialPayment(...)` precede a “Compra registrada; inventario incrementado”.
- Devoluciones: `createSaleReturn(...)` / `createPurchaseReturn(...)` preceden a sus respectivos mensajes de confirmación.
- Producción: `registerProductionBatch(...)` termina antes de asignar “Producción registrada”.
- Límite: este rastreo confirma el orden de éxito, pero no demuestra por sí solo cómo cada editor conserva los campos, muestra el error y mantiene el mismo identificador de operación al reintentar. Esos callbacks y el manejo común de excepciones quedan como siguiente tramo de P0-02.
- No se modificó código; no se justificaba un cambio productivo sin defecto demostrado.



## P0-02 — propagación correcta de cancelación en devoluciones y reversiones (11-12-2026)

- En la revisión de callbacks suspendidos se encontró que los editores de devolución de venta, devolución a proveedor y reversión de estado de cuenta capturaban `Exception` de forma general, incluyendo `CancellationException`. Esto podía convertir la cancelación normal de una coroutine (por ejemplo, al abandonar el componente) en un error de negocio en UI.
- Corrección mínima en `MainActivity.kt`: los tres callbacks ahora capturan y relanzan primero `CancellationException`; las excepciones de persistencia siguen mostrándose al usuario, el estado de los borradores/motivo solo se limpia tras éxito y `busy/reversing` se libera en `finally`.
- No se cambiaron reglas de negocio, validaciones, consultas DAO, esquema Room, migraciones, datos reales, applicationId, firma ni versionado.
- Commit de código: `7aebdeff9a3293a35f6f6456b439807fbaa5b3f5`, rama `playstore-production`.
- CI #1047, run `48808018301`: en ejecución al registrar esta nota; android-build y ambas suites instrumentadas todavía no han concluido. No considerar el cambio aprobado hasta revisar todos los jobs.
- La auditoría P0-02 sigue abierta: se continuará rastreando los demás callbacks de escritura suspendida para identificar capturas equivalentes y comprobar idempotencia/estado ante cancelación. No declarar cierre de P0-02 ni APK estable por este cambio aislado.


## Hallazgo P0 — migración Room 26→27 ausente en el arranque normal (11-12-2026)

- La inspección de `GestionProDatabase.getInstance()` detectó que la migración `MIGRATION_26_27` (cargo delivery) estaba registrada en `migrateBackupFile()`, pero omitida en el builder de la base de datos normal cifrada. Una instalación existente con esquema v26 podía fallar al abrir tras actualizar a la versión de esquema 27 por ausencia de ruta de migración. Es un bloqueo P0 de actualización y no se debe instalar una release sobre datos reales hasta validar la corrección.
- Corrección: se registró 26→27 en el arranque normal. Después se eliminó el riesgo de divergencia: `registeredMigrations()` proporciona la misma cadena secuencial 1→27 tanto al arranque normal como a la importación de respaldos.
- Regresión añadida: `productionAndBackupImportShareACompleteSequentialRoomMigrationChain`, que exige los 26 enlaces consecutivos de la cadena Room.
- Se mantiene la migración 26→27 no destructiva: añade `deliveryCents` con default 0 y conserva total/saldo históricos. No se usa fallback destructivo ni se borran datos.
- Commits: `b8a5f87f9c553fe2c33a52b0ad991c746c664607` (registro de migración); `fa795d73cc4f738a56608f82e1f0b3d1e49be43a` (cadena compartida); `244b36e7ae487d20eb3cb69dbcd82f950863df2b` (regresión).
- CI #1047, run `48808018301`, fue cancelada por commits correctivos posteriores; no cuenta como aprobación. CI #1050, run `48808470162`, está pendiente/en ejecución para el commit de regresión. No declarar aprobado hasta que build, unit tests, Room schema y ambos grupos instrumentados terminen SUCCESS.
- Este hallazgo demuestra por qué la APK sigue bloqueada. Próximo paso: validar CI #1050 y continuar auditoría completa de rutas de actualización/restauración con fixtures sintéticos, incluidas migraciones desde versiones anteriores.



## Validación CI #1050 — cadena Room y compilación de release (11-12-2026)

- Resultado final: **SUCCESS global** para el commit `244b36e7ae487d20eb3cb69dbcd82f950863df2b`, rama `playstore-production`, run `48808470162`.
- Jobs aprobados: `android-build`, `android-instrumented-tests`, `android-16kb-runtime-tests` y `commit-room-schemas`.
- El job de compilación ejecutó correctamente pruebas unitarias, compilación instrumentada, verificación de esquema Room, Android Lint, ensamblado APK Debug, verificación de ZIP/ELF de 16 KB, construcción del AAB unsigned y validación Bundletool/alineación 16 KB.
- Las suites instrumentadas de Android 16 y Android 15 con páginas de 16 KB finalizaron SUCCESS. La cadena compartida de migraciones 1→27 quedó incluida en el commit validado.
- Artefactos de este run: `gestiopro-android-debug` (24,011,267 bytes), `primordiasyn-unsigned-release-aab` (16,986,263 bytes), reportes unitarios, snapshots Room y diagnósticos de ambos emuladores. Los artefactos son evidencia de CI, no una APK firmada ni autorización para uso con datos reales.
- Esta aprobación cierra la validación automatizada de este lote; **no cierra la auditoría completa ni autoriza declarar la APK estable**. Siguen pendientes la revisión completa de operaciones de escritura/idempotencia, la cobertura de migraciones históricas reales con fixtures Room, la auditoría de dependencias y seguridad, y las pruebas físicas de exportaciones y flujos de negocio.
- La revisión de `DatabaseTransfer.restore()` confirma que el respaldo se descifra y extrae en archivos temporales, se migra/valida antes de reemplazar la base activa, se crea rollback de DB/fotos/perfil y se usa marcador durable de commit para recuperación. La prueba instrumentada `RestoreRecoveryInstrumentedTest` cubre interrupciones antes/después de instalar la base, restauración comprometida, PIN incorrecto, payload SQLite inválido y limpieza de temporales. No se modificó esta ruta porque en esta inspección no se demostró un defecto nuevo.
- Próximo tramo: terminar rastreo de callbacks suspendidos y claves de idempotencia; ampliar pruebas de migración Room con bases históricas sintéticas y comprobar que ninguna ruta de restore instala payloads no autenticados o incompletos.


## Siguiente hallazgo P0-02 — cancelación en callbacks de escritura restantes (11-12-2026)

- Con CI #1050 aprobado, se amplió el rastreo de `MainActivity.kt` a callbacks `launch` que ejecutan escrituras suspendidas.
- Se localizaron capturas genéricas `catch (Exception)` todavía presentes en operaciones de escritura, entre ellas archivar/reactivar clientes, productos y proveedores; anular ventas/compras y gastos; guardar/editar clientes, productos y proveedores; registrar ajustes de inventario, pagos/abonos, saldos iniciales y gastos.
- En estos puntos una `CancellationException` podría convertirse en error visible y, según el callback, limpiar el diálogo/estado de edición aunque la coroutine se haya cancelado. No se afirma que la transacción DAO quede parcialmente aplicada: eso depende de su límite transaccional y se revisará por separado.
- No se aplicó una sustitución masiva automática: el archivo contiene también capturas síncronas y de lectura, por lo que cada callback debe corregirse con contexto para no alterar manejo legítimo de errores ni el comportamiento de reintento.
- La corrección previa de devoluciones y reversión de estado de cuenta sigue intacta. Próximo paso inmediato: corregir por grupos los callbacks de escritura suspendida, preservar formularios/diálogos ante cancelación y añadir regresiones donde el estado del editor sea comprobable; después ejecutar CI completo.
- Estado: **ABIERTO; no aprobar APK**.


### P0-02 — propagación de cancelación en MainActivity
- Commit de corrección: `0e2406a6d131f241a48715c1c8f0fb6d5210f8db`.
- Se añadió un bloque previo `catch (CancellationException) { throw ... }` antes de los manejadores genéricos `Exception` en los callbacks de MainActivity (70 capturas genéricas revisadas/actualizadas), evitando convertir cancelaciones de corrutinas en errores visibles y evitando continuar flujos de reintento tras cancelación.
- Los formularios mantienen sus valores porque la limpieza continúa únicamente después de que `save(...) ` retorna correctamente; al cancelarse, la excepción se propaga y el bloque `finally` libera el estado ocupado cuando el composable sigue activo.
- Estado: corrección enviada; pendiente ejecutar y revisar CI completo y tests de regresión. No aprobar APK hasta CI verde y auditoría de los demás archivos/callbacks.


### CI #1051 — corrección de cancelación MainActivity
- Run: `48811367194`, commit probado: `0e2406a6d131f241a48715c1c8f0fb6d5210f8db`.
- `android-build`: SUCCESS (unit tests, compilación, lint, APK debug, AAB unsigned, manifiesto y validaciones 16 KB).
- `android-instrumented-tests` Android 16: SUCCESS.
- `commit-room-schemas`: SUCCESS.
- `android-16kb-runtime-tests` Android 15: FAILURE en el paso de ejecución instrumentada. Los diagnósticos quedaron como artifact `gestiopro-android16-instrumentation-diagnostics`; la causa concreta aún debe inspeccionarse antes de atribuirla a código o infraestructura.
- Resultado global: FAILURE. No considerar CI aprobado ni APK estable. La compilación exitosa sí confirma que los cambios de MainActivity compilan y que los unit tests pasaron.


### P0-02 — editor de producción
- Commit: `63b43d8cc7e428f500c183c1c4c5dcf585ce3c23`.
- El registro de lote ejecuta una escritura suspendida mediante `onSave`; ahora repropaga `CancellationException` en vez de mostrarla como error funcional. El borrador y sus ingredientes solo se limpian después del guardado exitoso.
- El otro `catch(Exception)` del archivo pertenece a validación síncrona de entrada y no requiere tratamiento de cancelación.
- Pendiente: CI completa y continuar revisión de otros puntos suspendidos.


## Actualización de evidencia CI — 2026-12-11 (lote 1051–1052)

- **CI #1052 — APROBADO global**, run `48812952930`, commit de código `63b43d8cc7e428f500c183c1c4c5dcf585ce3c23`. Los cuatro jobs terminaron en SUCCESS: build/lint/artefactos, instrumentadas Android 16, instrumentadas Android 15 con páginas de 16 KB y commit de esquemas Room. En Android 15 se completaron 167 pruebas instrumentadas con 0 fallidas, 0 omitidas; incluye restauración, DAOs, fotos y recuperación de estado de formularios. El AAB generado sigue siendo unsigned y el APK es Debug; no están autorizados para uso real ni publicación.
- **CI #1051 — fallo confirmado, causa no atribuida a la app**, run `48811367194`, commit `0e2406a6d131f241a48715c1c8f0fb6d5210f8db`. El job Android 15 reportó fallo en `encryptedDatabaseBackupRejectsWrongPasswordAndRestoresVerifiedData` y después `INSTRUMENTATION_ABORTED: System has crashed`, con solo 13 de 167 pruebas recibidas. El logcat muestra ANR de `com.google.android.gms.persistent`; esto es evidencia de inestabilidad del emulador/servicios del sistema, pero no demuestra por sí sola la causa raíz. La misma suite completa pasó en #1052; mantener la repetición como evidencia de recuperación, no borrar el registro del fallo anterior.
- La corrección de propagación de cancelación en el guardado de lotes de producción está en `63b43d8`; CI #1052 la compiló y ejecutó satisfactoriamente. La cobertura específica de cancelación de ese callback aún debe revisarse/fortalecerse si existe un helper testeable.
- Próximo foco: revisión contextual de los 70 manejadores de cancelación añadidos en `MainActivity.kt` (evitar cambios masivos adicionales), comprobar que solo interceptan rutas suspendidas y que todas las mutaciones conservan el borrador/estado ante cancelación. Continuar después con auditoría de dependencias transitivas, privacidad/Data Safety y pruebas físicas pendientes en Xiaomi 15 Pro.


## Auditoría adicional — cancelaciones y dependencias (2026-12-11)

### Propagación de cancelaciones en MainActivity
- Revisión contextual del archivo actual (5,263 líneas; 70 inserciones previas de rethrow de `CancellationException`). Las rutas de lectura con `LaunchedEffect`, exportaciones suspendidas y mutaciones que usan `withContext(Dispatchers.IO)` ahora distinguen cancelación de error ordinario; el callback de guardado de lotes en `ProductionModuleEditor` conserva el borrador y solo lo limpia después del éxito.
- La inserción masiva dejó también rethrows redundantes en bloques que ya tenían un `catch (CancellationException)`, y en algunos manejadores síncronos de UI/ActivityResultLauncher donde la cancelación de coroutine no aplica. No se ha demostrado que causen un fallo funcional ni se deben eliminar a ciegas; quedan como limpieza puntual pendiente. No afirmar que los 70 casos están individualmente validados.
- Los formularios de venta/compra, devoluciones y reversión de movimientos ya tenían protección explícita de cancelación y conservan el borrador ante fallo/cancelación; en algunos bloques quedaron dos manejadores equivalentes tras la inserción. CI #1052 confirmó compilación y ejecución de la suite, pero no constituye una prueba específica de cancelación para cada callback.

### Inventario de dependencias y riesgo de actualización
- Dependencias directas declaradas: AGP 8.11.1, Kotlin/Compose compiler plugin 2.0.21, KSP 2.0.21-1.0.28; Compose BOM 2026.01.00; Activity Compose 1.10.0; Core KTX 1.15.0; Biometric 1.1.0; Lifecycle Runtime KTX 2.8.7; Room 2.6.1; SQLCipher Android 4.16.0; AndroidX SQLite 2.4.0; JUnit 4.13.2 y AndroidX test 1.6.1/1.2.1/1.6.2.
- No se encontró en el workflow actual un escaneo de CVE/SCA ni una evidencia archivada de SBOM/dependency report. Por tanto, el estado de vulnerabilidades transitivas permanece **no verificado**; la ausencia de alertas visibles no se puede interpretar como ausencia de CVE.
- Las versiones AndroidX directas (Activity, Core, Lifecycle, Room y SQLite) están por detrás de versiones estables publicadas por Android Developers en 2026. No actualizar indiscriminadamente: Room/SQLite están ligados a SQLCipher, persistencia y migraciones; Compose reciente eleva requisitos de compileSdk/AGP. Android Developers indica que Compose 1.12.0 requiere compileSdk 37 y AGP 9; el proyecto está en compileSdk 36/AGP 8.11.1. Plan: generar primero inventario resuelto de `releaseRuntimeClasspath`, revisar advisories por componente transitivo, y actualizar por grupos con CI completa y pruebas de migración/backup antes de adoptar una nueva versión en producción.
- No se modificaron dependencias en esta etapa para evitar introducir incompatibilidad no validada en el almacenamiento cifrado ni alterar datos existentes.

### Estado de salida
- CI #1052 sigue siendo la última suite completa aprobada sobre código funcional; el commit posterior de documentación no altera el código Android.
- APK Debug y AAB sin firma no son aptos para el uso real solicitado. La firma exclusiva PrimordiaSyn y la validación de instalación limpia/backup/restore se mantienen bloqueadas hasta cerrar auditoría y pruebas físicas.


## Continuación QA de reportes y auditoría de dependencias — 2026-12-11

### Corrección de la prueba de detalle de cobros
- La prueba `periodReportDetailIncludesInitialCashPaymentInSaleCashImpact` falló inicialmente en CI #1028 (run `48792763305`): la aserción intentaba identificar una fila de cobro posterior usando una referencia que no correspondía al ID de pago. El fallo era del fixture/aserción, no evidencia de que el DAO hubiera perdido el abono.
- Se corrigió el test en el commit `61aca406a37357d4ebe52301d66c319744707e67`: comprueba que el pago inicial efectivo se consolida en la fila de venta y que el abono posterior aparece como fila independiente con su descripción e importe. La prueba mantiene la creación del producto padre y las claves foráneas activas.
- La rama actual contiene el test corregido. CI #1053, run `48817875318`, SHA `0b8d6a1f25635dc42764e2571327b1fc5d8aa12a`, terminó SUCCESS en los cuatro jobs: build/unit/lint/AAB unsigned, instrumentadas Android 16, runtime Android 15 16 KB y snapshots Room. La ejecución incluye el test corregido; la anterior #1028 queda registrada como fallo histórico, no se borra.
- CI #1027 (run `48792754022`) fue cancelada y no cuenta como aprobación.

### Inventario resuelto de dependencias release
- CI #1053 generó y archivó el artefacto `primordiasyn-release-dependency-inventory`, con el árbol Gradle de `releaseRuntimeClasspath` (56 KB de texto). Se confirmó que el inventario incluye el grafo transitivo resuelto y permite distinguir versiones solicitadas de versiones finalmente seleccionadas.
- Entre las versiones seleccionadas en el runtime aparecen Compose 1.10.1, Activity 1.10.0, Core 1.16.0, Lifecycle 2.9.4, Kotlin 2.0.21 y coroutines 1.9.0. El bloque de persistencia sigue en Room 2.6.1 + AndroidX SQLite 2.4.0 + SQLCipher Android 4.16.0.
- Hallazgo de compatibilidad: no actualizar Room/SQLite/SQLCipher por separado. El issue público `sqlcipher/sqlcipher-android#81` documenta un choque de API al combinar Room 2.8.4 con SQLCipher que no implementaba `beginTransactionReadOnly()`. No demuestra un fallo en la combinación actual, pero justifica mantener Room 2.6.1 hasta probar una matriz compatible completa, incluyendo cifrado, migraciones y restauración.
- El inventario Gradle no es un SBOM firmado ni un análisis SCA/CVE. No se ejecutó todavía un escáner de vulnerabilidades; por tanto, el estado CVE de las dependencias transitivas sigue **no verificado**. No afirmar que el proyecto está libre de vulnerabilidades.
- No se actualizaron dependencias ni se alteró el almacenamiento cifrado en este bloque.

### Estado de salida actualizado
- La regresión de detalle de reportes está cubierta por el test corregido y la suite completa verde de CI #1053. La revisión estática de PDF/CSV y cálculos sigue completada en el alcance documentado; queda pendiente abrir los archivos exportados en el Xiaomi 15 Pro.
- La APK sigue **NO APROBADA para uso real**: el AAB de CI es unsigned y el APK generado es Debug. No se generó release firmada, no se tocaron datos reales y no se publicó nada.
- Siguiente foco técnico: ejecutar SCA/CVE sobre el grafo runtime archivado y revisar el acoplamiento Room/SQLite/SQLCipher antes de cualquier actualización; después continuar la matriz de migraciones históricas sintéticas y las pruebas físicas de exportación.


### Revisión focalizada de alerta Kotlin Standard Library
- La consulta pública de Snyk para `org.jetbrains.kotlin:kotlin-stdlib:2.0.21` muestra una alerta de baja severidad por exposición de información cuando una aplicación usa `kotlin.io.createTempDir` o `createTempFile` para guardar información sensible; el advisory indica como versión corregida Kotlin 2.1.0 o superior.
- Se inspeccionaron los 18 archivos Kotlin de producción del módulo Android en el commit de código `0b8d6a1f25635dc42764e2571327b1fc5d8aa12a`, incluidos `BackupEncryption.kt`, `DatabaseEncryption.kt`, `DatabaseTransfer.kt`, `ReportExport.kt` y `MainActivity.kt`. No se encontró uso de `createTempDir`, `createTempFile`, `Files.createTemp*` ni `File.createTemp*` en esos archivos.
- Clasificación actual: **alerta de dependencia aplicable por versión, pero sin ruta de uso vulnerable encontrada en el código de producción inspeccionado**. No se afirma que el grafo completo esté libre de vulnerabilidades: faltan SCA automatizado y análisis de uso dentro de dependencias de terceros.
- Referencia del advisory: https://security.snyk.io/package/maven/org.jetbrains.kotlin%3Akotlin-stdlib/2.0.21
- No se cambió Kotlin en este bloque. La actualización debe coordinar Kotlin Gradle Plugin, KSP y Compose Compiler, y pasar CI completa antes de adoptarse; no actualizar solo la biblioteca runtime.



### Compatibilidad exacta SQLCipher / Room / AndroidX SQLite
- Se inspeccionó `android/app/build.gradle.kts`: SQLCipher se declara como `net.zetetic:sqlcipher-android:4.16.0@aar` y AndroidX SQLite se fija explícitamente en `2.4.0`, junto con Room `2.6.1`. El sufijo `@aar` hace que no se incorporen automáticamente las dependencias transitivas declaradas en el POM; por eso el grafo runtime muestra la combinación SQLite 2.4.0.
- El POM publicado en Maven Central para SQLCipher 4.16.0 declara SQLite 2.6.2 como dependencia runtime. Esto no prueba por sí solo incompatibilidad con la combinación fijada en el proyecto: la combinación actual sí pasó las suites instrumentadas de CI #1053. Sin embargo, la diferencia POM/AAR y el pin explícito deben mantenerse visibles en cualquier actualización.
- SQLCipher 4.16.0 incorpora la corrección de seguridad publicada en 4.15.0 para el bypass del modo defensivo en `sqlcipher_export` y actualiza su base SQLite a 3.53.1. No se encontró evidencia de que la app use directamente `sqlcipher_export`; la actualización de 4.16 ya contiene la corrección del proveedor.
- Referencias: https://www.zetetic.net/blog/2026/05/12/sqlcipher-4.16.0-release/ y https://www.zetetic.net/blog/page3/
- Decisión: conservar por ahora el conjunto que pasó CI (#1053); cualquier cambio de SQLCipher, Room o SQLite debe hacerse coordinadamente, validando apertura cifrada, backup/restore, cadena de migraciones 1→27, WAL y pruebas en Android 15/16 antes de aprobarlo.



## Publicación del grafo Gradle a GitHub Security — 2026-12-11

- Se agregó a `.github/workflows/android.yml` el job independiente `release-dependency-submission`, limitado a la rama `playstore-production` y a eventos distintos de pull request.
- El job usa JDK 17, Gradle 8.13 y `gradle/actions/dependency-submission@v6.4.1`; genera, envía y archiva el grafo de dependencias Gradle resueltas del proyecto Android. La versión v6.4.1 incorpora una corrección de seguridad de la propia acción de Dependency Submission.
- El permiso `contents: write` está limitado a ese job. Los jobs de build, instrumentación, pruebas y lint conservan el permiso global `contents: read`; no se amplió el token de compilación.
- Referencias de diseño: documentación oficial de Gradle sobre Dependency Submission y GitHub Dependency Graph; documentación de GitHub sobre Dependabot y Dependency Review.
- Commit de workflow: `dc8c13371df07b4f58c8006fe17d7d7b7921e186`.
- **Ejecución pendiente:** el cambio se escribió mediante GitHub App/API, por lo que no apareció una nueva ejecución push automática en la consulta de Actions. El workflow ya admite `workflow_dispatch`; debe ejecutarse manualmente desde Actions sobre `playstore-production` para confirmar que la generación y el envío del grafo funcionan con la configuración de seguridad del repositorio. No afirmar que Dependabot ya está recibiendo el grafo ni que el análisis CVE terminó.
- Si la ejecución falla por permisos o porque Dependency Graph/Dependabot Alerts están deshabilitados, registrar el error exacto y resolver la configuración del repositorio; no elevar permisos de otros jobs ni relajar el control de CI.


### Auditoría de cobertura de migraciones Room 1→27
- Revisión estática de `GestionProDatabase.kt` y `GestionProDaoInstrumentedTest.kt`: hay 26 migraciones secuenciales registradas (1→2 hasta 26→27) y la misma lista se usa al abrir la base normal y al importar respaldos.
- La prueba `productionAndBackupImportShareACompleteSequentialRoomMigrationChain` verifica que las 26 transiciones estén registradas, pero no ejecuta SQL sobre una base histórica v1.
- La prueba integrada `versionEightBackupMigratesAndRebuildsHistoricalNetSalesAndRefunds` construye una base desde el esquema actual, reconstruye manualmente varias tablas al formato v8 y la migra hasta v27. Es una buena prueba de regresión de v8→27, pero no sustituye un fixture auténtico exportado de cada versión histórica.
- Las migraciones individuales 12→13 y 13→27 tienen cobertura instrumentada específica en diferentes casos. Las transiciones 1→8 no tienen actualmente una prueba de datos que ejercite el SQL de todas ellas desde un fixture v1 independiente.
- `MIGRATION_26_27` también tiene prueba directa: elimina la columna delivery del fixture, migra, repite la migración y verifica que el cargo nuevo queda en cero y no altera total/saldo históricos. En la prueba integrada v8→27, el fixture parte de la versión actual y esa columna puede seguir presente; por ello la prueba directa 26→27 es la evidencia específica de creación de la columna.
- **Brecha QA abierta:** recuperar/definir un esquema v1 verificable (sin inventar columnas ni constraints), construir fixture sintético independiente y ejecutar el camino 1→27 con preservación de registros y claves foráneas. Hasta entonces no declarar validada toda migración histórica desde la versión 1. No usar datos reales para construir el fixture.
- No se cambió SQL de migraciones en esta revisión; no se justifica alterar migraciones ya usadas en producción sin un fixture histórico verificable.

### CI #1054 — incorporación del job de seguridad
- Run `48820882624`, commit de workflow `dc8c13371df07b4f58c8006fe17d7d7b7921e186`. Al documentar esta revisión, los cuatro jobs Android y el nuevo job `Publish resolved Gradle dependency graph` seguían `in_progress`; no atribuirles éxito ni fallo hasta que concluyan.
- El job nuevo tiene `contents: write` aislado; los demás jobs mantienen `contents: read`. La revisión de pasos confirma que checkout y configuración de JDK terminaron correctamente y que la acción de envío del grafo estaba ejecutándose.


## Continuación de auditoría — Dependency Graph y migraciones históricas (2026-12-11)

### Dependency submission / CI #1054
- Se recuperó el log completo del job `Publish resolved Gradle dependency graph` (job `150109072119`, run `48820882624`, commit del workflow `dc8c13371df07b4f58c8006fe17d7d7b7921e186`).
- Gradle 8.13 resolvió el proyecto y generó `dependency-graph-reports/gestinpro_android-release-dependency-submission.json`; la generación del grafo terminó con `BUILD SUCCESSFUL` y el artefacto se subió correctamente (artifact ID `16541936141`).
- La publicación a GitHub falló explícitamente porque **Dependency Graph está desactivado para el repositorio**. No es un error de resolución Gradle ni evidencia de permisos insuficientes del workflow. GitHub rechazó la API de submission por la configuración del repositorio.
- No se marcará el job como exitoso con `continue-on-error`, ni se afirmará que Dependabot recibió el grafo. Acción requerida en GitHub: activar Settings → Advanced Security → Dependency graph (si la cuenta/plan y permisos del repositorio lo permiten), luego repetir el workflow y verificar recepción.
- La advertencia de retención indica que el repositorio limita artifacts a 1 día; el workflow pidió 30 días. No afecta la resolución ni la generación del grafo, pero debe ajustarse al límite real si se quiere conservar el inventario como artefacto.

### Esquemas y cobertura de migraciones Room
- La rama `playstore-production` conserva actualmente únicamente snapshots Room `26.json` y `27.json` en `android/app/schemas/com.gestiopro.app.data.local.GestionProDatabase/`; no hay snapshots versionados 1–25 en esa carpeta.
- `GestionProDatabase.kt` registra las 26 transiciones secuenciales 1→2 … 26→27. La prueba `productionAndBackupImportShareACompleteSequentialRoomMigrationChain` comprueba el registro, pero no ejecuta la cadena completa sobre un esquema v1 histórico.
- La migración 1→2 crea tablas nuevas como suppliers/purchases/purchase_lines/supplier_payments/stock_movements/sales_returns, pero presupone tablas preexistentes como products y sales. Las migraciones 3→12 añaden columnas a tablas históricas; por ello, un fixture inventado sin fuente original podría validar un esquema incorrecto.
- Las pruebas existentes reconstruyen subconjuntos de esquemas antiguos sobre una DB actual para probar migraciones específicas; esto no equivale a una base v1 original autenticada.
- No se fabricó un fixture v1 ni se modificaron migraciones. Para cerrar la brecha se necesita recuperar una DB v1/v2 real de pruebas o el DDL exacto del release histórico correspondiente. Hasta entonces, la migración integral 1→27 permanece **pendiente por falta de fuente histórica verificable**.

### Estado de rama y siguientes pasos
- Se mantiene la rama `playstore-production`; no se tocó `main`, no se firmó ni publicó ningún artefacto.
- Próximo lote: recuperar una fuente histórica v1 verificable (respaldo sintético antiguo o DDL versionado en commits/releases) y preparar test aislado de migración completa; en paralelo, solicitar activación del Dependency Graph en Settings del repositorio. No convertir ninguna de estas dos limitaciones en una aprobación ficticia.

### Continuación — retención de artefactos y transacciones de inventario/cobros (2026-12-11)

- Se ajustó `.github/workflows/android.yml` para que los artefactos de inventario de dependencias y el artefacto generado por Dependency Submission soliciten **1 día** de retención, coincidiendo con el límite observado en la configuración del repositorio. No se modificaron permisos globales ni se ocultó el fallo de publicación del grafo.
- Commit de workflow: `2e9d7308f129d9b6ec86130166810596a587e0a7`. CI disparada por este cambio debe confirmar que el YAML y todos los jobs siguen correctos; todavía no atribuir resultado.
- Revisión estática adicional de `GestionProDao.kt`:
  - `createSaleWithLines` valida periodo, importes, cliente activo, snapshot de costo, cantidades agregadas por producto y stock disponible; descuenta stock y persiste venta/líneas/movimientos dentro de una transacción Room.
  - `createPurchaseWithLines` valida el detalle y subtotal, agrupa cantidades, calcula costo promedio con `BigInteger`, y actualiza stock/costo y ledger dentro de una transacción. Conserva explícitamente la semántica de costo desconocido cuando el costo previo es cero.
  - Las devoluciones a proveedor y de cliente validan pertenencia de líneas, cantidades acumuladas e importes proporcionales; la reposición de inventario en devoluciones de cliente depende de la condición `restock`.
  - Las reversiones de cobros y pagos conservan la fila original y añaden una fila compensatoria negativa con referencia de reversión; actualizan el saldo asociado en la misma transacción.
  - Los ajustes manuales de stock usan clave de operación para hacer idempotente un reintento.
- Alcance de esta revisión: inspección estática de los bloques indicados; no se modificó lógica DAO ni se afirma una nueva validación ejecutada por pruebas. Continúan pendientes pruebas integradas de casos límite y validación física de reportes PDF/CSV, delivery y recibo WhatsApp con descuento en Xiaomi 15 Pro.
- No se generó APK de release, no se firmó ni se publicó ningún artefacto y no se accedió a datos reales.


### Continuación — CI #1055 y primer inventario resuelto de dependencias (2026-12-11)

- Run #1055: `48826136648`, ejecutado sobre el commit de workflow `2e9d7308f129d9b6ec86130166810596a587e0a7`. Jobs `android-build`, `android-instrumented-tests`, `android-16kb-runtime-tests` y `commit-room-schemas`: **SUCCESS**. El job de publicación del Dependency Graph: **FAILURE** por configuración del repositorio, no por compilación ni por resolución Gradle.
- El build produjo APK Debug y AAB Release sin firmar; los chequeos de compilación, pruebas unitarias, Lint, manifiesto, Bundletool y alineación nativa 16 KB pasaron. Las suites instrumentadas Android 16 y Android 15 16 KB pasaron. El artefacto de inventario Release se generó y subió (artifact ID `16546120691`, 4,829 bytes).
- Se descargó y examinó `primordiasyn-release-runtime-dependencies.txt`. El classpath Release resuelve Kotlin stdlib 2.0.21, Compose BOM 2026.01.00 (Compose UI/Foundation 1.10.1; Material3 1.4.0), Activity Compose 1.10.0, Biometric 1.1.0, Core KTX efectivo 1.16.0, Lifecycle efectivo 2.9.4, Room 2.6.1, SQLite 2.4.0, SQLCipher Android 4.16.0 y Coroutines 1.9.0. Se observan versiones declaradas antiguas que Gradle eleva transitivamente (por ejemplo Core KTX 1.15.0→1.16.0 y Lifecycle 2.8.7→2.9.4); no se debe interpretar la versión declarada como la versión final empaquetada.
- El inventario es evidencia de resolución, **no** un escaneo CVE/SCA; no permite declarar dependencias libres de vulnerabilidades. El job de Dependency Submission genera correctamente el JSON (artifact ID `16544389561`) pero GitHub rechaza su publicación porque Dependency Graph está desactivado para este repositorio. La acción necesaria sigue siendo habilitarlo desde la configuración del repositorio; no se ocultó el error ni se afirmó que el grafo esté publicado.
- La rama avanzó después a `d35239fb2f6b24898e25fc4b64bc48ee89becb92` con actualización documental. No se modificó `main`, no se tocó información real, no se firmó ni publicó el AAB/APK.
- Próximo paso técnico: usar este inventario como línea base para una revisión de avisos CVE por coordenadas exactas y planificar actualizaciones por grupos no persistentes primero; Room/SQLite/SQLCipher permanecen congelados hasta disponer de pruebas de migración histórica integral y regresión cifrada. No aprobar APK para trabajo real todavía.


### Ajuste CI — Dependency Graph desactivado en configuración del repositorio (2026-12-11)

- En CI #1055, Gradle resolvió correctamente el grafo Release y produjo el artefacto de inventario; la acción de GitHub falló únicamente al intentar publicar el snapshot porque el repositorio tiene Dependency Graph desactivado.
- Se ajustó el job `release-dependency-submission` para que ese envío sea `continue-on-error: true` mientras la configuración del repositorio siga desactivada. El intento y el error quedan visibles en el log; no se presenta el snapshot como publicado ni se bloquea el resto de la validación Android por una capacidad de configuración externa.
- Cambio en workflow commit: `a66e2fd8d383536dd231298939874f77fa581da1`. El nuevo workflow queda pendiente de CI; no se declara validado hasta revisar el siguiente run.


### Verificación final de CI #1056 — reintento Android 15 aprobado (2026-12-11)

- Run 48847540430, intento 2, commit probado a66e2fd8d383536dd231298939874f77fa581da1: SUCCESS global.
- Jobs android-build, android-instrumented-tests, android-16kb-runtime-tests, Publish resolved Gradle dependency graph y commit-room-schemas: SUCCESS.
- Android 15 google_apis_ps16k: 167 pruebas ejecutadas, 0 fallidas y 0 omitidas. El intento anterior del mismo run había sufrido una caída del proceso del emulador; el reintento completó la suite. Se conserva el fallo inicial como antecedente.
- Android 16 instrumentadas aprobadas; build/Lint, APK Debug, AAB Release sin firma, verificaciones 16 KB y snapshots Room aprobados.
- Artefactos: APK Debug ID 16556464245; AAB unsigned ID 16557497744; inventario de dependencias ID 16555279088; reportes unitarios ID 16555214026. No son una release firmada ni validación física.
- El job Dependency Graph finalizó SUCCESS en el reintento y el JSON se archivó como artefacto 16556552253. Generar/archivar el JSON no equivale a un análisis SCA/CVE completo ni demuestra por sí solo que GitHub esté mostrando alertas.
- commit-room-schemas finalizó SUCCESS. La rama permanece playstore-production; commit documental más reciente consultado: 8f153d7a8aa6db8a7a6bcdf63c7cbfd39c540144.
- No se firmó ni publicó ningún APK/AAB y no se tocaron datos reales.

### Seguimiento de incidencia: venta duplicada en reporte

- Se revisó el flujo de exportación PDF/CSV y el listado de operaciones financieras en MainActivity.kt, junto con periodTransactionsPage y sus pruebas instrumentadas en GestionProDaoInstrumentedTest.kt.
- El test periodReportDetailIncludesInitialCashPaymentInSaleCashImpact comprueba que una venta con varias líneas se presenta una sola vez y que el pago inicial queda consolidado en la fila de venta; los abonos posteriores aparecen por separado. Otras pruebas comprueban una fila de venta y una fila de anulación cuando ambas operaciones realmente existen.
- La exportación PDF pagina el detalle con offset acumulado por cantidad de filas; CSV también pagina por offset. En el código inspeccionado no se encontró una segunda inserción explícita de cada fila en esos bucles.
- Incidencia no cerrada: esta revisión no reproduce la pantalla/archivo que el usuario reportó y no demuestra que el duplicado visual haya desaparecido. No se aplicó deduplicación global, porque podría ocultar operaciones legítimas. Se requiere identificar si la duplicación está en el reporte visible, historial, PDF o CSV y reproducirla con fixture sintético antes de modificar.
- Mantener P1-03 abierto y no declarar el reporte libre de duplicados hasta una regresión que reproduzca el escenario del usuario y pruebe la salida exacta.

Última actualización: 2026-12-11. CI #1056 run 48847540430, intento 2, SUCCESS; commit probado a66e2fd8d383536dd231298939874f77fa581da1.

### Trazabilidad adicional de paginación del reporte (2026-12-11)

- Se inspeccionó directamente MainActivity.kt en la rama playstore-production. El PDF solicita periodTransactionsPage con límite 6, incrementa offset con pageRows.size y termina cuando la página trae menos de 6; el CSV usa límite 500, incrementa offset con page.size y termina con menos de 500. Ambos exportadores recorren una sola vez cada página y no concatenan la misma página en una segunda colección.
- El flujo de caja vuelve a leer las páginas de periodTransactionsPage con límite 500 y agrega únicamente filas cuyo cashImpactCents no sea cero; los movimientos bancarios se consultan por separado desde bankMovementsBetween. Esta separación puede mostrar una operación en reportes distintos por diseño, pero no demuestra duplicación dentro de una misma tabla/listado.
- En el código revisado no se encontró todavía una causa que explique el duplicado observado. La pantalla de reportes no expone en el fragmento inspeccionado una lista general de todas las transacciones; se debe continuar la búsqueda en los componentes que dibujan el resumen y las tablas, además de revisar el caso exacto que el usuario observó.
- No se cambió lógica ni se añadió deduplicación. Incidencia P1-03 sigue abierta. Las pruebas CI #1056 no incluyen evidencia física de PDF/CSV abierto en Xiaomi 15 Pro.


### Continuación — inspección de renderizado y agregados financieros del reporte (2026-12-11)

- Se verificó la pantalla Compose de las secciones Flujo de efectivo y Reportes. Los listados de caja y banco se alimentan desde estados separados; los resultados se asignan reemplazando la lista (cashTransactions = loadedLedgers.first, bankTransactions = loadedLedgers.second), no se acumulan mediante append entre recomposiciones. El reporte visible presenta métricas agregadas y auxiliares de inventario/CxC/CxP; no dibuja en ese bloque una segunda tabla general de ventas.
- Los auxiliares de inventario, CxC y CxP se cargan con un único LaunchedEffect por rango/sección y se asignan como listas nuevas. No se observó concatenación repetida en el renderizado revisado. Los listados de caja/banco se limitan visualmente a los últimos 50 movimientos; esto es una limitación de presentación explícita, no una duplicación.
- Se inspeccionó periodReport: los totales se calculan con subconsultas agregadas independientes para ventas, cobros, compras, pagos, gastos y devoluciones; no hay joins de líneas de venta que multipliquen el importe por cada artículo. El detalle por período se agrupa por identificador de operación en su consulta separada. No apareció una causa demostrable del duplicado reportado.
- Resultado: P1-03 continúa abierta. No se aplicó DISTINCT, deduplicación global ni cambios especulativos que pudieran ocultar operaciones válidas. Hace falta reproducir el caso exacto con fixture sintético o inspeccionar el archivo/salida concreta antes de corregir.
- No se modificó código funcional ni se generó APK. La revisión fue estática; no equivale a una prueba ejecutada ni a validación física.

Última revisión documental: rama playstore-production, HEAD consultado 5928ca2fd7cb585508192c1e83c701e195817716.


### Continuación — conciliación de caja/banco, abonos y cartera; revisión WhatsApp (2026-12-11)

- Se contrastaron `periodReport`, `bankBalanceAt`, `bankMovementsBetween` y `periodTransactionsPage`. Los impactos de caja se asignan a cobros/pagos/gastos/devoluciones clasificados como efectivo; las transferencias se contabilizan por separado en el mayor bancario. Los abonos iniciales de cliente/proveedor también están incluidos en ambos libros según su método.
- Los pagos a proveedores generan salida negativa en caja o banco; una reversión compensatoria negativa invierte ese impacto. Los abonos de saldo inicial de proveedor usan su tabla y libro separados. Las devoluciones a crédito reducen la deuda; los reembolsos reales afectan el medio de pago indicado. Los pagos con tarjeta no se mezclan con transferencias bancarias.
- Cobertura instrumentada ya presente en la rama: `cashAndBankLedgersReconcileTogetherAcrossMixedMovementsAndVoids`, `bankBalanceSeparatesTransferMovementsFromCash`, `bankMovementHistoryCanBeReadAcrossPagesWithoutOmittingRows`, `reversingSupplierInvoicePaymentAppearsAsDebitAndRestoresPayableAging`, `reversingOpeningBalancePaymentsReconcilesCashBankAndAccountLedgers`, `crossPeriodSaleAndSupplierRefundsReconcileCashAndOpenBalances`, `periodReportCalculatesReceivablesAndPayablesAsOfPeriodEnd`, `saleDeliveryChargeIsPersistedAndIncludedInReceivableTotal` y `retryingSameSupplierPaymentOperationDoesNotDuplicatePaymentOrPayableBalance`.
- La revisión de `receivablesAging` y `payablesAging` confirma que las facturas muestran vencimiento y días de mora; los saldos iniciales tienen su propio historial de abonos; los importes pendientes se calculan con pagos acumulados y reversos compensatorios. Los estados de venta/compra y las devoluciones a crédito se reflejan en los saldos persistidos y en los estados de cuenta. No se identificó en esta inspección una discrepancia nueva demostrable que justifique cambiar los cálculos.
- WhatsApp: `saleInvoiceMessage` valida que total = subtotal − descuento + delivery, valida pagado/saldo y presenta descuento aplicado, subtotal después del descuento y TOTAL FINAL A PAGAR. El mensaje de cobro presenta total, abonos y saldo; el recibo de abono presenta el importe recibido y el saldo. Esto es inspección estática de código, no prueba de envío/visualización en WhatsApp; se mantiene pendiente confirmar el importe final mostrado en el Xiaomi 15 Pro.
- No se modificó lógica funcional ni se ejecutó una nueva suite CI en este paso. Los nombres de pruebas citados son cobertura ya presente en el repositorio, no resultados de una ejecución nueva. No se generó APK, no se firmó ni publicó ningún artefacto y no se tocaron datos reales.

Última actualización: rama playstore-production, commit base consultado c806aec6098af82908e45e17ec7a9d6273216014.


### Continuación — verificación profunda de libros y cartera (2026-12-11, segunda pasada)

- Se verificó la construcción del mayor bancario: apertura bancaria más cobros/abonos por transferencia, menos pagos a proveedores y gastos, más anulaciones de gastos y reembolsos recibidos, menos devoluciones reembolsadas a clientes. Los movimientos de reversión de pagos conservan el método original y generan el impacto opuesto al asiento original.
- Se comprobó que el saldo corriente de banco se calcula desde la última apertura anterior al corte y suma los movimientos desde esa fecha; el historial calcula el saldo acumulado con orden estable por fecha, tipo y referencia, y pagina después de calcular el saldo. No se encontró doble contabilización en esta ruta estática.
- Se revisaron las consultas de antigüedad CxC/CxP. Las facturas usan su fecha de vencimiento para días de mora; los saldos iniciales se presentan como partidas separadas y sus pagos/reversiones se suman desde sus libros propios. Las reversiones negativas compensan el pago y restauran el saldo pendiente. Los pagos a proveedores y cobros de clientes se insertan y actualizan junto con sus saldos dentro de transacciones Room.
- Se revisaron devoluciones a proveedor: devolución a crédito reduce la deuda pendiente; reembolso real reduce el total y el importe pagado sin alterar indebidamente el saldo pendiente, y afecta el método de pago indicado. No se demostró una discrepancia adicional en este tramo.
- Limitación: esta es una segunda inspección estática del código y pruebas existentes. No se ejecutó CI ni instrumentadas nuevas durante esta pasada; por tanto no se registra como una nueva aprobación. Se mantienen P0-03, P0-04 y P0-05 parcialmente abiertos hasta terminar todos los casos y su validación física.
- Sin cambios funcionales, sin alteración de datos/respaldos reales, sin APK nueva, sin firma y sin publicación.

Rama: `playstore-production`. HEAD verificado antes de esta actualización: `89bbef94fc667bb7033cb8a3acf614349b883837`.



### Continuación — auditoría de mensajes WhatsApp, descuentos y recibos (2026-12-11)

- Se inspeccionó el flujo real de factura desde el historial de ventas: carga las líneas de la venta y entrega a `saleInvoiceMessage` el subtotal, descuento, delivery, total, pagado, saldo y vencimiento persistidos.
- `saleInvoiceMessage` valida importes no negativos, descuento dentro del subtotal, total exacto = subtotal − descuento + delivery, pagado dentro del total y saldo = total − pagado. El texto muestra el descuento como importe, el subtotal posterior al descuento y el TOTAL FINAL A PAGAR; delivery se suma una sola vez. Hay pruebas unitarias para venta con descuento y delivery, pago parcial, pago completo sin descuento y rechazo de importes inconsistentes. La prueba unitaria está en el repositorio; no se ejecutó en esta pasada.
- El recordatorio de cobro presenta total de venta, abonos recibidos y saldo pendiente; no recalcula el descuento por separado, porque usa el total final persistido de la venta. El recibo del último abono filtra importes positivos y excluye referencias de reversión; muestra importe recibido, total de venta y saldo pendiente actual de la venta.
- El envío de una factura de venta ocasional sin teléfono usa el selector Android para compartir y permite elegir WhatsApp manualmente. Con teléfono, normaliza números dominicanos de diez dígitos con +1 y conserva códigos internacionales; hay pruebas unitarias para ambos casos y para longitudes inválidas. El manejador construye un enlace wa.me con el mensaje codificado; la apertura real depende de las aplicaciones disponibles en el dispositivo.
- Hallazgo funcional delimitado: los dos generadores de catálogo (catálogo desde clientes y recordatorio de catálogo desde CxC) muestran únicamente `product.priceCents`. `ProductEntity` no contiene un campo de descuento/precio promocional ni se encontró en estos mensajes una regla de descuento por producto. Por tanto, el catálogo no puede mostrar un precio rebajado ni el ahorro sin introducir primero una función de descuento por producto; no se debe inventar un descuento ni derivarlo del costo. Esto es distinto del descuento aplicado a una venta, que sí aparece correctamente en la factura.
- La inspección no reproduce el fallo físico previamente reportado al compartir un recibo de venta contado ocasional. La ruta de factura permite share sheet sin teléfono, pero no se ha confirmado el envío/visualización desde Xiaomi 15 Pro ni que WhatsApp esté instalado/configurado. Se mantiene pendiente la validación física del selector, la factura y el recibo de abono.
- No se modificó lógica funcional ni se añadieron pruebas en esta pasada; revisión estática únicamente. No se ejecutó CI, no se generó APK, no se firmó ni publicó ningún artefacto y no se tocaron datos reales.
- Próxima corrección condicionada: si el requisito es ofrecer descuentos por producto en catálogos, primero debe definirse y auditarse el modelo funcional completo (precio normal, precio promocional, vigencia y cálculo) antes de cambiar Room/UI/migraciones. No aplicar un porcentaje o importe arbitrario a los precios actuales.

Rama: `playstore-production`. HEAD antes de esta actualización: `964db0c69b355942bbbe30e820b0b563d090fd18`.


### Lote P0-01 — reintento idempotente de producción propia (2026-12-11)

- Hallazgo reproducible por inspección: `registerProductionBatch` ya tenía un índice único sobre `production_batches.operationId`, lo que impedía persistir dos lotes con la misma clave, pero no consultaba la operación existente antes de ejecutar validaciones y escrituras. Un reintento de una producción ya confirmada terminaba en conflicto de clave primaria/índice y podía mostrarse como error al usuario, aunque la primera transacción hubiera quedado aplicada. No se debe confundir prevención de duplicación con una respuesta idempotente de éxito.
- Corrección: se añadió `productionBatchByOperationId`. Si la clave ya existe con el mismo ID de lote, `registerProductionBatch` retorna sin volver a consumir ingredientes, aumentar stock terminado, recalcular costo ni insertar movimientos. Si la clave pertenece a otro lote, rechaza explícitamente la colisión. El índice único existente se conserva como última protección frente a inserciones concurrentes.
- Prueba de regresión añadida: `retryingSameProductionBatchOperationDoesNotDuplicateFinishedStockOrCost`. Ejecuta dos veces el mismo lote rápido sintético y comprueba stock final, costo promedio, un solo lote y un solo movimiento de producción.
- Archivos modificados:
  - `android/app/src/main/java/com/gestiopro/app/data/local/GestionProDao.kt`
  - `android/app/src/androidTest/java/com/gestiopro/app/GestionProDaoInstrumentedTest.kt`
- Commits:
  - Implementación: `65aebc943afcfed08c69ec31e31adbe10a38cb58`
  - Prueba: `c8027096e454f100006f2f5afdfc710de25e67a0`
- Estado: **CORREGIDO; VALIDACIÓN CI PENDIENTE**. El código y la prueba se añadieron en `playstore-production`; todavía no se afirma compilación ni ejecución aprobada de esta nueva prueba. P0-01 permanece abierto hasta completar el resto de operaciones/reversiones pendientes y obtener CI verde sobre el cambio.
- No se tocó `main`, no se alteraron datos ni respaldos reales, no se generó APK, no se firmó ni publicó ningún artefacto.

### Lote P0-01 — validar el payload de las claves idempotentes (2026-12-11)

- Se detectó que recordCashOpeningBalance, recordBankOpeningBalance, recordExpense y adjustStock devolvían éxito/no-op al encontrar una clave existente, sin verificar que la operación repetida tuviera los mismos datos.
- Corrección en GestionProDao.kt:
  - Aperturas de caja y banco consultan la fila por ID y solo aceptan el reintento si coinciden todos sus campos, normalizando únicamente la nota.
  - Gastos comparan la entidad persistida con el payload normalizado completo; una clave reutilizada con importe, categoría, fecha, método u otros datos distintos se rechaza.
  - Ajustes de inventario consultan el movimiento de ajuste por clave y validan producto, dirección, cantidad, motivo y fecha. Se rechaza Long.MIN_VALUE, cuyo valor absoluto no es representable como Long.
  - El reintento exacto no vuelve a escribir ni altera saldos/stock. Las transacciones Room y las restricciones existentes siguen siendo la protección ante concurrencia.
- Se añadió prueba instrumentada openingBalancesExpensesAndStockAdjustmentsRejectReusedOperationIdsWithDifferentPayloads, con datos sintéticos, para los cuatro flujos; verifica reintento idéntico y rechazo de payload diferente sin duplicar stock.
- Commits en playstore-production: implementación efcd01b9f2c02a7eae4b927322837864f91dbc5c; corrección de tipo de retorno 14328c266895ee2621e28e8a11fba22a10fa2970; prueba instrumentada 6d11a254d9540f207333a564c2bdf891ea0acf4b.
- Estado: CORRECCIÓN EN CÓDIGO; VALIDACIÓN PENDIENTE. Los runs automáticos observados para los dos commits intermedios aparecen cancelados; no se consideran evidencia de compilación ni de pruebas aprobadas. La prueba nueva aún debe ejecutarse en CI sobre el HEAD actual.
- Pendientes P0-01: revisar idempotencia de operaciones de apertura de saldo de clientes/proveedores y alcance de externalReference; terminar revisión de anulaciones/reversiones y contratos de reintento. No se declara cerrado P0-01.
- P0-02 atomicidad sigue abierto: falta completar pruebas de rollback para compra con pago inicial, ajustes de inventario y rutas restantes de devoluciones/reversiones.
- No se tocaron main, datos reales ni respaldos reales. No se generó APK, no se firmó y no se publicó ningún artefacto.

Rama: playstore-production. HEAD documentado: 6d11a254d9540f207333a564c2bdf891ea0acf4b.

### Lote P0-01 — idempotencia de abonos a saldos iniciales (2026-12-11)

- Se corrigieron registerCustomerOpeningBalancePayment y registerSupplierOpeningBalancePayment.
- Con externalReference, ambos flujos consultan primero el registro existente y solo aceptan el reintento si coinciden cuenta, importe, fecha, nota normalizada y método de pago. Si la referencia corresponde a otro payload/cuenta, se rechaza; ya no se depende de que el índice único falle al final.
- Un reintento idéntico devuelve PaymentValidation.Accepted con el saldo acumulado actual, sin insertar otro movimiento ni volver a alterar el saldo. La verificación ocurre antes de requireOpenPeriod para permitir reintentos técnicos legítimos después del cierre del período.
- No se permite reintentar como operación vigente un abono que ya fue revertido.
- Se añadió prueba instrumentada openingBalancePaymentsAreIdempotentAndExternalReferencesCannotBeReused, con clientes/proveedores sintéticos, que comprueba reintentos idénticos, payload diferente y reutilización entre cuentas.
- Commits: 6cd529129f91d60e27b9ac5ba719f256237fdc87 (DAO), 9406d44ee59a365fb0da83321086cba8e3f097d6 (pruebas), 0b9fb288e020c43e2ada19b96df6950286614817 (reintento antes de validar período).
- CI del commit 6d11a254d9540f207333a564c2bdf891ea0acf4b aprobó todos los trabajos, pero no contiene este lote. El CI del código nuevo se encuentra en ejecución; no declarar aprobado hasta que finalice.
- Pendiente: validar reversión de abonos y reintentos de pagos de facturas, revisar transacciones/rollback de compras, ajustes y devoluciones. P0-01 y P0-02 permanecen abiertos.
- Sin cambios en main, sin datos reales ni respaldos reales; sin APK release, firma ni publicación.

HEAD de código documentado al cierre de este lote: 0b9fb288e020c43e2ada19b96df6950286614817.

### Lote P0-02 — pruebas de rollback para inventario y compra con abono inicial (2026-12-11)

- Se añadieron pruebas instrumentadas con triggers SQLite de fallo controlado y datos sintéticos:
  - stockAdjustmentRollsBackStockWhenMovementInsertFails verifica que el ajuste no deje stock modificado si falla la inserción del movimiento de auditoría. La inspección confirmó que adjustStock ya estaba anotado con @Transaction; se conserva una sola anotación y se prueba el contrato real.
  - purchaseWithInitialPaymentRollsBackPurchaseInventoryAndLedgerWhenPaymentInsertFails fuerza un fallo al insertar el pago inicial y comprueba que no queden compra, stock recibido, movimiento de compra ni pago parcial.
- P0-01 recibió además el lote de idempotencia para abonos de saldos iniciales de clientes/proveedores; sus pruebas cubren repetición exacta y rechazo de referencias reutilizadas con payload/cuenta diferentes.
- El CI aprobado 48880201458 corresponde al commit 6d11a254d9540f207333a564c2bdf891ea0acf4b y valida el lote anterior de aperturas/gastos/ajustes. No valida estos cambios posteriores.
- El run 48882051279, sobre el commit 03908ac343837db2a09aae021f301b880cebe330, está pendiente de ejecución; no se afirma aprobación de los nuevos tests.
- P0-02 sigue abierto hasta validar el run nuevo y completar pruebas de rollback de devoluciones, reversiones y demás escrituras compuestas. P0-01 sigue abierto hasta cerrar pagos de facturas, reversiones y conciliación.
- No se tocó main, no se usaron datos ni respaldos reales, no se generó APK release, no se firmó ni publicó.

HEAD de código al documentar este lote: 03908ac343837db2a09aae021f301b880cebe330.


### Cierre de validación CI — idempotencia y atomicidad (2026-12-11)

- Rama: `playstore-production`.
- Commit de código probado: `71122a7b7b34fed3b6455aa2d87ef7974372a263` — `Add rollback coverage for sale and purchase cancellations`.
- CI run [48886904150](https://github.com/jochydlacruz01-blip/GestioPro/actions/runs/48886904150): **SUCCESS**. SHA de ejecución coincide exactamente con el HEAD de la rama al verificarlo.
- Jobs aprobados:
  - `android-build`: unit tests, compilación de pruebas instrumentadas, verificación de esquema Room, Android Lint, APK Debug, alineación ZIP/ELF 16 KB, AAB release sin firma, validación Bundletool y manifiesto.
  - `android-instrumented-tests`: ejecución instrumentada en emulador Android 16.
  - `android-16kb-runtime-tests`: ejecución instrumentada en emulador Android 15 con páginas de memoria de 16 KB.
  - `commit-room-schemas` y publicación del grafo de dependencias: completados correctamente.
- El lote incluye la corrección del contrato de reintento de pagos exactos (el mismo payload y referencia debe ser aceptado como no-op, no rechazado) y cobertura de rollback para anulación de venta/compra cuando falla la inserción del movimiento de cancelación. La prueba de cancelación comprueba que stock/costo y estado del documento se conservan si falla el asiento.
- La ejecución confirma automatización verde para el SHA citado. No equivale a validación física ni prueba por sí sola todos los casos pendientes enumerados en P0-01/P0-02.
- Estado de prioridades: mantener P0-01 y P0-02 en **PARCIAL / en auditoría** hasta revisar todos los flujos de reversión/devolución y las rutas compuestas que no estén cubiertas por estas pruebas. P0-03/P0-04/P0-05 siguen parcialmente abiertos por conciliación/validación física. P1-03 sigue abierto: el duplicado de reporte comunicado no tiene causa reproducida.
- Artefactos generados por CI son para revisión/pruebas internas; no se descargó ni instaló ningún APK en dispositivo, no se firmó, no se publicó y no se tocó producción ni respaldos reales.
- Siguiente prioridad: completar la matriz de rollback/idempotencia restante (reversiones de pagos de factura, devoluciones y cancelaciones) y revisar sus pruebas existentes antes de añadir nuevas. Después actualizar esta hoja con evidencia exacta y ejecutar CI otra vez.

HEAD de código validado: `71122a7b7b34fed3b6455aa2d87ef7974372a263`; CI run `48886904150`, **SUCCESS**.


### Auditoría focalizada — reversión de pagos, devoluciones y reintentos de anulación (2026-12-11)

- Se inspeccionaron directamente `reverseSalePayment` y `reverseSupplierPayment` en `GestionProDao.kt`.
  - Ambas funciones son `@Transaction`.
  - La referencia `REVERSAL:<paymentId>` identifica la reversión; un reintento con cuenta, importe negativo, fecha, nota/motivo y método coincidentes retorna éxito sin insertar ni actualizar otra vez.
  - Una referencia existente con payload distinto se rechaza.
  - Se valida que el pago original sea positivo, que la reversión no sea anterior al pago y que el saldo resultante no sea negativo.
  - Pruebas presentes: `reversingSalePaymentAppendsCompensatingEntryAndRestoresReceivable`, cobertura de reversión de proveedor y `customerAndSupplierPaymentReversalsRollbackWhenCompensatingInsertFails`. La última induce fallos SQLite y verifica que el pago original y los saldos permanezcan intactos.
- Se inspeccionaron `createSaleReturn` y `createPurchaseReturn`.
  - Ambas son `@Transaction`; validan cantidades e importes acumulados contra líneas originales y aplican inventario, saldo y ledger dentro de la misma transacción.
  - Pruebas presentes: `retryingSameSaleReturnOperationDoesNotDuplicateInventoryOrBalanceChanges`, `retryingSamePurchaseReturnOperationDoesNotDuplicateInventoryOrBalanceChanges`, `saleAndPurchaseReturnsRollbackStockAndBalancesWhenMovementInsertFails`, además de pruebas de devoluciones parciales, redondeo, stock y devoluciones múltiples.
  - Hallazgo de contrato: actualmente el reintento con el mismo ID de devolución se rechaza por conflicto de clave, aunque la transacción protege contra duplicación. En UI, el `operationId` es `rememberSaveable` y solo se renueva tras éxito; los IDs de líneas se generan de nuevo al intentar guardar. Por tanto, un reintento después de una respuesta ambigua puede mostrar error aunque la primera devolución sí se haya confirmado. No se encontró evidencia de doble contabilización en esta ruta; es una deficiencia de respuesta idempotente, no un permiso para repetir el movimiento.
  - Mejora propuesta para el siguiente lote: consultar la cabecera por ID antes de validar período/escribir; aceptar no-op solo si coinciden todos los campos de cabecera y el conjunto de líneas semánticas (línea original, producto, cantidad, importe, costo/condición cuando aplique), ignorando únicamente los UUID nuevos de las filas detalle. Rechazar cualquier payload distinto. Añadir tests exact-retry accepted + changed-payload rejected para venta y compra.
- `cancelUnpaidSale` y `cancelUnpaidPurchase` están transaccionales. Sus reintentos actuales se rechazan al detectar estado cancelado; esto evita restaurar/descontar stock dos veces. Pruebas existentes cubren segunda anulación y el nuevo test `saleAndPurchaseCancellationRollbackStockAndStatusWhenLedgerInsertFails` cubre rollback de estado, stock y costo al fallar el movimiento de cancelación.
- No se modificó código funcional en esta pasada: la mejora de devoluciones requiere implementar y probar el contrato descrito antes de cambiarlo. La ejecución CI #48886904150 aprobó el SHA de código `71122a7b7b34fed3b6455aa2d87ef7974372a263`; el commit documental posterior no cambia el código probado.
- Prioridad siguiente: implementar idempotencia de devoluciones por payload semántico, añadir las cuatro pruebas de reintento exacto/mismatch y ejecutar CI completo. Mantener P0-01/P0-02 abiertos hasta aprobar el lote y revisar cualquier ruta restante no cubierta.

Rama: `playstore-production`; HEAD documental previo: `0a71fd8906b32023b94c05c9641fb9fd87ed6cff`.
