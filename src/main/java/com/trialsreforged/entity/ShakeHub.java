package com.trialsreforged.entity;

/**
 * Hand-off point for camera shake. The Sovereign's entity events land here on the client (this class has no client
 * imports, so it is safe on a dedicated server); the client's ScreenShake reads it every tick, scales it by distance
 * and applies it if the player has screen shake turned on in the config.
 */
public final class ShakeHub {
    private ShakeHub() {}

    public static volatile double x, y, z;
    public static volatile float strength;
    public static volatile int ticks;
    public static volatile long serial;

    public static void request(double px, double py, double pz, float s, int t) {
        x = px;
        y = py;
        z = pz;
        strength = s;
        ticks = t;
        serial++;
    }
}
