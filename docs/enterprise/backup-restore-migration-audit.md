# Enterprise: auditoría de backup, restauración, perfil y migraciones

**Rama:** `enterprise-development`  
**Base:** `9d8755d65bb599df88761ff8f26f87b422da71da`  
**Archivos:** `DatabaseTransfer.kt`, `BusinessProfile.kt`, `GestionProDatabase.kt`, schema Room 28.  
**Tipo de revisión:** análisis estático del código; no sustituye pruebas de restauración en dispositivos ni revisión criptográfica independiente.

## 1. Hallazgos positivos que deben conservarse

El flujo actual ya implementa varias protecciones importantes que no deben perderse al evolucionar Enterprise:

- Copias cifradas con contraseña y preparación de snapshots temporales en almacenamiento privado no respaldado.
- Checkpoint del WAL antes de exportar y antes de sustituir la base activa.
- Validación de integridad SQLite, versión de esquema, tablas, columnas y claves foráneas.
- Extracción ZIP con lista permitida de entradas, rechazo de nombres duplicados y límites de tamaño/cantidad para base y fotos.
- Migración del archivo importado mediante la misma cadena de migraciones Room.
- Instalación con archivos rollback y marcadores de recuperación ante interrupciones.
- Restauración coordinada de base, fotos y perfil; recuperación del perfil anterior si la operación falla.
- Compatibilidad con respaldos antiguos que contienen únicamente la base SQLite.

Estos mecanismos son parte del contrato de seguridad y recuperación de Enterprise. No se deben reemplazar por una copia directa de archivos.

## 2. Hallazgos críticos para multiempresa

### P0 — El respaldo no declara identidad ni alcance empresarial

El contenedor incluye la base de datos, fotos y un perfil portable. No existe un manifiesto empresarial autenticado que declare inequívocamente:
- identificador estable de tenant;
- identificador y nombre de la empresa;
- alcance exportado (empresa completa, sucursal o exportación administrativa);
- sucursales incluidas;
- versión del formato del paquete;
- identificador del dispositivo/origen y fecha de creación;
- política de restauración y compatibilidad.

Por tanto, el flujo actual es una copia completa de la instalación local, no un backup empresarial con alcance verificable. En Enterprise, la restauración debe comparar el tenant del paquete con el tenant de destino y exigir un flujo explícito de transferencia/migración cuando no coincidan.

### P0 — El perfil es global y se restaura junto con los datos

`BusinessProfile` se guarda en un único SharedPreferences (`nexora_business_profile`) y contiene datos de identidad/contacto y moneda. El respaldo portable exporta ese perfil y la restauración lo aplica al perfil local activo.

Esto es válido para el modelo local de una empresa, pero no para usuarios con membresías en varias empresas. Enterprise necesita separar:
- configuración de usuario/dispositivo;
- perfil de empresa;
- configuración de sucursal;
- preferencias personales;
- moneda y parámetros contables por empresa.

Un restore no debe sobrescribir silenciosamente el perfil de otra empresa o las preferencias personales del usuario.

### P0 — Los respaldos legacy carecen de tenant

Los archivos antiguos no tienen identidad de empresa porque el modelo de origen no la tenía. No es seguro asignarles automáticamente el tenant actualmente seleccionado si el usuario administra más de una empresa.

La importación inicial de datos Emprendedores a Enterprise debe ser un flujo de incorporación controlado: elegir el tenant destino, revisar un resumen, validar que no hay datos previos incompatibles, registrar la procedencia y confirmar la importación. No debe ser el comportamiento genérico de restauración.

### P1 — Las fotos también necesitan alcance

Las imágenes se guardan en un directorio privado común y se incluyen por nombre de archivo. En Enterprise, cada referencia debe pertenecer al producto/tenant correspondiente y, si se permite contenido específico de sucursal, al alcance correcto. El paquete debe impedir colisiones, referencias huérfanas y sobrescritura de activos de otra empresa.

### P1 — Formato de paquete sin manifiesto versionado

El ZIP actual usa rutas conocidas y rechaza entradas desconocidas. Esta allowlist es buena, pero el formato necesita una entrada de manifiesto versionada y autenticada, con hashes/tamaños por archivo y alcance. La firma/MAC debe cubrir también el manifiesto y la identidad, además del cifrado del contenedor, para detectar sustituciones o mezclas de componentes.

## 3. Cadena de migraciones Room

La base está en schema 28 y mantiene una cadena de migraciones 1→2 hasta 27→28. La restauración migra el archivo entrante usando la misma cadena registrada antes de validarlo e instalarlo.

Implicaciones:
1. La futura migración multiempresa no es una simple adición de columnas. Requerirá una reconstrucción coordinada de tablas, índices únicos y FKs, probablemente con tablas nuevas y copias verificadas.
2. El backfill de tenant/sucursal debe ser determinista y explícito. Para una instalación local antigua, se puede crear un tenant inicial y una sucursal principal solo cuando el asistente de incorporación confirme que toda la base pertenece a esa empresa.
3. Nunca asignar datos históricos a una sucursal elegida por defecto sin mostrar y validar el resultado.
4. Deben conservarse cantidades, saldos, referencias, marcas temporales, IDs y relaciones. Los totales históricos no deben recalcularse durante la migración salvo que exista una reconciliación documentada y aprobada.
5. Se necesita probar migraciones desde cada esquema soportado (24, 25, 26, 27 y 28 en el flujo actual), además de fixtures de versiones previas admitidas y casos de esquema parcial conocidos.
6. La migración debe validar conteos por tabla, sumas financieras, saldos, referencias, FKs, códigos de barras y fotos antes y después. Ante cualquier diferencia no explicada debe abortar y conservar la base original.
7. La restauración de backup debe aceptar únicamente los esquemas y formatos expresamente soportados por la versión Enterprise instalada.

## 4. Arquitectura de backup Enterprise propuesta

Separar tres operaciones distintas:

### A. Backup de empresa completa
Incluye los datos de empresa y todas las sucursales autorizadas, configuración empresarial, catálogo, movimientos y activos. Requiere permiso de administrador y manifiesto con tenant y lista de sucursales.

### B. Backup de sucursal
Incluye únicamente operaciones y existencias de una sucursal, además de referencias controladas a catálogo compartido. Debe definir qué ocurre con clientes/proveedores y operaciones corporativas. No debe convertirse en una restauración completa del tenant.

### C. Exportación de datos
CSV/PDF y exportaciones analíticas no son backups restaurables. Deben etiquetarse como exportación, aplicar filtros de alcance y no permitir que se importen como base de datos.

## 5. Protocolo obligatorio de restauración

1. Desencriptar en espacio temporal privado y validar el formato/manifest.
2. Validar autenticidad del manifiesto, tenant, alcance, sucursales y versión.
3. Validar integridad SQLite, esquema, FKs, índices, conteos y sumas.
4. Verificar que el usuario tiene permiso para restaurar sobre ese tenant y alcance.
5. Mostrar resumen de origen/destino y diferencias antes de reemplazar datos.
6. Crear punto de recuperación de base, perfil y activos actuales.
7. Aplicar migraciones en staging, nunca sobre la base activa.
8. Ejecutar validaciones de dominio y reconciliación de saldos.
9. Instalar atómicamente con marcadores durables y rollback.
10. Registrar auditoría de quién restauró, qué alcance, desde qué paquete y resultado.
11. Eliminar temporales de forma segura y recuperar automáticamente si el proceso se interrumpe.

## 6. Decisiones pendientes que bloquean la implementación

- Si Enterprise usará backend central con almacenamiento de backups o archivos locales cifrados administrados por la empresa.
- Si se permitirán backups por sucursal además de backups completos.
- Política de exportación/importación entre tenants.
- Gestión de claves: recuperación, rotación, revocación y custodia. No almacenar contraseñas en texto claro ni reutilizar una clave de instalación como identidad de tenant.
- Política de conservación, retención y auditoría.
- Tratamiento de activos compartidos y fotos.
- Modo offline y resolución de conflictos durante/restauración posterior a sincronización.

## 7. Plan técnico inmediato

1. Inventariar todos los puntos que leen/escriben `BusinessProfile` y las rutas de exportación PDF/CSV.
2. Definir contratos de dominio para Tenant, Branch, Membership, Role/Permission y BackupManifest.
3. Diseñar el esquema Room siguiente sin implementarlo aún, incluyendo tablas de inventario por sucursal.
4. Crear fixtures de migración 28→siguiente y pruebas de reconciliación.
5. Implementar primero el modelo de identidad/tenant y contexto validado; después adaptar las operaciones de datos.
6. Solo entonces versionar el paquete de backup y modificar restauración.

## 8. Límite de esta entrega

Esta revisión no cambia código funcional, no cambia el formato actual de backup y no declara multiempresa operativo. La cadena Room 1–28, los respaldos existentes y el producto Emprendedores deben permanecer intactos. Todos los cambios futuros de Enterprise se realizarán únicamente en `enterprise-development`.
