# collect.sh NAME: wait for the build and put its jar at NAME.jar
A=C:/Repos/pet/unionclef/deploy/runner/artifacts/survexp-20261222
docker wait uc-build-surv >/dev/null
docker logs uc-build-surv 2>&1 | grep -aE "error:|BUILD"
docker logs uc-build-surv 2>&1 | grep -qa "BUILD SUCCESSFUL" || exit 1
docker cp uc-build-surv:/w/versions/1.21.11/build/libs/unionclef-1.21.11-0.95.67.jar "$(cygpath -w $A 2>/dev/null || echo $A)/$1.jar" && sha256sum $A/$1.jar
