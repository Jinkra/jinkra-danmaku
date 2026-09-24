package dev.jinkra.danmaku;

import com.google.gson.JsonObject;
import com.google.protobuf.CodedOutputStream;
import dev.jinkra.danmaku.net.GiftV2Decoder;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GiftV2Test {
    private byte[] item(String name, long quantity) throws Exception {
        var bytes = new ByteArrayOutputStream(); var out = CodedOutputStream.newInstance(bytes);
        out.writeInt64(1, 123); out.writeString(2, name); out.writeInt64(3, quantity);
        out.writeString(18, "投喂"); out.flush(); return bytes.toByteArray();
    }
    private JsonObject event(int guard) throws Exception {
        var bytes = new ByteArrayOutputStream(); var out = CodedOutputStream.newInstance(bytes);
        out.writeInt64(1, 42); out.writeInt32(5, guard);
        out.writeByteArray(10, item("人气票", 1)); out.writeByteArray(10, item("小电视", 3));
        out.writeString(2, "测试用户"); // Field ordering is not guaranteed.
        out.writeFixed32(70, 23); out.writeFixed64(71, 45); out.flush();
        JsonObject data = new JsonObject(); data.addProperty("pb", Base64.getEncoder().encodeToString(bytes.toByteArray()));
        JsonObject root = new JsonObject(); root.addProperty("cmd", "SEND_GIFT_V2"); root.add("data", data); return root;
    }
    @Test void multipleGiftsAndMembershipKeepSenderName() throws Exception {
        for (int guard = 0; guard <= 3; guard++) {
            ModConfig config = new ModConfig(); config.filterDanmaku = true; config.styles[1].enabled = false;
            var lines = MessageParser.parse(event(guard), 42, config);
            assertEquals(2, lines.size());
            assertEquals("【礼物】测试用户 赠送 人气票 x1个！", lines.get(0).text());
            assertEquals("【礼物】测试用户 赠送 小电视 x3个！", lines.get(1).text());
            assertEquals("测试用户", lines.get(0).name()); assertEquals(4, lines.get(0).category());
            config.giftMessages = false; assertTrue(MessageParser.parse(event(guard), 42, config).isEmpty());
            config.giftMessages = true; config.styles[4].enabled = false;
            assertTrue(MessageParser.parse(event(guard), 42, config).isEmpty());
        }
    }
    @Test void badDataCannotProduceInventedGift() {
        assertThrows(IllegalArgumentException.class, () -> GiftV2Decoder.decode("not base64!"));
        assertThrows(IllegalArgumentException.class, () -> GiftV2Decoder.decode(""));
        assertThrows(IllegalArgumentException.class, () -> GiftV2Decoder.decode(Base64.getEncoder().encodeToString(new byte[]{18, 50, 65})));
        assertThrows(IllegalArgumentException.class, () -> GiftV2Decoder.decode("A".repeat(1_400_000)));
    }
}
