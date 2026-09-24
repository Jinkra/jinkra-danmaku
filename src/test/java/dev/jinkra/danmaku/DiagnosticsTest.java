package dev.jinkra.danmaku;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DiagnosticsTest {
    @Test void tracksUnknownEventsAndPipelineWithoutPayloadValues() {
        GiftDiagnostics diagnostics = new GiftDiagnostics();
        var event = JsonParser.parseString("{\"cmd\":\"NEW_EVENT\",\"data\":{\"uname\":\"private-name\",\"message\":\"private-body\"}}").getAsJsonObject();
        diagnostics.received(event);
        diagnostics.outcome(event, 2, 1, 1, false);
        diagnostics.displayedGift();
        String summary = diagnostics.summary();
        assertTrue(summary.contains("NEW_EVENT=1/2/1/1/0/"));
        assertTrue(summary.contains("displayedGifts=1"));
        assertFalse(summary.contains("private"));
        diagnostics.reset();
        assertFalse(diagnostics.summary().contains("NEW_EVENT"));
    }
    @Test void boundsCommandCardinalityAndRejectsArbitraryCommandText() {
        GiftDiagnostics diagnostics = new GiftDiagnostics();
        for (int i = 0; i < 100; i++) diagnostics.received(JsonParser.parseString("{\"cmd\":\"EVENT_" + i + "\"}").getAsJsonObject());
        assertTrue(diagnostics.summary().contains("OTHER=52/"));
        assertEquals("UNKNOWN_CMD", GiftDiagnostics.command(JsonParser.parseString("{\"cmd\":\"private username\"}").getAsJsonObject()));
    }
}
