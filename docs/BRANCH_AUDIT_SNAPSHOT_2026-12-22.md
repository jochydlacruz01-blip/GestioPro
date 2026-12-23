# Snapshot verificable de ramas — PrimordiaSyn
Fecha: 2026-12-22
Repositorio: `jochydlacruz01-blip/GestioPro`

Este snapshot registra los HEAD exactos consultados en GitHub y su comparación directa con `playstore-production`. Los conteos `ahead/behind` son commits exclusivos del HEAD indicado respecto a producción; no constituyen una recomendación de merge completo.

## Referencias principales

| Rama | HEAD |
|---|---|
| `playstore-production` | `f9741fe3b8c2ab08befc26bd99159ab1b5b8c3e3` |
| `integration/primordiasyn-release-candidate` | `ccd53d5b412cf8b825e53769c5b3d90d1f2200c9` |
| `main` | `12cbfc82119ca545769122f833145b43fcbe8c70` |

La candidata está 747 commits ahead y 0 behind respecto a producción (comparación GitHub consultada el 22-dic-2026). La candidata es el origen del PR #11, que permanece abierto y Draft. No se modificaron `playstore-production` ni `main`.

Punto de recuperación creado antes de esta actualización documental:
`backup/primordiasyn-candidate-pre-branch-audit-ccd53d5` → `ccd53d5b412cf8b825e53769c5b3d90d1f2200c9`.

## Inventario de ramas requeridas

| Rama | HEAD consultado | Último commit (asunto) | Ahead vs producción | Behind vs producción | Clasificación |
|---|---|---|---:|---:|---|
| `demo-estable` | `c588e8b9d1306a0880ef49d7609bbd8c19d2670f` | Complete consolidated responsive UI audit fixes | 700 | 0 | YA INCORPORADA; candidata contiene correcciones posteriores. |
| `integration/primordiasyn-release-candidate` | `ccd53d5b412cf8b825e53769c5b3d90d1f2200c9` | test(android): verify Room 26 to 37 historical migration | 747 | 0 | CANDIDATA; validar mediante PR #11. |
| `feature/cash-bank-deposits` | `e46b8ae5871966544f9fbe484f5c635547eacc5a` | ci: validate cash-bank PRs against integration candidate | 698 | 0 | YA INCORPORADA SELECTIVAMENTE; no reimportar commits de CI/archivos antiguos. |
| `feature/bank-transfer-accounts` | `95b235216f9087467cef6f35964d0528723e3c1d` | Show saved bank details when a sale uses transfer payment | 680 | 0 | YA INCORPORADA; comparar por contenido antes de cualquier cherry-pick. |
| `feature/primordiasyn-settings-center` | `8e5729b9988533b7432221a16eb449007c1e6e14` | Merge demo-estable visual refinements into settings center work | 458 | 0 | YA INCORPORADA; candidata contiene el centro de configuración. |
| `ui/complete-visual-pass` | `8a982b8631f6ffbbb6df41358bff2c9d080a4516` | Make WhatsApp account sharing available without revealing account number | 687 | 0 | YA INCORPORADA SELECTIVAMENTE; no sustituir UI más reciente. |
| `ui/final-redesign-audit` | `004c8e2a0cefed2779b3602aa632605db1452e9c` | UI: adaptar selectores de productos a pantallas pequeñas | 686 | 0 | YA INCORPORADA SELECTIVAMENTE; preservar cambios posteriores de MainActivity y responsive. |
| `fix/abono-inicial-ui` | `35bb569fb02b81adc75bae8e7e8050589b3ed669` | ci: validate isolated abono UI fix branch | 675 | 0 | YA INCORPORADA; no duplicar. |
| `fix/six-audit-findings` | `f0c2c23d371df3befe946b94e08192c0fc1eac8f` | fix(database): return dedicated DTO from paged statement queries | 615 | 0 | YA INCORPORADA SELECTIVAMENTE; confirmar equivalencia por blobs ya auditada. |
| `firebase/demo-hardening` | `98d90f7f0c384f5fbf6ee375bddd54124289330f` | Skip Gradle checks when Firebase setup fails | 751 | 0 | PENDIENTE / AISLADA; no integrar a Release. Depende de configuración Firebase Demo, App Check y despliegue. |
| `develop` | `401163e27c855363faf6edec99e732b05a31e6e8` | docs: define Android APK architecture and delivery plan | 7 | 1525 | EXCLUIDA por instrucción del proyecto; no integrar. |
| `android-native` | `107bab8ef12cf01b7aed75704527f3825d8ddcc8` | fix(android): keep sale totals compatible with API 26 | 6 | 1499 | RECHAZAR: rama divergente y muy atrasada; no importar su línea completa. |

`enterprise-development` permanece excluida de PrimordiaSyn por pertenecer a otro proyecto. No se incorpora ni se usa como fuente de cambios.

## Evidencia de incorporación ya revisada

- Caja/bancos: transferencias internas separadas de ingresos/gastos/utilidad y cubiertas por pruebas instrumentadas; conciliación por cuenta bancaria individual sigue pendiente.
- Configuración/moneda: centro de control y persistencia de DOP/USD ya presentes en candidata; respaldos y restauración de perfil/moneda han sido probados en el ciclo previo.
- UI: mejoras de adaptabilidad y navegación ya están representadas en candidata; no reemplazar archivos por versiones antiguas de ramas visuales.
- Room: cadena registrada 1→37; fixtures históricos genuinos probados 26→37 y 28→37. No afirmar fixture histórica genuina para 1→25.
- Respaldo: cifrado, perfil, fotos, integridad SQLite y recuperación cubiertos por las pruebas instrumentadas ya registradas en PR #11.
- Billing: gateway Android disponible, backend verificador y RTDN con pruebas automatizadas; todavía no existe conexión del gateway a MainActivity/UI ni validación E2E con Play Console. No activar ni anunciar licencias/trial.

## Validación CI del HEAD candidato

Para `ccd53d5b412cf8b825e53769c5b3d90d1f2200c9`:
- Android Push run `51087708781`: SUCCESS.
- Android Pull Request run `51087717201`: SUCCESS.
- Billing Backend run `51087717218`: SUCCESS.
- Firebase Demo license service run `51087717210`: SUCCESS (pruebas; sin despliegue).
- Jobs Android `android-build`, `android-instrumented-tests` (Android 16) y `android-16kb-runtime-tests` (Android 15 / 16 KB) completados satisfactoriamente.
- Los pasos de publicación de grafo de dependencias y commit de esquemas que aparecieron como SKIPPED no se cuentan como ejecutados.

## Restricciones y pendientes que siguen vigentes

- PR #11 continúa abierto/Draft; no se hace merge a producción sin aprobación explícita.
- La rama de publicación permanece sin cambios.
- No existe firma Release propia ni AAB firmado de publicación.
- Falta integrar el cliente Billing Android con identidad Firebase de producción y endpoint backend, y validar compra/restauración/renovación/cancelación/reembolso/revocación/RTDN en un entorno Play real.
- Política de privacidad, Data Safety, ficha final, recursos gráficos, pruebas físicas finales y Play Console siguen pendientes.
- No se hicieron cambios en código de producción ni se copiaron secretos/credenciales.

