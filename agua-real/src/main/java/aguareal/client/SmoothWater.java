package aguareal.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

/** Desenha a água como uma superfície contínua: sem degraus e com as bordas arredondadas. */
public final class SmoothWater implements FluidRenderHandler {
    /** Divisões de cada bloco: mais que isso pesa em vídeo integrado. */
    private static final int N = 4;
    private static final float WALL = -1, EMPTY = -2;

    @Override
    public TextureAtlasSprite[] getFluidSprites(BlockAndTintGetter view, BlockPos pos, FluidState state) {
        return new TextureAtlasSprite[]{sprite("water_still"), sprite("water_flow")};
    }

    private static TextureAtlasSprite sprite(String name) {
        return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(ResourceLocation.withDefaultNamespace("block/" + name));
    }

    @Override
    public int getFluidColor(BlockAndTintGetter view, BlockPos pos, FluidState state) {
        return view == null || pos == null ? 0x3F76E4 : BiomeColors.getAverageWaterColor(view, pos);
    }

    @Override
    public void renderFluid(BlockPos pos, BlockAndTintGetter world, VertexConsumer out, BlockState block, FluidState fluid) {
        // Altura de cada vizinho: 0..1, ou parede, ou vazio.
        float[][] h = new float[3][3];
        boolean flat = true;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                h[dx + 1][dz + 1] = height(world, pos.offset(dx, 0, dz));
            }
        }
        for (float[] row : h) for (float v : row) flat &= Math.abs(v - h[1][1]) < 0.01f;

        boolean covered = water(world, pos.above());
        int light = LevelRenderer.getLightColor(world, covered ? pos : pos.above());
        int color = getFluidColor(world, pos, fluid);
        TextureAtlasSprite top = sprite("water_still"), flow = sprite("water_flow");
        int n = flat ? 1 : N;

        float[][][] p = new float[n + 1][n + 1][3];
        for (int i = 0; i <= n; i++) {
            for (int j = 0; j <= n; j++) {
                float u = (float) i / n, v = (float) j / n;
                float y = covered ? 1 : surface(h, u, v);
                // Canto de fora: puxa os pontos para um contorno redondo.
                float a = u * 2 - 1, b = v * 2 - 1;
                int sx = a < 0 ? 0 : 2, sz = b < 0 ? 0 : 2;
                if (h[sx][1] == EMPTY && h[1][sz] == EMPTY && h[sx][sz] == EMPTY) {
                    float ra = a * (float) Math.sqrt(1 - b * b * 0.5f);
                    float rb = b * (float) Math.sqrt(1 - a * a * 0.5f);
                    a = ra;
                    b = rb;
                }
                p[i][j] = new float[]{(a + 1) / 2, y, (b + 1) / 2};
            }
        }

        int ox = pos.getX() & 15, oy = pos.getY() & 15, oz = pos.getZ() & 15;
        boolean hasBottom = !water(world, pos.below())
                && world.getBlockState(pos.below()).getCollisionShape(world, pos.below()).isEmpty();
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                float[][] q = {p[i][j], p[i][j + 1], p[i + 1][j + 1], p[i + 1][j]};
                if (!covered) {
                    for (int k = 0; k < 4; k++) surfaceVertex(out, pos, ox, oy, oz, q[k], h, top, color, light);
                    // Mesma face virada para baixo, para ver de dentro d'água.
                    for (int k = 3; k >= 0; k--) surfaceVertex(out, pos, ox, oy, oz, q[k], h, top, color, light);
                }
                if (hasBottom) {
                    for (int k = 3; k >= 0; k--) {
                        vertex(out, ox + q[k][0], oy + 0.001f, oz + q[k][2],
                                top.getU(q[k][0] / 4), top.getV(q[k][2] / 4), color, 0.7f, light, -1);
                    }
                }
            }
        }

        // Laterais, só onde do lado não há água nem parede.
        for (int k = 0; k < n; k++) {
            if (h[0][1] == EMPTY) side(out, ox, oy, oz, p[0][k], p[0][k + 1], flow, color, light);
            if (h[2][1] == EMPTY) side(out, ox, oy, oz, p[n][k + 1], p[n][k], flow, color, light);
            if (h[1][0] == EMPTY) side(out, ox, oy, oz, p[k + 1][0], p[k][0], flow, color, light);
            if (h[1][2] == EMPTY) side(out, ox, oy, oz, p[k][n], p[k + 1][n], flow, color, light);
        }
    }

    private static boolean water(BlockAndTintGetter world, BlockPos p) {
        return world.getFluidState(p).getType().isSame(Fluids.WATER);
    }

    private static float height(BlockAndTintGetter world, BlockPos p) {
        FluidState f = world.getFluidState(p);
        if (f.getType().isSame(Fluids.WATER)) return water(world, p.above()) ? 1 : f.getOwnHeight();
        return world.getBlockState(p).isSolid() ? WALL : EMPTY;
    }

    /** Média suave entre os quatro centros de bloco mais próximos. Dá o mesmo valor dos dois lados da divisa. */
    private static float surface(float[][] h, float u, float v) {
        int x0 = u < 0.5f ? 0 : 1, z0 = v < 0.5f ? 0 : 1;
        float fx = smooth(u < 0.5f ? u + 0.5f : u - 0.5f), fz = smooth(v < 0.5f ? v + 0.5f : v - 0.5f);
        float sum = 0, weight = 0;
        for (int i = 0; i < 2; i++) {
            for (int j = 0; j < 2; j++) {
                float value = h[x0 + i][z0 + j];
                if (value == WALL) continue;
                float w = (i == 0 ? 1 - fx : fx) * (j == 0 ? 1 - fz : fz);
                sum += w * (value == EMPTY ? -0.08f : value);
                weight += w;
            }
        }
        return weight < 1e-4f ? h[1][1] : Math.max(0.012f, sum / weight);
    }

    private static float smooth(float t) {
        return t * t * (3 - 2 * t);
    }

    private static void surfaceVertex(VertexConsumer out, BlockPos pos, int ox, int oy, int oz, float[] q,
                                      float[][] h, TextureAtlasSprite sprite, int color, int light) {
        float u = Math.max(0, Math.min(1, q[0])), v = Math.max(0, Math.min(1, q[2]));
        // A inclinação vira claro e escuro, para dar volume.
        float sx = surface(h, Math.min(1, u + 0.1f), v) - surface(h, Math.max(0, u - 0.1f), v);
        float sz = surface(h, u, Math.min(1, v + 0.1f)) - surface(h, u, Math.max(0, v - 0.1f));
        float shade = Math.max(0.75f, Math.min(1.25f, 1 + sx * 1.6f + sz * 2.2f));
        double wx = pos.getX() + q[0], wz = pos.getZ() + q[2];
        float ripple = (float) (Math.sin(wx * 2.1 + wz * 0.8) + Math.sin(wz * 2.7 - wx * 1.3)) * 0.008f;
        float y = q[1] > 0.99f ? q[1] : Math.max(0.01f, q[1] + ripple * Math.min(1, q[1] * 3));
        // A textura cobre 4x4 blocos, para não repetir em cada bloco.
        float tu = ((pos.getX() & 3) + u) / 4, tv = ((pos.getZ() & 3) + v) / 4;
        vertex(out, ox + q[0], oy + y, oz + q[2], sprite.getU(tu), sprite.getV(tv), color, shade, light, 1);
    }

    private static void side(VertexConsumer out, int ox, int oy, int oz, float[] a, float[] b,
                             TextureAtlasSprite sprite, int color, int light) {
        float[][] q = {{a[0], a[1], a[2], 0}, {a[0], 0, a[2], 0}, {b[0], 0, b[2], 1}, {b[0], b[1], b[2], 1}};
        for (int pass = 0; pass < 2; pass++) {
            for (int k = 0; k < 4; k++) {
                float[] c = q[pass == 0 ? k : 3 - k];
                vertex(out, ox + c[0], oy + c[1], oz + c[2],
                        sprite.getU(c[3] * 0.5f), sprite.getV((1 - c[1]) * 0.5f), color, 0.85f, light, 0);
            }
        }
    }

    private static void vertex(VertexConsumer out, float x, float y, float z, float u, float v,
                               int color, float shade, int light, int ny) {
        int r = Math.min(255, (int) (((color >> 16) & 255) * shade));
        int g = Math.min(255, (int) (((color >> 8) & 255) * shade));
        int b = Math.min(255, (int) ((color & 255) * shade));
        out.addVertex(x, y, z).setColor(r, g, b, 255).setUv(u, v).setLight(light).setNormal(0, ny, 0);
    }
}
