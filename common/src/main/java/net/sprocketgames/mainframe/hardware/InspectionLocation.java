package net.sprocketgames.mainframe.hardware;

import net.sprocketgames.mainframe.watch.Abilities;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import net.sprocketgames.mainframe.hardware.display.GraphicsNode;
import net.sprocketgames.mainframe.hardware.power.PowerNode;
import net.sprocketgames.mainframe.hardware.power.ReservoirBlock;
import net.sprocketgames.mainframe.hardware.power.ReservoirNetwork;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.LoadedWorld;
import net.sprocketgames.mainframe.terminal.StationPlatform;
import net.sprocketgames.mainframe.terminal.StationRoom;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Clickable location on a physical inspection readout. Re-resolve the nearby hardware when clicked. */
public record InspectionLocation(CpuEntity host, String kind, BlockPos anchor, BlockPos target,
                                 boolean fault, Supplier<List<AssemblyLocation.Box>> shape) {
    public static InspectionLocation fault(CpuEntity host,String kind,BlockPos anchor,BlockPos site){
        return new InspectionLocation(host,kind,anchor,site,true,()->List.of(AssemblyLocation.Box.cell(site)));
    }
    public Component title(Component fallback){
        return host==null?fallback:Component.literal(AssemblyIdentity.name(host,kind,anchor));
    }
    Component link(ServerLevel world,BlockPos origin){
        String command="/mainframe locate \""+StationPlatform.dimension(world)+"\" "+origin.asLong()+" "+target.asLong()+" "+fault;
        return CpuPlatform.locateLink(command,target);
    }
    public static BlockPos block(Pos p){return new BlockPos(p.x(),p.y(),p.z());}
    public static InspectionLocation resolve(ServerLevel world,BlockPos origin,UUID actor){
        if(!LoadedWorld.loaded(world,origin) || !AccessPolicy.allowed(world,origin,actor))return null;
        var state=world.getBlockState(origin);
        var node=LoadedWorld.blockEntity(world,origin);
        if(state.getBlock() instanceof ReservoirBlock)return ReservoirNetwork.readoutLocation(world,origin,actor);
        if(node instanceof PowerNode power)return power.readoutLocation(actor);
        var part=HardwareBlocks.part(state);
        if(!HardwareReadout.supports(part))return null;
        if(node instanceof DriveEntity drive && !drive.allows(actor)
                || node instanceof CpuEntity controller && !AccessPolicy.canUse(controller.ownerId(),actor))return null;
        var point=new Pos(origin.getX(),origin.getY(),origin.getZ());
        if(node instanceof GraphicsNode gpu){
            if(!gpu.canInspect(actor) || gpu.shape()==null)return null;
            var host=CpuLifecycle.graphicsInspectionHost(world,point);
            if(host!=null && CpuLifecycle.report(host,actor)==null)return null;
            var card=gpu.shape();
            if(card.valid())return new InspectionLocation(host,"graphics",origin,origin,false,
                    ()->List.of(new AssemblyLocation.Box(block(card.min()),block(card.max()))));
            var issue=card.fault();
            return issue.reason().hasFaultSite()?fault(host,"graphics",origin,block(issue.position())):null;
        }
        var host=CpuLifecycle.peripheralHost(world,point,part,actor);
        if(host==null)return null;
        String kind=switch(part){
            case NETWORK_CONTROLLER -> "networking";
            case DRIVE_CONTROLLER -> "storage";
            case COMMUNICATIONS_ARRAY -> "communications";
            default -> throw new IllegalStateException(part.name());
        };
        return new InspectionLocation(host,kind,origin,origin,false,()->AssemblyLocation.boxes(host,kind,origin,actor));
    }
    static void register(RegisterCommandsEvent event){
        event.getDispatcher().register(Commands.literal("mainframe").then(Commands.literal("locate")
            .then(Commands.argument("dimension",StringArgumentType.string())
                .then(Commands.argument("origin",LongArgumentType.longArg())
                    .then(Commands.argument("target",LongArgumentType.longArg())
                        .then(Commands.argument("fault",BoolArgumentType.bool()).executes(InspectionLocation::locate)))))));
    }
    private static int locate(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        var player=ctx.getSource().getPlayerOrException();
        try(var interaction=AccessPolicy.interaction(player)){
            var world=(ServerLevel)player.level();
            var origin=BlockPos.of(LongArgumentType.getLong(ctx,"origin"));
            boolean nearby=StationPlatform.dimension(world).equals(StringArgumentType.getString(ctx,"dimension"))
                    && Abilities.menuRange(player,origin);
            var location=nearby?resolve(world,origin,player.getUUID()):null;
            if(location!=null && location.target.asLong()==LongArgumentType.getLong(ctx,"target")
                    && location.fault==BoolArgumentType.getBool(ctx,"fault") && location.visible(world,player.getUUID())){
                var boxes=location.shape.get();
                if(!boxes.isEmpty()){
                    StationRoom.sendAssemblyMarker(player,boxes);
                    return 1;
                }
            }
            ctx.getSource().sendFailure(Component.translatable("mainframe.station.locate_unavailable"));
            return 0;
        }
    }
    public boolean visible(ServerLevel world,UUID actor){
        return LoadedWorld.loaded(world,target) && AccessPolicy.allowed(world,target,actor);
    }
}
