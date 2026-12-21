package net.sprocketgames.mainframe.hardware;

import java.util.*;
import net.sprocketgames.mainframe.core.MaterialDataStorage.*;
import net.sprocketgames.mainframe.core.SignaturePlatter;
import net.sprocketgames.mainframe.terminal.ProductionView;

/** Operations on authorised, physically mounted Material Data platters. */
public final class MaterialData {
    private MaterialData(){}

    static List<DriveEntity> mounted(CpuEntity cpu,UUID actor){
        return MiningService.allowed(cpu,actor)?cpu.mounts.mounted(actor).stream().filter(DriveEntity::mining).toList():List.of();
    }

    public static List<DriveEntity> biological(CpuEntity cpu,UUID actor){
        return MiningService.allowed(cpu,actor)?cpu.mounts.mounted(actor).stream().filter(DriveEntity::biological).toList():List.of();
    }
    public static Map<Signature,Integer> biologicalStock(CpuEntity cpu,UUID actor){
        return stock(biological(cpu,actor));
    }
    public static int count(CpuEntity cpu,UUID actor,Signature signature){
        return mounted(cpu,actor).stream().mapToInt(disk->disk.signatures().count(signature)).sum();
    }
    public static Map<Signature,Integer> stock(CpuEntity cpu,UUID actor){
        return stock(mounted(cpu,actor));
    }

    /** Only competing pre-family routes require comparing aggregate stock before reservation. */
    public static Map<Signature,Integer> redemptionStock(CpuEntity cpu,UUID actor){
        var disks=mounted(cpu,actor);
        for(var disk:disks)if(disk.signatures().hasIndividualSignatures())return stock(disks);
        return Map.of();
    }

    private static Map<Signature,Integer> stock(List<DriveEntity> disks){
        var totals=new HashMap<Signature,Integer>();
        for(var disk:disks)for(var key:disk.signatures().signatures())
            totals.merge(key,disk.signatures().count(key),Integer::sum);
        return totals;
    }

    public static String shortage(CpuEntity cpu,UUID actor,Signature input,int quantity){
        return shortage(cpu,actor,input,quantity,false);
    }
    public static String shortage(CpuEntity cpu,UUID actor,Signature input,int quantity,boolean bio){
        var disks=bio?biological(cpu,actor):mounted(cpu,actor);
        if(disks.isEmpty())return "no_storage";
        int stock=0,available=0;
        for(var disk:disks){
            var platter=disk.signatures();
            stock+=platter.count(input);
            available+=platter.available(input);
            if(available>=quantity)return null;
        }
        return stock>=quantity?"storage_busy":"no_data";
    }

    static DriveEntity miningDestination(CpuEntity cpu,UUID actor,int size){
        return mounted(cpu,actor).stream().filter(disk->disk.signatures().free()>=size)
                .max(Comparator.comparingInt(disk->disk.signatures().free())).orElse(null);
    }

    public static ProductionView.MaterialPage view(CpuEntity cpu,UUID actor,UUID platter,int offset){
        return view(cpu,actor,platter,offset,null);
    }

    public static ProductionView.MaterialPage view(CpuEntity cpu,UUID actor,UUID platter,int offset,Signature selection){
        var biological=platter==null?List.<DriveEntity>of():biological(cpu,actor);
        var disks=MiningService.orderedPlatters(cpu,find(biological,platter)==null?mounted(cpu,actor):biological);
        var totals=new TreeMap<Signature,int[]>(Comparator.comparing(Signature::kind)
                .thenComparing(Signature::id,MaterialCatalogue::compareFamilies));
        for(var disk:disks){
            if(platter!=null && !platter.equals(disk.identity()))continue;
            var contents=disk.signatures();
            for(var signature:contents.signatures()){
                var route=MaterialCatalogue.materials().get(signature.id());
                if(MaterialCatalogue.concealed((net.minecraft.server.level.ServerLevel)cpu.getLevel(),actor,
                        route==null?signature.id():route.output()))continue;
                var count=totals.computeIfAbsent(signature,key->new int[2]);
                count[0]+=contents.count(signature);
                count[1]+=contents.occupied(signature);
            }
        }
        int start=Math.clamp(offset,0,Math.max(0,totals.size()-ProductionView.Choices.LIMIT));
        var rows=totals.entrySet().stream().skip(start).limit(ProductionView.Choices.LIMIT)
                .map(entry->row(entry.getKey(),entry.getValue())).toList();
        var choices=disks.stream().limit(ProductionView.Choices.LIMIT)
                .map(disk->new ProductionView.DiskChoice(disk.identity(),disk.displayName(cpu))).toList();
        var selected=find(disks,platter);
        var selectedStock=selection==null?null:totals.get(selection);
        return new ProductionView.MaterialPage(rows,start,totals.size(),platter,selected==null?"":selected.displayName(cpu),choices,
                selectedStock==null?null:selection,selectedStock==null?null:row(selection,selectedStock));
    }

    private static ProductionView.MaterialRow row(Signature signature,int[] totals){
        var family=MaterialCatalogue.families().get(signature.id());
        var material=MaterialCatalogue.materials().get(signature.id());
        String icon=family!=null?family.icon():material!=null?material.output():signature.id();
        return new ProductionView.MaterialRow(signature,totals[0],totals[1],family==null?"":family.name(),icon);
    }

    private static DriveEntity find(List<DriveEntity> disks,UUID id){
        return disks.stream().filter(disk->disk.identity().equals(id)).findFirst().orElse(null);
    }

    public static boolean edit(CpuEntity cpu,UUID actor,UUID source,UUID destination,Signature signature,int count){
        var disks=mounted(cpu,actor);
        if(find(disks,source)==null)disks=biological(cpu,actor);
        var from=find(disks,source);
        var to=destination==null?null:find(disks,destination);
        if(from==null || destination!=null && to==null)return false;
        var stock=from.signatures();
        int quantity=count==0?stock.count(signature):count;
        try(var input=stock.reserve(signature,quantity)){
            if(input==null || !(to==null?stock.delete(input):stock.move(input,to.signatures())))return false;
            changed(cpu,from,signature);
            if(to!=null)changed(cpu,to,signature);
            return true;
        }
    }

    /** Recheck mount authority immediately before the synchronous output commit. */
    public static boolean consume(CpuEntity cpu,UUID actor,Signature signature,int quantity){
        return consume(cpu,actor,signature,quantity,false);
    }
    public static boolean consume(CpuEntity cpu,UUID actor,Signature signature,int quantity,boolean bio){
        var disks=bio?biological(cpu,actor):mounted(cpu,actor);
        var spent=SignaturePlatter.consume(disks.stream().map(DriveEntity::signatures).toList(),signature,quantity);
        if(spent.isEmpty())return false;
        for(var disk:disks)if(spent.contains(disk.signatures()))changed(cpu,disk,signature);
        cpu.mounts.repartition();
        return true;
    }

    private static void changed(CpuEntity cpu,DriveEntity disk,Signature signature){
        disk.signaturesChanged();
        cpu.mounts.signatureChanged(disk,signature.kind()==Kind.LEGACY?signature.id():null);
    }
}
