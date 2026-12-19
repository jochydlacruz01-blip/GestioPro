# Estado de correcciones técnicas — PrimordiaSyn

Fecha: 2026-12-19  
Rama: `demo-estable`  
Commit validado: `d35845d495aa5ee874214d7518722ea3bb3da0f9`  
Workflow: [Android CI #1814](https://github.com/jochydlacruz01-blip/GestioPro/actions/runs/50522330289)

## Seis correcciones entregadas

1. **Estados de cuenta sin cargar el historial completo en la interfaz.** Los estados de cuenta de clientes y proveedores consultan páginas SQL. La consulta calcula el saldo acumulado en orden cronológico y entrega los totales globales junto con cada página. La interfaz muestra el saldo correcto sin recorrer toda la lista en memoria.
2. **Paginación SQL para historiales de alto volumen.** Se añadieron páginas y conteos SQL para selección de ventas/devoluciones, compras/devoluciones, movimientos de inventario por producto e informe de movimientos. Las exportaciones de detalle procesan páginas acotadas.
3. **Trazabilidad de saldos iniciales.** Los cambios de saldo inicial se registran en `opening_balance_adjustments` con valor anterior/nuevo, fechas, motivo y marca temporal. El historial queda visible en el estado de cuenta y no se suma de nuevo al saldo operativo.
4. **Exportaciones consistentes.** Resumen, utilidad y detalle se leen dentro de una misma transacción de lectura. El CSV de movimientos se escribe por páginas y conserva una sola cabecera.
5. **Migración y restauración.** El esquema Room está en versión 36. Se amplió la prueba secuencial de migraciones y la prueba de copia/restauración para comprobar que el historial de ajustes de saldos iniciales sobrevive a la restauración.
6. **Rendimiento con 50.000 movimientos.** Se incorporó una prueba instrumentada que inserta 50.000 movimientos de inventario y comprueba conteos y páginas acotadas de 500 registros, registrando tiempos y variación de memoria.

## Validación CI

El workflow terminó con resultado **success** en:
- pruebas unitarias;
- compilación de pruebas instrumentadas;
- pruebas instrumentadas Android 16;
- pruebas instrumentadas Android 15 con páginas de memoria de 16 KB;
- Android Lint;
- construcción del APK Debug y AAB sin firma para revisión;
- comprobaciones de alineación de 16 KB para APK y AAB.

La prueba de 50.000 movimientos forma parte de la suite instrumentada ejecutada en ambos emuladores. No se declara una medición física de rendimiento en teléfonos a partir de estas pruebas.

## Límites que siguen pendientes y no forman parte de estas seis correcciones

- Las pruebas de emulador no sustituyen las pruebas físicas en el Xiaomi 15 Pro ni en la tableta objetivo.
- No se certifica un libro mayor formal de doble partida ni un sistema contable regulado.
- La activación remota/licenciamiento con Firebase y la publicación en Google Play siguen fuera de esta entrega.
- No se declara cerrada una matriz exhaustiva de todos los escenarios de copias corruptas, contraseñas incorrectas y restauraciones de cada versión histórica.
- La auditoría de seguridad integral y la validación física de todos los módulos siguen siendo actividades separadas.

`main` no fue modificada. No se publicó ni firmó una versión de producción.
