package com.pixelphysics.core;

/** Materiais de um micro-voxel. Um byte por voxel. */
public final class Mat {
    public static final byte AIR = 0, WATER = 1, LAVA = 2, SAND = 3, GRAVEL = 4, SNOW = 5, STONE = 6, SLIME = 7, RED_SAND = 8;
    /** Só para o mesher: água na superfície e gota no ar, desenhadas pixel a pixel. */
    public static final byte WATER_TOP = 100, WATER_DROP = 101;
    /** Só para o mesher: vizinho é um bloco sólido do mundo. */
    public static final byte WORLD = 127;

    private Mat() {}

    public static boolean isLiquid(byte m) {
        return m == WATER || m == LAVA;
    }
}
