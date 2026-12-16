package net.sprocketgames.mainframe.manufacturing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.DelegatingResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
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

    @Override public void handleUpdateTag(ValueInput input){
        if(module==Kind.REAGENT)receiveReagentFill(input.getFloatOr("reagent_fill",0),input.getBooleanOr("cinder_salts",false));
        else super.handleUpdateTag(input);
    }

    @Override public void onDataPacket(Connection connection,ValueInput input){
        if(module==Kind.REAGENT)handleUpdateTag(input);
        else super.onDataPacket(connection,input);
    }

    public static class Housing extends MachineAttachment implements EntityBlock {
        public Housing(Properties properties){super(properties,Kind.REAGENT);}
        public Housing(Properties properties,Kind module){super(properties,module);}
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state){return new NativeInjector(pos,state);}

    }

    public static void capabilities(RegisterCapabilitiesEvent event){
        event.registerBlockEntity(Capabilities.Item.BLOCK,Mainframe.INJECTOR_ENTITY.get(),
                (injector,face)->!injector.canAutomateItems()?null:
                        new DelegatingResourceHandler<ItemResource>(VanillaContainerWrapper.of(injector.inventory)){
                            @Override public int extract(int slot,ItemResource item,int amount,TransactionContext tx){
                                return injector.canAutomateItems()?super.extract(slot,item,amount,tx):0;
                            }
                            @Override public int extract(ItemResource item,int amount,TransactionContext tx){
                                return injector.canAutomateItems()?super.extract(item,amount,tx):0;
                            }
                        });
        event.registerBlockEntity(Capabilities.Energy.BLOCK,Mainframe.INJECTOR_ENTITY.get(),
                (injector,face)->injector.powerFace(face)?injector.new FieldInput(face):null);
    }
    private final class FieldDeposit extends net.neoforged.neoforge.transfer.transaction.SnapshotJournal<Integer> {
        void track(net.neoforged.neoforge.transfer.transaction.TransactionContext tx){updateSnapshots(tx);}
        @Override protected Integer createSnapshot(){return storedPower();}
        @Override protected void revertToSnapshot(Integer previous){setPower(previous);}
    }
    private final FieldDeposit fieldDeposit=new FieldDeposit();
    private final class FieldInput implements net.neoforged.neoforge.transfer.energy.EnergyHandler {
        private final net.minecraft.core.Direction face;
        FieldInput(net.minecraft.core.Direction face){this.face=face;}
        public int insert(int count,net.neoforged.neoforge.transfer.transaction.TransactionContext tx){
            if(!powerFace(face) || receivePower(count,true)==0)return 0;
            fieldDeposit.track(tx);
            return receivePower(count,false);
        }
        public int extract(int count,net.neoforged.neoforge.transfer.transaction.TransactionContext tx){return 0;}
        public long getAmountAsLong(){return storedPower();}
        public long getCapacityAsLong(){return FieldEnergy.CAPACITY;}
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state){
        release();
        super.preRemoveSideEffects(pos,state);
    }
    @Override protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput out){
        super.saveAdditional(out);
        if(storedPower()>0)out.putInt("fieldEnergy",storedPower());
        out.store("identity",net.minecraft.core.UUIDUtil.CODEC,identity);
        out.store("reagent",ItemStack.OPTIONAL_CODEC,stack());
    }
    @Override protected void loadAdditional(net.minecraft.world.level.storage.ValueInput in){
        super.loadAdditional(in);
        setPower(in.getIntOr("fieldEnergy",0));
        identity=in.read("identity",net.minecraft.core.UUIDUtil.CODEC).orElse(identity);
        inventory.setItem(0,in.read("reagent",ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY));
    }
}
