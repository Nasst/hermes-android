#!/bin/sh
# Compila, corre las pruebas y muestra solo lo que importa. ./compilar.sh [tareas de Gradle]
cd "$(dirname "$0")" || exit 1
[ -d "C:/Program Files/Java/jdk-25.0.2" ] && export JAVA_HOME='C:\Program Files\Java\jdk-25.0.2'
./gradlew ${*:-:app:assembleDebug :app:testDebugUnitTest --continue} > build.log 2>&1; r=$?
grep -E "^e:|FAILED|went wrong|AssertionError|ComparisonFailure|BUILD" -A3 build.log | head -60; exit $r
