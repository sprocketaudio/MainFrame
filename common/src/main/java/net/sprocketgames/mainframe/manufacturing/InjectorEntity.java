package net.sprocketgames.mainframe.manufacturing;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;
import net.minecraft.world.item.Items;

public abstract class InjectorEntity extends BlockEntity {
    record ReagentFill(float fraction,boolean cinderSalts) {
        static final ReagentFill EMPTY=new ReagentFill(0,false);
        boolean visible(){return fraction>0;}
    }

    UUID identity=UUID.randomUUID();
    private boolean released;
    final SimpleContainer inventory;
    final Kind module;
    private final FieldEnergy fieldEnergy=new FieldEnergy();
    private ReagentFill reagentFill=ReagentFill.EMPTY;

    protected InjectorEntity(BlockEntityType<?> type,BlockPos pos,BlockState state){
        super(type,pos,state);
        module=((MachineAttachment)state.getBlock()).kind;
        inventory=new SimpleContainer(1){
            @Override public boolean canPlaceItem(int slot,ItemStack stack){return accepts(slot,stack) && acceptsAutomation();}
            @Override public int getMaxStackSize(ItemStack stack){
                return calibration(stack).equals("none") ? super.getMaxStackSize(stack) : 1;
            }
            @Override public void setChanged(){super.setChanged();InjectorEntity.this.setChanged();}
        };
    }

    @Override public void setChanged(){
        super.setChanged();
        if(module!=Kind.REAGENT || released)return;
        var stack=stack();
        var fill=stack.isEmpty()?ReagentFill.EMPTY:new ReagentFill(
                Math.clamp((float)stack.getCount()/inventory.getMaxStackSize(stack),0,1),
                MachineEntity.item(stack).equals("mainframe:cinder_salts"));
        if(fill.equals(reagentFill))return;
        reagentFill=fill;
        if(level instanceof ServerLevel world)world.getChunkSource().blockChanged(worldPosition);
    }

    ReagentFill reagentFill(){return reagentFill;}

    void receiveReagentFill(float fraction,boolean cinderSalts){
        reagentFill=fraction>0?new ReagentFill(Math.min(fraction,1),cinderSalts):ReagentFill.EMPTY;
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries){
        var tag=super.getUpdateTag(registries);
        if(module==Kind.REAGENT){
            tag.putFloat("reagent_fill",reagentFill.fraction());
            tag.putBoolean("cinder_salts",reagentFill.cinderSalts());
        }
        return tag;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){
        return module==Kind.REAGENT?ClientboundBlockEntityDataPacket.create(this):null;
    }

    private boolean acceptsAutomation(){
        if(module!=Kind.DIMENSIONAL)return true;
        var host=authorizedHost();
        return host!=null && host.synthesiser!=null && host.synthesiser.acceptsAutomation(module);
    }
    boolean accepts(int slot,ItemStack stack){
        if(released || isRemoved())return false;
        return switch(module){
            case REAGENT -> slot==0 && NativeInjector.reagent(stack);
            case DIMENSIONAL -> slot==0 && !calibration(stack).equals("none");
            default -> false;
        };
    }
    boolean authorized(){
        return authorizedHost()!=null;
    }
    boolean canAutomateItems(){
        return !released && !isRemoved() && (module==Kind.REAGENT || module==Kind.DIMENSIONAL && authorized());
    }
    private MachineEntity authorizedHost(){
        if(released || isRemoved() || !(level instanceof ServerLevel world))return null;
        // Walk to the host first; claims are checked for the installed owner's complete route.
        var path=MachineAttachment.path(world,worldPosition);
        return path!=null && world.getBlockEntity(path.host()) instanceof MachineEntity machine
                && MachineAttachment.connection(world,worldPosition,machine.ownerId())!=null?machine:null;
    }
    boolean powerFace(net.minecraft.core.Direction face){return module==Kind.FIELD && face==MachineAttachment.rear(getBlockState());}
    public final int[] fieldCharge(java.util.UUID viewer){
        if(module!=Kind.FIELD)return null;
        var host=authorizedHost();
        return host==null || host.allowed(viewer)?new int[]{storedPower(),FieldEnergy.CAPACITY}:null;
    }
    public final int storedPower(){return fieldEnergy.stored();}
    final int receivePower(int amount,boolean simulate){
        if(amount<=0 || storedPower()==FieldEnergy.CAPACITY || !authorized())return 0;
        int received=fieldEnergy.receive(amount,simulate);
        if(!simulate && received>0)setChanged();
        return received;
    }
    final void setPower(int amount){fieldEnergy.restore(amount);}
    boolean powered(){return level!=null && fieldEnergy.ready(level.getGameTime());}
    long lastFieldPowerUsed(){return fieldEnergy.lastPaid();}
    void spendPower(){
        if(level==null || !fieldEnergy.spend(level.getGameTime()))return;
        setChanged();
        if(level instanceof ServerLevel world && getBlockState().getBlock() instanceof FieldModulatorBlock)
            FieldModulatorBlock.glow(world,worldPosition,getBlockState());
    }
    private static String calibration(ItemStack stack){
        return stack.is(Items.NETHER_STAR)?"nether":stack.is(Items.DRAGON_BREATH)?"end":"none";
    }
    String calibration(){return calibration(stack());}
    ItemStack stack(){return inventory.getItem(0);}
    boolean available(String reagent,int count){
        return !released && !isRemoved() && MachineEntity.item(stack()).equals(reagent) && stack().getCount()>=count;
    }
    void consume(int count){inventory.removeItem(0,count);}
    void release(){
        if(released || !(level instanceof ServerLevel world))return;
        released=true;
        for(int slot=0;slot<inventory.getContainerSize();slot++){
            var drop=inventory.removeItemNoUpdate(slot);
            if(!drop.isEmpty())Block.popResource(world,worldPosition,drop);
        }
    }
}
