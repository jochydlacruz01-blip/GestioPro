# Enterprise DAO y persistencia: auditoría estática inicial

**Rama:** `enterprise-development`  
**Base revisada:** commit `66cdafd092f95012c804135fe594d20ad81b5055`  
**Archivos revisados:** `GestionProDao.kt`, `Entities.kt`, `GestionProDatabase.kt`  
**Alcance:** inspección estática del código fuente; no equivale a pruebas de ejecución ni a una auditoría de seguridad certificada.

## 1. Resultado ejecutivo

El DAO contiene **143 anotaciones `@Query`** y **31 anotaciones `@Transaction`**. Las entidades Room contienen 23 tablas y la base de datos declara schema versión 28.

La conclusión crítica es inequívoca: el modelo actual es de una sola empresa local. Ninguna entidad de negocio revisada declara `tenantId`/ `companyId` ni `branchId`; por tanto, las consultas actuales no pueden aplicar aislamiento multiempresa o multisucursal. Los filtros por ID de venta, compra, cliente o producto solo identifican registros dentro de la base local actual; no constituyen autorización ni garantizan aislamiento de tenant.

**No se debe habilitar multiempresa agregando únicamente columnas o filtros parciales.** Hace falta una transición coordinada de entidades, claves foráneas, índices, DAO, transacciones, migraciones, backups, reportes, identidad y sincronización.

## 2. Clasificación funcional de consultas

La revisión de los métodos y SQL del DAO permite agrupar las consultas por estos dominios. La clasificación indica el contexto que deberá exigir el futuro contrato de acceso; no significa que hoy exista ese contexto.

| Dominio | Operaciones detectadas | Contexto Enterprise requerido |
|---|---|---|
| Productos y códigos de barras | catálogo, búsqueda por SKU/código, lectura y actualización de producto | empresa para catálogo; sucursal para existencias y movimientos |
| Producción | lotes, consumos, costo y actualización de existencias | empresa + sucursal |
| Clientes y proveedores | ficha, estado, saldos iniciales, historial y abonos | empresa |
| Ventas y cobros | ventas, líneas, pagos, cuentas por cobrar, reversos y devoluciones | empresa + sucursal |
| Compras y pagos a proveedores | compras, líneas, pagos, reversos, devoluciones y cuentas por pagar | empresa + sucursal |
| Inventario | ajustes, entradas/salidas, movimientos, stock y reportes | empresa + sucursal |
| Caja y bancos | saldos iniciales, movimientos, disponibilidad y extractos | empresa + sucursal o cuenta corporativa asignada explícitamente |
| Gastos y cierres | gastos, anulaciones, períodos, totales y reportes | empresa + sucursal; gasto corporativo con alcance explícito |
| Paneles e informes | agregados por fecha, demanda, rentabilidad, saldos y tendencias | alcance solicitado y autorizado, nunca implícito |

## 3. Riesgos concretos encontrados

### P0 — Lectura y escritura sin contexto de tenant/sucursal

Las consultas del DAO reciben IDs, fechas, límites y filtros de negocio, pero no un contexto de empresa/sucursal validado. Métodos de lectura global como páginas de ventas/compras, productos activos, proveedores, cuentas abiertas, movimientos recientes, cierres e informes agregados devolverían el conjunto completo de la base local. Al migrar a una base compartida, esto produciría exposición cruzada si se conservaran sin alcance.

Las escrituras por ID (actualizaciones de producto, stock, saldos, pagos, ventas, compras y anulaciones) tampoco comprueban que el registro pertenezca a la empresa y sucursal activas. Un UUID difícil de adivinar no reemplaza la autorización.

### P0 — Relaciones no impiden cruces entre empresas

Las claves foráneas actuales relacionan IDs simples: línea → venta/compra, pago → venta/compra, devolución → operación original, movimiento → producto y consumo → lote/producto. En un modelo compartido, una FK simple no demuestra que padre e hijo pertenecen al mismo tenant ni que la operación y el producto pertenecen a la sucursal correcta.

La solución deberá usar claves/índices únicos compuestos y relaciones que incluyan el tenant (y, cuando aplique, sucursal), o una estrategia equivalente demostrablemente segura.

### P0 — Inventario almacenado en el producto

`ProductEntity` contiene `stockMilliUnits` y `costCents`. Esa estructura representa una existencia/costo único por producto, no existencias independientes por sucursal. Las consultas y escrituras de decremento, incremento, ajuste, producción, compra, venta y devolución actualizan ese valor directamente.

No basta añadir `branchId` a movimientos: el saldo actual debe convertirse en una estructura de existencias por producto y sucursal, con política definida para costo promedio, reservas, transferencias y conciliación.

### P1 — Índices únicos globales

Se observaron restricciones únicas para documentos de clientes/proveedores, SKU, referencias externas de pagos, reversos, operación de producción, mes de cierre y código de barras. En un entorno multiempresa hay que decidir el ámbito correcto de cada unicidad:

- SKU y documentos: normalmente por empresa, sujetos a reglas comerciales.
- Código de barras: decidir si será global en toda la plataforma o único por empresa; el mismo producto físico puede existir en empresas distintas.
- Referencias externas e idempotencia: por empresa y proveedor/origen, no global por accidente.
- Cierre de período: por empresa y sucursal cuando cada sucursal cierre separadamente.
- Reversos: relación única dentro del tenant y del pago original.

### P1 — Informes y cálculos agregados

Los informes de caja, banco, rentabilidad, ventas por período, gastos, compras, demanda, cuentas por cobrar/pagar y movimientos agregan varias tablas. Todos deberán aplicar el mismo contexto de tenant/sucursal en cada subconsulta, CTE, unión y agregación. Filtrar solo la tabla principal no basta si una subconsulta permanece global.

### P1 — Transacciones de negocio

Las 31 anotaciones `@Transaction` protegen atomicidad local, pero no incorporan por sí mismas autorización ni pertenencia a tenant. Deben revisarse especialmente los flujos de creación/edición de ventas y compras, cobros/pagos y reversos, devoluciones, producción, movimientos de stock, saldos iniciales, anulaciones y cierres. El contexto debe validarse antes de cualquier efecto y mantenerse constante durante toda la operación.

### P1 — Backup/restore y perfil

El perfil actual se mantiene como configuración singular local y el backup contiene estado de negocio. Enterprise necesita definir si exporta una empresa completa, una sucursal o una copia administrativa, y validar el alcance antes de restaurar. Un backup de una empresa no debe poder importarse sobre otra identidad/tenant por accidente. La restauración debe conservar validación, cifrado, integridad y rollback.

## 4. Reglas de diseño obligatorias antes de modificar Room

1. Definir un `TenantContext` inmutable y autenticado, con `tenantId`, usuario, membresía y permisos; no aceptar el tenant como simple parámetro confiable de UI.
2. Definir `BranchContext` explícito para toda operación que afecte inventario, caja, ventas, compras, producción o cierres.
3. Resolver empresa y sucursal en la capa de dominio/repositorio y revalidar autorización en backend en cada petición.
4. Diseñar claves primarias/únicas compuestas y FKs que impidan relaciones entre tenants.
5. Separar catálogo compartido de saldos de inventario por sucursal.
6. Diseñar idempotencia y conflictos de sincronización antes de permitir escrituras offline multi-dispositivo.
7. Versionar backups por tenant y alcance, y validar el destino antes de sustituir datos.
8. Añadir pruebas negativas: usuario sin membresía, sucursal ajena, ID de otra empresa, relación cruzada, referencia duplicada en tenant distinto, restore en tenant incorrecto y agregación que intente incluir otra sucursal.

## 5. Recomendación de modelo

Se recomienda una base lógica compartida con `tenantId` obligatorio en cada agregado de negocio, y `branchId` obligatorio en operaciones físicas/financieras de sucursal. Las tablas de catálogo compartido pueden ser de alcance empresa. Las relaciones entre tablas de negocio deben transportar y verificar el mismo tenant; las operaciones de sucursal deben verificar también la sucursal.

El inventario debe separarse como mínimo en una entidad de saldo por `tenantId + branchId + productId`, dejando el catálogo de productos a nivel empresa. Las transferencias entre sucursales deben modelarse como operaciones enlazadas y auditables, no como edición directa de cantidades. Los costos deberán tener una política contable explícita antes de codificar.

Esta recomendación es una decisión de arquitectura propuesta, no una implementación. Se debe confirmar en diseño técnico junto con el backend y la estrategia offline antes de generar migraciones.

## 6. Secuencia de trabajo

1. Completar matriz método por método de las 143 consultas y las transacciones que las agrupan.
2. Completar auditoría de entidades, FKs, índices y esquema de migración 28 → siguiente versión.
3. Revisar `DatabaseTransfer.kt`, exportaciones, perfil y repositorios/casos de uso para rastrear todos los puntos de entrada.
4. Cerrar modelo de identidad, membresías, sucursales, permisos y backend.
5. Diseñar nueva persistencia y pruebas de migración con copias de bases reales anonimizadas.
6. Implementar en pasos pequeños solo en `enterprise-development`; ejecutar compilación, pruebas unitarias, instrumentadas y pruebas negativas antes de avanzar.

## 7. Límite de esta entrega

Esta auditoría no modifica el esquema Room, DAO, cálculos, pantallas, autenticación ni datos. No se declara que exista aislamiento multiempresa funcional. La rama Emprendedores y `main` no forman parte de este cambio.
