package com.pixelphysics.net;

import com.pixelphysics.PixelPhysicsMod;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class Payloads {
    /** Conteúdo de um bloco, comprimido. Array vazio = remover. */
    public record CellData(long pos, byte[] data) implements CustomPacketPayload {
        public static final Type<CellData> TYPE = new Type<>(PixelPhysicsMod.id("cell"));
        public static final StreamCodec<ByteBuf, CellData> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, CellData::pos,
                ByteBufCodecs.BYTE_ARRAY, CellData::data,
                CellData::new);

        @Override
        public Type<CellData> type() {
            return TYPE;
        }
    }

    /** Apaga tudo no cliente (entrada no mundo ou troca de dimensão). */
    public record Reset(int unused) implements CustomPacketPayload {
        public static final Type<Reset> TYPE = new Type<>(PixelPhysicsMod.id("reset"));
        public static final StreamCodec<ByteBuf, Reset> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, Reset::unused, Reset::new);

        @Override
        public Type<Reset> type() {
            return TYPE;
        }
    }

    private Payloads() {}

    public static void register() {
        PayloadTypeRegistry.playS2C().register(CellData.TYPE, CellData.CODEC);
        PayloadTypeRegistry.playS2C().register(Reset.TYPE, Reset.CODEC);
    }
}
