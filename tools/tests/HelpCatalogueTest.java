package net.sprocketgames.mainframe.terminal;

import java.io.InputStreamReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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

    private static void chapterProgress() throws IOException {
        Path root=Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")),"mainframe-help-progress-");
        try {
            UUID player=UUID.randomUUID(),other=UUID.randomUUID();
            var progress=new GuideProgress(root,player);
            var gettingStarted=DesktopReference.HelpGroup.GETTING_STARTED;
            var hardware=DesktopReference.HelpGroup.COMPUTING_HARDWARE;
            for(var group:DesktopReference.HelpGroup.values())
                if(progress.expanded(group))throw new AssertionError("A new Help profile must have no expanded categories");
            progress.toggle(gettingStarted);
            progress.toggle(hardware);
            int synthesis=DesktopReference.CHAPTERS.stream().map(DesktopReference.Chapter::slug).toList().indexOf("material_synthesis");
            progress.select("chapter.material_synthesis",synthesis);
            var tablet=new GuideProgress(root,player);
            if(!tablet.chapterId().equals("material_synthesis") || !tablet.article().equals("chapter.material_synthesis")
                    || !tablet.expanded(gettingStarted) || !tablet.expanded(hardware))
                throw new AssertionError("Help did not restore the selected chapter and both expansions");
            tablet.toggle(hardware);
            tablet.select("hardware.cpu",-1);
            var desktop=new GuideProgress(root,player);
            if(!desktop.chapterId().equals("material_synthesis") || !desktop.article().equals("hardware.cpu")
                    || !desktop.expanded(gettingStarted) || desktop.expanded(hardware))
                throw new AssertionError("Contextual Help changed progression or lost navigation state");
            if(!new GuideProgress(root,other).article().isEmpty())throw new AssertionError("Help state must be per player");
            var legacy=root.resolve("config/mainframe-help").resolve(other+".properties");
            Files.writeString(legacy,"chapter=6\narticle=hardware.cpu\n");
            var migrated=new GuideProgress(root,other);
            if(!migrated.chapterId().equals("modular_computer") || !migrated.article().equals("hardware.cpu"))
                throw new AssertionError("Existing chapter progress or selected reference was lost");
            migrated.toggle(hardware);
            if(!Files.readString(legacy).contains("chapterId=modular_computer"))
                throw new AssertionError("Migrated progress must be saved as a stable chapter ID");
            Files.writeString(legacy,"chapter=7\n");
            if(!new GuideProgress(root,other).article().equals("chapter.hardware"))
                throw new AssertionError("Existing hardware chapter progress was lost");
        } finally {
            try(var paths=Files.walk(root)){
                for(var path:paths.sorted(java.util.Comparator.reverseOrder()).toList())Files.deleteIfExists(path);
            }
        }
    }

    private static int check(JsonObject english, List<String> providers) {
        var entries = DesktopReference.catalog(providers);
        Set<String> ids = new HashSet<>();
        Set<DesktopReference.HelpGroup> groups=EnumSet.noneOf(DesktopReference.HelpGroup.class);
        var construction = EnumSet.noneOf(BoardLayout.class);
        for (var entry : entries) {
            if(!DesktopReference.ranked(entry))System.out.println("Unranked Help article: "+entry.id());
            if (!ids.add(entry.id())) throw new AssertionError("Duplicate article: " + entry.id());
            groups.add(DesktopReference.helpGroup(entry));
            if(DesktopReference.showsLiveSummary(entry)!=Set.of("app.hardware","app.processes").contains(entry.id()))
                throw new AssertionError("Incorrect live summary mapping: "+entry.id());
            if(DesktopReference.showsIntroEquipment(entry)!=Set.of("hardware.broadcast","hardware.graphics","hardware.router").contains(entry.id()))
                throw new AssertionError("Incorrect introductory equipment mapping: "+entry.id());
            if(entry.id().startsWith("input.") && entry.input()==null
                    && !entry.parts().stream().map(DesktopReference.Part::heading).toList().equals(List.of("how","try")))
                throw new AssertionError("Missing system source instructions: "+entry.id());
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
        var equipmentArticles=Set.of("power_generation","hardware.cpu","hardware.power","hardware.graphics",
                "production.partitions","hardware.network","tablet");
        if(!ids.containsAll(equipmentArticles)){
            var missing=new HashSet<>(equipmentArticles);
            missing.removeAll(ids);
            throw new AssertionError("Missing equipment Help articles: "+missing);
        }
        for(var group:DesktopReference.HelpGroup.values())
            if(group!=DesktopReference.HelpGroup.GETTING_STARTED
                    && (group!=DesktopReference.HelpGroup.INTEGRATIONS || !providers.isEmpty()) && !groups.contains(group))
                throw new AssertionError("Help group has no articles: "+group);
        for(var group:DesktopReference.HelpGroup.values())translated(english,"mainframe.help."+DesktopReference.groupKey(group));
        for(String key:List.of("search_help","none","no_integrations"))translated(english,"mainframe.help."+key);
        if(groups.contains(DesktopReference.HelpGroup.GETTING_STARTED))
            throw new AssertionError("Getting started should contain only dedicated chapters");
        for(String id:List.of("start.first","start.board"))
            if(DesktopReference.helpGroup(entries.stream().filter(entry->entry.id().equals(id)).findFirst().orElseThrow())
                    !=DesktopReference.HelpGroup.COMPUTING_HARDWARE)
                throw new AssertionError(id+" should be in Computing hardware");
        var chapterOrder=List.of("help_discovery","first_steps","power","furnaces","basic_automation","wiring",
                "electronics","hardware","modular_computer","peripherals","operating_system","gpu_mining","material_synthesis",
                "advanced_automation","monitoring","beyond_foundations");
        if(DesktopReference.CHAPTERS.size()!=chapterOrder.size())throw new AssertionError("Expected 16 ordered guide chapters");
        var chapters=DesktopReference.chapters();
        for(int i=0;i<chapterOrder.size();i++){
            var chapter=DesktopReference.CHAPTERS.get(i);
            if(!chapter.slug().equals(chapterOrder.get(i)))throw new AssertionError("Incorrect chapter order at "+i+": "+chapter.slug());
            String title="mainframe.help.guide.chapter."+chapter.slug();
            String body=title+".body";
            translated(english,title);translated(english,body);
            if(english.get(body).getAsString().toLowerCase(java.util.Locale.ROOT).contains("todo"))
                throw new AssertionError("Unresolved guided chapter copy: "+body);
            var guided=chapters.get(i);
            if(!guided.id().equals("chapter."+chapter.slug()) || !guided.text().equals(body)
                    || !ids.add(guided.id()) || DesktopReference.helpGroup(guided)!=DesktopReference.HelpGroup.GETTING_STARTED
                    || !guided.searchText().contains(body) || !guided.parts().isEmpty() || guided.input()!=null)
                throw new AssertionError("Guided chapter is reusing reference content or controls: "+chapter.slug());
        }
        for(String key:List.of("mainframe.tooltip.purpose.guide_tablet","mainframe.tooltip.controls.guide_tablet",
                "mainframe.tooltip.controls.actuator"))translated(english,key);
        if(!english.get("mainframe.tooltip.controls.guide_tablet").getAsString().contains("%1$s")
                || !english.get("mainframe.tooltip.controls.actuator").getAsString().contains("%1$s"))
            throw new AssertionError("Tooltip control copy must accept the formatted use control");
        if(DesktopReference.helpGroup(entries.stream().filter(e->e.id().equals("hardware.devices")).findFirst().orElseThrow())
                !=DesktopReference.HelpGroup.AUTOMATION)
            throw new AssertionError("Sensor and Actuator reference must be grouped under Automation");
        if (!construction.equals(EnumSet.of(BoardLayout.COMPACT, BoardLayout.BANK_SINGLE, BoardLayout.POWER_BASIC,
                BoardLayout.POWER_ADVANCED, BoardLayout.TANK_SMALL, BoardLayout.NETWORK_SOCKET,
                BoardLayout.GRAPHICS_DESKTOP, BoardLayout.ARRAY_LOCAL, BoardLayout.DRIVE_SMALL, BoardLayout.GENERATOR_BASIC))) {
            throw new AssertionError("Unexpected construction guide links from Help: " + construction);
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
            boolean expected = input.systemOnly() || provider.isEmpty() || providers.contains(provider);
            String id="input."+DesktopReference.measurementArticleKey(input);
            if (expected != ids.contains(id)) {
                throw new AssertionError("Unexpected sensor article availability: " + input);
            }
            if(input.systemOnly() && entries.stream().filter(e->e.id().equals(id)).anyMatch(e->e.input()!=null))
                throw new AssertionError("Computer telemetry article must not imply a physical Sensor: "+input);
        }
        return entries.size();
    }

    public static void main(String[] args) throws Exception {
        miningStorage();
        try (var input = HelpCatalogueTest.class.getResourceAsStream("/assets/mainframe/lang/en_us.json")) {
            var english = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
            int base = check(english, List.of());
            int full = check(english, List.of("ae2", "create", "mekanism"));
            if(check(english,List.of("ae2"))!=104)throw new AssertionError("Unexpected AE2 catalogue size");
            if(base!=102 || full!=112)throw new AssertionError("Unexpected reference catalogue sizes: "+base+" / "+full);
            chapterProgress();
            long revision=HelpIndexCache.revision();
            HelpIndexCache.invalidate();
            if(HelpIndexCache.revision()!=revision+1)throw new AssertionError("Help reload must invalidate cached indexes");
            var guide=StationView.guide(UUID.randomUUID(),UUID.randomUUID(),List.of());
            if(!guide.guideOnly() || !guide.programs().isEmpty() || !guide.selectedProgram().isEmpty()
                    || guide.production()!=null || guide.hardware()!=null || guide.powered())
                throw new AssertionError("Portable Help must work with a view containing no live computer data");
            System.out.println("PASS Help catalogue: " + base + " base articles, " + full + " with all integrations");
        }
    }

    private static void miningStorage(){
        var noDrive=ProductionView.MiningStorage.state(false,false,0,0,false);
        var inaccessible=ProductionView.MiningStorage.state(true,false,0,0,false);
        var reportingOnly=ProductionView.MiningStorage.state(true,true,0,0,false);
        var assigned=ProductionView.MiningStorage.state(true,true,0,1024,false);
        var full=ProductionView.MiningStorage.state(true,true,1024,1024,false);
        var fragmented=ProductionView.MiningStorage.state(true,true,1000,1024,true);
        var freed=ProductionView.MiningStorage.state(true,true,500,1024,false);
        if(noDrive!=ProductionView.MiningStorage.NO_DRIVE || inaccessible!=ProductionView.MiningStorage.UNAVAILABLE
                || reportingOnly!=ProductionView.MiningStorage.UNASSIGNED || assigned!=ProductionView.MiningStorage.READY
                || full!=ProductionView.MiningStorage.FULL || fragmented!=ProductionView.MiningStorage.FULL
                || freed!=ProductionView.MiningStorage.READY)
            throw new AssertionError("Incorrect mining storage warnings");
        if(!StationScreenBase.storageWaiting("Needs a Mining platter") ||
                !StationScreenBase.miningStatusKey("Needs a Mining platter").equals("waiting_storage") ||
                !StationScreenBase.miningStatusKey("Mining storage full").equals("storage_full") ||
                !StationScreenBase.miningStatusKey("Resource unavailable").equals("failed"))
            throw new AssertionError("Recoverable storage must use a waiting label");
        if(!StationScreenBase.platterClearKey(false).equals("clear_data") ||
                !StationScreenBase.platterClearKey(true).equals("clear_signatures"))
            throw new AssertionError("Platter clear action must match the assignment");
    }
}
