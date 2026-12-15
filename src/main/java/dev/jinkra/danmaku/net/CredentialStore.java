package dev.jinkra.danmaku.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Optional;

/**
 * 可选的登录凭据持久化。只有在平台提供用户级加密（Windows DPAPI）时才可用；
 * 其他平台不落盘，保持“凭据仅存内存”的行为。不记录日志，不保存二维码地址。
 */
public final class CredentialStore {
    public interface Protector {
        boolean available();
        byte[] protect(byte[] plain) throws Exception;
        byte[] unprotect(byte[] sealed) throws Exception;
    }
    public record Saved(BilibiliAccount.Credentials credentials, String name) {}

    private final Path path;
    private final Protector protector;
    public CredentialStore(Path path, Protector protector) { this.path = path; this.protector = protector; }

    public static Protector platformDefault() {
        if (System.getProperty("os.name", "").toLowerCase().startsWith("windows")) {
            try { return new DpapiProtector(); } catch (Throwable ignored) { /* JNA 不可用时退化为不可用 */ }
        }
        return Unavailable.INSTANCE;
    }
    public boolean available() { return protector.available(); }

    public synchronized void save(BilibiliAccount.Credentials credentials, String name) throws Exception {
        if (!available()) return;
        JsonObject json = new JsonObject();
        json.addProperty("v", 1);
        json.addProperty("cookie", credentials.cookie());
        json.addProperty("uid", credentials.uid());
        json.addProperty("buvid", credentials.buvid());
        json.addProperty("name", name);
        byte[] sealed = protector.protect(json.toString().getBytes(StandardCharsets.UTF_8));
        Files.createDirectories(path.getParent());
        Path temp = path.resolveSibling(path.getFileName() + ".tmp");
        Files.write(temp, sealed);
        try { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException e) { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING); }
    }
    /** 文件缺失、损坏或无法解密时返回空，并删除损坏文件。 */
    public synchronized Optional<Saved> load() {
        if (!available() || !Files.exists(path)) return Optional.empty();
        try {
            JsonObject json = JsonParser.parseString(new String(protector.unprotect(Files.readAllBytes(path)), StandardCharsets.UTF_8)).getAsJsonObject();
            var credentials = new BilibiliAccount.Credentials(json.get("cookie").getAsString(), json.get("uid").getAsLong(), json.get("buvid").getAsString());
            if (credentials.uid() <= 0 || !credentials.cookie().contains("SESSDATA=")) throw new IllegalStateException();
            return Optional.of(new Saved(credentials, json.has("name") ? json.get("name").getAsString() : String.valueOf(credentials.uid())));
        } catch (Exception e) { delete(); return Optional.empty(); }
    }
    public synchronized void delete() {
        try { Files.deleteIfExists(path); } catch (IOException ignored) { }
    }

    private enum Unavailable implements Protector {
        INSTANCE;
        public boolean available() { return false; }
        public byte[] protect(byte[] plain) { throw new UnsupportedOperationException(); }
        public byte[] unprotect(byte[] sealed) { throw new UnsupportedOperationException(); }
    }
    /** Windows DPAPI：密文绑定当前 Windows 用户，复制到其他用户或电脑无法解密。 */
    private static final class DpapiProtector implements Protector {
        DpapiProtector() { com.sun.jna.platform.win32.Crypt32Util.class.getName(); }
        public boolean available() { return true; }
        public byte[] protect(byte[] plain) { return com.sun.jna.platform.win32.Crypt32Util.cryptProtectData(plain); }
        public byte[] unprotect(byte[] sealed) { return com.sun.jna.platform.win32.Crypt32Util.cryptUnprotectData(sealed); }
    }
}
