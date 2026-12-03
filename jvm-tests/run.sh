#!/bin/sh
# Runs pure-logic tests on a plain JVM. Needs kotlinc on PATH.
set -e
D=app/src/main/java/com/moneytracker
kotlinc jvm-tests/stub/Room.kt $D/Logic.kt $D/Entities.kt $D/Calc.kt jvm-tests/*.kt -include-runtime -d /tmp/mt-tests.jar
java -jar /tmp/mt-tests.jar
