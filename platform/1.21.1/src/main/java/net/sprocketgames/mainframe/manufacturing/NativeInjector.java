package net.sprocketgames.mainframe.manufacturing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.sprocketgames.mainframe.Mainframe;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;

public final class NativeInjector extends InjectorEntity {
    private static final TagKey<Item> RAW=tag("recoverable_raw_metals");
    private static final TagKey<Item> REAGENT=tag("solid_reagents");
    private static TagKey<Item> tag(String id){return TagKey.create(Registries.ITEM,ResourceLocation.parse("mainframe:"+id));}
    static boolean raw(ItemStack stack){return stack.is(RAW);}
    private static final TagKey<Item> MINERAL_ORE=tag("extractable_mineral_ores");
    static boolean mineralOre(ItemStack stack){return stack.getItem() instanceof net.minecraft.world.item.BlockItem && stack.is(MINERAL_ORE);}
    static boolean reagent(ItemStack stack){return stack.is(REAGENT);}

    public NativeInjector(BlockPos pos,BlockState state){super(Mainframe.INJECTOR_ENTITY.get(),pos,state);}

    @Override public void handleUpdateTag(CompoundTag tag,HolderLookup.Provider registries){
        if(module==Kind.REAGENT)receiveReagentFill(tag.getFloat("reagent_fill"),tag.getBoolean("cinder_salts"));
        else super.handleUpdateTag(tag,registries);
    }

    @Override public void onDataPacket(Connection connection,ClientboundBlockEntityDataPacket packet,HolderLookup.Provider registries){
        if(module==Kind.REAGENT)handleUpdateTag(packet.getTag(),registries);
        else super.onDataPacket(connection,packet,registries);
    }

    public static class Housing extends MachineAttachment implements EntityBlock {
        public Housing(Properties properties){super(properties,Kind.REAGENT);}
        public Housing(Properties properties,Kind module){super(properties,module);}
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state){return new NativeInjector(pos,state);}
        @Override protected void onRemove(BlockState state,net.minecraft.world.level.Level level,BlockPos pos,BlockState next,boolean moving){
            if(state.getBlock()!=next.getBlock() && level.getBlockEntity(pos) instanceof NativeInjector injector)injector.release();
            super.onRemove(state,level,pos,next,moving);
        }
    }

    public static void capabilities(RegisterCapabilitiesEvent event){
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK,Mainframe.INJECTOR_ENTITY.get(),
                (injector,face)->!injector.canAutomateItems()
                        ?null:new net.neoforged.neoforge.items.wrapper.InvWrapper(injector.inventory){
                            @Override public int getSlotLimit(int slot){
                                return injector.module==Kind.DIMENSIONAL && slot==0?1:super.getSlotLimit(slot);
                            }
                            @Override public ItemStack extractItem(int slot,int amount,boolean simulate){
                                return injector.canAutomateItems()?super.extractItem(slot,amount,simulate):ItemStack.EMPTY;
                            }
                        });
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK,Mainframe.INJECTOR_ENTITY.get(),
                (injector,face)->injector.powerFace(face)?injector.new FieldInput(face):null);
    }
    private final class FieldInput implements net.neoforged.neoforge.energy.IEnergyStorage {
        private final net.minecraft.core.Direction face;
        FieldInput(net.minecraft.core.Direction face){this.face=face;}
        public int receiveEnergy(int count,boolean simulate){return powerFace(face)?receivePower(count,simulate):0;}
        public int extractEnergy(int count,boolean simulate){return 0;}
        public int getEnergyStored(){return storedPower();}
        public int getMaxEnergyStored(){return FieldEnergy.CAPACITY;}
        public boolean canExtract(){return false;}
        public boolean canReceive(){return powerFace(face) && authorized();}
    }
    @Override protected void saveAdditional(net.minecraft.nbt.CompoundTag tag,net.minecraft.core.HolderLookup.Provider lookup){
        super.saveAdditional(tag,lookup);
        if(storedPower()>0)tag.putInt("fieldEnergy",storedPower());
        tag.putUUID("identity",identity);
        if(!stack().isEmpty())tag.put("reagent",stack().save(lookup));
    }
    @Override protected void loadAdditional(net.minecraft.nbt.CompoundTag tag,net.minecraft.core.HolderLookup.Provider lookup){
        super.loadAdditional(tag,lookup);
        setPower(tag.getInt("fieldEnergy"));
        if(tag.hasUUID("identity"))identity=tag.getUUID("identity");
        inventory.setItem(0,ItemStack.parseOptional(lookup,tag.getCompound("reagent")));
    }
}
