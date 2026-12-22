# Reintento CI — Android 15 con páginas de memoria de 16 KB

Fecha: 2026-12-22  
Repositorio: `jochydlacruz01-blip/GestioPro`  
Rama: `integration/primordiasyn-release-candidate`  
HEAD validado: `e86d62dfc45418ab8560ac547aa7cf8e31e2e8c0`  
Workflow PR: [51095097937](https://github.com/jochydlacruz01-blip/GestioPro/actions/runs/51095097937)

## Resultado

El workflow Android terminó con **SUCCESS** después de repetir únicamente el job que había fallado por un error de arranque/instrumentación del emulador Android 15.

| Job | ID | Resultado |
|---|---:|---|
| `android-build` | 157805836261 | SUCCESS |
| `android-instrumented-tests` (Android 16) | 157805834942 | SUCCESS |
| `android-16kb-runtime-tests` (Android 15 / 16 KB) | 157805832217 | SUCCESS |
| `Publish resolved Gradle dependency graph` | 157805911808 | SKIPPED |
| `commit-room-schemas` | 157811686534 | SKIPPED |

El log del job repetido termina con `BUILD SUCCESSFUL`. El reintento no requirió cambios de código. La evidencia permite clasificar el fallo inicial como transitorio del entorno/emulador; el job repetido sí ejecutó y completó satisfactoriamente la tarea configurada.

Workflows complementarios del mismo HEAD:
- Billing Backend run [51095097989](https://github.com/jochydlacruz01-blip/GestioPro/actions/runs/51095097989): **SUCCESS**.
- Firebase Demo license service run [51095097927](https://github.com/jochydlacruz01-blip/GestioPro/actions/runs/51095097927): **SUCCESS** (pruebas automatizadas, sin despliegue).

## Alcance y límites

- Los jobs marcados SKIPPED no se contabilizan como ejecutados.
- El éxito de CI no representa despliegue de Firebase, activación de Billing, compra real ni publicación.
- El AAB Release generado por CI continúa siendo unsigned; no es publicable.
- Este resultado valida el SHA indicado, no otros commits posteriores.
- No se modificaron `playstore-production` ni `main`; PR #11 sigue abierto y Draft.
