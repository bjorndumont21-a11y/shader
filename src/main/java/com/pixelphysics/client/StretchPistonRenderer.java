package com.pixelphysics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.pixelphysics.piston.StretchPistonBlock;
import com.pixelphysics.piston.StretchPistonBlockEntity;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Blocks;

/** Desenha a haste como uma peça contínua que estica, mais a cabeça na ponta. */
public class StretchPistonRenderer implements BlockEntityRenderer<StretchPistonBlockEntity> {
    @Override
    public void render(StretchPistonBlockEntity be, float partialTick, PoseStack stack,
                       MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null || !(be.getBlockState().getBlock() instanceof StretchPistonBlock block)) return;
        Direction facing = be.getBlockState().getValue(StretchPistonBlock.FACING);
        float length = be.visualLength(partialTick);
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));

        stack.pushPose();
        stack.translate(0.5f, 0.5f, 0.5f);
        stack.mulPose(facing.getRotation()); // gira o eixo +Y para a direção do pistão
        stack.translate(-0.5f, -0.5f, -0.5f);

        // Haste: um trecho por bloco apenas para a textura repetir e a luz variar; sem emendas.
        TextureAtlasSprite wood = MicroRenderer.sprite("oak_planks");
        float start = 0.75f, end = 0.75f + length;
        for (float y = start; y < end - 0.0001f; y += 1f) {
            float top = Math.min(y + 1f, end);
            int l = lightAt(be, facing, (y + top) / 2);
            box(out, stack.last(), wood, wood, 0.375f, y, 0.375f, 0.625f, top, 0.625f, l, false);
        }

        TextureAtlasSprite side = MicroRenderer.sprite("oak_planks");
        TextureAtlasSprite face = MicroRenderer.sprite(block.sticky ? "piston_top_sticky" : "piston_top");
        box(out, stack.last(), side, face, 0f, end, 0f, 1f, end + 0.25f, 1f, lightAt(be, facing, end + 0.2f), true);
        // Fio de slime da cabeça até o bloco preso: afina no meio quanto mais estica.
        int goo = be.goo();
        float tip = length + 1f, gap = goo - tip;
        if (goo > 0 && gap > 0.02f
                && be.getLevel().getBlockState(be.getBlockPos().relative(facing, goo)).is(Blocks.SLIME_BLOCK)) {
            TextureAtlasSprite slime = MicroRenderer.sprite("slime_block");
            int parts = Math.max(2, (int) Math.ceil(gap * 3));
            for (int i = 0; i < parts; i++) {
                float mid = (i + 0.5f) / parts;
                float thin = (float) (Math.sin(mid * Math.PI) * Math.min(0.8, gap / 10));
                float half = 0.45f * (1 - thin);
                float y0 = tip + gap * i / parts, y1 = tip + gap * (i + 1) / parts;
                box(out, stack.last(), slime, slime, 0.5f - half, y0, 0.5f - half, 0.5f + half, y1, 0.5f + half,
                        lightAt(be, facing, y0), true);
            }
        }
        stack.popPose();
    }

    private static int lightAt(StretchPistonBlockEntity be, Direction facing, float along) {
        BlockPos p = be.getBlockPos().relative(facing, Math.max(1, (int) along));
        return LevelRenderer.getLightColor(be.getLevel(), p);
    }

    private static void box(VertexConsumer out, PoseStack.Pose pose, TextureAtlasSprite side, TextureAtlasSprite top,
                            float x0, float y0, float z0, float x1, float y1, float z1, int light, boolean caps) {
        float h = y1 - y0, w = x1 - x0, d = z1 - z0;
        quad(out, pose, side, light, 0, 0, -1, w, h, x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0);
        quad(out, pose, side, light, 0, 0, 1, w, h, x1, y1, z1, x0, y1, z1, x0, y0, z1, x1, y0, z1);
        quad(out, pose, side, light, -1, 0, 0, d, h, x0, y1, z1, x0, y1, z0, x0, y0, z0, x0, y0, z1);
        quad(out, pose, side, light, 1, 0, 0, d, h, x1, y1, z0, x1, y1, z1, x1, y0, z1, x1, y0, z0);
        if (!caps) return;
        quad(out, pose, top, light, 0, 1, 0, w, d, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
        quad(out, pose, side, light, 0, -1, 0, w, d, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
    }

    private static void quad(VertexConsumer out, PoseStack.Pose pose, TextureAtlasSprite sprite, int light,
                             float nx, float ny, float nz, float uMax, float vMax, float... p) {
        float[] u = {0, uMax, uMax, 0};
        float[] v = {0, 0, vMax, vMax};
        for (int i = 0; i < 4; i++) {
            out.addVertex(pose.pose(), p[i * 3], p[i * 3 + 1], p[i * 3 + 2])
                    .setColor(255, 255, 255, 255)
                    .setUv(sprite.getU(u[i]), sprite.getV(v[i]))
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light)
                    .setNormal(pose, nx, ny, nz);
        }
    }

    @Override
    public boolean shouldRenderOffScreen(StretchPistonBlockEntity be) {
        return true; // a haste pode aparecer mesmo com a base fora da tela
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}
