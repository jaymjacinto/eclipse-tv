#!/usr/bin/env bash
# Offline tests. Run from any directory with Gradle 8.13 and JDK 17 installed.
set -euo pipefail
cd "$(dirname "$0")/../.."
lib="${GRADLE_HOME:?Set GRADLE_HOME to a Gradle 8.13 distribution}/lib"
java="${JAVA_HOME:?Set JAVA_HOME to a JDK}/bin/java"
testdir=qa/eclipse-sync
src=app/src/main/java/com/nuvio/tv
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
# Compile the actual controller against a deterministic in-memory PostgREST,
# profile/session and preferences adapter. Android UI is tested separately.
{
  echo 'package com.nuvio.tv'
  echo 'import kotlinx.coroutines.*'
  echo 'import kotlinx.serialization.json.*'
  sed -n '/^private const val PLATFORM/,/^internal val LocalEclipseCloud/{ /^internal val LocalEclipseCloud/!p; }' "$src/EclipseCloud.kt" |
    sed 's/class EclipseCloud @Inject constructor/internal class EclipseCloud constructor/;s/Dispatchers.Main.immediate/Dispatchers.Default/'
} > "$tmp/Controller.kt"
cp="$lib/kotlin-stdlib-2.0.21.jar:$lib/kotlinx-serialization-core-jvm-1.6.2.jar:$lib/kotlinx-serialization-json-jvm-1.6.2.jar:$lib/kotlinx-coroutines-core-jvm-1.6.4.jar"
"$java" -Xmx300m -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-reflect -no-stdlib -cp "$cp" \
  "$tmp/Controller.kt" "$testdir"/*.kt "$src/EclipseSyncRules.kt" EclipseSyncChecks.kt -d "$tmp/tests.jar"
"$java" -cp "$tmp/tests.jar:$cp" com.nuvio.tv.MockKt
"$java" -cp "$tmp/tests.jar:$cp" com.nuvio.tv.EclipseSyncChecksKt
