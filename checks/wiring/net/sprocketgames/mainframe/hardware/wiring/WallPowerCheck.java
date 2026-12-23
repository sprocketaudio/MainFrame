package net.sprocketgames.mainframe.hardware.wiring;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.mainframe.terminal.StationPlatform;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

/** Run on a fresh test server with one survival player in an empty workshop. */
public final class WallPowerCheck {
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    static BlockPos pos(int x){return new BlockPos(x,101,1);}
    static WireMap.Port front(int x,int slot){
        return new WireMap.Port(pos(x),WireMap.Port.POWER+Direction.SOUTH.ordinal()*4+slot);
    }
    static BlockHitResult hit(BlockPos pos){return new BlockHitResult(pos.getCenter(),Direction.SOUTH,pos,false);}
    static BlockState block(String id){
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(WireRegistration.id(id)).orElseThrow().defaultBlockState();
    }
    static void connect(ServerLevel world,ServerPlayer player,WireMap.Port start,WireMap.Port end){
        var kind=CableKind.POWER_PATCH;
        var plan=CableGeometry.plan(world,kind,start,List.of(),end,null);
        check(plan.error().isEmpty(),"patch lead "+plan.error());
        var path=new CablePath(kind,plan.points(),start.pos(),end.pos());
        var lead=new WireMap.Lead(start,end,kind.domain,player.getUUID(),true,
                PortGeometry.anchor(world.getBlockState(start.pos()),start),
                PortGeometry.anchor(world.getBlockState(end.pos()),end),path);
        check(NativeWireData.at(world).add(lead),"install patch lead");
    }
    @FunctionalInterface public interface Transfer {
        int apply(BlockPos pos,Direction side,int amount,boolean extract,boolean simulate);
    }

    public static void checkInterface(ServerPlayer player,Transfer transfer){
        try(var access=AccessPolicy.interaction(player)){
            var world=(ServerLevel)player.level();
            player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(WireRegistration.WRENCH.get()));
            check(Wrench.apply(player,world,pos(2),hit(pos(2)),false).equals("power_connected"),"connected plate");
            check(Wrench.apply(player,world,pos(3),hit(pos(3)),false).equals("power_normal"),"flip plate");
            check(Wrench.apply(player,world,pos(3),hit(pos(3)),false).equals("power_reversed"),"restore plate");
            var first=pos(2).above();
            var second=pos(4).above();
            var state=block("power_interface").setValue(BlockStateProperties.FACING,Direction.SOUTH);
            for(var p:List.of(first,second)){
                world.setBlock(p,state,3);
                state.getBlock().setPlacedBy(world,p,state,player,new ItemStack(state.getBlock()));
                for(var side:Direction.values()){
                    int n=transfer.apply(p,side,1,false,true);
                    check(n==(side==Direction.SOUTH?-1:0),"unexpected FE side "+side+" "+n);
                }
            }
            check(Wrench.apply(player,world,first,hit(first),false).equals("power_import"),"enable import");
            var socketA=new WireMap.Port(first,front(2,0).index());
            var socketB=new WireMap.Port(second,front(4,0).index());
            connect(world,player,socketA,socketB);
            var a=(NativePowerInterface)world.getBlockEntity(first);
            var b=(NativePowerInterface)world.getBlockEntity(second);
            for(var side:Direction.values())
                check(transfer.apply(first,side,200,false,true)==(side==Direction.SOUTH?-1:200),"import face "+side);
            check(a.stored==0,"simulated insertion");
            check(transfer.apply(first,Direction.NORTH,800,false,false)==800,"insert energy");
            check(transfer.apply(first,Direction.UP,800,true,false)==0,"cannot extract import");
            a.send(world);
            check(a.stored==0 && b.stored==800,"red cable transfer "+a.stored+"/"+b.stored);
            check(transfer.apply(second,Direction.DOWN,900,true,true)==800 && b.stored==800,"simulate extraction");
            check(transfer.apply(second,Direction.EAST,900,true,false)==800 && b.stored==0,"extract once");
            check(Wrench.apply(player,world,first,hit(first),false).equals("power_export"),"reverse first");
            check(Wrench.apply(player,world,second,hit(second),false).equals("power_import"),"reverse second");
            check(transfer.apply(second,Direction.WEST,275,false,false)==275,"reversed input");
            b.send(world);
            check(transfer.apply(first,Direction.WEST,275,true,false)==275 && a.stored==0 && b.stored==0,"reversed transfer");
            var third=first.west();
            world.setBlock(third,state.setValue(PowerInterface.IMPORT,true),3);
            check(transfer.apply(second,Direction.WEST,112,false,false)==112,"push input");
            b.send(world);
            a.send(world);
            check(((NativePowerInterface)world.getBlockEntity(third)).stored==112 && a.stored==0 && b.stored==0,"external push");
            world.setBlock(third,state.setValue(BlockStateProperties.FACING,Direction.EAST),3);
            player.getInventory().clearContent();
            System.out.println("PASS wrench wall flip, five FE faces, red isolation, simulated transfers, push, extraction and reversal");
        }
    }

    public static void run(ServerPlayer player){
        try(var access=AccessPolicy.interaction(player)){
            var world=(ServerLevel)player.level();
            var data=NativeWireData.at(world);
            var domain=CableRoutes.Domain.POWER;
            var owner=player.getUUID();
            for(int x=0;x<=7;x++)for(int y=99;y<=103;y++)
                world.setBlock(new BlockPos(x,y,0),Blocks.POLISHED_ANDESITE.defaultBlockState(),3);
            for(int x=1;x<=6;x++){
                var plate=x%2==0?PowerDistributor.standard:PowerDistributor.compact;
                var state=plate.defaultBlockState().setValue(BlockStateProperties.FACING,Direction.SOUTH)
                        .setValue(JackFixtureBlock.REVERSED,x==3 || x==4);
                world.setBlock(pos(x),state,3);
                int expected=x%2==0?4:2;
                boolean reverse=state.getValue(JackFixtureBlock.REVERSED);
                check(plate.frontCount(state)==(reverse?1:expected) && plate.rearCount(state)==(reverse?expected:1),"layout");
                for(int j=0;j<4;j++){
                    var p=front(x,j);
                    int anchor=PowerSockets.anchor(state,p);
                    check((anchor>=0)==(j<plate.frontCount(state)),"anchor");
                    if(anchor>=0)check(p.equals(PowerSockets.target(state,new BlockHitResult(PortGeometry.tip(p,anchor),
                            Direction.SOUTH,pos(x),false))),"target");
                }
            }
            for(int x=2;x<=5;x++){
                var wall=pos(x).north();
                check(data.add(new WireMap.Cell(wall,domain,3,owner,CableRoutes.id(world.getBlockState(wall)),true)),"cell");
                if(x==2 || x==5){
                    var binding=new WireMap.Binding(WireMap.Port.rear(pos(x),3),domain,3,owner,CableRoutes.id(world.getBlockState(pos(x))),false,0);
                    check(data.bind(binding),"bind");
                    check(!data.bind(binding.inSlot(1)),"duplicate binding");
                }
            }
            check(PowerSockets.connectionFault(world,front(2,0),front(5,0)).equals("power_loop"),"concealed loop");
            check(CableRoutes.link(world,pos(2),WireMap.Port.rear(pos(2),3).index(),owner,domain,p->{})
                    .destination().equals(pos(5)),"hidden link");
            world.setBlock(pos(6),block("basic_computer").setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH),3);
            connect(world,player,front(5,0),front(6,0));
            connect(world,player,front(1,1),front(2,0));
            int amount=PowerSockets.distribute(world,pos(1),Direction.SOUTH,500,(r,offer)->r.pos().equals(pos(6))?offer:0);
            check(amount==500,"mixed power distribution "+amount);
            check(PowerSockets.concealedFault(world,data,pos(2).north(),3,pos(1)).equals("branch"),"no hidden branch");
            var saved=WireMap.load(data.bytes(),()->{});
            check(saved.fault()==null && saved.at(front(5,0)).kind()==CableKind.POWER_PATCH
                    && saved.rearBinding(pos(2),0).domain()==domain && saved.cell(pos(3).north(),domain,3)!=null,
                    "power route save and reload");
            System.out.println("PASS socket hitboxes, reversed layouts, patch leads, loop protection and 500 FE through hidden power");
            var target=new BlockPos(3,100,3);
            player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(WireRegistration.WRENCH.get()));
            for(var id:List.of("power_distributor","freestanding_network_switch","freestanding_display_bus")){
                var fixture=block(id);
                world.setBlock(target,fixture,3);
                check(Wrench.apply(player,world,target,hit(target),false).isEmpty() && world.getBlockState(target)!=fixture,"turn "+id);
            }
            var switchState=block("freestanding_network_switch");
            world.setBlock(target,switchState,3);
            var endpoint=WireMap.Port.jack(target,0);
            var other=WireMap.Port.jack(target.east(),0);
            var cable=new WireMap.Lead(endpoint,other,CableRoutes.Domain.NETWORK,owner,false,PortGeometry.anchor(switchState,endpoint),PortGeometry.anchor(switchState,other));
            check(data.add(cable),"attach test lead");
            check(Wrench.apply(player,world,target,hit(target),false).equals("wrench_connected")
                    && world.getBlockState(target)==switchState,"connected switch must not rotate");
            data.remove(cable);
            var machine=block("industrial_press");
            world.setBlock(target,machine,3);
            check(!Wrench.apply(player,world,target,hit(target),false).isEmpty() && world.getBlockState(target)==machine,"machine must not turn");
            check(Wrench.apply(player,world,target,hit(target),true).isEmpty() && world.isEmptyBlock(target),"pickup");
            check(player.getInventory().countItem(machine.getBlock().asItem())==1,"one press in inventory");
            for(int i=1;i<36;i++)player.getInventory().setItem(i,new ItemStack(Blocks.DIRT,64));
            world.setBlock(target,block("motherboard_tile"),3);
            check(Wrench.apply(player,world,target,hit(target),true).isEmpty(),"full pickup");
            var drops=world.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new net.minecraft.world.phys.AABB(target).inflate(1));
            check(drops.stream().filter(e->e.getItem().is(block("motherboard_tile").getBlock().asItem())).mapToInt(e->e.getItem().getCount()).sum()==1,"one overflow tile");
            player.getInventory().clearContent();
            System.out.println("PASS wrench rotation, locked machine, single pickup and full inventory overflow");
            var stack=CableKind.POWER.item();
            player.setItemInHand(InteractionHand.MAIN_HAND,stack);
            var start=front(2,1);
            var anchor=PowerSockets.anchor(world.getBlockState(pos(2)),start);
            var first=PortGeometry.tip(start,anchor);
            var last=first.add(0,0,1);
            var pin=new CableGeometry.Pin(last,Direction.SOUTH,List.of(first,last),ClipGrid.pin(15));
            var draft=new CableDraft(UUID.randomUUID(),StationPlatform.clientDimension(world),CableKind.POWER,start,anchor,List.of(pin));
            draft.sync(player,stack);
            check(draft.equals(CableDraft.read(stack,world)) && CableGeometry.pinned(draft).points().getLast().equals(last),"pinned preview");
            Wiring.cancelDraft(player,InteractionHand.MAIN_HAND);
            check(CableDraft.active(player,stack)==null && CableDraft.read(stack,world)==null && stack.getCount()==1,"cancel");
            player.getInventory().clearContent();
            var tray=BlockPos.containing(last).south();
            var mouth=tray.getCenter().add(0,0,-.5);
            var entrance=new CableGeometry.Pin(tray.getCenter(),Direction.NORTH,List.of(last,mouth,tray.getCenter()),4);
            var end=tray.east().getCenter();
            var exit=new CableGeometry.Pin(end,Direction.SOUTH,List.of(tray.getCenter(),end),4);
            var routed=new CableDraft(draft.token(),draft.dimension(),draft.kind(),start,anchor,List.of(pin,entrance,exit));
            var confirmed=CableGeometry.pinned(routed);
            check(confirmed.points().getLast().equals(end) && confirmed.visible().size()==2,"tray route");
            var tail=confirmed.visible().getLast();
            check(tail.getLast().z>end.z+.4 && tail.getLast().z<end.z+.5,"tray exit jacket");
            check(confirmed.length()==CableGeometry.length(confirmed.points()),"preview tail is never charged");
            System.out.println("PASS connected switch, saved route, tray preview, last clip retained and cancelled");
        }
    }
}
