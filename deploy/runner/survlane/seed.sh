#!/bin/bash
# seed.sh JAR SEED MIN TAG: a playthrough from an empty inventory on lane a, own server container for the seed. RATE=ticks/s, REC=--record.
# Not stopped on death. The server is thrown away and made anew each time (uc-seed-server / uc-seed-data).
PY=/c/Users/jayra/AppData/Local/Python/pythoncore-3.14-64/python.exe; A=C:/Repos/pet/unionclef/deploy/runner/artifacts/survexp-20261222
$PY "$(cygpath -m C:/Users/jayra/AppData/Local/Temp/wt-surv)/deploy/runner/loadgate.py" wait 180 || exit 3
export PYTHONIOENCODING=utf-8 MSYS_NO_PATHCONV=1
export UC_LANE=a UC_GAMER_CLIENT=uctest-gamer-client UC_GAMER_SERVER=uc-seed-server UC_GAMER_HOST=uc-seed-server; N=seed$2-$1-$4
JAR=C:/Repos/pet/unionclef/deploy/run/mods-a/unionclef-1.21.11-0.95.67.jar
docker stop $UC_GAMER_CLIENT >/dev/null; docker rm -f uc-seed-server >/dev/null 2>&1; docker volume rm uc-seed-data >/dev/null 2>&1
cp $A/$1.jar $JAR && cmp $A/$1.jar $JAR || exit 1
docker inspect uctest-gamer-server-2 --format '{{range .Config.Env}}{{println .}}{{end}}' | grep -E "^(VERSION|MODE|EULA|LEVEL_TYPE|SYNC|VIEW|MAX_MEM|INIT_MEM|JVM|SPAWN|GENERATE|ONLINE|SIMUL|TYPE|DIFF|UID|GID|RCON|ENABLE_RCON|OPS|ALLOW)" > C:/Users/jayra/AppData/Local/Temp/seedenv.$$
docker run -d --name uc-seed-server --network uctest --cpus 3 --env-file "$(cygpath -m C:/Users/jayra/AppData/Local/Temp/seedenv.$$)" -e SEED=$2 -v uc-seed-data:/data itzg/minecraft-server:latest >/dev/null || exit 1
rm -f C:/Users/jayra/AppData/Local/Temp/seedenv.$$; docker start $UC_GAMER_CLIENT >/dev/null
bash $A/rate.sh $UC_GAMER_SERVER $UC_GAMER_CLIENT $A/$N.log > $A/$N.rate &
for i in $(seq 1 120); do docker exec $UC_GAMER_CLIENT bash -c '(exec 3<>/dev/tcp/127.0.0.1/25333)' 2>/dev/null && break; sleep 2; done; sleep 10
cd C:/Users/jayra/AppData/Local/Temp/wt-surv/deploy/runner; R=artifacts/gamer_run1a.mp4; rm -f $R
$PY gamer_smoke.py $3 --checkpoint-every 3 --checkpoint-objectives --save-end $N $REC > $A/$N.log 2>&1 < /dev/null
[ -n "$REC" ] && cp $R $A/$N.mp4
docker exec $UC_GAMER_CLIENT sh -c 'cat /mc-data/logs/latest.log' </dev/null > $A/$N.client
docker stop $UC_GAMER_CLIENT $UC_GAMER_SERVER >/dev/null
grep -aE "DEATH|deaths this run|ladder|fps|save changes|Traceback|INVALID|FAILED" $A/$N.log | cut -c1-300
