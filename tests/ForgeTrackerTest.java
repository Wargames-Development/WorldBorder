package com.wimbli.WorldBorder;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityTrackerEntry;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S18PacketEntityTeleport;
import net.minecraft.util.IntHashMap;

/** Uses the actual 1.7.10 tracker, without booting the server or opening a network connection. */
public final class ForgeTrackerTest {
    public final IntHashMap trackedEntityHashTable = new IntHashMap();
    public ForgeTrackerTest getEntityTracker() { return this; }

    private static final class Vehicle extends Entity {
        Vehicle() { super(null); }
        protected void entityInit() {}
        protected void readEntityFromNBT(NBTTagCompound tag) {}
        protected void writeEntityToNBT(NBTTagCompound tag) {}
    }

    private static final class Entry extends EntityTrackerEntry {
        int teleports;
        Entry(Entity vehicle, int interval) {
            super(vehicle, 144, interval, false);
            updateCounter = 3; // Between the normal 10-tick seat updates.
        }

        @Override
        public void func_151259_a(Packet packet) {
            if (packet instanceof S18PacketEntityTeleport && !trackingPlayers.isEmpty()) teleports++;
        }
    }

    private static EntityPlayerMP rider(List<Integer> removed) throws Exception {
        // The real player constructor needs a running server. Only the position,
        // mount and pending removal list are used by this tracker path.
        Field allocator = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        allocator.setAccessible(true);
        EntityPlayerMP player = (EntityPlayerMP) ((sun.misc.Unsafe) allocator.get(null))
                .allocateInstance(EntityPlayerMP.class);
        VehicleTrackerSync.field(EntityPlayerMP.class, "destroyedItemsNetCache").set(player, removed);
        return player;
    }

    @SuppressWarnings("unchecked")
    private void cross(boolean sync, int interval, int sign, boolean pole) throws Exception {
        Vehicle vehicle = new Vehicle();
        vehicle.posX = sign * 20000.5;
        vehicle.posZ = pole ? sign * 10005 : 27;
        List<Integer> removed = new ArrayList<Integer>();
        EntityPlayerMP player = rider(removed);
        player.ridingEntity = vehicle;
        vehicle.riddenByEntity = player;
        Entry entry = new Entry(vehicle, interval);
        entry.trackingPlayers.add(player);
        trackedEntityHashTable.addKey(vehicle.getEntityId(), entry);

        player.posX = vehicle.posX = -vehicle.posX;
        player.posZ = vehicle.posZ = pole ? sign * 9995 : 27;
        if (sync) VehicleTrackerSync.afterMove(this, vehicle);
        entry.updatePlayerList(Collections.singletonList(player));
        if (entry.trackingPlayers.contains(player) != sync || entry.teleports != (sync ? 1 : 0)
                || removed.contains(vehicle.getEntityId()) == sync) {
            throw new AssertionError("sync=" + sync + " interval=" + interval + " sign=" + sign + " pole=" + pole);
        }
        if (!sync) return;

        // Continue past the original tracking radius without losing the rider.
        for (int tick = 0; tick < 100; tick++) {
            player.posX = vehicle.posX += sign * 2.0;
            entry.updatePlayerList(Collections.singletonList(player));
            if (!removed.isEmpty() || !entry.trackingPlayers.contains(player))
                throw new AssertionError("Lost the rider on tick " + tick);
        }
    }

    public static void main(String[] args) throws Exception {
        for (int interval : new int[]{1, 10})
            for (int sign : new int[]{-1, 1})
                for (boolean pole : new boolean[]{false, true})
                    for (boolean sync : new boolean[]{false, true})
                        new ForgeTrackerTest().cross(sync, interval, sign, pole);
        System.out.println("Reproduced 8 tracker removals and verified 8 crossings with tracking preserved");
    }
}
