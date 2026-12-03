#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DIST_DIR="${ROOT_DIR}/dist"
VERSION="${1:-0.4.5}"

cd "${ROOT_DIR}"
rm -rf "${DIST_DIR}"
mkdir -p "${DIST_DIR}"

echo "=== 1. Adding Apple Silicon & Intel Rust targets ==="
rustup target add aarch64-apple-darwin x86_64-apple-darwin

echo "=== 2. Building Apple Silicon (aarch64-apple-darwin, macOS 11.0+ Big Sur..Tahoe) ==="
MACOSX_DEPLOYMENT_TARGET=11.0 cargo build --release --target aarch64-apple-darwin

echo "=== 3. Building Intel x86_64 (x86_64-apple-darwin, macOS 10.13+ High Sierra..Tahoe) ==="
MACOSX_DEPLOYMENT_TARGET=10.13 cargo build --release --target x86_64-apple-darwin

ARM64_BIN="${ROOT_DIR}/target/aarch64-apple-darwin/release/xuper-tv"
X64_BIN="${ROOT_DIR}/target/x86_64-apple-darwin/release/xuper-tv"
UNI_BIN="${DIST_DIR}/xuper-tv-universal"

echo "=== 4. Creating Universal Fat Mach-O Binary (arm64 + x86_64) ==="
lipo -create -output "${UNI_BIN}" "${ARM64_BIN}" "${X64_BIN}"
chmod +x "${UNI_BIN}" "${ARM64_BIN}" "${X64_BIN}"
lipo -info "${UNI_BIN}"
file "${UNI_BIN}"

echo "=== 5. Generating Retina AppIcon.icns ==="
ICONSET_DIR="${DIST_DIR}/AppIcon.iconset"
ICNS_PATH="${DIST_DIR}/AppIcon.icns"
mkdir -p "${ICONSET_DIR}"
SRC_PNG="${ROOT_DIR}/assets/icon.png"
for sz in 16 32 128 256 512; do
  sips -z "${sz}" "${sz}" "${SRC_PNG}" --out "${ICONSET_DIR}/icon_${sz}x${sz}.png" >/dev/null
  dbl=$((sz * 2))
  sips -z "${dbl}" "${dbl}" "${SRC_PNG}" --out "${ICONSET_DIR}/icon_${sz}x${sz}@2x.png" >/dev/null
done
iconutil -c icns "${ICONSET_DIR}" -o "${ICNS_PATH}"

package_variant() {
  local label="$1"
  local bin_path="$2"
  local min_os="$3"
  local make_zip="$4"

  local stage="${DIST_DIR}/stage-${label}"
  local app_dir="${stage}/XUPER TV.app"
  rm -rf "${stage}"
  mkdir -p "${app_dir}/Contents/MacOS" "${app_dir}/Contents/Resources"

  cp "${bin_path}" "${app_dir}/Contents/MacOS/xuper-tv"
  chmod +x "${app_dir}/Contents/MacOS/xuper-tv"
  cp "${ICNS_PATH}" "${app_dir}/Contents/Resources/AppIcon.icns"
  sed "s/__MIN_MACOS_VERSION__/${min_os}/g" "${ROOT_DIR}/bundle/Info.plist" > "${app_dir}/Contents/Info.plist"
  printf 'APPL????' > "${app_dir}/Contents/PkgInfo"

  # Ad-hoc signature required on Apple Silicon (macOS 11+) and clean Gatekeeper structure
  codesign --force --deep --sign - "${app_dir}"
  codesign --verify --deep --strict --verbose=2 "${app_dir}"

  if [ "${make_zip}" = "1" ]; then
    local zip_out="${DIST_DIR}/XUPER-TV-${VERSION}-macOS-${label}.zip"
    (cd "${stage}" && ditto -c -k --sequesterRsrc --keepParent "XUPER TV.app" "${zip_out}")
    echo "PACKAGED_ZIP=${zip_out} SIZE=$(stat -f%z "${zip_out}")"
  fi

  local dmg_stage="${DIST_DIR}/dmg-${label}"
  rm -rf "${dmg_stage}"
  mkdir -p "${dmg_stage}"
  cp -R "${app_dir}" "${dmg_stage}/XUPER TV.app"
  ln -s /Applications "${dmg_stage}/Applications"

  local dmg_out="${DIST_DIR}/XUPER-TV-${VERSION}-macOS-${label}.dmg"
  hdiutil create -volname "XUPER TV ${VERSION}" \
    -srcfolder "${dmg_stage}" \
    -ov -format UDZO \
    "${dmg_out}" >/dev/null
  echo "PACKAGED_DMG=${dmg_out} SIZE=$(stat -f%z "${dmg_out}")"
}

echo "=== 6. Packaging Universal, Apple Silicon & Intel bundles ==="
package_variant "Universal" "${UNI_BIN}" "10.13" "1"
package_variant "AppleSilicon-arm64" "${ARM64_BIN}" "11.0" "0"
package_variant "Intel-x86_64" "${X64_BIN}" "10.13" "0"

echo "=== 7. SHA-256 Checksums ==="
shasum -a 256 "${DIST_DIR}"/*.dmg "${DIST_DIR}"/*.zip
