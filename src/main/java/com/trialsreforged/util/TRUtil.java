package com.trialsreforged.util;

import com.trialsreforged.TrialsReforged;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Small shared helpers: advancements, vanilla loot rolls, finding spawn spots, nearby players. */
public final class TRUtil {
    private TRUtil() {}

    public static void grant(ServerPlayer player, String advancement, String criterion) {
        AdvancementHolder holder = player.level().getServer().getAdvancements().get(TrialsReforged.id(advancement));
        if (holder != null) player.getAdvancements().award(holder, criterion);
    }

    public static void grantNearby(ServerLevel level, Vec3 center, double radius, String advancement, String criterion) {
        for (ServerPlayer p : playersNear(level, center, radius)) grant(p, advancement, criterion);
    }

    public static List<ServerPlayer> playersNear(ServerLevel level, Vec3 center, double radius) {
        double r2 = radius * radius;
        return level.getPlayers(p -> p.isAlive() && !p.isSpectator() && p.position().distanceToSqr(center) <= r2);
    }

    public static void tell(ServerLevel level, Vec3 center, double radius, Component msg, boolean actionBar) {
        for (ServerPlayer p : playersNear(level, center, radius)) p.displayClientMessage(msg, actionBar);
    }

    /** Rolls an untouched vanilla loot table at a position and returns the stacks. */
    public static List<ItemStack> roll(ServerLevel level, String vanillaTable, Vec3 origin) {
        ResourceKey<LootTable> key = ResourceKey.create(Registries.LOOT_TABLE, Identifier.withDefaultNamespace(vanillaTable));
        LootTable table = level.getServer().reloadableRegistries().getLootTable(key);
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, origin).create(LootContextParamSets.CHEST);
        return table.getRandomItems(params);
    }

    /** Rolls an untouched vanilla loot table and pops the items out at a position. */
    public static void dropLoot(ServerLevel level, String vanillaTable, Vec3 at) {
        for (ItemStack stack : roll(level, vanillaTable, at)) {
            ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, stack);
            item.setDeltaMovement(0, 0.25, 0);
            level.addFreshEntity(item);
        }
    }

    /** A random standing spot (solid floor, two air blocks) within a radius on roughly the same level. */
    public static BlockPos findSpot(ServerLevel level, BlockPos center, int radius, RandomSource random) {
        for (int tries = 0; tries < 40; tries++) {
            int x = center.getX() + random.nextInt(radius * 2 + 1) - radius;
            int z = center.getZ() + random.nextInt(radius * 2 + 1) - radius;
            for (int dy = 3; dy >= -3; dy--) {
                BlockPos p = new BlockPos(x, center.getY() + dy, z);
                if (level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)
                        && level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                        && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                        && level.getFluidState(p).isEmpty()) {
                    return p;
                }
            }
        }
        return center.above();
    }

    /** Spawns a vanilla mob the way a trial spawner would (never counted as a natural spawn by other mods). */
    public static Mob spawnMob(ServerLevel level, EntityType<?> type, BlockPos pos, String tag) {
        Entity e = type.spawn(level, pos, EntitySpawnReason.TRIAL_SPAWNER);
        if (e instanceof Mob mob) {
            mob.addTag(tag);
            mob.setPersistenceRequired();
            return mob;
        }
        if (e != null) e.discard();
        return null;
    }

    /** The registry path of an entity's type, e.g. "wind_charge". */
    public static String entityPath(Entity e) {
        return net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
    }

    public static AABB box(BlockPos center, double r) {
        return new AABB(center).inflate(r);
    }
}
