package com.pixelphysics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.pixelphysics.core.GreedyMesher;
import com.pixelphysics.core.Mat;
import com.pixelphysics.core.VoxelGrid;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Desenha os micro-voxels com VertexConsumer comum: sem compute shader, sem SSBO. */
public final class MicroRenderer {
    private static final double MAX_DIST_SQ = 64 * 64;
    private static final int REBUILDS_PER_FRAME = 4;
    private static final String[] TEXTURES =
            {null, "water_still", "lava_still", "sand", "gravel", "snow", "stone", "slime_block", "red_sand"};

    private MicroRenderer() {}

    static TextureAtlasSprite sprite(String name) {
        return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(ResourceLocation.withDefaultNamespace("block/" + name));
    }

    public static void render(WorldRenderContext context) {
        ClientLevel level = context.world();
        MultiBufferSource consumers = context.consumers();
        PoseStack stack = context.matrixStack();
        if (level == null || consumers == null || stack == null || ClientCells.CELLS.isEmpty()) return;

        Vec3 camera = context.camera().getPosition();
        double time = (level.getGameTime() % 24000) + context.tickCounter().getGameTimeDeltaPartialTick(false);
        // Decide o que dá para ver (revisto a cada 4 ticks) e refaz poucas malhas por quadro.
        long now = level.getGameTime();
        List<ClientCells.Cell> shown = new ArrayList<>();
        int checks = 0;
        for (ClientCells.Cell cell : ClientCells.CELLS.values()) {
            BlockPos p = cell.pos;
            if (camera.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5) > MAX_DIST_SQ) continue;
            if (context.frustum() != null && !context.frustum().isVisible(new AABB(p))) continue;
            if ((cell.checkedAt == Long.MIN_VALUE || now - cell.checkedAt >= 4) && checks++ < 48) {
                cell.visible = Visibility.visible(level, p, camera);
                cell.checkedAt = now;
            }
            if (cell.visible) shown.add(cell);
        }
        shown.sort(Comparator.comparingDouble(c -> c.pos.distToCenterSqr(camera.x, camera.y, camera.z)));
        int rebuilt = 0;
        for (ClientCells.Cell cell : shown) {
            if (!cell.stale || rebuilt >= REBUILDS_PER_FRAME) continue;
            cell.mesh = GreedyMesher.mesh((x, y, z) -> {
                byte m = sample(level, cell, x, y, z);
                return m == Mat.SLIME ? Mat.AIR : m; // o slime é desenhado como geleia
            }, true);
            cell.stale = false;
            rebuilt++;
        }
        TextureAtlasSprite[] sprites = new TextureAtlasSprite[TEXTURES.length];
        for (int i = 1; i < TEXTURES.length; i++) sprites[i] = sprite(TEXTURES[i]);

        // Primeiro os sólidos, depois a água translúcida.
        for (int pass = 0; pass < 2; pass++) {
            RenderType type = pass == 0
                    ? RenderType.entitySolid(InventoryMenu.BLOCK_ATLAS)
                    : RenderType.entityTranslucentCull(InventoryMenu.BLOCK_ATLAS);
            VertexConsumer out = consumers.getBuffer(type);
            for (ClientCells.Cell cell : shown) {
                if (cell.mesh == null) continue;
                BlockPos p = cell.pos;

                stack.pushPose();
                stack.translate(p.getX() - camera.x, p.getY() - camera.y, p.getZ() - camera.z);
                int light = LevelRenderer.getLightColor(level, p);
                int water = BiomeColors.getAverageWaterColor(level, p);
                for (GreedyMesher.Quad q : cell.mesh) {
                    boolean isWater = q.mat() == Mat.WATER || q.mat() == Mat.WATER_TOP || q.mat() == Mat.WATER_DROP;
                    if (isWater != (pass == 1)) continue;
                    if (isWater) {
                        water(out, stack.last(), level, cell, time, q, water, light);
                    } else {
                        emit(out, stack.last(), sprites[q.mat()], q, 0xFFFFFF, q.mat() == Mat.LAVA ? LightTexture.FULL_BRIGHT : light);
                    }
                }
                stack.popPose();
            }
            if (pass == 1) JellyRenderer.render(context, out);
        }
    }

    private static boolean wet(ClientLevel level, ClientCells.Cell cell, int x, int y, int z) {
        byte m = sample(level, cell, Math.max(-16, Math.min(31, x)), y, Math.max(-16, Math.min(31, z)));
        return m == Mat.WATER;
    }

    /** Altura (em pixels) da superfície num canto: média das colunas em volta, para não ficar em degraus. */
    private static float surface(ClientLevel level, ClientCells.Cell cell, int x, int y, int z) {
        float sum = 0;
        int n = 0;
        for (int dx = -2; dx <= 1; dx++) {
            for (int dz = -2; dz <= 1; dz++) {
                int t = y;
                if (wet(level, cell, x + dx, y - 1, z + dz)) {
                    while (t < y + 3 && wet(level, cell, x + dx, t, z + dz)) t++;
                    if (t == y + 3) return y; // coluna funda: não mexe
                } else {
                    t = y - 1;
                    while (t > y - 3 && !wet(level, cell, x + dx, t - 1, z + dz)) t--;
                    if (!wet(level, cell, x + dx, t - 1, z + dz)) continue;
                }
                sum += t;
                n++;
            }
        }
        return n == 0 ? y : sum / n;
    }

    /** Altura da onda (em blocos): três ondas cruzadas, para não parecer um padrão repetido. */
    private static float wave(double x, double z, double time) {
        return (float) (Math.sin(x * 2.3 + z * 0.9 + time * 0.11) * 0.55
                + Math.sin(z * 4.1 - x * 1.7 + time * 0.17) * 0.30
                + Math.sin((x + z) * 7.9 - time * 0.29) * 0.15) * 0.022f;
    }

    /** Água: ondas com brilho, clara no raso, escura no fundo, espuma na margem. */
    private static void water(VertexConsumer out, PoseStack.Pose pose, ClientLevel level, ClientCells.Cell cell,
                              double time, GreedyMesher.Quad q, int color, int light) {
        int a = q.face() / 2, ua = (a + 1) % 3, va = (a + 2) % 3;
        boolean positive = q.face() % 2 == 1;
        TextureAtlasSprite sprite = sprite("water_still");
        float plane = (q.slice() + (positive ? 1 : 0)) / 16f;
        int[][] corners = {{q.u(), q.v()}, {q.u() + q.w(), q.v()}, {q.u() + q.w(), q.v() + q.h()}, {q.u(), q.v() + q.h()}};
        float[] normal = new float[3];
        normal[a] = positive ? 1 : -1;
        int[] cellPos = new int[3]; // pixel dono da face (só vale para faces de um pixel)
        cellPos[a] = q.slice();
        cellPos[ua] = q.u();
        cellPos[va] = q.v();

        int depth = 0;
        while (depth < 10 && wet(level, cell, cellPos[0], cellPos[1] - depth - 1, cellPos[2])) depth++;
        int alpha = q.mat() == Mat.WATER_DROP ? 150 : Math.min(225, 105 + depth * 13);
        int r = (color >> 16) & 255, g = (color >> 8) & 255, b = color & 255;
        float shade = 1 - depth * 0.032f; // quanto mais fundo, mais escura
        r = (int) (r * shade);
        g = (int) (g * shade);
        b = (int) (b * shade);
        if (q.mat() == Mat.WATER_DROP) { // água caindo aerada fica esbranquiçada
            r = (r + 255) / 2;
            g = (g + 255) / 2;
            b = (b + 255) / 2;
        }

        for (int i = 0; i < 4; i++) {
            int[] c = corners[positive ? i : 3 - i];
            float[] p = new float[3];
            p[a] = plane;
            p[ua] = c[0] / 16f;
            p[va] = c[1] / 16f;
            float tu = a == 0 ? p[2] : p[0];
            float tv = a == 1 ? p[2] : 1 - p[1];
            float nx = normal[0], ny = normal[1], nz = normal[2];
            int vr = r, vg = g, vb = b, va2 = alpha;
            if (q.mat() == Mat.WATER_TOP && Math.round(p[1] * 16) == cellPos[1] + 1) {
                int px = Math.round(p[0] * 16), pz = Math.round(p[2] * 16);
                double wx = cell.pos.getX() + p[0], wz = cell.pos.getZ() + p[2];
                float amp = Math.min(1, depth / 4f); // poça rasa quase não ondula
                p[1] = surface(level, cell, px, cellPos[1] + 1, pz) / 16f + wave(wx, wz, time) * amp;
                // Normal inclinada pela onda (exagerada), para a luz brilhar nas cristas.
                float sx = (wave(wx + 0.05, wz, time) - wave(wx - 0.05, wz, time)) * 60 * amp;
                float sz = (wave(wx, wz + 0.05, time) - wave(wx, wz - 0.05, time)) * 60 * amp;
                float len = (float) Math.sqrt(sx * sx + 1 + sz * sz);
                nx = -sx / len;
                ny = 1 / len;
                nz = -sz / len;
                if (shore(level, cell, px, cellPos[1], pz)) { // espuma onde a água encosta na margem
                    vr = (r + 510) / 3;
                    vg = (g + 510) / 3;
                    vb = (b + 510) / 3;
                    va2 = Math.min(255, alpha + 60);
                }
            } else if (q.mat() == Mat.WATER_DROP) { // fio fino e alongado
                p[0] = (cellPos[0] + 0.5f) / 16f + (p[0] - (cellPos[0] + 0.5f) / 16f) * 0.55f;
                p[2] = (cellPos[2] + 0.5f) / 16f + (p[2] - (cellPos[2] + 0.5f) / 16f) * 0.55f;
                p[1] = cellPos[1] / 16f + (p[1] - cellPos[1] / 16f) * 2.6f;
            }
            out.addVertex(pose.pose(), p[0], p[1], p[2])
                    .setColor(vr, vg, vb, va2)
                    .setUv(sprite.getU(clamp(tu)), sprite.getV(clamp(tv)))
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light)
                    .setNormal(pose, nx, ny, nz);
        }
    }

    /** O canto (x, z) encosta em algo sólido? */
    private static boolean shore(ClientLevel level, ClientCells.Cell cell, int x, int y, int z) {
        for (int dx = -1; dx <= 0; dx++) {
            for (int dz = -1; dz <= 0; dz++) {
                byte m = sample(level, cell, Math.max(-16, Math.min(31, x + dx)), y, Math.max(-16, Math.min(31, z + dz)));
                if (m != Mat.AIR && !Mat.isLiquid(m)) return true;
            }
        }
        return false;
    }

    private static float clamp(float f) {
        return Math.max(0, Math.min(1, f));
    }

    private static byte sample(ClientLevel level, ClientCells.Cell cell, int x, int y, int z) {
        if (x >= 0 && x < 16 && y >= 0 && y < 16 && z >= 0 && z < 16) return cell.data[VoxelGrid.index(x, y, z)];
        BlockPos n = cell.pos.offset(x >> 4, y >> 4, z >> 4);
        ClientCells.Cell other = ClientCells.CELLS.get(n.asLong());
        byte m = other == null ? Mat.AIR : other.data[VoxelGrid.index(x & 15, y & 15, z & 15)];
        if (m == Mat.AIR && level.getBlockState(n).isSolidRender(level, n)) return Mat.WORLD;
        return m;
    }

    private static void emit(VertexConsumer out, PoseStack.Pose pose, TextureAtlasSprite sprite, GreedyMesher.Quad q, int color, int light) {
        int a = q.face() / 2, ua = (a + 1) % 3, va = (a + 2) % 3;
        boolean positive = q.face() % 2 == 1;

        float plane = (q.slice() + (positive ? 1 : 0)) / 16f;
        int[][] corners = {{q.u(), q.v()}, {q.u() + q.w(), q.v()}, {q.u() + q.w(), q.v() + q.h()}, {q.u(), q.v() + q.h()}};
        float[] normal = new float[3];
        normal[a] = positive ? 1 : -1;

        for (int i = 0; i < 4; i++) {
            int[] c = corners[positive ? i : 3 - i]; // ordem anti-horária vista de fora
            float[] p = new float[3];
            p[a] = plane;
            p[ua] = c[0] / 16f;
            p[va] = c[1] / 16f;
            // 1 micro-pixel = 1 pixel da textura; a textura fica "em pé" nas laterais.
            float tu = a == 0 ? p[2] : p[0];
            float tv = a == 1 ? p[2] : 1 - p[1];
            out.addVertex(pose.pose(), p[0], p[1], p[2])
                    .setColor((color >> 16) & 255, (color >> 8) & 255, color & 255, 255)
                    .setUv(sprite.getU(tu), sprite.getV(tv))
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light)
                    .setNormal(pose, normal[0], normal[1], normal[2]);
        }
    }
}
