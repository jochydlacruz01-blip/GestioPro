# Limitaciones y riesgos pendientes — PrimordiaSyn

Fecha de revisión: 2026-12-19  
Rama de referencia: `demo-estable`  
Base auditada: `ecb13a9268a4d4268312fc574ead468515e2c14e`

Este documento distingue lo comprobado en código/pruebas de lo que todavía no se ha medido o ejecutado. No constituye una certificación de producción.

## Validaciones comprobadas en la base auditada

El workflow de GitHub Actions asociado al commit base terminó correctamente:
- pruebas unitarias;
- compilación de pruebas instrumentadas;
- pruebas instrumentadas en emulador Android 15 con página de memoria de 16 KB;
- pruebas instrumentadas en emulador Android 16;
- Android Lint;
- construcción Debug y AAB sin firma para revisión;
- verificaciones de alineación de 16 KB.

Estas validaciones no equivalen a pruebas físicas en teléfonos ni a mediciones de rendimiento con una base de 50.000 o más movimientos.

## Limitaciones pendientes

### Rendimiento y paginación
- Algunas pantallas ya consultan páginas SQL, pero no existe todavía una auditoría exhaustiva que demuestre que todos los historiales usan paginación en base de datos.
- Los estados de cuenta de clientes y proveedores cargan el historial completo en memoria y calculan cargos, abonos y saldo recorriendo la lista.
- Las páginas de ventas/compras no demuestran por sí solas que todos los datos del dashboard y reportes tengan el mismo límite.
- No se ha ejecutado una prueba reproducible con 50.000+ movimientos ni se han registrado tiempos, consumo máximo de memoria o comparación antes/después.
- Debe revisarse el plan de índices para las consultas reales de búsqueda, filtros y ordenamiento; no se debe asumir que la existencia de índices actuales cubre todos los patrones.

### Contabilidad y trazabilidad
- No existe un libro mayor formal con asientos de doble partida; los movimientos operativos no equivalen a una contabilidad formal por débitos y créditos.
- No se encontró un modelo de múltiples cuentas bancarias ni transferencias internas entre cuentas.
- Los saldos iniciales de clientes/proveedores pueden modificarse o borrarse en determinadas condiciones sin crear un movimiento de ajuste append-only que conserve el valor anterior. Esto reduce la trazabilidad histórica.
- Los informes de antigüedad calculan días vencidos, pero no se ha confirmado una clasificación completa por buckets configurable (por ejemplo 0–30, 31–60, 61–90 y 90+).
- La exportación de resumen y detalle no está demostrada como una única instantánea transaccional; operaciones concurrentes podrían provocar diferencias entre secciones de un mismo archivo.

### Migraciones y restauración
- La cobertura automatizada de migraciones Room no incluye todavía todas las transiciones históricas de versiones que requieren pruebas de migración explícitas.
- El restore verifica integridad SQLite, claves foráneas y estructura/versionado; no está demostrado que ejecute una reconciliación exhaustiva de invariantes contables y de inventario tras cada restauración.
- No se ha documentado una ejecución completa y repetible que compare, antes y después de restaurar en una base limpia, saldos, existencias, movimientos e historiales.
- No se ha completado una matriz automatizada de copias truncadas, corruptas, con contraseña incorrecta y de versiones anteriores.

### Seguridad
- El formato de copia cifrada actual utiliza un PIN de seis caracteres alfanuméricos. Se recomienda evaluar una frase de contraseña más larga con compatibilidad de lectura de copias antiguas.
- No se encontró un sistema RBAC por usuario/rol/permiso de operación. La autenticación local del dispositivo no debe confundirse con autorización granular.
- Las búsquedas de logs no detectaron usos obvios de logging de datos sensibles, pero no equivalen a una auditoría exhaustiva de todos los caminos de ejecución y dependencias.
- La activación/licenciamiento remoto y su integración con Firebase no se certifican en esta auditoría.

### Validación física
- Las pruebas de emulador Android 15/16 no sustituyen la instalación y uso en el Xiaomi 15 Pro ni en la tableta objetivo.
- Permanecen pendientes las pruebas físicas de rotación, tamaños de pantalla, memoria limitada, operación sin conexión, exportación, copia/restauración y flujos completos de cada módulo.

## Criterio de cierre

Cada limitación debe cerrarse mediante un cambio identificable, pruebas ejecutadas y resultados adjuntos al commit correspondiente. Si no puede corregirse sin una migración de datos o una decisión funcional, debe permanecer explícitamente como pendiente; no se debe ocultar ni declarar superada por el mero hecho de compilar.
