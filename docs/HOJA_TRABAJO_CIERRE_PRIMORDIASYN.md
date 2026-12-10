# Hoja maestra de trabajo — cierre de PrimordiaSyn

**Rama obligatoria:** `playstore-production`  
**Repositorio:** `jochydlacruz01-blip/GestioPro`  
**Regla:** esta hoja es el registro único de pendientes, correcciones, pruebas y evidencias. Actualizarla en cada lote de trabajo. No marcar como terminado sin evidencia reproducible.

## Estado de referencia

- Último commit revisado: `c159da695f59f1301d9c897cac1aba3ce79c19f8`.
- CI #881: **APROBADO** — build, pruebas unitarias, compilación de instrumentadas, Android Lint, APK Debug y pruebas instrumentadas en emulador Android 15.
- Artefactos CI #881: APK Debug, reportes unitarios y diagnósticos instrumentados.
- No equivale a certificación física completa ni a aprobación de publicación.
- Restricciones: no cambiar de rama, no tocar `main`, no publicar en Play Store, no borrar datos/respaldos ni sustituir la app de producción sin respaldo verificado y autorización específica.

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

## B. Pendientes de corrección y auditoría

| ID | Prioridad | Área | Trabajo requerido | Criterio de cierre |
|---|---|---|---|---|
| P0-01 | P0 | Idempotencia / duplicados | Revisar creación de ventas, compras, abonos, pagos, devoluciones y anulaciones cuando se generan IDs nuevos; evitar doble toque, reintento y concurrencia. | Operación repetida no duplica movimientos, saldos ni existencias; pruebas DAO/instrumentadas. |
| P0-02 | P0 | Integridad transaccional | Auditar atomicidad entre documento, pagos, ledger, inventario y CxC/CxP; no mostrar éxito si falla persistencia. | Fallo inducido deja datos íntegros y UI informa error; pruebas de rollback. |
| P0-03 | P0 | CxC / pagos | Verificar abonos, sobrepagos, pagos mixtos, cliente ocasional, nombres en historial, saldo y notas de crédito/devolución. | Saldos no negativos ni duplicados; historial y reportes concilian. |
| P0-04 | P0 | CxP / proveedores | Verificar abonos, anulaciones y clasificación de pago por efectivo/transferencia. | Saldo proveedor y caja/banco se actualizan una sola vez y por medio correcto. |
| P0-05 | P0 | Caja y bancos | Conciliar ventas contado, cobros de crédito, transferencias, depósitos, gastos, pagos a proveedores, saldo inicial y anulaciones. | Efectivo separado de banco; cada flujo aparece en el libro correcto y totaliza con el ledger. |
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
| CI-01 | Unit tests | **APROBADO en CI #881** |
| CI-02 | Compilación de instrumented tests | **APROBADO en CI #881** |
| CI-03 | Android Lint | **APROBADO en CI #881** |
| CI-04 | Ensamblado APK Debug | **APROBADO en CI #881** |
| CI-05 | Instrumentadas Android 15 | **APROBADO en CI #881** |
| CI-06 | Verificar que APK corresponde al commit probado y conservar hash/metadata del artefacto | **PENDIENTE de registro de hash** |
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

**Última actualización:** 2026-12-10 (UTC).