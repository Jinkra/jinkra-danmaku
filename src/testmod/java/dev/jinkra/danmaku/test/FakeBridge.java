package dev.jinkra.danmaku.test;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

/** 测试用的最小 WebSocket 服务端，按 BarrageGrab 的推送格式向已连接的客户端广播 JSON 文本。仅监听 127.0.0.1。 */
final class FakeBridge implements AutoCloseable {
    private final ServerSocket server;
    private final List<OutputStream> clients = new CopyOnWriteArrayList<>();
    private final List<Socket> sockets = new CopyOnWriteArrayList<>();
    private final ExecutorService executor = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r, "FakeBridge"); t.setDaemon(true); return t; });

    FakeBridge(int port) throws IOException {
        server = new ServerSocket(port, 4, InetAddress.getLoopbackAddress());
        executor.execute(this::acceptLoop);
    }
    int port() { return server.getLocalPort(); }
    int clients() { return clients.size(); }

    private void acceptLoop() {
        while (!server.isClosed()) {
            try {
                Socket socket = server.accept();
                sockets.add(socket);
                executor.execute(() -> handshake(socket));
            } catch (IOException e) { return; }
        }
    }
    private void handshake(Socket socket) {
        try {
            BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.ISO_8859_1));
            String key = null, line;
            while ((line = reader.readLine()) != null && !line.isEmpty())
                if (line.toLowerCase(Locale.ROOT).startsWith("sec-websocket-key:")) key = line.substring(18).trim();
            if (key == null) { socket.close(); return; }
            String accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
                .digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.ISO_8859_1)));
            OutputStream out = socket.getOutputStream();
            out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + accept + "\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
            out.flush();
            clients.add(out);
        } catch (Exception e) { try { socket.close(); } catch (IOException ignored) { } }
    }
    /** 广播一条文本帧（服务端帧不加掩码）。 */
    synchronized void send(String text) {
        byte[] payload = text.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream frame = new ByteArrayOutputStream();
        frame.write(0x81);
        if (payload.length < 126) frame.write(payload.length);
        else if (payload.length < 65536) { frame.write(126); frame.write(payload.length >> 8); frame.write(payload.length & 0xFF); }
        else { frame.write(127); for (int i = 7; i >= 0; i--) frame.write((int) ((long) payload.length >> (8 * i)) & 0xFF); }
        frame.writeBytes(payload);
        for (OutputStream client : clients) {
            try { client.write(frame.toByteArray()); client.flush(); } catch (IOException e) { clients.remove(client); }
        }
    }
    @Override public void close() {
        try { server.close(); } catch (IOException ignored) { }
        // 模拟抓取工具退出：同时断开已建立的连接。
        for (Socket socket : sockets) { try { socket.close(); } catch (IOException ignored) { } }
        clients.clear();
        executor.shutdownNow();
    }
}
