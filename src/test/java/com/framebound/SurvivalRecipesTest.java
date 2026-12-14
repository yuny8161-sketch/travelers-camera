package com.framebound;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SurvivalRecipesTest {
    private static final String ROOT = "/data/framebound/";

    private static JsonObject read(String path) throws IOException {
        var stream = SurvivalRecipesTest.class.getResourceAsStream(ROOT + path + ".json");
        assertNotNull(stream, path);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    @Test void camera() throws IOException {
        check("camera", "equipment", 1, List.of("CGC", "LSL", "CAC"),
                Map.of("C","copper_ingot", "G","gold_nugget", "L","leather", "S","spyglass", "A","amethyst_shard"),
                "minecraft:spyglass", "minecraft:amethyst_shard");
    }

    @Test void album() throws IOException {
        check("traveler_album", "misc", 1, List.of("GPG", "LBL", "GPG"),
                Map.of("G","gold_nugget", "P","paper", "L","leather", "B","book"),
                "minecraft:book", "framebound:camera");
    }

    @Test void watch() throws IOException {
        check("return_watch", "equipment", 1, List.of(" C ", "AWA", " E "),
                Map.of("C","copper_ingot", "A","amethyst_shard", "W","clock", "E","ender_pearl"),
                "minecraft:clock", "framebound:camera");
    }

    @Test void wallFrames() throws IOException {
        check("photo_frame", "building", 2, List.of("SGS", "PFP", "SGS"),
                Map.of("S","stick", "G","gold_nugget", "P","#planks", "F","item_frame"),
                "minecraft:item_frame", "framebound:camera");
    }

    @Test void stand() throws IOException {
        check("album_stand", "building", 1, List.of("GLG", " P ", "SSS"),
                Map.of("G","gold_nugget", "L","lectern", "P","#planks", "S","#wooden_slabs"),
                "minecraft:lectern", "framebound:traveler_album");
    }

    @Test void photographsComeFromTheCamera() {
        assertNull(getClass().getResource(ROOT + "recipe/photo.json"));
        assertNull(getClass().getResource(ROOT + "advancement/recipe/photo.json"));
    }

    private static void check(String name, String category, int count, List<String> rows,
                              Map<String,String> materials, String first, String second) throws IOException {
        var recipe = read("recipe/" + name);
        assertEquals("minecraft:crafting_shaped", recipe.get("type").getAsString());
        assertEquals(category, recipe.get("category").getAsString());
        var pattern = recipe.getAsJsonArray("pattern").asList().stream().map(JsonElement::getAsString).toList();
        assertEquals(rows, pattern);
        var symbols = new HashSet<String>();
        for (String row : pattern) {
            for (char c : row.toCharArray()) if (c != ' ') symbols.add(String.valueOf(c));
        }
        var key = recipe.getAsJsonObject("key");
        assertEquals(symbols, key.keySet());
        assertEquals(materials.keySet(), symbols);
        materials.forEach((symbol, material) -> {
            var ingredient = key.getAsJsonObject(symbol);
            String field = material.startsWith("#") ? "tag" : "item";
            assertEquals(Set.of(field), ingredient.keySet());
            assertEquals("minecraft:" + material.replace("#", ""), ingredient.get(field).getAsString());
        });
        var result = recipe.getAsJsonObject("result");
        assertEquals(Set.of("id","count"), result.keySet());
        String id = result.get("id").getAsString();
        assertEquals("framebound:" + name, id);
        assertTrue(result.getAsJsonPrimitive("count").isNumber());
        assertEquals(count, result.get("count").getAsBigDecimal().intValueExact());

        var advancement = read("advancement/recipe/" + name);
        assertEquals("minecraft:recipes/root", advancement.get("parent").getAsString());
        var rewards = advancement.getAsJsonObject("rewards").getAsJsonArray("recipes");
        assertEquals(1, rewards.size());
        assertEquals(id, rewards.get(0).getAsString());
        var criteria = advancement.getAsJsonObject("criteria");
        var groups = advancement.getAsJsonArray("requirements");
        // A single group is OR. Separate groups would require every trigger.
        assertEquals(1, groups.size());
        var alternatives = groups.get(0).getAsJsonArray();
        assertEquals(3, alternatives.size());
        assertEquals(3, criteria.size());
        assertEquals(criteria.keySet(), new HashSet<>(alternatives.asList().stream().map(JsonElement::getAsString).toList()));
        var items = new HashSet<String>();
        int unlocked = 0;
        for (var entry : criteria.entrySet()) {
            var criterion = entry.getValue().getAsJsonObject();
            var conditions = criterion.getAsJsonObject("conditions");
            switch (criterion.get("trigger").getAsString()) {
                case "minecraft:recipe_unlocked" -> {
                    assertEquals(id, conditions.get("recipe").getAsString());
                    unlocked++;
                }
                case "minecraft:inventory_changed" -> {
                    var predicates = conditions.getAsJsonArray("items");
                    assertEquals(1, predicates.size());
                    items.add(predicates.get(0).getAsJsonObject().get("items").getAsString());
                }
                default -> fail("Unexpected trigger for " + name);
            }
        }
        assertEquals(1, unlocked);
        assertEquals(Set.of(first, second), items);
    }
}
