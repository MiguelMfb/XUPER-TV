# XUPER TV (Android TV & Móvil)

Aplicación nativa Android para **Android TV**, **teléfonos** y **tablets** (Android 8.0 / API 26 o posterior), construida con **Kotlin**, **Jetpack Compose (TV & Material 3)**, **Java/SQLite**, **Rust (JNI)**, **AndroidX Media3 / ExoPlayer**, **libVLC** y **FFmpegKit**.

Abre directamente la biblioteca local sin requerir cuentas, registro ni Firebase. Todos los perfiles, favoritos, historial y control parental se guardan localmente en el dispositivo.

## Funciones principales

- **TV en vivo:** catálogo indexado en SQLite con categorías, búsqueda instantánea, vista previa, guía de programación, multipantalla (2 canales en simultáneo) y grabación local.
- **Partidos en vivo:** sección dedicada de eventos deportivos en tiempo real con temporizador en vivo, cuenta regresiva, selección de señales múltiples, soporte HLS/DASH/ClearKey/Widevine y auto-fallback de señales.
- **Películas y Series:** catálogo completo con agrupación de temporadas, continuación de reproducción, episodio siguiente automático y modo **Series al azar**.
- **Reproducción multimedia:** AndroidX Media3 / ExoPlayer con soporte HLS y DASH/DRM, más modo compatible con libVLC y proxy HTTP local (`127.0.0.1`).
- **Descargas y grabaciones locales:** descarga de películas/episodios y grabación de TV en vivo en MP4 mediante FFmpegKit.
- **Perfiles y control parental:** hasta 5 perfiles locales con avatar, PIN opcional y bloqueo de categorías o canales.

## Arquitectura

- `app/` — aplicación Android (Kotlin + Compose for TV / Mobile + Java + Media3 + libVLC + SQLite).
- `native/` — núcleo en Rust (JNI) para normalización de búsquedas, identificadores estables y transformación compacta del catálogo.
- `windows/` — cliente nativo ligero **100% en Rust** para Windows (`tao` + `wry` WebView2 + `rustls` + proxy multimedia local `127.0.0.1` + reproductor HLS/DASH/ClearKey/MP4), compilado en un único `xuper-tv.exe` portable.
- `config/` — taxonomía de canales y catálogo inicial de arranque.

## Compilación (Windows — 100% Rust)

Requisitos: **Rust** (MSVC toolchain en Windows 10/11).

```powershell
cd windows
cargo build --release
```

El ejecutable portable queda en `windows/target/release/xuper-tv.exe` (también disponible en la pestaña **Releases** del repositorio).

## Compilación (Android)

Requisitos:
- **JDK 17**
- **Android SDK 36** y **NDK `28.2.13676358`** (`ANDROID_HOME` configurado)
- **Rust** con los targets Android:

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
```

Para ejecutar pruebas (Rust + JVM/Compose) y compilar las APKs release:

```powershell
.\build.ps1
```

Solo pruebas unitarias:

```powershell
.\build.ps1 -CheckOnly
```

O directamente con Gradle:

```bash
./gradlew app:testDebugUnitTest
./gradlew app:assembleDebug
```
