package net.sprocketgames.mainframe.manufacturing;

import com.google.gson.Gson;
import java.nio.file.Files;
import java.nio.file.Path;

public final class RecoveryCheck {
    public static void main(String[] args) throws Exception {
        check(RecoveryRecipes.modeFor(true,false,false).equals("standard"),"bare furnace");
        check(RecoveryRecipes.modeFor(true,false,true).equals("standard"),"injector alone");
        check(RecoveryRecipes.modeFor(true,true,false).equals("precision"),"regulator alone");
        check(RecoveryRecipes.modeFor(true,true,true).equals("assisted"),"both attachments");
        check(RecoveryRecipes.modeFor(false,true,false).equals("unavailable"),"unloaded attachment");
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
            check(data.equals(gson.fromJson(gson.toJson(data),RecoveryRecipes.Stages.class)),"recipe persistence");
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
        System.out.println("Recovery modes, recipes and batch accounting checks passed");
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
                check(ids.add(row.input()) && row.input().endsWith("_ore"),"distinct original ore only");
                check(!row.output().endsWith("_ore") && row.reagent().equals("mainframe:cinder_salts"),"finished output and salts");
                check(row.select("unavailable")==null,"suspend if attachment state is unavailable");
                var base=row.select("standard");
                var precision=row.select("precision");
                var assisted=row.select("assisted");
                String ore=row.input().replace("minecraft:","").replace("deepslate_","");
                var expected=switch(ore){
                    case "coal_ore","diamond_ore","emerald_ore","nether_quartz_ore" ->
                        java.util.List.of(new RecoveryRecipes.Batch(2,3,0,400),
                                new RecoveryRecipes.Batch(4,9,0,1600),new RecoveryRecipes.Batch(2,6,1,1600));
                    case "redstone_ore" -> java.util.List.of(new RecoveryRecipes.Batch(1,4,0,200),
                            new RecoveryRecipes.Batch(1,6,0,400),new RecoveryRecipes.Batch(1,8,1,800));
                    case "lapis_ore" -> java.util.List.of(new RecoveryRecipes.Batch(1,10,0,200),
                            new RecoveryRecipes.Batch(1,15,0,400),new RecoveryRecipes.Batch(1,20,1,800));
                    default -> throw new AssertionError("Unexpected extractor ore: "+ore);
                };
                check(expected.equals(java.util.List.of(base,precision,assisted)),"exact stage counts and costs for "+row.input());
                for(var batch:expected){
                    check(waiting(batch.inputs(),batch.outputs(),batch.reagent(),batch.inputs()-1,1,batch.outputs())
                            .equals("Missing input"),"partial batch must wait");
                    check(waiting(batch.inputs(),batch.outputs(),batch.reagent(),batch.inputs(),batch.reagent(),batch.outputs())==null,
                            "complete batch can run");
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
        check(ids.size()==11 && ids.equals(tagged),"all 11 catalogue inputs are tagged");
        check(!tagged.contains("minecraft:diamond") && !tagged.contains("minecraft:emerald"),"finished gems rejected");
        System.out.println("Extractor catalogue, batch costs and completion checks passed");
    }

    private static void check(boolean value,String message){
        if(!value)throw new AssertionError(message);
    }
}
