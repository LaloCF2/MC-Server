#!/data/data/com.termux/files/usr/bin/bash
# Prueba muchas opciones de Java seguidas en 32 bits. Uso: arm32_casos.sh <archivo con "nombre|segundos|opciones">
cd /tmp32/server || exit 1
set -m  # sin esto bash bloquea SIGQUIT y Java no puede dar su volcado
LOW="-Xms128M -Xmx768M -XX:+PerfDisableSharedMem -XX:ReservedCodeCacheSize=64m -Xss1M -XX:MaxDirectMemorySize=96m"
cpu() { for t in /proc/$1/task/*; do echo "$(sed 's/.*) //' $t/stat | awk '{print $12, $13, $1}') $(cat $t/comm) $(basename $t)"; done | sort -rn | head -4; }
while IFS='|' read -r name limit CALLADO opts; do
  [ -z "$name" ] && continue
  rm -f in log.txt vm.log hs_err*; mkfifo in
  java -Dterminal.jline=false -Dterminal.ansi=false -Duser.language=en $LOW -XX:+IgnoreUnrecognizedVMOptions -XX:+UnlockDiagnosticVMOptions -XX:+UnlockExperimentalVMOptions $opts -jar paper.jar --nogui < in > log.txt 2>&1 &
  P=$!; exec 4>in; t0=$(date +%s); ok=NO; last=0; n0=-1
  while :; do sleep 2; now=$(( $(date +%s)-t0 )); grep -q 'Done (' log.txt && { ok=SI; break; }; kill -0 $P 2>/dev/null || { ok=MURIO; break; }
    n=$(wc -l < log.txt); [ "$n" != "$n0" ] && { n0=$n; last=$now; }; [ $((now-last)) -ge ${CALLADO:-45} ] && break; [ $now -ge $limit ] && break; done
  echo "=== $name: encendio=$ok segundos=$now lineas=$(wc -l < log.txt) · $opts"
  if [ $ok != SI ]; then
    grep -vE 'INFO]: Loading|^$' log.txt | tail -${COLA:-15} | cut -c1-260
    if [ $ok = NO ]; then cpu $P; [ -f vm.log ] && tail -12 vm.log | cut -c1-260; fi
    [ $ok = MURIO ] && grep -nE -B2 -A28 'Exception|^Description|Error:' crash-reports/*.txt 2>/dev/null | cut -c1-260 | head -110; rm -rf crash-reports
    if [ $ok = NO ] && [ "${name#dep}" != "$name" ]; then
      ls /proc/$P/task | while read t; do echo "$t $(cat /proc/$P/task/$t/comm)"; done > hilos.txt; tail -${CLS:-25} vm.log | cut -c1-200
      touch atorado; for k in $(seq 60); do [ -f depurado ] && break; sleep 1; done; cat gdb.txt | cut -c1-200; rm -f atorado depurado
    fi
    for h in hs_err*; do [ -f "$h" ] && { sed -n '/^# Problem/,/^Dynamic libraries/p' $h | grep -vE '^$' | cut -c1-220 | head -${HSL:-260}; rm -f $h; }; done
  fi
  if [ $ok = SI ]; then echo "RAM $(awk '/VmRSS/{print int($2/1024)}' /proc/$P/status) MB"; grep -E 'Done \(|Geyser|WARN|ERROR|FATAL' log.txt | cut -c1-220 | head -50
    echo list >&4; echo 'time set day' >&4; sleep 60; echo tps >&4; sleep 5; tail -5 log.txt | cut -c1-200; kill -0 $P && cpu $P; fi
  [ $ok = SI ] && { echo stop >&4; for i in $(seq 30); do kill -0 $P 2>/dev/null || break; sleep 1; done; }
  kill -9 $P 2>/dev/null; wait $P 2>/dev/null; exec 4>&-
done < "$1"
exit 0
