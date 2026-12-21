#!/usr/bin/env bash
# CoreProtect con SQLite (como en Android): explosiones, historial y deshacer de verdad. Sin GriefPrevention, que frena las explosiones.
set -uo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
W="$RUNNER_TEMP/prot2"; mkdir -p "$W"; cd "$W"
python3 "$HERE/get_server.py" coreprotect
echo eula=true > eula.txt
printf 'online-mode=false\nlevel-type=minecraft\\:flat\nview-distance=4\n' > server.properties
mkdir -p plugins/CoreProtect && echo 'database-type: sqlite' > plugins/CoreProtect/config.yml
rm -f in; mkfifo in
java -Xmx2G -Dterminal.jline=false -Dterminal.ansi=false -jar paper.jar --nogui < in > log.txt 2>&1 &
PID=$!; exec 3>in
for i in $(seq 1 180); do grep -q 'Done (' log.txt && break; kill -0 $PID 2>/dev/null || break; sleep 2; done
grep -iE 'coreprotect|sqlite' log.txt | head -20
run() { local n; n=$(wc -l < log.txt); echo "$2" >&3; sleep "$1"; echo; echo ">>> $2"; tail -n +$((n+1)) log.txt | cut -c1-260 | head -${3:-30}; }
sleep 5
run 2 "forceload add 0 0 64 64"
run 4 "co status"
run 2 "fill 20 -60 20 28 -54 28 minecraft:stone"
run 2 "fill 23 -58 23 25 -56 25 minecraft:air"
run 6 "summon minecraft:creeper 24 -58 24 {ignited:1b,Fuse:5s,ExplosionRadius:4b}"
run 2 "fill 40 -60 40 48 -54 48 minecraft:stone"
run 6 "summon minecraft:tnt 44 -53 44 {fuse:5s}"
run 3 "execute if block 27 -57 24 minecraft:stone"
sleep 5
run 5 "co lookup u:#creeper t:1h"
run 5 "co lookup u:#creeper t:1h a:-block"
run 5 "co lookup u:#tnt t:1h"
run 6 "co rollback u:#creeper t:1h r:#global"
run 6 "co rollback u:#tnt t:1h r:#global"
run 5 "co undo"
run 5 "co restore u:#creeper t:1h r:#global"
run 4 "co lookup u:#global t:1h a:block"
run 4 "co lookup u:#global t:1h a:-container"
run 4 "co lookup u:#global t:1h a:chat"
run 4 "co lookup t:1h i:chest a:-container"
run 4 "co lookup u:#fire t:1h"
grep -vE '^\s*#|^\s*$' plugins/CoreProtect/config.yml | head -40; ls -la plugins/CoreProtect
echo stop >&3; wait $PID
