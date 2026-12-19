package com.wimbli.worldborderclient;

import java.lang.reflect.Field;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.relauncher.ReflectionHelper;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;


/** Keep a confirmed MCHELI crossing out of the departing chunk's deferred removal. */
final class ClientMountRegistration
{
    private static final int WATCH_TICKS = 40;
    private static Field unloads;
    private final Entity player, mount, aircraft;
    private final World world;
    private final int initialTicks;
    private int age;
    private boolean replacement;

    ClientMountRegistration(Entity player, Entity aircraft)
    {
        this.player = player;
        this.mount = player.ridingEntity;
        this.aircraft = aircraft;
        this.world = player.worldObj;
        this.initialTicks = aircraft.ticksExisted;
    }

    boolean tick(Entity current)
    {
        if (current != player || player.isDead || player.worldObj != world || !world.isRemote ||
            mount == null || player.ridingEntity != mount || mount.riddenByEntity != player)
            return false;

        // Never restore a mount destroyed or replaced by a server packet.
        if (!tracked(aircraft) || (mount != aircraft && !tracked(mount)))
        {
            FMLLog.warning("WorldBorder crossing lost tracking: aircraft=%d mount=%d age=%d",
                aircraft.getEntityId(), mount.getEntityId(), age);
            return false;
        }

        try
        {
            // The regular dead-entity pass also removes the old ID from the
            // client re-entry set. Keep the replacement eligible for future loads.
            if (replacement)
            {
                Set<Entity> known = ReflectionHelper.getPrivateValue(WorldClient.class, (WorldClient)world,
                    "entityList", "field_73032_d");
                known.add(aircraft);
                known.add(mount);
                replacement = false;
            }
            int cancelled = cancelOldUnloads();
            boolean restored = ensureLoaded(aircraft);
            if (mount != aircraft)
                restored |= ensureLoaded(mount);
            // A player is added to playerEntities on spawn. Never spawn them a second time.
            refreshChunk(player);
            if (age == 0 || age == WATCH_TICKS || cancelled > 0 || restored)
                FMLLog.info("WorldBorder crossing: aircraft=%d mount=%d age=%d updates=%d cancelledUnloads=%d replacement=%s restored=%s",
                    aircraft.getEntityId(), mount.getEntityId(), age, aircraft.ticksExisted - initialTicks, cancelled, replacement, restored);
            return ++age <= WATCH_TICKS;
        }
        catch (IllegalAccessException | RuntimeException ex)
        {
            FMLLog.warning("WorldBorder crossing registration failed for %d: %s", aircraft.getEntityId(), ex);
            return false;
        }
    }

    private boolean tracked(Entity entity)
    {
        return !entity.isDead && entity.worldObj == world && world.getEntityByID(entity.getEntityId()) == entity;
    }

    private int cancelOldUnloads() throws IllegalAccessException
    {
        // Chunk.onChunkUnload queues references before ClientTick.END. Moving the
        // entities does not cancel World.updateEntities' next removeAll call.
        if (unloads == null)
            unloads = ReflectionHelper.findField(World.class, "unloadedEntityList", "field_72997_g");
        List<?> queued = (List<?>)unloads.get(world);
        int removed = 0;
        for (Iterator<?> it = queued.iterator(); it.hasNext(); )
        {
            Entity entity = (Entity)it.next();
            if (entity != aircraft && entity != mount && entity != player)
            {
                // A destroy/spawn/attach batch can replace the aircraft before
                // this tick ends. Entity.equals compares IDs. removeAll would
                // delete BOTH copies and only report the dead one for re-entry.
                // Leave the old object to the normal dead-entity pass instead.
                if (!entity.isDead || (entity.getEntityId() != aircraft.getEntityId() &&
                    entity.getEntityId() != mount.getEntityId()))
                    continue;
                replacement = true;
            }
            it.remove();
            removed++;
        }
        return removed;
    }

    private boolean ensureLoaded(Entity entity)
    {
        // The unload can also finish before the seam message arrives. Re-enter
        // through WorldClient so its normal spawn queue is cleared as well.
        if (!world.loadedEntityList.contains(entity))
        {
            // A same-ID removal can leave the live copy in its destination chunk.
            // Avoid adding a second copy when re-entering the world.
            if (entity.addedToChunk)
            {
                List<?> section = world.getChunkFromChunkCoords(entity.chunkCoordX, entity.chunkCoordZ)
                    .entityLists[entity.chunkCoordY];
                section.removeIf(entry -> entry == entity);
            }
            return world.spawnEntityInWorld(entity);
        }
        refreshChunk(entity);
        return false;
    }

    private void refreshChunk(Entity entity)
    {
        int x = MathHelper.floor_double(entity.posX / 16.0D);
        int z = MathHelper.floor_double(entity.posZ / 16.0D);
        if (entity.addedToChunk && entity.chunkCoordX == x && entity.chunkCoordZ == z)
            return;

        // The destination may still be an EmptyChunk. Vanilla retries membership
        // when its real chunk arrives. Do not advance flight or reset interpolation.
        double lastX = entity.lastTickPosX, lastY = entity.lastTickPosY, lastZ = entity.lastTickPosZ;
        float yaw = entity.prevRotationYaw, pitch = entity.prevRotationPitch;
        try
        {
            world.updateEntityWithOptionalForce(entity, false);
        }
        finally
        {
            entity.lastTickPosX = lastX;
            entity.lastTickPosY = lastY;
            entity.lastTickPosZ = lastZ;
            entity.prevRotationYaw = yaw;
            entity.prevRotationPitch = pitch;
        }
    }
}
