package net.sprocketgames.mainframe.hardware.power;

import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.core.Thermoelectric;
import net.sprocketgames.mainframe.hardware.HardwareReadout;
import net.sprocketgames.mainframe.hardware.wiring.PowerSockets;
import net.sprocketgames.mainframe.runtime.LoadedWorld;

abstract class GeneratorNode extends BlockEntity {
    final GeneratorNetwork.Cell hot=new GeneratorNetwork.Cell(), cold=new GeneratorNetwork.Cell();
    final java.util.Set<BlockPos> sources=new java.util.HashSet<>();
    boolean heated;
    int stored, generated, exported, lastExport;
    long exportTick=Long.MIN_VALUE;
    private double fraction;

    GeneratorNode(BlockPos pos,BlockState state){
        super(PowerRegistration.GENERATORS.get(),pos,state);
    }

    Direction front(){return getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);}

    @Override public void onLoad(){
        super.onLoad();
        if(level instanceof ServerLevel world)GeneratorNetwork.add(world,this);
    }

    @Override public void setRemoved(){
        if(level instanceof ServerLevel world)GeneratorNetwork.remove(world,this);
        super.setRemoved();
    }

    void advanceExport(long time){
        if(exportTick!=time){
            lastExport=exported;
            exported=0;
            exportTick=time;
        }
    }

    int available(){
        if(isRemoved() || !(level instanceof ServerLevel world) || !world.getServer().isSameThread())return 0;
        advanceExport(world.getGameTime());
        return Math.min(stored,Thermoelectric.MAX_OUTPUT-exported);
    }

    void spend(int accepted){
        stored-=accepted;
        exported+=accepted;
    }

    void run(ServerLevel world){
        advanceExport(world.getGameTime());
        fraction+=Thermoelectric.generation(hot.temperature,cold.temperature,heated);
        generated=Math.min((int)fraction,Thermoelectric.CAPACITY-stored);
        fraction-=Math.floor(fraction);
        stored+=generated;
        if(generated>0)setChanged();
        var rear=front().getOpposite();
        PowerSockets.deliver(world,worldPosition,rear,(pos,side)->push(world,pos,side));
        var adjacent=worldPosition.relative(rear);
        if(available()>0 && LoadedWorld.loaded(world,adjacent))push(world,adjacent,rear.getOpposite());
        boolean lit=heated && (generated>0 || exported>0);
        if(getBlockState().getValue(BlockStateProperties.LIT)!=lit)
            world.setBlock(worldPosition,getBlockState().setValue(BlockStateProperties.LIT,lit),3);
        if (net.sprocketgames.mainframe.hardware.SnowMelt.due(world,worldPosition)
                && (heated || hot.temperature >= net.sprocketgames.mainframe.core.SnowSweep.MELT_TEMPERATURE))
            net.sprocketgames.mainframe.hardware.SnowMelt.above(world,worldPosition);
    }

    abstract int push(ServerLevel world,BlockPos pos,Direction face);

    void inspect(ServerLevel world,ServerPlayer player){
        var report=HardwareReadout.at(world,worldPosition,player,getBlockState().getBlock().getName());
        String status=!heated?"no_heat":stored==Thermoelectric.CAPACITY?"full":"generating";
        report.line(HardwareReadout.status("mainframe.generator."+status,heated?ChatFormatting.GREEN:ChatFormatting.GRAY));
        report.line(HardwareReadout.detail("mainframe.generator.generation",generated));
        report.line(HardwareReadout.detail("mainframe.generator.output",lastExport));
        report.line(HardwareReadout.detail("mainframe.generator.hot",String.format(Locale.ROOT,"%.1f",hot.temperature)));
        report.line(HardwareReadout.detail("mainframe.generator.cold",String.format(Locale.ROOT,"%.1f",cold.temperature)));
        report.line(HardwareReadout.detail("mainframe.generator.reserve",stored,Thermoelectric.CAPACITY));
        report.send(player);
    }
}
