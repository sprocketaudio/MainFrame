package net.sprocketgames.mainframe.manufacturing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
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

    public static final class Housing extends MachineAttachment implements EntityBlock {
        public Housing(Properties properties){super(properties,Kind.REAGENT);}
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state){return new NativeInjector(pos,state);}
        @Override protected void onRemove(BlockState state,net.minecraft.world.level.Level level,BlockPos pos,BlockState next,boolean moving){
            if(state.getBlock()!=next.getBlock() && level.getBlockEntity(pos) instanceof NativeInjector injector)injector.release();
            super.onRemove(state,level,pos,next,moving);
        }
    }

    public static void capabilities(RegisterCapabilitiesEvent event){
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK,Mainframe.INJECTOR_ENTITY.get(),
                (injector,face)->new net.neoforged.neoforge.items.wrapper.InvWrapper(injector.inventory));
    }
    @Override protected void saveAdditional(net.minecraft.nbt.CompoundTag tag,net.minecraft.core.HolderLookup.Provider lookup){
        super.saveAdditional(tag,lookup);
        tag.putUUID("identity",identity);
        if(!stack().isEmpty())tag.put("reagent",stack().save(lookup));
    }
    @Override protected void loadAdditional(net.minecraft.nbt.CompoundTag tag,net.minecraft.core.HolderLookup.Provider lookup){
        super.loadAdditional(tag,lookup);
        if(tag.hasUUID("identity"))identity=tag.getUUID("identity");
        inventory.setItem(0,ItemStack.parseOptional(lookup,tag.getCompound("reagent")));
    }
}
