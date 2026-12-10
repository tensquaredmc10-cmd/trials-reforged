package com.trialsreforged.client;

import com.trialsreforged.entity.TrialSovereign;
import com.trialsreforged.registry.ModSounds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;

/** Plays the Sovereign's theme (Music volume slider) while one is alive near you, and keeps vanilla music quiet meanwhile. */
public final class BossMusic {
    private BossMusic() {}

    private static Track playing;

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(BossMusic::tick);
    }

    static boolean bossNearby(Minecraft mc) {
        if (mc.level == null || mc.player == null) return false;
        return !mc.level.getEntitiesOfClass(TrialSovereign.class, new AABB(mc.player.blockPosition()).inflate(64),
                b -> b.isAlive() && b.animState() != TrialSovereign.DEATH).isEmpty();
    }

    private static void tick(Minecraft mc) {
        boolean boss = bossNearby(mc);
        if (boss) {
            mc.getMusicManager().stopPlaying();
            if (playing == null || playing.isStopped()) {
                playing = new Track();
                mc.getSoundManager().play(playing);
            }
        }
    }

    private static final class Track extends AbstractTickableSoundInstance {
        private int quiet = 0;

        Track() {
            super(ModSounds.MUSIC_SOVEREIGN, SoundSource.MUSIC, RandomSource.create());
            this.looping = true;
            this.delay = 0;
            this.volume = 0.9f;
            this.relative = true;
            this.attenuation = SoundInstance.Attenuation.NONE;
        }

        @Override
        public void tick() {
            if (bossNearby(Minecraft.getInstance())) {
                quiet = 0;
                volume = Math.min(0.9f, volume + 0.05f);
            } else if (++quiet > 20) {
                volume -= 0.02f; // fade out after the fight
                if (volume <= 0.02f) stop();
            }
        }
    }
}
