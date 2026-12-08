package net.sprocketgames.mainframe.terminal;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import net.sprocketgames.mainframe.hardware.MiningCatalogue;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.hardware.MiningService;
import net.sprocketgames.mainframe.manufacturing.ManufacturingService;

/** Viewer-owned pagination and selection. All mutations resolve the authorised device again. */
final class ProductionSession {
    UUID machine, selectedPlatter;
    int miningOffset, platterOffset, machinesOffset, miningChoiceOffset, recipeOffset;
    String miningSearch, recipeSearch;
    String targetSort=""; boolean targetDescending;
    String machineSearch="",miningSort="",inspectedTarget="";
    boolean miningDescending;
    private List<String> matchingSignatures=List.of();
    private Map<String,MiningCatalogue.Resource> signatureCatalogue;
    private String signatureQuery;
    private List<String> matchingRecipes=List.of();
    private String cachedSearch;
    private int cachedRevision;
    private boolean cachedFurnace;
    private java.util.Map<?,?> cachedMiningCatalogue;

    String handle(CpuEntity cpu, ServerPlayer player, BlockPos local, StationPacket.Edit packet) {
        if(packet.program().length>2048)return "invalid";
        ProductionView.Command c;
        try{c=StationRoom.JSON.fromJson(new String(packet.program(),StandardCharsets.UTF_8),ProductionView.Command.class);}
        catch(RuntimeException invalid){return "invalid";}
        if(c==null || c.section()==null || c.action()==null || c.id()==null || c.value()==null ||
                c.id().length()>256 || c.value().length()>256 || packet.page()<0)return "invalid";
        String section=c.section(), op=c.action();
        int page=packet.page();
        if(page>4095 && !Set.of("recipes","platters").contains(section))return "invalid";
        var subject=packet.target();
        if(local!=null && !(section.equals("jobs") || section.equals("recipes")))return "invalid";
        if(op.equals("page")){
            switch(section){
                case "mining" -> {miningOffset=page;miningSort=c.id();miningDescending=c.value().equals("desc");inspectedTarget="";}
                case "platters" -> {platterOffset=page;selectedPlatter=subject;}
                case "machines" -> {
                    machinesOffset=page;
                    machineSearch=c.value().strip();
                }
                default -> {return "invalid";}
            }
            return "";
        }
        if(section.equals("mining") && op.equals("inspect")){inspectedTarget=c.id();return "";}
        if(section.equals("targets") || section.equals("recipes")){
            if(!op.equals("search") && !op.equals("close"))return "invalid";
            String query=op.equals("close")?null:c.value().strip();
            if(section.equals("targets")){miningSearch=query;miningChoiceOffset=page; if(op.equals("search")){targetSort=c.id().replace("-","");targetDescending=c.id().startsWith("-");}}
            else {recipeSearch=query;recipeOffset=page;}
            return "";
        }
        if(section.equals("machines") && op.equals("select")){
            machine=subject.equals(StationPacket.EMPTY)?null:subject;
            recipeSearch=null;return "";
        }
        if(section.equals("platters") && op.equals("locate"))return "platter_locate";
        boolean applied=switch(section){
            case "platters" -> (op.equals("clear") || net.sprocketgames.mainframe.core.StorageUsage.Assignment.byId(op)!=null) &&
                    MiningService.partition(cpu,player.getUUID(),subject,op);
            case "mining" -> Set.of("add","enabled","priority","card","cap","remove").contains(op) &&
                    MiningService.edit(cpu,player.getUUID(),c.id(),op,c.value());
            case "jobs" -> machine!=null && machine.equals(subject) &&
                    Set.of("add","enabled","priority","batch","batch_mode","start_batch","reset","remove","rename","cpu_mode","cpu_percent","export","face","filter","unfilter").contains(op) &&
                    ManufacturingService.edit(cpu,player,machine,local,c.id(),op,c.value());
            default -> false;
        };
        if(applied && op.equals("add")){if(section.equals("mining"))miningSearch=null;else recipeSearch=null;}
        if(!applied)return "production_refused";
        if(section.equals("platters"))return op.equals("clear")?"platter_cleared":"platter_assigned";
        if(op.equals("remove"))return section.equals("mining")?"mining_removed":"recipe_removed";
        return "";
    }

    ProductionView view(CpuEntity cpu, ServerPlayer player, BlockPos local, int flags){
        return view(cpu,player,local,flags,true);
    }
    ProductionView view(CpuEntity cpu, ServerPlayer player, BlockPos local, int flags, boolean choices){
        boolean mining=(flags&2048)!=0, manufacturing=(flags&4096)!=0, storage=(flags&8192)!=0;
        if(!mining && !manufacturing && !storage)return null;
        var actor=player.getUUID();
        var directory=manufacturing && local==null?ManufacturingService.list(cpu,actor,machinesOffset,machineSearch):null;
        if(machine==null && directory!=null && !directory.rows().isEmpty())machine=directory.rows().getFirst().id();
        var detail=!manufacturing || machine==null?null:local!=null?ManufacturingService.local(player,local):
                ManufacturingService.view(cpu,player,machine);
        if(detail!=null && !detail.machine().id().equals(machine))detail=null;
        boolean synthesis=detail!=null && detail.machine().type().equals("material_synthesiser");
        return new ProductionView(mining?MiningService.view(cpu,actor,miningOffset,miningSort,miningDescending,inspectedTarget):null,
                storage?MiningService.platters(cpu,actor,platterOffset,selectedPlatter):null,
                directory,detail,
                choices && mining && miningSearch!=null?signatureChoices(cpu,actor):null,
                (choices || synthesis) && detail!=null && !detail.machine().type().equals("induction_furnace")
                        && !detail.machine().type().equals("mineral_extractor") && recipeSearch!=null
                        ?recipeChoices(player,local,detail,cpu):null,
                local!=null);
    }
    private ProductionView.Choices signatureChoices(CpuEntity cpu,UUID actor){
        if(!MiningService.allowed(cpu,actor))return choices(miningSearch,0,List.of());
        var catalogue=MiningCatalogue.resources();
        if(catalogue!=signatureCatalogue || !miningSearch.equals(signatureQuery)){
            String term=miningSearch.toLowerCase(Locale.ROOT);
            matchingSignatures=catalogue.values().stream().filter(r->MiningCatalogue.matches(r,term))
                    .map(MiningCatalogue.Resource::item).toList();
            signatureCatalogue=catalogue;signatureQuery=miningSearch;
        }
        var ids=new java.util.ArrayList<>(matchingSignatures.stream().filter(id->!MiningService.targetConfigured(cpu,id)).toList());
        java.util.Comparator<String> order=switch(targetSort){
            case "vram" -> java.util.Comparator.comparingInt(id->catalogue.get(id).vramMb());
            case "difficulty" -> java.util.Comparator.comparingInt(id->catalogue.get(id).miningDifficulty());
            case "signature_size" -> java.util.Comparator.comparingInt(id->catalogue.get(id).signatureSizeMb());
            default -> java.util.Comparator.naturalOrder();
        };
        ids.sort(targetDescending?order.reversed():order);
        int start=Math.min(miningChoiceOffset,ids.size()), end=Math.min(start+ProductionView.Choices.LIMIT,ids.size());
        int available=MiningService.largestCardVram(cpu,actor);
        var rows=ids.subList(start,end).stream().map(id->{var r=catalogue.get(id);return new ProductionView.Choice(id,id,"",0,0,List.of(),r.vramMb(),r.miningDifficulty(),r.signatureSizeMb(),available);}).toList();
        return new ProductionView.Choices(miningSearch,start,ids.size(),rows);
    }
    private static ProductionView.Choices unconfiguredChoices(String query,int offset,List<String> matches,Predicate<String> configured){
        return choices(query,offset,matches.stream().filter(configured.negate()).toList());
    }
    private static ProductionView.Choices choices(String query,int offset,List<String> matches){
        int from=Math.min(offset,matches.size());
        int to=from+Math.min(ProductionView.Choices.LIMIT,matches.size()-from);
        var rows=matches.subList(from,to).stream().map(id->new ProductionView.Choice(id,id,"")).toList();
        return new ProductionView.Choices(query,from,matches.size(),rows);
    }
    private ProductionView.Choices recipeChoices(ServerPlayer player,BlockPos local,ProductionView.MachineDetail detail,CpuEntity cpu){
        var world=(net.minecraft.server.level.ServerLevel)player.level();
        if(net.sprocketgames.mainframe.manufacturing.MachineKind.isFabrication(detail.machine().type()))
            return ManufacturingService.fabricationChoices(world,detail.machine().type(),recipeSearch,recipeOffset);
        boolean furnace=detail.machine().type().equals("induction_furnace");
        int revision=ManufacturingService.catalogueRevision();
        var mining=MiningCatalogue.resources();
        if(!recipeSearch.equals(cachedSearch) || cachedFurnace!=furnace || cachedRevision!=revision ||
                !furnace && cachedMiningCatalogue!=mining){
            matchingRecipes=ManufacturingService.matchingOutputs(world,furnace,recipeSearch);
            cachedSearch=recipeSearch;
            cachedFurnace=furnace;
            cachedRevision=revision;
            cachedMiningCatalogue=mining;
        }
        var configured=new java.util.HashSet<String>();
        for(var job:detail.jobs())configured.add(job.item());
        var availability=furnace?null:ManufacturingService.signatureAvailability(cpu,player,local,detail.machine().id());
        var choices=unconfiguredChoices(recipeSearch,recipeOffset,matchingRecipes,id->configured.contains(id)
                || !furnace && mining.get(id).legacy() && !MiningService.has(cpu,player.getUUID(),id));
        if(availability==null)return choices;
        var rows=choices.rows().stream().map(choice->new ProductionView.Choice(choice.id(),choice.item(),choice.input(),
                0,0,List.of(),0,0,0,0,availability.applyAsLong(choice.item()))).toList();
        return new ProductionView.Choices(choices.query(),choices.start(),choices.total(),rows);
    }
}
