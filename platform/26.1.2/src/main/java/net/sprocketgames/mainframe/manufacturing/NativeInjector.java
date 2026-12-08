package net.sprocketgames.mainframe.manufacturing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.sprocketgames.mainframe.platform.Mainframe;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;

public final class NativeInjector extends InjectorEntity {
    private static final TagKey<Item> RAW=tag("recoverable_raw_metals");
    private static final TagKey<Item> REAGENT=tag("solid_reagents");
    private static TagKey<Item> tag(String id){return TagKey.create(Registries.ITEM,Identifier.parse("mainframe:"+id));}
    static boolean raw(ItemStack stack){return stack.is(RAW);}
    private static final TagKey<Item> MINERAL_ORE=tag("extractable_mineral_ores");
    static boolean mineralOre(ItemStack stack){return stack.getItem() instanceof net.minecraft.world.item.BlockItem && stack.is(MINERAL_ORE);}
    static boolean reagent(ItemStack stack){return stack.is(REAGENT);}

    public NativeInjector(BlockPos pos,BlockState state){super(Mainframe.INJECTOR_ENTITY.get(),pos,state);}

    public static final class Housing extends MachineAttachment implements EntityBlock {
        public Housing(Properties properties){super(properties,Kind.REAGENT);}
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state){return new NativeInjector(pos,state);}

    }

    public static void capabilities(RegisterCapabilitiesEvent event){
        event.registerBlockEntity(Capabilities.Item.BLOCK,Mainframe.INJECTOR_ENTITY.get(),
                (injector,face)->net.neoforged.neoforge.transfer.item.VanillaContainerWrapper.of(injector.inventory));
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state){
        release();
        super.preRemoveSideEffects(pos,state);
    }
    @Override protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput out){
        super.saveAdditional(out);
        out.store("identity",net.minecraft.core.UUIDUtil.CODEC,identity);
        out.store("reagent",ItemStack.OPTIONAL_CODEC,stack());
    }
    @Override protected void loadAdditional(net.minecraft.world.level.storage.ValueInput in){
        super.loadAdditional(in);
        identity=in.read("identity",net.minecraft.core.UUIDUtil.CODEC).orElse(identity);
        inventory.setItem(0,in.read("reagent",ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY));
    }
}
