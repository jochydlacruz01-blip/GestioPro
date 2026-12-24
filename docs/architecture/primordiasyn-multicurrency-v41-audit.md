# PrimordiaSyn — Auditoría de persistencia multimoneda (plan Room v41 → v42)

Estado: auditoría de alcance. Este documento no declara implementada la persistencia multimoneda ni autoriza convertir registros históricos.

## Reglas invariantes

1. Cada importe persistido debe tener moneda ISO 4217 explícita o quedar marcado como histórico sin moneda conocida.
2. Un importe se almacena en unidades menores de su propia moneda, usando la precisión ISO 4217 (0, 2 o 3 decimales, entre otras).
3. No se suman importes de monedas distintas. Toda conversión requiere tasa positiva explícita, moneda origen/destino, instante efectivo y fuente.
4. La moneda de una cuenta bancaria no sustituye la moneda de una venta, compra, deuda, pago o gasto.
5. Los datos anteriores a v41 no reciben automáticamente la moneda actual del negocio. Permanecen como legacy/unassigned hasta que exista una clasificación respaldada por evidencia y aprobada.
6. Las transferencias internas siguen fuera de ventas, compras, gastos y utilidad.
7. Los respaldos deben conservar tanto el estado legacy como las nuevas monedas y metadatos de conversión.

## Inventario de entidades y campos monetarios detectados en Entities.kt (v40)

| Entidad / tabla | Campos monetarios | Relación y tratamiento requerido |
|---|---|---|
| CustomerEntity / customers | openingBalanceCents | Moneda de la cuenta por cobrar; la apertura debe conservar su moneda propia. |
| SupplierEntity / suppliers | openingBalanceCents | Moneda de la cuenta por pagar; independiente de la moneda principal. |
| ProductEntity / products | costCents, priceCents | Definir moneda de costo y precio del catálogo; no inferirlas de ventas futuras. |
| SaleEntity / sales | subtotalCents, discountCents, totalCents, paidCents, balanceCents, deliveryCents | Moneda de factura única; las sumas derivadas deben compartir esa moneda. |
| SaleLineEntity / sale_lines | unitPriceCents, lineTotalCents, unitCostCents | Hereda moneda de la venta para precio/total; costo requiere política explícita si inventario/costo usa otra moneda. |
| PaymentEntity / payments | amountCents | Moneda del pago y referencia a la deuda/factura; permitir pago en otra moneda solo con conversión explícita y auditable. |
| PurchaseEntity / purchases | subtotalCents, discountCents, totalCents, paidCents, balanceCents | Moneda de compra, independiente de moneda de catálogo y de negocio. |
| PurchaseLineEntity / purchase_lines | unitCostCents, lineTotalCents | Moneda de compra; mantener costo histórico de línea. |
| SupplierPaymentEntity / supplier_payments | amountCents | Moneda del pago; asociada a compra/deuda y cuenta de origen compatible o conversión explícita. |
| CustomerOpeningBalancePaymentEntity | amountCents | Moneda de deuda inicial y pago; reversión mantiene exactamente la moneda del original. |
| SupplierOpeningBalancePaymentEntity | amountCents | Igual que cobros de saldos iniciales; conservar moneda al revertir. |
| OpeningBalanceAdjustmentEntity | previousAmountCents, newAmountCents | Moneda inmutable de la cuenta ajustada; historial de antes/después debe ser comparable. |
| StockMovementEntity | costBeforeCents, costAfterCents | Moneda del costo de inventario; cantidades físicas no llevan moneda. |
| SaleReturnEntity | amountCents | Hereda moneda de venta; reembolso debe registrar moneda efectiva de liquidación si difiere. |
| SaleReturnLineEntity | amountCents, costCents | Importe hereda moneda de venta; costo conserva moneda del costo de inventario y no se mezcla sin conversión. |
| PurchaseReturnEntity | amountCents | Hereda moneda de compra; reembolso/liquidación debe indicar moneda efectiva. |
| PurchaseReturnLineEntity | amountCents | Moneda de compra. |
| PeriodClosingEntity | salesTotalCents, collectionsCents, receivablesCents, purchasesTotalCents, supplierPaymentsCents, payablesCents, grossProfitCents, expensesTotalCents, netCashFlowCents, refundsTotalCents, supplierRefundsCents | No puede ser un único total multimoneda. Requiere cierre desglosado por moneda y reglas de equivalentes con tasa/fuente/fecha. |
| CashOpeningBalanceEntity | amountCents | Debe asociarse a moneda de caja; la caja no puede asumir implícitamente moneda principal si existen cajas por moneda. |
| BankOpeningBalanceEntity | amountCents | Tabla legacy/global: determinar alcance histórico y preservar como no asignado si no hay moneda/cuenta probada. |
| BankAccountEntity | currency | Moneda ya explícita; apertura y movimientos de la cuenta deben respetarla. |
| BankAccountOpeningBalanceEntity | amountCents | Moneda heredada de la cuenta bancaria vinculada. |
| CashBankTransferEntity | amountCents | Moneda debe ser común a ambos extremos; conversiones entre cuentas de moneda distinta deben ser operación explícita separada. |
| BankAccountMovementEntity | amountCents | Moneda heredada de la cuenta vinculada; registrar referencia a la operación y evitar duplicar conversión. |
| ExpenseEntity | amountCents | Moneda de gasto; cuenta de pago debe coincidir o registrar conversión explícita. |
| ProductionBatchEntity | totalCostCents, unitCostCents, additionalCostCents | Moneda de costo de producción; componentes deben valorarse en una moneda consistente. |
| ProductionConsumptionEntity | unitCostCents, totalCostCents | Moneda del costo del lote/producto, preservando costo de consumo histórico. |
| ServiceEntity | priceCents, estimatedCostCents | Moneda del catálogo de servicio, explícita y separada del precio/costo de venta. |
| AppointmentEntity | agreedPriceCents | Moneda acordada al reservar; no cambiar si cambia después el catálogo. |
| ServiceChargeEntity | amountCents, costCents | Moneda del cargo al ejecutarse; conservar costo histórico. |
| ServicePaymentEntity | amountCents | Moneda del cargo o moneda de liquidación, con conversión explícita si son distintas. |
| SaleServiceLineEntity | unitPriceCents, lineTotalCents, unitCostCents | Precio/total heredan moneda de venta; costo requiere moneda de costo trazable. |

Entidades sin importe monetario directo identificadas: ProductBarcodeEntity, ServiceCategoryEntity, BusinessNoteEntity y ModuleFeatureSettingsEntity. Sus relaciones pueden participar en flujos financieros, pero no necesitan columna de moneda por sí solas.

## Flujos DAO que requieren cobertura transaccional

La auditoría de GestionProDao.kt identificó, como mínimo, estos puntos de escritura/validación que no deben quedar solo protegidos por filtros de interfaz:

- Cuentas y ledger: createBankAccount, updateBankAccount, recordBankAccountMovement, recordBankAccountOpeningBalance, recordBankAccountTransfer y recordCashBankTransfer.
- Ventas y cobros: createSaleWithLines, createSaleWithInitialPayment, insertPayment y flujos de abonos/reversiones.
- Compras y pagos: createPurchaseWithLines, insertSupplierPayment y reversiones.
- Saldos iniciales: registro, ajustes y reversiones de clientes/proveedores.
- Devoluciones: createSaleReturn, completeSaleRefund, createPurchaseReturn y completePurchaseRefund.
- Gastos y caja: recordExpense, recordCashOpeningBalance, recordBankOpeningBalance y cierres.
- Producción e inventario: createProductWithOpeningStock, movimientos de stock y lotes/consumos.
- Servicios: cargos, pagos, citas y líneas de servicio facturadas.

Las inserciones públicas directas (insertSale, insertPayment, insertPurchase, insertSupplierPayment, etc.) deben revisarse: una validación que exista solo en un wrapper no protege los caminos que llamen al método de inserción directamente.

## Hallazgos confirmados en interfaz

En MainActivity.kt se localizaron filtros de cuentas bancarias contra BusinessCurrency.code en selectores de pagos/cobros, saldos iniciales, reembolsos y gastos. También el flujo de transferencias Caja↔Banco filtra las opciones de caja por la moneda principal. Esto explica por qué una cuenta extranjera no aparece cuando el flujo sigue suponiendo que la operación usa la moneda principal.

No se debe solucionar mostrando todas las cuentas sin más. El selector debe depender de la moneda de la operación/documento y la validación DAO debe comprobar la misma regla. Para una operación en moneda distinta de la deuda/documento se necesita un flujo explícito de liquidación y tasa; no convertir silenciosamente.

## Decisión de migración multimoneda v42

- Origen: Room v41 (una vez integrada la migración de reversión de PR #37); destino propuesto: v42. No reutilizar el número 41.
- Mantener todos los datos v40 sin modificar importes, saldos, fechas ni relaciones.
- Las nuevas columnas/campos monetarios para filas históricas deben quedar como UNKNOWN/UNASSIGNED (por ejemplo, código nullable más estado explícito); no usar el valor por defecto de BusinessCurrency.
- Las entidades derivadas deben preservar consistencia: líneas con moneda coherente con su documento; pagos/reversiones con moneda y conversión explícitas.
- Revisar también los esquemas exportados, la cadena registeredMigrations(), DatabaseTransfer.MIN_SUPPORTED_SCHEMA_VERSION/SUPPORTED_SCHEMA_VERSION, validación de tablas/columnas del backup, assets de MigrationTestHelper, pruebas históricas y backup cifrado.
- Cualquier cierre histórico agregado que no permita separar monedas debe permanecer marcado como legacy/no comparable; no reconstruir ni reescribir sus totales sin evidencia.
- No se debe implementar ni declarar v42 completo hasta cubrir las entidades anteriores, todas las rutas de escritura, reportes, conciliación, cierres, exportaciones y restauración.

## Pruebas de aceptación obligatorias

1. Migrar fixtures v26, v27, v28, v37, v38, v39 y v40 a v41 y luego v42; verificar integrity_check, foreign_key_check, índices, columnas y conservación exacta de valores legacy.
2. Crear y operar con monedas de 0, 2 y 3 decimales, incluyendo cuentas, ventas, compras, pagos, devoluciones, gastos, servicios, producción y transferencias.
3. Rechazar pagos/cuentas/documentos incompatibles sin tasa explícita; aceptar conversión solo con tasa positiva, origen, destino, fecha efectiva y fuente persistidos.
4. Verificar que reversiones preservan importe y moneda originales y compensan el ledger correcto.
5. Verificar que ninguna consulta, gráfico, cierre o flujo de caja sume monedas diferentes sin conversión explícita.
6. Respaldar y restaurar bases v40, v41 y v42, además de respaldos cifrados históricos; confirmar que no se pierden monedas, tasas, referencias ni estados UNKNOWN.
7. Verificar en dispositivo que las cuentas en moneda extranjera aparecen en el selector correcto y que los saldos se presentan separados por moneda.
8. Ejecutar build, unit tests, instrumented tests, 16 KB runtime tests y validación visual/funcional real antes de considerar el trabajo terminado.


## Hallazgo adicional: reportes bancarios globales frente al ledger por cuenta

GestionProDao.kt contiene dos modelos paralelos:

- bankBalanceAt(endExclusive) sigue leyendo bank_opening_balances y reconstruye el saldo con pagos/gastos/reembolsos clasificados como transferencia y cash_bank_transfers. No incorpora bank_account_opening_balances ni utiliza bank_account_movements como fuente por cuenta.
- bankAccountBalancesAt(endExclusive) calcula cada cuenta individual usando bank_account_opening_balances, cash_bank_transfers vinculadas por source/destinationBankAccountId y bank_account_movements.

Por tanto, el indicador bancario global puede no coincidir con la suma de los saldos por cuenta, aun antes de considerar multimoneda. Después de habilitar cuentas de varias monedas, sumar las filas de bankAccountBalancesAt en un único Long sería incorrecto. La presentación debe agrupar por currency y el saldo global único debe retirarse o limitarse a una moneda explícitamente seleccionada. El ledger por cuenta debe ser la fuente de verdad para el saldo bancario; los movimientos legacy sin cuenta siguen separados como no asignados y no deben adjudicarse.

El historial bancario global bankMovementsBetween también reconstruye movimientos por método de pago sin una cuenta bancaria explícita en varias ramas SQL. No puede presentarse como estado de cuenta de una cuenta individual ni combinarse con el ledger nuevo como si fueran la misma fuente.

Pruebas adicionales obligatorias:
- Un negocio con cuentas DOP y USD debe producir dos saldos separados y ninguna suma global sin moneda.
- La suma de movimientos por cuenta debe coincidir con sus aperturas y transferencias enlazadas, incluyendo reversiones.
- Los movimientos legacy sin bankAccountId deben seguir en una sección no asignada y no afectar arbitrariamente el saldo de una cuenta.
- El dashboard, reportes de flujo, cierres y exportaciones deben usar el mismo criterio y mostrar la moneda de cada importe.


## Bloqueo de versionado detectado al cruzar ramas

La revisión del artefacto `primordiasyn-room-schemas` generado por CI del commit `44f992c9b6f3737fc69e827812f91beed0539a86` de PR #37 confirma que esa rama ya genera un esquema Room **v41**. Ese esquema incluye `cash_bank_transfers.reversalOfTransferId`, además de los campos de reversión existentes en otras tablas. La rama de fundación multimoneda PR #38 permanece en Room v40 y el presente inventario se construyó sobre esa base.

Por tanto, la propuesta inicial v40→v41 de este documento entra en conflicto con la migración 40→41 de reversión. La persistencia multimoneda debe diseñarse como **v41→v42**, incorporando la migración de reversión como requisito previo, y debe partir del esquema v41 real de la rama que se adopte como base. No se deben combinar dos migraciones distintas con el mismo número ni regenerar v41 ignorando el campo de reversión.

El artefacto de CI de PR #37 contiene los esquemas 26, 27, 28, 37, 39, 40 y 41, pero el job `commit-room-schemas` quedó `skipped`. En consecuencia, el esquema v41 está disponible como evidencia de CI, pero no está versionado en la rama revisada. La integración deberá incluir el JSON exportado correspondiente y validar su identidad contra Room al compilar.

Antes de implementar v42, comparar el esquema v41 de PR #37 con el esquema de la rama candidata de integración, revisar la cadena completa de migraciones registradas y verificar la importación/restauración de respaldos cuyo `user_version` y columnas ya no coincidan exactamente. La migración de reversión debe conservarse idempotente solo donde la restauración realmente requiera esa tolerancia; no ocultar discrepancias de esquema.


## Hallazgo adicional: los importes actuales no son unidades menores ISO universales

En la rama base de PR #38, los campos `*Cents: Long` y los helpers legacy `Cents` representan centavos de una unidad con dos decimales. No se pueden reinterpretar directamente como unidades menores ISO de todas las monedas: JPY no tiene decimales y KWD tiene tres. Añadir únicamente `currencyCode` a esas columnas y cambiar el formateo provocaría errores de escala, aunque la moneda estuviera correctamente identificada.

El diseño de v42 debe separar explícitamente:

- **Importes históricos:** conservar sin modificación los valores `*Cents` y marcarlos como legacy con moneda desconocida cuando no exista evidencia verificable. No derivar `amountMinorUnits` de esos valores para una moneda 0/3 decimales.
- **Importes nuevos:** usar una representación tipada que incluya código ISO, unidades menores según la precisión de esa moneda y validación de overflow/redondeo. Los nuevos flujos deben escribirla de forma atómica con su documento/ledger.
- **Documentos comerciales:** cada venta, compra, cargo y deuda debe tener moneda propia; sus líneas heredan esa moneda para los importes de venta/compra. Los costos de inventario y catálogo necesitan política separada y snapshots de moneda, porque no se puede asumir que costo y precio comparten moneda.
- **Liquidaciones:** pago/cobro en moneda distinta de la deuda requiere guardar moneda e importe de liquidación, importe aplicado a la deuda, tasa explícita, fecha, fuente y regla de redondeo. Un solo `amountCents` no puede representar ambos valores.
- **Reversiones:** copiar exactamente importe, moneda y referencias de conversión del movimiento original, generando el asiento compensatorio sin recalcular con tasas actuales.

No se aprueba todavía una estructura de columnas definitiva. Antes de implementar v42 hay que comparar dos alternativas completas: columnas monetarias tipadas por entidad frente a ledger monetario normalizado con referencias fuertes a documentos y movimientos. La decisión debe probar Room/SQLite, índices, rendimiento de reportes, migración, backup/restore y consultas existentes. No introducir una tabla genérica sin constraints que permita referencias huérfanas o escrituras parciales.

## Selectores y validación DAO: causa técnica confirmada

En `MainActivity.kt` de la base PR #38 se localizaron filtros explícitos `it.currency == BusinessCurrency.code` en:

- `MultiItemTransactionEditor`: cuenta bancaria para el pago inicial de ventas/compras.
- `SupplierPaymentEditor` y el editor de abonos/cobros: cuentas de transferencia filtradas por la moneda principal.
- `ExpenseEditor`: cuentas para gastos por transferencia filtradas por la moneda principal.
- Flujos de saldos iniciales y reembolsos: también usan la moneda principal como criterio de selección.

En `GestionProDao.kt`, `registerSupplierPayment`, `registerPayment` y `registerServicePayment` comprueban que la cuenta exista y esté activa, pero los documentos v40 no tienen un código de moneda que permita validar que la cuenta y el documento coinciden. Por eso el problema no se corrige eliminando el filtro de Compose: primero se necesita moneda persistida en el documento y en el pago, y luego la misma regla en la transacción DAO para impedir escrituras inconsistentes fuera de la UI.

La corrección futura debe derivar la moneda del documento seleccionado, mostrar cuentas activas de esa moneda, y ofrecer liquidación cruzada solo mediante conversión explícita. El DAO debe rechazar la operación si la cuenta, la moneda de liquidación y el documento no cumplen esa política. Las cuentas activas legacy sin número para administración deben seguir separadas de las cuentas elegibles para operaciones.


## Hallazgos DAO confirmados en revisión de implementación

La lectura de las implementaciones actuales en `GestionProDao.kt` confirma que el problema no se limita a los filtros Compose:

1. `registerSupplierPayment` comprueba existencia/actividad de la cuenta, pero aplica el importe con `purchase.totalCents` y `purchase.paidCents` sin comprobar la moneda de la compra frente a la cuenta bancaria. Después escribe el mismo `amountCents` en el pago y en el ledger de la cuenta.
2. `registerPayment` debe auditarse con el mismo criterio para venta/cobro; la cuenta no prueba la moneda del documento.
3. `registerServicePayment` compara el importe directamente con `ServiceChargeEntity.amountCents` y registra el mismo número en el ledger bancario. No tiene campos para moneda del cargo y moneda de liquidación.
4. `recordBankAccountTransfer` exige monedas iguales entre cuentas bancarias y que Caja↔Banco coincida con `cashCurrency`, actualmente la moneda principal. No se debe retirar esa defensa: para caja DOP y USD hacen falta saldos/ledgers de caja independientes.
5. Existe otro método `recordCashBankTransfer` que solo valida dirección, importe y fecha antes de insertar; `insertCashBankTransfer` también permite inserción directa. Antes de ampliar el flujo, consolidar las rutas bajo un método transaccional validado y comprobar que ningún wrapper alternativo eluda las reglas.
6. `BankAccountMovementEntity.amountCents` es un importe firmado sin moneda explícita. Heredar la moneda de la cuenta solo es seguro después de validar en la misma transacción la moneda del documento de origen o la conversión explícita.

### Requisitos adicionales de aceptación DAO

- Compra DOP desde cuenta DOP: aceptar con documento, pago y ledger coherentes.
- Compra DOP desde cuenta USD sin conversión: rechazar toda la transacción, sin pago, movimiento ni cambio de saldo.
- Compra DOP desde cuenta USD con conversión: guardar importe USD debitado, importe DOP aplicado, tasa, fecha, fuente y redondeo; la deuda disminuye solo por el equivalente DOP validado.
- Repetir los escenarios para ventas/cobros y cargos/pagos de servicios.
- Probar llamadas directas a métodos públicos de inserción y wrappers alternativos.
- Caja DOP y caja USD deben tener saldos independientes. Transferencias normales solo entre extremos de igual moneda; cambio de moneda requiere dos patas enlazadas y conversión explícita.

## Compatibilidad de versión: cadena real en PR #38

La rama base de PR #38 declara `GestionProDatabase.version = 40` y su `registeredMigrations()` termina en `MIGRATION_39_40`; no incluye la migración 40→41 de PR #37. Cualquier rama que combine ambas funcionalidades debe partir de la implementación Room v41 de PR #37, añadir `MIGRATION_41_42` y registrar la cadena completa. No basta con cambiar el número de versión ni añadir v42 sobre la clase de base v40.
