# Guía de Syncthing

Station deja la música en el PC y Syncthing la lleva al teléfono (diseño F3, ADR-007). Esta guía es para rehacer la configuración si se reinstala algo.

## Carpetas

| ID | PC | Teléfono | Sentido |
|---|---|---|---|
| `spindle-biblioteca` | `C:\Users\Usuario\Music\Spindle\Biblioteca` | `/storage/emulated/0/Music/Spindle/Biblioteca` | el PC solo envía, el teléfono solo recibe |
| `spindle-datos` | `C:\Users\Usuario\Music\Spindle\Datos` | `/storage/emulated/0/Music/Spindle/Datos` | en los dos sentidos (`escuchas.tsv`, `archivo-descargas.txt`) |

Las escuchas sintéticas de las pruebas (`yt:aaaaaaaaaaa`) también viajan al PC; no molestan.

## PC

- `winget install --id Syncthing.Syncthing -e`. Arranca al iniciar sesión con un acceso directo en `shell:startup` a `syncthing.exe --no-browser --no-console`. Interfaz: `http://127.0.0.1:8384`.
- Agregar el teléfono y compartirle las carpetas (el ID del teléfono está en Syncthing-Fork › menú › *Show device ID*):

  ```sh
  syncthing cli config devices add --device-id <ID-del-teléfono> --name "redmi 10 5g"
  syncthing cli config folders add --id spindle-biblioteca --label Biblioteca --path 'C:\Users\Usuario\Music\Spindle\Biblioteca' --type sendonly
  syncthing cli config folders spindle-biblioteca devices add --device-id <ID-del-teléfono>
  syncthing cli config folders add --id spindle-datos --label Datos --path 'C:\Users\Usuario\Music\Spindle\Datos' --type sendreceive
  syncthing cli config folders spindle-datos devices add --device-id <ID-del-teléfono>
  ```

## Teléfono (Syncthing-Fork)

- APK del release oficial (`researchxxl/syncthing-android`), con el certificado verificado con `apksigner verify --print-certs` antes de instalarlo: SHA-256 `d374b8de5057013143c7d1515a015598c2df403be8160cae01a58c227e6e86aa` (la que publica la wiki del proyecto).
- Después de la bienvenida, por adb:

  ```sh
  adb shell appops set com.github.catfriend1.syncthingfork MANAGE_EXTERNAL_STORAGE allow   # la bienvenida puede dejarlo sin conceder
  adb shell appops set com.github.catfriend1.syncthingfork 10008 allow                     # inicio automático de HyperOS
  adb shell appops set com.github.catfriend1.syncthingfork RUN_ANY_IN_BACKGROUND allow
  adb shell dumpsys deviceidle whitelist +com.github.catfriend1.syncthingfork
  ```

- *Devices* › **+** › el ID del PC, nombre `pc`.
- *Folders* › **+**, una vez por carpeta: la etiqueta, **el mismo ID que en el PC**, la ruta con *Advanced Directory Selection* (`/storage/emulated/0` › `Music` › `Spindle` › …), activar `pc` y el tipo (`Receive Only` para Biblioteca, `Send & Receive` para Datos).
- *Settings › Run Conditions*: solo *Run on Wi-Fi*; sin Wi-Fi medido ni datos móviles (es el valor por defecto).

## Trampas conocidas

- **Las ofertas de carpetas llegan como notificación**, y si las notificaciones de la app están apagadas no se ven. Por eso las carpetas se crean a mano con el mismo ID.
- **No tomar el ID del teléfono desde el descubrimiento local del PC.** En la red puede aparecer otro dispositivo con Syncthing. El ID correcto es el de *Show device ID*, o el que aparece como pendiente en el PC (`/rest/cluster/pending/devices`) cuando el teléfono ya tiene al PC.
- El selector de carpetas a veces ignora el primer toque: hay que tocar de nuevo.

## Comprobar

En el PC (la API key está en `%LOCALAPPDATA%\Syncthing\config.xml`):

```sh
curl -s -H "X-API-Key: <key>" "http://127.0.0.1:8384/rest/db/completion?folder=spindle-biblioteca&device=<ID-del-teléfono>"
```

`completion: 100` y `remoteState: valid` → el teléfono está al día. Spindle muestra los álbumes nuevos al volver a abrirlo.

## Plan B

Si Syncthing falla: `adb push <Biblioteca> /sdcard/Music/Spindle/`, o copiar la carpeta por USB (también en `CLAUDE.md`).
