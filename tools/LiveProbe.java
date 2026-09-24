import dev.jinkra.danmaku.net.BilibiliConnection;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Manual official-network probe; prints event types/counts only, never user content. */
class LiveProbe {
    public static void main(String[] args) throws Exception {
        var counts = new ConcurrentHashMap<String, AtomicInteger>();
        try (var connection = new BilibiliConnection((json, uid) -> {
            String command = json.has("cmd") ? json.get("cmd").getAsString().split(":", 2)[0] : "unknown";
            counts.computeIfAbsent(command, ignored -> new AtomicInteger()).incrementAndGet();
        }, (message, color) -> System.out.println(message))) {
            connection.connect(args.length == 0 ? "6" : args[0]);
            for (int i = 0; i < 12; i++) { Thread.sleep(10000); System.out.println(connection.status() + " | " + connection.diagnostics() + " | " + counts); }
        }
    }
}
