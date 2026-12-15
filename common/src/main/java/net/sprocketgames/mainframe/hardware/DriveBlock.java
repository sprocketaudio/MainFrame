package net.sprocketgames.mainframe.hardware;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.terminal.StationPlatform;

final class DriveBlock extends Block implements EntityBlock {
    static final String TICKET="mainframe_drive_ticket";
    DriveBlock(Properties properties){super(properties);}
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new NativeDrive(pos,state);}
    static UUID ticket(ItemStack stack){
        String value=StationPlatform.text(stack,TICKET);
        if(value.isEmpty())return null;
        try{return UUID.fromString(value);}catch(IllegalArgumentException ignored){return null;}
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        if(context.getLevel() instanceof ServerLevel world) {
            var ticket=ticket(context.getItemInHand());
            if(ticket!=null) {
                var store=DriveTransit.at(world);
                if(!store.readable())return null;
                var archive=store.peek(ticket);
                if(archive!=null && (!(context.getPlayer() instanceof ServerPlayer player)
                        || !AccessPolicy.mayBuild(player,world,context.getClickedPos())))return null;
            }
        }
        return super.getStateForPlacement(context);
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity placer,ItemStack stack) {
        super.setPlacedBy(level,pos,state,placer,stack);
        if(!(level instanceof ServerLevel world) || !(world.getBlockEntity(pos) instanceof DriveEntity drive))return;
        UUID actor=placer instanceof ServerPlayer player?player.getUUID():null;
        var ticket=ticket(stack);
        if(ticket!=null && placer instanceof ServerPlayer player && AccessPolicy.mayBuild(player,world,pos)){
            try(var access=AccessPolicy.interaction(player)){
                drive.place(actor,DriveTransit.at(world).take(ticket,actor));
            }
        }else drive.place(actor,null);
    }
}
