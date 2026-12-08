package net.sprocketgames.mainframe.runtime;

import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.sprocketgames.mainframe.core.PortLimits.Family;

public final class PortEditor {
    private PortEditor() {}

    public static boolean selectFilter(ConfiguredPort port,int button,String id){
        if(port==null || !PortMenuData.validButton(button) || button==PortMenuData.RELEASE || PortMenuData.operation(button)!=0)return false;
        var family=PortMenuData.family(button);
        if(family==Family.ENERGY || family==Family.CHEMICAL && !port.supportsChemicals())return false;
        var reading=switch(family){
            case ITEM -> net.sprocketgames.mainframe.core.StarterRule.Input.ITEM_COUNT;
            case FLUID -> net.sprocketgames.mainframe.core.StarterRule.Input.STORED_FLUID;
            case CHEMICAL -> net.sprocketgames.mainframe.core.StarterRule.Input.MEKANISM_CHEMICAL;
            default -> throw new IllegalStateException();
        };
        if(id.isBlank() || id.equals("minecraft:air") || id.equals("minecraft:empty") || id.equals("mekanism:empty")
                || id.startsWith("minecraft:flowing_") || !net.sprocketgames.mainframe.terminal.StationPlatform.resourceExists(reading,id)
                || !port.limits().edit(family,0,id))return false;
        port.takeControl();
        return true;
    }

    public static ConfiguredPort resolve(ServerLevel level, StarterNetwork network, UUID binding, UUID actor, Block interfaceBlock) {
        if (network == null || binding == null || !network.valid()) return null;
        if(network.linked())return network.linkedPort(binding,actor);
        var position = network.actuators().get(binding);
        if (position == null || !(level.getBlockEntity(position) instanceof WiredDevice peripheral)
                || !binding.equals(peripheral.deviceId()) || !AccessPolicy.teammate(peripheral.ownerId(),actor)) return null;
        for (var pos : network.positions()) if (!AccessPolicy.allowed(level,pos,actor)) return null;
        var attachment=level.getBlockState(position);
        if (!attachment.hasProperty(BlockStateProperties.FACING)) return null;
        Direction face = attachment.getValue(BlockStateProperties.FACING);
        var target = position.relative(face.getOpposite());
        if (!AccessPolicy.allowed(level,target,actor) || !level.getBlockState(target).is(interfaceBlock)
                || !(level.getBlockEntity(target) instanceof ConfiguredPort port) || !AccessPolicy.teammate(port.ownerId(),actor)) return null;
        var destination = target.relative(level.getBlockState(target).getValue(BlockStateProperties.FACING).getOpposite());
        return AccessPolicy.allowed(level,destination,actor) && port.permitsDestination(actor) ? port : null;
    }

    public static boolean setLimit(ConfiguredPort port,int button,String value) {
        if(port==null || !PortMenuData.validButton(button) || button==PortMenuData.RELEASE)return false;
        var family=PortMenuData.family(button);
        int operation=PortMenuData.operation(button);
        if(operation!=3 && operation!=5 || family==Family.CHEMICAL && !port.supportsChemicals())return false;
        try {
            if(!port.limits().setLimit(family,operation==5,Integer.parseInt(value)))return false;
        }catch(NumberFormatException malformed){
            return false;
        }
        port.takeControl();
        return true;
    }

    public static boolean edit(ConfiguredPort port, int button, ItemStack held, Runnable disableProgram) {
        return edit(port,button,held,port==null ? null : port.ownerId(),disableProgram);
    }
    public static boolean edit(ConfiguredPort port,int button,ItemStack held,UUID actor,Runnable disableProgram) {
        if (port == null || !PortMenuData.validButton(button)) return false;
        if (button == PortMenuData.RELEASE) {
            disableProgram.run();
            port.limits().clear();
            port.clearControl();
            return true;
        }
        var family=PortMenuData.family(button);
        if (family==Family.CHEMICAL && !port.supportsChemicals()) return false;
        String id = null;
        if (!held.isEmpty()) {
            if (family==Family.CHEMICAL) id=port.heldChemical(held,actor);
            if (family == Family.ITEM) id = BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
            if (family == Family.FLUID && held.getItem() instanceof BucketItem bucket && bucket.content != Fluids.EMPTY)
                id = BuiltInRegistries.FLUID.getKey(bucket.content).toString();
        }
        if (!port.limits().edit(family,PortMenuData.operation(button),id)) return false;
        port.takeControl();
        return true;
    }
}
