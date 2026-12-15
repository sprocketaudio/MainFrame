package net.sprocketgames.mainframe.hardware;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

final class NativeMaterialWorld extends SavedData {
    private final MaterialWorldState state=new MaterialWorldState(this::setDirty);
    private NativeMaterialWorld(){}
    private NativeMaterialWorld(byte[] bytes){state.load(bytes);}
    static MaterialWorldState at(ServerLevel world){return world.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY,"mainframe_material_evolution").state;}
    private static final SavedData.Factory<NativeMaterialWorld> FACTORY=new SavedData.Factory<>(NativeMaterialWorld::new,
            (tag,lookup)->new NativeMaterialWorld(tag.getByteArray("state")),null);
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider lookup){tag.putByteArray("state",state.bytes());return tag;}
}
