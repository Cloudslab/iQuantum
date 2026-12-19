#!/usr/bin/env bash
# Builds the iQuantum 2.0 installers from the runnable jar, with a bundled Java runtime and the bundled QPUTwin.
#
#   packaging/package.sh deb        Debian/Ubuntu package (on Linux)
#   packaging/package.sh appimage   AppImage (on Linux)
#   packaging/package.sh exe        Windows installer (on Windows, in Git Bash; needs the WiX Toolset)
#   packaging/package.sh dmg        macOS disk image for the Mac it runs on (Apple Silicon or Intel)
#   packaging/package.sh image      only the application folder
#
# Needs JAVA_HOME pointing to a JDK 21 or newer (for jlink and jpackage) and the jar built with
# './mvnw install -DskipTests'. The installers go to packaging/target (IQ_PACKAGE_OUT changes it; on NTFS, use a
# folder on a Linux file system so that file permissions are kept).

set -euo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd)
VERSION=2.0.0
UV_VERSION=0.13.5
JAR="$ROOT/modules/iquantum-examples/target/iquantum2-$VERSION.jar"
OUT=${IQ_PACKAGE_OUT:-$ROOT/packaging/target}
TYPE=${1:-}
VENDOR="qCLOUDS Lab, The University of Melbourne"
DESCRIPTION="Co-simulation of quantum clouds, quantum communication networks and fault-tolerant quantum computing"
COPYRIGHT="Copyright 2023-2026 qCLOUDS Lab, The University of Melbourne"
MAINTAINER="Koustav Kumar Mondal <koustav@koustavmondal.com>"
UPGRADE_UUID=6c0a8a1e-6f0b-4c79-9f43-2b6e1d0a9b52
MODULES=java.base,java.compiler,java.desktop,java.logging,java.management,java.naming,java.net.http,java.prefs,\
java.scripting,java.sql,java.xml,jdk.charsets,jdk.crypto.ec,jdk.jcmd,jdk.unsupported,jdk.zipfs

case "$(uname -s)" in
    Linux*) OS=linux ;;
    MINGW* | MSYS* | CYGWIN*) OS=windows ;;
    Darwin*) OS=mac ;;
    *) echo "unsupported system: $(uname -s)" >&2; exit 1 ;;
esac
case "$TYPE" in
    deb | appimage) [ "$OS" = linux ] || { echo "$TYPE is built on Linux" >&2; exit 1; } ;;
    exe) [ "$OS" = windows ] || { echo "exe is built on Windows" >&2; exit 1; } ;;
    dmg) [ "$OS" = mac ] || { echo "dmg is built on macOS" >&2; exit 1; } ;;
    image) ;;
    *) sed -n '2,12p' "$0" | sed 's/^# \{0,1\}//'; exit 1 ;;
esac
[ -n "${JAVA_HOME:-}" ] || { echo "set JAVA_HOME to a JDK 21 or newer" >&2; exit 1; }
[ -f "$JAR" ] || { echo "$JAR not found: run ./mvnw install -DskipTests first" >&2; exit 1; }
[ -f "$ROOT/qputwin/pyproject.toml" ] || { echo "qputwin/ is empty: run git submodule update --init qputwin" >&2; exit 1; }
JB="$JAVA_HOME/bin"
EXE=""
[ "$OS" = windows ] && EXE=.exe

# Windows and macOS open Studio from the application itself and keep the command-line launcher next to it (their
# file names ignore case); Linux installs both commands
if [ "$OS" = linux ]; then APP=iquantum2; SECOND=iquantum2-studio;
else APP="iQuantum2 Studio"; SECOND=iquantum2; fi

log() { printf '\n== %s\n' "$*"; }

fetch() {   # url file
    [ -f "$2" ] || curl -fsSL --retry 3 -o "$2" "$1"
}

stage() {
    log "staging the application files"
    rm -rf "$OUT/input" "$OUT/runtime" "$OUT/image"
    mkdir -p "$OUT/input/dataset" "$OUT/input/scenarios" "$OUT/input/uv" "$OUT/tools"
    cp "$JAR" "$OUT/input/"
    cp -R "$ROOT/dataset/iquantum" "$OUT/input/dataset/"
    cp "$ROOT"/scenarios/*.yaml "$OUT/input/scenarios/"
    cp "$ROOT/LICENSE" "$ROOT/custom_log.properties" "$OUT/input/"

    # QPUTwin: only what it needs to run (its sources, configuration and lock file)
    (cd "$ROOT/qputwin" && git ls-files) \
        | grep -E '^(src|config|data|scripts)/|^(pyproject\.toml|uv\.lock|README\.md|LICENSE|NOTICE|CITATION\.cff|\.python-version)$' \
        | while IFS= read -r f; do
            mkdir -p "$OUT/input/qputwin/$(dirname "$f")"
            cp "$ROOT/qputwin/$f" "$OUT/input/qputwin/$f"
        done

    # uv installs QPUTwin's Python environment on first use
    local base="https://github.com/astral-sh/uv/releases/download/$UV_VERSION"
    case "$OS" in
        linux)
            fetch "$base/uv-x86_64-unknown-linux-musl.tar.gz" "$OUT/tools/uv-linux.tar.gz"
            tar -xzf "$OUT/tools/uv-linux.tar.gz" -C "$OUT/tools"
            cp "$OUT/tools/uv-x86_64-unknown-linux-musl/uv" "$OUT/input/uv/uv"
            chmod 755 "$OUT/input/uv/uv" ;;
        windows)
            fetch "$base/uv-x86_64-pc-windows-msvc.zip" "$OUT/tools/uv-windows.zip"
            # Git Bash on the Windows runners has no unzip; the JDK's jar tool reads zip files too
            mkdir -p "$OUT/tools/uv-windows"
            if command -v unzip >/dev/null 2>&1; then
                unzip -oq "$OUT/tools/uv-windows.zip" -d "$OUT/tools/uv-windows"
            else
                (cd "$OUT/tools/uv-windows" && "${JAVA_HOME:+$JAVA_HOME/bin/}jar" xf "$OUT/tools/uv-windows.zip")
            fi
            cp "$OUT/tools/uv-windows/uv.exe" "$OUT/input/uv/uv.exe" ;;
        mac)
            local target=aarch64-apple-darwin
            [ "$(uname -m)" = x86_64 ] && target=x86_64-apple-darwin
            fetch "$base/uv-$target.tar.gz" "$OUT/tools/uv-$target.tar.gz"
            tar -xzf "$OUT/tools/uv-$target.tar.gz" -C "$OUT/tools"
            cp "$OUT/tools/uv-$target/uv" "$OUT/input/uv/uv"
            chmod 755 "$OUT/input/uv/uv" ;;
    esac
    printf 'uv %s (https://github.com/astral-sh/uv), licensed under MIT or Apache-2.0.\n' "$UV_VERSION" \
        > "$OUT/input/uv/README.txt"
}

runtime() {
    log "building the Java runtime"
    "$JB/jlink$EXE" --add-modules "$MODULES" --strip-debug --no-header-files --no-man-pages \
        --compress=zip-6 --output "$OUT/runtime"
}

image() {
    stage
    runtime
    log "building the application image"
    local icon="$ROOT/packaging/icons/iquantum2.png" props="$OUT/launcher.properties" extra=()
    local main_opts="-Diquantum.dist=\$APPDIR -Xmx128m"
    if [ "$OS" = mac ]; then
        icon="$ROOT/packaging/icons/iquantum2.icns"
        main_opts="-Diquantum.dist=\$APPDIR -Diquantum.launcher=studio -Xmx128m"
        extra=(--mac-package-identifier org.cloudbus.iquantum --mac-package-name "iQuantum2 Studio")
        printf '%s\n' 'main-class=org.iquantum.examples.Installed' \
            'java-options=-Diquantum.dist=$APPDIR -Xmx128m' > "$props"
    elif [ "$OS" = windows ]; then
        icon="$ROOT/packaging/icons/iquantum2.ico"
        main_opts="-Diquantum.dist=\$APPDIR -Diquantum.launcher=studio -Xmx128m"
        # the console launcher gets no shortcuts: from a shortcut it would only print its usage and close
        printf '%s\n' 'main-class=org.iquantum.examples.Installed' 'win-console=true' 'win-shortcut=false' \
            'win-menu=false' 'java-options=-Diquantum.dist=$APPDIR -Xmx128m' > "$props"
    else
        printf '%s\n' 'main-class=org.iquantum.examples.Installed' \
            'java-options=-Diquantum.dist=$APPDIR -Diquantum.launcher=studio -Xmx128m' > "$props"
    fi
    "$JB/jpackage$EXE" --type app-image --dest "$OUT/image" --name "$APP" --app-version "$VERSION" \
        --vendor "$VENDOR" --description "$DESCRIPTION" --copyright "$COPYRIGHT" --icon "$icon" \
        --input "$OUT/input" --main-jar "iquantum2-$VERSION.jar" --main-class org.iquantum.examples.Installed \
        --runtime-image "$OUT/runtime" --java-options "$main_opts" --add-launcher "$SECOND=$props" \
        ${extra[@]+"${extra[@]}"}
}

# the permissions a package installs, whatever the file system gave: files 644, programs 755
permissions() {   # application folder
    find "$1" -type d -exec chmod 755 {} +
    find "$1" -type f -exec chmod 644 {} +
    chmod 755 "$1/bin/"* "$1/lib/runtime/bin/"* "$1/lib/runtime/lib/jspawnhelper" "$1/lib/app/uv/uv"
    find "$1/lib" -name '*.so' -exec chmod 755 {} +
}

deb() {
    image
    log "building the Debian package"
    local root="$OUT/deb" arch size
    arch=$(dpkg --print-architecture)
    rm -rf "$root"
    mkdir -p "$root/opt" "$root/usr/bin" "$root/usr/share/applications" "$root/usr/share/doc/iquantum" \
        "$root/usr/share/icons/hicolor/scalable/apps" "$root/DEBIAN"
    cp -R "$OUT/image/iquantum2" "$root/opt/iquantum2"
    permissions "$root/opt/iquantum2"
    ln -s /opt/iquantum2/bin/iquantum2 "$root/usr/bin/iquantum2"
    ln -s /opt/iquantum2/bin/iquantum2-studio "$root/usr/bin/iquantum2-studio"
    cp "$ROOT/packaging/icons/iquantum2.svg" "$root/usr/share/icons/hicolor/scalable/apps/iquantum2.svg"
    mkdir -p "$root/usr/share/icons/hicolor/256x256/apps" "$root/usr/share/pixmaps"
    cp "$ROOT/packaging/icons/iquantum2.png" "$root/usr/share/icons/hicolor/256x256/apps/iquantum2.png"
    cp "$ROOT/packaging/icons/iquantum2.png" "$root/usr/share/pixmaps/iquantum2.png"
    desktop_file /opt/iquantum2/bin/iquantum2-studio > "$root/usr/share/applications/iquantum2-studio.desktop"
    copyright > "$root/usr/share/doc/iquantum/copyright"
    find "$root/usr" -type d -exec chmod 755 {} +
    find "$root/usr" -type f -exec chmod 644 {} +

    size=$(du -sk --exclude=DEBIAN "$root" | cut -f1)
    cat > "$root/DEBIAN/control" <<EOF
Package: iquantum
Version: $VERSION
Section: science
Priority: optional
Architecture: $arch
Installed-Size: $size
Depends: libc6, zlib1g, libfreetype6, libfontconfig1, libx11-6, libxext6, libxi6, libxrender1, libxtst6
Recommends: libasound2t64 | libasound2, fonts-dejavu-core
Maintainer: $MAINTAINER
Homepage: https://github.com/Cloudslab/iQuantum
Description: $DESCRIPTION
 iQuantum 2.0 simulates classical clouds, quantum processors offered as cloud services,
 quantum repeater networks, quantum communication with QKD and fault-tolerant,
 error-corrected execution on one CloudSim 7 clock. It includes iQuantum2 Studio,
 the command-line launcher with 114 examples, a Java runtime and the QPUTwin
 digital twins of seven commercial quantum processors.
EOF
    cat > "$root/DEBIAN/postinst" <<'EOF'
#!/bin/sh
set -e
if command -v update-desktop-database >/dev/null 2>&1; then update-desktop-database -q /usr/share/applications || true; fi
if command -v gtk-update-icon-cache >/dev/null 2>&1; then gtk-update-icon-cache -q -t /usr/share/icons/hicolor || true; fi
exit 0
EOF
    cp "$root/DEBIAN/postinst" "$root/DEBIAN/postrm"
    chmod 755 "$root/DEBIAN" "$root/DEBIAN/postinst" "$root/DEBIAN/postrm"
    chmod 644 "$root/DEBIAN/control"
    dpkg-deb --root-owner-group -Zxz --build "$root" "$OUT/iquantum_${VERSION}_${arch}.deb"
    log "built $OUT/iquantum_${VERSION}_${arch}.deb"
}

appimage() {
    image
    log "building the AppImage"
    local dir="$OUT/AppDir" arch tool
    arch=$(uname -m)
    rm -rf "$dir"
    cp -R "$OUT/image/iquantum2" "$dir"
    permissions "$dir"
    cat > "$dir/AppRun" <<'EOF'
#!/bin/sh
# no arguments (opened from the desktop): iQuantum2 Studio; with arguments: the command-line launcher
HERE=$(dirname "$(readlink -f "$0")")
if [ $# -eq 0 ]; then
    exec "$HERE/bin/iquantum2-studio"
fi
case "$1" in
    studio | gui) shift; exec "$HERE/bin/iquantum2-studio" "$@" ;;
    *) exec "$HERE/bin/iquantum2" "$@" ;;
esac
EOF
    chmod 755 "$dir/AppRun"
    desktop_file iquantum2-studio > "$dir/iquantum2.desktop"
    cp "$ROOT/packaging/icons/iquantum2.png" "$dir/iquantum2.png"
    cp "$ROOT/packaging/icons/iquantum2.png" "$dir/.DirIcon"
    tool="$OUT/tools/appimagetool-$arch.AppImage"
    fetch "https://github.com/AppImage/appimagetool/releases/download/continuous/appimagetool-$arch.AppImage" "$tool"
    chmod 755 "$tool"
    ARCH=$arch APPIMAGE_EXTRACT_AND_RUN=1 "$tool" --no-appstream "$dir" "$OUT/iQuantum-$VERSION-$arch.AppImage"
    log "built $OUT/iQuantum-$VERSION-$arch.AppImage"
}

exe() {
    image
    log "building the Windows installer"
    "$JB/jpackage$EXE" --type exe --app-image "$OUT/image/$APP" --dest "$OUT" --name "$APP" \
        --app-version "$VERSION" --vendor "$VENDOR" --description "$DESCRIPTION" --copyright "$COPYRIGHT" \
        --license-file "$ROOT/LICENSE" --install-dir iQuantum2 --win-menu --win-menu-group iQuantum2 \
        --win-shortcut --win-dir-chooser --win-upgrade-uuid "$UPGRADE_UUID"
    mv -f "$OUT/$APP-$VERSION.exe" "$OUT/iQuantum-$VERSION-windows-x64.exe"
    log "built $OUT/iQuantum-$VERSION-windows-x64.exe"
}

dmg() {
    image
    local app="$OUT/image/$APP.app" arch=arm64
    [ "$(uname -m)" = x86_64 ] && arch=x64
    log "signing the application (ad hoc)"
    chmod 755 "$app/Contents/app/uv/uv" "$app/Contents/runtime/Contents/Home/bin/"*
    codesign --force --deep --sign - "$app"
    codesign --verify --deep --strict "$app"
    # no --license-file: a license agreement would have to be accepted before the image opens; the LICENSE is in the app
    log "building the macOS disk image"
    "$JB/jpackage" --type dmg --app-image "$app" --dest "$OUT" --name "$APP" --app-version "$VERSION" \
        --vendor "$VENDOR" --description "$DESCRIPTION" --copyright "$COPYRIGHT" \
        --mac-package-identifier org.cloudbus.iquantum --mac-package-name "iQuantum2 Studio"
    mv -f "$OUT/$APP-$VERSION.dmg" "$OUT/iQuantum-$VERSION-macos-$arch.dmg"
    log "built $OUT/iQuantum-$VERSION-macos-$arch.dmg"
}

desktop_file() {   # command
    cat <<EOF
[Desktop Entry]
Type=Application
Name=iQuantum2 Studio
GenericName=Quantum Cloud Simulator
Comment=Build, run and read quantum cloud, network and QKD simulations
Exec=$1 %f
Icon=iquantum2
Terminal=false
Categories=Science;Education;Physics;
Keywords=quantum;simulation;cloud;QKD;CloudSim;
StartupWMClass=org-iquantum-examples-IQuantumLauncher
EOF
}

copyright() {
    cat <<EOF
Format: https://www.debian.org/doc/packaging-manuals/copyright-format/1.0/
Upstream-Name: iQuantum
Source: https://github.com/Cloudslab/iQuantum

Files: *
Copyright: 2023-2026 qCLOUDS Lab, The University of Melbourne
License: Apache-2.0
 iQuantum 2.0 includes the CloudSim 7.0.1 engine, whose source files keep their original
 licence headers, the QPUTwin digital twins (Apache-2.0), uv (MIT or Apache-2.0) and
 an OpenJDK runtime (GPL-2.0 with the Classpath Exception).
 .
 On Debian systems, the full text of the Apache License 2.0 is in
 /usr/share/common-licenses/Apache-2.0 and in /opt/iquantum2/lib/app/LICENSE.
EOF
}

case "$TYPE" in
    image) image; log "built $OUT/image/$APP" ;;
    deb) deb ;;
    appimage) appimage ;;
    exe) exe ;;
    dmg) dmg ;;
esac
