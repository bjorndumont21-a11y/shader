package com.pixelphysics.core;

import java.io.ByteArrayOutputStream;

/** Compressão simples para a rede: pares (repetições, material). */
public final class Rle {
    private Rle() {}

    public static byte[] encode(byte[] data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int i = 0; i < data.length; ) {
            int n = 1;
            while (i + n < data.length && n < 255 && data[i + n] == data[i]) n++;
            out.write(n);
            out.write(data[i]);
            i += n;
        }
        return out.toByteArray();
    }

    public static byte[] decode(byte[] packed) {
        byte[] out = new byte[4096];
        int pos = 0;
        for (int i = 0; i + 1 < packed.length; i += 2) {
            for (int n = packed[i] & 255; n > 0 && pos < out.length; n--) out[pos++] = packed[i + 1];
        }
        return out;
    }
}
