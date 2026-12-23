package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

public final class NativePowerInterface extends PowerInterface.Buffer {
    private final Port external=new Port(false);
    private final Port socket=new Port(true);

    NativePowerInterface(BlockPos pos,BlockState state){super(pos,state);}

    static void capabilities(RegisterCapabilitiesEvent event){
        event.registerBlockEntity(Capabilities.Energy.BLOCK,WireRegistration.INTERFACES.get(),
                (node,side)->side==null || side==PowerInterface.socket(node.getBlockState())?null:node.external);
    }

    public static EnergyHandler wiredTarget(ServerLevel world,BlockPos pos,Direction side){
        if(world.getBlockEntity(pos) instanceof NativePowerInterface node)
            return side==PowerInterface.socket(node.getBlockState())?node.socket:null;
        return world.getCapability(Capabilities.Energy.BLOCK,pos,side);
    }

    @Override int push(ServerLevel world,BlockPos pos,Direction side,boolean wired){
        var target=wired?wiredTarget(world,pos,side):world.getCapability(Capabilities.Energy.BLOCK,pos,side);
        if(target==null)return 0;
        try(var tx=Transaction.openRoot()){
            int accepted=target.insert(stored,tx);
            if(accepted<=0 || accepted>stored)return 0;
            balance.track(tx);
            stored-=accepted;
            tx.commit();
            return accepted;
        }
    }

    private final Balance balance=new Balance();
    private final class Balance extends SnapshotJournal<Integer>{
        void track(TransactionContext tx){updateSnapshots(tx);}
        @Override protected Integer createSnapshot(){return stored;}
        @Override protected void revertToSnapshot(Integer before){stored=before;}
        @Override protected void onRootCommit(Integer before){changed();}
    }
    private final class Port implements EnergyHandler {
        private final boolean wired;
        Port(boolean wired){this.wired=wired;}
        public long getAmountAsLong(){return stored;}
        public long getCapacityAsLong(){return CAPACITY;}
        public int insert(int amount,TransactionContext tx){
            int n=offer(amount,wired);
            if(n>0){balance.track(tx);stored+=n;}
            return n;
        }
        public int extract(int amount,TransactionContext tx){
            int n=wired?0:take(amount);
            if(n>0){balance.track(tx);stored-=n;}
            return n;
        }
    }
    @Override protected void saveAdditional(ValueOutput output){
        super.saveAdditional(output);
        output.putInt("energy",stored);
        if(owner!=null)output.store("owner",net.minecraft.core.UUIDUtil.CODEC,owner);
    }
    @Override protected void loadAdditional(ValueInput input){
        super.loadAdditional(input);
        stored=Math.clamp(input.getIntOr("energy",0),0,CAPACITY);
        owner=input.read("owner",net.minecraft.core.UUIDUtil.CODEC).orElse(null);
    }
}
