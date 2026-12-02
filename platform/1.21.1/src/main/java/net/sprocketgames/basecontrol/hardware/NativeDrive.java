package net.sprocketgames.basecontrol.hardware;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;

final class NativeDrive extends DriveEntity {
    NativeDrive(BlockPos pos,BlockState state){super(CpuPlatform.driveType(),pos,state);}
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider lookup){
        super.saveAdditional(tag,lookup);var a=snapshot();
        tag.putUUID("drive",a.drive());if(a.owner()!=null)tag.putUUID("owner",a.owner());
        if(a.imported()!=null)tag.putUUID("imported",a.imported());
        tag.putBoolean("initialized",initialized());tag.putBoolean("ejected",ejected());tag.putByteArray("archive",a.contents());
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider lookup){
        super.loadAdditional(tag,lookup);
        restore(new Archive(tag.hasUUID("drive")?tag.getUUID("drive"):null,tag.hasUUID("owner")?tag.getUUID("owner"):null,
                tag.hasUUID("imported")?tag.getUUID("imported"):null,tag.getByteArray("archive")),tag.getBoolean("initialized"),tag.getBoolean("ejected"));
    }
    @Override public void removeComponentsFromTag(CompoundTag tag) {
        super.removeComponentsFromTag(tag);
        for(var key:java.util.List.of("drive","owner","imported","initialized","ejected","archive"))tag.remove(key);
    }
}
