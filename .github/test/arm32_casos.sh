#!/data/data/com.termux/files/usr/bin/bash
# Prueba muchas opciones de Java seguidas en 32 bits. Uso: arm32_casos.sh <archivo con "nombre|segundos|opciones">
cd /tmp32/server || exit 1
apt-get install -y gdb 2>&1 | tail -1
LOW="-Xms128M -Xmx768M -XX:+PerfDisableSharedMem -XX:ReservedCodeCacheSize=64m -Xss1M -XX:MaxDirectMemorySize=96m"
cpu() { for t in /proc/$1/task/*; do echo "$(sed 's/.*) //' $t/stat | awk '{print $12, $13, $1}') $(cat $t/comm) $(basename $t)"; done | sort -rn | head -4; }
while IFS='|' read -r name limit opts; do
  [ -z "$name" ] && continue
  rm -f in log.txt vm.log hs_err*; mkfifo in
  java -Dterminal.jline=false -Dterminal.ansi=false -Duser.language=en $LOW -XX:+IgnoreUnrecognizedVMOptions -XX:+UnlockDiagnosticVMOptions -XX:+UnlockExperimentalVMOptions $opts -jar paper.jar --nogui < in > log.txt 2>&1 &
  P=$!; exec 4>in; t0=$(date +%s); ok=NO; last=0; n0=-1
  while :; do sleep 2; now=$(( $(date +%s)-t0 )); grep -q 'Done (' log.txt && { ok=SI; break; }; kill -0 $P 2>/dev/null || { ok=MURIO; break; }
    n=$(wc -l < log.txt); [ "$n" != "$n0" ] && { n0=$n; last=$now; }; [ $((now-last)) -ge ${CALLADO:-45} ] && break; [ $now -ge $limit ] && break; done
  echo "=== $name: encendio=$ok segundos=$now lineas=$(wc -l < log.txt) · $opts"
  if [ $ok != SI ]; then
    grep -vE '^\s+at ' log.txt | tail -6 | cut -c1-300
    if [ $ok = NO ]; then cpu $P; [ -f vm.log ] && tail -12 vm.log | cut -c1-260; fi
    if [ $ok = NO ] && [ "${name#gdb}" != "$name" ]; then
      gdb -p $P -batch -ex 'set pagination off' -ex 'info threads' -ex 'thread apply all bt 25' -ex 'info sharedlibrary' 2>&1 | grep -vE 'warning|debug info|^\[New|debugging symbols' | cut -c1-220 | head -230
    fi
    for h in hs_err*; do [ -f "$h" ] && { grep -vE '^$' $h | cut -c1-220 | head -150; rm -f $h; }; done
  fi
  [ $ok = SI ] && { echo stop >&4; for i in $(seq 30); do kill -0 $P 2>/dev/null || break; sleep 1; done; }
  kill -9 $P 2>/dev/null; wait $P 2>/dev/null; exec 4>&-
done < "$1"
exit 0
