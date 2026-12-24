# PrimordiaSyn — auditoría forense e integración controlada
Fecha: 2026-12-24

## Reglas
Auditoría exclusiva de PrimordiaSyn en `jochydlacruz01-blip/GestioPro`. No incorporar otros proyectos. No modificar directamente `main` ni `playstore-production`. Esta candidata no autoriza publicar. No alterar fórmulas contables ni históricos; no inferir monedas ni sumar monedas diferentes; toda conversión requiere tasa explícita y auditable.

## Topología Git
La rama histórica `integration/primordiasyn-release-candidate` diverge de `playstore-production`: comparación GitHub informa 769 commits exclusivos de integración y 10 exclusivos de producción. No fusionar esas historias ni forzar la rama histórica.

Se creó `integration/primordiasyn-release-candidate-2026-12-24` desde el SHA exacto de producción `24c5792dc271828c7ccf62ac4e0799f0a254ceca`. PR #37 y #39 fueron retargeteadas a esta rama candidata; ninguna fue fusionada.

## Estado de PRs

| PR | Evidencia | Decisión |
|---|---|---|
| #36 emblema/intro | CI verde, pero el diff no usa el PNG original aprobado, modifica los tonos del fondo y presenta riesgo de deformación/recorte en tabletas | No integrar; rehacer con PNG original, fondo exacto y QA responsive |
| #37 reversión Caja/Banco | Run `51652716900`, SHA `e4e3631e1898dd201f89fd31a9a9c40351b36a27`: build, instrumentadas y 16 KB SUCCESS; Room v41 exportado, commit de schemas omitido | Mantener abierta: hay hallazgos DAO/ledger y QA real pendientes |
| #38 fundación monetaria | Run `51624049965` verde; Room sigue v40 y no hay persistencia multimoneda completa en documentos/pagos/movimientos | No integrar; reconstruir sobre v41 y completar end-to-end |
| #39 visibilidad de cuentas | Run `51629710323` verde; prueba instrumentada para cuenta activa legacy sin número | Mantener abierta; QA UI/dispositivo y revisión de solapamiento con #37 |
| #40 selector buscable | Búsqueda por nombre/código/símbolo y acentos; hereda filtro de monedas compatibles con legacy de 2 decimales | No integrar aislada; no equivale a soporte multimoneda |
| #41 arquitectura | Solo documentación; detecta el conflicto v40/v41 y propone v41→v42 | Conservar y actualizar sobre schema v41 real |

## #37: hallazgos de integridad

### Corregidos/cubiertos en HEAD revisado
- El historial usa fin exclusivo del día posterior al rango seleccionado.
- Un ID bancario no resuelto se muestra como cuenta no disponible, no como Caja, y bloquea reversión.
- Hay pruebas instrumentadas de migración 40→41 con columna ausente y ya presente, integridad y claves foráneas.
- Reembolsos no clasificados exigen estado completed y usan refundCompletedAt dentro del período.

### Pendientes que impiden integrar
1. **Saldo bancario global:** `bankBalanceAt()` no incorpora `bank_account_opening_balances`, a diferencia del saldo por cuenta. Un único total tampoco puede sumar monedas distintas. Definir saldos por cuenta/moneda y separar legacy no asignado; no reescribir cierres históricos.
2. **Validación monetaria DAO:** cobros, pagos, servicios, abonos de saldos iniciales, gastos y reembolsos no validan transaccionalmente moneda del documento/movimiento frente a moneda de la cuenta. Los filtros Compose no son seguridad de datos.
3. **Idempotencia de abonos iniciales:** retries de cliente/proveedor no verifican de forma completa método, cuenta y movimiento bancario; pueden aceptar otra cuenta con la misma referencia.
4. **Idempotencia de reembolsos:** al reintentar reembolsos se valida cuenta, pero no necesariamente importe/signo, fecha, tipo y referencia completos; efectivo debe exigir ausencia de movimiento bancario.
5. **Idempotencia de reversas:** retries de cobros/pagos pueden validar la fila comercial sin reconciliar la reversa bancaria compensatoria exacta: cuenta, signo, importe, fecha, tipo, referencia y `reversalOfMovementId`.
6. **Retries de servicio/gastos:** no siempre se comparan todos los invariantes del movimiento; gasto por transferencia debe exigir movimiento y cuenta también en retry.
7. **Idempotencia de producción:** retry con el mismo `operationId` y producto nuevo compara solo parte del payload; faltan descripción, proveedor, lead time, safety stock y estado.
8. **Backup/restore:** falta round-trip completo de esquema actual con ventas/compras y líneas, pagos, devoluciones, inventario, producción, aperturas por cuenta, transferencias, gastos/anulaciones, cierres, consultas derivadas, perfil/fotos e integrity/foreign-key checks.
9. **Estado de cuenta paginado:** verificar orden ascendente/descendente, desempates con igual timestamp, saldo acumulado y límites entre páginas.

Cada corrección requiere pruebas positivas y negativas, y comprobar rollback completo ante rechazo. No borrar ni reconstruir bases de usuarios.

## #38–#41: hallazgos monetarios
- `Money.kt` ofrece `CurrencyAmount` y tasas explícitas con precisión ISO, pero es solo una base de dominio.
- `BusinessProfile.save()`, lectura/restauración del perfil y selector siguen restringiendo monedas a exactamente 2 decimales.
- `BusinessCurrency.format()` sigue mostrando todos los importes legacy como escala 2. No habilitar JPY (0) o KWD (3) sin migrar almacenamiento, cálculos y presentación.
- #37 ya genera Room v41 con `cash_bank_transfers.reversalOfTransferId`; #38 permanece en v40. La multimoneda debe partir de v41 y añadir una migración v41→v42 registrada y probada en toda la cadena.
- Los campos legacy `*Cents: Long` conservan escala 2 y no se reinterpretan como unidades menores ISO. Histórico sin evidencia de moneda queda UNKNOWN/UNASSIGNED.
- Conversión cruzada requiere moneda origen/destino, tasa positiva explícita, fecha, fuente, importes debitado/aplicado y regla de redondeo.
- Caja y bancos deben tener saldos separados por moneda. Transferencias internas no son ingresos, gastos, compras ni utilidad.

## Secuencia de integración
1. Resolver los hallazgos DAO/ledger de #37 y revisar todo su diff.
2. Sincronizar sin force-push y ejecutar CI sobre el SHA exacto de candidata; versionar el schema v41 exportado.
3. Integrar #39 solo tras revisar el solapamiento con #37 y confirmar que cuentas incompletas aparecen en administración, nunca en selectores operativos.
4. Implementar persistencia monetaria Room v41→v42 en documentos, pagos/cobros, gastos, devoluciones, movimientos, cuentas, caja, reportes, presupuestos, conciliación, cierres, exportación y backup/restore.
5. Integrar #40 cuando catálogo y flujos tipados admitan monedas ISO de 0/2/3 decimales; probar búsqueda por nombre/código/país/región/símbolo y accesibilidad.
6. Rehacer #36 con el PNG original aprobado, sin reinterpretarlo; conservar fondo azul marino y ondas cian/doradas exactos; validar 320×568, 360×800, 800×1280, 1280×800 y dispositivo real.
7. QA funcional/visual en teléfono y tableta, restauración de backup de prueba, reportes y cálculos.
8. Solo después de aprobar la candidata, abrir PR separada hacia `playstore-production`. Nunca commits directos allí ni en `main`.

## Estado
- Candidata limpia creada desde producción.
- PR #37 y #39 retargeteadas a la candidata, sin fusionar.
- #38–#41 siguen separadas; no se integró la fundación monetaria incompleta.
- No se fusionó ninguna PR; no se modificó `main` ni `playstore-production`.
- QA en dispositivo real no se declara realizado.
