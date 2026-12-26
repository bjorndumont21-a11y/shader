package mariolink;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/** Minimal WebSocket server (pure JDK). The Mario 64 app connects here and exchanges 11-float packets. */
public class MarioBridge {
    public interface Listener { void onPacket(float[] p); }

    private final int port;
    private final Listener listener;
    private ServerSocket server;
    private final List<Client> clients = new CopyOnWriteArrayList<>();
    public volatile boolean running;

    public MarioBridge(int port, Listener l) { this.port = port; this.listener = l; }

    public void start() throws IOException {
        server = new ServerSocket(port);
        running = true;
        Thread t = new Thread(() -> {
            while (running) {
                try {
                    Socket s = server.accept();
                    s.setTcpNoDelay(true);
                    Client c = new Client(s);
                    Thread ct = new Thread(c, "MarioLink-client");
                    ct.setDaemon(true);
                    ct.start();
                } catch (IOException e) { if (running) e.printStackTrace(); }
            }
        }, "MarioLink-accept");
        t.setDaemon(true);
        t.start();
    }

    public void stop() { running = false; try { server.close(); } catch (Exception e) {} for (Client c : clients) c.close(); }

    public int clientCount() { return clients.size(); }

    public void send(float[] p) {
        ByteBuffer b = ByteBuffer.allocate(p.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float f : p) b.putFloat(f);
        byte[] data = b.array();
        for (Client c : clients) c.sendBinary(data);
    }

    private class Client implements Runnable {
        final Socket s; final InputStream in; final OutputStream out; volatile boolean open;
        Client(Socket s) throws IOException { this.s = s; in = new BufferedInputStream(s.getInputStream()); out = s.getOutputStream(); }

        public void run() {
            try {
                if (!handshake()) { close(); return; }
                open = true; clients.add(this);
                // tell the app which player id we are (host = 0)
                sendText("{\"hello\":1}");
                while (open) {
                    int b0 = in.read(); if (b0 < 0) break;
                    int b1 = in.read(); if (b1 < 0) break;
                    int op = b0 & 0x0F; boolean masked = (b1 & 0x80) != 0; long len = b1 & 0x7F;
                    if (len == 126) len = (in.read() << 8) | in.read();
                    else if (len == 127) { len = 0; for (int i = 0; i < 8; i++) len = (len << 8) | in.read(); }
                    if (len > (1 << 20)) break;
                    byte[] mask = new byte[4];
                    if (masked) readFully(mask);
                    byte[] d = new byte[(int) len]; readFully(d);
                    if (masked) for (int i = 0; i < d.length; i++) d[i] ^= mask[i & 3];
                    if (op == 8) break;
                    if (op == 9) { sendFrame(0xA, d); continue; }
                    if (op == 2 && d.length >= 44) {
                        ByteBuffer bb = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
                        float[] p = new float[11];
                        for (int i = 0; i < 11; i++) p[i] = bb.getFloat();
                        if (listener != null) listener.onPacket(p);
                    }
                }
            } catch (Exception e) { /* disconnected */ }
            close();
        }

        void readFully(byte[] b) throws IOException {
            int o = 0; while (o < b.length) { int r = in.read(b, o, b.length - o); if (r < 0) throw new EOFException(); o += r; }
        }

        boolean handshake() throws Exception {
            BufferedReader r = new BufferedReader(new InputStreamReader(in, "ISO-8859-1"));
            // NOTE: BufferedReader may read ahead, but the client sends nothing until it gets our reply.
            String line, key = null;
            while ((line = r.readLine()) != null && !line.isEmpty()) {
                if (line.toLowerCase(Locale.ROOT).startsWith("sec-websocket-key:")) key = line.substring(18).trim();
            }
            if (key == null) return false;
            String acc = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes("ISO-8859-1")));
            String resp = "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + acc + "\r\n\r\n";
            out.write(resp.getBytes("ISO-8859-1")); out.flush();
            return true;
        }

        synchronized void sendFrame(int op, byte[] d) throws IOException {
            ByteArrayOutputStream f = new ByteArrayOutputStream();
            f.write(0x80 | op);
            if (d.length < 126) f.write(d.length);
            else if (d.length < 65536) { f.write(126); f.write(d.length >> 8); f.write(d.length & 255); }
            else { f.write(127); for (int i = 7; i >= 0; i--) f.write((int) (((long) d.length >> (8 * i)) & 255)); }
            f.write(d);
            out.write(f.toByteArray()); out.flush();
        }
        void sendBinary(byte[] d) { try { sendFrame(2, d); } catch (Exception e) { close(); } }
        void sendText(String t) { try { sendFrame(1, t.getBytes("UTF-8")); } catch (Exception e) { close(); } }
        void close() { open = false; clients.remove(this); try { s.close(); } catch (Exception e) {} }
    }

    /** Local IPv4 addresses to show the user. */
    public static List<String> localAddresses() {
        List<String> r = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses()))
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) r.add(a.getHostAddress());
            }
        } catch (Exception e) {}
        return r;
    }
}
