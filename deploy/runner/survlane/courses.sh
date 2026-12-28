# courses.sh JAR "SUITE/COURSE:REPEAT ..." : flat courses on tester1 with the shared mods folder
/c/Users/jayra/AppData/Local/Python/pythoncore-3.14-64/python.exe C:/Users/jayra/AppData/Local/Temp/wt-surv/deploy/runner/loadgate.py wait 180 || exit 3
A=C:/Repos/pet/unionclef/deploy/runner/artifacts/survexp-20261222; M=C:/Repos/pet/unionclef/deploy/run/mods/unionclef-1.21.11-0.95.67.jar
PY=/c/Users/jayra/AppData/Local/Python/pythoncore-3.14-64/python.exe; export PYTHONIOENCODING=utf-8 MSYS_NO_PATHCONV=1
docker stop uctest-mc-tester1 >/dev/null; cp $A/$1.jar $M; cmp $A/$1.jar $M || exit 1
docker start uctest-server uctest-mc-tester1 >/dev/null
for i in $(seq 1 120); do docker exec uctest-mc-tester1 bash -c '(exec 3<>/dev/tcp/127.0.0.1/25333)' 2>/dev/null && break; sleep 2; done; sleep 15
cd C:/Users/jayra/AppData/Local/Temp/wt-surv/deploy/runner; L=$A/$1_suite.log; : > $L
for set in $2; do s=${set#*/}; $PY run_suite.py ${set%%/*} --only ${s%:*} --repeat ${s#*:} >> $L 2>&1; done
docker exec uctest-mc-tester1 sh -c 'cat /mc-data/logs/latest.log' > $A/$1_suite.client
grep -aE "PASS|FAIL|ERROR|Traceback" $L | cut -c1-260
docker stop uctest-mc-tester1 uctest-server >/dev/null
