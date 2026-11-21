# Plan técnico — GestiónPro Android APK

## Objetivo
Entregar una aplicación Android nativa en Kotlin/Jetpack Compose, junto con la versión web. No se considera terminado un simple contenedor WebView.

## Arquitectura objetivo
- Presentación: Jetpack Compose, navegación adaptada a móvil/tableta.
- Dominio: reglas puras de ventas, pagos, devoluciones, inventario y cierres.
- Persistencia local: Room/SQLite, con migraciones versionadas.
- Repositorios: separar UI, reglas y almacenamiento.
- Sincronización futura: API autenticada y sincronización idempotente; no compartir archivos locales ni exponer una base de datos directamente.
- Seguridad: almacenamiento de credenciales mediante Android Keystore, permisos por rol, bloqueo de sesión y respaldo protegido.

## Datos y precisión
- Importes monetarios en unidades menores enteras (centavos), nunca Double como fuente contable.
- Cantidades de inventario con escala definida por unidad de medida; validar fracciones antes de migrar.
- Cada pago, devolución y ajuste tendrá identificador, fecha, referencia y vínculo al documento original.
- No borrar movimientos financieros; usar reversos auditables.

## Migración desde la versión web
1. Identificar y versionar el formato JSON de respaldo actual.
2. Crear un importador con validación completa antes de escribir.
3. Importar en una transacción; si falla, revertir todo.
4. Comparar conteos y totales de productos, clientes, ventas, compras, pagos y devoluciones.
5. Conservar el JSON original como respaldo externo y no sobrescribirlo.
6. Rechazar archivos incompatibles con errores claros y sin pérdida parcial.

## Fases
- A0: proyecto nativo, dashboard visual y CI (en preparación).
- A1: modelo de dominio y pruebas de cálculo.
- A2: Room, entidades, DAO y migraciones.
- A3: importación segura de respaldos JSON.
- A4: ventas, compras, pagos y movimientos de inventario.
- A5: devoluciones, cierres, reportes y conciliación.
- A6: autenticación, roles, auditoría y respaldos.
- A7: sincronización multi-dispositivo.
- A8: firma release, pruebas en dispositivos físicos y preparación Play Store.

## Criterio de salida
La APK debug solo demuestra que el proyecto compila. La versión comercial requiere pruebas funcionales, pruebas de migración, seguridad, accesibilidad, pruebas en teléfonos/tabletas y firma release verificada.
