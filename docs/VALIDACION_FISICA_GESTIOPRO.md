# Validación física de GestiónPro

Esta lista se ejecuta en un teléfono o tableta Android real. **No sustituirla por una prueba de emulador.** CI ejecuta pruebas unitarias y la suite instrumentada en un emulador Android 15; esas ejecuciones no sustituyen la certificación física.

## Preparación

1. Descargar el artefacto `gestiopro-android-debug` de una ejecución CI exitosa de la rama `playstore-production`.
2. Instalarlo en un dispositivo de prueba con Android 8.0 o posterior.
3. Confirmar que la aplicación abre sin conexión a Internet.
4. Antes de probar restauración o migración, guardar una copia de los datos que no se puedan perder.
5. Registrar versión de Android, modelo, versión de GestiónPro y resultado de cada caso.

## Seguridad y cifrado local (prioridad crítica)

Estos casos son obligatorios antes de aprobar la prioridad 1. Ejecutarlos con una copia de prueba y conservar la base original intacta.

| ID | Prueba | Resultado esperado |
|---|---|---|
| SEC-01 | Actualizar una instalación que ya contiene clientes, productos, ventas, compras, pagos, devoluciones y cierres | La base se migra a SQLCipher; todos los registros y relaciones permanecen; Room abre con esquema 26 |
| SEC-02 | Inspeccionar el archivo local de base de datos después de la migración | No comienza con la cabecera SQLite en texto plano; abrirlo sin clave falla; la aplicación lo abre con su clave local |
| SEC-03 | Cerrar y volver a abrir la aplicación con bloqueo de pantalla configurado | Se solicita credencial del dispositivo o biometría antes de mostrar información del negocio |
| SEC-04 | Cambiar entre primer plano y segundo plano y volver a la aplicación | Se vuelve a exigir autenticación; no se muestra contenido antes del desbloqueo |
| SEC-05 | Exportar un respaldo y restaurarlo en el mismo dispositivo | La contraseña del respaldo se valida; datos, fotos, perfil, versión 26 y relaciones permanecen |
| SEC-06 | Restaurar un respaldo en un segundo dispositivo de prueba | La copia se cifra con la clave local del segundo dispositivo y abre sin depender del Keystore del primero |
| SEC-07 | Interrumpir una restauración antes de instalar la base nueva y volver a abrir la aplicación | Se recuperan la base y fotografías anteriores; no se crea una base vacía |
| SEC-08 | Interrumpir la restauración después de instalar la base nueva y volver a abrir la aplicación | Se completa la restauración confirmada y se recuperan fotos y perfil correspondientes |
| SEC-09 | Introducir una contraseña de respaldo incorrecta o un archivo alterado | Se rechaza la copia; la base y las fotos actuales permanecen intactas |
| SEC-10 | Reiniciar el dispositivo y abrir GestiónPro sin conexión | Android Keystore permite abrir la base local y todos los registros siguen disponibles |

La migración debe conservar expresamente `user_version` y `application_id` de SQLite. No borrar la instalación anterior ni los respaldos hasta completar SEC-01 a SEC-05.

## Casos de aceptación

| ID | Prueba | Resultado esperado |
|---|---|---|
| DB-01 | Importar una copia de seguridad de esquema 8 o anterior | Room ejecuta las migraciones disponibles hasta esquema 26; integridad, tablas y claves foráneas válidas |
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

## Evidencia física comunicada por el usuario

Estos resultados se registran como pruebas realizadas por el usuario; no se infiere el dispositivo cuando no fue especificado.

| Prueba | Resultado comunicado | Alcance que queda pendiente |
|---|---|---|
| Restauración de respaldo antiguo real | Aprobada: el usuario confirmó que restauró los datos del respaldo antiguo | No asumir que cubre todos los formatos históricos ni la restauración en un segundo dispositivo |
| Rotación de pantalla y conservación del estado | Correcta: el usuario indicó que la rotación funciona como esperaba | Mantener regresión automatizada y probar formularios/módulos restantes |
| Xiaomi 15 Pro | Instalación y arranque inicial correctos según el usuario | Auditoría funcional completa en ese hardware y pruebas de escenarios extremos |
| Mensajes de WhatsApp | Funcionamiento confirmado por el usuario | Mantener regresión; revisar por separado los distintos tipos de mensajes |

No convertir estas confirmaciones en aprobación de casos de seguridad, integridad de base de datos o reportes que no se hayan probado expresamente.

## Estado

Las pruebas unitarias, Android Lint, compilación Debug y suite instrumentada se ejecutan en CI. En la ejecución de referencia del 9 de diciembre de 2026 se completaron 118 pruebas instrumentadas en emulador Android 15, sin fallos ni omisiones. Esto valida la suite automatizada, pero no sustituye las comprobaciones físicas del dispositivo. Los casos SEC-01 a SEC-10 siguen pendientes de certificación física salvo aquellos que el usuario haya confirmado expresamente como realizados; registrar cada resultado y dispositivo antes de cambiar su estado. El APK Debug de CI es solo para pruebas internas; no es un APK de distribución firmado.
