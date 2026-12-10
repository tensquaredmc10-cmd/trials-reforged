package com.trialsreforged.rules;

import com.trialsreforged.TRConfig;
import com.trialsreforged.chamber.ChamberData;
import com.trialsreforged.chamber.Chambers;
import com.trialsreforged.block.PuzzleControllerBlockEntity;
import com.trialsreforged.entity.TrialSovereign;
import com.trialsreforged.util.TRUtil;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The rule changes that sit on top of vanilla, done with Fabric events only (no mixins at all):
 * ominous vaults locked until the chamber's boss falls, Heavy Cores only from the arena vault, Trial Omens paused inside
 * locked chambers, bulb puzzles, and the two safety nets (no Sovereign one-shots, traps never kill).
 * Loot tables are never modified: Heavy Core re-rolls draw from the same untouched vanilla table.
 */
public final class ChamberRules {
    private ChamberRules() {}

    private static final Map<UUID, Long> TRAP_FALLS = new ConcurrentHashMap<>();
    private static final Map<UUID, Float> HEALTH_BEFORE_SOVEREIGN_HIT = new ConcurrentHashMap<>();
    private static MinecraftServer server;

    public static void init() {
        ServerTickEvents.START_SERVER_TICK.register(s -> server = s);
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp) || player.isSpectator()) return InteractionResult.PASS;
            BlockPos pos = hit.getBlockPos();
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof CopperBulbBlock && player.getItemInHand(hand).isEmpty())
                return PuzzleControllerBlockEntity.onBulbClicked(sl, pos, sp) ? InteractionResult.SUCCESS : InteractionResult.PASS;
            if (state.is(Blocks.VAULT) && state.getValue(BlockStateProperties.OMINOUS) && !Chambers.ominousUnlocked(sl, pos)) {
                sp.displayClientMessage(Component.literal("This ominous vault stays sealed until the chamber's Sovereign falls.").withStyle(ChatFormatting.DARK_AQUA), true);
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof ItemEntity item && item.getItem().is(Items.HEAVY_CORE) && item.getOwner() == null && item.tickCount < 2)
                restrictHeavyCore(level, item);
        });

        ServerTickEvents.END_SERVER_TICK.register(s -> {
            if (s.getTickCount() % 20 != 0) return;
            for (ServerLevel level : s.getAllLevels()) for (ServerPlayer p : level.players()) omenGuard(level, p);
            long now = s.getTickCount();
            TRAP_FALLS.values().removeIf(t -> now - t > 200);
        });

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayer p && source.getEntity() instanceof TrialSovereign)
                HEALTH_BEFORE_SOVEREIGN_HIT.put(p.getUUID(), p.getHealth());
            return true;
        });

        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (!(entity instanceof ServerPlayer p)) return true;
            TRConfig.Rules r = TRConfig.get().rules;
            if (r.noOneShots && source.getEntity() instanceof TrialSovereign) {
                Float before = HEALTH_BEFORE_SOVEREIGN_HIT.remove(p.getUUID());
                if (before != null && before >= p.getMaxHealth() * 0.9f && (r.noOneShotsForAnyArmor || wearsDiamondOrBetter(p))) {
                    p.setHealth(1.0f);
                    p.displayClientMessage(Component.literal("Your armor holds... barely.").withStyle(ChatFormatting.RED), true);
                    return false;
                }
            }
            if (r.trapsNeverKill && source.is(DamageTypes.FALL) && server != null) {
                Long t = TRAP_FALLS.get(p.getUUID());
                if (t != null && server.getTickCount() - t < 200) {
                    p.setHealth(1.0f);
                    return false;
                }
            }
            return true;
        });
    }

    /** Called by collapsing floors and rusting floors for every player standing on them when they give way. */
    public static void markTrapFall(Player p) {
        if (server != null) TRAP_FALLS.put(p.getUUID(), (long) server.getTickCount());
    }

    private static boolean wearsDiamondOrBetter(Player p) {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack s = p.getItemBySlot(slot);
            String path = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
            if (s.isEmpty() || !(path.startsWith("diamond_") || path.startsWith("netherite_"))) return false;
        }
        return true;
    }

    /** Heavy Cores only come out of the arena's vault. Anywhere else, re-roll from the same untouched vanilla table. */
    private static void restrictHeavyCore(ServerLevel level, ItemEntity item) {
        if (!TRConfig.get().rules.heavyCoreOnlyFromArena) return;
        BlockPos at = item.blockPosition();
        BlockPos vault = null;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-2, -2, -2), at.offset(2, 2, 2))) {
            if (level.getBlockState(p).is(Blocks.VAULT)) {
                vault = p.immutable();
                break;
            }
        }
        if (vault == null) return;
        OptionalLong id = Chambers.at(level, vault);
        if (id.isEmpty()) return;
        Optional<BlockPos> altar = ChamberData.get(level).chamber(id.getAsLong()).altar;
        if (altar.isPresent() && altar.get().distSqr(vault) <= 26 * 26) return; // the arena vault: Heavy Core allowed

        Vec3 origin = Vec3.atCenterOf(vault);
        for (int i = 0; i < 12; i++) {
            List<ItemStack> roll = TRUtil.roll(level, "chests/trial_chambers/reward_ominous_unique", origin);
            for (ItemStack s : roll) {
                if (!s.isEmpty() && !s.is(Items.HEAVY_CORE)) {
                    item.setItem(s);
                    return;
                }
            }
        }
        for (ItemStack s : TRUtil.roll(level, "chests/trial_chambers/reward_ominous_rare", origin)) {
            if (!s.isEmpty() && !s.is(Items.HEAVY_CORE)) {
                item.setItem(s);
                return;
            }
        }
    }

    /** The vanilla "Minecraft: Trial(s) Edition" advancement looks for vanilla chambers, so grant it in ours too. */
    private static void grantVanillaTrialsAdvancement(ServerPlayer p) {
        net.minecraft.advancements.AdvancementHolder h = p.level().getServer().getAdvancements()
                .get(net.minecraft.resources.Identifier.withDefaultNamespace("adventure/minecraft_trials_edition"));
        if (h == null || p.getAdvancements().getOrStartProgress(h).isDone()) return;
        for (String criterion : h.value().criteria().keySet()) p.getAdvancements().award(h, criterion);
    }

    /** Inside a chamber whose Sovereign still stands, a Trial Omen is paused (not lost) and returned when you leave. */
    private static void omenGuard(ServerLevel level, ServerPlayer p) {
        if (!TRConfig.get().rules.ominousNeedsBoss) return;
        String uuid = p.getStringUUID();
        ChamberData data = ChamberData.get(level);
        OptionalLong id = Chambers.at(level, p.blockPosition());
        if (id.isPresent()) grantVanillaTrialsAdvancement(p);
        boolean locked = id.isPresent() && !data.chamber(id.getAsLong()).bossDefeated;
        MobEffectInstance omen = p.getEffect(MobEffects.TRIAL_OMEN);
        if (locked && omen != null) {
            data.pauseOmen(uuid, new ChamberData.PausedOmen(omen.getDuration(), omen.getAmplifier()));
            p.removeEffect(MobEffects.TRIAL_OMEN);
            p.displayClientMessage(Component.literal("Your Trial Omen falls quiet. This chamber's Sovereign still stands.").withStyle(ChatFormatting.DARK_AQUA), true);
        } else if (!locked) {
            data.pausedOmen(uuid).ifPresent(o -> {
                p.addEffect(new MobEffectInstance(MobEffects.TRIAL_OMEN, o.duration(), o.amplifier()));
                data.clearPausedOmen(uuid);
            });
        }
    }
}
