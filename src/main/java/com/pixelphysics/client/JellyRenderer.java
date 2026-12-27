package com.pixelphysics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.pixelphysics.core.Mat;
import com.pixelphysics.core.VoxelGrid;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Desenha o slime como blocos de geleia arredondados, com mola: amassa, estica e treme. */
public final class JellyRenderer {
    /** Caixa em micro-pixels. */
    private record Box(int x, int y, int z, int w, int h, int d) {}

    private static final class Spring {
        float s, v, previous;
        int lastY, still;
        boolean falling;
    }

    private static List<Box> boxes = new ArrayList<>();
    private static final Map<String, Spring> SPRINGS = new HashMap<>();
    private static int builtVersion = -1;

    private JellyRenderer() {}

    /** Junta os pixels de slime no menor número de caixas. */
    private static List<Box> build() {
        Set<BlockPos> left = new HashSet<>();
        List<BlockPos> order = new ArrayList<>();
        for (ClientCells.Cell cell : ClientCells.CELLS.values()) {
            for (int i = 0; i < 4096; i++) {
                if (cell.data[i] != Mat.SLIME) continue;
                BlockPos p = new BlockPos((cell.pos.getX() << 4) + (i & 15), (cell.pos.getY() << 4) + (i >> 8),
                        (cell.pos.getZ() << 4) + ((i >> 4) & 15));
                left.add(p);
                order.add(p);
            }
        }
        order.sort((a, b) -> a.getY() != b.getY() ? a.getY() - b.getY()
                : a.getZ() != b.getZ() ? a.getZ() - b.getZ() : a.getX() - b.getX());
        List<Box> out = new ArrayList<>();
        for (BlockPos p : order) {
            if (!left.contains(p)) continue;
            int w = 1, d = 1, h = 1;
            while (left.contains(p.offset(w, 0, 0))) w++;
            while (row(left, p.offset(0, 0, d), w)) d++;
            while (slab(left, p.offset(0, h, 0), w, d)) h++;
            for (int y = 0; y < h; y++)
                for (int z = 0; z < d; z++)
                    for (int x = 0; x < w; x++) left.remove(p.offset(x, y, z));
            out.add(new Box(p.getX(), p.getY(), p.getZ(), w, h, d));
            if (out.size() >= 128) break;
        }
        return out;
    }

    private static boolean row(Set<BlockPos> set, BlockPos from, int w) {
        for (int x = 0; x < w; x++) if (!set.contains(from.offset(x, 0, 0))) return false;
        return true;
    }

    private static boolean slab(Set<BlockPos> set, BlockPos from, int w, int d) {
        for (int z = 0; z < d; z++) if (!row(set, from.offset(0, 0, z), w)) return false;
        return true;
    }

    private static String key(Box b) {
        return b.x + "," + b.z + "," + b.w + "," + b.d;
    }

    public static void tick(Minecraft client) {
        if (client.level == null || client.isPaused()) return;
        if (builtVersion != ClientCells.version) {
            builtVersion = ClientCells.version;
            boxes = build();
            Set<String> alive = new HashSet<>();
            for (Box b : boxes) alive.add(key(b));
            SPRINGS.keySet().retainAll(alive);
        }
        for (Box b : boxes) {
            Spring s = SPRINGS.get(key(b));
            if (s == null) {
                s = new Spring();
                s.lastY = b.y;
                s.v = 0.09f; // "ploft" ao aparecer
                SPRINGS.put(key(b), s);
            }
            s.previous = s.s;
            if (b.y < s.lastY) { // caindo: estica para cima
                s.falling = true;
                s.still = 0;
                s.v += (-0.14f - s.s) * 0.2f;
            } else if (s.falling && ++s.still > 3) { // bateu no chão: amassa
                s.falling = false;
                s.v = 0.17f;
            }
            s.lastY = b.y;
            AABB around = new AABB(b.x / 16.0, b.y / 16.0, b.z / 16.0,
                    (b.x + b.w) / 16.0, (b.y + b.h) / 16.0, (b.z + b.d) / 16.0).inflate(0.1);
            for (Entity e : client.level.getEntities((Entity) null, around, e -> true)) {
                Vec3 move = new Vec3(e.getX() - e.xo, e.getY() - e.yo, e.getZ() - e.zo);
                if (move.lengthSqr() > 0.001) s.v += (float) Math.min(0.04, move.length() * 0.15);
            }
            if (!s.falling) s.v -= s.s * 0.22f;
            s.v *= 0.9f;
            s.s = Math.max(-0.3f, Math.min(0.35f, s.s + s.v));
        }
    }

    static void render(WorldRenderContext context, VertexConsumer out) {
        Vec3 camera = context.camera().getPosition();
        float partial = context.tickCounter().getGameTimeDeltaPartialTick(false);
        PoseStack stack = context.matrixStack();
        TextureAtlasSprite sprite = MicroRenderer.sprite("slime_block");
        for (Box b : boxes) {
            double x = b.x / 16.0, y = b.y / 16.0, z = b.z / 16.0;
            if (camera.distanceToSqr(x, y, z) > 64 * 64) continue;
            if (!Visibility.visible(context.world(), BlockPos.containing(x + b.w / 32.0, y + b.h / 32.0, z + b.d / 32.0), camera)) continue;
            Spring s = SPRINGS.get(key(b));
            float squash = s == null ? 0 : s.previous + (s.s - s.previous) * partial;
            int light = LevelRenderer.getLightColor(context.world(), BlockPos.containing(x, y + b.h / 16.0, z));
            stack.pushPose();
            // A base fica parada no chão; o volume se mantém (achata e alarga).
            stack.translate(x + b.w / 32.0 - camera.x, y - camera.y, z + b.d / 32.0 - camera.z);
            stack.scale(1 + squash * 0.55f, 1 - squash, 1 + squash * 0.55f);
            rounded(out, stack.last(), sprite, b.w / 16f, b.h / 16f, b.d / 16f, light);
            stack.popPose();
        }
    }

    private static void rounded(VertexConsumer out, PoseStack.Pose pose, TextureAtlasSprite sprite,
                                float w, float h, float d, int light) {
        float[] half = {w / 2, h / 2, d / 2};
        float radius = Math.min(0.22f, Math.min(half[0], Math.min(half[1], half[2])) * 0.9f);
        for (int face = 0; face < 6; face++) {
            int a = face / 2, ua = (a + 1) % 3, va = (a + 2) % 3;
            float sign = face % 2 == 0 ? -1 : 1;
            int nu = Math.max(2, (int) Math.ceil(half[ua] * 16)), nv = Math.max(2, (int) Math.ceil(half[va] * 16));
            nu = Math.min(nu, 24);
            nv = Math.min(nv, 24);
            for (int i = 0; i < nu; i++) {
                for (int j = 0; j < nv; j++) {
                    int[][] q = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j + 1}};
                    for (int k = 0; k < 4; k++) {
                        int[] c = q[sign > 0 ? k : 3 - k];
                        float[] p = new float[3];
                        p[a] = sign * half[a];
                        p[ua] = -half[ua] + 2 * half[ua] * c[0] / nu;
                        p[va] = -half[va] + 2 * half[va] * c[1] / nv;
                        float[] inner = new float[3], n = new float[3];
                        float len = 0;
                        for (int m = 0; m < 3; m++) {
                            inner[m] = Math.max(-half[m] + radius, Math.min(half[m] - radius, p[m]));
                            n[m] = p[m] - inner[m];
                            len += n[m] * n[m];
                        }
                        len = (float) Math.sqrt(len);
                        for (int m = 0; m < 3; m++) {
                            n[m] /= len;
                            p[m] = inner[m] + n[m] * radius;
                        }
                        float u = (c[0] == i ? 0f : 1f), v = (c[1] == j ? 0f : 1f);
                        out.addVertex(pose.pose(), p[0], p[1] + half[1], p[2])
                                .setColor(255, 255, 255, 235)
                                .setUv(sprite.getU((i + u) / nu), sprite.getV((j + v) / nv))
                                .setOverlay(OverlayTexture.NO_OVERLAY)
                                .setLight(light)
                                .setNormal(pose, n[0], n[1], n[2]);
                    }
                }
            }
        }
    }
}
