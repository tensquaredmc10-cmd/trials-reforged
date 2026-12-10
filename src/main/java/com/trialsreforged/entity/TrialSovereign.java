package com.trialsreforged.entity;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.trialsreforged.TRConfig;
import com.trialsreforged.chamber.ChamberData;
import com.trialsreforged.registry.ModSounds;
import com.trialsreforged.util.TRUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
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
import java.util.List;
import java.util.UUID;

/**
 * The Trial Sovereign: a heavily armored copper construct riding a wind vortex.
 *
 * <p>Phase 1 (100-60%): slams, wind-gust volleys, summoned breezes.<br>
 * Phase 2 (60-25%): the floor partly collapses into a shallow pit, vortex pulls and copper lightning rods. Its armor
 * shrugs off hits: it only takes damage while stunned. Stun it by (a) hitting it with a wind charge while it winds up
 * a vortex, (b) luring it next to a lightning rod as the rod strikes, or (c) waiting for it to overheat after three
 * big attacks.<br>
 * Phase 3 (below 25%): enrage, faster attacks, a mace-style leaping ground smash, and a wind wall that shrinks the arena.</p>
 *
 * <p>Every big attack has a wind-up pose, its own sound and particles. One hit can never take more than a set fraction
 * of its health. Leave the arena and it resets to full health. Beat it once and that chamber's ominous mode unlocks.</p>
 */
public class TrialSovereign extends Monster implements GeoEntity {
    // ---- animation states (synced, read by the GeckoLib controller) ----
    public static final int IDLE = 0, AWAKEN = 1, SLAM_TELL = 2, SLAM = 3, VOLLEY_TELL = 4, VOLLEY = 5, SUMMON = 6,
            VORTEX_TELL = 7, VORTEX = 8, RODS = 9, STUNNED = 10, PHASE_SHIFT = 11, ENRAGE = 12, SMASH_TELL = 13,
            SMASH_AIR = 14, SMASH = 15, DEATH = 16;
    private static final String[] ANIM_NAMES = {"idle", "awaken", "slam_tell", "slam", "volley_tell", "volley", "summon",
            "vortex_tell", "vortex", "rods", "stunned", "phase_shift", "enrage", "smash_tell", "smash_air", "smash", "death"};
    private static final RawAnimation[] ANIMS = new RawAnimation[ANIM_NAMES.length];
    static {
        for (int i = 0; i < ANIM_NAMES.length; i++) {
            boolean loop = i == IDLE || i == STUNNED || i == VORTEX || i == SMASH_AIR;
            ANIMS[i] = loop ? RawAnimation.begin().thenLoop(ANIM_NAMES[i]) : RawAnimation.begin().thenPlayAndHold(ANIM_NAMES[i]);
        }
    }

    private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(TrialSovereign.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(TrialSovereign.class, EntityDataSerializers.INT);

    public static final double BASE_HEALTH = 1200;
    private static final double ARENA_RADIUS = 19;

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private final ServerBossEvent bossEvent = new ServerBossEvent(Component.literal("The Trial Sovereign").withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD),
            BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_10);

    // ---- persistent ----
    private BlockPos home = BlockPos.ZERO;
    private long chamberId = Long.MIN_VALUE;
    private final List<FloorBlock> removedFloor = new ArrayList<>();

    // ---- runtime ----
    private int stateTicks = 0;
    private int attackCooldown = 60;
    private int summonCooldown = 0;
    private int bigAttacksSinceStun = 0;
    private int leashTicks = 0;
    private int shrinkTicks = 0;
    private int playerCount = 1;
    private Player target;
    private Vec3 smashTarget = Vec3.ZERO;
    private final List<Gust> gusts = new ArrayList<>();
    private final List<BlockPos> rods = new ArrayList<>();
    private final List<UUID> summons = new ArrayList<>();
    private boolean defeatedHandled = false;

    record FloorBlock(BlockPos pos, BlockState state) {
        static final Codec<FloorBlock> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(FloorBlock::pos),
                BlockState.CODEC.fieldOf("state").forGetter(FloorBlock::state)
        ).apply(i, FloorBlock::new));
    }

    /** A slow, visible ball of wind. Dodgeable; bursts on contact with a player or a wall. */
    private static final class Gust {
        Vec3 pos, vel;
        int life = 80;
        Gust(Vec3 pos, Vec3 vel) { this.pos = pos; this.vel = vel; }
    }

    public TrialSovereign(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
        this.xpReward = 500;
        this.setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, BASE_HEALTH)
                .add(Attributes.ARMOR, 14.0)
                .add(Attributes.ARMOR_TOUGHNESS, 6.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.MOVEMENT_SPEED, 0.26)
                .add(Attributes.FOLLOW_RANGE, 48.0)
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
    }

    public int animState() { return entityData.get(STATE); }
    public int phase() { return entityData.get(PHASE); }
    private void setState(int s) { entityData.set(STATE, s); stateTicks = 0; }

    // ================================================================== GeckoLib

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<TrialSovereign>("main", 3, test -> {
            int s = Mth.clamp(animState(), 0, ANIMS.length - 1);
            if (isDeadOrDying()) s = DEATH;
            return test.setAndContinue(ANIMS[s]);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }

    // ================================================================== killing aura (client-side particles, no server cost)

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide() && !isDeadOrDying()) clientAura();
    }

    private void clientAura() {
        Level l = level();
        int p = phase();
        double yaw = Math.toRadians(yBodyRot);
        // black storm smoke pouring off the vortex
        for (int i = 0; i < (p == 3 ? 4 : 2); i++) {
            double a = random.nextDouble() * Math.PI * 2, r = 0.4 + random.nextDouble() * 1.1;
            l.addParticle(ParticleTypes.LARGE_SMOKE, getX() + Math.cos(a) * r, getY() + random.nextDouble() * 1.8, getZ() + Math.sin(a) * r,
                    Math.cos(a + 1.6) * 0.06, 0.02, Math.sin(a + 1.6) * 0.06);
        }
        // embers rising off the cracked armor
        if (random.nextInt(p == 3 ? 1 : 3) == 0)
            l.addParticle(random.nextInt(4) == 0 ? ParticleTypes.LAVA : ParticleTypes.SMALL_FLAME,
                    getX() + random.nextGaussian() * 0.9, getY() + 2.2 + random.nextDouble() * 2.4, getZ() + random.nextGaussian() * 0.9, 0, 0.03, 0);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);   // forward
        double rx = Math.cos(yaw), rz = Math.sin(yaw);    // right
        // the goggle lenses smoulder
        if (tickCount % 3 == 0)
            for (int side = -1; side <= 1; side += 2)
                l.addParticle(ParticleTypes.SMALL_FLAME, getX() + fx * 0.75 + rx * 0.19 * side, getY() + 4.75, getZ() + fz * 0.75 + rz * 0.19 * side, 0, 0.01, 0);
        // twin smokestacks belch black smoke
        for (int side = -1; side <= 1; side += 2) {
            double sx = getX() - fx * 0.55 + rx * 0.5 * side, sz = getZ() - fz * 0.55 + rz * 0.5 * side;
            l.addParticle(ParticleTypes.LARGE_SMOKE, sx, getY() + 5.55, sz, -fx * 0.02, 0.09 + random.nextDouble() * 0.04, -fz * 0.02);
            if (random.nextInt(p == 3 ? 2 : 6) == 0)
                l.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, sx, getY() + 5.6, sz, 0, 0.06, 0);
        }
        // steam vents from the waist pistons now and then, with a hiss
        if (random.nextInt(p == 3 ? 40 : 90) == 0) {
            for (int side = -1; side <= 1; side += 2)
                for (int k = 0; k < 8; k++)
                    l.addParticle(ParticleTypes.CLOUD, getX() + rx * 0.5 * side + fx * 0.25, getY() + 2.3, getZ() + rz * 0.5 * side + fz * 0.25,
                            rx * side * 0.15 + random.nextGaussian() * 0.03, 0.02, rz * side * 0.15 + random.nextGaussian() * 0.03);
            l.playLocalSound(getX(), getY() + 2, getZ(), ModSounds.SOVEREIGN_STEAM, SoundSource.HOSTILE, 1.2f, 0.8f + random.nextFloat() * 0.3f, false);
        }
        // a slow ring of omen sigils on the ground around it
        if (tickCount % 4 == 0) {
            double a = tickCount * 0.15;
            for (int k = 0; k < 3; k++) {
                double b = a + k * Math.PI * 2 / 3;
                l.addParticle(ParticleTypes.TRIAL_OMEN, getX() + Math.cos(b) * 3.2, getY() + 0.1, getZ() + Math.sin(b) * 3.2, 0, 0.01, 0);
            }
        }
    }

    /** Darkness pulse: the light dies around you when it wakes and when it enrages. */
    private void darknessPulse(ServerLevel level, int ticks) {
        for (ServerPlayer p : TRUtil.playersNear(level, position(), 32))
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DARKNESS, ticks, 0, false, false));
    }

    // ================================================================== server AI

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (home.equals(BlockPos.ZERO)) home = blockPosition();
        stateTicks++;
        tickBossBar(level);
        if (tickCount % 100 == 1) rescale(level);
        if (tickCount % 10 == 0) pickTarget(level);
        if (checkLeash(level)) return;
        tickGusts(level);
        if (phase() == 3) tickShrink(level);
        hover();

        switch (animState()) {
            case AWAKEN -> {
                if (stateTicks == 1) darknessPulse(level, 80);
                if (stateTicks >= 60) toIdle(40);
            }
            case IDLE -> tickIdle(level);
            case SLAM_TELL -> {
                if (stateTicks % 4 == 0) particlesRing(level, 4.5, ParticleTypes.CRIT, 24);
                if (stateTicks >= tell(22)) { setState(SLAM); doSlam(level); }
            }
            case SLAM -> { if (stateTicks >= 14) toIdle(cooldown()); }
            case VOLLEY_TELL -> {
                if (stateTicks % 3 == 0) level.sendParticles(ParticleTypes.SMALL_GUST, getX(), getY() + 4, getZ(), 6, 1, 0.5, 1, 0.05);
                if (stateTicks >= tell(20)) setState(VOLLEY);
            }
            case VOLLEY -> {
                int shots = phase() == 1 ? 3 : phase() == 2 ? 4 : 5;
                if (stateTicks % 6 == 1 && stateTicks / 6 < shots) fireGust(level);
                if (stateTicks >= shots * 6 + 8) toIdle(cooldown());
            }
            case SUMMON -> { if (stateTicks == 25) doSummon(level); if (stateTicks >= 40) toIdle(cooldown()); }
            case VORTEX_TELL -> {
                if (stateTicks % 2 == 0) level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, getX(), getY() + 2.5, getZ(), 1, 0, 0, 0, 0);
                if (stateTicks >= tell(34)) setState(VORTEX);
            }
            case VORTEX -> tickVortex(level);
            case RODS -> tickRods(level);
            case STUNNED -> {
                if (stateTicks % 5 == 0) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 4, getZ(), 10, 1, 1, 1, 0.2);
                if (stateTicks >= 120) toIdle(30);
            }
            case PHASE_SHIFT -> {
                if (stateTicks == 20) collapseFloor(level);
                if (stateTicks >= 50) toIdle(40);
            }
            case ENRAGE -> { if (stateTicks >= 40) toIdle(20); }
            case SMASH_TELL -> {
                if (target != null && stateTicks < tell(18)) smashTarget = target.position();
                particlesRingAt(level, smashTarget, 3.5, ParticleTypes.FLAME, 20);
                if (stateTicks >= tell(18)) { setState(SMASH_AIR); level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_SMASH_TELL, SoundSource.HOSTILE, 2f, 1.2f); }
            }
            case SMASH_AIR -> {
                particlesRingAt(level, smashTarget, 3.5, ParticleTypes.FLAME, 20);
                Vec3 to = smashTarget.add(0, 6 - stateTicks * 0.4, 0);
                setPos(Mth.lerp(0.25, getX(), to.x), Math.max(home.getY(), Mth.lerp(0.3, getY(), to.y)), Mth.lerp(0.25, getZ(), to.z));
                if (stateTicks >= 16) { setState(SMASH); doSmash(level); }
            }
            case SMASH -> { if (stateTicks >= 20) toIdle(cooldown()); }
            default -> {}
        }
    }

    private int tell(int base) {
        return phase() == 3 ? Math.max(14, base * 3 / 4) : base; // tells get shorter when enraged, never shorter than 0.7s
    }

    private int cooldown() {
        int base = switch (phase()) { case 1 -> 40; case 2 -> 34; default -> 22; };
        return base + random.nextInt(15);
    }

    private void toIdle(int cd) {
        setState(IDLE);
        attackCooldown = cd;
    }

    private void tickIdle(ServerLevel level) {
        if (tickCount % 80 == 0) level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_AMBIENT, SoundSource.HOSTILE, 1.5f, 1f);
        if (target == null) return;
        double dist = distanceTo(target);
        if (--attackCooldown > 0) return;
        int p = phase();
        double r = random.nextDouble();

        if (p == 2 && bigAttacksSinceStun >= 3) { // overheat: a guaranteed opening so phase 2 is never a wall
            bigAttacksSinceStun = 0;
            stun(level, "The Sovereign overheats!");
            return;
        }
        if (dist < 5.5 && (p != 3 || r < 0.5)) { start(level, SLAM_TELL, ModSounds.SOVEREIGN_SLAM_TELL); return; }
        switch (p) {
            case 1 -> {
                if (r < 0.2 && summonCooldown <= 0 && aliveSummons(level) < maxSummons()) { start(level, SUMMON, ModSounds.SOVEREIGN_SUMMON); summonCooldown = 400; }
                else if (r < 0.75) start(level, VOLLEY_TELL, ModSounds.SOVEREIGN_VOLLEY_TELL);
                else attackCooldown = 20; // close the distance a little longer
            }
            case 2 -> {
                if (r < 0.38) { start(level, VORTEX_TELL, ModSounds.SOVEREIGN_VORTEX_TELL); bigAttacksSinceStun++; }
                else if (r < 0.76) { start(level, RODS, ModSounds.SOVEREIGN_RODS_TELL); bigAttacksSinceStun++; }
                else start(level, VOLLEY_TELL, ModSounds.SOVEREIGN_VOLLEY_TELL);
            }
            default -> {
                if (r < 0.45) start(level, SMASH_TELL, ModSounds.SOVEREIGN_SMASH_TELL);
                else if (r < 0.75) start(level, VOLLEY_TELL, ModSounds.SOVEREIGN_VOLLEY_TELL);
                else start(level, VORTEX_TELL, ModSounds.SOVEREIGN_VORTEX_TELL);
            }
        }
        if (summonCooldown > 0) summonCooldown -= 20;
    }

    private void start(ServerLevel level, int state, SoundEvent tell) {
        setState(state);
        level.playSound(null, blockPosition(), tell, SoundSource.HOSTILE, 2.5f, phase() == 3 ? 1.15f : 1f);
        if (state == SMASH_TELL && target != null) smashTarget = target.position();
    }

    /** Glides toward the target (keeping a little distance) at arena height, riding its vortex. */
    private void hover() {
        int s = animState();
        Vec3 v = Vec3.ZERO;
        if (target != null && (s == IDLE || s == VOLLEY_TELL || s == VORTEX_TELL)) {
            Vec3 to = target.position().subtract(position());
            Vec3 flat = new Vec3(to.x, 0, to.z);
            double d = flat.length();
            double speed = (phase() == 3 ? 0.2 : 0.14) * (s == IDLE ? 1 : 0.4);
            if (d > 3.2) v = flat.normalize().scale(speed);
            float yaw = (float) (Mth.atan2(to.z, to.x) * (180F / Math.PI)) - 90F;
            setYRot(yaw);
            yBodyRot = yaw;
            yHeadRot = yaw;
        }
        if (s == SMASH_AIR) return;
        // stay inside the arena and float at floor height
        Vec3 next = position().add(v);
        Vec3 c = Vec3.atBottomCenterOf(home);
        Vec3 off = new Vec3(next.x - c.x, 0, next.z - c.z);
        if (off.length() > ARENA_RADIUS - 3) v = v.add(off.normalize().scale(-0.1));
        double dy = (home.getY() + 0.2 + Math.sin(tickCount * 0.08) * 0.15) - getY();
        setDeltaMovement(v.x, Mth.clamp(dy * 0.3, -0.3, 0.3), v.z);
    }

    // ================================================================== attacks

    private float dmg(double base) {
        return (float) (base * TRConfig.get().bossDamageMultiplier * (phase() == 3 ? 1.2 : 1.0));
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

    private void doSlam(ServerLevel level) {
        Vec3 c = position();
        level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_SLAM, SoundSource.HOSTILE, 3f, 0.9f);
        particlesRing(level, 4.5, ParticleTypes.EXPLOSION, 12);
        for (Player p : playersWithin(c, 4.8)) hurtPlayer(level, p, 14, 1.2, c);
    }

    private void fireGust(ServerLevel level) {
        if (target == null) return;
        Vec3 from = position().add(0, 3.8, 0);
        Vec3 aim = target.position().add(0, 1, 0).add(target.getDeltaMovement().scale(6)).subtract(from).normalize();
        aim = aim.add((random.nextDouble() - 0.5) * 0.15, 0, (random.nextDouble() - 0.5) * 0.15).normalize();
        gusts.add(new Gust(from, aim.scale(0.75)));
        level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_GUST, SoundSource.HOSTILE, 1.8f, 1.1f + random.nextFloat() * 0.2f);
    }

    private void tickGusts(ServerLevel level) {
        gusts.removeIf(g -> {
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
        return 1 + Math.min(4, playerCount);
    }

    private int aliveSummons(ServerLevel level) {
        summons.removeIf(id -> {
            Entity e = level.getEntity(id);
            return e == null || !e.isAlive();
        });
        return summons.size();
    }

    private void doSummon(ServerLevel level) {
        int n = Math.min(2, maxSummons() - aliveSummons(level));
        for (int i = 0; i < n; i++) {
            BlockPos spot = TRUtil.findSpot(level, home, 10, random);
            Mob breeze = TRUtil.spawnMob(level, EntityType.BREEZE, spot.above(), "trialsreforged_summon");
            if (breeze != null) {
                summons.add(breeze.getUUID());
                level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, spot.getX() + 0.5, spot.getY() + 1, spot.getZ() + 0.5, 1, 0, 0, 0, 0);
            }
        }
    }

    private void tickVortex(ServerLevel level) {
        Vec3 c = position();
        int pull = 50;
        if (stateTicks < pull) {
            if (stateTicks % 2 == 0) particlesRing(level, 6 + (pull - stateTicks) * 0.2, ParticleTypes.SMALL_GUST, 20);
            for (Player p : playersWithin(c, 16)) {
                Vec3 to = c.subtract(p.position());
                to = new Vec3(to.x, 0, to.z).normalize().scale(0.065);
                p.setDeltaMovement(p.getDeltaMovement().add(to));
                p.hurtMarked = true;
            }
        } else if (stateTicks == pull) {
            level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_VORTEX_BURST, SoundSource.HOSTILE, 3f, 0.8f);
            level.sendParticles(ParticleTypes.GUST_EMITTER_LARGE, c.x, c.y + 1, c.z, 1, 0, 0, 0, 0);
            for (Player p : playersWithin(c, 4.5)) hurtPlayer(level, p, 10, 1.6, c);
        } else if (stateTicks >= pull + 15) {
            toIdle(cooldown());
        }
    }

    private void tickRods(ServerLevel level) {
        if (stateTicks == 1) {
            rods.clear();
            List<Player> ps = playersWithin(Vec3.atBottomCenterOf(home), ARENA_RADIUS + 4);
            for (Player p : ps) placeRod(level, p.blockPosition());
            for (int i = rods.size(); i < 3; i++) placeRod(level, TRUtil.findSpot(level, home, 12, random));
        }
        if (stateTicks < 45) {
            if (stateTicks % 3 == 0)
                for (BlockPos r : rods) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, r.getX() + 0.5, r.getY() + 1.1, r.getZ() + 0.5, 4, 0.2, 0.4, 0.2, 0.1);
            return;
        }
        if (stateTicks == 45) {
            boolean stunnedByRod = false;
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
                if (position().distanceTo(rc) < 4.0) stunnedByRod = true;
            }
            clearRods(level);
            if (stunnedByRod) { stun(level, "Lightning arcs through the Sovereign's armor!"); return; }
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

    private void doSmash(ServerLevel level) {
        Vec3 c = smashTarget;
        setPos(c.x, home.getY() + 0.2, c.z);
        level.playSound(null, BlockPos.containing(c), ModSounds.SOVEREIGN_SMASH, SoundSource.HOSTILE, 3.5f, 0.8f);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y + 0.5, c.z, 1, 0, 0, 0, 0);
        particlesRingAt(level, c, 6, ParticleTypes.CLOUD, 40);
        for (Player p : playersWithin(c, 6.5)) {
            double d = p.position().distanceTo(c);
            double amount = Mth.lerp(Mth.clamp(d / 6.5, 0, 1), 18, 6); // full damage only dead centre: get out of the ring
            hurtPlayer(level, p, amount, 1.4, c);
        }
    }

    private void stun(ServerLevel level, String msg) {
        setState(STUNNED);
        bigAttacksSinceStun = 0;
        level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_STUN, SoundSource.HOSTILE, 3f, 1f);
        TRUtil.tell(level, position(), 48, Component.literal(msg + " Strike now!").withStyle(ChatFormatting.AQUA), true);
    }

    // ================================================================== arena

    private void collapseFloor(ServerLevel level) {
        int floorY = home.getY() - 1;
        int start = random.nextInt(6);
        boolean[] sector = new boolean[6];
        for (int i = 0; i < 3; i++) sector[(start + i * 2) % 6] = true; // three alternating sectors fall away
        int removed = 0;
        for (int dx = -17; dx <= 17; dx++) for (int dz = -17; dz <= 17; dz++) {
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d < 5 || d > 16.5) continue;
            int sec = (int) Math.floor(((Math.atan2(dz, dx) + Math.PI) / (Math.PI * 2)) * 6) % 6;
            if (!sector[sec]) continue;
            BlockPos p = new BlockPos(home.getX() + dx, floorY, home.getZ() + dz);
            BlockState s = level.getBlockState(p);
            if (s.isAir() || !level.getBlockState(p.below()).isAir()) continue; // only floor that sits over the pit
            removedFloor.add(new FloorBlock(p.immutable(), s));
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            if (++removed % 6 == 0) level.sendParticles(ParticleTypes.CLOUD, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 2, 0.3, 0.3, 0.3, 0.02);
        }
        level.playSound(null, home, ModSounds.SOVEREIGN_COLLAPSE, SoundSource.HOSTILE, 4f, 0.8f);
        TRUtil.tell(level, position(), 48, Component.literal("The arena floor gives way!").withStyle(ChatFormatting.RED), true);
    }

    private void restoreArena(ServerLevel level) {
        for (FloorBlock f : removedFloor) if (level.getBlockState(f.pos()).isAir()) level.setBlock(f.pos(), f.state(), Block.UPDATE_ALL);
        removedFloor.clear();
        clearRods(level);
    }

    /** Phase 3: a wall of wind closes in from the arena edge. Outside it you're shoved inward and take light damage. */
    private void tickShrink(ServerLevel level) {
        shrinkTicks++;
        double r = Math.max(9, ARENA_RADIUS - shrinkTicks / 90.0);
        Vec3 c = Vec3.atBottomCenterOf(home);
        if (tickCount % 4 == 0) particlesRingAt(level, c.add(0, 1, 0), r, ParticleTypes.SMALL_GUST, 48);
        for (Player p : playersWithin(c, ARENA_RADIUS + 8)) {
            Vec3 off = p.position().subtract(c);
            off = new Vec3(off.x, 0, off.z);
            if (off.length() > r) {
                p.setDeltaMovement(p.getDeltaMovement().add(off.normalize().scale(-0.12)));
                p.hurtMarked = true;
                if (tickCount % 20 == 0) p.hurtServer(level, level.damageSources().mobAttack(this), 1.0f);
            }
        }
    }

    private void particlesRing(ServerLevel level, double radius, net.minecraft.core.particles.ParticleOptions particle, int points) {
        particlesRingAt(level, position().add(0, 0.2, 0), radius, particle, points);
    }

    private void particlesRingAt(ServerLevel level, Vec3 c, double radius, net.minecraft.core.particles.ParticleOptions particle, int points) {
        for (int i = 0; i < points; i++) {
            double a = (Math.PI * 2 * i) / points;
            level.sendParticles(particle, c.x + Math.cos(a) * radius, c.y + 0.1, c.z + Math.sin(a) * radius, 1, 0, 0, 0, 0);
        }
    }

    // ================================================================== targeting, scaling, leash, boss bar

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

    /** Health scales with players in the arena; current health keeps its percentage. */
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

    /** Everyone left: reset. The Sovereign returns to its altar at full health, the floor heals, summons vanish. */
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
        bossEvent.removeAllPlayers();
        level.sendParticles(ParticleTypes.GUST_EMITTER_LARGE, getX(), getY() + 2, getZ(), 1, 0, 0, 0, 0);
        discard();
        return true;
    }

    private void tickBossBar(ServerLevel level) {
        bossEvent.setProgress(getHealth() / getMaxHealth());
        bossEvent.setColor(phase() == 1 ? BossEvent.BossBarColor.YELLOW : phase() == 2 ? BossEvent.BossBarColor.BLUE : BossEvent.BossBarColor.RED);
        if (tickCount % 20 != 0) return;
        Vec3 c = Vec3.atBottomCenterOf(home);
        for (ServerPlayer p : List.copyOf(bossEvent.getPlayers()))
            if (p.isRemoved() || p.level() != level || p.position().distanceTo(c) > 64) bossEvent.removePlayer(p);
        for (ServerPlayer p : TRUtil.playersNear(level, c, 48)) bossEvent.addPlayer(p);
    }

    // ================================================================== damage

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurtServer(level, source, amount);
        if (source.is(DamageTypes.FALL) || source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.DROWN) || source.is(DamageTypes.LIGHTNING_BOLT))
            return false;
        int s = animState();
        if (s == AWAKEN || s == PHASE_SHIFT || s == ENRAGE) return false;

        // a wind charge into the vortex wind-up chokes it
        Entity direct = source.getDirectEntity();
        boolean windCharge = direct != null && BuiltInRegistries_path(direct).contains("wind_charge");
        if (windCharge && s == VORTEX_TELL) {
            stun(level, "The wind charge chokes the vortex!");
            return false;
        }
        if (phase() == 2 && s != STUNNED) {
            if (tickCount % 4 == 0) level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_CLANK, SoundSource.HOSTILE, 1.5f, 0.9f + random.nextFloat() * 0.2f);
            level.sendParticles(ParticleTypes.WAX_OFF, getX(), getY() + 3, getZ(), 6, 0.8, 1, 0.8, 0.1);
            if (source.getEntity() instanceof ServerPlayer sp && tickCount % 40 == 0)
                sp.displayClientMessage(Component.literal("Its armor is sealed. Stun it first!").withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        float cap = (float) (getMaxHealth() * TRConfig.get().bossMaxDamagePerHit);
        if (s == STUNNED) cap *= 1.5f;
        float before = getHealth();
        boolean hurt = super.hurtServer(level, source, Math.min(amount, cap));
        if (hurt) {
            if (tickCount % 3 == 0) level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_HURT, SoundSource.HOSTILE, 1.5f, 1f);
            checkPhase(level, before);
        }
        return hurt;
    }

    private static String BuiltInRegistries_path(Entity e) {
        return net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
    }

    private void checkPhase(ServerLevel level, float before) {
        float frac = getHealth() / getMaxHealth();
        if (phase() == 1 && frac <= 0.6f) {
            setHealth(getMaxHealth() * 0.6f);
            entityData.set(PHASE, 2);
            gusts.clear();
            setState(PHASE_SHIFT);
            level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_PHASE, SoundSource.HOSTILE, 4f, 0.9f);
            TRUtil.tell(level, position(), 48, Component.literal("The Sovereign seals its armor!").withStyle(ChatFormatting.BLUE), true);
        } else if (phase() == 2 && frac <= 0.25f) {
            setHealth(getMaxHealth() * 0.25f);
            entityData.set(PHASE, 3);
            gusts.clear();
            setState(ENRAGE);
            darknessPulse(level, 100);
            level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_ENRAGE, SoundSource.HOSTILE, 4f, 1f);
            TRUtil.tell(level, position(), 48, Component.literal("The Sovereign is ENRAGED! The wind closes in.").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), true);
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
        gusts.clear();
        if (chamberId != Long.MIN_VALUE) ChamberData.get(level).defeatBoss(chamberId);
        Vec3 c = Vec3.atBottomCenterOf(home).add(0, 1, 0);
        // One shared Ominous Trial Key for the arena vault (whose Heavy Core and rewards come from the untouched vanilla table).
        ItemEntity key = new ItemEntity(level, c.x, c.y, c.z, new ItemStack(Items.OMINOUS_TRIAL_KEY));
        key.setGlowingTag(true);
        level.addFreshEntity(key);
        level.playSound(null, blockPosition(), ModSounds.SOVEREIGN_DEATH, SoundSource.HOSTILE, 4f, 1f);
        TRUtil.grantNearby(level, c, 64, "sovereign_slain", "slain");
        TRUtil.tell(level, c, 96, Component.literal("The Trial Sovereign has fallen. The arena vault unseals, and the chamber's omen awakens.").withStyle(ChatFormatting.GOLD), false);
        bossEvent.removeAllPlayers();
    }

    @Override
    protected void tickDeath() {
        ++deathTime;
        if (level() instanceof ServerLevel level && deathTime % 4 == 0)
            level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, getX() + random.nextGaussian(), getY() + random.nextDouble() * 5, getZ() + random.nextGaussian(), 1, 0, 0, 0, 0);
        if (deathTime >= 60 && !level().isClientSide() && !isRemoved()) {
            level().broadcastEntityEvent(this, (byte) 60);
            remove(Entity.RemovalReason.KILLED);
        }
    }

    @Override
    public void remove(Entity.RemovalReason reason) {
        bossEvent.removeAllPlayers();
        super.remove(reason);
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
        out.store("RemovedFloor", FloorBlock.CODEC.listOf(), List.copyOf(removedFloor));
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        home = BlockPos.of(in.getLongOr("Home", 0L));
        chamberId = in.getLongOr("Chamber", Long.MIN_VALUE);
        entityData.set(PHASE, Mth.clamp(in.getIntOr("Phase", 1), 1, 3));
        shrinkTicks = in.getIntOr("ShrinkTicks", 0);
        removedFloor.clear();
        in.read("RemovedFloor", FloorBlock.CODEC.listOf()).ifPresent(removedFloor::addAll);
        setState(IDLE);
    }
}
