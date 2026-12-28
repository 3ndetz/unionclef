# pin.sh LOG NAME: copy the first save taken in the Overworld to NAME (a run prunes its own saves).
C=C:/Users/jayra/AppData/Local/Temp/wt-surv/deploy/runner/checkpoints; until [ -f $1 ]; do sleep 5; done
for i in $(seq 1 1400); do sleep 5; tail -3 $1 | grep -q "GAMER_SMOKE" && exit
 L=$(grep -aoE "\[checkpoint\] saved [^:]*" $1 | tail -1 | awk '{print $3}'); [ -n "$L" ] || continue
 grep -a "saving $L " $1 | grep -q "dim=minecraft:overworld" && { cp -r $C/$L $C/$2; exit; }
done
