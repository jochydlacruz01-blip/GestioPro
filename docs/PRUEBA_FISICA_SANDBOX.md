# Prueba física aislada de GestiónPro

## Objetivo y límite de seguridad

La compilación Debug se instala como `com.gestiopro.app.sandbox` y se muestra como **NEXORA SANDBOX**. La versión normal conserva `com.gestiopro.app`.

Android asigna a cada identificador de aplicación su propio almacenamiento privado y su propio UID. Por eso la instalación Sandbox no actualiza, abre ni sobrescribe la base Room/SQLCipher de producción.

**No desinstalar producción, no borrar sus datos y no restaurar el respaldo dentro de producción durante esta validación.**

## Preparación

1. En la aplicación de producción, generar un respaldo desde el módulo de copias.
2. Esperar el mensaje de respaldo guardado y verificado correctamente.
3. Guardar el archivo de respaldo fuera de la aplicación y conservar el PIN de seis dígitos.
4. Instalar únicamente el APK Debug de CI. Debe aparecer como **NEXORA SANDBOX**; no debe sustituir el icono de producción.
5. Confirmar que aparecen las dos aplicaciones por separado antes de importar nada.

## Restauración aislada

1. Abrir **NEXORA SANDBOX**.
2. Entrar al módulo de copias y seleccionar el respaldo exportado desde producción.
3. Introducir el mismo PIN de seis dígitos.
4. Esperar la confirmación de restauración y el reinicio de la sesión.
5. Comprobar en Sandbox los productos, existencias, clientes, proveedores, compras, ventas, devoluciones, pagos, gastos, perfil y fotografías.

La restauración cifra la base importada con la clave Android Keystore propia del paquete Sandbox. No utiliza ni reemplaza la clave ni la base de producción.

## Pruebas físicas en Sandbox

- Consultar registros históricos antes de modificar datos.
- Crear una venta y una compra de prueba; verificar existencias y costos.
- Registrar pagos en efectivo y no efectivo; comprobar el efectivo y los reportes.
- Registrar devoluciones parciales y totales; comprobar caja, inventario y costo promedio.
- Intentar repetir una operación o referencia de pago; comprobar que el duplicado se rechaza.
- Crear un segundo respaldo desde Sandbox y verificarlo.
- Probar la restauración de ese respaldo dentro de Sandbox, nunca dentro de producción.

Registrar fecha, versión del APK, caso ejecutado, resultado y observación. No usar datos reales adicionales ni enviar dinero real durante la prueba.

## Comprobación final de aislamiento

1. Cerrar Sandbox.
2. Abrir la aplicación de producción **NEXORA**.
3. Verificar que los registros originales siguen presentes y no contienen las operaciones de prueba.
4. Conservar el archivo de respaldo original hasta que la auditoría se cierre.

Si algo falla, detener la prueba y conservar ambas aplicaciones y el respaldo. No borrar almacenamiento, no reinstalar producción y no repetir una restauración hasta revisar el fallo.

## Condición de aprobación

La prueba física sólo se declara aprobada cuando los casos obligatorios se ejecuten en el dispositivo real, se registren sus resultados y se confirme que producción permanece sin cambios.
