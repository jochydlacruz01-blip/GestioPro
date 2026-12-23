# Ventas unificadas de productos y servicios — PrimordiaSyn

Estado: decisión funcional corregida; especificación para implementación y migración. La agenda NO es un módulo de cobro.

## Decisión funcional obligatoria

PrimordiaSyn tendrá un solo módulo de Ventas y un solo encabezado de factura/cuenta por cobrar/cobros para:
- productos del inventario;
- servicios del catálogo;
- combinaciones de productos y servicios en una misma factura.

Ejemplo: un cliente compra champú y recibe lavado de cabello. Ambos conceptos aparecen en la misma factura, se suman en un único total y se cobran juntos o con pagos parciales. No se crea una venta por producto y otra por servicio.

La Agenda solo almacena y organiza citas: cliente, servicio previsto, fecha, hora, duración, precio acordado, estado y notas. Crear, confirmar, completar o cancelar una cita no crea por sí solo una venta, un cargo, un cobro ni un movimiento de caja/banco. Cuando corresponda cobrar, el usuario inicia una venta desde Ventas; podrá abrirla desde la cita con cliente y servicio precargados, pero siempre deberá revisar y confirmar la factura en Ventas.

## Modelo de operación

### Carrito y factura única

El carrito admite dos tipos de línea:
1. PRODUCT: producto real del inventario, con productoId, descripción/precio/costo capturados y cantidad.
2. SERVICE: servicio del catálogo o concepto puntual, con serviceId opcional y snapshot de descripción, precio, costo conocido opcional y cantidad/duración aplicable.

Las líneas de servicio no se insertan en sale_lines ni requieren un ProductEntity ficticio. Para minimizar riesgo y conservar la FK actual de sale_lines, se propone una tabla complementaria sale_service_lines ligada al mismo saleId. La cabecera sales contiene el subtotal, descuento, delivery, total, pagos y saldo de toda la factura. El detalle de factura, impresión/WhatsApp, devoluciones y consultas deben combinar ambos tipos de línea en orden estable.

### Inventario y costos

- Solo las líneas PRODUCT validan disponibilidad y descuentan existencias.
- Las líneas SERVICE nunca generan movimientos de stock ni modifican productos.
- Los descuentos de factura se distribuyen de forma determinista entre líneas para reportar ingresos netos sin duplicar importes.
- El costo histórico de un servicio es nullable. NULL significa desconocido; nunca se convierte silenciosamente en cero ni se declara utilidad confiable cuando falte.
- Un servicio puede venderse sin cita y una cita puede no terminar en venta.

### Cobros y contabilidad

- Solo existe una cabecera sales y un ledger payments por factura.
- Efectivo, transferencia, otros métodos admitidos, pagos mixtos, abonos, reversos y saldo pendiente siguen el flujo ya usado por Ventas.
- Los cobros de servicios no se insertan en service_payments para operaciones nuevas.
- La caja, banco, cuentas por cobrar, ventas del día, movimientos, estado de cuenta, reportes, cierres y exportaciones leen la factura unificada una sola vez.
- Los informes distinguen ingreso por venta (devengado) de cobros (flujo de caja); nunca suman ambos como si fueran dos ingresos.
- Anular o devolver una factura debe conservar el comportamiento existente para productos y resolver también las líneas de servicio, sin devolver stock por estas últimas.

## Compatibilidad y migración desde el esquema 31

La versión actual tiene sale_lines con FK obligatoria a products y un ledger separado service_charges/service_payments. No se debe forzar un servicio dentro de sale_lines ni continuar creando cargos paralelos para operaciones nuevas.

La siguiente migración de Room (propuesta v32) debe:
1. Crear sale_service_lines con FK a sales, serviceId nullable sin FK restrictiva, descripción y precio/costo históricos, cantidad, total y una referencia única nullable al cargo legado migrado.
2. Migrar cada service_charge no anulado a una factura histórica identificable e idempotente y a una línea de servicio, conservando fecha, cliente, descripción, importe y costo conocido/desconocido.
3. Migrar pagos y reversos legados al ledger payments de esa factura, preservando fechas, método, importes netos e historial. No duplicar movimientos de caja/banco ni permitir que el cargo legado siga sumándose por separado después de migrarse.
4. Conservar las tablas antiguas y sus filas como fuente de auditoría/compatibilidad; marcar o identificar de forma inequívoca los registros ya migrados. Los cargos anulados permanecen como histórico y no generan ventas activas.
5. Asegurar que la migración sea transaccional, repetible/idempotente en pruebas, compatible con backup/restore v31 y que no modifique cierres mensuales históricos.
6. Actualizar validación de backups, esquema exportado y pruebas de migración/round-trip.

No ejecutar una migración destructiva ni borrar service_charges/service_payments. Antes de activar la migración, demostrar con fixtures que totales, saldos, métodos, reversos, caja, banco y antigüedad de cuentas por cobrar coinciden antes y después.

## Superficies que deben cambiar coordinadamente

- Entities + GestionProDatabase: nueva entidad y migración 31→32.
- MultiItemTransactionEditor: selector/búsqueda de productos y servicios, carrito tipado persistible tras recreación, accesos rápidos y detalle mixto.
- Venta/DAO: validar ambos tipos; descontar stock únicamente de productos; crear cabecera, líneas de ambos tipos y pago inicial en una sola transacción.
- Factura/WhatsApp/historial: mostrar ambas clases de línea con cantidades, precios, descuentos y total correcto.
- Caja, banco, movimientos, ventas del día, cuentas por cobrar, estados de cuenta, periodProfit, cierres, reportes CSV/PDF y eventos recientes: una sola contabilización de la factura.
- AgendaScreen: eliminar el flujo de crear cargo/cobrar directamente. Mantener gestión de citas y ofrecer acceso a Ventas con datos precargados, sin guardar una venta automáticamente.
- Devoluciones/anulaciones: devolver inventario solo por las líneas de producto; conservar resolución y auditoría de líneas de servicio.
- Backup/restore: conservar el nuevo detalle y todos los registros legados.

## Pruebas de aceptación

1. Solo productos: resultados idénticos a la venta actual, incluyendo stock, pagos, caja, banco, factura y devoluciones.
2. Solo servicios: una factura en historial de ventas; cero cambios de inventario; pagos y saldos en los ledgers habituales.
3. Factura mixta: producto + servicio en una sola factura, subtotal/desc. total correcto y un solo cobro.
4. Pagos mixtos/abonos/reversos: caja y banco reflejan únicamente los movimientos netos reales; no hay cobro duplicado.
5. Agenda: crear/confirmar/completar/cancelar una cita sin venta ni movimiento financiero; iniciar venta desde cita solo precarga el carrito.
6. Producto inactivo/stock insuficiente impide la línea de producto, pero no afecta líneas de servicio; servicio archivado no altera facturas históricas.
7. Descuento, delivery, moneda DOP/USD, redondeos, cantidades, costo NULL y utilidad no confiable.
8. Anulación y devolución mixta: stock solo se repone para productos y se preserva el historial.
9. Migración v31→v32, backup v31, backup/restore v32, idempotencia y cierres históricos intactos.
10. Reportes diarios/mensuales, caja, banco, cuentas por cobrar, estado del cliente, CSV/PDF y WhatsApp coinciden con la factura unificada.
11. Instrumented tests + CI completo; después, prueba física Xiaomi 15 Pro. CI no sustituye la prueba física.

## Secuencia segura

A. Implementar esquema v32, migración y pruebas de compatibilidad/ledger legado.
B. Implementar el carrito tipado y persistible, sin alterar el flujo de compras.
C. Implementar guardado transaccional y conectar cobros/stock.
D. Unificar facturas, reportes, cierres, caja/banco, exportaciones y agenda.
E. Ejecutar CI y revisión de APK/commit; entregar al usuario una versión identificada para prueba Xiaomi.

No declarar el módulo terminado hasta completar A–E. Mantener los cambios en demo-estable; no tocar main, playstore-production ni enterprise-development.


## Esquema v32 — base de factura unificada

Se incorpora `sale_service_lines`, detalle complementario vinculado a `sales`, para representar servicios en la misma factura sin `productId` ficticio ni movimiento de inventario. La migración 31→32 crea la tabla e índices; los registros legados `service_charges` y `service_payments` se conservan intactos en esta fase. La conversión de cargos históricos y la desactivación de su doble contabilización se implementarán solo junto con la actualización coordinada de todos los informes/ledgers y sus pruebas. `DatabaseTransfer` acepta respaldos v24–v32 y exige la nueva tabla/columnas únicamente en v32.
