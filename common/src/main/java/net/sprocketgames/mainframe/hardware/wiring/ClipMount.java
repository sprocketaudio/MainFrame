package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The installed cables own their bends. Only the mounting positions need to be saved. */
abstract class ClipMount extends BlockEntity {
    int sites,turns,occupied;

    ClipMount(BlockPos pos,BlockState state){
        super(WireRegistration.CLIPS.get(),pos,state);
        sites=1<<state.getValue(CableFittings.Clip.LAST);
    }
    void readSites(int mask,int angles,int used){
        if(mask>0 && mask<=ClipGrid.MASK && Integer.bitCount(mask)<=ClipGrid.MAX)sites=mask;
        turns=angles;
        occupied=used&sites;
    }
    @Override public void onLoad(){
        super.onLoad();
        if(level instanceof ServerLevel server)server.scheduleTick(worldPosition,getBlockState().getBlock(),1);
    }
    void change(int mask){
        sites=mask;
        if(level instanceof ServerLevel server){
            setChanged();
            refresh(server,true);
        }
    }
    void refresh(ServerLevel world,boolean changed){
        int angles=0,used=0;
        var state=getBlockState();
        var face=state.getValue(BlockStateProperties.FACING);
        for(var lead:java.util.List.copyOf(NativeWireData.at(world).leadsAt(worldPosition))){
            if(lead.path()==null)continue;
            int code=lead.path().guides.getOrDefault(worldPosition,0);
            if(code<7){
                if(code>=1 && code<=3)used|=sites;
                continue;
            }
            if(!ClipGrid.mounted(world,worldPosition,state,code)){
                Wiring.detach(world,worldPosition,lead);
                continue;
            }
            used|=code&ClipGrid.MASK;
            for(int bits=code&ClipGrid.MASK;bits!=0;bits&=bits-1){
                int i=Integer.numberOfTrailingZeros(bits);
                angles|=ClipGrid.bend(lead.route(),worldPosition,face,i)<<(i*2);
            }
        }
        if(changed || angles!=turns || used!=occupied){
            occupied=used;
            turns=angles;
            world.sendBlockUpdated(worldPosition,state,state,2);
        }
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries){
        var tag=super.getUpdateTag(registries);
        tag.putInt("sites",sites);
        tag.putInt("turns",turns);
        tag.putInt("occupied",occupied);
        return tag;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
