package com.trialsreforged.block;

import com.trialsreforged.TRConfig;
import com.trialsreforged.chamber.ChamberData;
import com.trialsreforged.chamber.Chambers;
import com.trialsreforged.chamber.WingType;
import com.trialsreforged.registry.ModBlockEntities;
import com.trialsreforged.registry.ModSounds;
import com.trialsreforged.util.TRUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Runs a wing's wave sequence (3 waves by default, scaled for every player nearby). While it runs, the room's DOOR gates
 * close. Clearing the last wave drops ONE shared Trial Key, rolled from the untouched vanilla table
 * minecraft:spawners/trial_chamber/key (or the ominous key table once the chamber's Sovereign has fallen and the
 * starter carries a Trial Omen). Then the core cools down and can be run again for another key.
 */
public class WingCoreBlockEntity extends BlockEntity {
    private static final int ROOM_RADIUS = 10;
    private static final String MOB_TAG = "trialsreforged_wave";

    private WingType wing = WingType.NONE;
    private long cooldownUntil = 0;

    // Runtime only: a running sequence is not saved (a reload simply ends it and re-opens the doors).
    private boolean running = false;
    private boolean ominous = false;
    private int wave = 0;
    private int breather = 0;
    private int emptyTicks = 0;
    private final List<UUID> alive = new ArrayList<>();
    private boolean doorsChecked = false;

    public WingCoreBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WING_CORE, pos, state);
    }

    public WingType wing() {
        return wing;
    }

    void tryStart(ServerLevel level, ServerPlayer starter) {
        if (running) {
            starter.displayClientMessage(Component.literal("Wave " + (wave + 1) + "/" + TRConfig.get().wavesPerWing + " is already running").withStyle(ChatFormatting.GOLD), true);
            return;
        }
        long now = level.getGameTime();
        if (now < cooldownUntil) {
            long secs = (cooldownUntil - now) / 20;
            starter.displayClientMessage(Component.literal("The core is recharging: " + (secs / 60) + "m " + (secs % 60) + "s").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        ominous = starter.hasEffect(MobEffects.TRIAL_OMEN) && Chambers.ominousUnlocked(level, worldPosition);
        if (starter.hasEffect(MobEffects.TRIAL_OMEN) && !ominous)
            starter.displayClientMessage(Component.literal("The omen finds nothing to hold on to. This chamber's Sovereign still stands.").withStyle(ChatFormatting.DARK_AQUA), true);
        running = true;
        wave = 0;
        breather = 40;
        emptyTicks = 0;
        alive.clear();
        TrialGateBlock.setGates(level, worldPosition, ROOM_RADIUS, TrialGateBlock.Kind.DOOR, false);
        level.playSound(null, worldPosition, ModSounds.WAVE_START, SoundSource.BLOCKS, 1.6f, ominous ? 0.75f : 1.0f);
        TRUtil.tell(level, Vec3.atCenterOf(worldPosition), 24,
                Component.literal((ominous ? "Ominous " : "") + wing.displayName + ": the trial begins").withStyle(ominous ? ChatFormatting.DARK_AQUA : ChatFormatting.GOLD), true);
        setChanged();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, WingCoreBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;
        if (!be.doorsChecked) { // after a reload mid-wave the doors could be left shut
            be.doorsChecked = true;
            if (!be.running) TrialGateBlock.setGates(sl, pos, ROOM_RADIUS, TrialGateBlock.Kind.DOOR, true);
        }
        if (!be.running) {
            if (level.getGameTime() % 20 == 0) {
                boolean ready = level.getGameTime() >= be.cooldownUntil;
                sl.sendParticles(ready ? ParticleTypes.TRIAL_SPAWNER_DETECTED_PLAYER : ParticleTypes.SMOKE,
                        pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 3, 0.25, 0.2, 0.25, 0.01);
            }
            return;
        }
        be.tickRunning(sl);
    }

    private void tickRunning(ServerLevel level) {
        Vec3 center = Vec3.atCenterOf(worldPosition);
        List<ServerPlayer> players = TRUtil.playersNear(level, center, 22);
        if (players.isEmpty()) {
            if (++emptyTicks > 400) abort(level);
            return;
        }
        emptyTicks = 0;

        // keep the wave inside the room
        alive.removeIf(id -> {
            Entity e = level.getEntity(id);
            if (e == null || !e.isAlive()) return true;
            if (e.position().distanceToSqr(center) > 30 * 30) e.teleportTo(center.x, center.y + 1, center.z);
            return false;
        });

        if (breather > 0) {
            breather--;
            if (breather == 0) spawnWave(level, players.size());
            return;
        }
        if (alive.isEmpty()) {
            wave++;
            int total = TRConfig.get().wavesPerWing;
            if (wave >= total) {
                finish(level);
            } else {
                level.playSound(null, worldPosition, ModSounds.WAVE_CLEAR, SoundSource.BLOCKS, 1.2f, 1.0f);
                TRUtil.tell(level, center, 24, Component.literal("Wave " + wave + "/" + total + " cleared").withStyle(ChatFormatting.YELLOW), true);
                breather = 60;
            }
        } else if (level.getGameTime() % 20 == 0) {
            TRUtil.tell(level, center, 24, Component.literal("Wave " + (wave + 1) + "/" + TRConfig.get().wavesPerWing + "  -  " + alive.size() + " left")
                    .withStyle(ominous ? ChatFormatting.DARK_AQUA : ChatFormatting.GOLD), true);
        }
    }

    private void spawnWave(ServerLevel level, int players) {
        TRConfig cfg = TRConfig.get();
        int total = cfg.wavesPerWing;
        int count = 3 + 2 * wave + Math.max(0, players - 1) * cfg.extraMobsPerPlayer;
        if (ominous) count = (int) Math.ceil(count * 1.5);
        List<EntityType<?>> pool = wing.mobs;
        boolean champion = wave == total - 1;
        for (int i = 0; i < count; i++) {
            EntityType<?> type = pool.get(level.random.nextInt(pool.size()));
            BlockPos spot = TRUtil.findSpot(level, worldPosition, 8, level.random);
            Mob m = TRUtil.spawnMob(level, type, spot, MOB_TAG);
            if (m == null) continue;
            if (ominous) {
                m.addEffect(new MobEffectInstance(MobEffects.SPEED, 20 * 60 * 10, 0));
                m.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 20 * 60 * 10, 0));
            }
            if (champion && i == 0) makeChampion(m);
            alive.add(m.getUUID());
            level.sendParticles(ParticleTypes.TRIAL_SPAWNER_DETECTED_PLAYER, spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5, 15, 0.3, 0.6, 0.3, 0.02);
        }
        level.playSound(null, worldPosition, ModSounds.WAVE_START, SoundSource.HOSTILE, 1.2f, 1.2f + wave * 0.1f);
    }

    private void makeChampion(Mob m) {
        AttributeInstance hp = m.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) {
            hp.setBaseValue(hp.getBaseValue() * 2.5);
            m.setHealth(m.getMaxHealth());
        }
        m.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        m.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        m.setDropChance(EquipmentSlot.HEAD, 0f);
        m.setDropChance(EquipmentSlot.CHEST, 0f);
        m.setCustomName(Component.literal(wing.displayName.replace(" Wing", "") + " Champion").withStyle(ChatFormatting.GOLD));
        m.setGlowingTag(true);
    }

    private void finish(ServerLevel level) {
        running = false;
        Vec3 top = Vec3.atCenterOf(worldPosition).add(0, 0.9, 0);
        TRUtil.dropLoot(level, ominous ? "spawners/ominous/trial_chamber/key" : "spawners/trial_chamber/key", top);
        TrialGateBlock.setGates(level, worldPosition, ROOM_RADIUS, TrialGateBlock.Kind.DOOR, true);
        TrialGateBlock.setGates(level, worldPosition, ROOM_RADIUS, TrialGateBlock.Kind.LOCK, true); // the core room's own vault
        level.playSound(null, worldPosition, ModSounds.WING_CLEAR, SoundSource.BLOCKS, 1.6f, 1.0f);
        level.sendParticles(ParticleTypes.TRIAL_SPAWNER_DETECTED_PLAYER_OMINOUS, top.x, top.y, top.z, 40, 0.6, 0.6, 0.6, 0.05);
        cooldownUntil = level.getGameTime() + 20L * 60 * TRConfig.get().wingCooldownMinutes;

        OptionalLong id = Chambers.at(level, worldPosition);
        boolean firstClear = false;
        if (id.isPresent() && wing != WingType.NONE) {
            ChamberData data = ChamberData.get(level);
            ChamberData.Chamber c = data.chamber(id.getAsLong());
            firstClear = !c.wingCleared(wing);
            data.clearWing(id.getAsLong(), wing);
            if (firstClear && c.allWingsCleared())
                TRUtil.tell(level, top, 64, Component.literal("All four wings are clear. Far below, the arena seal grinds open.").withStyle(ChatFormatting.LIGHT_PURPLE), false);
        }
        TRUtil.tell(level, top, 24, Component.literal(wing.displayName + " cleared" + (ominous ? " (ominous)" : "") + "! The core yields a key.").withStyle(ChatFormatting.GREEN), true);
        if (wing != WingType.NONE) {
            TRUtil.grantNearby(level, top, 24, "wing_" + wing.getSerializedName(), "cleared");
            TRUtil.grantNearby(level, top, 24, "all_wings", wing.getSerializedName());
        }
        setChanged();
    }

    private void abort(ServerLevel level) {
        running = false;
        for (UUID id : alive) {
            Entity e = level.getEntity(id);
            if (e != null) e.discard();
        }
        alive.clear();
        TrialGateBlock.setGates(level, worldPosition, ROOM_RADIUS, TrialGateBlock.Kind.DOOR, true);
        setChanged();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        running = false;
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putString("Wing", wing.getSerializedName());
        out.putLong("CooldownUntil", cooldownUntil);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        wing = WingType.byName(in.getStringOr("Wing", "none"));
        cooldownUntil = in.getLongOr("CooldownUntil", 0L);
    }
}
