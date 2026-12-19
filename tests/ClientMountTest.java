package com.wimbli.worldborderclient;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

import com.google.common.collect.ImmutableSetMultimap;
import cpw.mods.fml.relauncher.FMLRelaunchLog;
import cpw.mods.fml.relauncher.Side;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.profiler.Profiler;
import net.minecraft.util.IntHashMap;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.EmptyChunk;

/** Forge 1.7.10 chunk unload, destroy, spawn, attach and deferred removal in a single batch. */
@SuppressWarnings({"rawtypes", "unchecked"})
public final class ClientMountTest
{
    static final class Part extends Entity
    {
        Part() { super(null); }
        public void onUpdate() { posX += motionX; }
        public void updateRidden() { posX = ridingEntity.posX; posZ = ridingEntity.posZ; }
        protected void entityInit() {}
        protected void readEntityFromNBT(NBTTagCompound nbt) {}
        protected void writeEntityToNBT(NBTTagCompound nbt) {}
    }

    static final class Client extends WorldClient
    {
        Client() { super(null, null, 0, null, null); }
        IntHashMap ids;
        Chunk source, target, blank;
        Set<Entity> known, reentry;

        public Entity getEntityByID(int id) { return (Entity)ids.lookup(id); }
        public ImmutableSetMultimap getPersistentChunks() { return ImmutableSetMultimap.of(); }
        protected boolean chunkExists(int x, int z) { return true; }

        public Chunk getChunkFromChunkCoords(int x, int z)
        {
            if (source != null && source.xPosition == x && source.zPosition == z) return source;
            if (target != null && target.xPosition == x && target.zPosition == z) return target;
            return blank;
        }

        void setup() throws Exception
        {
            isRemote = true;
            loadedEntityList = new ArrayList();
            unloadedEntityList = new ArrayList();
            weatherEffects = new ArrayList();
            loadedTileEntityList = new ArrayList();
            set(World.class, "addedTileEntityList", new ArrayList());
            set(World.class, "tileEntitiesToBeRemoved", new ArrayList());
            set(World.class, "worldAccesses", new ArrayList());
            set(World.class, "theProfiler", new Profiler());
            set(WorldClient.class, "entityList", known = new HashSet<>());
            set(WorldClient.class, "entitySpawnQueue", reentry = new HashSet<>());
            set(WorldClient.class, "entityHashSet", ids = new IntHashMap());
            source = new Chunk(this, 1250, 0);
            target = new Chunk(this, -1250, 0);
            blank = new EmptyChunk(this, 0, 0);
        }

        void set(Class<?> type, String name, Object value) throws Exception
        {
            Field f = type.getDeclaredField(name);
            f.setAccessible(true);
            f.set(this, value);
        }

        Part spawn(int id, double x)
        {
            Part e = new Part();
            e.worldObj = this;
            e.setPosition(x, 200, 3);
            addEntityToWorld(id, e);
            return e;
        }

        void step()
        {
            updateEntities();
            // WorldClient.tick's re-entry phase, without network or block processing.
            for (Entity entity : new ArrayList<>(reentry))
                if (!loadedEntityList.contains(entity)) spawnEntityInWorld(entity);
        }
    }

    static Client create() throws Exception
    {
        // Bypass client startup, OpenGL and the connection. Use real Forge entity and chunk methods.
        Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        Client world = (Client)((sun.misc.Unsafe)f.get(null)).allocateInstance(Client.class);
        world.setup();
        return world;
    }

    static void check(boolean value, String message)
    {
        if (!value) throw new AssertionError(message);
    }

    static void crossing(boolean replace, boolean seat, boolean delayed, boolean fix) throws Exception
    {
        Client world = create();
        Part rider = world.spawn(1912, 20002);
        Part plane = world.spawn(2213, 20002);
        Part mount = seat ? world.spawn(2215, 20002) : plane;
        Part unrelated = world.spawn(2999, 20002);
        rider.mountEntity(mount);
        plane.rotationYaw = 17;
        world.step();
        world.source.onChunkUnload();
        world.source = null;
        world.removeEntityFromWorld(unrelated.getEntityId());
        if (delayed) world.target = null;
        if (replace)
        {
            world.removeEntityFromWorld(2213);
            if (seat) world.removeEntityFromWorld(2215);
            plane = world.spawn(2213, -19998);
            plane.rotationYaw = -163;
            mount = seat ? world.spawn(2215, -19998) : plane;
            rider.mountEntity(mount);
        }
        Float previous = ClientVehicleSeamTransform.replacedPilotYaw(plane);
        check(replace ? previous != null && previous == 17 : previous == null, "wrong pre-turn heading");

        for (Part part : new Part[] {plane, mount, rider})
            part.setPosition(-19998, 200, 3);
        plane.motionX = mount.motionX = 0.125;
        plane.lastTickPosX = plane.posX - plane.motionX;
        int ticks = plane.ticksExisted, riderTicks = rider.ticksExisted;
        ClientMountRegistration guard = new ClientMountRegistration(rider, plane);
        if (fix) check(guard.tick(rider), "initial registration");
        check(plane.lastTickPosX == plane.posX - plane.motionX, "lost interpolation");
        for (int i = 1; i <= 45; ++i)
        {
            if (delayed && i == 4) world.target = new Chunk(world, -1250, 0);
            world.step();
            if (fix && i <= 40) check(guard.tick(rider) == (i < 40), "watch expiry");
        }
        check(world.getEntityByID(2213) == plane && rider.ridingEntity == mount, "mount lost");
        check(!world.loadedEntityList.contains(unrelated), "unrelated removal suppressed");
        if (!fix)
        {
            check(!world.loadedEntityList.contains(plane) && ticks == plane.ticksExisted &&
                riderTicks == rider.ticksExisted, "expected original frozen mount");
            return;
        }
        check(plane.ticksExisted == ticks + 45 && rider.ticksExisted == riderTicks + 45, "lost updates");
        check(world.loadedEntityList.size() == (seat ? 3 : 2), "duplicate or missing entity");
        for (Entity e : new Entity[] {plane, mount, rider})
        {
            check(world.known.stream().anyMatch(entry -> entry == e), "missing re-entry registration");
            check(world.target.entityLists[12].stream().filter(entry -> entry == e).count() == 1, "chunk membership");
        }
        guard = new ClientMountRegistration(rider, plane);
        rider.mountEntity(null);
        check(!guard.tick(rider) && rider.ridingEntity == null, "forced remount");
    }

    public static void main(String[] args) throws Exception
    {
        Field side = FMLRelaunchLog.class.getDeclaredField("side");
        side.setAccessible(true);
        side.set(null, Side.CLIENT);
        for (boolean seat : new boolean[] {false, true})
            for (boolean delayed : new boolean[] {false, true})
            {
                crossing(true, seat, delayed, false);
                crossing(true, seat, delayed, true);
                crossing(false, seat, delayed, true);
            }
        System.out.println("Reproduced 4 frozen mounts and verified 8 uninterrupted Forge client crossings");
    }
}
