# Third-party licenses

Kofre is free software under the GPL-3.0-or-later license (see `LICENSE`). It uses these libraries, all compatible with it.
The exact versions are in `gradle/libs.versions.toml`.

## With their own conditions

| Library | Version | License | Source code |
|---|---|---|---|
| libVLC (VideoLAN) | 3.7.8 | LGPL-2.1 or later | https://code.videolan.org/videolan/vlc-android |
| FFmpeg, through ffmpeg-kit-audio (community continuation of ffmpeg-kit) | 2.3.0 | LGPL-3.0 | https://github.com/antonkarpenko/ffmpeg-kit · https://ffmpeg.org/legal.html |
| libarchive, with libarchive-android by Hai Zhang | 1.1.7 | BSD (libarchive) and Apache-2.0 (Android port) | https://github.com/libarchive/libarchive · https://github.com/zhanghai/libarchive-android |
| XZ for Java (Tukaani) | 1.12 | 0BSD | https://tukaani.org/xz/java.html |

libVLC and FFmpeg are used unmodified, as separate libraries inside the app: anyone can replace them with another version by
building Kofre from this source code.

## Apache-2.0

License text: https://www.apache.org/licenses/LICENSE-2.0

- Jetpack (AndroidX), Jetpack Compose, Material 3 and Media3, by Google, and Accompanist.
- Kotlin, its libraries (kotlinx) and Compose Multiplatform, by JetBrains.
- Coil 3.6.3 (coil-kt), Okio 3.18.1 (Square), AndroidSVG 1.4 (Caverock), Guava 33.3.1 (Google) and JSpecify 1.0.0.
- Apache Commons Compress 1.28.0, IO 2.20.0, Lang 3.18.0 and Codec 1.19.0, with their notices:

```
Apache Commons Compress
Copyright 2002-2025 The Apache Software Foundation

Apache Commons IO
Copyright 2002-2025 The Apache Software Foundation

Apache Commons Lang
Copyright 2001-2025 The Apache Software Foundation

Apache Commons Codec
Copyright 2002-2025 The Apache Software Foundation

This product includes software developed at
The Apache Software Foundation (https://www.apache.org/).
```

## Tests only (not shipped inside the app)

- JUnit (EPL-1.0) and Robolectric (MIT).
- 7-Zip-JBinding with desktop 7-Zip (LGPL-2.1 or later, and the unRAR license for its RAR part): checks that the app decrypts
  RAR and 7z files correctly.
- Sample files from rarfile (ISC) and SharpCompress (MIT): see `app/src/test/resources/archives/LICENSES.md`.
