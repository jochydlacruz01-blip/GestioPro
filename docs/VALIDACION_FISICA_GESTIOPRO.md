# Validación física de GestiónPro

Esta lista se ejecuta en un teléfono o tableta Android real. **No sustituirla por una prueba de emulador.** La compilación de CI solo compila las pruebas instrumentadas; no las ejecuta.

## Preparación

1. Descargar el artefacto `gestiopro-android-debug` de una ejecución CI exitosa de la rama `playstore-production`.
2. Instalarlo en un dispositivo de prueba con Android 8.0 o posterior.
3. Confirmar que la aplicación abre sin conexión a Internet.
4. Antes de probar restauración o migración, guardar una copia de los datos que no se puedan perder.
5. Registrar versión de Android, modelo, versión de GestiónPro y resultado de cada caso.

## Casos de aceptación

| ID | Prueba | Resultado esperado |
|---|---|---|
| DB-01 | Importar una copia de seguridad de esquema 8 o anterior | Room ejecuta las migraciones hasta esquema 11; integridad, tablas y claves foráneas válidas |
| INV-01 | Crear producto con existencia inicial | Existencia correcta y movimiento `OPENING_BALANCE` en el historial |
| INV-02 | Ajustar inventario hacia arriba y hacia abajo | Existencia nunca negativa; cada ajuste deja movimiento con saldo anterior y posterior |
| INV-03 | Archivar un producto | No aparece en nuevas ventas ni compras; historial y devoluciones siguen accesibles |
| FC-01 | Configurar plazo de entrega y días de seguridad | Se guardan y se reflejan en el punto de pedido |
| FC-02 | Registrar ventas y devoluciones en fechas distintas | La demanda de 90 días resta solo devoluciones ocurridas dentro de esa ventana |
| SALE-01 | Venta contado y venta a crédito con varios productos | Totales, descuentos, existencias y saldo correctos |
| SALE-02 | Registrar abono parcial y luego intentar sobrepagar | Saldo disminuye; el sobrepago se rechaza; el historial conserva fecha e importe |
| RET-01 | Devolver producto en buen estado con reembolso | Se restaura inventario, se registra el reembolso y los reportes del mes lo descuentan |
| RET-02 | Devolver producto dañado | No se restaura inventario ni se recupera su costo en la utilidad bruta |
| BUY-01 | Compra a proveedor y abono parcial | Aumenta inventario, baja cuenta por pagar y aparece el historial del pago |
| BUY-02 | Anular compra sin pagos y con unidades disponibles | Se revierte inventario una sola vez y queda movimiento de auditoría |
| BUY-03 | Intentar anular compra después de vender las unidades | La anulación se bloquea y no modifica inventario |
| EXP-01 | Registrar y anular un gasto con motivo | Se conserva el gasto y el motivo; deja de sumar en reportes |
| CLOSE-01 | Cerrar un mes anterior todavía abierto | Se guarda un resumen inmutable con ventas netas, cobros, reembolsos, gastos y flujo neto |
| CLOSE-02 | Intentar registrar una operación en un mes cerrado | La operación retroactiva se rechaza |
| EXP-02 | Exportar reportes CSV y PDF | Ambos reflejan los mismos totales y el flujo neto incluye reembolsos |
| BK-01 | Exportar respaldo, crear operaciones y restaurarlo | La copia restaura datos, esquema y relaciones; si falla, la base anterior permanece |
| OFF-01 | Reiniciar la aplicación sin conexión | Los registros permanecen y los módulos siguen disponibles |

## Reglas de aprobación

- No aceptar saldos negativos, duplicación de pagos, duplicación de movimientos ni pérdida de registros.
- Comparar inventario antes y después de cada venta, compra, devolución y anulación.
- Comparar el CSV y el PDF con la pantalla del mismo período.
- Confirmar que un cierre anterior no cambia después de operar en un mes posterior.
- Guardar capturas y notas de cualquier diferencia; no marcar un caso como aprobado sin ejecutarlo.

## Estado

Las pruebas unitarias y la compilación de las pruebas instrumentadas se ejecutan en CI. La suite instrumentada está preparada para el dispositivo físico, pero no se considera ejecutada hasta realizar esta lista en hardware real. El APK Debug de CI es solo para pruebas internas; no es un APK de distribución firmado.
