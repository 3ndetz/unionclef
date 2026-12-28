# build.sh: copy the changed java files of the worktree into the build tree and start the builder.
/c/Users/jayra/AppData/Local/Python/pythoncore-3.14-64/python.exe C:/Users/jayra/AppData/Local/Temp/wt-surv/deploy/runner/loadgate.py wait 180 || exit 3
# Source and gradle home live in docker volumes: on the windows mount the build waited for the disk
# (0.4 of 8 cpus busy, 16 minutes). collect.sh takes the jar out afterwards.
A=C:/Repos/pet/unionclef/deploy/runner/artifacts/survexp-20261222
cd C:/Users/jayra/AppData/Local/Temp/wt-surv || exit 1
[ -z "$(docker ps -q --filter name=uc-build-surv)" ] || { echo "a build is running"; exit 1; }
for f in $(git status --short -uall | awk '{print $2}' | grep '\.java$'); do cp $f $A/source/$f || exit 1; done
docker rm uc-build-surv >/dev/null 2>&1
export MSYS_NO_PATHCONV=1
docker run -d --name uc-build-surv --cpus 4 -v "C:/Repos/pet/unionclef/deploy/runner/artifacts/survexp-20261222/source:/from:ro" -v uc-surv-src:/w -v uc-surv-jdk:/jdk21:ro -v uc-surv-gh:/gh -w /w -e JAVA_HOME=/jdk21 -e GRADLE_USER_HOME=/gh debian:bookworm-slim sh -c "rm -rf /w/src /w/tungsten/src && cp -r /from/src /w/src && cp -r /from/tungsten/src /w/tungsten/src && rm -rf /w/versions/*/bin && sh ./gradlew :1.21.11:build -x check --max-workers=4 --no-build-cache --no-daemon --configure-on-demand --offline -Dorg.gradle.java.home=/jdk21"
