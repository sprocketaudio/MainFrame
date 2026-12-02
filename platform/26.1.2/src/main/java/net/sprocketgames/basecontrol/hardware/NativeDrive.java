package net.sprocketgames.basecontrol.hardware;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import com.mojang.serialization.Codec;
import java.nio.ByteBuffer;

final class NativeDrive extends DriveEntity {
    NativeDrive(BlockPos pos,BlockState state){super(CpuPlatform.driveType(),pos,state);}
    @Override protected void saveAdditional(ValueOutput tag){
        super.saveAdditional(tag);var a=snapshot();
        tag.store("drive",UUIDUtil.CODEC,a.drive());tag.storeNullable("owner",UUIDUtil.CODEC,a.owner());
        tag.storeNullable("imported",UUIDUtil.CODEC,a.imported());tag.putBoolean("initialized",initialized());
        tag.putBoolean("ejected",ejected());tag.store("archive",Codec.BYTE_BUFFER,ByteBuffer.wrap(a.contents()));
    }
    @Override protected void loadAdditional(ValueInput tag){
        super.loadAdditional(tag);
        var bytes=tag.read("archive",Codec.BYTE_BUFFER).map(buf->{var output=new byte[buf.remaining()];buf.slice().get(output);return output;}).orElseGet(()->new byte[0]);
        restore(new Archive(tag.read("drive",UUIDUtil.CODEC).orElse(null),tag.read("owner",UUIDUtil.CODEC).orElse(null),
                tag.read("imported",UUIDUtil.CODEC).orElse(null),bytes),tag.getBooleanOr("initialized",false),tag.getBooleanOr("ejected",false));
    }
    @Override public void removeComponentsFromTag(ValueOutput tag) {
        super.removeComponentsFromTag(tag);
        for(var key:java.util.List.of("drive","owner","imported","initialized","ejected","archive"))tag.discard(key);
    }
}
