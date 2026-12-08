# Plants vs. Zombies: Console Edition en Android

Port de la recompilación estática de PvZ (ReXGlue v0.10.0) a un APK arm64 para GPUs Mali, compilado por GitHub Actions.
Los controles son táctiles: toques y arrastres llegan al juego como ratón, y tres botones dan clic derecho,
pala y pausa.

**Estado: estructura lista, sin compilar todavía.** Nada de esto se ha ejecutado en un runner de CI ni en un
dispositivo Mali. El primer run del workflow dirá qué falla.

## Decisiones

| Tema | Decisión | Por qué |
|---|---|---|
| SDK | ReXGlue **v0.10.0** | Es la versión que ya fija el build de escritorio de PvZ (`sdk.lock.json`). El codegen es el mismo. |
| Parches Android | Los 11 de Earthworm Jim HD + el **0012** (Mali) | Verificado: aplican en orden sobre el SDK 0.10.0 limpio. |
| Entrada | Táctil → SDL → ratón; botones → eventos SDL de teclado y ratón | PvZ ya juega con ratón (modo PC). El juego no cambia. |
| Importación | El jugador elige su paquete; el juego lo importa como en PC | No se incluyen datos del juego, igual que en el build de escritorio. |
| Hash | SHA-1/SHA-256 vendorizados del SDK (`third_party/hash`) | BCrypt solo existe en Windows, y el importador lo usaba. |

## Qué se cambió en el código de PvZ

- `src/game_edition.cpp`: el importador STFS y la verificación de contenido estaban detrás de `#ifdef _WIN32`
  (sin Windows, la versión completa y la importación no existían). Ahora compilan en todas las plataformas.
  Comprobado: compila con g++ `-Wall` sin advertencias, y el hash da los vectores de prueba de SHA-1 y SHA-256.
- `src/pvz_app.h`: en Android, las rutas van por `REX_APP_FOLDER`; el paquete elegido llega por `PVZ_PACKAGE_PATH`
  (el diálogo de Windows no existe); valores por defecto del teléfono (solo si el jugador no los cambió).
- `src/render_scale.cpp`: en Android la escala empieza en 1x (720p). Mali es limitado por fill rate; 2x o más
  reduce los FPS sin que se note tanto en un teléfono.
- `native-android/`: CMake de Android con la misma lista de fuentes que el build de escritorio.
- Dependencias de Windows que se quitaron o se guardaron para Android: `deterministic_replay.cpp` (`Windows.h` y
  `GetCurrentThreadId`, ahora con un helper portable), `input_backend.cpp` (XInput; en Android se usa SDL),
  `display_sync.cpp` (`guest_frames` fuera de la guarda de Windows), `crt_compat.cpp` (SSE de x86).

## Mali: qué se cubre y qué queda por comprobar

| Problema | Estado |
|---|---|
| `vertexPipelineStoresAndAtomics` ausente | Cubierto por el parche 0008 de EWJ: el memexport de vértices se salta. |
| `fillModeNonSolid` ausente | Cubierto por el parche 0008: fallback de relleno sólido. |
| `geometryShader` ausente (obligatorio por defecto) | Parche 0012 de este repo: en Android deja de ser obligatorio. Verifica en tu GPU. |
| `shaderClipDistance` ausente | El SDK ya tiene fallback en `pipeline_cache.cpp`. |
| Texturas BC/DXT no filtrables | El SDK decodifica DXT1 en shader cuando el formato no es filtrable (`texture_cache.cpp`). Comprobar que cubre DXT3/DXT5 en un Mali. |
| `shaderInt64` ausente | Un fork Mali de GTA IV lo exige (Vulkan 1.2). Comprobar en Vulkan Caps Viewer. |

Antes de probar, mira en Vulkan Caps Viewer tu GPU: `geometryShader`, `vertexPipelineStoresAndAtomics`,
`fillModeNonSolid`, `shaderInt64`, `textureCompressionBC` y la versión de Vulkan.

## Controles táctiles

- Toda la pantalla es el ratón: un dedo abajo es clic izquierdo donde toca, un dedo que se mueve arrastra el
  puntero, y al levantarlo se suelta el clic. La emulación de ratón de SDL no se usa para esto.
- Botón **A** (abajo a la derecha): el botón A del mando virtual, para "Press A to Start" y los menús que lo piden.
- **Clic der.** (mantener): clic derecho en la última posición del puntero. Cancela o excava.
- **Pala**: tecla X. **Pausa**: Escape.
- Pendiente: el resaltado al pasar el ratón (PvZ lo usa en PC) no tiene equivalente todavía; un toque es
  siempre un clic.

## Bases de otros repos (búsqueda)

Lo que encontré y lo que aporta a este port:

- **Rayman Origins Android** (BelmanteGu/RaymanOriginsRecomp): ReXGlue, Vulkan, touch. Indica que Mali funciona
  "vía renderer de fallback" en dispositivos Vulkan 1.1.
- **GTA IV Mali** (prollynotzjay/LibertyRecompAndroidMaliVer): probado en Mali-G720. Aporta el requisito de
  `shaderInt64`, un workaround de `shaderClipDistance` y la decodificación de BC al cargar.
- **X-Men Origins: Wolverine** (Dracula-Reborn): ReXGlue v0.11.0, controles táctiles y importación por Scoped
  Storage. Referencia para la importación y el overlay.
- **Blue Dragon** (JayElDragon): ReXGlue, controles táctiles, un fix de drivers Turnip.
- **The Simpsons Game** (codepdbh): SDL3 y Vulkan 1.1.
- **GoldenEye Recomp**: solo Adreno; declara Mali sin `vertexPipelineStoresAndAtomics` como no soportado.
- **Crash of the Titans**: no encontré un port Android con ese nombre en la búsqueda.

De Earthworm Jim HD (base del workflow y de los parches) se tomó la estructura Gradle, el workflow y los 11 parches.

## Riesgos abiertos, en orden

1. **Codegen de PvZ en Linux.** Puede dejar direcciones sin resolver (EWJ tuvo `Unresolved b target`).
   Si pasa, `config/analysis.toml` necesita entradas como las de `overrides_v010.toml` de EWJ.
2. **Compilación NDK.** El CMake de Android y la lista de fuentes no están compilados. Si algún `#ifdef _WIN32`
   no tiene rama no-Windows, el error saldrá aquí.
3. **Importación en el teléfono.** El paquete se copia por SAF a `files/pvz/import/package.bin` y el juego lo
   importa con su diálogo ImGui. Hay que probar el flujo completo y el diálogo de la versión completa.
4. **Renderizado y rendimiento en Mali.** Sin dispositivo no hay FPS ni capturas.
5. **Entrada táctil real.** La emulación de ratón de SDL y los eventos inyectados necesitan una prueba en
   dispositivo; la sintaxis ya compila contra SDL 3.2.0.

## Secretos y uso

1. `PVZ_XEX_URL`: URL privada de tu `default.xex` (versión 0.0.1.4, SHA-256 en `config/game.lock.json`).
   Opcional: `PVZ_XEX_TOKEN`.
2. Opcional, para firmar: `PVZ_KEYSTORE_B64`, `PVZ_KEYSTORE_PASSWORD`, `PVZ_KEY_ALIAS`, `PVZ_KEY_PASSWORD`.
3. Lanzar **Actions → Android APK (PvZ, ReXGlue v0.10) → Run workflow**. El APK aparece en los artefactos
   (`pvz-android-apk`).
4. En el teléfono: instalar, elegir tu paquete XBLA o imagen `.iso`, y jugar.

El repo no contiene datos del juego, y el APK tampoco.
