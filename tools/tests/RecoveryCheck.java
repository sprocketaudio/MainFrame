package net.sprocketgames.mainframe.manufacturing;

import com.google.gson.Gson;
import java.nio.file.Files;
import java.nio.file.Path;

public final class RecoveryCheck {
    public static void main(String[] args) throws Exception {
        batchEdits();
        check(RecoveryRecipes.modeFor(true,false,false).equals("standard"),"bare furnace");
        check(RecoveryRecipes.modeFor(true,false,true).equals("standard"),"injector alone");
        check(RecoveryRecipes.modeFor(true,true,false).equals("precision"),"regulator alone");
        check(RecoveryRecipes.modeFor(true,true,true).equals("assisted"),"both attachments");
        check(RecoveryRecipes.modeFor(false,true,false).equals("unavailable"),"unloaded attachment");
        check(RecoveryRecipes.furnaceSupports("standard",false),"ordinary smelting remains available");
        for(var mode:new String[]{"precision","assisted"}){
            check(!RecoveryRecipes.furnaceSupports(mode,false),mode+" rejects ordinary-only materials");
            check(RecoveryRecipes.furnaceSupports(mode,true),mode+" accepts defined recovery");
        }
        check(!RecoveryRecipes.furnaceSupports("unavailable",true),"unknown configuration cannot accept recovery");
        check(waiting(1,1,0,1,0,1)==null,"single ordinary input can complete");
        check(waiting(1,1,0,0,0,1).equals("Missing input"),"ordinary missing input");
        var gson=new Gson();
        for(var metal:new String[]{"iron","copper","gold"}){
            var path=Path.of("../../common/src/main/resources/data/mainframe/metal_recovery",metal+".json");
            var data=gson.fromJson(Files.readString(path),RecoveryRecipes.Stages.class);
            check(data.input().equals("minecraft:raw_"+metal),"raw input");
            check(data.output().equals("minecraft:"+metal+"_ingot"),"finished output");
            check(data.reagent().equals("mainframe:mineral_flux"),"mineral flux");
            check(data.precision().equals(new RecoveryRecipes.Batch(2,3,0,800)),"precision cost");
            check(data.assisted().equals(new RecoveryRecipes.Batch(2,4,1,1600)),"assisted cost");
            check(data.base()==null,"raw metal preserves native standard smelting");
            check(data.equals(gson.fromJson(gson.toJson(data),RecoveryRecipes.Stages.class)),"recipe persistence");
            int inputs=metal.equals("copper")?1:4, equivalent=metal.equals("copper")?8:10;
            for(var prefix:new String[]{"","deepslate_"}){
                var ore=prefix+metal+"_ore";
                var recipe=gson.fromJson(Files.readString(path.resolveSibling(ore+".json")),RecoveryRecipes.Stages.class);
                check(recipe.input().equals("minecraft:"+ore) && recipe.output().equals(data.output()),"metal ore IDs");
                check(recipe.base().equals(new RecoveryRecipes.Batch(inputs,equivalent,0,200*equivalent)),"standard ore batch");
                check(recipe.precision().equals(new RecoveryRecipes.Batch(inputs,3*equivalent/2,0,400*equivalent)),"precision ore batch");
                check(recipe.assisted().equals(new RecoveryRecipes.Batch(inputs,2*equivalent,equivalent/2,800*equivalent)),"assisted ore batch");
                check(ProductionCatalogue.yieldLabel(recipe.precision(),inputs,equivalent,3,2,"1.5").equals("1.5"),
                        "precision multiplier uses output per input");
                check(ProductionCatalogue.yieldLabel(recipe.assisted(),inputs,equivalent,2,1,"2").equals("2"),
                        "enhanced multiplier uses output per input");
                check(waiting(inputs,2*equivalent,equivalent/2,inputs,equivalent/2-1,64)
                        .equals("Waiting for reagent"),"ore batch requires all flux");
            }
        }
        check(waiting(2,3,0,1,0,3).equals("Missing input"),"incomplete batch");
        check(waiting(2,4,1,2,0,4).equals("Waiting for reagent"),"missing reagent");
        check(waiting(2,4,1,2,1,3).equals("Output full"),"incomplete output capacity");
        int stock=1, completed=0;
        for(int job=0;job<4;job++){
            if(waiting(2,4,1,2,stock,4)==null){stock--;completed++;}
        }
        check(stock==0 && completed==1,"four parallel completions cannot spend the same reagent");
        extraction(gson);
        signatureCompatibility();
        fabricationRules();
        if(Runtime.version().feature()>=25)restoredIngredientBuffers();
        System.out.println("Recovery modes, recipes and batch accounting checks passed");
    }

    private static void batchEdits(){
        check(ManufacturingService.batchEdit(64,43,"start_batch","0")==null,
                "invalid quantity preserves the batch");
        check(new ManufacturingService.BatchEdit(0,43).equals(ManufacturingService.batchEdit(64,43,"batch_mode","unlimited")),
                "unlimited removes the production limit");
        var fresh=new ManufacturingService.BatchEdit(25,0);
        check(fresh.equals(ManufacturingService.batchEdit(0,43,"start_batch","25")),
                "confirm starts a fresh fixed batch");
        check(fresh.equals(ManufacturingService.batchEdit(25,12,"start_batch","25")),
                "confirm restarts even when the quantity is unchanged");
        check(fresh.equals(ManufacturingService.batchEdit(64,64,"start_batch","25")),
                "completed batch can restart with a changed target");
    }

    private static String waiting(int in,int out,int reagent,int inputStock,int reagentStock,int room){
        return RecoveryRecipes.batchWait(in,out,reagent,inputStock,reagentStock,room);
    }

    private static void extraction(Gson gson) throws Exception {
        var path=Path.of("../../common/src/main/resources/data/mainframe/mineral_extraction");
        var ids=new java.util.HashSet<String>();
        try(var files=Files.list(path)){
            for(var file:files.sorted().toList()){
                var row=gson.fromJson(Files.readString(file),RecoveryRecipes.Extraction.class);
                check(ids.add(row.input()),"distinct extraction input");
                check(!row.output().endsWith("_ore") && row.reagent().equals("mainframe:cinder_salts"),"finished output and salts");
                check(row.select("unavailable")==null,"suspend if attachment state is unavailable");
                var base=row.select("standard");
                var precision=row.select("precision");
                var assisted=row.select("assisted");
                String ore=row.input().split(":",2)[1].replace("deepslate_","");
                var expected=switch(ore){
                    case "coal_ore","diamond_ore","emerald_ore","nether_quartz_ore","amethyst_ore" ->
                        java.util.List.of(new RecoveryRecipes.Batch(2,3,0,400),
                                new RecoveryRecipes.Batch(4,9,0,1600),new RecoveryRecipes.Batch(2,6,1,1600));
                    case "cinderglass_deposit","silverspar_deposit" ->
                        java.util.List.of(new RecoveryRecipes.Batch(2,6,0,400),
                                new RecoveryRecipes.Batch(4,18,0,1600),new RecoveryRecipes.Batch(2,12,1,1600));
                    case "palestone","cinderstone" -> java.util.List.of(new RecoveryRecipes.Batch(1,2,0,200),
                            new RecoveryRecipes.Batch(1,3,0,400));
                    case "redstone_ore" -> java.util.List.of(new RecoveryRecipes.Batch(1,5,0,200),
                            new RecoveryRecipes.Batch(1,6,0,400),new RecoveryRecipes.Batch(1,8,1,800));
                    case "lapis_ore" -> java.util.List.of(new RecoveryRecipes.Batch(1,10,0,200),
                            new RecoveryRecipes.Batch(1,15,0,400),new RecoveryRecipes.Batch(1,20,1,800));
                    default -> throw new AssertionError("Unexpected extractor ore: "+ore);
                };
                check(expected.equals(assisted==null?java.util.List.of(base,precision):java.util.List.of(base,precision,assisted)),"exact stage counts and costs for "+row.input());
                var viewer=new java.util.LinkedHashSet<ProductionCatalogue.Row>();
                ProductionCatalogue.add(viewer,"mineral_extractor","standard",row.input(),row.output(),"",base,"1");
                ProductionCatalogue.add(viewer,"mineral_extractor","precision",row.input(),row.output(),"",precision,"1.5");
                ProductionCatalogue.add(viewer,"mineral_extractor","assisted",row.input(),row.output(),row.reagent(),assisted,"2");
                check(viewer.size()==expected.size(),"JEI receives exactly the supported stages");
                for(var recipe:viewer){
                    if(recipe.stage().equals("standard"))check(recipe.attachments().isEmpty() && recipe.reagents()==0,"standard without reagent or attachments");
                    if(recipe.stage().equals("precision"))check(recipe.attachments().equals(java.util.List.of("mainframe:resonance_controller")) && recipe.reagents()==0,"precision attachment and no reagent");
                    if(recipe.stage().equals("assisted"))check(recipe.attachments().equals(java.util.List.of("mainframe:resonance_controller","mainframe:reagent_injector","mainframe:attachment_connector")) && recipe.reagents()==1 && recipe.reagent().equals("mainframe:cinder_salts"),"enhanced attachments and reagent");
                }
                for(var batch:expected){
                    check(waiting(batch.inputs(),batch.outputs(),batch.reagent(),batch.inputs()-1,1,batch.outputs())
                            .equals("Missing input"),"partial batch must wait");
                    check(waiting(batch.inputs(),batch.outputs(),batch.reagent(),batch.inputs(),batch.reagent(),batch.outputs())==null,
                            "complete batch can run");
                }
                if(assisted==null){
                    check(ore.equals("palestone") || ore.equals("cinderstone"),"only reagent rocks omit enhanced processing");
                    check(row.select("assisted")==null,"enhanced mode cannot fall back to a lower recipe");
                    continue;
                }
                int n=assisted.inputs(), out=assisted.outputs();
                check(waiting(n,out,1,n,1,out)==null,"complete batch");
                check(waiting(n,out,1,n-1,1,out).equals("Missing input"),"removed ore");
                check(waiting(n,out,1,n,0,out).equals("Waiting for reagent"),"lost reagent before completion");
                check(waiting(n,out,1,n,1,out-1).equals("Output full"),"blocked output");
            }
        }
        var tag=Path.of("../../common/src/main/resources/data/mainframe/tags/item/extractable_mineral_ores.json");
        var values=com.google.gson.JsonParser.parseString(Files.readString(tag)).getAsJsonObject().getAsJsonArray("values");
        var tagged=new java.util.HashSet<String>();
        values.forEach(value->tagged.add(value.getAsString()));
        check(ids.size()==16 && ids.equals(tagged),"all 16 catalogue inputs are tagged");
        check(!tagged.contains("minecraft:diamond") && !tagged.contains("minecraft:emerald"),"finished gems rejected");
        System.out.println("Extractor catalogue, batch costs and completion checks passed");
    }

    private static void check(boolean value,String message){
        if(!value)throw new AssertionError(message);
    }

    private static void fabricationRules(){
        var ingredients=java.util.List.of(new FabricationRecipes.Ingredient(java.util.List.of("mainframe:circuit_board"),2),
                new FabricationRecipes.Ingredient(java.util.List.of("mainframe:silverspar"),1),
                new FabricationRecipes.Ingredient(java.util.List.of("minecraft:redstone"),1));
        var wafer=new FabricationRecipes.Recipe("mainframe:press/logic_wafer","industrial_press",ingredients,
                "mainframe:silicon_wafer",4,800);
        var alternate=new FabricationRecipes.Recipe("example:alternate","industrial_press",ingredients,
                wafer.output(),wafer.count(),wafer.work());
        var revised=new FabricationRecipes.Recipe(wafer.id(),wafer.machine(),ingredients,
                wafer.output(),wafer.count(),801);
        check(!wafer.fingerprint().equals(alternate.fingerprint()),"distinct recipes with the same product keep distinct IDs");
        check(!wafer.fingerprint().equals(revised.fingerprint()),"recipe reload invalidates old work");
        int[] stock={5,2,2};
        check("Missing input".equals(wafer.waiting(i->i==1?0:stock[i],4)),"missing second input");
        check("Missing input".equals(wafer.waiting(i->i==2?0:stock[i],4)),"missing or incompatible third input");
        check("Output full".equals(wafer.waiting(i->stock[i],3)),"output must fit a full batch");
        check("Output full".equals(wafer.waiting(i->stock[i],0)),"incompatible output exposes zero room");
        long target=wafer.batchTarget(5);
        check(target==8,"a five-item target rounds to two full batches");
        int produced=0;
        while(produced<target && wafer.waiting(i->stock[i],64-produced)==null){
            for(int i=0;i<stock.length;i++)stock[i]-=ingredients.get(i).count();
            produced+=wafer.count();
        }
        check(produced==8 && java.util.Arrays.equals(stock,new int[]{1,0,0}),"two batches consume each ingredient once per batch");
        check(MachineKind.PRESS.basic() && MachineKind.LASER.basic() && !MachineKind.SYNTHESISER.basic(),
                "starter host admits both fabrication machines without admitting synthesis");
        System.out.println("Fabrication recipe identity, availability, fixed batches and Basic eligibility checked");
    }

    // NeoForge 1.21.1 requires a running loader to initialise ItemStack.EMPTY.
    private static void restoredIngredientBuffers(){
        var gson=new Gson();
        for(int slots:new int[]{2,4}){
            var saved=gson.fromJson("{\"id\":\"minecraft:iron_ingot\",\"progress\":42}",MachineEntity.Job.class);
            saved.restoreBuffers(java.util.Collections.nCopies(slots,net.minecraft.world.item.ItemStack.EMPTY),0,slots);
            check(!saved.buffered() && saved.second.getCount()==0 && saved.third.getCount()==0,
                    "reloaded manufacturing rows have empty ingredient buffers, including unused slots");
            check(saved.progress==42 && saved.lastWork==Long.MIN_VALUE,"persistent progress survives and transient timing resets");
        }
    }

    private static void signatureCompatibility() throws Exception {
        var resources=Path.of("../../common/src/main/resources/data/mainframe");
        var rows=com.google.gson.JsonParser.parseString(Files.readString(resources.resolve("mining/resources.json")))
                .getAsJsonObject().getAsJsonArray("resources");
        var disk=new net.sprocketgames.mainframe.core.SignaturePlatter();
        int legacy=0,newOre=0,total=0;
        for(var element:rows){
            var row=element.getAsJsonObject();
            String item=row.get("item").getAsString();
            boolean retired=row.has("legacy") && row.get("legacy").getAsBoolean();
            int size=row.get("signature_size_mb").getAsInt();
            var target=new net.sprocketgames.mainframe.hardware.MiningCatalogue.Resource(item,
                    row.get("mining_difficulty").getAsInt(),row.get("vram_mb").getAsInt(),size,
                    row.get("synthesis_difficulty").getAsInt(),true,retired);
            if(retired){
                legacy++;
                check(!target.mineable() && target.available(),"legacy target is synthesis-only");
                check(disk.add(item,size),"legacy stock fits");
                total+=size;
            }else{
                newOre++;
                check(target.mineable() && (item.endsWith("_ore") || java.util.Set.of("mainframe:palestone","mainframe:cinderstone","mainframe:silverspar_deposit","mainframe:cinderglass_deposit").contains(item)),"new target mines a resource block");
                check(net.sprocketgames.mainframe.hardware.MiningCatalogue.matches(target,item),"target is searchable by ID");
                check(size<=disk.free(),"ore signature fits on one platter");
            }
        }
        check(legacy==10 && newOre==14,"fourteen resource blocks and ten legacy definitions");
        var catalogue=new java.util.HashMap<String,com.google.gson.JsonObject>();
        rows.forEach(e->catalogue.put(e.getAsJsonObject().get("item").getAsString(),e.getAsJsonObject()));
        for(var pair:java.util.Map.of("mainframe:cinderglass_deposit","minecraft:diamond_ore", "mainframe:silverspar_deposit","minecraft:diamond_ore", "mainframe:palestone","minecraft:iron_ore", "mainframe:cinderstone","minecraft:nether_quartz_ore").entrySet()){
            var target=catalogue.get(pair.getKey()); var ref=catalogue.get(pair.getValue());
            for(String key:java.util.List.of("mining_difficulty","vram_mb","signature_size_mb","synthesis_difficulty"))
                check(target.get(key).equals(ref.get(key)),"reference balance for "+pair.getKey());
            var fresh=new net.sprocketgames.mainframe.core.SignaturePlatter();
            check(fresh.add(pair.getKey(),target.get("signature_size_mb").getAsInt()),"new signature stored");
            var saved=net.sprocketgames.mainframe.core.SignaturePlatter.read(fresh.bytes());
            check(saved.count(pair.getKey())==1 && saved.take(pair.getKey()),"new signature persists and is consumed by its resource ID");
        }
        var restored=net.sprocketgames.mainframe.core.SignaturePlatter.read(disk.bytes());
        check(restored.used()==total && restored.count("minecraft:raw_iron")==1,"legacy disk reload");
        check(!restored.take("minecraft:iron_ore"),"legacy iron cannot pay for ore");
        check(restored.take("minecraft:raw_iron") && restored.used()==total-2,"legacy redemption frees original space");
        var loot=Files.readString(resources.resolve("loot_table/blocks/deepslate_amethyst_ore.json"));
        check(loot.contains("minecraft:silk_touch") && loot.contains("mainframe:deepslate_amethyst_ore")
                && loot.contains("minecraft:amethyst_shard") && loot.contains("minecraft:ore_drops")
                && loot.contains("minecraft:fortune") && !loot.contains("minecraft:set_count"),"standard one-shard ore loot");
        System.out.println("Legacy signature storage, isolation and amethyst loot checks passed");
    }
}
