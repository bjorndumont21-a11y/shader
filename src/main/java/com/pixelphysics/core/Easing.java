package com.pixelphysics.core;

/** Curvas da animação dos pistões. */
public final class Easing {
    private Easing() {}

    public static float cubicInOut(float t) {
        if (t <= 0) return 0;
        if (t >= 1) return 1;
        if (t < 0.5f) return 4 * t * t * t;
        float k = -2 * t + 2;
        return 1 - k * k * k / 2;
    }

    /** Comprimento usado pelo servidor (colisão e empurrão). */
    public static float length(float from, float to, float elapsed, int duration) {
        if (duration <= 0) return to;
        return from + (to - from) * cubicInOut(elapsed / duration);
    }

    /** Comprimento desenhado: igual, com uma mola leve nos últimos 25% do movimento. */
    public static float visualLength(float from, float to, float elapsed, int duration) {
        float base = length(from, to, elapsed, duration);
        if (duration <= 0) return base;
        float t = elapsed / duration;
        if (t <= 0.75f || t >= 1) return base;
        float s = (t - 0.75f) / 0.25f;
        float spring = (float) Math.sin(s * Math.PI * 2) * (1 - s) * 0.12f * Math.signum(to - from);
        return Math.max(0, base + spring);
    }
}
