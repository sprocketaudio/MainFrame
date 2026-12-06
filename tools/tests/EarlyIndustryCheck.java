package net.sprocketgames.mainframe.manufacturing;

import com.google.gson.Gson;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.sprocketgames.mainframe.core.ProductionWork;
import net.sprocketgames.mainframe.core.StarterPower;
import net.sprocketgames.mainframe.core.Thermoelectric;
import net.sprocketgames.mainframe.core.Thermoelectric.Status;

/** Deterministic isolated work and supply benchmark, without a game world. */
public final class EarlyIndustryCheck {
    private static final int TICKS=2400;
    private record Result(int ores,int outputs,int salts,int work,int energy) {}

    public static void main(String[] args) throws Exception {
        int full=Thermoelectric.CAPACITY;
        check(Thermoelectric.status(true,32,full,16,0)==Status.GENERATING,"generation takes priority over full");
        check(Thermoelectric.status(true,32,full,0,16)==Status.GENERATING,"supply takes priority over full");
        check(Thermoelectric.status(false,0,full-1,0,16)==Status.GENERATING,"stored power still being supplied");
        check(Thermoelectric.status(true,32,full,0,0)==Status.FULL,"unused generation capacity with full reserve");
        check(Thermoelectric.status(false,0,0,0,0)==Status.NO_HEAT,"no heat source");
        check(Thermoelectric.status(true,0,0,0,0)==Status.INSUFFICIENT_DIFFERENCE,"no temperature difference");
        check(Thermoelectric.status(true,.2,0,0,0)==Status.INACTIVE,"no generation in sampled tick");
        var root=Path.of("../../common/src/main/resources/data/mainframe");
        var gson=new Gson();
        var metal=gson.fromJson(Files.readString(root.resolve("metal_recovery/iron.json")),RecoveryRecipes.Stages.class);
        var mineral=gson.fromJson(Files.readString(root.resolve("mineral_extraction/diamond_ore.json")),RecoveryRecipes.Extraction.class);
        cataloguePages(gson);
        electronicsBudget();
        var smelt=new RecoveryRecipes.Batch(1,1,0,200);
        var ordinary=run("Basic: four ordinary smelting rows",4,List.of(smelt,smelt,smelt,smelt));
        var precision=run("Basic: two precision metal rows",4,List.of(metal.precision(),metal.precision()));
        var assisted=run("Basic: two assisted extraction rows",4,List.of(mineral.assisted(),mineral.assisted()));
        var shared=run("Basic: mixed ordinary and assisted",4,List.of(smelt,smelt,mineral.assisted(),mineral.assisted()));
        var modular=run("Modular scenario at 16 paid work/t: same mixed rows",16,List.of(smelt,smelt,mineral.assisted(),mineral.assisted()));
        check(ordinary.outputs==48 && ordinary.ores==48,"four ordinary rows");
        check(precision.outputs==36 && precision.ores==24,"precision");
        check(assisted.outputs==36 && assisted.ores==12 && assisted.salts==6,"assisted");
        check(modular.work==shared.work*4 && modular.outputs>shared.outputs,"modular headroom");
        System.out.printf("Independent ordinary + assisted Basic lines: %d items, %d salts, %d work FE%n",
                ordinary.outputs+assisted.outputs,assisted.salts,ordinary.energy+assisted.energy);
        double ambient=3*Thermoelectric.AIR_FACE;
        double fin=series(Thermoelectric.COLD_CONTACT,Thermoelectric.FIN_FACE);
        double air=heatOutput(ambient);
        double one=heatOutput(2*Thermoelectric.AIR_FACE+fin);
        double three=heatOutput(3*fin);
        double combinedLoad=StarterPower.MANUFACTURING_MIPS+StarterPower.EVALUATION_COST/8.0;
        check(air<combinedLoad && one>combinedLoad && three>one,"starter cooling margin");
        System.out.printf("Steady lava/air thermal model, FE/t: bare %.2f, one fin %.2f, three fins %.2f%n",air,one,three);
    }

    private static void cataloguePages(Gson gson){
        var snapshots=new java.util.ArrayList<List<ProductionCatalogue.Row>>();
        ProductionCatalogue.listen(snapshots::add);
        var row=new ProductionCatalogue.Row("mineral_extractor","assisted","minecraft:diamond_ore",2,
                "minecraft:diamond",6,"mainframe:cinder_salts",1,1600);
        var inputs=List.of(new FabricationRecipes.Ingredient(List.of("mainframe:circuit_board"),2),
                new FabricationRecipes.Ingredient(List.of("mainframe:silverspar"),1),
                new FabricationRecipes.Ingredient(List.of("minecraft:redstone"),1));
        var press=new ProductionCatalogue.Row("industrial_press","pressing","",0,"mainframe:silicon_wafer",4,
                "",0,800,"mainframe:press/logic_wafer",inputs);
        ProductionCatalogue.receive(true,false,gson.toJson(List.of(row,press)));
        check(snapshots.size()==1,"a partial catalogue stays invisible");
        ProductionCatalogue.receive(false,true,"[]");
        check(snapshots.getLast().equals(List.of(row,press)),"catalogue preserves ordered counted fabrication ingredients");
        ProductionCatalogue.receive(true,true,"[]");
        check(snapshots.getLast().isEmpty(),"reload removes obsolete recipes");
        ProductionCatalogue.clearClient();
        ProductionCatalogue.listen(rows->{});
    }

    private static void electronicsBudget(){
        var power=new StarterPower();
        int[] progress={0,0};
        for(int tick=1;tick<=800;tick++){
            power.worked(tick,1,true);
            int available=power.availableWork(tick);
            check(available==3 && MachineKind.PRESS.basic() && MachineKind.LASER.basic(),"automation shares the Basic budget");
            for(int i=0;i<progress.length;i++){
                int work=ProductionWork.share(available,progress.length-i,800-progress[i]);
                check(power.spend(work),"fabrication work draws computer energy");
                available-=work;
                progress[i]+=work;
                power.worked(tick,work,false);
            }
        }
        check(progress[0]==800 && progress[1]==800 && power.stored()==StarterPower.CAPACITY-1600,"both electronics batches finish for exact paid work");
        System.out.println("Press and Laser work share the four-work Basic budget with automation");
    }

    private static Result run(String label,int limit,List<RecoveryRecipes.Batch> batches){
        var power=new StarterPower();
        int[] progress=new int[batches.size()];
        int ores=0,outputs=0,salts=0,work=0;
        for(int tick=1;tick<=TICKS;tick++){
            int remaining=limit==4?power.availableWork(tick):limit;
            for(int lane=0;lane<progress.length;lane++){
                var batch=batches.get(lane);
                int paid=ProductionWork.share(remaining,progress.length-lane,batch.work()-progress[lane]);
                check(power.spend(paid),"enough buffered FE");
                power.worked(tick,paid,false);
                remaining-=paid;work+=paid;progress[lane]+=paid;
                if(progress[lane]==batch.work()){
                    check(RecoveryRecipes.batchWait(batch.inputs(),batch.outputs(),batch.reagent(),batch.inputs(),
                            batch.reagent(),batch.outputs())==null,"completion");
                    ores+=batch.inputs();outputs+=batch.outputs();salts+=batch.reagent();progress[lane]=0;
                }
            }
        }
        int energy=StarterPower.CAPACITY-power.stored();
        check(energy==work,"one FE per paid step");
        System.out.printf("%s: %d items, %d input, %d salts, %d FE, %.2f%% CPU, %.2f items/min%n",label,
                outputs,ores,salts,energy,work*100.0/(TICKS*limit),outputs*1200.0/TICKS);
        return new Result(ores,outputs,salts,work,energy);
    }

    private static double series(double a,double b){return 1/(1/a+1/b);}
    private static double heatOutput(double cooling){
        double flow=(Thermoelectric.LAVA-Thermoelectric.AIR)/(1/Thermoelectric.HOT_CONTACT+1/Thermoelectric.INTERNAL+1/cooling);
        return Thermoelectric.generation(Thermoelectric.LAVA-flow/Thermoelectric.HOT_CONTACT,
                Thermoelectric.AIR+flow/cooling,true);
    }
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
