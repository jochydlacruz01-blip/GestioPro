# Enterprise: alcance de datos por empresa y sucursal

Estado: análisis de arquitectura; no constituye implementación de aislamiento.

## Objetivo

Definir el ámbito lógico de cada entidad antes de cambiar Room. En Enterprise, toda lectura o escritura de datos de negocio deberá ejecutarse dentro de un contexto autenticado que identifique empresa (tenant) y, cuando corresponda, sucursal. El cliente Android no será la autoridad final para permisos ni para el aislamiento remoto.

## Inventario técnico verificado en enterprise-development

- Room schema: versión 28.
- Entidades Room declaradas: 23.
- DAO: 143 anotaciones `@Query` detectadas en el archivo actual.
- Anotaciones `@Transaction`: 31.
- Anotaciones `@Insert`: 23.
- El DAO y el esquema siguen siendo los de la edición local; todavía no existe aislamiento multiempresa.
- El perfil del negocio se almacena en preferencias locales singulares. El respaldo incluye el perfil, por lo que el alcance del respaldo/restauración deberá hacerse explícito al introducir varias empresas.

Los conteos son una fotografía del código de esta rama y deberán recalcularse automáticamente al terminar la auditoría estática del DAO; no equivalen a métodos de negocio ni a transacciones independientes.

## Matriz preliminar de alcance

| Entidad / tabla | Ámbito propuesto | Motivo y controles necesarios |
|---|---|---|
| CustomerEntity / customers | Empresa | Clientes normalmente pertenecen al negocio. Si se habilita una agenda compartida entre sucursales, será una relación explícita, no un cruce implícito. |
| SupplierEntity / suppliers | Empresa | Proveedor y sus saldos son del negocio; acceso por sucursal se controla mediante operaciones y permisos. |
| ProductEntity / products | Empresa, con política de disponibilidad por sucursal | Catálogo común; existencias, reservas y costos pueden variar por sucursal. No usar un único stock global si se requiere operación multi-sucursal. |
| ProductBarcodeEntity / product_barcodes | Empresa (dependiente de producto) | El código debe resolver un producto dentro del tenant; unicidad global o por tenant debe decidirse con reglas de negocio. |
| SaleEntity / sales | Sucursal | Venta, caja, fecha operativa y responsable corresponden a una sucursal. |
| SaleLineEntity / sale_lines | Hereda sucursal/empresa de la venta | Validar que venta y producto pertenezcan al mismo tenant y que el producto esté disponible en la sucursal. |
| PaymentEntity / payments | Sucursal, hereda de venta | Cobro no puede asociarse a una venta de otra empresa o sucursal sin permiso explícito. |
| SaleReturnEntity / sales_returns | Sucursal, hereda de venta original | Devolución debe validar venta original, sucursal y tenant. |
| SaleReturnLineEntity / sale_return_lines | Hereda de devolución | Validar coherencia con línea de venta original y producto. |
| PurchaseEntity / purchases | Sucursal | Recepción, costo y cuentas por pagar se registran en una ubicación operativa. |
| PurchaseLineEntity / purchase_lines | Hereda de compra | Producto y compra deben compartir tenant; recepción afecta inventario de la sucursal. |
| SupplierPaymentEntity / supplier_payments | Sucursal, hereda de compra o cuenta del proveedor | Un pago no puede reducir obligaciones de otro tenant. Definir pagos centralizados de tesorería. |
| PurchaseReturnEntity / purchase_returns | Sucursal, hereda de compra original | Debe vincularse a compra/proveedor/ubicación válidos. |
| PurchaseReturnLineEntity / purchase_return_lines | Hereda de devolución | Mantener vínculo y consistencia de inventario. |
| StockMovementEntity / stock_movements | Sucursal | Todo movimiento físico tiene ubicación; referencia y origen deben ser del mismo tenant. |
| ProductionBatchEntity / production_batches | Sucursal | Producción consume y genera inventario en una ubicación definida. |
| ProductionConsumptionEntity / production_consumptions | Hereda de lote de producción | Validar que lote e insumos sean del mismo tenant y sucursal. |
| ExpenseEntity / expenses | Sucursal, con opción de gasto corporativo | Definir categoría corporativa y distribución entre sucursales antes de permitir gasto central. |
| CashOpeningBalanceEntity / cash_opening_balances | Sucursal y caja | Saldo inicial no puede compartirse entre cajas/sucursales. |
| BankOpeningBalanceEntity / bank_opening_balances | Empresa o cuenta bancaria corporativa, con asignación explícita | Una cuenta puede ser central o asignada; no asumir una cuenta por sucursal. |
| PeriodClosingEntity / period_closings | Sucursal y período | Cierre debe congelar un alcance inequívoco y ser inmutable/auditable. |

## Decisiones que requieren definición antes de migrar

1. **Catálogo compartido vs. inventario por sucursal:** propuesta: catálogo de productos a nivel empresa y existencias/costos por sucursal en una entidad de inventario separada. La tabla actual mezcla atributos de catálogo y stock, por lo que no debe agregarse simplemente `branchId` sin rediseño.
2. **Clientes y proveedores compartidos:** propuesta: propiedad a nivel empresa, con controles de visibilidad y sucursal de origen en cada operación.
3. **Tesorería:** definir cajas por sucursal y cuentas bancarias corporativas/asignadas; distinguir transferencias entre sucursales de ingresos/egresos externos.
4. **Gastos corporativos:** definir si se permiten y cómo se distribuyen en reportes.
5. **Identificadores y unicidad:** claves primarias UUID globales; restricciones de negocio como documento, SKU y código de barras deben revisarse para unicidad por tenant y, si aplica, sucursal.
6. **Operaciones centrales:** establecer permisos y trazabilidad para compras, pagos, depósitos y cierres hechos desde administración central.

## Reglas obligatorias de integridad

- Toda fila de negocio debe poder resolverse a un tenant sin depender de joins ambiguos.
- Toda operación de sucursal debe validar `tenantId` y `branchId` en cada entidad relacionada.
- Las claves foráneas deben impedir relaciones entre tenants; cuando SQLite/Room no permita expresar toda la regla, se reforzará con claves compuestas y validación transaccional.
- Las consultas agregadas, informes, exportaciones, búsquedas, conteos y dashboards deben recibir un contexto de alcance explícito.
- Las escrituras financieras y de inventario deben comprobar permisos y pertenencia antes de insertar o modificar datos.
- Los respaldos deberán declarar si abarcan una empresa completa o una sucursal; la restauración no podrá sobrescribir ni mezclar datos de otra empresa.
- Los eventos de sincronización deberán ser idempotentes y conservar tenant, sucursal, dispositivo, actor y clave de operación.
- El backend deberá volver a validar identidad, membresía, permisos y alcance; un filtro enviado por el cliente no es autorización.

## Plan de auditoría DAO pendiente

1. Catalogar cada consulta por tablas leídas, filtros temporales, joins, agregaciones y alcance requerido.
2. Catalogar cada método de escritura y transacción por entidades afectadas, relaciones y validaciones previas.
3. Marcar consultas sin contexto de tenant/sucursal, incluidas las subconsultas y consultas indirectas.
4. Revisar consultas de dashboard, caja, reportes, aging, cierres, exportaciones y búsquedas por código de barras.
5. Diseñar pruebas negativas: usuario de empresa A no puede leer, modificar, exportar ni inferir datos de empresa B; sucursal A no puede acceder a datos restringidos de sucursal B.
6. Diseñar migración desde schema 28 con datos existentes asignados a una empresa y sucursal inicial, sin pérdida ni cambio de totales.

## Límite de esta etapa

No se modificaron entidades, DAO, migraciones, cálculos, autenticación, preferencias, respaldos ni pantallas. No se ha declarado multiempresa listo. La matriz es una propuesta de dominio que debe validarse antes de implementar el nuevo esquema.
