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

/** Desenha os micro-voxels com VertexConsumer comum: sem compute shader, sem SSBO. */
public final class MicroRenderer {
    private static final double MAX_DIST_SQ = 64 * 64;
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
        // Primeiro os sólidos, depois a água translúcida.
        for (int pass = 0; pass < 2; pass++) {
            RenderType type = pass == 0
                    ? RenderType.entitySolid(InventoryMenu.BLOCK_ATLAS)
                    : RenderType.entityTranslucentCull(InventoryMenu.BLOCK_ATLAS);
            VertexConsumer out = consumers.getBuffer(type);
            for (ClientCells.Cell cell : ClientCells.CELLS.values()) {
                BlockPos p = cell.pos;
                if (camera.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5) > MAX_DIST_SQ) continue;
                if (context.frustum() != null && !context.frustum().isVisible(new AABB(p))) continue;
                if (cell.mesh == null) cell.mesh = GreedyMesher.mesh((x, y, z) -> sample(level, cell, x, y, z));

                stack.pushPose();
                stack.translate(p.getX() - camera.x, p.getY() - camera.y, p.getZ() - camera.z);
                int light = LevelRenderer.getLightColor(level, p);
                int water = BiomeColors.getAverageWaterColor(level, p);
                for (GreedyMesher.Quad q : cell.mesh) {
                    if ((q.mat() == Mat.WATER || q.mat() == Mat.SLIME) != (pass == 1)) continue;
                    int color = q.mat() == Mat.WATER ? water : 0xFFFFFF;
                    emit(out, stack.last(), p, time, q, color, q.mat() == Mat.LAVA ? LightTexture.FULL_BRIGHT : light);
                }
                stack.popPose();
            }
        }
    }

    private static byte sample(ClientLevel level, ClientCells.Cell cell, int x, int y, int z) {
        if (x >= 0 && x < 16 && y >= 0 && y < 16 && z >= 0 && z < 16) return cell.data[VoxelGrid.index(x, y, z)];
        BlockPos n = cell.pos.offset(x >> 4, y >> 4, z >> 4);
        ClientCells.Cell other = ClientCells.CELLS.get(n.asLong());
        byte m = other == null ? Mat.AIR : other.data[VoxelGrid.index(x & 15, y & 15, z & 15)];
        if (m == Mat.AIR && level.getBlockState(n).isSolidRender(level, n)) return Mat.WORLD;
        return m;
    }

    private static void emit(VertexConsumer out, PoseStack.Pose pose, BlockPos pos, double time, GreedyMesher.Quad q, int color, int light) {
        int a = q.face() / 2, ua = (a + 1) % 3, va = (a + 2) % 3;
        boolean positive = q.face() % 2 == 1;
        TextureAtlasSprite sprite = sprite(TEXTURES[q.mat()]);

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
            float wx = 0, wz = 0;
            if (q.mat() == Mat.SLIME) { // tremida de gelatina, maior no alto
                double wave = time * 0.35 + (pos.getX() + pos.getZ()) * 0.7;
                wx = (float) Math.sin(wave) * 0.035f * p[1];
                wz = (float) Math.cos(wave * 0.8) * 0.035f * p[1];
            }
            out.addVertex(pose.pose(), p[0] + wx, p[1], p[2] + wz)
                    .setColor((color >> 16) & 255, (color >> 8) & 255, color & 255, 255)
                    .setUv(sprite.getU(tu), sprite.getV(tv))
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light)
                    .setNormal(pose, normal[0], normal[1], normal[2]);
        }
    }
}
