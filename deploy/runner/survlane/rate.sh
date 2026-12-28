#!/bin/bash
# rate.sh SERVER CLIENT LOG: double speed for travel and gathering, normal speed for fights (blazes, endermen, dragon, any hostile chain).
# A client at 20 fps gets two ticks per frame at 40, and its aim is per frame. $A/rate.force overrides with a number.
A=C:/Repos/pet/unionclef/deploy/runner/artifacts/survexp-20261222; last=
while sleep 3; do
 docker ps -q --filter name="$2\$" | grep -q . || break
 r=40; T=$(tail -c 9000 $3 2>/dev/null | grep -a "Main task" | tail -1 | cut -c1-900)
 [ -z "$T" ] && r=20
 echo "$T" | grep -qiE "blaze|Mob Defense|Killing|enderm|dragon|Healing|crystal|Shield|Striking|walls" && r=20
 [ -s $A/rate.force ] && r=$(cat $A/rate.force)
 docker exec $1 rcon-cli "tick rate $r" >/dev/null 2>&1 < /dev/null
 [ "$r" != "$last" ] && echo "$(date +%T) rate $r"; last=$r
done
