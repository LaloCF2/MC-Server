#!/data/data/com.termux/files/usr/bin/bash
cd /tmp32/server; cp ../Mate.java .; javac Mate.java || exit 0
run() { n=$1; r=$2; shift 2; timeout 200 java -Xmx128M -XX:-ProfileExceptionHandlers -Dnombre=$n -Drondas=$r "$@" Mate 2>&1 | tail -4 | cut -c1-900; }
echo "=== mate encendio=x"
run interprete 1 -Xint; run interprete-sin-atajos 1 -Xint -XX:-InlineIntrinsics
run c1 400 -XX:TieredStopAtLevel=1; run c1-sin-atajos 400 -XX:TieredStopAtLevel=1 -XX:+UnlockDiagnosticVMOptions -XX:-InlineIntrinsics
run c2 2000 ; run c2-sin-perfil 2000 -XX:-TieredCompilation; run nivel3 400 -XX:TieredStopAtLevel=3
