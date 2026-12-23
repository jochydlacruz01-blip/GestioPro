# Auditoría de reconstrucciones históricas Room (v8–v25)

Estado: investigación en curso. Este documento registra evidencia de código histórico; no certifica todavía DDL ejecutable ni migraciones instrumentadas.

## Checkpoints examinados

| Room | Commit histórico |
|---|---|
| v8 | `204befcdf33d87da0a9ee4bb7bc2fa8bc3f93799` |
| v10 | `975610f898a902d59409222d2c6c5b7fe6fdb83d` |
| v12 | `9138f2ba8f2cdb711c54814b452621354aedd496` |
| v15 | `73e1efbc9e0b02e6a83cf58252abc09fbc74ecbd` |
| v19 | `7eca4059a5d6147eb528ae3f284ad4cc5fb90c22` |
| v23 | `2cbbdffea85759d4c9b39b73c09366ecdf7919d0` |
| v24 | `e719b744c420c7c22582166ff4b76848b83f201a` |
| v25 | `27981561ac75ddb86a349212aa46d5c98353b9aa` |

Los ocho checkpoints tienen `exportSchema = false`; no hay snapshots JSON Room contemporáneos. Los SQL que se preparen deben etiquetarse como reconstrucciones, no como exportaciones oficiales del compilador.

## Conteos preliminares extraídos de anotaciones Kotlin

| Versión | Tablas | Columnas | Índices anotados | FKs anotadas |
|---|---:|---:|---:|---:|
| v8 | 14 | 115 | 32 | 12 |
| v10 | 14 | 118 | 32 | 12 |
| v12 | 14 | 121 | 32 | 12 |
| v15 | 16 | 135 | 37 | 16 |
| v19 | 17 | 146 | 38 | 16 |
| v23 | 20 | 171 | 44 | 19 |
| v24 | 22 | 185 | 50 | 21 |
| v25 | 22 | 187 | 52 | 21 |

Son conteos de anotaciones, no sustituyen a `sqlite_master` ni a `PRAGMA table_info`, `index_list`, `index_xinfo` y `foreign_key_list` de una base ejecutada.

## Cambios de esquema confirmados en migraciones

- v8→v9: `period_closings.refundsTotalCents INTEGER NOT NULL DEFAULT 0`.
- v9→v10: `expenses.voidedAt TEXT`, `expenses.voidReason TEXT`.
- v10→v11: `products.leadTimeDays` y `safetyStockDays`, INTEGER NOT NULL DEFAULT 7.
- v11→v12: `products.description TEXT NOT NULL DEFAULT ''`.
- v12→v13: `products.supplierId TEXT` y creación de `index_products_supplierId`.
- v13→v14: tablas `purchase_returns` y `purchase_return_lines`, claves foráneas e índices.
- v14→v15: `period_closings.supplierRefundsCents INTEGER NOT NULL DEFAULT 0`.
- v15→v16: `stock_movements.costBeforeCents` y `costAfterCents`, nullable.
- v16→v17: `paymentMethod` en `payments` y `supplier_payments`, NOT NULL DEFAULT 'Sin clasificar'.
- v17→v18: `paymentMethod` en `sales_returns` y `purchase_returns`, NOT NULL DEFAULT 'Sin clasificar'.
- v18→v19: `cash_opening_balances` e índice compuesto por fecha y creación.
- v19→v20: `production_batches`, `production_consumptions`, relaciones e índices.
- v20→v21: `production_batches.additionalCostCents INTEGER NOT NULL DEFAULT 0`.
- v21→v22: saldos iniciales y fechas en clientes/proveedores.
- v22→v23: `bank_opening_balances` e índice compuesto por fecha y creación.
- v23→v24: libros de pagos de saldos iniciales de clientes y proveedores.
- v24→v25: `reversalOfPaymentId TEXT` nullable e índice único en cada libro de pagos.

## Discrepancia D-001 — Migración 24→25 declarada pero no registrada

Evidencia en commit `27981561ac75ddb86a349212aa46d5c98353b9aa`:

1. Existe `MIGRATION_24_25`, que añade `reversalOfPaymentId` a `customer_opening_balance_payments` y `supplier_opening_balance_payments`, y crea dos índices únicos.
2. La anotación `@Database` declara versión 25 y las entidades v25 incluyen esas columnas e índices.
3. Tanto `migrateBackupFile()` como `getInstance()` registran migraciones solamente hasta `MIGRATION_23_24`; no incluyen `MIGRATION_24_25`.

Impacto potencial: una base Room v24 abierta mediante cualquiera de esos builders no tiene ruta registrada hasta v25 y puede fallar con migración no encontrada.

Estado: discrepancia de registro confirmada por inspección estática del checkpoint; falta reproducirla con Room runtime y una base v24 aislada. No se modificó código productivo ni compatibilidad.

## Próximos pasos obligatorios

1. Reconstruir ocho DDL completos, distinguiendo SQL base, SQL acumulado de migraciones y esquema esperado por entidades.
2. Compilar/ejecutar el Room compiler de cada revisión si su build histórico lo permite. Si no, documentar qué metadatos fueron inferidos.
3. Crear bases de origen aisladas y ejecutar las migraciones con el builder histórico exacto. Comparar PRAGMA y registrar diferencias.
4. Preparar ocho conjuntos centinela con relaciones válidas y montos exactos.
5. No aprobar una versión hasta verificar integridad SQLite, FKs, columnas, defaults, índices, conteos y sumas centinela.

## Seguridad

- Rama: `audit/historical-room-schemas-v8-v25`.
- Base: `integration/primordiasyn-release-candidate`, commit `f11217ea7b16b8cf414b2466eae29f5b0ceb6c02`.
- No se modificó `main`, `playstore-production` ni el código funcional de la aplicación.


## Comprobación adicional de registro de migraciones

Se recorrieron los builders históricos de los ocho checkpoints y se comparó la cadena de migraciones declaradas con la versión `@Database`:

| Checkpoint | Versión declarada | `getInstance()` | `migrateBackupFile()` |
|---|---:|---|---|
| v8 | 8 | cadena 1→2…7→8 completa | método no existe en este checkpoint |
| v10 | 10 | cadena 1→2…9→10 completa | cadena completa |
| v12 | 12 | cadena 1→2…11→12 completa | cadena completa |
| v15 | 15 | cadena 1→2…14→15 completa | cadena completa |
| v19 | 19 | cadena 1→2…18→19 completa | cadena completa |
| v23 | 23 | cadena 1→2…22→23 completa | cadena completa |
| v24 | 24 | cadena 1→2…23→24 completa | cadena completa |
| v25 | 25 | falta 24→25 | falta 24→25 |

La ausencia en v25 afecta los dos builders inspeccionados. Esta comprobación es estática; todavía debe añadirse una prueba Room runtime que abra un archivo v24 con cada builder y demuestre el fallo/reparación de la ruta.

