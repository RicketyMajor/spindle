# Spindle

Reproductor de música local para Android, sin algoritmos. Se navega como un iPod, con estética de terminal: lo que suena es siempre algo que elegiste.

- `android/`: la app Spindle (Kotlin + Jetpack Compose + Media3).
- `station/`: **Spindle Station**, la CLI de PC que baja, etiqueta y organiza la música (yt-dlp + beets).

Especificación completa: [`docs/SPEC.md`](docs/SPEC.md).

## Estado

F0 (esqueleto) y F1 (biblioteca: indexación con TagLib, navegación por artistas, álbumes, canciones y géneros, filtro al escribir, vista de álbum con indicador técnico) están listas. F3 (Station: bajar e importar con beets, Syncthing) también está lista: el primer lote de 67 pistas ya suena en el teléfono. Próximo: cerrar F2, la reproducción.

Licencia: [GPL-3.0](LICENSE).
