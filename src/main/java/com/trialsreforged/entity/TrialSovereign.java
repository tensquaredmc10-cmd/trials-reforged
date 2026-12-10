package com.trialsreforged.entity;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.trialsreforged.TRConfig;
import com.trialsreforged.chamber.ChamberData;
import com.trialsreforged.registry.ModBlocks;
import com.trialsreforged.registry.ModEntities;
import com.trialsreforged.registry.ModSounds;
import com.trialsreforged.util.TRUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animatable.manager.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The Trial Sovereign: a towering steampunk war mech with a piston hammer, a wind-charge cannon and a caged furnace core.
 *
 * <p><b>Armor.</b> Most of its body barely takes damage. Its two weak points open in windows:
 * <ul>
 *   <li>the <b>back vents</b> blow open for a moment after every heavy attack (hit it from behind), and</li>
 *   <li>the <b>furnace core</b> is exposed when it is stunned: after three heavy attacks it overheats, a wind charge into
 *       the cannon or the vortex jams it, and in phase 2 a lightning rod striking next to it shorts it out. The cage doors
 *       swing open and hits to the core from the front deal bonus damage.</li>
 * </ul>
 * <p><b>Phase 1 (100-65%)</b>: piston hammer slams with a shockwave you jump over, wind-cannon volleys, clockwork drones and breezes.<br>
 * <b>Phase 2 (65-30%)</b>: the armor plates blow off and it walks faster, part of the arena floor turns to molten grates,
 * a steam-vortex pull, and copper lightning rods that call down strikes (no fire).<br>
 * <b>Phase 3 (below 30%)</b>: overdrive. The core burns red, a charging rush, a leaping ground-smash combo, closing steam
 * walls shrink the arena, and every window gets shorter.</p>
 *
 * <p>Every attack has a wind-up pose, its own sound and particles. One hit never takes more than a set share of its health,
 * and the no-one-shot rule protects players in full diamond or netherite. Leave the arena and it resets.</p>
 */
public class TrialSovereign extends Monster implements GeoEntity {
    // ---- states (synced, they pick the GeckoLib animation) ----
    public static final int IDLE = 0, AWAKEN = 1, HAMMER_TELL = 2, HAMMER = 3, CANNON_TELL = 4, CANNON = 5, SUMMON = 6,
            VORTEX_TELL = 7, VORTEX = 8, RODS = 9, STUNNED = 10, PHASE_SHIFT = 11, OVERDRIVE = 12, SMASH_TELL = 13,
            SMASH_AIR = 14, SMASH = 15, DEATH = 16, VENT = 17, RUSH_TELL = 18, RUSH = 19;
    private static final String[] ANIM_NAMES = {"idle", "awaken", "hammer_tell", "hammer", "cannon_tell", "cannon", "summon",
            "vortex_tell", "vortex", "rods", "stunned", "phase_shift", "overdrive", "smash_tell", "smash_air", "smash", "death",
            "vent", "rush_tell", "rush"};
    private static final RawAnimation[] ANIMS = new RawAnimation[ANIM_NAMES.length];
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
    private static final RawAnimation STUN = RawAnimation.begin().thenPlay("stun_start").thenLoop("stunned");
    private static final RawAnimation MACHINERY = RawAnimation.begin().thenLoop("machinery");
    private static final RawAnimation MACHINERY_OVERDRIVE = RawAnimation.begin().thenLoop("machinery_overdrive");
    private static final RawAnimation MACHINERY_DEATH = RawAnimation.begin().thenPlayAndHold("machinery_death");

    static {
        for (int i = 0; i < ANIM_NAMES.length; i++) {
            boolean loop = i == IDLE || i == STUNNED || i == VORTEX || i == SMASH_AIR || i == CANNON || i == VENT || i == RUSH;
            ANIMS[i] = loop ? RawAnimation.begin().thenLoop(ANIM_NAMES[i]) : RawAnimation.begin().thenPlayAndHold(ANIM_NAMES[i]);
        }
    }

    /** Entity events: client-side screen shake (see ShakeHub). */
    public static final byte EVENT_STEP = 101, EVENT_SLAM = 102, EVENT_QUAKE = 103;

    private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(TrialSovereign.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(TrialSovereign.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> WALKING = SynchedEntityData.defineId(TrialSovereign.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> VENT_TICKS = SynchedEntityData.defineId(TrialSovereign.class, EntityDataSerializers.INT);

    public static final double BASE_HEALTH = 600;
    private static final double ARENA_RADIUS = 19;

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

    // ---- persistent ----
    private BlockPos home = BlockPos.ZERO;
    private long chamberId = Long.MIN_VALUE;
    private final List<FloorBlock> changedFloor = new ArrayList<>();

    // ---- runtime ----
    private int stateTicks = 0;
    private int attackCooldown = 60;
    private int summonCooldown = 0;
    private int heavySinceStun = 0;
    private int leashTicks = 0;
    private int shrinkTicks = 0;
    private int stepTicks = 0;
    private int playerCount = 1;
    private int stunLength = 100;
    private boolean comboPending = false;
    private Player target;
    private Vec3 smashTarget = Vec3.ZERO;
    private Vec3 rushDir = Vec3.ZERO;
    private final Set<UUID> rushHit = new HashSet<>();
    private final List<Shell> shells = new ArrayList<>();
    private final List<Shockwave> shockwaves = new ArrayList<>();
    private final List<BlockPos> rods = new ArrayList<>();
    private final List<UUID> summons = new ArrayList<>();
    private boolean defeatedHandled = false;

    record FloorBlock(BlockPos pos, BlockState state) {
        static final Codec<FloorBlock> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(FloorBlock::pos),
                BlockState.CODEC.fieldOf("state").forGetter(FloorBlock::state)
        ).apply(i, FloorBlock::new));
    }

    /** A slow, visible wind shell from the cannon. Dodgeable; bursts on contact with a player or a wall. */
    private static final class Shell {
        Vec3 pos, vel;
        int life = 80;
        Shell(Vec3 pos, Vec3 vel) { this.pos = pos; this.vel = vel; }
    }

    /** A ring that rolls outward along the floor after a slam. Jump over it. */
    private static final class Shockwave {
        final Vec3 center;
        final double speed, max, damage;
        double r = 1.0;
        final Set<UUID> hit = new HashSet<>();
        Shockwave(Vec3 center, double speed, double max, double damage) { this.center = center; this.speed = speed; this.max = max; this.damage = damage; }
    }

    public TrialSovereign(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.xpReward = 500;
        this.setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, BASE_HEALTH)
                .add(Attributes.ARMOR, 10.0)
                .add(Attributes.ARMOR_TOUGHNESS, 4.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.MOVEMENT_SPEED, 0.25)
                .add(Attributes.FOLLOW_RANGE, 48.0)
                .add(Attributes.STEP_HEIGHT, 1.5)
                .add(Attributes.ATTACK_DAMAGE, 14.0);
    }

    public void setHome(BlockPos home, long chamberId) {
        this.home = home.immutable();
        this.chamberId = chamberId;
        setState(AWAKEN);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(STATE, AWAKEN);
        builder.define(PHASE, 1);
        builder.define(WALKING, false);
        builder.define(VENT_TICKS, 0);
    }

    public int animState() { return entityData.get(STATE); }
    public int phase() { return entityData.get(PHASE); }
    public boolean isWalking() { return entityData.get(WALKING); }
    /** The furnace core is open to hits (for the HUD and the renderer). */
    public boolean coreExposed() { return animState() == STUNNED; }
    /** The back vents are open to hits. */
    public boolean ventsOpen() { return animState() == STUNNED || animState() == VENT || entityData.get(VENT_TICKS) > 0; }
    private void setState(int s) { entityData.set(STATE, s); stateTicks = 0; }

    // ================================================================== GeckoLib

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<TrialSovereign>("main", 4, test -> {
            if (isDeadOrDying()) return test.setAndContinue(ANIMS[DEATH]);
            int s = Mth.clamp(animState(), 0, ANIMS.length - 1);
            if (s == IDLE && isWalking()) return test.setAndContinue(WALK);
            if (s == STUNNED) return test.setAndContinue(STUN);
            return test.setAndContinue(ANIMS[s]);
        }));
        controllers.add(new AnimationController<TrialSovereign>("machinery", 6, test -> {
            if (isDeadOrDying()) return test.setAndContinue(MACHINERY_DEATH);
            return test.setAndContinue(phase() == 3 ? MACHINERY_OVERDRIVE : MACHINERY);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }

    // ================================================================== client: steam, sparks, smoke, and the screen shake

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) clientEffects();
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == EVENT_STEP) ShakeHub.request(getX(), getY(), getZ(), 0.35f, 14);
        else if (id == EVENT_SLAM) ShakeHub.request(getX(), getY(), getZ(), 1.0f, 22);
        else if (id == EVENT_QUAKE) ShakeHub.request(getX(), getY(), getZ(), 1.8f, 30);
        else super.handleEntityEvent(id);
    }

    private void clientEffects() {
        Level l = level();
        int p = phase();
        double yaw = Math.toRadians(yBodyRot);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);   // forward
        double rx = Math.cos(yaw), rz = Math.sin(yaw);    // right
        if (isDeadOrDying()) {
            if (random.nextInt(2) == 0)
                l.addParticle(random.nextBoolean() ? ParticleTypes.LAVA : ParticleTypes.ELECTRIC_SPARK, getX() + random.nextGaussian() * 0.8,
                        getY() + 2 + random.nextDouble() * 2, getZ() + random.nextGaussian() * 0.8, 0, 0.05, 0);
            l.addParticle(ParticleTypes.LARGE_SMOKE, getX() + random.nextGaussian() * 0.6, getY() + 3, getZ() + random.nextGaussian() * 0.6, 0, 0.08, 0);
            return;
        }
        // three smokestacks: soot and steam, heavier in overdrive
        double[][] stacks = {{0.5, 5.0}, {0.0, 5.4}, {-0.5, 5.0}};
        for (double[] s : stacks) {
            double sx = getX() - fx * 0.7 + rx * s[0], sz = getZ() - fz * 0.7 + rz * s[0];
            if (random.nextInt(p == 3 ? 1 : 2) == 0)
                l.addParticle(ParticleTypes.LARGE_SMOKE, sx, getY() + s[1], sz, -fx * 0.02, 0.1 + random.nextDouble() * 0.04, -fz * 0.02);
            if (random.nextInt(p == 3 ? 3 : 8) == 0)
                l.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, sx, getY() + s[1] + 0.2, sz, 0, 0.07, 0);
        }
        // the furnace breathes embers through its cage
        if (random.nextInt(p == 3 ? 1 : 3) == 0)
            l.addParticle(p == 3 ? ParticleTypes.FLAME : ParticleTypes.SMALL_FLAME, getX() + fx * 0.75 + random.nextGaussian() * 0.15,
                    getY() + 3.4 + random.nextGaussian() * 0.2, getZ() + fz * 0.75 + random.nextGaussian() * 0.15, fx * 0.02, 0.02, fz * 0.02);
        // sparks off the gears
        if (random.nextInt(p == 1 ? 12 : 5) == 0)
            l.addParticle(ParticleTypes.ELECTRIC_SPARK, getX() + rx * 1.4 * (random.nextBoolean() ? 1 : -1), getY() + 3.6, getZ() + rz * 1.4 * (random.nextBoolean() ? 1 : -1),
                    random.nextGaussian() * 0.1, 0.1, random.nextGaussian() * 0.1);
        // open vents pour steam out of its back
        if (ventsOpen())
            for (int k = 0; k < 3; k++)
                l.addParticle(ParticleTypes.CLOUD, getX() - fx * 0.85 + rx * random.nextGaussian() * 0.3, getY() + 3.2 + random.nextGaussian() * 0.2,
                        getZ() - fz * 0.85 + rz * random.nextGaussian() * 0.3, -fx * 0.25, 0.04, -fz * 0.25);
        // its single eye leaves a faint red trail
        if (tickCount % 2 == 0)
            l.addParticle(ParticleTypes.DUST_PLUME, getX() + fx * 0.95, getY() + 4.25, getZ() + fz * 0.95, 0, 0.0, 0);
        // steam hisses from the waist pistons now and then
        if (random.nextInt(p == 3 ? 50 : 110) == 0) {
            for (int side = -1; side <= 1; side += 2)
                for (int k = 0; k < 8; k++)
                    l.addParticle(ParticleTypes.CLOUD, getX() + rx * 0.6 * side, getY() + 2.6, getZ() + rz * 0.6 * side,
                            rx * side * 0.18 + random.nextGaussian() * 0.03, 0.02, rz * side * 0.18 + random.nextGaussian() * 0.03);
            l.playLocalSound(getX(), getY() + 2, getZ(), ModSounds.SOVEREIGN_STEAM, SoundSource.HOSTILE, 1.2f, 0.8f + random.nextFloat() * 0.3f, false);
        }
    }

    // ================================================================== server AI

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (home.equals(BlockPos.ZERO)) home = blockPosition();
        stateTicks++;
        if (entityData.get(VENT_TICKS) > 0) entityData.set(VENT_TICKS, entityData.get(VENT_TICKS) - 1);
        if (tickCount % 100 == 1) rescale(level);
        if (tickCount % 10 == 0) pickTarget(level);
        if (checkLeash(level)) return;
        tickShells(level);
        tickShockwaves(level);
        if (phase() == 3) tickSteamWalls(level);
        move(level);

        switch (animState()) {
            case AWAKEN -> {
                if (stateTicks == 50) roar(level);
                if (stateTicks >= 60) toIdle(40);
            }
            case IDLE -> tickIdle(level);
            case HAMMER_TELL -> {
                Vec3 at = hammerPoint();
                if (stateTicks % 3 == 0) ringAt(level, at, 2.6, ParticleTypes.FLAME, 18);
                if (stateTicks % 6 == 0) level.sendParticles(ParticleTypes.CLOUD, getX(), getY() + 3, getZ(), 4, 0.6, 0.3, 0.6, 0.04);
                if (stateTicks >= tell(comboPending ? 12 : 22)) { setState(HAMMER); doHammer(level); }
            }
            case HAMMER -> { if (stateTicks >= 16) afterHeavy(level); }
            case CANNON_TELL -> {
                Vec3 m = muzzle();
                if (stateTicks % 3 == 0) level.sendParticles(ParticleTypes.SMALL_GUST, m.x, m.y, m.z, 2, 0.2, 0.2, 0.2, 0.02);
                if (stateTicks >= tell(20)) setState(CANNON);
            }
            case CANNON -> {
                int shots = phase() == 1 ? 3 : phase() == 2 ? 4 : 5;
                if (stateTicks % 6 == 1 && stateTicks / 6 < shots) fireShell(level);
                if (stateTicks >= shots * 6 + 8) toIdle(cooldown());
            }
            case SUMMON -> {
                if (stateTicks == 10) level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_VENT, SoundSource.HOSTILE, 2f, 1.2f);
                if (stateTicks == 25) doSummon(level);
                if (stateTicks >= 40) toIdle(cooldown());
            }
            case VORTEX_TELL -> {
                if (stateTicks % 2 == 0) spiral(level, 8, stateTicks);
                if (stateTicks >= tell(34)) setState(VORTEX);
            }
            case VORTEX -> tickVortex(level);
            case RODS -> tickRods(level);
            case STUNNED -> {
                if (stateTicks % 5 == 0) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 3.5, getZ(), 10, 1, 1, 1, 0.2);
                if (stateTicks % 4 == 0) level.sendParticles(ParticleTypes.FLAME, getX() + forward().x * 0.9, getY() + 3.4, getZ() + forward().z * 0.9, 3, 0.25, 0.25, 0.25, 0.01);
                if (stateTicks >= stunLength) toIdle(30);
            }
            case VENT -> {
                if (stateTicks == 1) level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_VENT, SoundSource.HOSTILE, 2.5f, 1f);
                if (stateTicks >= ventLength()) toIdle(cooldown() / 2);
            }
            case PHASE_SHIFT -> {
                if (stateTicks == 12) {
                    level.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 3.5, getZ(), 6, 1.4, 0.8, 1.4, 0);
                    level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_CLANK, SoundSource.HOSTILE, 3f, 0.6f);
                }
                if (stateTicks == 25) moltenFloor(level);
                if (stateTicks >= 50) toIdle(40);
            }
            case OVERDRIVE -> {
                if (stateTicks == 8) roar(level);
                if (stateTicks % 3 == 0) level.sendParticles(ParticleTypes.FLAME, getX(), getY() + 3.4, getZ(), 6, 0.8, 0.8, 0.8, 0.05);
                if (stateTicks >= 40) toIdle(20);
            }
            case RUSH_TELL -> {
                if (target != null && stateTicks < tell(18) - 4) aimRush();
                if (stateTicks % 2 == 0) for (int k = 2; k < 16; k += 2)
                    level.sendParticles(ParticleTypes.FLAME, getX() + rushDir.x * k, getY() + 0.15, getZ() + rushDir.z * k, 1, 0.1, 0, 0.1, 0);
                level.sendParticles(ParticleTypes.CLOUD, getX() - rushDir.x, getY() + 3, getZ() - rushDir.z, 3, 0.3, 0.3, 0.3, 0.05);
                if (stateTicks >= tell(18)) { setState(RUSH); rushHit.clear(); level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_RUSH, SoundSource.HOSTILE, 3f, 1f); }
            }
            case RUSH -> tickRush(level);
            case SMASH_TELL -> {
                if (target != null && stateTicks < tell(18)) smashTarget = target.position();
                ringAt(level, smashTarget, 3.5, ParticleTypes.FLAME, 20);
                if (stateTicks >= tell(18)) { setState(SMASH_AIR); level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_SMASH_TELL, SoundSource.HOSTILE, 2f, 1.2f); }
            }
            case SMASH_AIR -> {
                ringAt(level, smashTarget, 3.5, ParticleTypes.FLAME, 20);
                Vec3 to = smashTarget.add(0, 6 - stateTicks * 0.4, 0);
                setPos(Mth.lerp(0.25, getX(), to.x), Math.max(home.getY(), Mth.lerp(0.3, getY(), to.y)), Mth.lerp(0.25, getZ(), to.z));
                setDeltaMovement(Vec3.ZERO);
                if (stateTicks >= 16) { setState(SMASH); doSmash(level); }
            }
            case SMASH -> {
                if (stateTicks >= 14) { // the combo: straight into a hammer slam
                    comboPending = true;
                    start(level, HAMMER_TELL, ModSounds.SOVEREIGN_SLAM_TELL);
                }
            }
            default -> {}
        }
    }

    private Vec3 forward() {
        double yaw = Math.toRadians(yBodyRot);
        return new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    private Vec3 right() {
        double yaw = Math.toRadians(yBodyRot);
        return new Vec3(Math.cos(yaw), 0, Math.sin(yaw));
    }

    /** Where the piston hammer lands: in front of it, a little to its right. */
    private Vec3 hammerPoint() {
        return position().add(forward().scale(3.0)).add(right().scale(-0.9));
    }

    private Vec3 muzzle() {
        return position().add(forward().scale(1.4)).add(right().scale(1.15)).add(0, 2.35, 0);
    }

    private int tell(int base) {
        return phase() == 3 ? Math.max(12, base * 3 / 4) : base; // tells get shorter in overdrive, never below 0.6 s
    }

    private int cooldown() {
        int base = switch (phase()) { case 1 -> 40; case 2 -> 32; default -> 22; };
        return base + random.nextInt(15);
    }

    private int ventLength() {
        return phase() == 3 ? 30 : 50;
    }

    private void toIdle(int cd) {
        setState(IDLE);
        attackCooldown = cd;
    }

    /** After a heavy attack: overheat into a stun every third one, otherwise the back vents blow open for a moment. */
    private void afterHeavy(ServerLevel level) {
        comboPending = false;
        if (++heavySinceStun >= 3) {
            stun(level, "The Sovereign overheats! Its furnace core is exposed.", phase() == 3 ? 60 : 100);
            return;
        }
        setState(VENT);
        entityData.set(VENT_TICKS, ventLength());
    }

    private void tickIdle(ServerLevel level) {
        if (tickCount % 90 == 0) level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_AMBIENT, SoundSource.HOSTILE, 1.5f, 1f);
        if (summonCooldown > 0) summonCooldown--;
        if (target == null) return;
        if (--attackCooldown > 0) return;
        double dist = distanceTo(target);
        int p = phase();
        double r = random.nextDouble();
        if (dist < 5.5 && r < 0.65) { start(level, HAMMER_TELL, ModSounds.SOVEREIGN_SLAM_TELL); return; }
        switch (p) {
            case 1 -> {
                if (r < 0.25 && summonCooldown <= 0 && aliveSummons(level) < maxSummons()) { start(level, SUMMON, ModSounds.SOVEREIGN_SUMMON); summonCooldown = 400; }
                else if (r < 0.7) start(level, CANNON_TELL, ModSounds.SOVEREIGN_VOLLEY_TELL);
                else if (dist < 9) start(level, HAMMER_TELL, ModSounds.SOVEREIGN_SLAM_TELL);
                else attackCooldown = 15; // walk in a little longer
            }
            case 2 -> {
                if (r < 0.3) start(level, VORTEX_TELL, ModSounds.SOVEREIGN_VORTEX_TELL);
                else if (r < 0.55) start(level, RODS, ModSounds.SOVEREIGN_RODS_TELL);
                else if (r < 0.7 && summonCooldown <= 0 && aliveSummons(level) < maxSummons()) { start(level, SUMMON, ModSounds.SOVEREIGN_SUMMON); summonCooldown = 500; }
                else if (r < 0.85) start(level, CANNON_TELL, ModSounds.SOVEREIGN_VOLLEY_TELL);
                else start(level, HAMMER_TELL, ModSounds.SOVEREIGN_SLAM_TELL);
            }
            default -> {
                if (r < 0.35 && dist > 6) start(level, RUSH_TELL, ModSounds.SOVEREIGN_RUSH_TELL);
                else if (r < 0.65) start(level, SMASH_TELL, ModSounds.SOVEREIGN_SMASH_TELL);
                else if (r < 0.85) start(level, CANNON_TELL, ModSounds.SOVEREIGN_VOLLEY_TELL);
                else start(level, VORTEX_TELL, ModSounds.SOVEREIGN_VORTEX_TELL);
            }
        }
    }

    private void start(ServerLevel level, int state, SoundEvent tell) {
        setState(state);
        level.playSound(null, blockPosition(), tell, SoundSource.HOSTILE, 2.5f, phase() == 3 ? 1.15f : 1f);
        if (state == SMASH_TELL && target != null) smashTarget = target.position();
        if (state == RUSH_TELL) aimRush();
    }

    private void roar(ServerLevel level) {
        level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_ROAR, SoundSource.HOSTILE, 4f, phase() == 3 ? 0.85f : 1f);
        level.broadcastEntityEvent(this, EVENT_SLAM);
        level.sendParticles(ParticleTypes.CLOUD, getX(), getY() + 4.5, getZ(), 30, 0.8, 0.6, 0.8, 0.12);
    }

    /** Walks (on its legs, with gravity) toward its target and faces it. The head turns faster than the body: the eye tracks you. */
    private void move(ServerLevel level) {
        int s = animState();
        Vec3 v = Vec3.ZERO;
        if (target != null && s != SMASH_AIR && s != RUSH && s != DEATH) {
            Vec3 to = target.position().subtract(position());
            Vec3 flat = new Vec3(to.x, 0, to.z);
            double d = flat.length();
            if (s == IDLE && d > 3.6) {
                double speed = switch (phase()) { case 1 -> 0.11; case 2 -> 0.15; default -> 0.19; };
                v = flat.normalize().scale(speed);
            }
            float want = (float) (Mth.atan2(to.z, to.x) * (180F / Math.PI)) - 90F;
            boolean locked = s == HAMMER || s == STUNNED || s == VENT || s == SMASH || s == PHASE_SHIFT || s == OVERDRIVE || s == AWAKEN;
            float turn = locked ? 0f : (s == HAMMER_TELL || s == CANNON_TELL ? 3f : 7f);
            float body = Mth.approachDegrees(yBodyRot, want, turn);
            setYRot(body);
            yBodyRot = body;
            yHeadRot = Mth.approachDegrees(yHeadRot, want, 20f);
            yHeadRot = body + Mth.clamp(Mth.wrapDegrees(yHeadRot - body), -50f, 50f);
            double dy = target.getEyeY() - getEyeY();
            setXRot(Mth.clamp((float) (-Mth.atan2(dy, d) * (180F / Math.PI)), -30f, 30f));
        }
        // stay inside the arena
        Vec3 c = Vec3.atBottomCenterOf(home);
        Vec3 off = new Vec3(getX() - c.x, 0, getZ() - c.z);
        if (off.length() > ARENA_RADIUS - 3) v = v.add(off.normalize().scale(-0.08));
        if (s != SMASH_AIR && s != RUSH) setDeltaMovement(v.x, getDeltaMovement().y, v.z);
        boolean walking = v.horizontalDistanceSqr() > 1e-4;
        entityData.set(WALKING, walking);
        if (walking && onGround()) {
            int every = phase() == 1 ? 16 : phase() == 2 ? 13 : 11;
            if (++stepTicks % (every / 2) == 0) footstep(level);
        }
    }

    private void footstep(ServerLevel level) {
        level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_STEP, SoundSource.HOSTILE, 2.2f, 0.8f + random.nextFloat() * 0.15f);
        level.broadcastEntityEvent(this, EVENT_STEP);
        level.sendParticles(ParticleTypes.POOF, getX(), getY() + 0.1, getZ(), 6, 1.0, 0.05, 1.0, 0.02);
    }

    // ================================================================== attacks

    private float dmg(double base) {
        return (float) (base * TRConfig.get().bossDamageMultiplier * (phase() == 3 ? 1.15 : 1.0));
    }

    private void hurtPlayer(ServerLevel level, Player p, double amount, double knock, Vec3 from) {
        DamageSource src = level.damageSources().mobAttack(this);
        p.hurtServer(level, src, dmg(amount));
        Vec3 away = p.position().subtract(from);
        away = new Vec3(away.x, 0, away.z);
        if (away.lengthSqr() < 1e-4) away = new Vec3(random.nextDouble() - 0.5, 0, random.nextDouble() - 0.5);
        away = away.normalize().scale(knock);
        p.setDeltaMovement(p.getDeltaMovement().add(away.x, 0.35 + knock * 0.2, away.z));
        p.hurtMarked = true;
    }

    private List<Player> playersWithin(Vec3 c, double r) {
        return level().getEntitiesOfClass(Player.class, new AABB(c, c).inflate(r, r, r),
                p -> p.isAlive() && !p.isSpectator() && !p.isCreative() && p.position().distanceToSqr(c) <= r * r);
    }

    private void doHammer(ServerLevel level) {
        Vec3 c = hammerPoint();
        level.playSound(null, BlockPos.containing(c), ModSounds.SOVEREIGN_SLAM, SoundSource.HOSTILE, 3.5f, 0.85f);
        level.broadcastEntityEvent(this, EVENT_SLAM);
        level.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y + 0.3, c.z, 3, 0.6, 0.1, 0.6, 0);
        level.sendParticles(ParticleTypes.CLOUD, c.x, c.y + 0.3, c.z, 20, 1.2, 0.1, 1.2, 0.08);
        for (Player p : playersWithin(c, 2.7)) hurtPlayer(level, p, 14, 1.2, c);
        shockwaves.add(new Shockwave(c, phase() == 1 ? 0.55 : 0.7, phase() == 1 ? 13 : 17, 8));
    }

    private void tickShockwaves(ServerLevel level) {
        shockwaves.removeIf(w -> {
            w.r += w.speed;
            int points = (int) Math.min(64, 8 + w.r * 4);
            for (int i = 0; i < points; i++) {
                double a = (Math.PI * 2 * i) / points;
                double x = w.center.x + Math.cos(a) * w.r, z = w.center.z + Math.sin(a) * w.r;
                level.sendParticles(i % 3 == 0 ? ParticleTypes.CLOUD : ParticleTypes.SMALL_FLAME, x, w.center.y + 0.15, z, 1, 0, 0.05, 0, 0.0);
            }
            for (Player p : playersWithin(w.center, w.r + 1.2)) {
                double d = Math.hypot(p.getX() - w.center.x, p.getZ() - w.center.z);
                boolean grounded = p.getY() - w.center.y < 0.6; // jump over it
                if (Math.abs(d - w.r) < 0.8 && grounded && w.hit.add(p.getUUID())) hurtPlayer(level, p, w.damage, 0.7, w.center);
            }
            return w.r >= w.max;
        });
    }

    private void fireShell(ServerLevel level) {
        if (target == null) return;
        Vec3 from = muzzle();
        Vec3 aim = target.position().add(0, 1, 0).add(target.getDeltaMovement().scale(6)).subtract(from).normalize();
        aim = aim.add((random.nextDouble() - 0.5) * 0.15, 0, (random.nextDouble() - 0.5) * 0.15).normalize();
        shells.add(new Shell(from, aim.scale(0.8)));
        level.playSound(null, BlockPos.containing(from), ModSounds.SOVEREIGN_GUST, SoundSource.HOSTILE, 2f, 0.9f + random.nextFloat() * 0.2f);
        level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, from.x, from.y, from.z, 1, 0, 0, 0, 0);
    }

    private void tickShells(ServerLevel level) {
        shells.removeIf(g -> {
            g.pos = g.pos.add(g.vel);
            level.sendParticles(ParticleTypes.SMALL_GUST, g.pos.x, g.pos.y, g.pos.z, 1, 0.05, 0.05, 0.05, 0);
            level.sendParticles(ParticleTypes.WHITE_SMOKE, g.pos.x, g.pos.y, g.pos.z, 2, 0.1, 0.1, 0.1, 0.01);
            BlockPos bp = BlockPos.containing(g.pos);
            boolean wall = !level.getBlockState(bp).getCollisionShape(level, bp).isEmpty();
            boolean hit = !playersWithin(g.pos, 1.3).isEmpty();
            if (wall || hit || --g.life <= 0) {
                level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, g.pos.x, g.pos.y, g.pos.z, 1, 0, 0, 0, 0);
                level.playSound(null, bp, ModSounds.SOVEREIGN_VORTEX_BURST, SoundSource.HOSTILE, 1.2f, 1.6f);
                for (Player p : playersWithin(g.pos, 2.6)) hurtPlayer(level, p, 6, 1.1, g.pos);
                return true;
            }
            return false;
        });
    }

    private int maxSummons() {
        return 2 + Math.min(4, playerCount);
    }

    private int aliveSummons(ServerLevel level) {
        summons.removeIf(id -> {
            Entity e = level.getEntity(id);
            return e == null || !e.isAlive();
        });
        return summons.size();
    }

    /** Clockwork drones launch from its back vents; in phase 1 a breeze answers the call too. */
    private void doSummon(ServerLevel level) {
        int free = maxSummons() - aliveSummons(level);
        int drones = Math.min(free, 2 + (playerCount > 2 ? 1 : 0));
        Vec3 back = position().subtract(forward().scale(1.0)).add(0, 4.0, 0);
        for (int i = 0; i < drones; i++) {
            ClockworkDrone d = ModEntities.CLOCKWORK_DRONE.create(level, EntitySpawnReason.MOB_SUMMONED);
            if (d == null) continue;
            d.snapTo(back.x + random.nextGaussian() * 0.6, back.y, back.z + random.nextGaussian() * 0.6, getYRot(), 0);
            d.setDeltaMovement(random.nextGaussian() * 0.2, 0.3, random.nextGaussian() * 0.2);
            d.addTag("trialsreforged_summon");
            level.addFreshEntity(d);
            summons.add(d.getUUID());
        }
        level.sendParticles(ParticleTypes.CLOUD, back.x, back.y, back.z, 20, 0.5, 0.3, 0.5, 0.1);
        if (phase() == 1 && aliveSummons(level) < maxSummons()) {
            BlockPos spot = TRUtil.findSpot(level, home, 10, random);
            Mob breeze = TRUtil.spawnMob(level, EntityType.BREEZE, spot.above(), "trialsreforged_summon");
            if (breeze != null) {
                summons.add(breeze.getUUID());
                level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, spot.getX() + 0.5, spot.getY() + 1, spot.getZ() + 0.5, 1, 0, 0, 0, 0);
            }
        }
    }

    private void spiral(ServerLevel level, double radius, int t) {
        for (int k = 0; k < 4; k++) {
            double a = t * 0.35 + k * Math.PI / 2;
            double r = radius - (t % 20) * 0.3;
            level.sendParticles(ParticleTypes.CLOUD, getX() + Math.cos(a) * r, getY() + 0.5 + (k % 2), getZ() + Math.sin(a) * r, 1,
                    0, 0, 0, 0.0);
        }
    }

    /** Steam vortex: every vent opens and inhales. You're dragged in, then blasted at the end. */
    private void tickVortex(ServerLevel level) {
        Vec3 c = position();
        int pull = 50;
        if (stateTicks < pull) {
            spiral(level, 6 + (pull - stateTicks) * 0.2, stateTicks);
            if (stateTicks % 2 == 0) spiral(level, 3 + (pull - stateTicks) * 0.1, stateTicks + 7);
            for (Player p : playersWithin(c, 16)) {
                Vec3 to = c.subtract(p.position());
                to = new Vec3(to.x, 0, to.z).normalize().scale(0.065);
                p.setDeltaMovement(p.getDeltaMovement().add(to));
                p.hurtMarked = true;
            }
        } else if (stateTicks == pull) {
            level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_VORTEX_BURST, SoundSource.HOSTILE, 3f, 0.8f);
            level.sendParticles(ParticleTypes.CLOUD, c.x, c.y + 1, c.z, 60, 2.5, 0.8, 2.5, 0.25);
            for (Player p : playersWithin(c, 4.5)) hurtPlayer(level, p, 10, 1.6, c);
        } else if (stateTicks >= pull + 12) {
            afterHeavy(level);
        }
    }

    /** Copper lightning rods rise next to everyone. Visual-only bolts: they hurt, but they never start fires. */
    private void tickRods(ServerLevel level) {
        if (stateTicks == 1) {
            rods.clear();
            for (Player p : playersWithin(Vec3.atBottomCenterOf(home), ARENA_RADIUS + 4)) placeRod(level, p.blockPosition());
            for (int i = rods.size(); i < 3; i++) placeRod(level, TRUtil.findSpot(level, home, 12, random));
        }
        if (stateTicks < 45) {
            if (stateTicks % 3 == 0)
                for (BlockPos r : rods) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, r.getX() + 0.5, r.getY() + 1.1, r.getZ() + 0.5, 4, 0.2, 0.4, 0.2, 0.1);
            return;
        }
        if (stateTicks == 45) {
            boolean shorted = false;
            for (BlockPos r : rods) {
                LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
                if (bolt != null) {
                    bolt.setVisualOnly(true);
                    bolt.snapTo(r.getX() + 0.5, r.getY() + 1, r.getZ() + 0.5, 0, 0);
                    level.addFreshEntity(bolt);
                }
                Vec3 rc = Vec3.atBottomCenterOf(r);
                level.playSound(null, r, ModSounds.SOVEREIGN_ZAP, SoundSource.HOSTILE, 2.5f, 1f);
                for (Player p : playersWithin(rc, 2.8)) hurtPlayer(level, p, 8, 0.6, rc);
                if (position().distanceTo(rc) < 4.0) shorted = true;
            }
            clearRods(level);
            if (shorted) { stun(level, "Lightning shorts out the Sovereign! Its furnace core is exposed.", phase() == 3 ? 60 : 100); return; }
        }
        if (stateTicks >= 60) toIdle(cooldown());
    }

    private void placeRod(ServerLevel level, BlockPos at) {
        BlockPos p = at;
        for (int i = 0; i < 3 && !level.getBlockState(p).isAir(); i++) p = p.above();
        if (!level.getBlockState(p).isAir() || level.getBlockState(p.below()).isAir()) return;
        level.setBlock(p, Blocks.LIGHTNING_ROD.defaultBlockState(), Block.UPDATE_ALL);
        rods.add(p.immutable());
    }

    private void clearRods(ServerLevel level) {
        for (BlockPos r : rods) if (level.getBlockState(r).is(Blocks.LIGHTNING_ROD)) level.setBlock(r, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        rods.clear();
    }

    private void aimRush() {
        if (target == null) { if (rushDir.lengthSqr() < 1e-4) rushDir = forward(); return; }
        Vec3 to = target.position().subtract(position());
        to = new Vec3(to.x, 0, to.z);
        rushDir = to.lengthSqr() < 1e-4 ? forward() : to.normalize();
    }

    /** Phase 3 charge: barrels forward in a straight line. Slam into a wall and it staggers (a short opening). */
    private void tickRush(ServerLevel level) {
        float yaw = (float) (Mth.atan2(rushDir.z, rushDir.x) * (180F / Math.PI)) - 90F;
        setYRot(yaw); yBodyRot = yaw; yHeadRot = yaw;
        setDeltaMovement(rushDir.x * 0.85, getDeltaMovement().y, rushDir.z * 0.85);
        if (stateTicks % 3 == 0) footstep(level);
        level.sendParticles(ParticleTypes.CLOUD, getX() - rushDir.x * 1.2, getY() + 3, getZ() - rushDir.z * 1.2, 4, 0.3, 0.3, 0.3, 0.05);
        for (Player p : playersWithin(position().add(0, 1, 0), 2.4))
            if (rushHit.add(p.getUUID())) hurtPlayer(level, p, 14, 2.0, position());
        Vec3 c = Vec3.atBottomCenterOf(home);
        boolean outOfArena = new Vec3(getX() - c.x, 0, getZ() - c.z).length() > ARENA_RADIUS - 2.5;
        if (horizontalCollision || outOfArena) {
            setDeltaMovement(0, getDeltaMovement().y, 0);
            level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_SLAM, SoundSource.HOSTILE, 3f, 0.7f);
            level.broadcastEntityEvent(this, EVENT_SLAM);
            level.sendParticles(ParticleTypes.EXPLOSION, getX() + rushDir.x * 1.5, getY() + 2, getZ() + rushDir.z * 1.5, 3, 0.5, 0.5, 0.5, 0);
            stun(level, "The Sovereign crashes into the wall! Its furnace core is exposed.", 50);
            return;
        }
        if (stateTicks >= 22) {
            setDeltaMovement(0, getDeltaMovement().y, 0);
            afterHeavy(level);
        }
    }

    private void doSmash(ServerLevel level) {
        Vec3 c = smashTarget;
        setPos(c.x, home.getY(), c.z);
        level.playSound(null, BlockPos.containing(c), ModSounds.SOVEREIGN_SMASH, SoundSource.HOSTILE, 3.5f, 0.8f);
        level.broadcastEntityEvent(this, EVENT_QUAKE);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y + 0.5, c.z, 1, 0, 0, 0, 0);
        ringAt(level, c, 6, ParticleTypes.CLOUD, 40);
        for (Player p : playersWithin(c, 6.5)) {
            double d = p.position().distanceTo(c);
            double amount = Mth.lerp(Mth.clamp(d / 6.5, 0, 1), 18, 6); // full damage only dead centre: get out of the ring
            hurtPlayer(level, p, amount, 1.4, c);
        }
        shockwaves.add(new Shockwave(c, 0.7, 15, 7));
    }

    private void stun(ServerLevel level, String msg, int ticks) {
        setState(STUNNED);
        stunLength = ticks;
        heavySinceStun = 0;
        comboPending = false;
        setDeltaMovement(0, getDeltaMovement().y, 0);
        level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_STUN, SoundSource.HOSTILE, 3f, 1f);
        level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_VENT, SoundSource.HOSTILE, 3f, 0.8f);
        TRUtil.tell(level, position(), 48, Component.literal(msg + " Strike now!").withStyle(ChatFormatting.AQUA), true);
    }

    // ================================================================== arena

    /** Phase 2: three alternating sectors of the floor turn into molten grates (they burn; they don't eat your gear). */
    private void moltenFloor(ServerLevel level) {
        int floorY = home.getY() - 1;
        int start = random.nextInt(6);
        boolean[] sector = new boolean[6];
        for (int i = 0; i < 3; i++) sector[(start + i * 2) % 6] = true;
        BlockState grate = ModBlocks.MOLTEN_GRATE.defaultBlockState();
        int changed = 0;
        for (int dx = -17; dx <= 17; dx++) for (int dz = -17; dz <= 17; dz++) {
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d < 5 || d > 16.5) continue;
            int sec = (int) Math.floor(((Math.atan2(dz, dx) + Math.PI) / (Math.PI * 2)) * 6) % 6;
            if (!sector[sec]) continue;
            BlockPos p = new BlockPos(home.getX() + dx, floorY, home.getZ() + dz);
            BlockState s = level.getBlockState(p);
            if (s.isAir() || !level.getBlockState(p.above()).isAir() || s.is(ModBlocks.SOVEREIGN_ALTAR)) continue;
            changedFloor.add(new FloorBlock(p.immutable(), s));
            level.setBlock(p, grate, Block.UPDATE_ALL);
            if (++changed % 6 == 0) level.sendParticles(ParticleTypes.LAVA, p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5, 1, 0.3, 0.1, 0.3, 0);
        }
        level.playSound(null, home, ModSounds.SOVEREIGN_COLLAPSE, SoundSource.HOSTILE, 4f, 0.8f);
        TRUtil.tell(level, position(), 48, Component.literal("The arena floor splits open into molten grates!").withStyle(ChatFormatting.RED), true);
    }

    private void restoreArena(ServerLevel level) {
        for (FloorBlock f : changedFloor)
            if (level.getBlockState(f.pos()).is(ModBlocks.MOLTEN_GRATE) || level.getBlockState(f.pos()).isAir())
                level.setBlock(f.pos(), f.state(), Block.UPDATE_ALL);
        changedFloor.clear();
        clearRods(level);
    }

    /** Phase 3: walls of scalding steam close in from the arena edge. Outside them you're shoved inward and burned. */
    private void tickSteamWalls(ServerLevel level) {
        shrinkTicks++;
        double r = Math.max(9, ARENA_RADIUS - shrinkTicks / 90.0);
        Vec3 c = Vec3.atBottomCenterOf(home);
        if (tickCount % 4 == 0) {
            int points = 56;
            for (int i = 0; i < points; i++) {
                double a = (Math.PI * 2 * i) / points + tickCount * 0.01;
                double x = c.x + Math.cos(a) * r, z = c.z + Math.sin(a) * r;
                level.sendParticles(ParticleTypes.CLOUD, x, c.y + 0.3 + random.nextDouble() * 3.5, z, 1, 0.1, 0.4, 0.1, 0.01);
            }
        }
        if (tickCount % 40 == 0) level.playSound(null, BlockPos.containing(c.add(r, 1, 0)), ModSounds.SOVEREIGN_STEAM, SoundSource.HOSTILE, 2f, 0.7f);
        for (Player p : playersWithin(c, ARENA_RADIUS + 8)) {
            Vec3 off = p.position().subtract(c);
            off = new Vec3(off.x, 0, off.z);
            if (off.length() > r) {
                p.setDeltaMovement(p.getDeltaMovement().add(off.normalize().scale(-0.14)));
                p.hurtMarked = true;
                if (tickCount % 20 == 0) p.hurtServer(level, level.damageSources().mobAttack(this), dmg(2.0));
            }
        }
    }

    private void ringAt(ServerLevel level, Vec3 c, double radius, ParticleOptions particle, int points) {
        for (int i = 0; i < points; i++) {
            double a = (Math.PI * 2 * i) / points;
            level.sendParticles(particle, c.x + Math.cos(a) * radius, c.y + 0.1, c.z + Math.sin(a) * radius, 1, 0, 0, 0, 0);
        }
    }

    // ================================================================== targeting, scaling, leash

    private void pickTarget(ServerLevel level) {
        Vec3 c = Vec3.atBottomCenterOf(home);
        List<Player> ps = playersWithin(c, ARENA_RADIUS + 12);
        target = null;
        double best = Double.MAX_VALUE;
        for (Player p : ps) {
            double d = p.distanceToSqr(this);
            if (d < best) { best = d; target = p; }
        }
        setTarget(target);
    }

    /** Health scales with the players in the arena (+50% each by default); current health keeps its percentage. */
    private void rescale(ServerLevel level) {
        playerCount = Math.max(1, playersWithin(Vec3.atBottomCenterOf(home), ARENA_RADIUS + 12).size());
        TRConfig cfg = TRConfig.get();
        double max = BASE_HEALTH * cfg.bossHealthMultiplier * (1 + cfg.bossHealthPerExtraPlayer * (playerCount - 1));
        AttributeInstance hp = getAttribute(Attributes.MAX_HEALTH);
        if (hp != null && Math.abs(hp.getBaseValue() - max) > 1) {
            float frac = getHealth() / getMaxHealth();
            hp.setBaseValue(max);
            setHealth((float) (max * frac));
        }
    }

    /** Everyone left: reset. The Sovereign powers down at full health, the floor cools, summons vanish. */
    private boolean checkLeash(ServerLevel level) {
        if (animState() == AWAKEN) return false;
        if (!playersWithin(Vec3.atBottomCenterOf(home), ARENA_RADIUS + 12).isEmpty()) {
            leashTicks = 0;
            return false;
        }
        if (++leashTicks < TRConfig.get().bossLeashTicks) return false;
        restoreArena(level);
        for (UUID id : summons) {
            Entity e = level.getEntity(id);
            if (e != null) e.discard();
        }
        level.sendParticles(ParticleTypes.CLOUD, getX(), getY() + 2, getZ(), 40, 1, 1.5, 1, 0.05);
        discard();
        return true;
    }

    // ================================================================== damage: armor and weak points

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurtServer(level, source, amount);
        if (source.is(DamageTypes.FALL) || source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.DROWN) || source.is(DamageTypes.LIGHTNING_BOLT)
                || source.is(DamageTypes.HOT_FLOOR) || source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_EXPLOSION) && source.getEntity() == null)
            return false;
        int s = animState();
        if (s == AWAKEN || s == PHASE_SHIFT || s == OVERDRIVE) return false;

        // a wind charge down the cannon or into the vortex intake jams it
        Entity direct = source.getDirectEntity();
        boolean windCharge = direct != null && TRUtil.entityPath(direct).contains("wind_charge");
        if (windCharge && (s == CANNON_TELL || s == VORTEX_TELL)) {
            stun(level, s == CANNON_TELL ? "The wind charge jams the cannon!" : "The wind charge chokes the steam intake!", phase() == 3 ? 60 : 100);
            return false;
        }

        // where did the hit land? front (the core), back (the vents) or armor
        Vec3 from = source.getSourcePosition();
        if (from == null && source.getEntity() != null) from = source.getEntity().position();
        double facing = 0;
        if (from != null) {
            Vec3 to = new Vec3(from.x - getX(), 0, from.z - getZ());
            if (to.lengthSqr() > 1e-4) facing = to.normalize().dot(forward());
        }
        boolean coreHit = coreExposed() && stateTicks > 6 && facing > 0.25;
        boolean ventHit = ventsOpen() && facing < -0.3;
        float mult;
        if (coreHit) mult = 1.5f;
        else if (ventHit) mult = 1.0f;
        else mult = phase() == 1 ? 0.15f : 0.25f; // armor (thinner once the plates are gone)

        float cap = (float) (getMaxHealth() * TRConfig.get().bossMaxDamagePerHit) * (coreHit ? 1.5f : 1f);
        float before = getHealth();
        boolean hurt = super.hurtServer(level, source, Math.min(amount * mult, cap));
        if (hurt) {
            if (coreHit || ventHit) {
                level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_HURT, SoundSource.HOSTILE, 1.6f, coreHit ? 0.8f : 1.1f);
                Vec3 at = coreHit ? position().add(forward().scale(0.9)).add(0, 3.4, 0) : position().subtract(forward().scale(0.9)).add(0, 3.2, 0);
                level.sendParticles(coreHit ? ParticleTypes.LAVA : ParticleTypes.CLOUD, at.x, at.y, at.z, 6, 0.3, 0.3, 0.3, 0.05);
            } else {
                if (tickCount % 3 == 0) level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_CLANK, SoundSource.HOSTILE, 1.5f, 0.9f + random.nextFloat() * 0.2f);
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 3, getZ(), 8, 0.8, 1, 0.8, 0.15);
                if (source.getEntity() instanceof ServerPlayer sp && tickCount % 30 == 0)
                    sp.displayClientMessage(Component.literal(coreExposed() ? "Hit the furnace core from the front!" :
                            "The armor turns the blow. Hit the back vents when they open, or the core when it's exposed.").withStyle(ChatFormatting.GRAY), true);
            }
            checkPhase(level, before);
        }
        return hurt;
    }

    private void checkPhase(ServerLevel level, float before) {
        float frac = getHealth() / getMaxHealth();
        if (phase() == 1 && frac <= 0.65f) {
            setHealth(getMaxHealth() * 0.65f);
            entityData.set(PHASE, 2);
            shells.clear();
            setState(PHASE_SHIFT);
            level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_PHASE, SoundSource.HOSTILE, 4f, 0.9f);
            level.broadcastEntityEvent(this, EVENT_SLAM);
            TRUtil.tell(level, position(), 48, Component.literal("The Sovereign's armor plates blow off!").withStyle(ChatFormatting.GOLD), true);
        } else if (phase() == 2 && frac <= 0.30f) {
            setHealth(getMaxHealth() * 0.30f);
            entityData.set(PHASE, 3);
            shells.clear();
            setState(OVERDRIVE);
            level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_ENRAGE, SoundSource.HOSTILE, 4f, 1f);
            TRUtil.tell(level, position(), 48, Component.literal("OVERDRIVE. The core burns red, and the steam walls close in.").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), true);
        }
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (!(level() instanceof ServerLevel level) || defeatedHandled) return;
        defeatedHandled = true;
        setState(DEATH);
        restoreArena(level);
        for (UUID id : summons) {
            Entity e = level.getEntity(id);
            if (e != null) e.kill(level);
        }
        shells.clear();
        shockwaves.clear();
        if (chamberId != Long.MIN_VALUE) ChamberData.get(level).defeatBoss(chamberId);
        Vec3 c = Vec3.atBottomCenterOf(home).add(0, 1, 0);
        // One shared Ominous Trial Key for the arena vault (whose Heavy Core and rewards come from the untouched vanilla table).
        ItemEntity key = new ItemEntity(level, c.x, c.y, c.z, new ItemStack(Items.OMINOUS_TRIAL_KEY));
        key.setGlowingTag(true);
        level.addFreshEntity(key);
        level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_DEATH, SoundSource.HOSTILE, 4f, 1f);
        TRUtil.grantNearby(level, c, 64, "sovereign_slain", "slain");
        TRUtil.tell(level, c, 96, Component.literal("The Trial Sovereign has fallen. The arena vault unseals, and the chamber's omen awakens.").withStyle(ChatFormatting.GOLD), false);
        if (source.getEntity() instanceof ServerPlayer killer) com.trialsreforged.compat.UntraceableHooks.onSovereignDefeated(level, killer);
    }

    /** The death takes four seconds: plates blow off, the core overloads (a flash and a blast, no block damage), it goes down. */
    @Override
    protected void tickDeath() {
        ++deathTime;
        if (level() instanceof ServerLevel level) {
            if (deathTime % 5 == 0)
                level.sendParticles(ParticleTypes.EXPLOSION, getX() + random.nextGaussian(), getY() + 1 + random.nextDouble() * 4, getZ() + random.nextGaussian(), 1, 0, 0, 0, 0);
            if (deathTime % 3 == 0)
                level.sendParticles(ParticleTypes.CLOUD, getX(), getY() + 3, getZ(), 6, 0.8, 0.8, 0.8, 0.08);
            if (deathTime == 10) level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_CLANK, SoundSource.HOSTILE, 3f, 0.6f);
            if (deathTime == 56) {
                Vec3 core = position().add(forward().scale(0.9)).add(0, 3.4, 0);
                level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, core.x, core.y, core.z, 1, 0, 0, 0, 0);
                level.sendParticles(ParticleTypes.LAVA, core.x, core.y, core.z, 30, 1, 1, 1, 0.2);
                level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_SMASH, SoundSource.HOSTILE, 4f, 0.6f);
                level.broadcastEntityEvent(this, EVENT_QUAKE);
            }
            if (deathTime == 68) level.broadcastEntityEvent(this, EVENT_SLAM);
        }
        if (deathTime >= 80 && !level().isClientSide() && !isRemoved()) {
            level().broadcastEntityEvent(this, (byte) 60);
            remove(Entity.RemovalReason.KILLED);
        }
    }

    // ================================================================== misc vanilla overrides

    @Override
    public boolean removeWhenFarAway(double dist) { return false; }

    @Override
    public boolean isPushable() { return false; }

    @Override
    public boolean canBeLeashed() { return false; }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) { return null; }

    @Override
    protected SoundEvent getDeathSound() { return null; }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putLong("Home", home.asLong());
        out.putLong("Chamber", chamberId);
        out.putInt("Phase", phase());
        out.putInt("ShrinkTicks", shrinkTicks);
        out.store("ChangedFloor", FloorBlock.CODEC.listOf(), List.copyOf(changedFloor));
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        home = BlockPos.of(in.getLongOr("Home", 0L));
        chamberId = in.getLongOr("Chamber", Long.MIN_VALUE);
        entityData.set(PHASE, Mth.clamp(in.getIntOr("Phase", 1), 1, 3));
        shrinkTicks = in.getIntOr("ShrinkTicks", 0);
        changedFloor.clear();
        in.read("ChangedFloor", FloorBlock.CODEC.listOf()).ifPresent(changedFloor::addAll);
        setState(IDLE);
    }

    /** Testing aid for /trialsreforged sovereign. */
    public void debug(ServerLevel level, String what) {
        switch (what) {
            case "phase2" -> { if (phase() == 1) { setHealth(getMaxHealth() * 0.65f); entityData.set(PHASE, 2); setState(PHASE_SHIFT); } }
            case "phase3" -> { if (phase() < 3) { setHealth(getMaxHealth() * 0.30f); entityData.set(PHASE, 3); setState(OVERDRIVE); } }
            case "stun" -> stun(level, "Debug stun.", 200);
            case "vent" -> { setState(VENT); entityData.set(VENT_TICKS, 200); }
            default -> {}
        }
    }

    /** Used by the HUD: a short label for what it's doing. */
    public String hudStatus() {
        if (coreExposed()) return "CORE EXPOSED";
        if (ventsOpen()) return "VENTS OPEN";
        return switch (phase()) { case 1 -> ""; case 2 -> "ARMOR BROKEN"; default -> "OVERDRIVE"; };
    }

}
