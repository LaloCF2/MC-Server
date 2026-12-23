#!/data/data/com.termux/files/usr/bin/bash
cd /tmp32/server; cp ../Mate.java .; javac Mate.java || exit 0
run() { n=$1; r=$2; shift 2; timeout 300 java -Xmx128M -XX:-ProfileExceptionHandlers -Drondas=$r "$@" Mate > /tmp32/mate-$n.txt 2>&1; }
run interprete 1 -Xint; run c1 3000 -XX:TieredStopAtLevel=1; run c2 6000; run c2solo 20000 -XX:-TieredCompilation
