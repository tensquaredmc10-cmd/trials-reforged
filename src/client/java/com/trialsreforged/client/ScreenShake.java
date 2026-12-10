package com.trialsreforged.client;

import com.trialsreforged.TRConfig;
import com.trialsreforged.entity.ShakeHub;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.util.RandomSource;

/**
 * Camera shake from the Trial Sovereign's footsteps, slams and smashes, fading with distance (gone past ~28 blocks).
 * It nudges the camera by tiny offsets and always takes them back, so your aim ends up exactly where it was.
 * Turn it off with "screenShake": false in config/trialsreforged.json.
 */
public final class ScreenShake {
    private ScreenShake() {}

    private static final RandomSource RNG = RandomSource.create();
    private static long seen = 0;
    private static int left = 0, total = 1;
    private static float amp = 0, offYaw = 0, offPitch = 0;

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(ScreenShake::tick);
    }

    private static void tick(Minecraft mc) {
        var p = mc.player;
        if (p == null) { left = 0; offYaw = offPitch = 0; return; }
        if (ShakeHub.serial != seen) {
            seen = ShakeHub.serial;
            double d = Math.sqrt(p.distanceToSqr(ShakeHub.x, ShakeHub.y, ShakeHub.z));
            float a = (float) (ShakeHub.strength * Math.max(0, 1 - d / 28.0));
            if (a > 0.02f && TRConfig.get().screenShake && a * ShakeHub.ticks >= amp * left) {
                amp = a;
                left = total = ShakeHub.ticks;
            }
        }
        float ny = 0, np = 0;
        if (left > 0 && !mc.isPaused()) {
            float k = amp * (left / (float) total) * 1.6f;
            ny = (RNG.nextFloat() * 2 - 1) * k;
            np = (RNG.nextFloat() * 2 - 1) * k * 0.7f;
            left--;
        }
        p.setYRot(p.getYRot() + (ny - offYaw));
        p.setXRot(Math.max(-90f, Math.min(90f, p.getXRot() + (np - offPitch))));
        offYaw = ny;
        offPitch = np;
    }
}
