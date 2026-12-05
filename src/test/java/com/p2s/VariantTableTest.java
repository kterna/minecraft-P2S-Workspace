package com.p2s;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class VariantTableTest {
    @SuppressWarnings("deprecation")
    private static JsonObject json(String text) {
        return new JsonParser().parse(text).getAsJsonObject();
    }

    private static VariantTable sample() {
        return VariantTable.fromToolArgs(json("{\"title\":\"Harbour, 3 houses\",\"columns\":[\"Name\",\"Size\",\"Style\"],"
                + "\"rows\":[[\"Inn\",\"9x7\",\"timber\"],[\"Shop\",\"7x7\"],[\"Tower\",\"5x5\",\"stone\"]],\"note\":\"Roofs dark oak\"}"));
    }

    @Test
    void shortRowsArePaddedAndRoundTripThroughJson() {
        VariantTable table = sample();
        assertEquals(Arrays.asList("Shop", "7x7", ""), table.rows().get(1));
        VariantTable back = VariantTable.fromJson(table.toJson());
        assertNotNull(back);
        assertEquals(table.title(), back.title());
        assertEquals(table.columns(), back.columns());
        assertEquals(table.rows(), back.rows());
        assertEquals("Roofs dark oak", back.note());
        assertNull(VariantTable.fromJson(""));
        assertNull(VariantTable.fromJson("{broken"));
    }

    @Test
    void rejectsInvalidArguments() {
        assertThrows(VariantTable.InvalidTable.class, () -> VariantTable.fromToolArgs(json("{\"columns\":[\"a\"],\"rows\":[[\"x\"]]}")));
        assertThrows(VariantTable.InvalidTable.class, () -> VariantTable.fromToolArgs(json("{\"title\":\"t\",\"columns\":[],\"rows\":[[\"x\"]]}")));
        assertThrows(VariantTable.InvalidTable.class, () -> VariantTable.fromToolArgs(json("{\"title\":\"t\",\"columns\":[\"a\"],\"rows\":[]}")));
        assertThrows(VariantTable.InvalidTable.class, () -> VariantTable.fromToolArgs(json("{\"title\":\"t\",\"columns\":[\"a\"],\"rows\":[[\"x\",\"y\"]]}")));
        assertThrows(VariantTable.InvalidTable.class, () -> VariantTable.fromToolArgs(json("{\"title\":\"t\",\"columns\":[\"a\"],\"rows\":[\"x\"]}")));
        StringBuilder many = new StringBuilder("{\"title\":\"t\",\"columns\":[\"a\"],\"rows\":[");
        for (int i = 0; i <= VariantTable.MAX_ROWS; i++) many.append(i == 0 ? "" : ",").append("[\"r\"]");
        assertThrows(VariantTable.InvalidTable.class, () -> VariantTable.fromToolArgs(json(many.append("]}").toString())));
    }

    @Test
    void confirmationListsKeptRowsAndEdits() {
        VariantTable original = sample();
        List<List<String>> rows = new ArrayList<>();
        rows.add(new ArrayList<>(original.rows().get(0)));
        List<String> tower = new ArrayList<>(original.rows().get(2));
        tower.set(1, "7x7");
        rows.add(tower);
        String message = VariantTable.confirmationMessage(original, original.withRows(rows), "  no flags ");
        assertTrue(message.contains("2 of 3 rows kept, 1 edited"), message);
        assertTrue(message.contains("| 1 | Inn | 9x7 | timber |"), message);
        assertTrue(message.contains("| 2 | Tower | 7x7 | stone |"), message);
        assertFalse(message.contains("Shop"), message);
        assertTrue(message.endsWith("Player note: no flags"), message);
        assertTrue(VariantTable.cancellationMessage(original, "").contains("Do not build"));
    }

    @Test
    void markdownEscapesPipes() {
        VariantTable table = VariantTable.fromToolArgs(json("{\"title\":\"t\",\"columns\":[\"a|b\"],\"rows\":[[\"x|y\"]]}"));
        assertTrue(table.toMarkdown().contains("a\\|b"));
        assertTrue(table.toMarkdown().contains("x\\|y"));
    }
}
