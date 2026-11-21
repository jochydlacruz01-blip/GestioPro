# GestiónPro

Sistema independiente de gestión comercial para ventas, inventario, compras, clientes, proveedores, cuentas por cobrar/pagar, abonos, devoluciones y reportes.

## Estado del proyecto

- Repositorio privado.
- Base funcional recibida: Fase 4 (devoluciones, control de inventario y valoración).
- Versiones anteriores conservadas en `archive/`.
- La aplicación actual es una aplicación web HTML/JavaScript con persistencia local en el navegador; todavía no es una aplicación Android nativa ni está lista para publicación en Google Play.

## Estructura

- `app/`: versión de trabajo principal.
- `archive/`: versiones históricas originales y fases anteriores, preservadas sin modificaciones.
- `docs/`: auditorías, decisiones técnicas y plan de calidad.

## Desarrollo

La rama `main` se reserva para versiones revisadas. El trabajo de corrección se realizará en `develop` y ramas `feature/*` o `fix/*`, integrándose después de las pruebas.

## Criterios de calidad

1. No perder ni sobrescribir datos existentes.
2. Mantener compatibilidad con los respaldos JSON anteriores.
3. Validar cálculos de ventas, descuentos, devoluciones, pagos, saldos, inventario y cierres.
4. No confirmar operaciones si el guardado falla.
5. Probar los flujos completos en navegador, además de validar sintaxis.
6. No declarar una versión lista para venta o Google Play sin pruebas funcionales, seguridad, privacidad y empaquetado verificados.

## Ejecución actual

Abrir `app/GestionPro_Fase4_Devoluciones_Control_Valoracion.html` en un navegador moderno. La persistencia depende del almacenamiento local del navegador. Para uso comercial multiusuario y publicación móvil se requiere una arquitectura y estrategia de despliegue adicional.
