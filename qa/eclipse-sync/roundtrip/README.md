# Account recovery interoperability check

Run `SourceWire.kt` as a standalone JVM program in a fresh process. Its URL handler replaces HTTPS transport for the entire test process. It only accepts the pinned recovery path. Requests run through the app’s LiveAccountVault, the actual Worker module and an in-memory, synthetic identity provider. No live account or external connection is required. The code uses the current app settings model, serializes the record to JSON, reopens it with Conscrypt, edits the restored list and reopens that edit with the JDK provider.

Use JDK 21, Node 24, the project’s Kotlin compiler and the preview unit-test runtime classpath. Build the connected preview first. Set `APP_JAR` to its runtime app classes JAR and `TEST_CP` to the test classpath including the app, Supabase, Conscrypt and the Android dependencies. From the repository root run

```bash
kotlinc -jvm-target 11 -cp "$TEST_CP" -Xfriend-paths="$APP_JAR" \
  qa/eclipse-sync/roundtrip/SourceWire.kt -d /tmp/eclipse-wire
java -cp "/tmp/eclipse-wire:$TEST_CP" com.nuvio.tv.live.SourceWireKt \
  qa/eclipse-sync/roundtrip/worker-pipe.mjs
```

The test does not access the production database, test real device storage or verify the live Worker’s authenticated configuration. The separate SourceArchiveTest covers PostgREST request parameters and decoding with simulated storage. SourceSyncFlowTest covers the Android controller with simulated protected storage and cloud transport.
