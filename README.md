# GestiónPro

Sistema independiente de gestión comercial para pequeños negocios: clientes, proveedores, productos, ventas, compras, cuentas por cobrar y pagar, abonos, devoluciones, inventario, cierres y reportes.

## Estado real

El proyecto contiene una aplicación web histórica y una aplicación Android nativa en desarrollo. **Todavía no está aprobado para producción ni para Google Play.** No se debe distribuir el APK de depuración como versión final.

## Estructura

- `android/`: aplicación Android nativa Kotlin, Jetpack Compose y Room.
- `app/`: versión web de referencia de la fase 4.
- `archive/`: versiones históricas preservadas.
- `docs/`: auditorías y documentación técnica.

## Rama de publicación

El trabajo de preparación de Google Play se desarrolla en `playstore-production`, separada de la PR inicial `android-native`. No se fusionará automáticamente.

## Requisitos antes de publicar

1. Completar los flujos de negocio en Android y conectar cada pantalla con Room.
2. Migraciones verificadas mediante pruebas de base de datos y conservación de registros.
3. Validar cálculos de ventas, descuentos, abonos, notas de crédito, reembolsos, compras e inventario.
4. Autenticación local, autorización por roles y registro de operaciones sensibles.
5. Respaldo y restauración probados; política clara de privacidad y tratamiento de datos.
6. Pruebas unitarias, de integración y en dispositivos Android reales.
7. Revisión de accesibilidad, estabilidad, rendimiento y compatibilidad.
8. Generar Android App Bundle (AAB) firmado para distribución; custodiar la clave de firma fuera del repositorio.
9. Completar ficha de Play Console, clasificación de contenido, sección Seguridad de datos y demás declaraciones aplicables.

## Calidad

No se declara una versión lista para distribución hasta que los flujos críticos estén implementados y probados, el AAB firmado se haya generado y el proceso de publicación esté preparado.
