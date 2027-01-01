# Listas de solo lectura (adelanto de F4)

> 2026-11-24, sesión 19 de Bare. Aprobado por el usuario. ADR-011. Revisión adversarial (Opus): 14 hallazgos, todos incorporados o con su razón (`context/specs/listas-doubt.md`). Es la parte de "leer" de las listas de F4 (SPEC §4.3, §5), adelantada para el viaje: el usuario quiere oír las listas de las radios de GTA que arma Station. Crear y editar listas desde el teléfono sigue en F4.

## Qué hace

- Spindle lee las listas `.m3u8` de `Music/Spindle/Datos/listas/`, la carpeta que Syncthing ya sincroniza con el PC. En el PC las escribe Station o el usuario.
- El menú raíz muestra `listas` **solo si hay al menos una lista**, entre `géneros` y `cola (n)`, igual que `cola` aparece solo con algo en cola.
- `listas` muestra los nombres de archivo sin `.m3u8`, en orden alfabético es-CL. Escribir filtra.
- Una lista se ve así:

```
listas › éxitos de vice city
42 pistas · 2:51:03
3 entradas no están en la biblioteca
[reproducir] [aleatorio] [+ cola]
out of touch · daryl hall & john oates
urgent · foreigner
…
```

- Las filas van en el orden del archivo y muestran `título · artista`. La que suena lleva `▶` en ámbar, como en `canciones`.
- Tocar una fila reproduce la lista desde esa pista. Con un filtro escrito, se reproduce la lista filtrada, como en el resto de la app (respuesta 8).
- La pulsación larga muestra el menú de siempre: `reproducir a continuación`, `agregar al final de la cola` e `info`.
- El contexto de reproducción se llama `de la lista`. Retomar después de reiniciar funciona sin cambios, porque `sonando.json` ya guarda las rutas.

## Formato

- M3U8 en UTF-8. Si el archivo trae BOM, se quita.
- Una ruta por línea, **relativa a la carpeta del propio archivo**: `../../Biblioteca/Artista/Álbum/01 Pista.opus`. Así la misma lista sirve en cualquier reproductor del PC.
- La SPEC decía "rutas relativas a `../Biblioteca/`", pero desde `Datos/listas/` esa ruta no llega a la biblioteca. La regla de arriba la reemplaza (ADR-011).
- Se ignoran:
  - las líneas vacías y las que empiezan con `#` (`#EXTM3U`, `#EXTINF`);
  - las URLs (`algo://`);
  - las rutas absolutas que no empiezan con la raíz de la biblioteca;
  - las rutas que, una vez resueltas, quedan fuera de `Biblioteca/`.
- `\` se trata como `/`, por si la lista se escribió en Windows.
- Se acepta además una ruta absoluta que empiece con la raíz de la biblioteca del teléfono, que es la forma que usan otros reproductores de Android.
- Cada línea se lee en UTF-8, sin `\r` final y sin espacios a los lados.
- Una pista que se repite se muestra una sola vez, en su primera posición. El `▶`, el menú y "reproducir desde aquí" se buscan por ruta.
- Toda entrada que no sea comentario y no termine en una pista del índice se salta y se cuenta en la línea gris `n entradas no están en la biblioteca`. Eso incluye una URL, una ruta fuera de la biblioteca o un archivo que falta. La línea solo aparece si n > 0, así que una lista vacía siempre dice por qué.
- Las rutas se resuelven **como texto**: se parte por `/` y se aplican `.` y `..`, sin `java.io.File` ni `Path`. Así los tests JVM en Windows se comportan igual que Android.
- La búsqueda es exacta, sin plegar mayúsculas ni normalizar Unicode. Station escribe las rutas tal como quedaron en disco. ponytail: una lista escrita a mano con otra mayúscula no encuentra sus pistas; normalizar si algún día se escriben a mano.
- Solo se leen archivos `.m3u8` y `.m3u` de la carpeta, sin subcarpetas y sin distinguir mayúsculas en la extensión. Se ignoran los `*.sync-conflict-*` y los archivos temporales de Syncthing (`.syncthing.*`, `~syncthing~*`).

## Lectura

- Desde disco y fuera del hilo principal, cada vez que se abre `listas` o una lista y cada vez que se vuelve a la raíz, que así sabe si mostrar `listas`. No hay vigilancia de carpetas ni polling, y Room no interviene.
- El hilo de fondo solo hace E/S: lista los nombres y lee las líneas de un archivo ya resuelto a rutas. Buscar en el `Catalog`, filtrar y ordenar se hace en el hilo principal, como en las demás pantallas, porque `Catalog.key()` no es seguro entre hilos. Lo leído es estado de la pantalla y entra en las claves del `remember` de las filas.
- **Nunca cierra la app:** cada lectura atrapa cualquier excepción, sea la carpeta que no existe, un `listFiles()` nulo, una carpeta llamada `x.m3u8` o un carácter inválido. Una lista que falla se muestra vacía, con la línea gris, y una carpeta que falla equivale a no tener listas. El log solo guarda la clase de la excepción, nunca rutas ni títulos.
- Al volver de `info` se mantienen las filas anteriores mientras se relee, así la lista no salta al principio.
- ponytail: se relee el archivo en cada apertura. Unas decenas de listas de cientos de líneas se leen en milisegundos. Si algún día pesa, guardarlas en caché por `mtime`.

## Quién escribe las listas (para el viaje)

- Station todavía no tiene un comando para escribir listas, y para el viaje no hace falta. El agente que baja la música las escribe con un script de una vez, a partir de las rutas reales que beets dejó en su base después de importar.
- Cada ruta se escribe con `os.path.relpath` desde `Datos/listas/` y con `/` como separador.
- El archivo va en UTF-8 sin BOM y con fin de línea LF.
- Antes de que Syncthing lo copie, el script resuelve cada entrada de vuelta a un archivo existente en el PC. Si alguna falla, no escribe la lista.
- En el PC, `station.toml` deja `Biblioteca` y `Datos` como carpetas hermanas, igual que en el teléfono.
- Un comando `station lista` queda para F4 o F5.

## Fuera de alcance (F4)

Crear, renombrar o borrar listas, `agregar a lista…`, Room y exportar o importar. También seguir una pista cuando beets la renombra o la mueve (SPEC 4.3, reconciliar por clave): por ahora las listas apuntan por ruta, y en el viaje no cambian.

## Pruebas

- **Tests JVM del parser:**
  - ruta relativa con `..`;
  - BOM;
  - CRLF;
  - `#EXTINF`;
  - `\` de Windows;
  - URL, ruta absoluta dentro y fuera de la biblioteca, y ruta con `..` que sale de ella;
  - faltantes contados;
  - una pista repetida que se muestra una vez;
  - nombres de archivo: `.m3u`, `.M3U8`, `sync-conflict` y temporales;
  - carpeta inexistente;
  - un archivo que lanza una excepción al leerse.
- **Tests JVM de las pantallas:**
  - `listas` aparece en la raíz solo si hay listas;
  - las filas van en el orden del archivo;
  - el filtro;
  - el contexto `de la lista`;
  - la línea de faltantes.
- **En el teléfono, por adb:**
  - con la lista real de GTA, abrir `listas` → la lista → `[aleatorio]`;
  - la línea `▶` en Bare;
  - retomar después de un `force-stop`.
