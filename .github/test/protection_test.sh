#!/usr/bin/env bash
# Enciende Paper con los plugins de Protección y manda los mismos comandos que manda la app.
set -uo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
W="$RUNNER_TEMP/prot"; mkdir -p "$W"; cd "$W"
python3 "$HERE/get_server.py" coreprotect griefprevention essentialsx openinv grimac authmereloaded luckperms
echo eula=true > eula.txt
printf 'online-mode=false\nlevel-name=world\nlevel-type=minecraft\\:flat\nspawn-protection=0\nview-distance=4\npause-when-empty-seconds=%s\n' "${PAUSE:--1}" > server.properties
rm -f in; mkfifo in
java -Xmx2G -Dterminal.jline=false -Dterminal.ansi=false -jar paper.jar --nogui < in > log.txt 2>&1 &
PID=$!; exec 3>in
for i in $(seq 1 180); do grep -q 'Done (' log.txt && break; kill -0 $PID 2>/dev/null || break; sleep 2; done
grep -q 'Done (' log.txt || { tail -100 log.txt; exit 1; }
sleep 10
echo "===== ARRANQUE: avisos ====="; grep -E 'WARN|ERROR|Disabling|Could not load' log.txt | cut -c1-240 | head -60
run() { # espera, comando
  local n; n=$(wc -l < log.txt); local t0; t0=$(date +%s%3N)
  echo "$2" >&3
  local first=""
  while [ $(( $(date +%s%3N) - t0 )) -lt "$1" ]; do
    if [ -z "$first" ] && [ "$(wc -l < log.txt)" -gt "$n" ]; then first=$(( $(date +%s%3N) - t0 )); fi
    sleep 0.05
  done
  echo; echo ">>> $2   (primera respuesta a los ${first:-NADA} ms)"
  tail -n +$((n+1)) log.txt | cut -c1-260 | head -25
}
run 2500 "plugins"
run 1000 "forceload add 0 0 64 64"
run 3000 "co status"
run 1500 "fill 20 -60 20 26 -56 26 minecraft:stone"
run 6000 "summon minecraft:creeper 23 -55 23 {ignited:1b,Fuse:5,ExplosionRadius:4}"
run 6000 "summon minecraft:tnt 23 -57 23 {fuse:5}"
sleep 8
while IFS= read -r c; do [ -n "$c" ] && run 5000 "$c"; done < "$HERE/protection_commands.txt"
echo stop >&3; wait $PID
