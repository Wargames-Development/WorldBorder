package com.wimbli.WorldBorder;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.lang.reflect.Method;
import org.bukkit.Location;
import org.bukkit.util.Vector;

/** Standalone check against the built plugin and CraftBukkit, with no running server. */
public final class AircraftSeamTest {
    public static void main(String[] args) throws Exception {
        Method velocity = BorderCheckTask.class.getDeclaredMethod("transformVelocity",
            Vector.class, BorderData.class, Location.class, BorderTransform.class);
        velocity.setAccessible(true);
        BorderData border = new BorderData(0, 0, 1000, 500, false, BorderTopology.GLOBE);
        for (int sign : new int[]{-1, 1}) {
            for (boolean pole : new boolean[]{false, true}) {
                double x = pole ? 350 : sign * 1012;
                double z = pole ? sign * 507 : 40;
                BorderTransform t = BorderMath.transformRectangle(x, z, -1000, 1000, -500, 500, 3, BorderTopology.GLOBE);
                Location source = new Location(null, x, 182, z, 170, 10);
                Location target = new Location(null, t.getX(), 182, t.getZ(),
                    BorderMath.transformYaw(source.getYaw(), t.crossedPole()), 10);
                Vector motion = (Vector) velocity.invoke(null, new Vector(sign * 12, 0.5, sign * 7), border, source, t);
                float delta = BorderMath.normalizeYaw(target.getYaw() - source.getYaw());
                byte[] payload = BorderClientSync.encodeVehicleTransform(42, target, motion, delta);
                DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload));
                int direction = pole ? -sign : sign;
                if (in.readByte() != 3 || in.readFloat() != (pole ? -10 : 170)
                        || in.readFloat() != (pole ? 180 : 0) || in.readInt() != 42
                        || in.readDouble() != (pole ? -350 : -sign * 988) || in.readDouble() != 182
                        || in.readDouble() != (pole ? sign * 493 : 40)
                        || in.readDouble() != direction * 12 || in.readDouble() != 0.5
                        || in.readDouble() != direction * 7 || in.available() != 0) {
                    throw new AssertionError("Unexpected aircraft transform at " + x + ", " + z);
                }
            }
        }
        System.out.println("All four aircraft seam packets passed");
    }
}
