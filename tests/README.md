# Adaptive border visibility regression check

Uses only Java 8, with no Minecraft runtime or extra test dependency:

```sh
mkdir -p build/visibility-test
javac -d build/visibility-test src/client/java/com/wimbli/worldborderclient/BorderVisibilityRange.java tests/BorderVisibilityRangeTest.java
java -cp build/visibility-test com.wimbli.worldborderclient.BorderVisibilityRangeTest
```

Checks walking/low-flight baseline, vehicle-speed examples, cap, custom server baselines, invalid speed samples, seam jumps, quick expansion, slow contraction, interpolation, and reset. Client integration should also be checked in-game while piloting and riding passenger seats, slowing/stopping, crossing seams, changing dimensions, and reconnecting. Confirm DH terrain still hides the distant wall.
