package com.pixelphysics.core;

import java.util.ArrayList;
import java.util.List;

/** Junta faces vizinhas do mesmo material em retângulos grandes e descarta faces escondidas. */
public final class GreedyMesher {
    /** Coordenadas locais de -1 a 16 (os extremos consultam o bloco vizinho). */
    public interface Sampler {
        byte get(int x, int y, int z);
    }

    /** face: 0=-X 1=+X 2=-Y 3=+Y 4=-Z 5=+Z. u e v são os dois eixos seguintes ao eixo da face. */
    public record Quad(int face, byte mat, int slice, int u, int v, int w, int h) {}

    private GreedyMesher() {}

    static boolean visible(byte mat, byte neighbour) {
        if (neighbour == Mat.AIR) return true;
        // Areia debaixo d'água continua aparecendo; água contra água ou parede não.
        if (neighbour == Mat.SLIME) return mat != Mat.SLIME;
        return mat != Mat.WATER && neighbour == Mat.WATER;
    }

    public static List<Quad> mesh(Sampler s) {
        return mesh(s, false);
    }

    /** smoothWater: não junta a água da superfície, para o desenho poder alisar cada pixel. */
    public static List<Quad> mesh(Sampler s, boolean smoothWater) {
        List<Quad> out = new ArrayList<>();
        byte[] mask = new byte[256];
        int[] p = new int[3];
        for (int face = 0; face < 6; face++) {
            int a = face / 2, ua = (a + 1) % 3, va = (a + 2) % 3;
            int dir = (face % 2 == 0) ? -1 : 1;
            for (int slice = 0; slice < 16; slice++) {
                for (int v = 0; v < 16; v++) {
                    for (int u = 0; u < 16; u++) {
                        p[a] = slice;
                        p[ua] = u;
                        p[va] = v;
                        byte mat = s.get(p[0], p[1], p[2]);
                        p[a] = slice + dir;
                        boolean show = mat != Mat.AIR && visible(mat, s.get(p[0], p[1], p[2]));
                        if (show && smoothWater && mat == Mat.WATER) {
                            p[a] = slice;
                            if (s.get(p[0], p[1] + 1, p[2]) == Mat.AIR) {
                                mat = s.get(p[0], p[1] - 1, p[2]) == Mat.AIR ? Mat.WATER_DROP : Mat.WATER_TOP;
                            }
                        }
                        mask[v * 16 + u] = show ? mat : Mat.AIR;
                    }
                }
                for (int v = 0; v < 16; v++) {
                    for (int u = 0; u < 16; u++) {
                        byte mat = mask[v * 16 + u];
                        if (mat == Mat.AIR) continue;
                        boolean single = mat == Mat.WATER_TOP || mat == Mat.WATER_DROP;
                        int w = 1;
                        while (!single && u + w < 16 && mask[v * 16 + u + w] == mat) w++;
                        int h = 1;
                        grow:
                        while (!single && v + h < 16) {
                            for (int k = 0; k < w; k++) if (mask[(v + h) * 16 + u + k] != mat) break grow;
                            h++;
                        }
                        for (int y = 0; y < h; y++)
                            for (int k = 0; k < w; k++) mask[(v + y) * 16 + u + k] = Mat.AIR;
                        out.add(new Quad(face, mat, slice, u, v, w, h));
                    }
                }
            }
        }
        return out;
    }
}
