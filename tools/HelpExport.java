package net.sprocketgames.mainframe.terminal;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

/** Exports the shared Help catalogue without opening a client or starting a server. */
public final class HelpExport {
    private static final List<String> VERSIONS=List.of("1.21.1","26.1.2");
    private static final String JAVA="common/src/main/java/net/sprocketgames/mainframe/";
    private static final String CATALOGUE=JAVA+"terminal/DesktopReference.java";
    private static final String SCREEN=JAVA+"terminal/StationScreenBase.java";
    private static final String LOCALE="common/src/main/resources/assets/mainframe/lang/en_us.json";
    private final Map<String,String> english=new HashMap<>();
    private final Map<String,Set<String>> problems=new TreeMap<>();
    private final Map<String,Set<String>> repeated=new LinkedHashMap<>();
    private final Map<String,List<String>> providers=new LinkedHashMap<>();
    private final Map<String,Set<String>> availability=new LinkedHashMap<>();
    private final Set<String> exported=new LinkedHashSet<>();
    private final Map<String,List<String>> expectedText=new LinkedHashMap<>();
    private final StringBuilder output=new StringBuilder();
    private final Path root;
    private String context="Navigation";

    private HelpExport(Path root,String[] args) throws IOException {
        this.root=root;
        for(String version:VERSIONS){
            String adapter=Files.readString(root.resolve("platform/"+version+"/src/main/java/net/sprocketgames/mainframe/terminal/StationPlatform.java"));
            var matcher=Pattern.compile("id\\.equals\\(\"([a-z0-9_]+)\"\\)").matcher(adapter);
            var ids=matcher.results().map(match->match.group(1)).distinct().toList();
            if(ids.isEmpty())throw new IllegalStateException("Could not read provider gates for "+version);
            providers.put(version,ids);
        }
        var base=Language.getInstance();
        var namespaces=new LinkedHashSet<String>();
        providers.values().forEach(namespaces::addAll);
        try(var input=Files.newInputStream(root.resolve(LOCALE))){
            Language.loadFromJson(input,english::put);
        }
        // Optional dependencies provide the display names for native item and resource examples.
        for(int i=3;i<args.length;i++){
            try(var zip=new ZipFile(args[i])){
                for(String ns:namespaces){
                    var entry=zip.getEntry("assets/"+ns+"/lang/en_us.json");
                    if(entry!=null)try(var input=zip.getInputStream(entry)){
                        Language.loadFromJson(input,english::putIfAbsent);
                    }
                }
            }
        }
        Language.inject(new Language(){
            @Override public String getOrDefault(String key,String fallback){
                String value=english.getOrDefault(key,base.getOrDefault(key,fallback));
                if(!has(key) || value.isBlank())problem(key);
                return value;
            }
            @Override public boolean has(String key){return english.containsKey(key) || base.has(key);}
            @Override public boolean isDefaultRightToLeft(){return false;}
            @Override public FormattedCharSequence getVisualOrder(FormattedText text){return base.getVisualOrder(text);}
        });
    }

    private void problem(String key){
        problems.computeIfAbsent(key,ignored->new TreeSet<>()).add(context);
    }

    private static String tr(String key,Object... args){return Component.translatable(key,args).getString();}
    private static String help(String key,Object... args){return DesktopReference.text(key,args);}
    private void line(String value){output.append(value).append('\n');}
    private void gap(){line("");}
    private static String md(String text){
        return text.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
                .replace("\\","\\\\").replace("*","\\*").replace("_","\\_")
                .replace("[","\\[").replace("]","\\]").replace("\u0060","\\\u0060");
    }
    private static String anchor(String id){return "help-"+id.replace('.','-').replace('_','-');}
    private void heading(int level,String title){line("#".repeat(level)+" "+md(title));gap();}
    private void annotation(String value){line("> **Interface:** "+value);gap();}
    private void body(String value,String article){
        if(value.isBlank())problem("Empty body: "+article);
        for(String paragraph:value.split("\n\n")){
            if(!paragraph.isBlank())repeated.computeIfAbsent(paragraph,ignored->new LinkedHashSet<>()).add(article);
            if(Pattern.compile("%(?:\\d+\\$)?s\\b").matcher(paragraph).find())problem("Unresolved format: "+paragraph);
        }
        line(md(value));gap();
    }
    private void resources(String family,List<String> ids){
        for(String id:ids){
            var pieces=id.split(":",2);
            String name=id;
            var language=Language.getInstance();
            var prefix=pieces[0]+"."+pieces[1].replace('/','.');
            List<String> keys=switch(family){
                case "fluid" -> List.of("fluid_type."+prefix,"fluid."+prefix,"block."+prefix);
                case "chemical" -> List.of("chemical."+prefix,"gas."+prefix);
                default -> List.of("item."+prefix,"block."+prefix);
            };
            for(String key:keys)if(language.has(key)){
                name=tr(key);
                break;
            }
            if(name.equals(id))annotation("Resource label supplied by the installed registry: "+md(id)+".");
            else {
                boolean optional=providers.values().stream().anyMatch(idsForVersion->idsForVersion.contains(pieces[0]));
                line("- "+md(name+" · "+id)+(optional?" *(requires "+md(help("mod."+pieces[0]))+")*":""));
            }
        }
        if(!ids.isEmpty())gap();
    }

    private void diagram(String id){
        var nodes=HelpCircuit.forArticle(id);
        if(nodes.isEmpty())return;
        heading(4,help("diagram"));
        annotation("The diagram shows signal flow from the numbered source nodes to each downstream node.");
        for(int i=0;i<nodes.size();i++){
            var node=nodes.get(i);
            String label=tr("mainframe.station.node."+DesktopReference.key(node.kind()));
            String detail=help("flow."+node.detail());
            String edges=Arrays.stream(node.sources()).mapToObj(source->Integer.toString(source+1))
                    .collect(java.util.stream.Collectors.joining(", "));
            line((i+1)+". **"+md(label)+"** · "+md(detail)
                    +(edges.isEmpty()?"":" *(Incoming from node "+edges+")*"));
        }
        gap();
    }

    private void cableDiagram(){
        annotation("Two wiring diagrams compare a cable branching directly at a junction with the same branch split by a switch.");
        line("- "+md(help("cables.diagram_direct")));
        line("- "+md(help("cables.diagram_switch")));
        line("  - "+md(help("cables.diagram_device")));
        gap();
    }

    private void liveBadges(){
        heading(4,help("actual"));
        annotation("MainFrame OS only. Values depend on the current computer. Angle-bracketed terms below stand for live values.");
        for(String key:List.of("thermal","thermal_warm","thermal_hot","usage","slots","storage","no_drive")){
            Object[] values=switch(key){
                case "usage","slots","storage" -> new Object[]{"<used>","<capacity>"};
                default -> new Object[]{"<temperature>"};
            };
            line("- "+md(help(key,values)));
        }
        gap();
        for(String key:List.of("cool_tip","warm_tip","hot_tip","work_tip","slots_tip","storage_tip"))
            line("- "+md(help(key)));
        line("- "+md(tr("mainframe.station.unavailable"))+" *(temperature unavailable)*");
        gap();
    }

    private void article(DesktopReference.Entry entry,List<DesktopReference.Entry> reference){
        String id=entry.id();
        context=id;
        if(!exported.add(id))throw new IllegalStateException("Duplicate exported article: "+id);
        line("<a id=\""+anchor(id)+"\"></a>");
        heading(3,entry.title());
        String provider=id.startsWith("integration.")?id.substring("integration.".length()):
                entry.input()==null?"":DesktopReference.provider(entry.input());
        if(!provider.isEmpty())annotation("Requires "+md(help("mod."+provider))+" on Minecraft "+String.join(", ",providers.entrySet().stream()
                .filter(version->version.getValue().contains(provider)).map(Map.Entry::getKey).toList())+".");
        boolean chapter=id.startsWith("chapter.");
        List<String> textInOrder=new ArrayList<>();
        textInOrder.add("### "+md(entry.title()));
        textInOrder.add(md(entry.text()));
        for(var part:entry.parts()){
            textInOrder.add("#### "+md(help(part.heading())));
            textInOrder.add(md(part.body()));
        }
        expectedText.put(id,textInOrder);
        if(!chapter && (entry.input()!=null || !entry.action().isEmpty()))
            annotation("MainFrame OS only. **"+md(help("matches"))+"** opens Devices filtered to this capability.");
        body(entry.text(),id);
        var examples=DesktopReference.constructionExamples(id);
        for(var layout:examples){
            String title=tr("mainframe.board."+layout.key());
            String button=examples.size()==1?help("construction_guide"):help("construction_example",title);
            annotation("**"+md(button)+"** opens "+md(title)+" ("+md(layout.key())+") in the construction guide.");
        }
        if(entry.section()==DesktopReference.Section.INTEGRATIONS){
            heading(4,help("mod_readings"));
            annotation("Each entry opens that reading's reference article in the reading pane.");
            for(var candidate:reference)if(candidate.input()!=null && provider.equals(DesktopReference.provider(candidate.input())))
                line("- ["+md(candidate.title())+"](#"+anchor(candidate.id())+")");
            gap();
        }
        boolean app=entry.section()==DesktopReference.Section.APPLICATIONS;
        if(DesktopReference.showsIntroEquipment(entry)){
            heading(4,help("equipment_examples"));
            resources("item",entry.equipment());
        }
        for(var part:entry.parts()){
            if(id.equals("input.item_count") && part.heading().equals("cube"))
                annotation("The following section appears only with Mekanism installed.");
            heading(4,help(part.heading()));
            body(part.body(),id);
            if(part.heading().equals("compatible") && !entry.equipment().isEmpty())
                heading(4,help("equipment_examples"));
            if(part.heading().equals("compatible") || part.heading().equals("needs") || part.heading().equals("requires") && app)
                resources("item",entry.equipment());
            if(part.heading().equals("how"))resources(DesktopReference.resourceFamily(entry),entry.resources());
            if(part.heading().equals("settings_heading"))diagram(id);
            if(part.heading().equals("cables.rules"))cableDiagram();
        }
        if(DesktopReference.showsLiveSummary(entry))liveBadges();
        if(app)annotation("MainFrame OS only. **"+md(tr("mainframe.station.hardware"))+"** opens Hardware.");
    }

    private void generate() throws IOException{
        var allProviders=providers.values().stream().flatMap(Collection::stream).distinct().toList();
        var base=DesktopReference.catalog(List.of());
        var full=DesktopReference.catalog(allProviders);
        var chapters=DesktopReference.chapters();
        var tree=new LinkedHashMap<DesktopReference.HelpGroup,List<DesktopReference.Entry>>();
        for(var group:DesktopReference.HelpGroup.values())tree.put(group,new ArrayList<>());
        for(var entry:chapters)tree.get(DesktopReference.helpGroup(entry)).add(entry);
        for(var entry:full)tree.get(DesktopReference.helpGroup(entry)).add(entry);
        for(var version:providers.entrySet()){
            for(var entry:DesktopReference.catalog(version.getValue()))
                availability.computeIfAbsent(entry.id(),ignored->new LinkedHashSet<>()).add(version.getKey());
        }
        heading(1,"MainFrame Help export");
        line(tree.size()+" categories, "+chapters.size()+" progression chapters and "+base.size()+" standard reference articles. "
                +(full.size()-base.size())+" additional reference articles are available across optional integrations for "
                +full.size()+" reference articles total.");gap();
        for(var version:providers.entrySet()){
            int count=DesktopReference.catalog(version.getValue()).size();
            line("- Minecraft "+version.getKey()+": "+count+" reference articles with all supported integrations enabled ("
                    +String.join(", ",version.getValue().stream().map(id->help("mod."+id)).toList())+").");
        }
        gap();
        line("Player-facing English follows the Help catalogue and keeps the order of individual article sections. "
                +"Interface notes describe controls, conditions and live data. Optional articles appear only when their provider is installed. "
                +"Equipment icons are represented by their display labels and registry IDs.");gap();
        annotation("Opening full Help without a saved article shows the introductory chapter with Getting started expanded. Later visits restore the saved article and category choices, while contextual Help opens the relevant topic. **"+md(help("search_help"))+
                "** searches chapters and reference articles. **"+md(help("none"))+"** appears when no results match. "
                +"The title-bar × closes the window in MainFrame OS or returns to Minecraft from the Guide Tablet.");
        heading(2,"Contents");
        for(var category:tree.entrySet()){
            var group=category.getKey();
            line("- ["+md(help(DesktopReference.groupKey(group)))+"](#"+anchor("category."+group.name().toLowerCase(Locale.ROOT))+")");
            int step=0;
            for(var entry:category.getValue()){
                String number=group==DesktopReference.HelpGroup.GETTING_STARTED?(++step)+". ":"";
                line("  - ["+number+md(entry.title())+"](#"+anchor(entry.id())+")");
            }
        }
        line("- [Documentation audit](#documentation-audit)");gap();
        for(var category:tree.entrySet()){
            var group=category.getKey();
            line("<a id=\""+anchor("category."+group.name().toLowerCase(Locale.ROOT))+"\"></a>");
            heading(2,help(DesktopReference.groupKey(group)));
            if(group==DesktopReference.HelpGroup.INTEGRATIONS)
                annotation("With no supported integrations loaded, the expanded category displays: "+md(help("no_integrations")));
            for(var entry:category.getValue())article(entry,full);
        }
        var expected=new LinkedHashSet<String>();
        for(var entry:chapters)if(!expected.add(entry.id()))throw new IllegalStateException(entry.id());
        for(var entry:full)if(!expected.add(entry.id()))throw new IllegalStateException(entry.id());
        if(!expected.equals(exported) || !exported.containsAll(availability.keySet()))
            throw new IllegalStateException("Export does not cover the full catalogue");
        audit(base,full);
    }

    private void audit(List<DesktopReference.Entry> base,List<DesktopReference.Entry> full) throws IOException{
        heading(2,"Documentation audit");
        line("This section records editorial and implementation findings. It does not change the player-facing text above.");gap();
        heading(3,"Coverage and localisation");
        line("Validated "+exported.size()+" unique article and chapter IDs. Reference articles follow catalogue ranks. New unranked entries follow the ranked entries in title and ID order. The chapters retain their explicit progression order.");gap();
        if(problems.isEmpty())line("No missing, empty, or unresolved translations detected in the rendered catalogue and its exported controls.");
        else for(var problem:problems.entrySet())line("- "+md(problem.getKey())+" · "+md(String.join(", ",problem.getValue()))
                +" ([locale](../"+LOCALE+"), [catalogue](../"+CATALOGUE+"), [renderer](../"+SCREEN+")).");
        gap();
        var defaultById=new HashMap<String,DesktopReference.Entry>();
        for(var entry:base)defaultById.put(entry.id(),entry);
        heading(3,"Conditional differences");
        line("The full catalogue above shows the superset. Version-specific additions come from each platform's provider gate. Existing common articles also change in these cases:");gap();
        for(var entry:full){
            var plain=defaultById.get(entry.id());
            if(plain==null)continue;
            if(!plain.equipment().equals(entry.equipment()) || !plain.parts().equals(entry.parts())){
                line("- "+md(entry.title())+" ("+md(entry.id())+") has conditional equipment examples or sections ("
                        +"[catalogue](../"+CATALOGUE+")).");
            }
        }
        gap();
        heading(3,"Repeated player-facing paragraphs");
        line("These exact repeats occur in more than one article. Shared measurement instructions can be intentional. Titles below the excerpt identify the affected article IDs.");gap();
        for(var repeatedBody:repeated.entrySet()){
            var articles=repeatedBody.getValue();
            if(articles.size()<2)continue;
            var paragraph=repeatedBody.getKey();
            var keys=english.entrySet().stream().filter(e->e.getKey().startsWith("mainframe.help.")
                    && Arrays.asList(e.getValue().split("\n\n")).contains(paragraph))
                    .map(Map.Entry::getKey).sorted().toList();
            line("- "+md(paragraph)+"  ");
            line("  "+String.join(", ",articles.stream().map(id->"["+md(id)+"](#"+anchor(id)+")").toList())
                    +(keys.isEmpty()?"":" · "+String.join(", ",keys.stream().map(HelpExport::md).toList()))
                    +" ([catalogue](../"+CATALOGUE+")).");
        }
        gap();
        line(Files.readString(root.resolve("tools/help-export-audit.md")).stripTrailing());
    }

    private void validateFile(Path file) throws IOException{
        String document=Files.readString(file).replace("\r\n","\n");
        var matcher=Pattern.compile("(?m)^<a id=\"(help-[^\"]+)\"></a>$").matcher(document);
        var anchors=new ArrayList<String>();
        matcher.results().map(match->match.group(1)).filter(id->!id.startsWith("help-category-")).forEach(anchors::add);
        if(!anchors.equals(exported.stream().map(HelpExport::anchor).toList()))
            throw new IllegalStateException("Document is missing entries, contains duplicates, or differs from catalogue order");
        for(var entry:expectedText.entrySet()){
            String id=entry.getKey(), anchor="<a id=\""+anchor(id)+"\"></a>";
            int cursor=document.indexOf(anchor)+anchor.length();
            int end=document.indexOf("\n<a id=",cursor);
            if(end<0)end=document.indexOf("\n## Documentation audit",cursor);
            for(String fragment:entry.getValue()){
                int next=document.indexOf(fragment,cursor);
                if(next<0 || next+fragment.length()>end)
                    throw new IllegalStateException("Exported wording or section order differs for "+id+": "+fragment);
                cursor=next+fragment.length();
            }
        }
    }

    public static void main(String[] args) throws IOException{
        Path root=Path.of(args[0]), file=root.resolve("docs/MAINFRAME_HELP_EXPORT.md");
        var export=new HelpExport(root,args);
        export.generate();
        if(args[2].equals("exportHelp"))Files.writeString(file,export.output);
        export.validateFile(file);
        System.out.println("PASS Help export on "+args[1]+": "+export.exported.size()+" entries in catalogue order");
    }
}
