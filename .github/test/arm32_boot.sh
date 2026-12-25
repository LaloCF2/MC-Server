#!/data/data/com.termux/files/usr/bin/bash
# Dentro de un Termux de 32 bits (arm): enciende Paper igual que la app y, si se calla, pide a Java el volcado de hilos.
# Uso: arm32_boot.sh <nombre> <segundos> [opciones extra de Java…]
name=$1; limit=$2; shift 2
cd /tmp32/server || exit 1
LOW="-Xms128M -Xmx768M -XX:+PerfDisableSharedMem -Dio.netty.allocator.numDirectArenas=1 -Dio.netty.allocator.numHeapArenas=1 -Dio.netty.allocator.maxOrder=9 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:ReservedCodeCacheSize=64m -Xss1M -XX:MaxDirectMemorySize=96m -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=25"
[ "${SINOPC:-}" = 1 ] && LOW="-Xmx768M"
limit=${LIMIT:-$limit}
rm -f in log.txt; mkfifo in
java -Dterminal.jline=false -Dterminal.ansi=false -Duser.language=en -Duser.country=US -Dfile.encoding=UTF-8 $LOW "$@" -jar paper.jar --nogui < in > log.txt 2>&1 &
P=$!; exec 4>in
t0=$(date +%s); last=0; n0=-1; ok=NO; dumped=0
while :; do
  sleep 2; now=$(( $(date +%s) - t0 ))
  grep -q 'Done (' log.txt && { ok=SI; break; }
  kill -0 $P 2>/dev/null || { ok=MURIO; break; }
  n=$(wc -l < log.txt); [ "$n" != "$n0" ] && { n0=$n; last=$now; }
  if [ $((now - last)) -ge 90 ] && [ $dumped -lt 2 ]; then
    dumped=$((dumped+1)); echo "=== $name: 90 s callado en el segundo $now, volcado $dumped"
    before=$n; for t in /proc/$P/task/*; do echo "$(awk '{print $(NF-37)+$(NF-36)}' $t/stat) $(cat $t/comm)"; done | sort -rn | head -5; [ "${QUIT:-1}" = 1 ] && kill -3 $P; sleep 8; tail -n +$((before+1)) log.txt | head -${DUMP:-260}; n0=$(wc -l < log.txt); last=$now
  fi
  [ $now -ge $limit ] && break
done
echo "=== RESULTADO $name: encendio=$ok segundos=$(( $(date +%s) - t0 )) RSS=$(awk '/VmRSS/{print int($2/1024)}' /proc/$P/status 2>/dev/null) MB"
grep -vE '^\s+at |^"|^$|java.lang.Thread.State' log.txt | cut -c1-260 | tail -${LINES_OUT:-90}
[ $ok = SI ] && { echo stop >&4; for i in $(seq 40); do kill -0 $P 2>/dev/null || break; sleep 1; done; }
kill -9 $P 2>/dev/null; for h in hs_err*; do [ -f $h ] && { echo "--- $h"; head -${HS:-330} $h | cut -c1-230; rm -f $h; }; done; exec 4>&-; exit 0
