package net.sprocketgames.mainframe.hardware;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

/** Public route definitions paired with the viewer's current material knowledge. */
public record MaterialRouteView(List<Family> families, List<Route> routes) {
    public static final MaterialRouteView EMPTY = new MaterialRouteView(List.of(), List.of());

    public record Family(String id, String name, String icon, int gpuWork, int vramMb, int storageMb) {}
    public record Setup(List<String> attachments, String calibration) {}
    public record Requirement(String type,int required,List<String> inputs,List<String> machines,String advancement,String text) {}
    public record Route(String family, Setup setup, boolean unlocked, String id, String output,
                        int processed, Requirement requirement, int signatures, int yield, int cpuWork, int gpuWork,
                        int synthesisWork, int sizeMb) {
        public long totalCpuWork(){return cpuWork+(long)synthesisWork*yield;}
    }

    public static MaterialRouteView read(ServerLevel level, UUID player){
        var families = MaterialCatalogue.families().values().stream()
                .sorted(java.util.Comparator.comparing(MaterialCatalogue.Family::id,MaterialCatalogue::compareFamilies))
                .map(family -> {
                    var mining = MiningCatalogue.resources().get(family.id());
                    return new Family(family.id(), family.name(), family.icon(), mining.miningSteps(),
                            mining.vramMb(), mining.signatureSizeMb());
                }).toList();
        var routes = MaterialCatalogue.routesByFamily().stream()
                .map(material -> route(material, MaterialResearch.visible(level, player, material))).toList();
        return new MaterialRouteView(families, routes);
    }

    public static Route route(MaterialCatalogue.Material material, MaterialResearch.Discovery discovery){
        var route = material.simulation();
        var unlock=material.unlock();
        var requirement=new Requirement(unlock.type(),unlock.required(),unlock.inputs(),unlock.machines(),
                unlock.advancement(),unlock.requirement());
        var setup=new Setup(route.attachments().stream().sorted().toList(),route.calibration());
        return new Route(route.family(),setup,discovery.unlocked(),material.id(),material.output(),discovery.processed(),
                requirement,route.signatures(),route.yield(),route.cpuWork(),route.gpuWork(),
                material.synthesisWork(),material.sizeMb());
    }
}
