package dev.jinkra.danmaku;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GiftIdentityTest {
    @Test void moderatorGiftDoesNotDependOnModeratorChatSwitch() {
        ModConfig config = new ModConfig();
        config.styles[1].enabled = false;
        config.filterDanmaku = true;
        for (int admin : new int[]{0, 1}) {
            var event = JsonParser.parseString("{\"cmd\":\"SEND_GIFT\",\"data\":{\"is_admin\":" + admin + ",\"uname\":\"测试者\",\"giftName\":\"人气票\",\"num\":1}}").getAsJsonObject();
            var lines = MessageParser.parse(event, 42, config);
            assertEquals(1, lines.size());
            assertEquals("【礼物】测试者 赠送 人气票 x1个！", lines.get(0).text());
            assertEquals(4, lines.get(0).category());
        }
    }
    @Test void nestedSenderAndSplitDetails() {
        for (String user : new String[]{"\"user_info\":{\"base\":{\"name\":\"测试房管\"}}", "\"sender_uinfo\":{\"base\":{\"name\":\"测试房管\"}}"}) {
            var event = JsonParser.parseString("{\"cmd\":\"SEND_GIFT\",\"data\":{\"num\":2," + user + ",\"data\":{\"giftName\":\"人气票\"}}}").getAsJsonObject();
            var lines = MessageParser.parse(event, 42, false, true);
            assertEquals("【礼物】测试房管 赠送 人气票 x2个！", lines.get(0).text());
            assertTrue(MessageParser.parse(event, 42, false, false).isEmpty());
        }
    }
}
