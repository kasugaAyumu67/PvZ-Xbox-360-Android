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

## Sesión 2: pantalla completa, controles, registro de rendimiento

Cambios en esta sesión (solo en la capa Android; el código del juego y el SDK no cambian):

| Pedido | Qué se hizo | Estado |
|---|---|---|
| Ocultar barra de estado y de navegación | `GameActivity` vuelve a ocultarlas al reanudar, al recuperar el foco y **una vez por segundo** mientras el juego está delante. SDL3 vuelve a mostrar las barras al crear su ventana, por eso una sola llamada en `onCreate` no bastaba (se veían en la captura). | Sin probar en dispositivo |
| Controles táctiles | La columna de botones respeta los recortes de cámara y la barra de navegación cuando aparece de forma transitoria. Se puede plegar con la pestaña lateral, para no tapar el jardín, y se atenúa tras 3 s sin toques. Respuesta háptica al pulsar. | Sin probar en dispositivo |
| Registro de rendimiento | Interruptor **Registrar rendimiento** en la pantalla de inicio. Crea `logs/android-perf-<fecha>.log` en la carpeta de la app, con una línea por segundo: CPU del proceso, CPU por hilo (con nombre), reloj de cada núcleo, temperatura de batería, estado térmico y memoria PSS. Activa también `--pvz_hitch_profile=true`, el perfilador de bloqueos del juego, que escribe en la misma carpeta. Se conservan los 5 últimos. | No compilado: revisado a mano (no hay compilador Kotlin ni NDK en el entorno) |
| Ultrawide sin estirar | **No implementado todavía.** Ver el plan abajo. | Pendiente |

### Cómo sacar el registro del teléfono

1. En la pantalla de inicio, marca **Registrar rendimiento**, pulsa Jugar y juega un rato (un nivel completo, por ejemplo).
2. Vuelve a la pantalla de inicio y pulsa **Exportar último registro a Descargas**. El archivo queda en
   `Descargas/PvZ/android-perf-<fecha>.log`, que puedes abrir o compartir desde la app de archivos. No hace falta
   depuración USB ni root, y funciona con el APK de versión.
3. Lee primero la columna `top=`: el hilo con más CPU en los segundos lentos dice dónde se atasca. Si `cpu` está
   cerca de 100 % y un solo hilo domina, el cuello de botella es ese hilo. Si `mhz` cae y `therm` sube, es
   térmico. El perfilador del juego (`hitch` en el mismo archivo o en `logs`) indica qué hacía el hilo de juego
   durante cada bloqueo de más de 50 ms.

Limitación: la app no puede leer la GPU. Si el hilo de juego espera y la CPU está baja, el cuello está en la GPU
o en la sincronización con ella; eso se ve en el perfilador del juego, no aquí.

### Ultrawide sin estirar: qué falta y por qué

El marco del juego es 1280×720 (16:9). Hoy el presentador del SDK (`present_letterbox=true`) lo centra y deja
barras negras a los lados en pantallas más anchas. Para llenar esas franjas sin estirar hace falta una de estas dos
cosas, y ninguna se puede escribir a ciegas:

1. **Presentador del SDK (recomendado a corto plazo).** Un parche nuevo en `native-android/sdk-patches/` que, en el
   shader de presentación, escale el marco a la altura de la ventana y rellene las franjas con las columnas de los
   bordes del propio marco (muestreo con borde fijo, y un desenfoque suave). Eso da una pantalla sin barras y sin
   estirado, con el juego original en el centro. Se necesita el código del presentador de `rexglue-sdk` v0.10.0
   (la ruta de Vulkan del shader de presentación). Con ese código se escribe el parche y se prueba en CI.
   Hay que actualizar también `MapPointer` (`src/pointer_mapping.h`): hoy asume que el marco ocupa el 16:9 centrado,
   y con relleno el marco sigue centrado, así que el mapeo de toques no cambia en lo esencial; lo que cambia es
   que los toques en las franjas no deben contar como clic sobre el tablero.
2. **Lienzo más ancho (a largo plazo).** Renderizar el juego a una anchura mayor (por ejemplo 2.2:1) y colocar la
   interfaz centrada. Exige entender el diseño de la interfaz y de la cámara del juego (`camera_compat.cpp`,
   `widget_tree.h`). Es más trabajo, pero el resultado sí amplía el área de juego, no solo la rellena.

Necesito una de estas dos cosas para seguir: el código de `rexglue-sdk` v0.10.0 (o solo el presentador de
Vulkan), o un log de la compilación de CI que muestre su estructura.

### Qué probar en el teléfono (en orden)

1. Ver si la barra de estado y la de navegación siguen apareciendo tras abrir el juego y tras girar el móvil.
2. Activar el registro, jugar un nivel y revisar el archivo: `top=` y `therm=`.
3. Plegar y desplegar la bandeja con la pestaña; comprobar que A, Pala, Pausa y Clic der. funcionan.
4. Probar la pantalla de título: "Press A to Start" debe responder al botón A.

### Sesión 3: no se podía iniciar tocando la pantalla

Causa: `pvz_mouse_cursor` está apagado por defecto (en escritorio solo se enciende con `-Mouse`), y `CaptureButton`
descarta todo clic si está apagado. El toque llegaba como movimiento, pero nunca como clic: ni el título ("Press A
to Start" acepta un clic izquierdo en `TitleClick`), ni menús, ni niveles respondían al dedo. Además, un toque en las
franjas negras no hacía nada, porque `MapPointer` solo acepta puntos dentro del marco.

Cambios (`src/pvz_app.h`, `src/pointer_mapping.h`):
- En Android, `pvz_mouse_cursor` se activa por defecto (`SetDefault`, como los demás valores de Android). Escritorio no cambia.
- En Android, un toque en las franjas se lleva al borde más cercano del marco (`ClampToPicture`), así que tocar en
  cualquier parte de la pantalla llega al juego. Escritorio conserva el comportamiento de antes.

Referencia: el repo `crashott-pc` hace lo mismo: en los menús el táctil es el ratón, y los prompts del juego son
pulsables (`docs/internals/android_port.md`, "Touch controls" y "Clickable prompts").

Pendiente de probar en teléfono: que el título arranque con un toque (con y sin barras negras), y que los menús y los
niveles respondan al dedo. Si el título arranca pero el juego vuelve a los prompts de controlador, es
`pvz_input_auto_switch` (el botón A virtual cuenta como mando físico); se puede apagar en Android si molesta.
