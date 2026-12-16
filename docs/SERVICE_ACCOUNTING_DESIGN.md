# Diseño de contabilidad para servicios y agenda

Estado: especificación técnica previa a la migración. No modifica todavía la base de datos ni el comportamiento de la aplicación.

## Objetivo y límites

Registrar servicios realmente realizados como operaciones financieras propias, sin convertirlos en productos, sin crear productos ficticios y sin descontar inventario. Una cita pendiente, confirmada o cancelada no es un ingreso. El ingreso se reconoce cuando se marca el servicio como realizado y se confirma un cargo. El efectivo/banco solo cambia cuando se registra un cobro real.

La implementación debe conservar las ventas y compras actuales sin alterar sus fórmulas ni su historial.

## Modelo de datos propuesto (Room schema 31)

### service_charges
- id TEXT PRIMARY KEY
- appointmentId TEXT NULL, referencia opcional a appointments(id), UNIQUE cuando no sea NULL para impedir dos cargos activos duplicados por la misma cita
- serviceId TEXT NULL, sin FK restrictiva para preservar el histórico aunque el catálogo se archive o cambie
- customerId TEXT NULL, FK customers(id) ON DELETE RESTRICT
- description TEXT NOT NULL, snapshot del nombre/alcance al realizarlo
- performedAt TEXT NOT NULL
- amountCents INTEGER NOT NULL CHECK(amountCents >= 0)
- costCents INTEGER NULL, snapshot de costo estimado conocido al realizarlo; NULL significa desconocido, no cero
- status TEXT NOT NULL (open, paid, partially_paid, voided)
- createdAt TEXT NOT NULL
- updatedAt TEXT NOT NULL

Índices: performedAt, customerId, status, appointmentId; índice único parcial para appointmentId no nulo.

### service_payments
- id TEXT PRIMARY KEY
- chargeId TEXT NOT NULL FK service_charges(id) ON DELETE RESTRICT
- amountCents INTEGER NOT NULL CHECK(amountCents > 0)
- paymentMethod TEXT NOT NULL
- paidAt TEXT NOT NULL
- note TEXT NOT NULL DEFAULT ''
- externalReference TEXT NULL
- reversedAt TEXT NULL
- reversalReason TEXT NULL

Índices: chargeId, paidAt; índice único parcial para externalReference no nulo si la semántica de referencias externas del proyecto confirma que es globalmente única.

Los cobros se conservan como ledger inmutable: un reverso no borra ni reescribe el importe original; marca la reversión y genera el movimiento inverso en los informes. La suma de cobros válidos nunca puede superar el saldo pendiente. Los cobros y actualización del estado del cargo deben ser una sola transacción.

## Reglas contables obligatorias

1. Cita creada/confirmada/cancelada: cero ingreso, cero cobro, cero movimiento de caja/banco.
2. Servicio realizado: crea un cargo con importe y costo históricos; no crea cobro.
3. Cobro parcial/total: reduce cuentas por cobrar; solo afecta caja si el método es efectivo/cash y banco si es transferencia/tarjeta u otro método bancario reconocido.
4. Reversión: revierte exactamente el cobro original, con el mismo método y fecha efectiva de reverso; no elimina la trazabilidad.
5. Anulación de cargo: solo se permite si el saldo y los cobros se han resuelto mediante reversos explícitos; no se permite borrar un cargo con movimientos.
6. Utilidad bruta: importe del servicio realizado menos costo histórico conocido. Si el costo es NULL, el reporte debe marcar utilidad no confiable; no debe asumir costo cero.
7. Moneda: todos los importes se almacenan en centavos de la moneda principal del negocio, igual que el ledger actual.
8. Mezclar servicio y producto en una venta futura requerirá líneas tipadas; no insertar un servicio en sale_lines ni inventar un ProductEntity.

## Superficies que deben actualizarse en conjunto

- GestionProDatabase: entidades Room, versión 31, MIGRATION_30_31 y cadena registrada.
- DatabaseTransfer: esquema máximo 31 y validación de tablas/columnas para respaldos v31; mantener restauración de v24-v30 mediante migraciones existentes.
- GestionProDao: alta de cargo, cobros y reversos transaccionales; cuentas por cobrar; periodReport, periodProfit, caja, banco, bankMovementsBetween, periodTransactionsPage, recentBusinessEvents y estados de cuenta del cliente.
- PeriodClosingEntity: snapshots separados para ingreso/cobros de servicios, saldo por cobrar de servicios y utilidad/costo fiable. Un cierre existente nunca se recalcula ni se modifica retroactivamente.
- ReportExport: CSV y PDF deben distinguir servicios realizados, cobros y reversos; evitar duplicar importes entre ingreso devengado y flujo de caja.
- AgendaScreen: acción explícita «Marcar realizado / generar cargo», mostrar el cargo y el saldo, y acceso a registrar abonos. No generar cargo automáticamente al crear o confirmar una cita.
- Navegación y permisos: respetar los interruptores de módulos; desactivar agenda/servicios no elimina ni oculta el historial financiero.

## Pruebas de aceptación antes de integrar

1. Migración 30→31 conserva todas las filas y valida índices/FK.
2. Restaurar backup v30 migra a v31; backup v31 se valida y restaura; backup v24 sigue el camino de migraciones soportado.
3. Crear cita no cambia ventas, ingresos, cobros, caja ni banco.
4. Completar servicio crea exactamente un cargo y no toca productos ni stock.
5. Cobro parcial, segundo abono y pago final producen saldos exactos; exceso es rechazado.
6. Reverso parcial/total restaura saldo y revierte caja/banco según el método original; doble reverso es rechazado.
7. Anulación no borra trazabilidad ni permite dejar cobros huérfanos.
8. Reporte de resultados separa ingreso devengado de cobros y marca costo desconocido como utilidad no confiable.
9. Cierre mensual captura los nuevos totales una sola vez; los cierres históricos permanecen idénticos.
10. CSV/PDF, movimientos bancarios, caja, transacciones recientes y estado de cuenta concuerdan con el ledger.
11. Desactivar módulos conserva citas, cargos, pagos y reportes.
12. Backup/restore round-trip conserva citas, cargos, pagos, reversos y cierres.

## Secuencia de implementación

Implementar primero entidades + migración + validación de backup y pruebas de migración/round-trip. Después operaciones transaccionales del DAO y pruebas de ledger. Luego informes, cierres y exportaciones. Finalmente conectar la agenda/UI. No publicar un cambio parcial en el que un cobro quede fuera de caja, banco o reportes.
