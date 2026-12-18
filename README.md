<div align="center">

# Android Music Player

**Reproductor de música nativo para Android: biblioteca local, listas de reproducción y descargas**

![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?logo=kotlin&logoColor=white) ![Android](https://img.shields.io/badge/Android-3DDC84?logo=android&logoColor=white) ![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)

</div>

| | |
|:--|:--|
| **Tipo** | Proyecto personal |
| **Stack** | Kotlin · Jetpack Compose (Material 3) · Media3/ExoPlayer · Room · Retrofit/OkHttp · Coil · yt-dlp |
| **Arquitectura** | MVVM: UI → ViewModel → Repository → Room / servicios |
| **SDK** | `minSdk 24` · `targetSdk 36` |

## Índice

- [Descripción](#descripción)
- [Funcionalidades](#funcionalidades)
- [Instalación](#instalación)
- [Arquitectura](#arquitectura)
- [Estructura](#estructura-del-proyecto)
- [Notas legales](#notas-de-uso)

## Descripción

Aplicación Android escrita íntegramente en **Kotlin** con interfaz declarativa en **Jetpack Compose**. Reproduce música en segundo plano, organiza la biblioteca en listas de reproducción y permite descargar audio para escuchar sin conexión.

## Funcionalidades

- **Reproducción en segundo plano** con Media3 (ExoPlayer + `MediaSession`), servicio en primer plano y mini-reproductor persistente.
- **Biblioteca y listas de reproducción** almacenadas en una base de datos **Room** (canciones, listas y relaciones muchos-a-muchos).
- **Descargas de audio** mediante `youtubedl-android` (yt-dlp, FFmpeg, aria2c) en un servicio dedicado, con aviso de progreso por notificación.
- **Gestión de metadatos**: limpieza y obtención de metadatos de las canciones y editor de información de cada tema.
- **Búsqueda difusa** (*fuzzy*) sobre la biblioteca.
- **Tema dinámico** a partir de los colores de la carátula del álbum.
- Pantallas: *Feed*, *Biblioteca*, *Listas*, *Detalle de lista*, *Descargas*, *Reproductor* y *Ajustes*, con navegación (`navigation-compose`).

## Instalación

Requisitos: Android Studio reciente (el proyecto compila con `compileSdk 36`), JDK compatible con el plugin de Android y un dispositivo o emulador con Android 7.0 (API 24) o superior.

```bash
git clone https://github.com/pmelo-cl/Reproductor-musica.git
```

1. Abre la carpeta en Android Studio y deja que Gradle sincronice las dependencias.
2. Ejecuta la configuración `app` en un dispositivo o emulador.
3. Concede los permisos que pide la app (notificaciones y acceso al audio) para reproducir y descargar.

La descarga de canciones y la obtención de metadatos requieren conexión a Internet.

## Arquitectura

```text
UI (Compose)  ──►  ViewModel  ──►  Repository  ──►  Room · servicios (Media3, descargas) · red (Retrofit)
screens/            MainViewModel     MusicRepository     SongDao · PlaylistDao
components/         PlaylistViewModel PlaylistRepository  MusicService
                    DownloadViewModel DownloadRepository  DownloadService
```

Estado reactivo con corrutinas y `Flow`; la UI observa los `ViewModel` y nunca accede directamente a datos ni a servicios.

## Estructura del proyecto

```text
app/src/main/java/com/example/reproductormusica/
├── data/
│   ├── database/        # AppDataBase, SongDao, PlaylistDAO, Converters
│   └── repository/      # MusicRepository, PlaylistRepository, DownloadRepository
├── models/              # Song, Playlist, PlaylistSongCrossRef, PlaylistWithSongs…
├── services/            # MusicService (reproducción), DownloadService (descargas)
├── ui/
│   ├── components/      # MiniPlayerBar, SongListItem, SongInfoEditorDialog
│   ├── screens/         # Feed, Library, Playlist, Download, Player, Settings…
│   ├── theme/           # Color, Theme, Type
│   └── *ViewModel.kt · MainActivity.kt
└── utils/               # FuzzySearch, MetadataFetcher, MetadataCleaner,
                         # AlbumCoverColorExtractor, FileNameUtils, PermissionHelper
```

## Notas de uso

Descarga únicamente contenido sobre el que tengas derechos o permiso de uso y respeta los términos de servicio de cada plataforma. Este proyecto tiene fines de aprendizaje.

## Autoría

**Pau Meló Climent** · [@pmelo-cl](https://github.com/pmelo-cl) · [LinkedIn](https://linkedin.com/in/pau-mel%C3%B3-climent-b6b42b254)
