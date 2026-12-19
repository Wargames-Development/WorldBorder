# Adaptive border visibility regression check

Uses only Java 8, with no Minecraft runtime or extra test dependency:

```sh
mkdir -p build/visibility-test
javac -d build/visibility-test src/client/java/com/wimbli/worldborderclient/BorderVisibilityRange.java tests/BorderVisibilityRangeTest.java
java -cp build/visibility-test com.wimbli.worldborderclient.BorderVisibilityRangeTest
```

Checks walking/low-flight baseline, vehicle-speed examples, cap, custom server baselines, invalid speed samples, seam jumps, quick expansion, slow contraction, interpolation, and reset. Client integration should also be checked in-game while piloting and riding passenger seats, slowing/stopping, crossing seams, changing dimensions, and reconnecting. Confirm DH terrain still hides the distant wall.

# Mounted crossings

Build the plugin with Java 8 and `mvn package`. Set `BUKKIT_JAR` to the
CraftBukkit dependency from pom.xml and `FORGE_CP` to the Forge 1.7.10
development runtime classpath (MCP stable 12). The tests run outside the game.

```sh
mkdir -p build/seam-test
CP="target/classes:$FORGE_CP:$BUKKIT_JAR"
javac -proc:none -cp "$CP" -d build/seam-test tests/AircraftSeamTest.java tests/ForgeTrackerTest.java
java -cp "build/seam-test:$CP" com.wimbli.WorldBorder.AircraftSeamTest
java -cp "build/seam-test:$CP" com.wimbli.WorldBorder.ForgeTrackerTest
```

The tracker test starts with an existing watcher and runs Forge's real
EntityTrackerEntry update for each crossing. Without synchronisation it
must queue the mount for removal. With synchronisation it must send an
absolute position and keep the rider tracking the mount for 200 more
blocks, including when a seat is between scheduled updates.

For multiplayer validation, cross each edge in a tank, plane and helicopter
with a second player in a passenger seat. Keep moving for at least 200
blocks, steer, then dismount normally. Check both views for duplicate or
disappearing vehicles and the server log for "Incomplete MCHeli crossing".

## Client chunk unload and replacement

Build the client with Java 8 and `./gradlew --offline build`. Use the same
Forge development runtime classpath as above.

```sh
mkdir -p build/seam-test
CP="build/classes/java/main:$FORGE_CP"
javac -proc:none -cp "$CP" -d build/seam-test tests/ClientMountTest.java
java -cp "build/seam-test:$CP" com.wimbli.worldborderclient.ClientMountTest
```

The test uses Forge's chunk unload, client destroy/spawn, attachment and world
update methods with simple moving entities. It reproduces the same-ID removal
that leaves a rider attached to an aircraft absent from the tick list. It checks
both original and replacement mounts, direct and secondary seats, delayed chunks,
normal dismount, interpolation history and unrelated entity removal.

In multiplayer, check the client log for `WorldBorder crossing`. The follow-up
at `age=40` should show updates advancing. Check mounted input, stick steering
and chaff counters across each edge, including a polar turn during a bank.
