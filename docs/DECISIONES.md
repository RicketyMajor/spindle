# Decisiones técnicas (ADR)

Formato corto: contexto · decisión · alternativas · consecuencias. Las más nuevas, abajo.

---

## ADR-001 — Acceso a archivos con `MANAGE_EXTERNAL_STORAGE`

- **Contexto:** Spindle tiene que recorrer `Music/Spindle/Biblioteca/` rápido, leer `notes.md` y `cover.jpg`, y escribir en `Music/Spindle/Datos/`. Es una app personal: no se publica en Play Store.
- **Decisión:** pedir "Acceso a todos los archivos" (`MANAGE_EXTERNAL_STORAGE`) y usar la API de archivos (`java.io.File`) directo sobre la ruta.
- **Alternativas:**
  - *MediaStore:* no expone `notes.md` ni `cover.jpg`, ni la profundidad de bits ni la frecuencia de muestreo, y depende del escáner del sistema.
  - *Storage Access Framework:* el usuario elige la carpeta una vez. Es viable, pero recorrer `DocumentFile` es mucho más lento para miles de archivos, y obliga a pasar URIs `content://` a TagLib en vez de rutas.
- **Consecuencias:**
  - La app no sería aceptada en Play Store sin una justificación.
  - El permiso se concede a mano en ajustes, o por ADB: `adb shell appops set dev.ricketymajor.spindle MANAGE_EXTERNAL_STORAGE allow`.
  - Si algún día se distribuye, migrar a SAF.

## ADR-002 — Station se instala con `uv tool`

- **Contexto:** la spec pide instalar Station como herramienta, con `pipx` o `uv tool`. En el PC está uv 0.13.7 y no está pipx.
- **Decisión:** `uv tool install --editable ./station` para el uso diario, y `uv run --project station` para desarrollo y pruebas.
- **Alternativas:** pipx, que obligaría a instalar otra herramienta y no trae un lockfile.
- **Consecuencias:** `station/uv.lock` va versionado. En el notebook con Linux se usa el mismo comando.

## ADR-003 — Decisiones abiertas E4–E8: valores por defecto confirmados

- **Contexto:** la sección 12 de la spec deja E4–E8 abiertas, cada una con un valor por defecto.
- **Decisión (confirmada por el usuario el 2026-11-07):**
  - E4: tras `devolver` un disco, el cajón queda deshabilitado hasta que se reproduzca algo elegido a mano.
  - E5: la portada pequeña en "sonando" está desactivada y se puede activar en ajustes.
  - E6: `notes.md` no se edita desde el teléfono en v1.
  - E7: el pedido de texto pregunta en modo interactivo; en el lote de madrugada elige la canción oficial con álbum, o la marca como "requiere revisión".
  - E8: ReplayGain sí, en F6.
- **Alternativas:** ninguna se planteó.
- **Consecuencias:** no hay que volver a preguntarlas al llegar a cada fase.

## ADR-004 — Toolchain y paquete compartidos con Bare

- **Contexto:** Spindle y Bare son apps hermanas. Bare envía pedidos a Spindle con un `Intent` explícito, así que necesita su paquete.
- **Decisión:**
  - `applicationId` `dev.ricketymajor.spindle` (Bare: `dev.ricketymajor.bare`).
  - AGP 9.5.1 (Kotlin 2.4.21 integrado, sin el plugin `kotlin-android`), Gradle 9.9.0, Compose BOM 2026.09.00.
  - compileSdk/targetSdk 37 (la última estable al 2026-11-07), minSdk 30, JDK 21 (el JBR de Android Studio).
  - Media3 1.11.1 cuando entre, en F2.
  - Dependencias: solo las que se usan, a medida que se usan.
- **Alternativas:** fijar cada app por separado. Se descartó para no resolver dos veces los mismos problemas de build.
- **Consecuencias:** los cambios de versiones se coordinan entre los dos proyectos.

## ADR-005 — Etiquetas con el AAR de TagLib de Kyant0

- **Contexto:** SPEC 5.9 pide TagLib para `flac`, `mp3`, `opus`, `ogg`, `m4a` (AAC y ALAC) y `wav`, y deja elegir la forma de integrarlo. Auxio compila su propio JNI (`musikr`, GPLv3) y PixelPlayer usa el AAR de Kyant0.
- **Decisión:**
  - `io.github.kyant0:taglib:1.0.6` (Apache-2.0, la última versión en Maven Central), solo con `abiFilters += "arm64-v8a"`.
  - Lectura como PixelPlayer: `ParcelFileDescriptor.open(file, MODE_READ_ONLY)` y `TagLib.getMetadata(fd.dup().detachFd(), readPictures = false)` + `TagLib.getAudioProperties(...)`.
  - De TagLib salen las etiquetas (`propertyMap`) y la duración (en **ms**), el bitrate, la frecuencia y los canales. No se leen imágenes en F1.
  - Prueba en el teléfono (2026-11-09, build debug, un hilo): 5.012 archivos sintéticos de los 7 formatos, 0 errores, **3,3 ms por archivo** con propiedades, mapa e imágenes. Leyó los géneros múltiples `rock;electrónica`, `YT_ID`, `COMPOSER` y `COMPILATION`.
- **Alternativas:**
  - *JNI propio o `musikr` de Auxio:* da también el códec, pero exige NDK, CMake y el submódulo de TagLib.
  - *jaudiotagger:* más lento y sin Opus nativo.
  - *MediaStore:* lo descarta SPEC 5.9 (ADR-001).
- **Consecuencias:**
  - El APK crece unos 4 MB (25 MB en debug). Para usar un emulador x86_64 hay que agregar la ABI.
  - El AAR **no** entrega el códec ni la profundidad de bits (ADR-006).
  - La lectura con TagLib es nativa: no corre en las pruebas de la JVM y se verifica en el teléfono.

## ADR-006 — Códec y profundidad de bits desde una lectura propia del encabezado

- **Contexto:** el indicador técnico (SPEC 5.3) necesita el códec (en `.m4a` puede ser AAC o ALAC) y la profundidad de bits de FLAC, WAV y ALAC. TagLib (ADR-005) no los entrega. El presupuesto del primer escaneo es 12 ms por pista para todo (5.000 pistas en < 60 s).
- **Decisión:** `library/AudioHeader.kt`, Kotlin puro con `RandomAccessFile`:
  - FLAC: el bloque STREAMINFO, saltando un ID3 inicial si lo hay;
  - WAV: el chunk `fmt `;
  - MP4: se recorren las cajas hasta `moov/trak/mdia/minf/stbl/stsd`. `alac` → ALAC, con la profundidad del byte 5 de su cookie; `mp4a` → AAC. `moov` puede estar antes o después de `mdat`;
  - el resto, por extensión: `mp3` → MP3, `opus` → OPUS, `ogg` → VORBIS.

  Los formatos con pérdida muestran el bitrate de TagLib. Se prueba en la JVM con bytes armados en el test.
- **Alternativas** (medidas en el teléfono, mismos 5.012 archivos):
  - *`MediaExtractor`:* **9,3 ms por archivo**, y en HyperOS reporta FLAC como `audio/raw`, así que igual hay que mirar la extensión. Su `pcm-encoding` es la salida del decodificador, no la profundidad del archivo.
  - *`MediaMetadataRetriever`:* **15,8 ms**, pide API 31 (minSdk es 30), y su mime es el del contenedor: `audio/mp4` para AAC y ALAC.
  - *`MetadataRetriever` de Media3:* prepara una fuente por archivo; caro para un escaneo.
  - *Sin profundidad de bits:* lo más simple, pero `[FLAC 44.1kHz]` no distingue 16 de 24 bits, y ALAC se ve igual que AAC.
- **Consecuencias:**
  - Son unas 80 líneas propias, de menos de 0,5 ms por archivo.
  - Límite: un `.ogg` se rotula como Vorbis por su extensión. Opus dentro de `.ogg` saldría mal, pero Station lo escribe como `.opus`.
  - Si el encabezado no se entiende, el indicador queda sin bits (`[FLAC 44.1kHz]`).

## ADR-007 — Station sobre yt-dlp y beets, sin beets-ytimport

- **Contexto:** la SPEC (6 y 14.2) pedía construir Station sobre beets-ytimport. Revisado en `refs/beets-ytimport` (`68b7b29`, 2026-07-05):
  - está pensado para importar los "me gusta" de YouTube Music (OAuth) y baja todo como sencillos a `singles/`;
  - no expone SponsorBlock (SPEC 6.3 pide quitar `music_offtopic`);
  - no recorta la miniatura a cuadrado;
  - deja como género la categoría de YouTube ("Music");
  - no maneja bien los álbumes de YouTube Music;
  - por debajo es una capa delgada sobre las opciones de yt-dlp.
- **Decisión:** Station usa directamente la API de Python de yt-dlp, para bajar con las opciones de la SPEC 6.3, y beets como librería (`config.yaml` generada por Station, importación silenciosa con respaldo `asis`, rutas de la SPEC 4.2, `fetchart`, `embedart`, `lastgenre`). Las etiquetas finales (`YT_ID` incluido, sin el género de YouTube) las escribe Station con mutagen antes de importar. De beets-ytimport (Apache-2.0) se toman ideas, no código; si se llega a copiar algo, va a `THIRD_PARTY_NOTICES.md`. Diseño: `docs/diseno/F3.md`.
- **Alternativas:**
  - *beets-ytimport con parches:* un fork del plugin o reemplazar en tiempo de ejecución sus opciones de yt-dlp. Frágil, y aun así habría que escribir el recorte, el género y los álbumes.
  - *beets-yt-dlp o ytbdl:* el mismo problema; quedan como referencia.
  - *Solo yt-dlp, sin beets:* se pierden el autoetiquetado con MusicBrainz, las plantillas de rutas y `fetchart` y `lastgenre`.
- **Consecuencias:**
  - Station tiene su propio pegamento: unas 300 líneas en módulos chicos (`config`, `naming`, `search`, `download`, `tags`, `importer`), probadas con pytest y sin red.
  - Las dependencias quedan fijadas en `station/uv.lock`: `yt-dlp`, `beets[fetchart,embedart,lastgenre]`, `ytmusicapi` y `mutagen`.
  - yt-dlp se actualiza con `uv tool upgrade spindle-station`.

## ADR-008 — Reproducción: `MediaLibraryService` sin árbol y un ExoPlayer con la lista en el orden del modelo propio

- **Contexto:** SPEC 5.5 y 8 piden un modelo propio (contexto + cola manual + aleatorio + repetir) sobre Media3. El usuario pidió que play desde Bluetooth **y desde los controles de medios de Android** retome lo último con Spindle cerrado (F2, respuesta 6). Media3 1.11.1:
  - la tarjeta de reanudación del sistema existe solo con `MediaLibraryService` ([guía](https://developer.android.com/media/media3/session/background-playback#resumption)), y la raíz "recientes" que pide el sistema la atiende Media3 sola (`MediaLibrarySessionImpl.onGetLibraryRootOnHandler`);
  - la reanudación exige declarar `MediaButtonReceiver` (`MediaSessionLegacyStub.canResumePlaybackOnStart`) e implementar `onPlaybackResumption`, que Media3 llama cuando un controlador pide play sin ítem actual y que devuelve un `ListenableFuture` ([`MediaSession.java` 1.11.1](https://github.com/androidx/media/blob/1.11.1/libraries/session/src/main/java/androidx/media3/session/MediaSession.java));
  - con el aleatorio de ExoPlayer, el índice del timeline y el orden en pantalla son dos espacios distintos, y esa es la trampa más común (`media-playback-footguns`, `context/specs/f2-skills-media3.md`);
  - `replaceMediaItems` actualiza en el lugar solo si el tramo nuevo tiene el mismo largo y cada fuente acepta el ítem; si no, crea fuentes nuevas y quita las viejas ([`ExoPlayerImpl.java` 1.11.1](https://github.com/androidx/media/blob/1.11.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/ExoPlayerImpl.java)).
- **Decisión:**
  - `PlaybackService : MediaLibraryService`, **sin árbol de navegación** (`onGetLibraryRoot` queda sin implementar), con un solo ExoPlayer: `setAudioAttributes(música, handleAudioFocus = true)`, `setHandleAudioBecomingNoisy(true)` y el wake lock por defecto (`WAKE_MODE_LOCAL`).
  - El modelo (`playback/Queue.kt`, Kotlin puro) **materializa el orden**: ExoPlayer recibe `[lo que ya sonó del contexto] [actual] [cola manual] [lo que falta del contexto]`, con su aleatorio apagado. Así el índice de ExoPlayer es la posición en pantalla.
  - Cada cambio se aplica con **la operación mínima** que devuelve el modelo (`addMediaItems`, `moveMediaItem`, `removeMediaItem`; `replaceMediaItems` solo para mezclar, y sin tocar la siguiente si no cambia). La pista que suena nunca se toca.
  - Las pistas de la cola salen de la lista cuando se avanza desde ellas (no con `[ant]`), así que `REPEAT_MODE_ALL` recorre solo el contexto. `REPEAT_MODE_ONE` da gratis la respuesta 5 (`[sig]` avanza y sigue en `una pista`). La parada definitiva vive en `Queue.onEnded()`, con tests.
  - **Una sola fuente de verdad:** solo `playback/Playback.kt` cambia la lista. `onPlaybackResumption` le pide a `Playback` la lista del modelo en memoria (después de esperar el catálogo y de restaurar `sonando.json` si hacía falta); nunca vuelve a leer el archivo por su cuenta. En depuración, un `check` compara los `mediaId` del reproductor con el modelo después de cada cambio.
  - Las órdenes de la UI pasan por `Playback`, en el mismo proceso y en el hilo principal. `Playback` levanta el servicio (conectando un `MediaController`) al primer play, no al abrir la app, y lo detiene con `pauseAllPlayersAndStopSelf()` cuando el modelo queda vacío: Bare nunca ve una sesión vacía de Spindle.
  - La sesión usa un `BitmapLoader` que no carga nada: ni la notificación ni la sesión de la plataforma muestran la portada que Station incrusta (F2, decisión 11).
- **Alternativas:**
  - *`MediaSessionService`:* más simple, pero sin la reanudación desde los controles de Android (sí desde Bluetooth).
  - *El aleatorio de ExoPlayer con un `ShuffleOrder` propio* (el `BetterShuffleOrder` de Auxio, GPL-3.0): conserva la lista sin tocar, pero obliga a traducir índices en cada fila y en cada arrastre de la cola.
  - *Un `ForwardingPlayer` que traduzca los comandos de los controladores al modelo:* más código para el mismo resultado; los controles externos solo usan play, pausa, siguiente, anterior y buscar.
  - *Un ExoPlayer por pista* (SimpMusic): rompe el paso sin cortes y abre el hueco de `STATE_ENDED` que saca al servicio del primer plano.
  - *Órdenes por `SessionCommand` propios desde la UI:* necesario solo si la UI viviera en otro proceso.
  - *Reemplazar todo el tramo de después en cada cambio* (la primera versión de este ADR): recrea la siguiente pista aunque no cambie; cerca del final de la actual puede oírse un corte.
  - *Que `onPlaybackResumption` lea `sonando.json` por su lado:* dos fuentes de verdad; con el catálogo aún sin cargar, el modelo y ExoPlayer quedaban distintos (revisión de F2).
- **Consecuencias:**
  - Encender o apagar el aleatorio, o un "a continuación" nuevo, cambian la siguiente pista: ExoPlayer la vuelve a preparar. Se escucha en el teléfono (bloque C de F2).
  - Si un control externo cambia el aleatorio o el repetir de ExoPlayer, `Playback` lo devuelve al modelo.
  - Reanudar después de reiniciar depende además del inicio automático de HyperOS, que vuelve a `ignore` en cada arranque: se mide en el bloque A de F2 y tiene un criterio de respaldo.
  - Ninguna app puede navegar la biblioteca de Spindle (Android Auto, asistentes): no está en el alcance.
  - Diseño: `docs/diseno/F2.md`.

## ADR-009 — Estado de sonando en un JSON privado y conteos en un registro que solo crece, sin `userdata.db` en F2

- **Contexto:** SPEC 5.10 dice que Room guarda listas, estadísticas, recortes y estado de reproducción, y que todo se exporta a `Datos/`. El usuario pidió el conteo desde F2, "pista + fecha" (respuesta 3). F2 no tiene listas ni recortes (F4). El estado de sonando es uno solo y se lee entero al retomar. La revisión de F2 mostró que un `estadisticas.json` reescrito entero puede perder todo el historial: una primera lectura que falla (acceso perdido tras reinstalar, almacenamiento aún no listo al arrancar) deja el mapa vacío y la siguiente escritura lo pisa.
- **Decisión:**
  - **Conteos:** `Datos/escuchas.tsv`, **un registro que solo crece** (usuario): una línea por escucha contada, `fecha ISO-8601 con zona<TAB>clave estable` (SPEC 4.3). Se abre en modo agregar, se escribe la línea y se hace `fsync`. **Nunca se reescribe ni se trunca**, así que ningún error puede borrar lo anterior. Si no se puede escribir, la línea queda pendiente en memoria y sale con la próxima. Los totales (`veces`, `ultima`) se calculan al leer (pantalla de F4). El PC no lo edita, así que Syncthing no genera conflictos con él.
  - **Estado de sonando:** `files/sonando.json`, privado de la app (no es un dato del usuario de SPEC 4.3). Contexto (etiqueta y rutas), orden, cola, índice, posición, aleatorio y repetir. Se escribe de forma atómica (temporal en la misma carpeta + `fsync` + `Files.move(ATOMIC_MOVE)`) al cambiar de pista, al pausar, al editar, al cruzar el umbral del conteo y al cerrar; en `onDestroy`, de forma bloqueante. Un archivo que no se puede leer se borra y se empieza vacío.
  - Escrituras fuera del hilo principal, en orden (un despachador de un solo hilo), siempre con una copia del estado. El registro y la escritura atómica viven en el paquete `userdata` (SPEC 8); el formato de `sonando.json`, en `playback`.
  - kotlinx.serialization 1.12.0, la misma versión que Bare.
- **Alternativas:**
  - *`Datos/estadisticas.json` como almacén, reescrito entero en cada conteo* (la primera versión de este ADR): con resguardos (releer y fusionar antes de cada escritura, no escribir si la lectura falló, `fsync`) se puede hacer seguro, pero son más reglas para el mismo dato, y un JSON reescrito sigue chocando con la versión que traiga Syncthing.
  - *`userdata.db` en Room desde F2, con exportación a `Datos/`:* dos copias que mantener sincronizadas antes de tener pantallas que las lean.
  - *SharedPreferences para el estado:* incómodo para listas de miles de rutas.
  - *Guardar el contexto como descripción* (el álbum X, el artista Y) en vez de rutas: el archivo sería mínimo, pero un reescaneo podría cambiar el orden al retomar.
- **Consecuencias:**
  - Reinstalar Spindle conserva los conteos sin hacer nada: el archivo está en `Datos/`, fuera de la app.
  - SPEC 4.3 cambia: `escuchas.tsv` reemplaza a `estadisticas.json`, y la mezcla al importar pasa a ser la unión de las líneas (sin repetir líneas idénticas). Una línea a medias por un corte de luz es una línea rota que se ignora al leer.
  - El archivo crece unas pocas decenas de líneas por día de uso; varios años caben en pocos MB.
  - ponytail: escribir unos 500 KB de `sonando.json` en cada cambio de pista con un contexto de 5.000 pistas. Si se nota en la batería, guardar solo los índices.
  - F4 decide si las listas y los recortes pasan a Room o siguen en archivos, y escribe la pantalla de estadísticas sobre `escuchas.tsv`.

## ADR-010 — Build diario: release sin R8, firmado con la llave debug local

- **Contexto:** hasta F2, Spindle se usaba a diario en debug. La medición D de la revisión de F2 (2026-11-18, 5.000 pistas) mostró dos cosas:
  - el código depurable corre casi todo interpretado, así que cada acción cuesta varias veces más que en una app compilada;
  - después de los arreglos de D, `[aleatorio]` todavía costaba 200–300 ms y `[sig]` 150 ms en debug.

  El viaje (6-dic) usa Spindle como reproductor diario. Bare ya resolvió lo mismo en su ADR-005.
- **Decisión** (usuario):
  - El build diario es **release**: no depurable, **sin R8** y firmado con la llave debug local, igual que Bare.
  - `scripts/setup-device.ps1` instala release por defecto y después ejecuta `cmd package compile -m speed -f`. Con `-DebugBuild` instala la debug.
- **Alternativas:**
  - *Release con R8 y `shrinkResources`,* como Bare: el APK sería más chico, pero TagLib (JNI) y Media3 necesitarían reglas keep y una revisión con `r8-analyzer` antes del viaje. El tamaño da igual, porque la app vive en un solo teléfono.
  - *Seguir en debug:* más lento en todo, sin ganar nada.
- **Consecuencias:**
  - Como las dos variantes tienen la misma firma, `install -r` funciona en ambos sentidos y los datos se conservan.
  - Los pasos del plan que dicen "IOP" instalan release; para depurar se usa `-DebugBuild`.
  - Si algún día se distribuye la app, reevaluar R8 y un baseline profile.

## ADR-011 — Listas M3U8 de solo lectura antes del viaje, leídas desde disco

- **Contexto:** las listas eran parte de F4, que queda para después del viaje. El usuario quiere oír durante el viaje unas listas armadas en el PC con las radios de GTA (sesión 19 de Bare, 2026-11-24). La SPEC (§4.3) decía que las rutas eran "relativas a `../Biblioteca/`", pero desde `Datos/listas/` esa ruta no llega a la biblioteca.
- **Decisión** (usuario):
  - Se adelanta solo la lectura. Spindle lee `Datos/listas/*.m3u8` desde disco cada vez que se abre `listas` o una lista, sin Room y sin vigilar la carpeta.
  - `listas` aparece en el menú raíz solo si hay al menos una lista.
  - Las rutas son **relativas a la carpeta del archivo** (`../../Biblioteca/…`), como en cualquier M3U8, para que la misma lista funcione en el PC.
  - Las pistas que no están en el índice se saltan y se cuentan en una línea gris.
  - Detalle en `docs/diseno/listas.md`.
- **Alternativas:**
  - *Esperar a F4:* nada que oír como lista durante el viaje.
  - *Indexar las listas en Room al escanear:* es lo que F4 podría necesitar para editar, pero para leer agrega una tabla y una migración sin ganar nada.
  - *Cada lista como álbum recopilatorio:* se vería de inmediato, pero las pistas perderían su álbum real (lo descartó el usuario).
- **Consecuencias:**
  - SPEC §4.3 cambia: las rutas son relativas al archivo de la lista.
  - F4 decide si edita los mismos archivos o pasa a Room, y en ese caso importa estas listas.
