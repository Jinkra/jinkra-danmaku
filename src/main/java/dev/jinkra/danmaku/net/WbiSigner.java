package dev.jinkra.danmaku.net;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** WBI signing adapted from xfgryujk/blivedm (MIT); see THIRD_PARTY_NOTICES.md. */
public final class WbiSigner {
    private static final int[] ORDER = {46,47,18,2,53,8,23,32,15,50,10,31,58,3,45,35,27,43,5,49,33,9,42,19,29,28,14,39,12,38,41,13};
    private WbiSigner() {}
    public static String sign(long roomId, long timestamp, String imageUrl, String subUrl) {
        String source = key(imageUrl) + key(subUrl);
        if (source.length() != 64) throw new IllegalStateException("WBI签名信息无效");
        StringBuilder mixin = new StringBuilder(32);
        for (int i : ORDER) mixin.append(source.charAt(i));
        // Fixed numeric parameters are already sorted and require no URL escaping.
        String query = "id=" + roomId + "&type=0&wts=" + timestamp;
        try {
            String digest = HexFormat.of().formatHex(MessageDigest.getInstance("MD5")
                .digest((query + mixin).getBytes(StandardCharsets.UTF_8)));
            return query + "&w_rid=" + digest;
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException("缺少MD5算法", e); }
    }
    private static String key(String url) {
        String path = URI.create(url).getPath();
        String name = path.substring(path.lastIndexOf('/') + 1);
        int dot = name.indexOf('.');
        if (dot < 0) throw new IllegalStateException("WBI密钥地址无效");
        return name.substring(0, dot);
    }
}
