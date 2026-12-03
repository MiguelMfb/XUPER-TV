# XUPER TV para macOS (100% Rust Nativo · Universal)

Cliente de escritorio nativo y ligero para **todos los Macs**, compilado 100% en Rust (`tao` + `wry` WKWebView + menú nativo Cocoa + proxy HTTP/HLS/DASH local en Rust con `rustls`).

## Compatibilidad
- **Universal (recomendado):** corre de forma nativa tanto en **Apple Silicon (M1 / M2 / M3 / M4 / M5)** como en **Macs Intel (x86_64)**.
- **Versiones de macOS soportadas:** desde **macOS 10.13 High Sierra** (Macs desde ~2009–2010 en adelante: High Sierra, Mojave, Catalina, Big Sur, Monterey, Ventura, Sonoma, Sequoia y Tahoe).
- También se publican instaladores dedicados por arquitectura (`AppleSilicon-arm64.dmg` e `Intel-x86_64.dmg`).

## Primera apertura en macOS (Gatekeeper)
Como la app es de código abierto con firma ad-hoc (sin notarización de pago de Apple Developer), la primera vez que la abras:
1. Arrastra **XUPER TV.app** a **Aplicaciones**.
2. Haz **clic derecho → Abrir** sobre **XUPER TV**, o ejecuta una sola vez en Terminal:
   ```bash
   xattr -cr "/Applications/XUPER TV.app"
   ```

## Compilar desde código fuente en macOS
```bash
cd macos
chmod +x scripts/build_macos.sh
./scripts/build_macos.sh 0.4.5
```
Los `.dmg` y `.zip` se generan en `macos/dist/`.
