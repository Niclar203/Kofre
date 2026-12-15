<p align="center"><img src="docs/screenshots/icon.png" width="96" alt=""></p>

<h1 align="center">Kofre</h1>

<p align="center">
Galería, explorador de archivos, reproductor y conversor para Android, privado y sin conexión.<br>
Sin permiso de internet, sin anuncios, sin rastreo.
</p>

<p align="center"><a href="README.md">English</a> · <b>Español</b></p>

![Kofre: explorador de archivos, galería, reproductor de música y comprimidos](docs/screenshots/cover.png)

## Qué hace

- **Galería**: vista en cuadrícula, mosaico, lista o grande, de 2 a 7 columnas, agrupada por día, mes, año o carpeta, con álbumes,
  favoritos, "seguir viendo" y una vista de carpetas para los videos.
- **Archivos**: copiar, mover, renombrar y borrar con deshacer (papelera), crear ZIP y abrir ZIP, RAR, 7z, TAR y más —
  **también RAR y 7z con contraseña**. Mirar dentro de un comprimido, comprobarlo o extraer solo una parte. Encontrar archivos
  repetidos, ver qué ocupa espacio, guardar cosas en una carpeta privada e instalar apps desde archivos APK, APKS, XAPK y APKM.
- **Música**: listas, favoritos, artistas, álbumes, carpetas, marcadores, audios largos que siguen donde quedaron, ecualizador,
  temporizador para dormir y una cola que se recuerda.
- **Video**: subtítulos (con sincronización y arreglo de letras raras), ecualizador, repetir un tramo, ventana flotante y gestos.
  Reproduce casi cualquier formato gracias a libVLC.
- **Fotos**: recortar, girar, reflejar, ajustar el color y presentación automática.
- **Convertir**: video a audio (MP3, M4A, Opus, OGG, FLAC, WAV) con recorte sobre la onda, reducir el peso de videos, recortar y
  unir videos sin volver a codificar cuando se puede, reparar videos dañados y guardar un cuadro como foto.
- **Liberar espacio**: limpieza guiada de papelera, repetidos, instaladores, descargas a medias, capturas antiguas, carpetas vacías
  y videos que pesan de más.
- **En segundo plano**: copiar, mover y extraer siguen aunque se cierre la app.
- **Aspecto**: modos claro, oscuro, negro puro y OLED, 15 temas de color y 9 iconos para elegir dentro de la app.
- **Idiomas**: español, inglés y portugués.

## Capturas

| Galería | Reproductor de video | Archivos |
|---|---|---|
| ![](docs/screenshots/gallery.png) | ![](docs/screenshots/video.png) | ![](docs/screenshots/files.png) |

| Música | Reproduciendo | Dentro de un comprimido |
|---|---|---|
| ![](docs/screenshots/music.png) | ![](docs/screenshots/playing.png) | ![](docs/screenshots/archive.png) |

| Convertir | Iconos y temas | Modo claro |
|---|---|---|
| ![](docs/screenshots/convert.png) | ![](docs/screenshots/icons.png) | ![](docs/screenshots/gallery-light.png) |

Las capturas las generan las pruebas (`ShowcaseTest.kt`) con datos de ejemplo inventados; las fotos son dibujos hechos para ellas.

## Descargar

Requiere Android 8.0 o superior. La APK está en [Releases](https://github.com/Niclar203/kofre/releases): `Kofre-<versión>.apk`
para casi cualquier móvil actual, o `Kofre-<versión>-32bits.apk` para los más antiguos de 32 bits.

## Privacidad

Todo ocurre en el teléfono. La app no pide el permiso de internet, así que no puede enviar nada a ningún sitio. Necesita el
*acceso a todos los archivos* para funcionar como explorador, y pide una vez permiso para instalar apps, solo cuando abres un
instalador; después Android te pide confirmar cada instalación.

## Por dentro

Kotlin y Jetpack Compose, con Media3 para la sesión multimedia, libVLC para reproducir, FFmpeg (mediante ffmpeg-kit) para
convertir y libarchive para los comprimidos. Algunas partes que pueden resultar interesantes:

- **RAR con contraseña** (RAR4 AES-128 y RAR5 AES-256): libarchive sabe descomprimir RAR, pero no descifrarlos. Kofre descifra el
  archivo al vuelo en Kotlin y le pasa a libarchive el mismo archivo sin contraseña, como un único flujo, sin escribir nada en el
  almacenamiento (`core/RarCrypt.kt`). Funciona con archivos en varias partes, nombres cifrados y la particularidad de WinRAR con
  las contraseñas largas. Las pruebas comparan el resultado con el 7-Zip de escritorio.
- **7z con contraseña**: van por Apache Commons Compress (`core/SevenZip.kt`). No usa la librería de 7-Zip para Android porque la
  publicada lleva el motor de 2016, anterior a varias correcciones de seguridad de RAR.
- **Selector de icono**: cada icono es un `activity-alias` y solo uno está activo a la vez (`core/AppIcon.kt`). Los nueve tienen
  exactamente la misma forma y tamaño; una prueba lo comprueba píxel a píxel.
- **Temas** construidos en el espacio de color OKLCH, donde una misma luminosidad se ve igual en todos los tonos; las pruebas
  comprueban que cada pareja de texto y fondo alcanza un contraste de 4,5:1 en todos los temas y modos.
- **Lectura de carpetas a prueba de fallos**: algunos teléfonos devuelven la misma carpeta dos veces al listar un directorio. Toda
  lectura de carpetas pasa por `children()` y `tree()` (`core/FileOps.kt`), que nunca repiten una entrada.
- **Más de 160 pruebas automáticas** con Robolectric, con capturas de cada pantalla, conversiones de audio reales con FFmpeg y
  archivos cifrados reales.

## Compilar

Hace falta Android Studio 2026.2 o posterior con *Android SDK Platform 37.2* (*Tools › SDK Manager › SDK Platforms*, con *Show
Package Details* marcado). Abre la carpeta en Android Studio, o desde una terminal, con el Java que trae Android Studio:

```bash
./gradlew assembleRelease
```

Las APK quedan en `app/build/outputs/apk/release/`, una por tipo de procesador. Van firmadas con la clave de pruebas de tu
ordenador, que basta para instalarlas directamente.

## Pruebas

```bash
./gradlew testDebugUnitTest
```

Las capturas de cada pantalla se guardan en `app/build/screenshots/`. Con `FFMPEG=/ruta/a/ffmpeg` delante, las pruebas de
conversión también convierten videos reales.

## Estructura

| Carpeta | Contenido |
|---|---|
| `core/` | Archivos, comprimidos, papelera, carpeta privada, copias de seguridad, ajustes, listas, agrupación de la galería, editor de fotos, informes de errores |
| `player/` | Video y audio sobre libVLC, ecualizador, cola guardada, servicio en segundo plano |
| `convert/` | Argumentos de FFmpeg, cola de conversiones, onda del audio, reparar y recortar videos |
| `ui/` | Pantallas y temas |

El código está en el paquete `io.github.niclar203.kofre`, el mismo que el identificador de la app. Los textos están en
`app/src/main/res/values*/strings.xml`; para añadir un idioma, crea una carpeta `values-xx` y añade su código en
`res/xml/locales.xml` y en `core/Lang.kt`.

## Colaborar

Los fallos e ideas son bienvenidos en [Issues](https://github.com/Niclar203/kofre/issues). Si la app se cierra sola, guarda un
informe en *Ajustes › Informes de errores*; adjuntarlo ayuda mucho.

## Licencia

Copyright (C) 2026 Niclar203

Kofre es software libre: puedes redistribuirla y modificarla según los términos de la Licencia Pública General de GNU publicada
por la Free Software Foundation, en su versión 3 o, a tu elección, cualquier versión posterior. Se distribuye con la esperanza de
que sea útil, pero **sin ninguna garantía**, ni siquiera la de ser comercializable o adecuada para un fin concreto. El texto
completo está en [`LICENSE`](LICENSE), y las licencias de las librerías que usa, en [`THIRD-PARTY-LICENSES.md`](THIRD-PARTY-LICENSES.md).
