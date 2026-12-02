package net.sprocketgames.basecontrol.hardware.wiring;

public final class NetworkSwitchBlock extends JackFixtureBlock {
    public NetworkSwitchBlock(Properties properties,String id){
        super(properties,id,CableRoutes.Domain.NETWORK);
    }
}
