package net.sprocketgames.mainframe.manufacturing;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

/** Run once per server tick in a disposable test area with an empty row of blocks. */
public final class PressSelectionCheck {
    private final Map<MachineEntity,String> machines=new LinkedHashMap<>();
    private final Map<MachineEntity,ItemStack> delayed=new HashMap<>();
    private final Map<MachineEntity,Integer> collectedTraces=new HashMap<>();
    private final ServerPlayer player;
    private final BlockPos origin;
    private int age;
    private MachineEntity hopperPress;
    private final Map<MachineEntity,String> lasers=new LinkedHashMap<>();

    public PressSelectionCheck(ServerPlayer player,BlockPos origin){
        this.player=player;
        this.origin=origin;
    }

    private void setup(String target,boolean transfer){
        var world=(ServerLevel)player.level();
        var pos=origin.east(machines.size());
        var machine=place("industrial_press",pos);
        var recipe=FabricationRecipes.all(world).values().stream()
                .filter(r->r.output().equals("mainframe:"+target)).findFirst().orElseThrow();
        for(var ingredient:recipe.ingredients()){
            String id=ingredient.items().getFirst();
            int count=ingredient.count()*(transfer?2:1);
            if(!transfer && (id.equals("minecraft:clay_ball") || (target.startsWith("combustion_fluid_output")
                    && id.equals("minecraft:redstone")) || target.endsWith("water_feed") && id.endsWith("conductive_plate"))){
                delayed.put(machine,ProductionCatalogue.stack(id,count));
                continue;
            }
            machine.intakeItems(ProductionCatalogue.stack(id,count),count);
        }
        if(transfer){
            if(target.equals("circuit_trace"))machine.intakeItems(ProductionCatalogue.stack("minecraft:iron_ingot",6),6);
            if(target.equals("combustion_fluid_input"))machine.intakeItems(ProductionCatalogue.stack("minecraft:redstone",2),2);
            if(!machine.preferTransfer(world,recipe.id(),2))throw new AssertionError("Transfer refused "+target);
        }
        machines.put(machine,recipe.output());
    }

    private MachineEntity place(String id,BlockPos pos){
        var world=(ServerLevel)player.level();
        var stack=ProductionCatalogue.stack("mainframe:"+id,1);
        if(!world.isEmptyBlock(pos))throw new AssertionError("Test area occupied "+pos);
        world.setBlock(pos,((BlockItem)stack.getItem()).getBlock().defaultBlockState(),3);
        var machine=(MachineEntity)world.getBlockEntity(pos);
        machine.placed(player.getUUID(),stack);
        return machine;
    }

    public void tick(net.sprocketgames.mainframe.hardware.CpuEntity small,
                     net.sprocketgames.mainframe.hardware.CpuEntity medium){
        var world=(ServerLevel)player.level();
        if(age==0){
            var pos=origin.west(2);
            hopperPress=place("industrial_press",pos);
            if(!world.isEmptyBlock(pos.above()))throw new AssertionError("Test hopper occupied");
            world.setBlock(pos.above(),net.minecraft.world.level.block.Blocks.HOPPER.defaultBlockState(),3);
            var hopper=(net.minecraft.world.Container)world.getBlockEntity(pos.above());
            hopper.setItem(0,ProductionCatalogue.stack("minecraft:iron_bars",16));
            hopper.setItem(1,ProductionCatalogue.stack("minecraft:clay_ball",2));
            for(String app:List.of("geological_survey","motion_tracking","trajectory_prediction")){
                var machine=place("laser_fabricator",origin.west(4+lasers.size()));
                String id="mainframe:"+app+"_module";
                var recipe=FabricationRecipes.all(world).values().stream()
                        .filter(r->r.output().equals(id)).findFirst().orElseThrow();
                for(var i:recipe.ingredients())machine.intakeItems(ProductionCatalogue.stack(i.items().getFirst(),i.count()),i.count());
                lasers.put(machine,id);
            }
        }
        hopperPress.visit(null,"Test",work->work,4,4,()->true);
        if(age>=35 && age<240)for(var entry:lasers.entrySet()){
            var cpu=entry.getValue().contains("geological")?small:medium;
            int rating=cpu.formation().processing();
            if(rating!=(cpu==small?16:32))throw new AssertionError("Rating "+rating);
            entry.getKey().visit(cpu,"Test",work->work,rating,rating,()->true);
        }
        if(age==240){
            verify(hopperPress,"mainframe:coolant_pipe",16);
            System.out.println("HOPPER PASS");
            lasers.forEach((machine,id)->verify(machine,id,1));
            System.out.println("LASER PASS");
        }
        checkPress();
    }

    private static void verify(MachineEntity machine,String id,int expected){
        int produced=0;
        for(var job:machine.settings.jobs)if(job!=null && !job.output.isEmpty()){
            if(!MachineEntity.item(job.output).equals(id))throw new AssertionError("Unexpected "+job.output);
            produced+=job.output.getCount();
        }
        if(produced!=expected || !machine.settings.transfers.isEmpty())
            throw new AssertionError("Incomplete "+id+" "+produced);
    }

    private void checkPress(){
        if(++age==1){
            for(String id:List.of("circuit_trace","hardware_casing","cooling_fin","coolant_pipe",
                    "combustion_fluid_input","combustion_fluid_output","combustion_water_feed","cartography_module")){
                setup(id,false);
                setup(id,true);
            }
        }
        if(age==35)delayed.forEach((machine,stack)->machine.intakeItems(stack,stack.getCount()));
        if(age>70)return;
        int index=0;
        for(var entry:machines.entrySet()){
            var machine=entry.getKey();
            machine.visit(null,"Test",work->work,1600,1600,()->true);
            if(entry.getValue().equals("mainframe:circuit_trace")){
                for(var job:machine.settings.jobs){
                    if(job==null)continue;
                    var output=job.output;
                    if(output.isEmpty())continue;
                    if(!MachineEntity.item(output).equals(entry.getValue()))throw new AssertionError("Unexpected "+output);
                    collectedTraces.merge(machine,output.getCount(),Integer::sum);
                    job.output=ItemStack.EMPTY;
                }
            }
            if(age!=70)continue;
            var recipe=FabricationRecipes.all((ServerLevel)player.level()).values().stream()
                    .filter(r->r.output().equals(entry.getValue())).findFirst().orElseThrow();
            int expected=recipe.count()*(1+index++%2);
            if(entry.getValue().equals("mainframe:circuit_trace")){
                if(collectedTraces.getOrDefault(machine,0)!=expected || !machine.settings.transfers.isEmpty())
                    throw new AssertionError("Incomplete traces: "+collectedTraces.get(machine));
            }else verify(machine,entry.getValue(),expected);
        }
        if(age==70)System.out.println("PRESS PASS "+machines.size());
    }
}
