package dev.jinkra.danmaku.net;

import com.google.protobuf.CodedInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** SEND_GIFT_V2 mapping: xfgryujk/blivedm PR #86, MIT. */
public final class GiftV2Decoder {
    private static final int MAX_BYTES = 1024 * 1024;
    public record Gift(String username, String name, long quantity) {}
    private record Item(String name, long quantity) {}
    private GiftV2Decoder() {}

    public static List<Gift> decode(String base64) {
        if (base64.length() > (MAX_BYTES + 2) / 3 * 4) throw new IllegalArgumentException("礼物PB过大");
        byte[] bytes = Base64.getDecoder().decode(base64);
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("礼物PB过大");
        try {
            CodedInputStream input = CodedInputStream.newInstance(bytes);
            String username = "";
            List<Item> items = new ArrayList<>();
            int tag;
            while ((tag = input.readTag()) != 0) {
                switch (tag) {
                    case 18 -> username = input.readStringRequireUtf8(); // broadcast.uname = 2
                    case 82 -> { // broadcast.gift_list = 10 (repeated)
                        if (items.size() >= 256) throw new IOException("单次礼物批次过大");
                        items.add(item(input.readByteArray()));
                    }
                    default -> { if (!input.skipField(tag)) throw new IOException("意外的PB结束标记"); }
                }
            }
            List<Gift> result = new ArrayList<>();
            for (Item item : items) {
                if (username.isBlank() || item.name().isBlank() || item.quantity() <= 0)
                    throw new IOException("礼物PB缺少发送者、名称或数量");
                result.add(new Gift(username, item.name(), item.quantity()));
            }
            if (result.isEmpty()) throw new IOException("礼物PB没有礼物条目");
            return List.copyOf(result);
        } catch (IOException e) { throw new IllegalArgumentException("礼物PB格式无效", e); }
    }
    private static Item item(byte[] bytes) throws IOException {
        CodedInputStream input = CodedInputStream.newInstance(bytes);
        String name = "";
        long quantity = 0;
        int tag;
        while ((tag = input.readTag()) != 0) {
            switch (tag) {
                case 18 -> name = input.readStringRequireUtf8(); // gift_name = 2
                case 24 -> quantity = input.readInt64(); // num = 3
                default -> { if (!input.skipField(tag)) throw new IOException("意外的PB结束标记"); }
            }
        }
        return new Item(name, quantity);
    }
}
