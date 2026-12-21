package net.sprocketgames.mainframe.hardware;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.sprocketgames.mainframe.runtime.WiredNetwork.Node;

public final class NetworkHardware {
    private static final Map<Block,Node> BLOCKS=new LinkedHashMap<>();
    private NetworkHardware() {}
    static void register(BiConsumer<String,Function<BlockBehaviour.Properties,Block>> registrar) {
        register(registrar,"simulation_network_port",Node.MACHINE);
        register(registrar,"group_hub",Node.HUB);
        register(registrar,"wireless_access_point",Node.EMPTY);
        register(registrar,"network_router",Node.ROUTER);
        register(registrar,"wireless_bridge",Node.BRIDGE);
        register(registrar,"quantum_bridge",Node.EMPTY);
    }
    private static void register(BiConsumer<String,Function<BlockBehaviour.Properties,Block>> registrar,String id, Node node) {
        registrar.accept(id,properties->{
            var block=switch (node) {
                case BRIDGE, ROUTER -> CpuPlatform.socketHousing(properties);
                case HUB -> new net.sprocketgames.mainframe.hardware.wiring.BroadcastHubBlock(properties,CpuPlatform::create);
                default -> new CpuControlBlock(properties);
            };
            BLOCKS.put(block,node);
            return block;
        });
    }
    static java.util.Collection<Block> entityBlocks(){ return BLOCKS.keySet(); }
    public static Node kind(Block block){return BLOCKS.getOrDefault(block,Node.EMPTY);}
    public static boolean retired(String id){return id.equals("wireless_access_point") || id.equals("quantum_bridge");}
}
