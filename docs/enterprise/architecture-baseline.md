# PrimordiaSyn Enterprise — arquitectura base

**Rama exclusiva:** `enterprise-development`  
**Estado:** propuesta técnica inicial; no habilita todavía el uso multiempresa en producción.  
**Base de referencia:** commit `e354a4b02a7d035c8cc8924327cbfc9e8dddd1f1`.

## 1. Propósito

Enterprise se desarrollará como una edición empresarial capaz de administrar varias empresas y sucursales, con usuarios, permisos, trazabilidad y operación coordinada. No se debe interpretar como una ampliación automática de la edición Emprendedores ni como autorización para modificar `playstore-production` o `main`.

## 2. Hallazgos de la base actual

La base inspeccionada utiliza Kotlin, Jetpack Compose y Room. El almacenamiento de negocio actual está diseñado principalmente para un único contexto local:

- Las entidades comerciales de Room (clientes, productos, ventas, compras, movimientos, producción y otras) no contienen actualmente una clave `tenantId` o `companyId` que aísle los registros por empresa.
- `BusinessProfile` conserva un perfil singular en preferencias compartidas de Android.
- Las relaciones y consultas del DAO se construyeron alrededor de ese contexto único.
- La base Room está actualmente en versión 28 y contiene una cadena de migraciones que debe preservarse.

Por tanto, **no es seguro** activar multiempresa simplemente añadiendo un selector de empresa a la interfaz. La separación debe aplicarse en almacenamiento, relaciones, consultas, operaciones transaccionales, exportaciones, respaldos, restauraciones y sincronización.

## 3. Principios obligatorios

1. **Aislamiento por empresa:** cada registro empresarial debe pertenecer a una empresa identificable. Ninguna consulta, exportación, informe o proceso puede cruzar empresas sin una autorización explícita.
2. **Aislamiento por sucursal:** los registros que operen por sucursal deben incluir contexto de sucursal; los permisos definirán qué sucursales puede consultar o administrar cada usuario.
3. **Autorización en la capa de dominio/datos:** ocultar botones no constituye control de acceso. Cada operación sensible debe validar usuario, empresa, sucursal, rol y permiso.
4. **Identidad estable:** usar identificadores internos no reutilizables para empresas, sucursales, usuarios y operaciones. No usar nombres comerciales como claves.
5. **Auditoría inmutable por diseño:** registrar actor, empresa, sucursal, acción, entidad afectada, instante y correlación de la operación. Las correcciones financieras deben ser movimientos compensatorios, no borrados silenciosos.
6. **Integridad transaccional:** ventas, pagos, compras, inventario y sus movimientos relacionados deben confirmarse o revertirse como una sola operación coherente.
7. **Sincronización idempotente:** cada operación sincronizable debe tener identificador único, control de duplicados, versión/orden y política explícita de conflictos. No asumir conectividad permanente.
8. **Seguridad de credenciales y secretos:** no guardar contraseñas en texto plano ni incluir secretos de servidor, claves privadas o credenciales en el APK o repositorio.
9. **Migraciones verificables:** toda modificación de Room debe tener migración explícita, pruebas de conservación de datos y escenarios de actualización desde bases existentes.
10. **Compatibilidad separada:** los cambios de Enterprise se desarrollan y prueban en esta rama. No se copian ni fusionan a otras ramas sin autorización expresa.

## 4. Modelo conceptual propuesto

- **Tenant / Empresa:** límite principal de propiedad y aislamiento de datos.
- **Sucursal:** unidad operativa subordinada a una empresa.
- **Usuario:** identidad autenticada, independiente de una empresa concreta.
- **Membresía:** relación entre usuario y empresa, con estado y rol asignado.
- **Asignación de sucursal:** alcance operativo del usuario dentro de una empresa.
- **Rol y permiso:** autorización granular por acción y recurso; evitar depender únicamente de roles fijos.
- **Registro de auditoría:** historial de acciones relevantes, asociado a empresa, sucursal y actor.
- **Dispositivo / sesión:** instalación y sesión revocables, vinculadas a la identidad autenticada.
- **Evento de sincronización:** operación con ID idempotente, origen, versión y estado de entrega.

La pertenencia a una empresa y el alcance de sucursales deben validarse en servidor cuando exista backend. La base local no será la autoridad definitiva para permisos empresariales ni para conceder licencias.

## 5. Decisiones de arquitectura pendientes de prueba

Antes de implementar la primera migración multiempresa se compararán y documentarán estas alternativas:

- **Datos locales:** una base por empresa frente a una base compartida con `companyId` obligatorio. La decisión debe considerar cifrado, restauración selectiva, cambio de empresa, consultas y riesgo de filtración entre tenants.
- **Datos remotos:** API central con autorización por tenant; el servidor valida cada solicitud y no confía en el `companyId` enviado por el cliente.
- **Trabajo sin conexión:** cola local cifrada de operaciones pendientes, sincronización idempotente y resolución explícita de conflictos.
- **Identidad:** proveedor de autenticación y recuperación de cuenta; separar autenticación de autorización.
- **Auditoría:** retención, exportación, protección contra alteración y acceso de administradores.

No se elegirá una estrategia únicamente por facilidad de implementación. Debe superar pruebas de aislamiento y recuperación.

## 6. Fases de implementación

### Fase 0 — diseño y amenazas
- Inventariar todas las entidades, relaciones, DAO, transacciones, respaldos y exportaciones.
- Elaborar matriz de datos por empresa y sucursal.
- Modelar amenazas: acceso cruzado, sesión revocada, dispositivo perdido, restauración equivocada, duplicación de sincronización y conflicto concurrente.
- Definir requisitos de disponibilidad, respaldo, retención y recuperación.

### Fase 1 — identidad y estructura empresarial
- Definir empresa, sucursal, usuario, membresía, roles y permisos.
- Establecer autenticación y autorización verificables.
- Crear pruebas negativas que demuestren que un usuario no puede leer ni alterar datos ajenos.

### Fase 2 — persistencia aislada
- Diseñar migración de Room y estrategia de compatibilidad.
- Aplicar contexto empresarial a entidades, índices, claves foráneas y consultas.
- Revisar todas las operaciones transaccionales, reportes, importaciones, exportaciones y respaldos.
- Probar migración, rollback operativo mediante respaldo probado y ausencia de cruces entre empresas.

### Fase 3 — sucursales y operación
- Asignación de usuarios a sucursales.
- Transferencias y movimientos entre sucursales con autorización y trazabilidad.
- Inventario, caja y reportes con alcance explícito.

### Fase 4 — nube y sincronización
- API autenticada, autorización en servidor y almacenamiento remoto.
- Cola offline, idempotencia, conflictos, revocación de dispositivos y monitoreo.
- Pruebas de concurrencia, desconexión y recuperación.

### Fase 5 — funciones empresariales
- Finanzas consolidadas, auditoría, analítica, automatizaciones e integraciones fiscales.
- Validación legal y técnica antes de anunciar compatibilidad fiscal o facturación electrónica.

## 7. Puertas de calidad

No se considerará lista ninguna fase sin evidencia reproducible de:

- pruebas unitarias y de integración;
- pruebas negativas de aislamiento entre empresas y sucursales;
- migración y conservación de datos;
- autorización por rol y sucursal;
- operaciones duplicadas y concurrencia;
- respaldo y restauración;
- funcionamiento sin conexión y recuperación, cuando corresponda;
- revisión de seguridad y privacidad;
- pruebas en dispositivos Android reales y CI.

## 8. Límites de esta primera entrega

Este documento fija la línea base y los riesgos. **No cambia el esquema Room, los DAO, la autenticación, las pantallas, los cálculos, los datos existentes ni los flujos de Emprendedores.** Tampoco afirma que exista ya backend, sincronización, multiempresa funcional o certificación de seguridad.

La siguiente tarea técnica será completar el inventario de entidades/consultas y producir una matriz de aislamiento antes de diseñar migraciones o escribir código funcional.
