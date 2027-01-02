package net.sprocketgames.mainframe.wear;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.terminal.StationPlatform;

final class StructuralScan {
    static final String APP="structural_analysis";
    private static final boolean CREATE=StationPlatform.provider("create");
    static final List<String> OPTIONS=options();
    private static List<String> options(){
        var keys=new ArrayList<>(List.of("structure_access","structure_mechanisms","structure_redstone","structure_triggers"));
        if(CREATE)keys.add("structure_transmission");
        return List.copyOf(keys);
    }
    record Snapshot(String dimension,List<Long> positions){}
    private Snapshot last;
    private int next,heartbeat;
    private Set<String> off=Set.of();
    static int category(BlockState state){
        var block=state.getBlock();
        if(state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.FENCE_GATES)
                || block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock)return 0;
        if(block instanceof PistonBaseBlock || block instanceof DispenserBlock)return 1;
        if(block instanceof RedStoneWireBlock || block instanceof RedstoneTorchBlock || block instanceof DiodeBlock
                || block instanceof ObserverBlock || state.is(Blocks.REDSTONE_BLOCK))return 2;
        if(state.is(BlockTags.BUTTONS) || state.is(BlockTags.PRESSURE_PLATES) || block instanceof ButtonBlock
                || block instanceof BasePressurePlateBlock || block instanceof LeverBlock
                || block instanceof TripWireBlock || block instanceof TripWireHookBlock)return 3;
        if(!CREATE)return -1;
        var id=BuiltInRegistries.BLOCK.getKey(block);
        if(!id.getNamespace().equals("create"))return -1;
        return switch(id.getPath()){
            case "mechanical_piston","sticky_mechanical_piston","mechanical_piston_head","piston_extension_pole",
                    "mechanical_bearing","windmill_bearing","clockwork_bearing","rope_pulley","elevator_pulley",
                    "gantry_shaft","gantry_carriage","sequenced_gearshift" -> 1;
            case "redstone_link","pulse_repeater","pulse_extender","pulse_timer","powered_latch","powered_toggle_latch" -> 2;
            case "stockpile_switch","content_observer","redstone_contact","elevator_contact" -> 3;
            case "shaft","powered_shaft","andesite_encased_shaft","brass_encased_shaft","metal_girder_encased_shaft",
                    "cogwheel","large_cogwheel","andesite_encased_cogwheel","brass_encased_cogwheel",
                    "andesite_encased_large_cogwheel","brass_encased_large_cogwheel","gearbox","belt","clutch",
                    "gearshift","rotation_speed_controller","encased_chain_drive","adjustable_chain_gearshift" -> 4;
            default -> -1;
        };
    }
    void tick(ServerPlayer player,FieldNotes.View view){
        if(!view.running().contains(APP) || view.hidden().contains(APP) || view.battery()<=0){
            last=null;
            return;
        }
        var world=(ServerLevel)player.level();
        String dimension=StationPlatform.dimension(world);
        if(last!=null && dimension.equals(last.dimension()) && player.tickCount<next && off.equals(view.off()))return;
        next=player.tickCount+6;
        off=view.off();
        var hits=new ArrayList<Long>();
        var origin=player.blockPosition();
        if(!off.containsAll(OPTIONS))try(var context=AccessPolicy.inspection(player)){
            // Nearest first, bounded even in dense redstone builds.
            for(var pos:BlockPos.withinManhattan(origin,8,8,8)){
                if(player.position().distanceToSqr(pos.getCenter())>64 || !world.hasChunkAt(pos))continue;
                var state=world.getBlockState(pos);
                if(state.isAir())continue;
                int category=category(state);
                if(category<0 || off.contains(OPTIONS.get(category)) || !AccessPolicy.allowed(world,pos,player.getUUID()))continue;
                hits.add(pos.asLong());
                if(hits.size()==192)break;
            }
        }
        var snapshot=new Snapshot(dimension,hits);
        if(!snapshot.equals(last) || player.tickCount>=heartbeat){
            WearPacket.send(player,"structure",FieldNotes.JSON.toJson(snapshot));
            heartbeat=player.tickCount+20;
        }
        last=snapshot;
    }
}
