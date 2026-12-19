#!/usr/bin/env bash
# Prueba real del convertidor: mundo de Bedrock → Java con Chunker → se abre en Paper (la versión más nueva)
# y se revisa que los chunks convertidos sigan ahí (que Paper no los regenere).
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
UA="CubeHost-CI/1.0 (https://github.com/LaloCF2/MC-Server)"
W="$RUNNER_TEMP/conv"
mkdir -p "$W" && cd "$W"

pip install -q nbtlib

python3 - > paper.env <<'EOF'
import json, re, urllib.request
UA = "CubeHost-CI/1.0 (https://github.com/LaloCF2/MC-Server)"
def get(u):
    return json.load(urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": UA})))
p = get("https://fill.papermc.io/v3/projects/paper")
vs = [v for g in p["versions"].values() for v in g if re.fullmatch(r"\d+(\.\d+)*", v)]
vs.sort(key=lambda v: [int(x) for x in v.split(".")], reverse=True)
for v in vs:
    builds = get(f"https://fill.papermc.io/v3/projects/paper/versions/{v}/builds")
    st = [b for b in builds if b.get("channel", "").upper() in ("STABLE", "RECOMMENDED")]
    if st:
        best = max(st, key=lambda b: b["id"])
        print(f"MC={v}")
        print(f"BUILD={best['id']}")
        print(f"URL={best['downloads']['server:default']['url']}")
        break
EOF
cat paper.env
source paper.env
curl -fsSL -A "$UA" -o paper.jar "$URL"
curl -fsSL -o chunker.jar "https://github.com/LaloCF2/MC-Server/releases/download/natives/chunker-cli.jar"

# Mundo de Bedrock real (de las pruebas de Chunker)
curl -fsSL -o bedrock.zip "https://raw.githubusercontent.com/HiveGamesOSS/Chunker/main/cli/src/test/resources/integration/worlds/${BEDROCK_WORLD:-BEDROCK_R20_80}.zip"
mkdir -p bedrock && unzip -q bedrock.zip -d bedrock
BROOT="$(dirname "$(find bedrock -name level.dat | head -1)")"

# El formato de Java igual o más viejo que el servidor
FMT=$( (java -jar chunker.jar -i bedrock -o x -f '?' 2>&1 || true) | grep -oE '\bJAVA_[0-9_]+\b' | sort -u | python3 -c "
import sys
mc=[int(x) for x in '$MC'.split('.')]
best=None
for f in sys.stdin.read().split():
    v=[int(x) for x in f[5:].split('_')]
    if v<=mc and (best is None or v>best[0]): best=(v,f)
print(best[1])")
if [ "${FORMAT_MODE:-server}" = "newest" ]; then
  FMT=$( (java -jar chunker.jar -i bedrock -o x -f '?' 2>&1 || true) | grep -oE '\bJAVA_[0-9_]+\b' | sort -u | python3 -c "
import sys
fs=sys.stdin.read().split()
print(max(fs,key=lambda f:[int(x) for x in f[5:].split('_')]))")
fi
echo "Servidor Paper $MC (build $BUILD) · Formato de Chunker: $FMT"

java -Xmx2G -jar chunker.jar -i "$BROOT" -o conv -f "$FMT" 2>&1 | grep -vE '%$|Missing (entity|block|potion|item)' | tail -5

REG=dimensions/minecraft/overworld/region
[ -d "conv/$REG" ] || REG=region
python3 "$HERE/region_fp.py" "conv/$REG" > antes.json

mkdir -p srv && cp paper.jar srv/ && cp -r conv srv/world
cd srv
echo eula=true > eula.txt
printf 'online-mode=false\nlevel-name=world\nsync-chunk-writes=true\n' > server.properties
rm -f in && mkfifo in
java -Xmx3G -jar paper.jar nogui < in > log.txt 2>&1 &
PID=$!
exec 3>in
for i in $(seq 1 240); do grep -q 'Done (' log.txt && break; kill -0 $PID 2>/dev/null || break; sleep 2; done
grep -q 'Done (' log.txt || { echo "Paper no arrancó"; tail -80 log.txt; exit 1; }
# Revisa que los comandos de la Forja y la Arena PvP los entienda esta versión
while IFS= read -r c; do [ -n "$c" ] && echo "$c" >&3 && sleep 0.3; done < "$HERE/forge_commands.txt"
echo "forceload add -112 -112 112 112" >&3
sleep 25
echo "save-all flush" >&3
sleep 15
echo "stop" >&3
wait $PID || true
exec 3>&-

echo "----- respuesta a los comandos de la Forja -----"
sed -n '/Done (/,$p' log.txt | grep -vE 'Saving|ChunkHolderManager|forceload|Stopping|spark|Closing|Flushing|ThreadedAnvil|Marked' | head -80 || true
echo "----- avisos del servidor -----"
grep -iE 'newer|chunk|corrupt|regenerat|migrat|world|error|exception' log.txt | head -60 || true
echo "-------------------------------"
find world -maxdepth 4 -type d | head -40

REG2=world/dimensions/minecraft/overworld/region
[ -d "$REG2" ] || REG2=world/region
python3 "$HERE/region_fp.py" "$REG2" > ../despues.json
cd ..
python3 "$HERE/region_fp.py" --debug "conv/$REG" "srv/$REG2" "0,0" || true
if [ "${FORMAT_MODE:-server}" = "newest" ] && [ "$FMT" != "JAVA_${MC//./_}" ]; then
  # Un mundo más nuevo que el servidor: se espera que Paper lo regenere (por eso la app no lo deja usar)
  if python3 "$HERE/region_fp.py" --compare antes.json despues.json --area -7 -7 6 6; then
    echo "Inesperado: Paper abrió un mundo más nuevo que él"; exit 1
  fi
  echo "Confirmado: Paper $MC regenera un mundo de $FMT. La app solo deja usar mundos de la versión del servidor o anteriores."
else
  python3 "$HERE/region_fp.py" --compare antes.json despues.json --area -7 -7 6 6
fi
