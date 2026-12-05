package net.sprocketgames.mainframe.terminal;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.sprocketgames.mainframe.core.StarterRule.Input;
import net.sprocketgames.mainframe.hardware.BoardLayout;

/** Exercise the same catalogue as the Help window, including its optional integration articles. */
public final class HelpCatalogueTest {
    private static void translated(JsonObject english, String key) {
        if (!english.has(key) || english.get(key).getAsString().isBlank()) {
            throw new AssertionError("Missing Help translation: " + key);
        }
    }

    private static void content(JsonObject english, String value) {
        if (value.isBlank()) throw new AssertionError("Empty article content");
        // Without a client resource manager, translatable components expose the untranslated key.
        for (String paragraph : value.split("\n\n"))
            if (paragraph.startsWith("mainframe.") || paragraph.startsWith("gui.mainframe.") || paragraph.startsWith("block.mainframe."))
                translated(english, paragraph);
    }

    private static int check(JsonObject english, List<String> providers) {
        var entries = DesktopReference.catalog(providers);
        Set<String> ids = new HashSet<>();
        var construction = EnumSet.noneOf(BoardLayout.class);
        for (var entry : entries) {
            if (!ids.add(entry.id())) throw new AssertionError("Duplicate article: " + entry.id());
            content(english, entry.title());
            content(english, entry.text());
            translated(english, "mainframe.help." + entry.group());
            for (var part : entry.parts()) {
                translated(english, "mainframe.help." + part.heading());
                content(english, part.body());
            }
            for (var layout : DesktopReference.constructionExamples(entry.id())) {
                construction.add(layout);
                translated(english, "mainframe.board." + layout.key());
            }
        }
        if (!construction.equals(EnumSet.of(BoardLayout.COMPACT, BoardLayout.BANK_SINGLE, BoardLayout.POWER_BASIC,
                BoardLayout.POWER_ADVANCED, BoardLayout.TANK_SMALL, BoardLayout.NETWORK_SOCKET,
                BoardLayout.GRAPHICS_DESKTOP, BoardLayout.ARRAY_LOCAL, BoardLayout.DRIVE_SMALL, BoardLayout.GENERATOR_BASIC))) {
            throw new AssertionError("Unexpected construction guide links from Help: " + construction);
        }
        for (String id : ids) {
            for (String destination : DesktopReference.related(id)) {
                if (!ids.contains(destination)) throw new AssertionError(id + " links to " + destination);
            }
        }
        var cabling=entries.stream().filter(entry->entry.id().equals("hardware.cables")).findFirst().orElseThrow();
        if (!cabling.parts().getFirst().heading().equals("cables.rules")) {
            throw new AssertionError("Connection rules must come before cable placement instructions");
        }
        for (var app : StationScreenBase.App.values()) {
            if (!ids.contains("app." + DesktopReference.key(app))) throw new AssertionError("Missing application: " + app);
        }
        for (var input : Input.values()) {
            String provider = DesktopReference.provider(input);
            boolean expected = !input.systemOnly() && (provider.isEmpty() || providers.contains(provider));
            if (expected != ids.contains("input." + DesktopReference.key(input))) {
                throw new AssertionError("Unexpected sensor article availability: " + input);
            }
        }
        return ids.size();
    }

    public static void main(String[] args) throws Exception {
        try (var input = HelpCatalogueTest.class.getResourceAsStream("/assets/mainframe/lang/en_us.json")) {
            var english = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
            int base = check(english, List.of());
            int full = check(english, List.of("ae2", "create", "mekanism"));
            System.out.println("PASS Help catalogue: " + base + " base articles, " + full + " with all integrations");
        }
    }
}
