#!/bin/bash
# Prepara Java 25 y las librerías nativas para iPhone. Uso: preparar_java.sh <carpeta de trabajo>
# Java: compilación para iOS de Angel Aura (GPLv2 + Classpath Exception), https://github.com/AngelAuraMC/angelauramc-openjdk-build
set -uo pipefail
W=$1; HERE="$(cd "$(dirname "$0")/../.." && pwd)"; mkdir -p "$W" && cd "$W"
curl -fsSL --retry 5 --retry-all-errors -o jre.zip https://assets.angelauramc.dev/openjdk/ios-arm64/jre25-ios-aarch64.zip || exit 1
rm -rf z java && mkdir z java && unzip -q jre.zip -d z && tar xf "$(find z -name '*.tar.xz' | head -1)" -C java || exit 1
# Paper solo acepta Java con nombre de versión "oficial" y el de iPhone dice "25.0.4-internal"
mkdir -p arr && javac --release 17 -d arr "$HERE/ios/helper/Arranque.java" && jar cf java/arranque.jar -C arr Arranque.class || exit 1
# Lo que un servidor no usa
rm -rf java/bin/{jwebserver,jfr,rmiregistry,jrunscript,keytool} java/lib/fonts java/lib/libjsound.dylib java/man java/legal/java.desktop/*.md
mkdir -p natives srv && cd srv && python3 "$HERE/.github/test/get_server.py" geyser floodgate chunky && cd ..
# WebRTC para Bedrock: la de Mac de Geyser sirve en iPhone cambiando la plataforma
N=$(unzip -Z1 srv/plugins/geyser.jar | grep -iE 'datachannel.*dylib$' | grep -iE 'arm64|aarch64' | head -1); echo "Geyser trae: $N"
[ -n "$N" ] && unzip -p srv/plugins/geyser.jar "$N" > natives/libdatachannel-java.dylib
curl -fsSL --retry 5 -o sq.jar https://maven-central.storage-download.googleapis.com/maven2/org/xerial/sqlite-jdbc/3.50.3.0/sqlite-jdbc-3.50.3.0.jar && unzip -p sq.jar org/sqlite/native/Mac/aarch64/libsqlitejdbc.dylib > natives/libsqlitejdbc.dylib
# Skins de Bedrock con accesorios: la misma extensión de Geyser que usa Android
mkdir -p ext && curl -fsSL --retry 5 --retry-all-errors -o gson.jar https://maven-central.storage-download.googleapis.com/maven2/com/google/code/gson/gson/2.11.0/gson-2.11.0.jar \
  && javac --release 21 -nowarn -cp srv/plugins/geyser.jar:gson.jar -d ext $(find "$HERE/geyser-extension/src" -name '*.java') && cp "$HERE/geyser-extension/extension.yml" ext/ && jar cf natives/cubehost-skins.jar -C ext . || exit 1
pasar() { # carpeta, plataforma (2 iPhone, 7 simulador)
  find "$1" -type f | while read -r f; do
    file -b "$f" | grep -q Mach-O || continue
    chmod u+w "$f"; lipo -thin arm64 "$f" -output "$f.t" 2>/dev/null && mv "$f.t" "$f"
    vtool -set-build-version "$2" 15.0 26.0 -replace -output "$f.t" "$f" 2>/dev/null && mv "$f.t" "$f"
    codesign -f -s - "$f" 2>/dev/null || ldid -S "$f"
  done
}
rm -rf dev sim; mkdir dev sim; for d in dev sim; do cp -R java natives $d/; done
pasar dev 2; pasar sim 7
xcrun -sdk iphoneos clang -arch arm64 -miphoneos-version-min=15.0 -O2 -DSTANDALONE -o dev/cubejava "$HERE/ios/helper/main.c"
xcrun -sdk iphonesimulator clang -arch arm64 -mios-simulator-version-min=15.0 -O2 -DSTANDALONE -o sim/cubejava "$HERE/ios/helper/main.c" && codesign -f -s - sim/cubejava
for f in dev/cubejava dev/java/lib/server/libjvm.dylib dev/natives/*.dylib; do echo "$f: $(vtool -show-build "$f" | grep -E 'platform|minos' | tr -s ' ' | tr '\n' ' ')"; otool -L "$f" | grep -v ':$' | grep -vE 'libSystem|libc\+\+|@rpath|libobjc' ; done
du -sh dev sim
