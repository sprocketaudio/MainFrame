package net.sprocketgames.basecontrol.hardware;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.sprocketgames.basecontrol.runtime.WiredNetwork.Node;

public final class NetworkHardware {
    private static final Map<Block,Node> BLOCKS=new LinkedHashMap<>();
    private static Block quantum;
    private NetworkHardware() {}
    static void register(BiConsumer<String,Function<BlockBehaviour.Properties,Block>> registrar) {
        register(registrar,"group_hub",Node.HUB);
        register(registrar,"wireless_access_point",Node.WAP);
        register(registrar,"network_router",Node.ROUTER);
        register(registrar,"wireless_bridge",Node.BRIDGE);
        register(registrar,"quantum_bridge",Node.BRIDGE);
    }
    private static void register(BiConsumer<String,Function<BlockBehaviour.Properties,Block>> registrar,String id, Node node) {
        registrar.accept(id,properties->{
            var block=new CpuControlBlock(properties);BLOCKS.put(block,node);
            if(id.equals("quantum_bridge")) quantum=block;
            return block;
        });
    }
    static java.util.Collection<Block> entityBlocks(){ return BLOCKS.keySet(); }
    public static Node kind(Block block){return BLOCKS.getOrDefault(block,Node.EMPTY);}
    public static boolean quantum(Block block){return block==quantum;}
}
