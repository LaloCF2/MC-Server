#!/usr/bin/env bash
# Mide cuánto tarda en encender y cuánta memoria real usa Paper + Geyser + Floodgate con distintas opciones.
set -uo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
W="$RUNNER_TEMP/mem"; mkdir -p "$W/base"; cd "$W/base"
python3 "$HERE/get_server.py" geyser floodgate
echo eula=true > eula.txt
G1OLD="-XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 -XX:G1HeapRegionSize=8M -XX:G1ReservePercent=20 -XX:G1HeapWastePercent=5 -XX:G1MixedGCCountTarget=4 -XX:InitiatingHeapOccupancyPercent=15 -XX:G1MixedGCLiveThresholdPercent=90 -XX:G1RSetUpdatingPauseTimePercent=5 -XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem -XX:MaxTenuringThreshold=1"
NETTY="-Dio.netty.allocator.numDirectArenas=1 -Dio.netty.allocator.numHeapArenas=1 -Dio.netty.allocator.maxOrder=9"
LOW="-XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:ReservedCodeCacheSize=64m -Xss512k -XX:MaxDirectMemorySize=96m -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=25 -XX:+PerfDisableSharedMem $NETTY"
G1NEW="-XX:+UseG1GC -XX:+UnlockExperimentalVMOptions -XX:+UseCompactObjectHeaders -XX:MaxGCPauseMillis=130 -XX:G1HeapRegionSize=4M -XX:G1PeriodicGCInterval=30000 -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=30 -XX:+PerfDisableSharedMem -XX:+UseStringDeduplication $NETTY"
low_props() { printf 'online-mode=true\nview-distance=4\nsimulation-distance=3\npause-when-empty-seconds=60\nspawn-protection=0\n' > server.properties; }
norm_props() { printf 'online-mode=true\nview-distance=6\nsimulation-distance=4\nspawn-protection=0\n' > server.properties; }
trial() { # nombre, props, opciones
  local d="$W/$1"; cp -r "$W/base" "$d"; cd "$d"; $2
  rm -f in; mkfifo in
  local t0; t0=$(date +%s)
  taskset -c 0-3 java $3 -Dterminal.jline=false -Dterminal.ansi=false -Duser.language=en -jar paper.jar --nogui < in > log.txt 2>&1 &
  local P=$!; exec 4>in; local ok=NO
  for i in $(seq 1 240); do grep -q 'Done (' log.txt && { ok=SI; break; }; kill -0 $P 2>/dev/null || break; sleep 1; done
  local t1; t1=$(date +%s)
  local jp; jp=$(pgrep -f "java.*paper.jar" | tail -1)
  local boot_hwm; boot_hwm=$(awk '/VmHWM/{print int($2/1024)}' /proc/$jp/status 2>/dev/null)
  sleep 100
  local n; n=$(wc -l < log.txt); echo list >&4; sleep 3
  local resp; resp=$(tail -n +$((n+1)) log.txt | grep -c 'players online')
  local rss; rss=$(awk '/VmRSS/{print int($2/1024)}' /proc/$jp/status 2>/dev/null)
  local c0 c1; c0=$(awk '{print $14+$15}' /proc/$jp/stat); sleep 10; c1=$(awk '{print $14+$15}' /proc/$jp/stat)
  printf '%-16s encendio=%s segundos=%-4s pico=%-5s MB  reposo=%-5s MB  cpu_reposo=%s%%  responde_comandos=%s  OOM=%s\n' "$1" "$ok" "$((t1-t0))" "$boot_hwm" "$rss" "$(( (c1-c0)/10 ))" "$resp" "$(grep -c OutOfMemory log.txt)" | tee -a "$W/resumen.txt"
  [ "$ok" = SI ] || { grep -vE '^\s+at ' log.txt | tail -15; }
  echo stop >&4; for i in $(seq 1 40); do kill -0 $P 2>/dev/null || break; sleep 1; done; kill -9 $P 2>/dev/null; exec 4>&-
  cd "$W"
}
trial calentar norm_props "-Xms512M -Xmx2048M"
cp -r "$W/calentar/libraries" "$W/calentar/versions" "$W/calentar/cache" "$W/base/" 2>/dev/null
trial viejo_2gb norm_props "-Xms1024M -Xmx1536M -XX:+UseSerialGC"
trial bajo_512 low_props "-Xms128M -Xmx512M $LOW"
trial bajo_640 low_props "-Xms128M -Xmx640M $LOW"
trial bajo_768 low_props "-Xms128M -Xmx768M $LOW"
trial viejo_alto norm_props "-Xms1024M -Xmx3072M $G1OLD"
trial nuevo_alto norm_props "-Xms512M -Xmx3072M -XX:ActiveProcessorCount=4 $G1NEW"
trial nuevo_medio norm_props "-Xms256M -Xmx1536M -XX:ActiveProcessorCount=4 $G1NEW"
echo; echo "===== RESUMEN ====="; cat "$W/resumen.txt"
