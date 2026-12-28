#!/bin/bash
# next.sh JAR SAVE [MIN]: wait for lane b to end, build, collect, start. Detached helper.
A=C:/Repos/pet/unionclef/deploy/runner/artifacts/survexp-20261222
until [ -z "$(docker ps -q --filter name=uctest-gamer)" ]; do sleep 2; done
bash $A/build.sh > $A/$1.build.log 2>&1 || { echo "BUILD FAILED"; grep -aE "error:|FAILED" $A/$1.build.log | head; exit 1; }
bash $A/collect.sh $1 | tail -1
echo "START $(date)"
[ -n "$FAST" ] && exec bash $A/fast.sh $1 b ${3:-110} $2 ${4:-f1}
exec bash $A/play.sh $1 b ${3:-110} $2
