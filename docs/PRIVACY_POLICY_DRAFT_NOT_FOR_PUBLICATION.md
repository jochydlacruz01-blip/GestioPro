# Política de privacidad de PrimordiaSyn — borrador interno

**NO PUBLICAR NI ENLAZAR TODAVÍA.** Este documento es una base de trabajo y no constituye una política legal aprobada. Debe revisarse contra el AAB Release definitivo, las dependencias transitivas, el tráfico de red y la jurisdicción del titular.

## 1. Responsable

- Responsable legal: [PENDIENTE: nombre legal confirmado por el titular]
- País/jurisdicción: [PENDIENTE]
- Correo de privacidad y soporte: [PENDIENTE: dirección controlada por el titular]
- Dirección o domicilio, si corresponde: [PENDIENTE DE REVISIÓN LEGAL]

No publicar esta política mientras existan campos pendientes.

## 2. Información que puede introducirse en la aplicación

PrimordiaSyn permite al usuario registrar y administrar información comercial en el dispositivo, que puede incluir:
- clientes y proveedores: nombres, teléfonos, direcciones y otros datos de contacto introducidos por el usuario;
- operaciones: ventas, compras, pagos, abonos, cuentas por cobrar y pagar, gastos y cierres;
- inventario y producción: productos, cantidades, costos, movimientos y registros de producción;
- perfil del negocio: nombre comercial, propietario, teléfono, WhatsApp, dirección, correo e identificación fiscal;
- fotografías de productos seleccionadas por el usuario.

La presencia de estos campos no significa que todos sean obligatorios. El titular del negocio es responsable de contar con base legítima para introducir y utilizar los datos de sus clientes, proveedores y empleados.

## 3. Almacenamiento local y protección

La implementación revisada utiliza una base de datos local protegida con SQLCipher. La clave de la base se protege mediante Android Keystore. Los respaldos exportados se cifran y el usuario elige dónde guardarlos. Las fotografías de productos se almacenan en el espacio privado de la aplicación.

El perfil del negocio se almacena en preferencias privadas de la aplicación y requiere una revisión adicional antes de afirmar que todos sus campos están cifrados por la misma protección de la base de datos.

La autenticación biométrica utiliza el mecanismo de Android; la aplicación no recibe ni almacena plantillas biométricas.

## 4. Compartir mediante aplicaciones externas

Cuando el usuario elige compartir un recibo, mensaje o fotografía, PrimordiaSyn puede abrir WhatsApp, WhatsApp Business u otra aplicación compatible y entregar el contenido seleccionado. El usuario inicia esta acción. Una vez compartida la información, su tratamiento queda sujeto a las políticas del proveedor externo.

## 5. Google Play Billing

La integración técnica de Google Play Billing está en preparación. No debe afirmarse que se procesan suscripciones ni describirse un plan comercial hasta que el producto esté configurado y el flujo completo se encuentre implementado y probado. Si se habilitan compras, esta sección deberá explicar qué datos de compra se procesan, la función de Google Play, la verificación segura y los datos mínimos que reciba el servicio backend.

## 6. Servicios, transmisiones y terceros

La revisión del código fuente identificó los flujos externos descritos en esta política, pero todavía debe completarse el análisis de dependencias transitivas, manifiesto combinado y tráfico de red del AAB Release. Por ello, no se debe afirmar todavía que la aplicación no transmite datos, no comparte datos o no utiliza servicios de terceros.

## 7. Conservación, eliminación y respaldos

Los datos de gestión permanecen en el dispositivo hasta que el usuario los elimine mediante las funciones disponibles o desinstale la aplicación, sujeto al comportamiento de Android y a los respaldos que haya creado. Los archivos de respaldo guardados fuera de la aplicación deben administrarse por separado por el usuario. Esta sección debe validarse contra el comportamiento final de eliminación y restauración.

## 8. Derechos y solicitudes

El titular deberá definir un canal de contacto válido para atender solicitudes de acceso, corrección, eliminación u otros derechos que correspondan según la legislación aplicable. No publicar sin completar el contacto y revisar las obligaciones legales aplicables.

## 9. Menores

[PENDIENTE: confirmar público objetivo, edad mínima y si la aplicación está dirigida a menores. Completar conforme a la configuración y políticas vigentes de Google Play.]

## 10. Cambios en esta política

Se indicará la fecha de entrada en vigor y se actualizará esta política cuando cambien las funciones, los proveedores o los tratamientos de datos.

## Lista de validación antes de publicación

- [ ] Confirmar titular legal, jurisdicción y contacto.
- [ ] Revisar dependencias transitivas y SDKs incluidos en Release.
- [ ] Revisar el manifiesto combinado de Release y permisos efectivos.
- [ ] Medir y documentar el tráfico de red de Release.
- [ ] Confirmar el comportamiento de eliminación de datos y respaldos.
- [ ] Determinar público objetivo y tratamiento de datos de menores.
- [ ] Incorporar el flujo de suscripciones/backend solo cuando esté operativo.
- [ ] Obtener revisión legal y aprobación del titular.
- [ ] Publicar en una URL HTTPS estable y accesible, y enlazarla desde la ficha y la aplicación.
