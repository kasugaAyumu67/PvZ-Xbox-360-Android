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

### Sesión 4: audio entrecortado y rendimiento (análisis del log del 2026-12-08)

**Qué dice el log** (`android-perf-20261208-185240`, 85 s, Xiaomi 2602BPC18G, MT6991, 8 núcleos, sin estrangulamiento térmico: `therm=0`, batería 41 °C):

| Medida | Valor |
|---|---|
| CPU del proceso | media 121 %, máximo 230 % (de un núcleo = 100 %) |
| `mali-compiler` (compilación de shaders del driver Mali) | media 17 %, activo en 72 de 77 segundos |
| `GPU Commands` (hilo de comandos GPU del emulador) | media 47 %, 40 % o más en 67 de 77 segundos |
| `Main XThread` (juego) | media 23 % |
| Memoria PSS | 910 MB al inicio, 1.856 MB al final; sube en escalones de 130 a 350 MB |
| **Paradas del proceso** | cada ~10 s el muestreo no corre durante 1–2 s: huecos en t = 4–6, 15–17, 25–27, 35–37, 46–48, 56–58, 66–68, 77–79 |

Lectura:
1. **El cuello de botella es el driver Mali compilando shaders y pipelines durante la partida, no el juego.** Un
   compilador activo casi todo el tiempo significa pipelines que se crean de nuevo en vez de reutilizarse. Eso
   produce bloqueos en el hilo del render, y encaja con las paradas.
2. **Hay una parada periódica de 1–2 s cada ~10 s.** No la encuentro en el código de PvZ ni en el de s4ep1. El
   registro ahora la marca con una línea `PARADA t=…s duracion=…s`. Para saber qué hace el hilo de juego en ese
   momento hace falta el perfilador de bloqueos (`--pvz_hitch_profile=true`, que el registro activa): sus líneas
   dicen dónde se queda el hilo de juego en cada bloqueo de más de 50 ms.
3. El reloj de los núcleos grandes va de 798 MHz a 1800 MHz en pocos segundos: el hilo grande se queda inactivo
   esperando a la GPU, y el sistema baja su frecuencia.

**Lo que sí se aplicó:**
- `PerfLogger.kt`: línea `PARADA` por cada hueco de muestreo mayor de 1,5 s.
- `src/android/audio_pace.h`: copia del marcapasos de audio de s4ep1 (es la regla de reloj de ps3recomp, MIT).
- `tests/audio_pace/test_pace_rule.cpp`: prueba en el host de la regla. Compila y pasa aquí:
  `g++ -std=c++17 -O2 -Isrc/android -o /tmp/pace_rule tests/audio_pace/test_pace_rule.cpp && /tmp/pace_rule`
  Con un dispositivo que pulsa 2 bloques cada 2 periodos: 11 pares de 3000 bloques (0,4 %).

**Lo que NO se aplicó, y por qué:**

*Audio.* El arreglo de s4ep1 no es solo un archivo. Su driver AAudio (`s4_aaudio_driver.cpp`, 562 líneas) depende de
cambios en el SDK: `initial_permits()`, `SetPendingInitialPermits`, la fábrica `CreateDriver`, `ConfigureAudioBackend`
y cvars como `audio_android_prefill`. Esos cambios están en `audio_driver.{h,cpp}`, `audio_system.{h,cpp}` y
`sdl_audio_driver.cpp` del SDK de s4ep1, que es un fork. PvZ compila ReXGlue v0.10.0 limpio más sus parches. Copiar el
driver sin esos cambios no compila, y no puedo generar el parche del SDK sin su código base de 0.10.0, que no está en
los zips. La causa que s4ep1 encontró es el mutex `frames_mutex_`: el callback del dispositivo espera al hilo de
audio del juego. Lo que falta para portarlo: el código de `audio_driver`, `audio_system` y `sdl_audio_driver` de
ReXGlue v0.10.0 (o el diff de s4ep1 contra esa versión).

*FPS / caché de pipelines.* La solución de fondo para `mali-compiler` es persistir el `VkPipelineCache` en disco
entre arranques, para que la GPU no recompile lo que ya vio. Eso está en el SDK (el presentador y el backend Vulkan),
no en este repo, y no puedo verificarlo sin el código. Tampoco lo he adivinado.

**Repo de PC: qué hace que vaya a más FPS.** Revisé `pvz-console-edition-master` contra este port:
- Limitador de frames: `FrameClock` (`startup_video.cpp`) mide el ritmo tras cada swap del juego. Su parte portable
  sí corre en Android: cuando DXGI no está disponible, usa el temporizador de `pvz_frame_limit` (60 FPS). Es decir, en
  Android el juego ya va a 60 FPS como tope, y no sin límite. El aviso "DXGI synchronization binding unavailable" del
  log es solo del intervalo de presentación de Windows.
- Presentación: el arreglo de PC que evita que las presentaciones se repitan (`achievement_toast.h`, toast registrado
  solo mientras se muestra) está en el port, y los archivos son idénticos.
- Escala: PC usa `auto` (resolución mayor). En Android está en 1x a propósito, por la tasa de relleno de Mali.

Conclusión: el repo de PC no tiene un truco de FPS que no esté ya en el port. Su velocidad viene de la GPU
(D3D12 en una tarjeta dedicada). Lo que cuesta en el teléfono es la compilación de pipelines de la GPU móvil.

**Qué probar después:** con la versión nueva, revisar la línea `PARADA` y el hilo de juego en el perfilador de
bloqueos durante esa parada. Si el bloqueo cae en la creación de pipelines, el siguiente paso es el caché persistente
del SDK; si cae en un hilo de juego, es código del juego.

### Sesión 5: registro de audio, límite de FPS y launcher desplazable

- **Registro de audio.** Con *Registrar rendimiento* activado, el juego escribe una línea por segundo en sus logs:
  `PvZ audio 1 s: blocks 188, longest gap X ms, gaps over 20 ms N, RMS R`. Mide cada entrega de bloques de audio al
  dispositivo: un hueco mayor de 20 ms es el que se oye como corte. Si los huecos coinciden con las líneas `PARADA`
  del registro de rendimiento, el corte viene de una parada del proceso; si no, viene del productor de audio.
  Se activa con `--pvz_audio_trace=true` (la misma bandera que el registro).
- **Límite de FPS.** En el launcher, un deslizador: 60 (por defecto), 75, 90, 100. Se pasa al juego como
  `--pvz_frame_limit`. El juego dibuja como máximo 100 cuadros por segundo (sus pasos de simulación son de 10 ms), así
  que por encima de 100 no cambia nada. Subir el límite pide más GPU: en el log actual la GPU ya va al 47 % de media
  con 60, así que puede empeorar los bloqueos en vez de mejorar el FPS. La prueba es comparar la línea `PARADA` y el
  `mali-compiler` a 60 y a 90.
- **Launcher.** La pantalla de inicio está dentro de un `ScrollView` y se desliza de arriba abajo, también en
  horizontal.

### Sesión 6: corrección del análisis anterior y exportación de todos los logs

Log analizado: `android-perf-20261208-195107` (597 muestras en 659 s, `limite_fps=90`, sin líneas `PvZ audio`).

- **Corrección.** En la sesión 4 dije que había una parada del proceso de 1–2 s cada ~10 s. No está probado. Este log
  no tiene ninguna línea `PARADA`, aunque tiene 60 huecos de un segundo, cada ~10,5 s. Eso significa que el proceso
  sí se muestreó en el segundo hueco; lo que falló fue la muestra: una excepción dentro de `sample()`, que
  `runCatching` se tragaba sin escribir nada en el archivo. Ahora cualquier excepción se escribe como línea `ERROR`, y
  las paradas se miden entre despertares, así que las dos cosas quedan registradas.
- **Lo que sí muestra el log.** El driver Mali compila durante toda la sesión: `mali-compiler` promedia 30 % (máx. 42 %)
  en los primeros 100 s y en el resto (26 % y 31 %). No es calentamiento: se crean pipelines nuevos sin parar. `GPU
  Commands` promedia 66 %. La memoria sube de 907 MB a 1.544 MB (pico 1.814 MB).
- **Exportación.** *Exportar registros* ahora copia hasta 8 archivos de la carpeta `logs` a `Descargas/PvZ`: los
  registros de rendimiento y los logs del juego, donde están las líneas `PvZ audio 1 s`.
- **Audio.** Sin líneas de audio no hay diagnóstico. Con esta versión, el log del juego trae las líneas
  `PvZ audio 1 s` (huecos entre entregas de bloques, RMS). El arreglo real sigue dependiendo del código del SDK de
  ReXGlue v0.10.0 (`src/audio/`, `src/ui/vulkan/`), que no está en los zips.

### Sesión 7: el SDK 0.10.0 real, audio y caché de pipelines de Vulkan

Con el código fuente de ReXGlue v0.10.0 (`rexglue-sdk-0_10_0.zip`) se pudieron ver las dos causas en el propio SDK.
Dos parches nuevos en `native-android/sdk-patches/`, que CI aplica con los demás (`git am`, 14 en total).

**0013, audio: el callback de SDL ya no retiene el mutex durante la escritura.** `SDLAudioDriver::SDLCallback` (`src/audio/sdl/sdl_audio_driver.cpp`) tomaba `frames_mutex_` y lo mantenía mientras convertía el bloque y llamaba a `SDL_PutAudioStreamData`, que puede bloquear. El productor (`SubmitFrame`, el worker de audio del juego) toma el mismo mutex, así que esperaba al dispositivo. El parche toma el mutex solo para tocar la cola; convierte y escribe fuera del lock, y devuelve el bloque al pool bajo el lock. El permiso del semáforo se libera igual que antes (después de escribir el bloque), pero fuera del lock.
- Modelo en el host (`tests/sdk_patches/test_audio_callback_lock.cpp`, dispositivo a 5,33 ms y productor con jitter): con el mutex retenido, el productor espera 78,8 ms en total (máximo 1,6 ms); con el mutex libre, 0,1 ms. Los bloques llegan en orden y una sola vez en ambos casos.
- Es un modelo: el efecto en el teléfono lo dirá el log (`PvZ audio 1 s`, líneas `gaps over 20 ms`).

**0014, rendimiento: el SDK nunca creaba un `VkPipelineCache`.** Todas las llamadas a `vkCreateGraphicsPipelines` usaban `VK_NULL_HANDLE` como caché. El SDK sí guarda las *descripciones* de los pipelines en disco, pero en cada arranque tiene que volver a compilarlas todas en el driver, y en un Mali eso es el trabajo de `mali-compiler` del log. El parche:
- añade `vkCreatePipelineCache`, `vkDestroyPipelineCache` y `vkGetPipelineCacheData` a la tabla de funciones de dispositivo (`device_1_0.inc`);
- crea el caché al inicializar el almacenamiento de shaders, a partir de `cache/shaders/shareable/<título>.vkpc` (los datos que el driver rechace se ignoran y el caché empieza vacío);
- lo guarda cada 64 pipelines nuevos y al apagar, de forma atómica (archivo temporal y renombrado);
- usa el caché en `vkCreateGraphicsPipelines` bajo un mutex, porque la especificación de Vulkan exige sincronización externa del handle. Eso serializa la creación: con caché caliente cada creación es rápida, así que el coste debería ser pequeño; hay que medirlo.
- El helper de archivo (`include/rex/graphics/vulkan/pipeline_cache_file.h`) no depende de Vulkan y se prueba en el host: `tests/sdk_patches/test_pipeline_cache_file.cpp`, 6 casos, pasa.

**Verificado:**
- Los 12 parches de PvZ siguen aplicando en orden sobre el SDK del zip, y después los nuevos 0013 y 0014 (`git am` completo, sin conflictos).
- Las pruebas del host de los dos puntos pasan.

**No verificado (no hay NDK ni los submódulos de SDL3, Vulkan ni fmt en el zip):** la compilación de `pipeline_cache.cpp` y `sdl_audio_driver.cpp`. Lo revisé a mano contra los tipos y los nombres del SDK. CI es la primera compilación real.

**Qué probar:**
1. Compilar (CI). Si falla, el error saldrá en `pipeline_cache.cpp` o `sdl_audio_driver.cpp`.
2. Primer arranque: el log del juego debe decir `VulkanPipelineCache: driver pipeline cache ready (0 bytes loaded ...)`. Tras una partida, existe `cache/shaders/shareable/584109FF.vkpc`.
3. Segundo arranque: `... (N bytes loaded ...)`, y el registro de rendimiento debe mostrar `mali-compiler` mucho más bajo durante los primeros segundos y en las escenas ya vistas.
4. Audio: comparar `gaps over 20 ms` antes y después del parche 0013.

### Sesión 8: audio por AAudio directo (arreglo de s4ep1) y ReXGlue

**Origen.** s4ep1-xbla-android-port tenía el mismo problema de audio (huecos y ritmo irregular). Su arreglo tiene
dos partes: un driver que manda el audio del juego directo a AAudio, sin el stream de SDL
(`app/src/android/s4_aaudio_driver.cpp`), y un marcapasos que libera los permisos del juego a un ritmo de reloj de
5,33 ms (`s4_audio_pace.h`, la regla de ps3recomp). Lo aplicado aquí es ese diseño, adaptado a PvZ.

**Qué cambia en el SDK (parche nuevo `native-android/sdk-patches/0015-...`, va después del 0014):**
- `AudioDriver::initial_permits()` y `SetPendingInitialPermits()`: cada driver sabe cuántos permisos recibió al
  crearse. Antes, el driver partía de cero aunque el semáforo ya tuviera permisos.
- `AudioSystem`: en Android, el juego hace `audio_android_prefill` (3) tramas por adelantado al arrancar, en vez de
  llenar la cola entera. `audio_maxqframes` pasa a 32 en Android (el marcapasos necesita más de 8 bloques de cola).
- Prioridad nice -16 para el hilo de audio (`audio_android_nice`), si el teléfono la concede.
- Se aplica también en `Restore`.

**Qué cambia en el port (no es SDK):**
- `src/android/pvz_aaudio_driver.cpp` (+ `.h`): driver AAudio directo y marcapasos. Usa `audio_pace.h`, que ya estaba
  copiado en la sesión 4. Si AAudio no abre, cae al driver SDL del SDK, así que el juego siempre tiene sonido.
- `src/pvz_app.h`: en Android, `OnPreSetup` llama a `ConfigureAudioBackend`. El escritorio no cambia.
- `native-android/CMakeLists.txt`: compila el driver y enlaza `aaudio`.
- Cvars nuevas: `pvz_android_aaudio` (apagar = volver al driver SDL), `pvz_audio_android_low_latency`,
  `pvz_audio_android_buffer_bursts`, `pvz_audio_android_callback_nice`, `pvz_audio_underrun_fade_ms` (5 ms).
- A diferencia de s4ep1, no hay ajuste de cola por margen (`audio_android_queue_margin`) ni top-up por pulsos: el
  marcapasos siempre está encendido. Son caminos que s4ep1 dejó apagados por defecto.

**Parche 0013 (SDL) se mantiene**: sigue siendo el driver de respaldo.

**Sin verificar.** No hay NDK, ni submódulos de fmt, spdlog ni SDL3 en el zip, así que el driver no se ha compilado
ni revisado con el compilador (ni siquiera la sintaxis). Los parches del SDK sí: se aplican en orden sobre el 0.10.0
del zip, con `git am`, sin conflictos. La primera compilación real es CI. Probar en el teléfono antes de dar el audio
por bueno.

**Qué mirar en el log (con *Registrar rendimiento* y `--pvz_audio_trace=true`):**
- `[aaudio] stream started: asked 48000 Hz / 2 ch, got ...`: si "got" no es 48000 Hz, el audio va a velocidad o tono
  incorrectos.
- `[aaudio pace] 10 s: ... blocks released by the clock, ... skipped ...`: `skipped` alto = el dispositivo va más
  lento que el reloj; cola máxima cerca de 20 = el marcapasos la mantiene bien.
- `[aaudio] 10 s: ... longest gap between callbacks ...`: el hueco más largo entre entregas del dispositivo.
- `PvZ audio 1 s: ... gaps over 20 ms N`: el criterio de la sesión 5. Comparar con la versión anterior.

**ReXGlue, versión más reciente.** El port sigue en **v0.10.0** (CI lo fija y el zip subido también). Buscando
en público aparecen:
- **v0.10.1**: una publicación del 7 de noviembre de 2026 (ACV-Linux 2.2) la usa.
- **v0.11.0**: varios proyectos la usan en diciembre de 2026 (Blitz: The League, BioShock 1 Android y X-Men Origins
  Wolverine Android).

No se ha podido leer el changelog oficial de 0.10.1 ni de 0.11.0 desde aquí, así que no se sabe qué cambió.
Subir a 0.11.0 requiere su código fuente (zip o tag) para generar los parches contra esa base. Es un paso aparte: hay
que hacerlo después de comprobar el audio, para no mezclar dos cambios en una prueba.

### Sesión 9: opciones, trucos, controles y guardados del launcher (según `layout_de_las_opciones.txt`)

Orden de trabajo: de lo más fácil a lo más difícil; el ultrawide queda el último.

| Punto del layout | Estado | Qué hay |
|---|---|---|
| 1. Guardados del juego (importar/exportar) | Eliminado en la sesión 12 | Se quitó el exportador e importador (`SavesActivity`, `SavesHelper`, `GameSession`). Ver sesión 12. |
| 2. Opciones | Hecho | Pantalla *Rendimiento*: límite de FPS, VSync, resolución de render, driver de audio (AAudio o SDL) y baja latencia. *Juego*: modo de ratón, pausa al salir, intro, idioma. *Extras*: página limbo. Pantalla: 16:9 con bordes o estirada. |
| 3. Trucos | Parcial | Los 7 códigos del PC (con su altura de árbol), árbol muy alto, soles infinitos, dinero infinito, minijuegos desbloqueados y la página limbo funcionan. Pendientes: jardín zen completo, logros y «desbloquear todo». |
| 4. Controles | Hecho (sin probar) | Tres modos: ratón táctil, botones táctiles, mando Bluetooth. Cruceta o joystick. Botones A, B, X, Y, LB, RB y Start. Editor: arrastrar, tamaño (50–200 %) y opacidad (20–100 %). Remapeo de cada botón del mando. |
| 5. Ultrawide sin estirar | Pendiente (último) | Sin cambios. Ver la sección de sesión 2. |
| 6. Registro y exportar logs | Sin cambios | |

#### Opciones: qué se pasa al juego

`GameOptions` pasa cada opción tocada como `--<cvar>=<valor>`, igual que antes. Se añadieron `pvz_android_aaudio`
y `pvz_audio_android_low_latency` (cvars que ya existían en `src/android/pvz_aaudio_driver.cpp`).

#### Trucos: cómo funciona cada uno

- **Códigos del PC** (`mustache`, `trickedout`, `future`, `sukhbir` desde el inicio; `pinata`, `dance`, `daisies` al
  llegar a 1000, 500 y 100 pies). Usan los mismos flags que el menú Cheats del juego (`LawnApp +0xAA0`), con la misma
  regla de altura de `pc_menus.cpp`. Se escriben una vez, cuando la altura lo permite, y no se vuelven a tocar.
- **Árbol muy alto**: `profile +0x2E8` (altura en pies) sube a 5000 si está más bajo. Nunca baja.
- **Soles infinitos**: `board +0x55F4` se repone a 9990 mientras el tablero esté vivo (la misma dirección que escribe
  `replay_fixtures.cpp`).
- **Dinero infinito**: `profile +0x220` (las monedas de la tienda, la misma que registra `service_mouse.cpp`) se repone a 99999.
- **Minijuegos desbloqueados**: hook de `LawnApp::GetNumTrophies` (`sub_821AB788`) con página 1: responde 20 (el total).
  La pantalla de desafíos abre la fila N mientras N < trofeos + 3, y la página limbo se abre con el mismo número.
  *Sin probar:* si el juego comprueba además el registro de cada desafío para empezar la partida, las filas se
  verán abiertas pero podrían no arrancar. Hay que probar con cada una de las 20.
- **Página limbo**: es la opción `pvz_test_bonus_unlocked` de Opciones; el truco es la misma opción.

Pendiente, con la razón:
- **Jardín zen completo**: faltan los offsets de todas las plantas y escenarios desbloqueables. Solo se conocen
  `profile +0x3FC`, `+0x418` y `+0x420` (compras de la zona del jardín), no la tabla completa.
- **Logros**: el desbloqueo pasa por `rex::system::AchievementManager`, que no está en el zip. Hace falta su API.
- **Desbloquear todo**: depende de los dos anteriores; se deja deshabilitado para no prometer lo que no hace.

#### Controles: qué hay y cómo se conecta

- **Pad virtual nativo** (`native-android/android_input_pvz.cpp`): `padNative` ahora envía los bits XInput completos
  (cruceta, Start, Back, LB, RB, A, B, X, Y) a los botones SDL correspondientes, y `padAxisNative` manda el stick
  izquierdo (`SDL_SetJoystickVirtualAxis`). Antes solo existía el botón A.
- **`GamepadOverlay.kt`**: los controles táctiles. Una cruceta (4 direcciones, combinables en diagonal) o un
  joystick que mueve el cursor del juego, como en consola. Solo envía al pad; en modo edición solo selecciona y arrastra.
- **`ControlsEditorActivity.kt`**: el editor. Los valores se guardan al instante; «Restablecer» vuelve a los valores por
  defecto.
- **`ControlsPrefs.kt`**: modo, cruceta/joystick, posición/tamaño/opacidad de cada control y el remapeo. Las
  posiciones son fracciones del área útil (sin recortes de cámara ni barra de navegación), así que sirven en cualquier
  pantalla.
- **Remapeo**: `GameActivity.dispatchKeyEvent` traduce el botón físico que el jugador asignó a la acción al código
  estándar que espera el juego. Asignar un botón que ya usa otra acción intercambia las dos, así que nunca hay dos
  acciones en el mismo botón.
- **Modos**: *Ratón táctil* conserva la capa de ratón de siempre (`TouchOverlay`). *Botones táctiles* pone
  `GamepadOverlay`. *Mando Bluetooth* no pone ninguna capa táctil.

Límites conocidos:
- El remapeo cubre los botones de acción y Start. No remapea las cruces ni los sticks físicos.
- «Cualquier mando Bluetooth» depende de que Android/SDL lo reconozca con su mapa estándar. Los mandos con mapas
  raros pueden enviar otros códigos; el remapeo los ve como botones sueltos.
- El menú Teclado del juego (`PC Settings → Keyboard`) sigue dentro del juego, no en el launcher.

#### Verificación de esta sesión

- **Sin compilar.** No hay `kotlinc`, Gradle ni NDK en el entorno. Los archivos Kotlin se revisaron a mano: recursos
  (todos los `R.string` existen), llaves y paréntesis balanceados, XML bien formado.
- **C++ del pad virtual:** `g++ -std=c++23 -fsyntax-only -Wall -Wextra` contra cabeceras SDL3 de mentira con las mismas
  firmas. Valida la sintaxis del archivo, no el SDK real.
- **Trucos del juego (`pc_menus.cpp`, `bonus_games.cpp`):** no compilados. Los offsets ya aparecen en el código del repo
  (`service_mouse.cpp` lee las monedas, `pc_menus.cpp` la altura del árbol, `replay_fixtures.cpp` escribe los soles), pero
  nunca se han escrito desde un truco. El hook de trofeos sigue el mismo patrón que `sub_821A32C0`.

#### Qué probar en el teléfono (en orden)

1. Compilar (CI). Un fallo en `GamepadOverlay.kt` o `ControlsEditorActivity.kt` saldrá ahí.
2. *Controles → Botones táctiles*: pulsar A y B en el título y en un nivel. Mover la cruceta y el joystick; el cursor debe seguirlo.
3. *Controles → Editar botones*: arrastrar, cambiar tamaño y opacidad, salir y volver a entrar; los valores deben seguir.
4. *Controles → Mando Bluetooth*: asignar A a otro botón y comprobar que el juego responde al nuevo botón y no al anterior.
5. *Trucos*: activar «Soles infinitos» y comprobar que la cifra no baja al plantar. Activar «Minijuegos desbloqueados»
   y entrar a dos filas de la página de minijuegos; luego probar que una de ellas arranca de verdad.

### Sesión 10: opciones que no hacían nada, teclado del PC y rendimiento medido

Logs analizados: `android-perf-20261209-075448` (322 s), `-114303` (29 s) y `-141853` (20 s), Xiaomi 2602BPC18G, MT6991,
`limite_fps=90`, `therm=0` en todo momento (sin estrangulamiento térmico).

**Qué dicen los logs (cifras medidas, no estimadas):**

| Log | CPU media | GPU Commands | mali-compiler (1.er tercio → último) | PSS |
|---|---|---|---|---|
| 07:54 (322 s) | 164 % | 61 % | 27 % → 29 % (todo el tiempo) | 939 → 1.887 MB |
| 11:43 (29 s) | 134 % | 43 % | 7 % → 29 % | 929 → 1.861 MB |
| 14:18 (20 s) | 144 % | 41 % | 6 % → 27 % | 921 → 1.725 MB |

Lectura:
1. **El caché de pipelines (parche 0014) parece funcionar en arranques posteriores.** En los dos logs cortos, `mali-compiler`
   empieza en 6–7 %, frente al 27–29 % constante del primero, que es el arranque con el caché vacío. Vuelve a subir al
   27–29 % cuando aparecen escenas nuevas: esas pipelines aún no están en el caché. Es una inferencia de tres logs, no
   una medida directa del caché; la prueba definitiva es la línea `VulkanPipelineCache ... (N bytes loaded ...)` del log
   del juego.
2. **La memoria sube a ~1,8–1,9 GB en los tres logs y se estabiliza**, no hay fuga continua.
3. **No hay estrangulamiento térmico ni paradas de más de 2 s.** Los huecos de 2 s son el intervalo de muestreo.
4. **Los logs no traen líneas `PARADA`, aunque tienen huecos de 2 s.** `PerfLogger.kt` ya las escribe desde la sesión 6,
   así que estos logs se generaron con un build anterior a ese cambio. Conviene repetir la prueba con el APK actual.
5. Los logs no registran FPS. Esta sesión lo arregla (ver abajo).

**Opciones que no hacían nada (corregido):**
- **Sincronización vertical**, activada por defecto, **no tenía efecto en Android.** El ritmo de DXGI (`display_sync.cpp`)
  solo existe en Windows; en el teléfono `InstallDisplaySync` y `WaitForDisplayRefresh` devuelven `false`. El ritmo lo
  pone siempre el temporizador de `FrameClock` con `pvz_frame_limit`. Ahora, en Android, *sincronización vertical* significa
  *ritmo de la pantalla*: el límite pasa a ser el refresco del panel (60–100 Hz, tope 100), y el deslizador de FPS se
  desactiva y muestra el valor que se usará. Por defecto está **desactivada**, para que el teléfono siga a 60 FPS como antes
  y no suba la carga de GPU sin que el jugador lo pida. El límite de FPS sí funcionaba: se pasa con `--pvz_frame_limit`
  y lo aplica `FrameClock`.
- **Límite de FPS**: el registro de rendimiento ahora muestra el límite efectivo y si VSync está activo.
- **Importar guardados**: un archivo que no es zip se decía "no contiene guardados"; ahora dice "no se pudo leer".

**Lo que se añadió:**
- **Teclado (PC)** en *Controles del juego*: pala, captura de pantalla y semillas 1 a 0, tomadas del repo de PC
  (`key_bindings.cpp`, cvars `pvz_key_*`). Se capturan con una tecla física o Bluetooth; solo letras, números y F1 a F12.
  Si una tecla ya la usa otra acción, se intercambian, como en el remapeo del mando. `KeyboardPrefs.kt`.
- **Contador de FPS en el registro**: `FrameClock` escribe `frame pacing: X FPS` también con `--pvz_hitch_profile` (que
  activa el registro de rendimiento). Así cada log dice qué FPS dio el límite de verdad. (`src/startup_video.cpp`)

**Cosas del repo de PC que no entran en el launcher:** el modo de pantalla (ventana, pantalla completa, sin bordes) queda
cubierto por 16:9 con bordes y estirada del layout; la sin estirar sigue pendiente, como pidió el usuario. Las demás
filas de *PC Settings* (intro, pausa, idioma, resolución, VSync, teclado) ya están en el launcher.

**Trucos: estado real (sin cambios en esta sesión).** Los trucos pendientes siguen deshabilitados, porque no hay datos
para hacerlos bien:
- **Jardín zen completo** necesita el offset de cada planta y escenario desbloqueable. El repo de PC no los tiene (solo
  `ZenGarden::OpenStore`, `game_settings.cpp`).
- **Desbloquear todos los logros** necesita la API de `rex::system::AchievementManager`, que está en el SDK, no en el zip.
- **Desbloquear todo** depende de los dos anteriores, así que sigue sin prometerse.

**Sin verificar (la primera prueba real es CI y el teléfono):**
- Compilación de `FrameLimit.kt`, `KeyboardPrefs.kt`, `OptionsActivity.kt`, `ControlsActivity.kt` y `GameOptions.kt`. No hay
  Gradle ni kotlinc en este entorno. Se revisaron a mano: todos los `R.string` existen, y los paréntesis y llaves están
  equilibrados (la comprobación de llaves da un falso positivo en `MainActivity.kt`, que no se tocó, igual que antes).
- `src/startup_video.cpp`: cambio de una condición en el registro de ritmo. Compilación de la biblioteca nativa en CI.
- Que el teclado del PC llegue al juego por `--pvz_key_*`. Probar con un teclado físico: pala con `X`, semilla 1 con `1`.

**Qué probar, en orden:**
1. Opciones → *Sincronización vertical* desactivada → el deslizador responde; con 60 FPS, la línea `frame pacing: ~60.00 FPS`
   del log del juego debe confirmarlo (activar *Registrar rendimiento*).
2. *Sincronización vertical* activada → el deslizador se desactiva y el registro muestra el refresco del teléfono (tope 100).
3. Controles → *Teclado (PC)* → cambiar la pala a otra letra, jugar, comprobar que responde a la nueva.
4. Repetir una misma partida dos veces y comparar `mali-compiler` del primer tercio del registro: debe bajar en la segunda.

### Sesión 11: lista de cosas por hacer (`cosas por hacer al port.txt`)

Estado de cada punto de la lista. Lo que no se pudo cerrar desde el entorno queda dicho con su razón.

| Punto | Estado | Qué hay |
|---|---|---|
| 1. Solo horizontal | Ya estaba | `AndroidManifest.xml`: `sensorLandscape` en todas las actividades, y `GameActivity` lo fija en `onCreate`. Nunca gira a vertical. |
| 2. Sin pantalla negra ni vuelta al launcher al minimizar | **Sin cerrar** | Depende del SDK (presentador Vulkan y pérdida de superficie al pasar a segundo plano). Ningún parche actual lo trata y el código del SDK 0.10.0 no está en este zip, así que no se puede escribir el parche a ciegas. Siguiente paso: el código del presentador de ReXGlue y el log de `adb logcat` al minimizar. |
| 3. Importar y exportar guardados | **Corregido** | Ver abajo. |
| 4. Bugs del repo de PC que afectan al juego | Pendiente | Lista grande; no se empezó. |
| 5. Mola mazo (Whack-a-Zombie) | **Diagnóstico, sin cambio de lógica** | Ver abajo. |
| 6. Soles infinitos también para cerebros en versus | **Hecho** | Ver abajo. |
| 7. Desbloquear todo | Pendiente | Ver nota sobre logros más abajo. |
| 8. Ultrawide sin estirar | Pendiente (último, como pidió) | Sin cambios. |

#### Guardados (punto 3)

Causas encontradas en el código:

1. **La protección contra importar con el juego abierto nunca se activaba.** `GameSession.running` se leía en el importador
   pero nadie lo ponía a `true`. Si el juego seguía vivo en segundo plano (pulsaste Inicio y no lo cerraste), el importador
   reemplazaba los archivos mientras el juego conservaba su perfil en memoria, y al guardar de nuevo escribía su progreso
   anterior encima. Eso encaja con «regresar niveles» y «mezclar niveles». Ahora `GameActivity` la pone a `true` en `onCreate`
   y a `false` en `onDestroy`, y el importador se niega si está activa.
2. **Un zip sin perfil podía sustituir los guardados.** `profileRoot` devolvía la carpeta del zip aunque no tuviera
   `584109FF`, así que un zip cualquiera borraba los guardados (la copia anterior quedaba en `user-before-import`, pero
   el jugador no lo sabía). Ahora el importador exige un perfil y avisa si no lo hay (`saves_import_no_profile`).
3. **Zips del PC con la carpeta anidada.** La búsqueda del perfil solo miraba un nivel. Ahora baja hasta tres niveles, así
   que sirve un zip como `runtime-data/level-1-10/user/584109FF/...`.

Archivos: `SavesHelper.kt`, `SavesActivity.kt`, `GameActivity.kt`, `res/values/strings.xml`.

Qué probar: (a) jugar, pulsar Inicio, abrir la app de nuevo, Guardados → Importar: debe decir que cierres el juego.
(b) Importar un zip exportado hace una hora, jugar un nivel, cerrar, volver a abrir: el progreso debe ser el del zip.
(c) Importar un zip que no sea de PvZ: debe avisar y no cambiar nada.

Sin verificar: no hay Gradle ni kotlinc en el entorno. Los cambios se revisaron a mano (llaves y paréntesis balanceados).

#### Soles infinitos en versus (punto 6)

En `Board.h`, `sun[2]` ocupa `+0x55F4` y `+0x55F8`. En versus, el sol es del lado de las plantas y los cerebros del lado
de los zombis (`mouse_bridge.cpp`, `PcCollect`). El truco ya escribía `+0x55F4`; ahora, en el tablero de versus, también
repone `+0x55F8` a 9990 con el mismo interruptor. Los demás modos no se tocan.

**Inferido, no medido:** que `+0x55F8` sea exactamente el contador de cerebros. Se confirma con el log del juego
(`PvZ local board mode ... resources X,Y`, activo con `--pvz_input_trace`): en versus, el segundo número debe ser el de los
cerebros del lado zombi y subir al colocar un gravestone. Archivo: `src/pc_menus.cpp`.

#### Mola mazo (punto 5)

El martillo es el cursor tipo 7 (`MouseCursor + 0x4C`). Para que aparezca y para que un toque golpee un zombi, hacen falta a
la vez: `MouseActive()` (el ratón es el dueño de la entrada), `PcMouseMode()`, `PlantMouse()` (el mando del ratón es el
jugador 1) y la mano vacía. En `PublishControllerActivity` (`mouse_bridge.cpp`), **cualquier actividad de mando le quita
la propiedad al ratón** (`pvz_input_auto_switch` está en `true`). En Android, el botón A virtual y el mando Bluetooth
cuentan como mando, así que tras pulsar A, el martillo deja de dibujarse y los toques dejan de llegar al minijuego hasta
que se vuelve a tocar la pantalla. Es la explicación más probable, pero no está confirmada.

Para confirmarla sin adivinar, se añadió `TraceWhackHammer` (`mouse_bridge.cpp`): escribe una línea
`PvZ whack hammer: mouse_active … pc_mode … plant_mouse … cursor_type …` cada vez que cambia alguna condición, solo con
`--pvz_hitch_profile` (la activa el registro de rendimiento) o `--pvz_input_trace`, y solo en Whack-a-Zombie. No cambia
el estado del juego.

Qué probar: jugar Whack-a-Zombie con el registro activado. Si el martillo falta, la última línea dirá si falla
`mouse_active` (y entonces `plant_mouse` o `cursor_type`). Si `mouse_active 0` aparece justo después de pulsar A o de usar
el mando, se confirma la causa; el siguiente paso sería no dejar que el botón A virtual cambie el dueño en Android.

#### Logros y «desbloquear todo» (punto 7)

`pc_menus.cpp` ya tiene `UnlockLauncherAchievements()`, que llama a `ListAchievements` y `UnlockAchievement` del
`rex::system::AchievementManager`. Esta sesión no la probó. Lo que sigue sin resolver es el jardín zen completo, que
necesita los offsets de cada planta y escenario desbloqueable, y por eso «desbloquear todo» sigue deshabilitado.
Las notas de sesiones anteriores decían que los logros estaban pendientes; eso ya no es exacto y debe revisarse
con una prueba real.

### Sesión 12: orientación horizontal y eliminación de guardados

**Orientación.** El manifest ya pedía `sensorLandscape`, pero el juego seguía girando a vertical. La causa está en
SDL3, no en el manifest: al crear la ventana, `SDL_androidwindow.c` llama a `SDLActivity.setOrientationBis`, y con un
hint de orientación vacío y ventana redimensionable (la que crea ReXGlue) pide `SCREEN_ORIENTATION_FULL_USER`, que
permite el retrato y reemplaza lo que había en el manifest. Verificado leyendo el código de SDL 3.2.0
(`src/video/android/SDL_androidwindow.c`, `android-project/.../SDLActivity.java`, y `SDL_GetHint` que lee variables
de entorno).

Cambio en `GameActivity.kt`: `SDL_ORIENTATIONS="LandscapeLeft LandscapeRight"` antes de `super.onCreate` (con la
misma `Os.setenv` que el resto de variables), y se vuelve a fijar `SENSOR_LANDSCAPE` en `onResume`. Con ese hint SDL
pide solo landscape (`SCREEN_ORIENTATION_USER_LANDSCAPE`). Las pantallas del launcher ya estaban en `sensorLandscape`.

Sin probar en dispositivo: que el juego no gire al mover el móvil, y que siga girando entre los dos horizontales.

**Guardados.** Se quitó el exportador e importador de guardados completo: `SavesActivity.kt`, `SavesHelper.kt`,
`GameSession.kt`, la entrada del manifest, el botón del launcher y los textos `saves_*`. El launcher queda con cuatro
áreas (Opciones, Trucos, Controles y los registros) más el botón Jugar. Los guardados siguen en la carpeta `user/` de
la app, y el registro de rendimiento sigue exportándose a Descargas como antes. La importación del paquete del juego
(el XBLA o `.iso`) no cambia.

### Sesión 13: diagnóstico desde `rayman.log` (sin probar en dispositivo)

Lo que el log del juego confirma (`rayman.log`, 8 sesiones):

1. **El contenedor de guardado nunca se abre.** Aparecen 22 fallos de apertura: `pvzsave:\game_0.dat` falla con
   `no device` (8 veces), y `game_0.dat` / `game_73.dat` fallan sin dispositivo (14 veces). El SDK abre `pvzsave` solo
   si existe `user/<xuid>/584109FF/000D0000/<nombre>/`, y ninguna sesión lo consigue. Sin ese contenedor el juego no
   puede leer el estado del tablero. Es la explicación más probable del nivel de día en el mundo de noche, pero es una
   inferencia: el log no registra las llamadas XAM de contenido.
2. **865 accesos inválidos a memoria en todas las sesiones**, a partir de unos dos segundos después del arranque, en
   `sub_825FC8B0` y `sub_822ACFC0`. Van precedidos de 27 mensajes
   `NtQueryInformationFile(XFileXctdCompressionInformation) unimplemented`. El SDK responde `INVALID_PARAMETER` y el juego
   sigue con un resultado de error. No coinciden con los fallos de guardado (2 % frente a 0.8 % esperado).

Parche propuesto: `native-android/sdk-patches/0017-xctd-answer-not-compressed-untested.patch`. Responde "no comprimido"
con éxito en vez de error. **No está probado**: hay que comprobar que desaparecen los accesos inválidos al arrancar.

Criterio para dar el problema por resuelto: en el log nuevo no hay `Guest access violation` al arrancar, no hay
`NtCreateFile FAILED` para `game_N.dat`, y un nivel de noche guardado sigue siendo de noche al cerrar y reabrir la app.
Pendiente: registrar en el SDK las llamadas `OpenContent` y `CreateContent` (ruta y resultado) para confirmar si la
carpeta del contenedor se crea.

**Corrección de CI (sesión 13).** El primer intento del parche 0017 falló en `git am` (código 128) porque estaba en formato
de diff simple, sin cabeceras `From:`/`Subject:`. Se regeneró en formato `git format-patch` y se comprobó con `git am` sobre
el `xboxkrnl_io_info.cpp` de ReXGlue v0.10.0. La clave de caché del SDK incluye el hash de `sdk-patches/**`, así que el
cambio fuerza la recompilación del SDK.

**0017 revertido.** La build con el parche 0017 mostró el diálogo «Load Error … essential game data» y devolvió al juego a
la biblioteca. Como el parche no estaba probado y la build anterior sí cargaba, se quitó de `native-android/sdk-patches/`.
La respuesta «no comprimido» probablemente no es lo que espera el cargador del juego, así que el diagnóstico de los
accesos inválidos sigue abierto. Próximo paso: un `rayman.log` de una build sin 0017 y otro con el diagnóstico de
`OpenContent`/`CreateContent`, para ver qué ruta toma el juego.

### Sesión 13 (cont.): diagnóstico del contenedor de guardado

Parche `native-android/sdk-patches/0018-diagnostic-save-container-logs.patch`: solo registros, sin cambio de
comportamiento. Escribe una línea `Content open:` / `Content create:` por cada llamada de XAM (raíz, título, tipo de
contenido, nombre del archivo, ruta calculada y si existe) y un aviso si falla `create_directories`. Comprobado con
`git am` sobre `src/system/xam/content_manager.cpp` de ReXGlue v0.10.0.

Cómo leerlo en el siguiente `rayman.log`:
- `Content open: ... exists=false` y ninguna `Content create:` después: el juego nunca crea su contenedor de guardado en
  Android. Hay que crearlo o mapearlo en el primer uso.
- `Content create: ... exists=true`: la carpeta ya existe, y el fallo está en el montaje del dispositivo `pvzsave:`.
- No aparece ninguna línea `Content`: el juego no llega a pedir el contenedor. El problema está antes, en el flujo
  de guardado.

No se corrige nada hasta leer ese log: un arreglo a ciegas ya causó la pantalla de carga fallida (0017).

**Listado de la carpeta privada en el log (sesión 13).** `pvz_app.h` escribe en `rayman.log`, en cada arranque, el árbol
de `files/pvz` (rutas y tamaños, hasta 4 niveles y 400 entradas). Sirve para ver `user/`, `pvz.toml`, `assets/` y
`cache/` sin acceso root: `PvZ app tree at ...` seguido de las entradas. Solo registra; no cambia el comportamiento.

**Corrección de compilación del 0018.** El CI falló al compilar `content_manager.cpp` (`no matching conversion ... be<XContentType>`):
`uint32_t(data.content_type)` no convierte un `be<>`. Se cambió a `static_cast<uint32_t>(data.content_type.get())`, y el
parche se regeneró y se comprobó con `git am`. El CI anterior no llegó a compilar el juego, así que el listado de
`pvz_app.h` aún no tiene prueba de compilación.

### Sesión 13 (cont.): análisis de `rayman_1.log` y guardado

Confirmado en el log:
- El contenedor existe: el juego lo pide como `pvz_savegame.dat` (tipo `00000001`), el SDK lo crea una vez
  (`Content create ... exists=false`) y en las sesiones siguientes lo abre (`exists=true`). Ruta:
  `files/pvz/user/B13EBABEBABEBABE/584109FF/00000001/pvz_savegame.dat`.
- Unos 10 s después de abrirlo, el juego lee `game_0.dat` con nombre relativo y falla en todas las sesiones
  (`device not found`). Nunca hay un `game_0.dat` que se pueda leer, así que el progreso nunca se escribió.
- Cada sesión termina con `PvZ PC quit confirmation result 1000`, `Window closing` y `hard-exiting process` unos
  200 ms después. En ese intervalo no hay ninguna apertura para escribir archivos.
- El 0017 era el culpable de la pantalla «Load Error»: sin él, el juego carga.

Lo que el log todavía no permite decidir: si el juego intenta escribir `game_N.dat` en algún momento, y con qué
raíz. El parche 0019 (`native-android/sdk-patches/0019-diagnostic-file-create-logs.patch`) registra cada apertura que
crea o sobrescribe un archivo, y cada apertura relativa fallida con su handle raíz. Solo registra; no cambia el
comportamiento. Comprobado con `git am` sobre `src/kernel/xboxkrnl/xboxkrnl_io.cpp` de ReXGlue v0.10.0.

Referencia de formato: `docs/native-port/assets.md` describe `game_0.dat` dentro del contenedor (encabezado de 12 bytes,
magic `0xFEEDDEAD`, versión 8). Aún no hay un escritor de guardados para Android.
