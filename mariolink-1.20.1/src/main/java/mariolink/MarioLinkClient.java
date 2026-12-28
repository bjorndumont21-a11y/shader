package mariolink;

import com.mojang.authlib.GameProfile;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;

/**
 * MarioLink: opens a bridge (port 25566) that the Super Mario 64 phone app connects to.
 * Mario shows up in your world as a player named "Mario"; you show up in Mario's world.
 * Scale: 1 block = 90 Mario units. The two worlds are aligned where you meet (first packet / level change).
 */
public class MarioLinkClient implements ClientModInitializer {
    public static final int PORT = 25566;
    private static final float SCALE = 90f;
    private static final UUID MARIO_UUID = UUID.fromString("6d61726f-6c69-6e6b-8000-000000000001");

    private MarioBridge bridge;
    private volatile float[] fromMario;      // latest packet from the app
    private volatile long fromMarioAt;
    private RemotePlayer marioEntity;
    private String key = "";
    private double[] mcBase, marBase;
    private int seq;
    private double lx, lz;
    private boolean announced;
    private int stable;
    private float lastMarY;
    private double lastMyY;

    @Override
    public void onInitializeClient() {
        bridge = new MarioBridge(PORT, p -> { fromMario = p; fromMarioAt = System.currentTimeMillis(); });
        try { bridge.start(); } catch (Exception e) { e.printStackTrace(); }

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> announced = false);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> { marioEntity = null; mcBase = null; announced = false; });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft mc) {
        LocalPlayer me = mc.player;
        ClientLevel world = mc.level;
        if (me == null || world == null) return;

        if (!announced) {
            announced = true;
            List<String> ips = MarioBridge.localAddresses();
            String ip = ips.isEmpty() ? "IP-do-PC" : ips.get(0);
            mc.gui.getChat().addMessage(Component.literal("[MarioLink] No app do Mario 64 > ONLINE > Minecraft Java, digite: " + ip + ":" + PORT));
        }

        // 1) send our position to Mario (host id 0, level -1 = "Minecraft world")
        double dx = me.getX() - lx, dz = me.getZ() - lz; lx = me.getX(); lz = me.getZ();
        float speed = (float) (Math.sqrt(dx * dx + dz * dz) * 20.0);
        float[] out = new float[11];
        out[0] = 0; out[1] = ++seq; out[2] = -1; out[3] = 0;
        out[4] = (float) me.getX(); out[5] = (float) me.getY(); out[6] = (float) me.getZ();
        out[7] = me.getYRot(); out[8] = speed; out[9] = 0; out[10] = 0;
        if (bridge.clientCount() > 0) bridge.send(out);

        // 2) show Mario in our world
        float[] p = fromMario;
        boolean fresh = p != null && System.currentTimeMillis() - fromMarioAt < 3000;
        if (!fresh) {
            if (marioEntity != null) { marioEntity.discard(); marioEntity = null; }
            return;
        }
        String k = (int) p[2] + ":" + (int) p[3];
        if (mcBase == null || !k.equals(key)) {
            key = k;
            mcBase = new double[] { me.getX(), me.getY(), me.getZ() };
            marBase = new double[] { p[4], p[5], p[6] };
        }
        // re-align heights when Mario has been standing still (he may have landed after falling into the level)
        if (Math.abs(p[5] - lastMarY) < 3f && Math.abs(me.getY() - lastMyY) < 0.05) stable++; else stable = 0;
        lastMarY = p[5]; lastMyY = me.getY();
        if (stable == 15) { mcBase[1] = me.getY(); marBase[1] = p[5]; }
        double x = mcBase[0] + (p[4] - marBase[0]) / SCALE;
        double y = mcBase[1] + (p[5] - marBase[1]) / SCALE;
        double z = mcBase[2] + (p[6] - marBase[2]) / SCALE;
        float yaw = -((short) p[7]) * 360f / 65536f;

        if (marioEntity == null || marioEntity.isRemoved() || marioEntity.level() != world) {
            marioEntity = new RemotePlayer(world, new GameProfile(MARIO_UUID, "Mario"));
            marioEntity.moveTo(x, y, z, yaw, 0f);
            marioEntity.setId(-424242);
            world.addPlayer(-424242, marioEntity);
        }
        marioEntity.moveTo(x, y, z, yaw, 0f);
        marioEntity.setYHeadRot(yaw);
        marioEntity.yBodyRot = yaw;
        marioEntity.setYRot(yaw);
        marioEntity.setPose(net.minecraft.world.entity.Pose.STANDING);
    }
}
