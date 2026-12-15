package dev.jinkra.danmaku.net;

import com.google.gson.*;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.*;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.function.BooleanSupplier;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.LoggerFactory;

/** 匿名、只读连接：仅发送认证(op7)和心跳(op2)，从不发送直播弹幕。 */
public final class BilibiliConnection implements dev.jinkra.danmaku.platform.LiveConnection {
    private static final String API = "https://api.live.bilibili.com";
    private final ScheduledExecutorService executor = Executors.newScheduledThreadPool(2, r -> {
        Thread thread = new Thread(r, "Jinkra-Danmaku"); thread.setDaemon(true); return thread;
    });
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final BiConsumer<JsonObject, Long> messages;
    private final BiConsumer<String, Integer> notice;
    private volatile String status = "断开";
    private long generation;
    private WebSocket socket;
    private ScheduledFuture<?> heartbeat, watchdog;
    private long lastHeartbeat;
    private boolean active, authenticated, closed;
    private Supplier<BilibiliAccount.Credentials> credentials = () -> new BilibiliAccount.Credentials("", 0, "");
    private BooleanSupplier reconnect = () -> false;
    private String requestedRoom = "";
    private long currentRoomId;
    private int retries;
    private ScheduledFuture<?> retryTask;
    private final AtomicLong events = new AtomicLong(), gifts = new AtomicLong(), heartbeats = new AtomicLong(), malformed = new AtomicLong();
    public void configure(Supplier<BilibiliAccount.Credentials> credentials, BooleanSupplier reconnect) {
        this.credentials = credentials; this.reconnect = reconnect;
    }
    @Override public String diagnostics() { return "事件 " + events.get() + " / 礼物 " + gifts.get() + " / 心跳 " + heartbeats.get() + " / 异常 " + malformed.get(); }

    public BilibiliConnection(BiConsumer<JsonObject, Long> messages, BiConsumer<String, Integer> notice) {
        this.messages = messages; this.notice = notice;
    }
    @Override public String status() { return status; }
    @Override public synchronized void connect(String roomId) {
        retries = 0;
        start(roomId);
    }
    private synchronized void start(String roomId) {
        if (closed) return;
        if (!roomId.matches("[1-9][0-9]{0,17}")) { notice.accept("请输入有效的正整数房间号", 0xFF5555); return; }
        stop();
        requestedRoom = roomId;
        events.set(0); heartbeats.set(0); malformed.set(0);
        long session = ++generation;
        active = true; status = "连接中…";
        watchdog = executor.schedule(() -> fail(session, "连接或认证超时"), 35, TimeUnit.SECONDS);
        executor.execute(() -> initialize(session, roomId));
    }
    @Override public synchronized void disconnect() {
        boolean wasActive = active;
        ++generation; stop(); status = "断开";
        if (wasActive) notice.accept("【直播间连接已断开】", 0xAAAAAA);
    }
    private synchronized boolean current(long session) { return !closed && active && generation == session; }

    private void initialize(long session, String input) {
        try {
            BilibiliAccount.Credentials login = credentials.get();
            String sessionCookie = login.cookie();
            String buvid = login.buvid();
            if (buvid.isBlank()) {
                JsonObject fingerprint = request("https://api.bilibili.com/x/frontend/finger/spi", sessionCookie).getAsJsonObject("data");
                buvid = fingerprint.get("b_3").getAsString();
            }
            if (!current(session)) return;
            if (!buvid.matches("[A-Za-z0-9_-]{1,128}")) throw new IllegalStateException("设备标识无效");
            sessionCookie = login.cookie() + (login.cookie().isEmpty() ? "" : "; ") + "buvid3=" + buvid;
            JsonObject room = get("/room/v1/Room/room_init?id=" + input, sessionCookie);
            long roomId = room.get("room_id").getAsLong();
            currentRoomId = roomId;
            long anchorUid = room.get("uid").getAsLong();
            if (!current(session)) return;
            JsonObject nav = request("https://api.bilibili.com/x/web-interface/nav", sessionCookie);
            // Anonymous nav can return code -101 while still supplying public WBI keys.
            JsonObject navData = nav.getAsJsonObject("data");
            if (navData == null || !navData.has("wbi_img")) throw new IllegalStateException("无法获取匿名WBI签名信息");
            JsonObject keys = navData.getAsJsonObject("wbi_img");
            String query = WbiSigner.sign(roomId, java.time.Instant.now().getEpochSecond(),
                keys.get("img_url").getAsString(), keys.get("sub_url").getAsString());
            if (!current(session)) return;
            JsonObject info = get("/xlive/web-room/v1/index/getDanmuInfo?" + query, sessionCookie);
            String token = info.get("token").getAsString();
            JsonArray hosts = info.getAsJsonArray("host_list");
            if (token.isBlank() || hosts == null || hosts.isEmpty()) throw new IllegalStateException("官方接口未提供弹幕节点");
            JsonObject auth = new JsonObject();
            auth.addProperty("uid", login.uid()); auth.addProperty("roomid", roomId);
            auth.addProperty("buvid", buvid);
            auth.addProperty("protover", 3); auth.addProperty("platform", "web");
            auth.addProperty("type", 2); auth.addProperty("key", token);
            // 节点只取自官方返回，且限制域名，避免将认证信息发往任意主机。
            Exception last = null;
            for (JsonElement element : hosts) {
                if (!current(session)) return;
                JsonObject host = element.getAsJsonObject();
                String name = host.get("host").getAsString();
                int port = host.get("wss_port").getAsInt();
                if (!name.matches("[A-Za-z0-9.-]+\\.chat\\.bilibili\\.com") || port < 1 || port > 65535) continue;
                try {
                    WebSocket connected = http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10))
                        .header("Origin", "https://live.bilibili.com")
                        .buildAsync(URI.create("wss://" + name + ":" + port + "/sub"), new Listener(session, anchorUid, auth.toString())).join();
                    if (!current(session)) connected.abort();
                    return;
                } catch (CompletionException e) { last = e; }
            }
            throw new IllegalStateException("无法连接官方弹幕节点", last);
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            fail(session, safeError(e));
        }
    }

    private JsonObject get(String path, String sessionCookie) throws Exception {
        JsonObject root = request(API + path, sessionCookie);
        int code = root.get("code").getAsInt();
        if (code != 0) throw new IllegalStateException("B站官方接口返回 " + code + "，匿名访问可能受限，请稍后重连");
        return root.getAsJsonObject("data");
    }
    private JsonObject request(String url, String sessionCookie) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(12))
            .header("User-Agent", "Mozilla/5.0 JinkraDanmaku/1.0")
            .header("Referer", "https://live.bilibili.com/");
        if (!sessionCookie.isEmpty()) builder.header("Cookie", sessionCookie);
        HttpRequest request = builder.GET().build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) throw new IllegalStateException("官方接口 HTTP " + response.statusCode());
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }
    private static String safeError(Exception error) {
        if (error instanceof IllegalStateException && error.getMessage() != null) return error.getMessage();
        return "网络或数据异常（" + error.getClass().getSimpleName() + "），请稍后重连";
    }
    private synchronized void fail(long session, String reason) {
        if (!current(session)) return;
        ++generation; stop(); status = "断开：" + reason;
        notice.accept("【直播间连接已断开】" + reason, 0xFF5555);
        if (reconnect.getAsBoolean() && retries < 5 && !closed) {
            int delay = Math.min(60, 5 << retries++);
            long expected = generation;
            status += "（" + delay + "秒后重连 " + retries + "/5）";
            retryTask = executor.schedule(() -> {
                synchronized (BilibiliConnection.this) {
                    if (generation == expected && !closed && reconnect.getAsBoolean()) start(requestedRoom);
                }
            }, delay, TimeUnit.SECONDS);
        }
    }
    private void stop() {
        if (retryTask != null) { retryTask.cancel(false); retryTask = null; }
        active = false; authenticated = false;
        if (heartbeat != null) { heartbeat.cancel(false); heartbeat = null; }
        if (watchdog != null) { watchdog.cancel(false); watchdog = null; }
        if (socket != null) { socket.abort(); socket = null; }
    }
    private synchronized void opened(long session, WebSocket ws, String auth) {
        if (!current(session)) { ws.abort(); return; }
        socket = ws;
        send(session, 7, auth.getBytes(StandardCharsets.UTF_8));
    }
    private synchronized void send(long session, int operation, byte[] bytes) {
        if (!current(session) || socket == null) return;
        socket.sendBinary(PacketCodec.encode(operation, bytes), true)
            .whenComplete((ignored, error) -> { if (error != null) fail(session, "发送心跳或认证失败"); });
    }
    private synchronized void packet(long session, long anchor, int operation, byte[] bytes) {
        if (!current(session)) return;
        if (operation == 3) { lastHeartbeat = System.nanoTime(); heartbeats.incrementAndGet(); return; }
        if (operation != 8 && operation != 5) return;
        JsonObject json;
        try { json = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject(); }
        catch (RuntimeException e) { if (operation == 8) fail(session, "认证响应格式错误"); return; }
        if (operation == 8) {
            JsonElement code = json.get("code");
            if (code == null || !code.isJsonPrimitive() || !code.getAsJsonPrimitive().isNumber() || code.getAsInt() != 0) { fail(session, "认证被拒绝，请稍后重连"); return; }
            if (authenticated) return;
            // 认证成功后重置重连计数：否则长时间运行中累计5次断线后将永久不再自动重连。
            authenticated = true; retries = 0; status = "已连接"; lastHeartbeat = System.nanoTime();
            if (watchdog != null) watchdog.cancel(false);
            notice.accept("【Jinkra弹幕姬】已连接直播间", 0x55FF55);
            heartbeat = executor.scheduleAtFixedRate(() -> {
                synchronized (BilibiliConnection.this) {
                    if (!current(session)) return;
                    if (System.nanoTime() - lastHeartbeat > TimeUnit.SECONDS.toNanos(75)) { fail(session, "心跳超时"); return; }
                    send(session, 2, ("{\"roomid\":" + currentRoomId + "}").getBytes(StandardCharsets.UTF_8));
                }
            }, 0, 25, TimeUnit.SECONDS);
        } else if (authenticated) {
            events.incrementAndGet();
            JsonElement cmd = json.get("cmd");
            String command = cmd != null && cmd.isJsonPrimitive() ? cmd.getAsString() : "";
            if (command.contains("GIFT") || command.equals("COMBO_SEND")) gifts.incrementAndGet();
            try { messages.accept(json, anchor); }
            catch (RuntimeException e) { malformed.incrementAndGet(); }
        }
    }
    @Override public synchronized void close() { ++generation; stop(); closed = true; status = "断开"; executor.shutdownNow(); }

    private final class Listener implements WebSocket.Listener {
        private final long session, anchor;
        private final String auth;
        private final ByteArrayOutputStream fragments = new ByteArrayOutputStream();
        Listener(long session, long anchor, String auth) { this.session = session; this.anchor = anchor; this.auth = auth; }
        @Override public void onOpen(WebSocket ws) { opened(session, ws, auth); ws.request(1); }
        @Override public CompletionStage<?> onBinary(WebSocket ws, ByteBuffer data, boolean last) {
            try {
                if (!current(session)) { ws.abort(); return CompletableFuture.completedFuture(null); }
                if (fragments.size() + data.remaining() > PacketCodec.MAX_BYTES) throw new IllegalStateException("WebSocket数据过大");
                byte[] chunk = new byte[data.remaining()]; data.get(chunk); fragments.writeBytes(chunk);
                if (last) {
                    byte[] payload = fragments.toByteArray(); fragments.reset();
                    PacketCodec.decode(payload, (op, body) -> packet(session, anchor, op, body));
                }
            } catch (Exception e) {
                fragments.reset(); malformed.incrementAndGet();
                LoggerFactory.getLogger("JinkraDanmaku").warn("丢弃异常弹幕帧: {}", e.getClass().getSimpleName());
                if (malformed.get() >= 5) fail(session, "协议异常累计达到5次，请重连");
            }
            ws.request(1); return CompletableFuture.completedFuture(null);
        }
        @Override public CompletionStage<?> onClose(WebSocket ws, int code, String reason) { fail(session, "远端关闭连接（" + code + "）"); return CompletableFuture.completedFuture(null); }
        @Override public void onError(WebSocket ws, Throwable error) { fail(session, "WebSocket网络异常，请稍后重连"); }
    }
}
