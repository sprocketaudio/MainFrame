package net.sprocketgames.mainframe.hardware.wiring;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.sprocketgames.mainframe.manufacturing.MachineAttachment;
import net.sprocketgames.mainframe.manufacturing.MachineBlock;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.LoadedWorld;
import net.sprocketgames.mainframe.runtime.PlayerFeedback;

final class Wrench {
    private Wrench() {}
    private record Pickup(ServerPlayer player, BlockPos pos, List<ItemEntity> drops) {}
    private static final ThreadLocal<Pickup> PICKUP=new ThreadLocal<>();

    static void install(){
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH,Wrench::use);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,Wrench::drops);
    }

    private static void drops(BlockDropsEvent event){
        var pickup=PICKUP.get();
        if(pickup!=null && pickup.player()==event.getBreaker() && pickup.pos().equals(event.getPos()))
            pickup.drops().addAll(event.getDrops());
    }

    static boolean rotates(BlockState state){
        return state.getBlock() instanceof PowerDistributor
                || state.getBlock() instanceof JackFixtureBlock fixture && fixture.freestanding()
                && (fixture instanceof NetworkSwitchBlock || fixture instanceof DisplayJunctionBlock);
    }

    static boolean accepts(BlockState state){
        if(rotates(state) || Wiring.mountedDistributor(state) || state.getBlock() instanceof PowerInterface
                || state.getBlock() instanceof MachineBlock || MachineAttachment.part(state))return true;
        return switch(CableRoutes.id(state)){
            case "mainframe:motherboard_tile","mainframe:cpu_control","mainframe:processor",
                 "mainframe:parallel_unit","mainframe:power_controller","mainframe:advanced_power_controller",
                 "mainframe:power_input","mainframe:advanced_power_input","mainframe:backup_battery",
                 "mainframe:advanced_backup_battery","mainframe:ram","mainframe:dense_ram",
                 "mainframe:drive_controller","mainframe:drive_platter","mainframe:graphics_controller",
                 "mainframe:graphics_processor","mainframe:matrix_processor","mainframe:graphics_capacity",
                 "mainframe:graphics_output","mainframe:network_controller","mainframe:communications_array",
                 "mainframe:antenna_element","mainframe:quantum_antenna","mainframe:hardware_connector",
                 "mainframe:hardware_casing","mainframe:hardware_inspection_casing","mainframe:contact_bridge",
                 "mainframe:circuit_trace","mainframe:cooling_fin","mainframe:thermal_conductor",
                 "mainframe:coolant_port","mainframe:basic_computer","mainframe:advanced_computer",
                 "mainframe:terminal","mainframe:thermoelectric_generator","mainframe:bio_simulation_controller",
                 "mainframe:combustion_controller","mainframe:thermoelectric_controller" -> true;
            default -> false;
        };
    }

    private static void use(PlayerInteractEvent.RightClickBlock event){
        if(event.isCanceled() || event.getEntity().isSpectator() || event.getHand()!=InteractionHand.MAIN_HAND
                || !event.getItemStack().is(WireRegistration.WRENCH.get())
                || !event.getLevel().hasChunkAt(event.getPos()))return;
        var pos=event.getPos();
        if(!accepts(event.getLevel().getBlockState(pos)))return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if(event.getEntity() instanceof ServerPlayer player && event.getLevel() instanceof ServerLevel world){
            try(var access=AccessPolicy.interaction(player)){
                String fault=apply(player,world,pos,event.getHitVec(),player.isShiftKeyDown());
                if(!fault.isEmpty())PlayerFeedback.actionBar(player,"mainframe.wire."+fault);
            }
        }
    }

    static String apply(ServerPlayer player,ServerLevel world,BlockPos pos,BlockHitResult hit,boolean take){
        if(!LoadedWorld.loaded(world,pos) || !AccessPolicy.mayBuild(player,world,pos)
                || !CableRoutes.permitted(world,pos,player.getUUID())
                || !player.mayUseItemAt(pos,hit.getDirection(),player.getMainHandItem()))return "denied";
        var state=world.getBlockState(pos);
        if(!accepts(state))return "denied";
        var data=NativeWireData.at(world);
        if(data.fault()!=null)return data.fault();
        if(take){
            if(PICKUP.get()!=null || state.getDestroySpeed(world,pos)<0)return "denied";
            var pickup=new Pickup(player,pos,new ArrayList<>());
            PICKUP.set(pickup);
            try{
                if(!player.gameMode.destroyBlock(pos))return "denied";
            }finally{PICKUP.remove();}
            // Collect only the entities actually spawned by the protected player break.
            // Normal item pickup leaves any remainder in the world.
            for(var item:pickup.drops())if(item.isAlive() && item.isAddedToLevel()){
                item.setNoPickUpDelay();
                item.playerTouch(player);
            }
            return "";
        }
        if(Wiring.mountedDistributor(state))return Wiring.reverse(player,world,pos,state,data);
        if(state.getBlock() instanceof PowerInterface){
            var next=state.cycle(PowerInterface.IMPORT);
            if(!world.setBlockAndUpdate(pos,next))return "denied";
            world.invalidateCapabilities(pos);
            return next.getValue(PowerInterface.IMPORT)?"power_import":"power_export";
        }
        if(!rotates(state))return "wrench_fixed";
        if(!data.bindingsAt(pos).isEmpty() || data.leadsAt(pos).stream().anyMatch(
                l->l.start().pos().equals(pos) || l.end().pos().equals(pos)))return "wrench_connected";
        if(state.getBlock() instanceof JackFixtureBlock){
            if(state.getValue(JackFixtureBlock.RIGID)
                    || state.hasProperty(NetworkSwitchBlock.REAR_RIGID) && state.getValue(NetworkSwitchBlock.REAR_RIGID))
                return "wrench_connected";
            for(var side:Direction.Plane.HORIZONTAL){
                var next=pos.relative(side);
                if(!LoadedWorld.loaded(world,next))return "unavailable_route";
                if(CableRoutes.rigidDomain(world.getBlockState(next))==((JackFixtureBlock)state.getBlock()).domain)
                    return "wrench_connected";
            }
        }
        var facing=state.getBlock() instanceof PowerDistributor?BlockStateProperties.HORIZONTAL_FACING:BlockStateProperties.FACING;
        var next=state.setValue(facing,state.getValue(facing).getClockWise());
        return world.setBlockAndUpdate(pos,next)?"":"denied";
    }
}
