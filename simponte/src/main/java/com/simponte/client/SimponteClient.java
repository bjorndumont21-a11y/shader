package com.simponte.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public class SimponteClient implements ClientModInitializer {
    // O IP do PC do seu amigo fica em .minecraft/config/simponte.txt
    private static final String IP_PADRAO = "192.168.0.10";
    private static final int PORTA = 5055;
    private int ticks;

    @Override
    public void onInitializeClient() {
        try {
            DatagramSocket socket = new DatagramSocket();
            InetAddress destino = InetAddress.getByName(lerIp());
            ClientTickEvents.END_CLIENT_TICK.register(mc -> {
                if (mc.player == null || ++ticks % 10 != 0) return; // 2 vezes por segundo
                String msg = String.format(Locale.ROOT, "%.2f;%.2f;%.2f;%.1f",
                        mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.getYRot());
                byte[] dados = msg.getBytes(StandardCharsets.UTF_8);
                try {
                    socket.send(new DatagramPacket(dados, dados.length, destino, PORTA));
                } catch (Exception e) {
                    System.err.println("simponte: " + e.getMessage());
                }
            });
        } catch (Exception e) {
            throw new RuntimeException("simponte nao iniciou", e);
        }
    }

    private static String lerIp() throws IOException {
        Path arquivo = FabricLoader.getInstance().getConfigDir().resolve("simponte.txt");
        if (!Files.exists(arquivo)) {
            Files.createDirectories(arquivo.getParent());
            Files.writeString(arquivo, IP_PADRAO);
        }
        return Files.readString(arquivo).trim();
    }
}
