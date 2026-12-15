package dev.jinkra.danmaku.net;

import com.google.protobuf.CodedInputStream;
import java.io.IOException;
import java.util.Base64;

/**
 * INTERACT_WORD_V2 解码（进场/关注/分享）。字段编号经真实直播数据核对：
 * 2=uname，5=msg_type，9=fans_medal{2=level,3=name,4=color}。匿名连接时 uname 可能被B站打码。
 */
public final class InteractV2Decoder {
    private static final int MAX_BYTES = 64 * 1024;
    public record Interact(String username, int type, String medalName, int medalLevel, int medalColor) {}
    private InteractV2Decoder() {}

    public static Interact decode(String base64) {
        if (base64.length() > (MAX_BYTES + 2) / 3 * 4) throw new IllegalArgumentException("互动PB过大");
        byte[] bytes = Base64.getDecoder().decode(base64);
        try {
            CodedInputStream input = CodedInputStream.newInstance(bytes);
            String username = "", medalName = "";
            int type = 0, medalLevel = 0, medalColor = 0xFFFFFF;
            int tag;
            while ((tag = input.readTag()) != 0) {
                switch (tag) {
                    case 18 -> username = input.readStringRequireUtf8(); // uname = 2
                    case 40 -> type = input.readInt32();                  // msg_type = 5
                    case 74 -> {                                          // fans_medal = 9
                        CodedInputStream medal = CodedInputStream.newInstance(input.readByteArray());
                        int inner;
                        while ((inner = medal.readTag()) != 0) {
                            switch (inner) {
                                case 16 -> medalLevel = medal.readInt32();
                                case 26 -> medalName = medal.readStringRequireUtf8();
                                case 32 -> medalColor = medal.readInt32() & 0xFFFFFF;
                                default -> { if (!medal.skipField(inner)) throw new IOException("意外的PB结束标记"); }
                            }
                        }
                    }
                    default -> { if (!input.skipField(tag)) throw new IOException("意外的PB结束标记"); }
                }
            }
            return new Interact(username, type, medalName, medalLevel, medalColor == 0 ? 0xFFFFFF : medalColor);
        } catch (IOException e) { throw new IllegalArgumentException("互动PB格式无效", e); }
    }
}
