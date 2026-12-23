package net.sprocketgames.mainframe.hardware.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.sprocketgames.mainframe.core.Thermoelectric;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

final class NativeGenerator extends GeneratorNode implements EnergyHandler {
    private final Withdrawals withdrawals=new Withdrawals();
    NativeGenerator(BlockPos pos,BlockState state){super(pos,state);}
    static void capabilities(RegisterCapabilitiesEvent event){
        event.registerBlockEntity(Capabilities.Energy.BLOCK,PowerRegistration.GENERATORS.get(),
                (node,face)->face==node.front().getOpposite()?node:null);
    }
    @Override int push(ServerLevel world,BlockPos pos,Direction face,boolean wired){
        int offer=available();
        if(offer==0)return 0;
        var target=wired?net.sprocketgames.mainframe.hardware.wiring.NativePowerInterface.wiredTarget(world,pos,face)
                :world.getCapability(Capabilities.Energy.BLOCK,pos,face);
        if(target==null)return 0;
        try(var tx=Transaction.openRoot()){
            int accepted=target.insert(offer,tx);
            if(accepted<=0 || accepted>offer || extract(accepted,tx)!=accepted)return 0;
            tx.commit();
            return accepted;
        }
    }
    public long getAmountAsLong(){return stored;}
    public long getCapacityAsLong(){return Thermoelectric.CAPACITY;}
    public int insert(int quantity,TransactionContext tx){return 0;}
    public int extract(int quantity,TransactionContext tx){
        int accepted=Math.clamp(quantity,0,available());
        if(accepted>0){withdrawals.track(tx);spend(accepted);}
        return accepted;
    }
    private record Balance(int stored,int exported){}
    private final class Withdrawals extends SnapshotJournal<Balance>{
        void track(TransactionContext tx){updateSnapshots(tx);}
        @Override protected Balance createSnapshot(){return new Balance(stored,exported);}
        @Override protected void revertToSnapshot(Balance balance){stored=balance.stored();exported=balance.exported();}
        @Override protected void onRootCommit(Balance before){setChanged();}
    }
    @Override protected void saveAdditional(ValueOutput output){
        super.saveAdditional(output);
        output.putInt("energy",stored);
    }
    @Override protected void loadAdditional(ValueInput input){
        super.loadAdditional(input);
        stored=Math.clamp(input.getIntOr("energy",0),0,Thermoelectric.CAPACITY);
    }
}
