package dev.jinkra.danmaku.net;

import com.google.gson.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/** QR credentials stay in memory. Never log cookies, QR URLs or response bodies. */
public final class BilibiliAccount implements AutoCloseable {
    public record Credentials(String cookie, long uid, String buvid) {
        @Override public String toString() { return "Credentials[redacted]"; }
    }
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "Jinkra-Login"); t.setDaemon(true); return t;
    });
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private volatile Credentials credentials = new Credentials("", 0, "");
    private volatile String state = "未登录", qrUrl = "", loginName = "";
    private long generation;
    private ScheduledFuture<?> poll;
    public Credentials credentials() { return credentials; }
    public String state() { return state; }
    public String qrUrl() { return qrUrl; }
    public boolean loggedIn() { return credentials.uid() > 0; }
    private String idleState() { return loggedIn() ? "已登录：" + loginName : "未登录"; }
    public synchronized void start() {
        cancel(); long attempt = ++generation; state = "正在获取二维码…"; qrUrl = "";
        worker.execute(() -> {
            try {
                JsonObject data = json(get("https://passport.bilibili.com/x/passport-login/web/qrcode/generate", "")).getAsJsonObject("data");
                String url = data.get("url").getAsString(), key = data.get("qrcode_key").getAsString();
                validateQrUrl(url);
                synchronized (this) {
                    if (generation != attempt) return;
                    qrUrl = url; state = "请用B站手机客户端扫码并确认";
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(180);
                    poll = worker.scheduleWithFixedDelay(() -> poll(attempt, key, deadline), 2, 2, TimeUnit.SECONDS);
                }
            } catch (Exception e) { failed(attempt, "获取二维码失败：" + safeError(e)); }
        });
    }
    private void poll(long attempt, String key, long deadline) {
        try {
            if (System.nanoTime() > deadline) { failed(attempt, "二维码已过期，请刷新"); return; }
            HttpResponse<String> response = get("https://passport.bilibili.com/x/passport-login/web/qrcode/poll?qrcode_key=" + URLEncoder.encode(key, StandardCharsets.UTF_8), "");
            JsonObject data = json(response).getAsJsonObject("data");
            int code = data.get("code").getAsInt();
            if (code == 86038) { failed(attempt, "二维码已过期，请刷新"); return; }
            if (code != 0) {
                synchronized (this) { if (generation == attempt) state = code == 86090 ? "已扫码，请在手机确认" : "等待扫码…"; }
                return;
            }
            Map<String, String> cookies = new LinkedHashMap<>();
            for (String header : response.headers().allValues("set-cookie")) {
                for (HttpCookie cookie : HttpCookie.parse(header)) {
                    if (Set.of("SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5", "sid", "buvid3", "buvid4").contains(cookie.getName())) cookies.put(cookie.getName(), cookie.getValue());
                }
            }
            if (!cookies.containsKey("SESSDATA")) throw new IllegalStateException();
            String cookie = cookieHeader(cookies);
            JsonObject nav = json(get("https://api.bilibili.com/x/web-interface/nav", cookie)).getAsJsonObject("data");
            long uid = nav.get("mid").getAsLong();
            if (uid <= 0 || !nav.get("isLogin").getAsBoolean()) throw new IllegalStateException();
            String buvid = cookies.getOrDefault("buvid3", "");
            synchronized (this) {
                if (generation != attempt) return;
                credentials = new Credentials(cookie, uid, buvid); loginName = nav.has("uname") && nav.get("uname").isJsonPrimitive() ? nav.get("uname").getAsString() : String.valueOf(uid);
                state = idleState(); qrUrl = "";
                if (poll != null) { poll.cancel(false); poll = null; }
            }
        } catch (Exception e) {
            if (e instanceof java.io.IOException) {
                synchronized (this) { if (generation == attempt) state = "网络暂时异常，正在重试…"; }
            } else failed(attempt, "登录验证失败：" + safeError(e));
        }
    }
    public static void validateQrUrl(String value) {
        URI uri = URI.create(value);
        if (!"https".equals(uri.getScheme()) || uri.getUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443)
            || !Set.of("passport.bilibili.com", "account.bilibili.com").contains(uri.getHost()))
            throw new IllegalStateException("扫码地址不是受支持的B站官方地址");
    }
    private static String safeError(Exception e) {
        if (e instanceof IllegalStateException && e.getMessage() != null) return e.getMessage();
        if (e instanceof java.net.http.HttpTimeoutException) return "请求超时，请刷新";
        if (e instanceof java.net.UnknownHostException) return "无法解析B站域名";
        return "网络或响应异常（" + e.getClass().getSimpleName() + "）";
    }
    private static String cookieHeader(Map<String, String> values) {
        return String.join("; ", values.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).toList());
    }
    private HttpResponse<String> get(String url, String cookie) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
            .header("User-Agent", "Mozilla/5.0").header("Referer", "https://www.bilibili.com/");
        if (!cookie.isEmpty()) request.header("Cookie", cookie);
        return http.send(request.GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
    private JsonObject json(HttpResponse<String> response) {
        if (response.statusCode() != 200) throw new IllegalStateException("HTTP " + response.statusCode());
        JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
        if (root.get("code").getAsInt() != 0) throw new IllegalStateException("B站错误码 " + root.get("code").getAsInt());
        return root;
    }
    private synchronized void failed(long attempt, String message) {
        if (generation != attempt) return;
        state = message; qrUrl = ""; if (poll != null) { poll.cancel(false); poll = null; }
    }
    /** 取消扫码流程，并把状态恢复为当前真实登录状态（而非残留的“请扫码”提示）。 */
    public synchronized void cancel() { ++generation; if (poll != null) { poll.cancel(false); poll = null; } qrUrl = ""; state = idleState(); }
    public synchronized void logout() { cancel(); credentials = new Credentials("", 0, ""); loginName = ""; state = "未登录"; }
    @Override public synchronized void close() { logout(); worker.shutdownNow(); }
}
