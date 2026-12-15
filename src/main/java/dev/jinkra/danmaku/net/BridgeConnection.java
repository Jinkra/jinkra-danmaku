package dev.jinkra.danmaku.net;

import dev.jinkra.danmaku.BridgeParser;
import dev.jinkra.danmaku.platform.LiveConnection;
import dev.jinkra.danmaku.platform.LivePlatform;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 本地桥接连接：只接收抓取工具推送的 JSON 文本，从不向对方发送任何数据。
 * 断线后按 3/6/12/24/30 秒退避重连（受“自动重连”开关控制），抓取工具晚于游戏启动也能自动连上。
 */
public final class BridgeConnection implements LiveConnection {
    private static final int MAX_MESSAGE = 256 * 1024;
    private final LivePlatform platform;
    private final LivePlatform.Host host;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "Jinkra-Bridge"); thread.setDaemon(true); return thread;
    });
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final AtomicLong events = new AtomicLong(), shown = new AtomicLong(), ignored = new AtomicLong();
    private volatile String status = "断开";
    private long generation;
    private WebSocket socket;
    private ScheduledFuture<?> retryTask;
    private String target = "";
    private int retries;
    private boolean active, closed;

    public BridgeConnection(LivePlatform platform, LivePlatform.Host host) { this.platform = platform; this.host = host; }

    @Override public String status() { return status; }
    @Override public String diagnostics() { return "事件 " + events.get() + " / 显示 " + shown.get() + " / 忽略 " + ignored.get(); }

    @Override public synchronized void connect(String target) {
        if (closed) return;
        String error = platform.validate(target);
        if (error != null) { host.notice(error, 0xFF5555); return; }
        stop();
        this.target = target.trim();
        retries = 0;
        events.set(0); shown.set(0); ignored.set(0);
        active = true;
        open(++generation);
    }
    private synchronized void open(long session) {
        if (!current(session)) return;
        status = "连接中…";
        http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(5))
            .buildAsync(URI.create(target), new Listener(session))
            .whenComplete((ws, error) -> {
                if (error != null) failed(session, "无法连接桥接地址，请确认抓取工具已启动");
                else opened(session, ws);
            });
    }
    private synchronized void opened(long session, WebSocket ws) {
        if (!current(session)) { ws.abort(); return; }
        socket = ws; retries = 0; status = "已连接";
        host.notice("【" + platform.tag() + "】已连接桥接 " + target, 0x55FF55);
    }
    private synchronized void failed(long session, String reason) {
        if (!current(session)) return;
        if (socket != null) { socket.abort(); socket = null; }
        boolean reconnect = host.config().autoReconnect;
        if (!reconnect) {
            active = false; ++generation; status = "断开：" + reason;
            host.notice("【" + platform.tag() + "】" + reason, 0xFF5555);
            return;
        }
        long delay = Math.min(30, 3L << Math.min(retries, 3));
        if (retries == 0) host.notice("【" + platform.tag() + "】" + reason + "，将自动重试", 0xFFAA00);
        retries++;
        status = "等待桥接：" + reason + "（" + delay + "秒后重试）";
        retryTask = executor.schedule(() -> open(session), delay, TimeUnit.SECONDS);
    }
    private synchronized boolean current(long session) { return !closed && active && generation == session; }

    @Override public synchronized void disconnect() {
        boolean was = active;
        ++generation; stop(); status = "断开";
        if (was) host.notice("【" + platform.tag() + "桥接已断开】", 0xAAAAAA);
    }
    private void stop() {
        active = false;
        if (retryTask != null) { retryTask.cancel(false); retryTask = null; }
        if (socket != null) { socket.abort(); socket = null; }
    }
    @Override public synchronized void close() { ++generation; stop(); closed = true; status = "断开"; executor.shutdownNow(); }

    void receive(long session, String text) {
        if (!current(session)) return;
        events.incrementAndGet();
        BridgeParser.Result result = BridgeParser.parse(text, host.config());
        if (result.lines().isEmpty()) { ignored.incrementAndGet(); return; }
        shown.addAndGet(result.lines().size());
        host.deliver(platform, result.tag(), result.lines());
    }

    private final class Listener implements WebSocket.Listener {
        private final long session;
        private final StringBuilder buffer = new StringBuilder();
        private boolean oversized;
        Listener(long session) { this.session = session; }
        @Override public void onOpen(WebSocket ws) { ws.request(1); }
        @Override public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            if (!oversized) {
                if (buffer.length() + data.length() > MAX_MESSAGE) { oversized = true; buffer.setLength(0); }
                else buffer.append(data);
            }
            if (last) {
                if (oversized) ignored.incrementAndGet();
                else { try { receive(session, buffer.toString()); } catch (RuntimeException e) { ignored.incrementAndGet(); } }
                buffer.setLength(0); oversized = false;
            }
            ws.request(1);
            return null;
        }
        @Override public CompletionStage<?> onBinary(WebSocket ws, ByteBuffer data, boolean last) {
            if (last) ignored.incrementAndGet();
            ws.request(1);
            return null;
        }
        @Override public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
            failed(session, "桥接已关闭（" + code + "）");
            return CompletableFuture.completedFuture(null);
        }
        @Override public void onError(WebSocket ws, Throwable error) { failed(session, "桥接连接异常"); }
    }
}
