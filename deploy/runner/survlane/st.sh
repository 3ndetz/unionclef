#!/bin/bash
# st.sh LOG CLIENT [N]: last N task changes with position and health, then the client's last messages.
L=$1; C=$2; N=${3:-25}
grep -aE "^ *t=|Main task" $L | sed -E 's/.*1\. Main task: <[^>]*> ?/M /; s/inGame.*(hp=[0-9.]+).*(pos=[-0-9.,]+) items=([0-9]+) held=([^ ]*).*/\1 \2 \4/' | awk '/^ *t=/{p=$0;next}{k=substr($0,1,60); if(k!=o){print p" | "substr($0,1,130); o=k}}END{print p}' | tail -$N
docker logs --since 2m $C 2>&1 | grep -a "§2§l§o" | grep -avE "Excluded|Circumst|Blacklist|primDrive|CLICK|wlk|ETITEM|CRAFTDEC|PICKUPDEC|Refreshed|Time taken" | sed -E 's/.*([0-9]{2}:[0-9]{2}:[0-9]{2})\].*§2§l§o(.*)/\1 \2/' | cut -c1-170 | tail -${4:-12}
