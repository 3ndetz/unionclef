#!/bin/bash
# ev.sh LOG CLIENT MAXMIN [STALLPOLLS]: wake on death, run end, task over, a stall (N polls of ~22 s within 6 blocks and no item change), or a key item count change.
L=$1; C=$2; S=${4:-14}; for i in $(seq 1 60); do [ -s $L ] && grep -aqE '^ *t=' $L && break; docker ps -q --filter name="$C\$" | grep -q . || sleep 5; sleep 3; done
key(){ grep -aE '^ *t=[0-9]+s' $L | tail -1 | grep -oE "held=[^ ]*"; }
D0=$(grep -acE 'deaths=[1-9]|^ *DEATH' $L); K0=$(key); R0=$(grep -acE '^ *(rung|\[rung)' $L)
for i in $(seq 1 $(($3*6))); do sleep 10
 docker ps -q --filter name="$C\$" | grep -q . || { echo "== RUN ENDED"; break; }
 [ "$(grep -acE 'deaths=[1-9]|^ *DEATH' $L)" -gt "$D0" ] && { echo "== DEATH"; break; }
 K=$(key); [ -z "$K0" ] && K0=$K; [ "$K" != "$K0" ] && { [ -z "$UNTIL" ] || echo "$K" | grep -qE "$UNTIL"; } && { echo "== KEY ITEMS $K0 -> $K"; break; }
 grep -aE '^ *t=[0-9]+s' $L | tail -$S | sed -E 's/.*pos=([-0-9]+)[^,]*,([-0-9]+)[^,]*,([-0-9]+)[^ ]* items=([0-9]+).*/\1 \2 \3 \4/' | awk -v S=$S '{if(NR==1){a=$1;b=$2;c=$3;d=$4} if(($1-a)^2+($2-b)^2+($3-c)^2>36||($4-d)^2>9)m=1} END{exit !(NR==S&&!m)}' && { echo "== STALL"; break; }
 tail -3 $L | grep -aq 'active=false' && { echo "== TASK OVER"; break; }
done
bash C:/Repos/pet/unionclef/deploy/runner/artifacts/survexp-20261222/st.sh $L $C 14 10
