package com.trialsreforged.entity;

import com.trialsreforged.TRConfig;
import com.trialsreforged.registry.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animatable.manager.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;

/**
 * Clockwork Drone: a small brass flying machine the Trial Sovereign launches from its back vents.
 * It circles you, flashes its eye and buzzes up (the tell), then dives. Fragile; a couple of good hits bring it down.
 * Drones only exist as summons: they shut down if they lose their Sovereign or drift too far.
 */
public class ClockworkDrone extends Monster implements GeoEntity {
    public static final int HOVER = 0, CHARGE = 1, DIVE = 2;
    private static final RawAnimation FLY = RawAnimation.begin().thenLoop("fly");
    private static final RawAnimation CHARGE_ANIM = RawAnimation.begin().thenPlayAndHold("charge");
    private static final RawAnimation DIVE_ANIM = RawAnimation.begin().thenLoop("dive");
    private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(ClockworkDrone.class, EntityDataSerializers.INT);

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private int stateTicks = 0;
    private int cooldown = 40;
    private double orbit;
    private Vec3 diveTarget = Vec3.ZERO;
    private Player target;
    private int lonelyTicks = 0;

    public ClockworkDrone(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
        this.xpReward = 3;
        this.orbit = random.nextDouble() * Math.PI * 2;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 14.0)
                .add(Attributes.ARMOR, 4.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 32.0)
                .add(Attributes.ATTACK_DAMAGE, 5.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(STATE, HOVER);
    }

    public int droneState() { return entityData.get(STATE); }
    private void setState(int s) { entityData.set(STATE, s); stateTicks = 0; }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<ClockworkDrone>("main", 3, test -> switch (droneState()) {
            case CHARGE -> test.setAndContinue(CHARGE_ANIM);
            case DIVE -> test.setAndContinue(DIVE_ANIM);
            default -> test.setAndContinue(FLY);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            if (random.nextInt(3) == 0) level().addParticle(ParticleTypes.SMOKE, getX(), getY() + 0.1, getZ(), 0, -0.02, 0);
            if (droneState() == CHARGE && random.nextInt(2) == 0)
                level().addParticle(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 0.5, getZ(), random.nextGaussian() * 0.1, 0.05, random.nextGaussian() * 0.1);
        }
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        stateTicks++;
        if (tickCount % 10 == 0) pickTarget(level);
        // shut down without a Sovereign nearby (keeps stray drones from wandering the world)
        if (level.getEntitiesOfClass(TrialSovereign.class, new AABB(blockPosition()).inflate(40), e -> e.isAlive()).isEmpty()) {
            if (++lonelyTicks > 60) { burst(level); discard(); return; }
        } else lonelyTicks = 0;
        if (tickCount % 30 == 0) level.playSound(null, blockPosition(), ModSounds.DRONE_BUZZ, SoundSource.HOSTILE, 0.6f, 0.9f + random.nextFloat() * 0.3f);

        Vec3 v = getDeltaMovement().scale(0.8);
        switch (droneState()) {
            case HOVER -> {
                if (target != null) {
                    orbit += 0.06;
                    Vec3 want = target.position().add(Math.cos(orbit) * 3.5, 2.6 + Math.sin(tickCount * 0.1) * 0.4, Math.sin(orbit) * 3.5);
                    Vec3 to = want.subtract(position());
                    v = v.add(to.normalize().scale(Math.min(0.06, to.length() * 0.05)));
                    if (--cooldown <= 0 && distanceTo(target) < 9) {
                        setState(CHARGE);
                        level.playSound(null, blockPosition(), ModSounds.DRONE_CHARGE, SoundSource.HOSTILE, 1f, 1.2f);
                    }
                } else {
                    v = v.add(0, Math.sin(tickCount * 0.1) * 0.01, 0);
                }
            }
            case CHARGE -> {
                v = v.scale(0.6);
                if (target != null) diveTarget = target.position().add(0, 0.9, 0);
                if (stateTicks >= 12) setState(DIVE);
            }
            case DIVE -> {
                Vec3 to = diveTarget.subtract(position());
                v = to.normalize().scale(0.7);
                for (Player p : level.getEntitiesOfClass(Player.class, getBoundingBox().inflate(0.4), p -> p.isAlive() && !p.isSpectator() && !p.isCreative())) {
                    p.hurtServer(level, level.damageSources().mobAttack(this), (float) (5.0 * TRConfig.get().bossDamageMultiplier));
                    setState(HOVER);
                    cooldown = 60 + random.nextInt(40);
                    v = to.normalize().scale(-0.5).add(0, 0.4, 0);
                    break;
                }
                if (droneState() == DIVE && (to.length() < 0.6 || stateTicks > 20 || horizontalCollision)) {
                    setState(HOVER);
                    cooldown = 50 + random.nextInt(40);
                    v = new Vec3(0, 0.35, 0);
                }
            }
            default -> {}
        }
        double speed = v.length();
        if (speed > 0.9) v = v.scale(0.9 / speed);
        setDeltaMovement(v);
        if (target != null) {
            Vec3 to = target.position().subtract(position());
            float yaw = (float) (Mth.atan2(to.z, to.x) * (180F / Math.PI)) - 90F;
            setYRot(yaw); yBodyRot = yaw; yHeadRot = yaw;
        }
    }

    private void pickTarget(ServerLevel level) {
        List<Player> ps = level.getEntitiesOfClass(Player.class, getBoundingBox().inflate(24),
                p -> p.isAlive() && !p.isSpectator() && !p.isCreative());
        target = null;
        double best = Double.MAX_VALUE;
        for (Player p : ps) {
            double d = p.distanceToSqr(this);
            if (d < best) { best = d; target = p; }
        }
        setTarget(target);
    }

    private void burst(ServerLevel level) {
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 0.3, getZ(), 12, 0.3, 0.3, 0.3, 0.2);
        level.sendParticles(ParticleTypes.SMOKE, getX(), getY() + 0.3, getZ(), 8, 0.2, 0.2, 0.2, 0.02);
        level.playSound(null, blockPosition(), ModSounds.DRONE_DEATH, SoundSource.HOSTILE, 1f, 1f);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel level) burst(level);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.is(DamageTypes.FALL) || source.is(DamageTypes.IN_WALL) || source.getEntity() instanceof TrialSovereign) return false;
        return super.hurtServer(level, source, amount);
    }

    @Override
    public boolean removeWhenFarAway(double dist) { return true; }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) { return ModSounds.SOVEREIGN_CLANK; }

    @Override
    protected SoundEvent getDeathSound() { return null; }

    @Override
    protected float getSoundVolume() { return 0.6f; }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        setState(HOVER);
    }
}
