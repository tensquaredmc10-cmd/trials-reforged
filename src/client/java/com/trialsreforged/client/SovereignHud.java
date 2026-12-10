package com.trialsreforged.client;

import com.trialsreforged.TrialsReforged;
import com.trialsreforged.entity.TrialSovereign;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * The Trial Sovereign's own boss bar: a riveted brass gauge across the top of the screen. The fill shifts amber, orange,
 * then a pulsing red through the three phases, with notches where each phase begins (65% and 30%), and a status line
 * that tells you when its vents are open or its core is exposed.
 */
public final class SovereignHud {
    private SovereignHud() {}

    private static final int W = 220;

    public static void init() {
        HudElementRegistry.attachElementAfter(VanillaHudElements.BOSS_BAR, TrialsReforged.id("sovereign_bar"), SovereignHud::render);
    }

    private static TrialSovereign nearest(Minecraft mc) {
        if (mc.level == null || mc.player == null) return null;
        List<TrialSovereign> list = mc.level.getEntitiesOfClass(TrialSovereign.class, new AABB(mc.player.blockPosition()).inflate(48), e -> true);
        TrialSovereign best = null;
        double bd = Double.MAX_VALUE;
        for (TrialSovereign s : list) {
            double d = s.distanceToSqr(mc.player);
            if (d < bd) { bd = d; best = s; }
        }
        return best;
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        TrialSovereign boss = nearest(mc);
        if (boss == null || mc.options.hideGui) return;
        Font font = mc.font;
        int x = (g.guiWidth() - W) / 2, y = 18;
        float frac = Math.max(0, Math.min(1, boss.getHealth() / Math.max(1, boss.getMaxHealth())));
        int phase = boss.phase();
        long t = mc.level.getGameTime();

        g.drawCenteredString(font, "⚙ THE TRIAL SOVEREIGN ⚙", g.guiWidth() / 2, 5, 0xFFE8C470);
        // frame: dark iron, brass trim, rivets
        g.fill(x - 4, y - 3, x + W + 4, y + 10, 0xFF2A1E10);
        g.fill(x - 3, y - 2, x + W + 3, y + 9, 0xFF8A6428);
        g.fill(x - 2, y - 1, x + W + 2, y + 8, 0xFF14100C);
        for (int rx : new int[]{x - 3, x + W + 1})
            for (int ry : new int[]{y - 2, y + 7}) g.fill(rx, ry, rx + 2, ry + 2, 0xFFF2D488);
        // fill
        int fillW = Math.round(W * frac);
        int col = switch (phase) {
            case 1 -> 0xFFE0A030;
            case 2 -> 0xFFE26A1E;
            default -> (t / 4) % 2 == 0 ? 0xFFD81818 : 0xFFFF4A30;
        };
        g.fill(x, y, x + fillW, y + 7, col);
        g.fill(x, y, x + fillW, y + 2, brighten(col));
        g.fill(x, y + 6, x + fillW, y + 7, darken(col));
        // phase notches at 65% and 30%
        for (float n : new float[]{0.65f, 0.30f}) {
            int nx = x + Math.round(W * n);
            g.fill(nx, y - 1, nx + 1, y + 8, 0xFFF2D488);
        }
        // status line
        String phaseLabel = phase == 1 ? "PHASE I" : phase == 2 ? "PHASE II" : "PHASE III";
        g.drawString(font, phaseLabel, x, y + 12, 0xFFB09060, true);
        String status = boss.hudStatus();
        if (!status.isEmpty()) {
            int sc = boss.coreExposed() ? ((t / 5) % 2 == 0 ? 0xFFFF5030 : 0xFFFFD040)
                    : boss.ventsOpen() ? 0xFF9AD8FF : phase == 3 ? 0xFFFF6040 : 0xFFC0A080;
            g.drawString(font, status, x + W - font.width(status), y + 12, sc, true);
        }
    }

    private static int brighten(int c) {
        int r = Math.min(255, ((c >> 16) & 255) + 50), gg = Math.min(255, ((c >> 8) & 255) + 50), b = Math.min(255, (c & 255) + 50);
        return 0xFF000000 | (r << 16) | (gg << 8) | b;
    }

    private static int darken(int c) {
        int r = ((c >> 16) & 255) * 2 / 3, gg = ((c >> 8) & 255) * 2 / 3, b = (c & 255) * 2 / 3;
        return 0xFF000000 | (r << 16) | (gg << 8) | b;
    }
}
