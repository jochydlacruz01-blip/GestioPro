# Enterprise — inventario inicial de persistencia

**Rama:** `enterprise-development`  
**Base de inspección:** código existente en esta rama, commit previo a este inventario.  
**Uso:** mapa de trabajo para el diseño multiempresa; no representa una migración implementada.

## Resumen cuantitativo

- Room schema actual: **versión 28**.
- Entidades/tablas declaradas: **23**.
- Anotaciones `@Query` encontradas en el DAO: **143**.
- Migraciones declaradas: **27**, desde 1→2 hasta 27→28.
- La cadena contiene migraciones individuales para las versiones 1 a 28; se debe conservar y probar completa.

Los conteos son un inventario estático del código inspeccionado. No sustituyen una revisión semántica de cada consulta ni la ejecución de pruebas.

## Inventario de tablas

| Área | Tabla | Entidad | Consideración de aislamiento |
|---|---|---|---|
| CRM | `customers` | CustomerEntity | Pertenece a empresa; alcance por sucursal según operación. Documento único debe dejar de ser global si se comparte DB entre empresas. |
| Catálogo | `products` | ProductEntity | Catálogo de empresa; decidir si catálogo se comparte entre sucursales y cómo se controla stock por sucursal. |
| Ventas | `sales` | SaleEntity | Empresa y sucursal obligatorias; conservar relación con cliente dentro del mismo tenant. |
| Ventas | `sale_lines` | SaleLineEntity | Hereda alcance de venta y debe validar que producto pertenezca a la misma empresa. |
| Cobros | `payments` | PaymentEntity | Hereda empresa/sucursal de la venta; idempotencia y referencia externa deben quedar dentro del ámbito correcto. |
| Proveedores | `suppliers` | SupplierEntity | Pertenece a empresa; documento no debe imponer unicidad entre empresas no relacionadas. |
| Compras | `purchases` | PurchaseEntity | Empresa y sucursal; proveedor del mismo tenant. |
| Compras | `purchase_lines` | PurchaseLineEntity | Hereda compra; producto debe pertenecer al mismo tenant. |
| Pagos | `supplier_payments` | SupplierPaymentEntity | Hereda compra y su alcance. |
| Saldos iniciales | `customer_opening_balance_payments` | CustomerOpeningBalancePaymentEntity | Asociar empresa y validar cliente; reversos dentro del mismo tenant. |
| Saldos iniciales | `supplier_opening_balance_payments` | SupplierOpeningBalancePaymentEntity | Asociar empresa y validar proveedor; reversos dentro del mismo tenant. |
| Inventario | `stock_movements` | StockMovementEntity | Empresa y sucursal del inventario; origen y producto deben compartir alcance. |
| Devoluciones | `sales_returns` | SaleReturnEntity | Hereda venta; autorización y auditoría obligatorias. |
| Devoluciones | `sale_return_lines` | SaleReturnLineEntity | Hereda devolución; producto y línea deben corresponder a la misma venta/empresa. |
| Devoluciones | `purchase_returns` | PurchaseReturnEntity | Hereda compra; proveedor y sucursal coherentes. |
| Devoluciones | `purchase_return_lines` | PurchaseReturnLineEntity | Hereda devolución; producto y línea deben corresponder a la compra. |
| Cierres | `period_closings` | PeriodClosingEntity | Empresa y alcance de sucursal o consolidado deben quedar explícitos; evitar colisión global por mes. |
| Caja | `cash_opening_balances` | CashOpeningBalanceEntity | Empresa y caja/sucursal; apertura única por caja y período según reglas. |
| Bancos | `bank_opening_balances` | BankOpeningBalanceEntity | Empresa y cuenta bancaria; nunca compartir saldos entre tenants. |
| Gastos | `expenses` | ExpenseEntity | Empresa y sucursal; pagos y reportes con alcance. |
| Producción | `production_batches` | ProductionBatchEntity | Empresa y ubicación/sucursal de producción; lotes trazables. |
| Producción | `production_consumptions` | ProductionConsumptionEntity | Hereda lote; insumos y movimientos deben pertenecer a la misma empresa. |
| Catálogo | `product_barcodes` | ProductBarcodeEntity | Empresa y producto; definir unicidad de código por tenant, no global entre clientes del sistema. |

## Riesgos transversales detectados

1. **Consultas:** 143 anotaciones `@Query` implican una revisión sistemática. Añadir una columna a las entidades no aísla los datos si las consultas no filtran por tenant.
2. **Claves foráneas:** las relaciones actuales usan IDs de entidades. La migración deberá impedir relaciones cruzadas entre empresas incluso cuando un ID exista en otra empresa.
3. **Índices únicos:** índices como documento, SKU, referencias externas y cierres mensuales requieren decidir si la unicidad es global o compuesta por empresa/sucursal.
4. **Transacciones:** operaciones que guardan venta, líneas, pagos y movimientos de stock deben validar un solo contexto empresarial antes de escribir.
5. **Informes y exportaciones:** reportes agregados, CSV/PDF y respaldos deben filtrar y declarar el alcance de empresa/sucursal.
6. **Preferencias:** el perfil singular en SharedPreferences no puede representar de forma segura varias empresas y sus configuraciones.
7. **Restauración:** un respaldo debe identificar su tenant y destino; restaurar un respaldo de otra empresa no puede sobrescribir el contexto activo por accidente.
8. **Datos derivados:** cierres, pronósticos, saldos y totales deben calcularse dentro del mismo ámbito empresarial.

## Trabajo pendiente antes de la migración

- Clasificar las 143 consultas por tabla, operación y alcance.
- Identificar consultas que unen tablas y validar coherencia de tenant en ambos lados.
- Inventariar todas las transacciones DAO y rutas de escritura.
- Mapear relaciones y reglas de unicidad actuales.
- Definir qué datos son de empresa, de sucursal, compartidos entre sucursales o globales del sistema.
- Diseñar pruebas negativas automatizadas: tenant A nunca lee, modifica, exporta ni restaura datos del tenant B.
- Proponer una migración con datos históricos asignados a una empresa inicial sin pérdida ni exposición.

**No se ha modificado el esquema, las entidades ni el DAO.** La implementación multiempresa queda bloqueada hasta cerrar esta clasificación y validar la estrategia de migración.
