package net.sprocketgames.mainframe.hardware;

import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

/** Public route definitions paired with the viewer's current material knowledge. */
public record MaterialRouteView(List<Family> families, List<Route> routes,List<BiologicalCatalogue.Display> biology) {
    public MaterialRouteView(List<Family> families,List<Route> routes){this(families,routes,List.of());}
    public static final MaterialRouteView EMPTY = new MaterialRouteView(List.of(), List.of());

    public record Family(String id, String name, String icon, int gpuWork, int vramMb, int storageMb,String sprite) {}
    public record Setup(List<String> attachments, String calibration) {}
    public record Requirement(String type,int required,List<String> inputs,List<String> machines,String advancement,String text) {}
    public record Route(String family, Setup setup, boolean unlocked, String id, String output,
                        int processed, Requirement requirement, int signatures, int yield, int cpuWork, int gpuWork,
                        int synthesisWork, int sizeMb,int minMips,boolean mystery,String hint,DiscoveryRules.Preview preview) {
        public Route anonymous(int index){
            return new Route("",new Setup(List.of(),"none"),false,"?"+index,"",0,null,0,0,0,0,0,0,0,true,hint,preview);
        }
        public long totalCpuWork(){return cpuWork+(long)synthesisWork*yield;}
    }

    public static MaterialRouteView read(ServerLevel level, UUID player){
        var families = MaterialCatalogue.families().values().stream()
                .sorted(java.util.Comparator.comparing(MaterialCatalogue.Family::id,MaterialCatalogue::compareFamilies))
                .map(family -> {
                    var mining = MiningCatalogue.resources().get(family.id());
                    return new Family(family.id(), family.name(), family.icon(), mining.miningSteps(),
                            mining.vramMb(), mining.signatureSizeMb(),family.sprite());
                }).toList();
        var routes = MaterialCatalogue.routesByFamily().stream()
                .map(material -> route(material, MaterialResearch.visible(level, player, material),
                        item->MaterialCatalogue.concealed(level,player,item))).filter(java.util.Objects::nonNull).toList();
        return new MaterialRouteView(families, routes,BiologicalCatalogue.visible(level,player));
    }

    public static Route route(MaterialCatalogue.Material material, MaterialResearch.Discovery discovery){
        return route(material,discovery,item->false);
    }

    private static Route route(MaterialCatalogue.Material material,MaterialResearch.Discovery discovery,
                               java.util.function.Predicate<String> concealed){
        var route = material.simulation();
        var unlock=material.unlock();
        var requirement=unlock.inputs().stream().anyMatch(concealed)
                ?new Requirement("concealed",0,List.of(),List.of(),"","")
                :new Requirement(unlock.type(),unlock.required(),unlock.inputs(),unlock.machines(),
                unlock.advancement(),unlock.requirement());
        var setup=new Setup(route.attachments().stream().sorted().toList(),route.calibration());
        var rules=material.rules();
        var preview=rules.preview(discovery.unlocked());
        if(!discovery.unlocked()){
            if(rules.visibility().equals("hidden"))return null;
            if(rules.visibility().equals("undiscovered"))
                return new Route(route.family(),setup,false,"","",0,null,0,0,0,0,0,0,0,true,rules.hint(),preview);
        }
        return new Route(route.family(),setup,discovery.unlocked(),material.id(),material.output(),discovery.processed(),
                requirement,route.signatures(),route.yield(),route.cpuWork(),route.gpuWork(),
                material.synthesisWork(),material.sizeMb(),route.minMips(),false,rules.hint(),preview);
    }
}
