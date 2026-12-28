# play.sh JARNAME LETTER MIN SAVE [RUNTAG]: one replay on lane a or b with that lane's own mods folder.
/c/Users/jayra/AppData/Local/Python/pythoncore-3.14-64/python.exe C:/Users/jayra/AppData/Local/Temp/wt-surv/deploy/runner/loadgate.py wait 180 || exit 3
A=C:/Repos/pet/unionclef/deploy/runner/artifacts/survexp-20261222; PY=/c/Users/jayra/AppData/Local/Python/pythoncore-3.14-64/python.exe
export PYTHONIOENCODING=utf-8 MSYS_NO_PATHCONV=1; J=$1; L=$2; MIN=$3; FROM=$4; N=$J-$L${5:-1}
if [ $L = b ]; then export UC_LANE=b UC_GAMER_CLIENT=uctest-gamer-client-2 UC_GAMER_SERVER=uctest-gamer-server-2 UC_GAMER_HOST=gamer-server-2
else export UC_GAMER_CLIENT=uctest-gamer-client UC_GAMER_SERVER=uctest-gamer-server UC_GAMER_HOST=gamer-server; fi
JAR=C:/Repos/pet/unionclef/deploy/run/mods-$L/unionclef-1.21.11-0.95.67.jar
docker stop $UC_GAMER_CLIENT >/dev/null; cp $A/$J.jar $JAR && cmp $A/$J.jar $JAR || exit 1
docker start $UC_GAMER_SERVER $UC_GAMER_CLIENT >/dev/null
bash $A/rate.sh $UC_GAMER_SERVER $UC_GAMER_CLIENT $A/$N.log > $A/$N.rate &
for i in $(seq 1 120); do docker exec $UC_GAMER_CLIENT bash -c '(exec 3<>/dev/tcp/127.0.0.1/25333)' 2>/dev/null && break; sleep 2; done; sleep 10
cd C:/Users/jayra/AppData/Local/Temp/wt-surv/deploy/runner; S=$(date -u +%H:%M:%S); R=artifacts/gamer_run1$UC_LANE.mp4; rm -f $R
$PY gamer_smoke.py $MIN --from $FROM --raw-resume --stop-on-death --checkpoint-every 1.5 --checkpoint-objectives --save-end dec24-$N $REC > $A/$N.log 2>&1 < /dev/null
[ -n "$REC" ] && cp $R $A/$N.mp4
docker exec $UC_GAMER_CLIENT sh -c 'cat /mc-data/logs/latest.log' </dev/null | awk -v s="[$S" 'substr($0,1,1)!="[" || substr($0,1,9)>=s' > $A/$N.client
grep -aE "DEATH|avg_fps|save changes|Traceback|INVALID|FAILED" $A/$N.log | cut -c1-300
docker stop $UC_GAMER_CLIENT $UC_GAMER_SERVER >/dev/null
