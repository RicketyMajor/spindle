# Listas de solo lectura (adelanto de F4)

> 2026-11-24, sesión 19 de Bare. Aprobado por el usuario. ADR-011. Es la parte de "leer" de las listas de F4 (SPEC §4.3, §5), adelantada para el viaje: el usuario quiere oír las listas de las radios de GTA que arma Station. Crear y editar listas desde el teléfono sigue en F4.

## Qué hace

- Spindle lee las listas `.m3u8` de `Music/Spindle/Datos/listas/`, la carpeta que Syncthing ya sincroniza con el PC. En el PC las escribe Station o el usuario.
- El menú raíz muestra `listas` **solo si hay al menos una lista**, entre `géneros` y `cola (n)`, igual que `cola` aparece solo con algo en cola.
- `listas` muestra los nombres de archivo sin `.m3u8`, en orden alfabético es-CL. Escribir filtra.
- Una lista se ve así:

```
listas › éxitos de vice city
42 pistas · 2 h 51 min
3 pistas no están en la biblioteca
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
  - las rutas absolutas;
  - las rutas que, una vez resueltas, quedan fuera de `Biblioteca/`.
- `\` se trata como `/`, por si la lista se escribió en Windows.
- Una pista que se repite en la lista aparece las dos veces.
- Una ruta que no está en el índice se salta y se suma a la línea gris `n pistas no están en la biblioteca`. La línea solo aparece si n > 0.

## Lectura

- Desde disco y fuera del hilo principal, cada vez que se abre `listas` o una lista. No hay vigilancia de carpetas ni polling, y Room no interviene.
- Si un archivo no se puede leer, se muestra como lista vacía. El log solo guarda la clase de la excepción, nunca rutas ni títulos.
- ponytail: se relee el archivo en cada apertura. Unas decenas de listas de cientos de líneas se leen en milisegundos. Si algún día pesa, guardarlas en caché por `mtime`.

## Fuera de alcance (F4)

Crear, renombrar o borrar listas, `agregar a lista…`, Room y exportar o importar.

## Pruebas

- **Tests JVM del parser:**
  - ruta relativa con `..`;
  - BOM;
  - `#EXTINF`;
  - `\` de Windows;
  - URL, ruta absoluta y ruta fuera de la biblioteca;
  - faltantes;
  - una pista repetida.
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
