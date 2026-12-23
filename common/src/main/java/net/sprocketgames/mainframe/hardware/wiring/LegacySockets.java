package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.sprocketgames.mainframe.hardware.HardwarePanels;

/** Exposed sockets on standalone hardware, in model pixels measured from the block origin. */
public final class LegacySockets {
    public static final VoxelShape COMPUTER = pixels(1,0,1,15,13,15);
    private LegacySockets() {}
    private static VoxelShape pixels(int x,int y,int z,int xx,int yy,int zz) {
        return Shapes.box(x/16d,y/16d,z/16d,xx/16d,yy/16d,zz/16d);
    }
    public static boolean mountable(BlockState support,Direction face) {
        return !CableRoutes.id(support).equals("mainframe:resource_interface")
                || sidePad(support.getValue(BlockStateProperties.FACING),face);
    }
    static boolean sidePad(Direction transfer,Direction face) {return face.getAxis()!=transfer.getAxis();}
    static String hubConnection(Direction facing,int port,String peer) {
        boolean member=peer.equals("mainframe:sensor") || peer.equals("mainframe:actuator");
        if(BroadcastHubBlock.isInput(facing,port))return member || peer.equals("mainframe:group_hub") ? "hub_input" : "";
        return member ? "" : "hub_member";
    }
    static boolean single(BlockState state) {
        return switch (CableRoutes.id(state)) {
            case "mainframe:sensor", "mainframe:actuator", "mainframe:wireless_bridge",
                    "mainframe:terminal", "mainframe:display_panel" -> true;
            default -> false;
        };
    }
    static boolean precision(BlockState state) {
        return switch(CableRoutes.id(state)) {
            case "mainframe:advanced_computer","mainframe:basic_computer","mainframe:terminal","mainframe:sensor","mainframe:actuator",
                    "mainframe:wireless_bridge","mainframe:group_hub","mainframe:display_panel",
                    "mainframe:graphics_output","mainframe:network_controller","mainframe:recall_pad","mainframe:device_dock","mainframe:software_expansion_bay","mainframe:simulation_network_port","mainframe:network_router" -> true;
            default -> false;
        };
    }
    static boolean allows(BlockState state, Direction face,CableRoutes.Domain domain) {
        String id=CableRoutes.id(state);
        return switch(id){
            case "mainframe:terminal","mainframe:wireless_bridge","mainframe:advanced_computer","mainframe:basic_computer" ->
                    facingSocket(id,state.getValue(BlockStateProperties.HORIZONTAL_FACING),face,domain);
            case "mainframe:display_panel","mainframe:sensor","mainframe:actuator" ->
                    facingSocket(id,state.getValue(BlockStateProperties.FACING),face,domain);
            case "mainframe:graphics_output" -> {
                int joins=state.getValue(HardwarePanels.JOINS);
                yield domain==CableRoutes.Domain.DISPLAY && (joins==0 || ((joins-1)&(1<<face.ordinal()))==0);
            }
            case "mainframe:recall_pad" -> domain==CableRoutes.Domain.NETWORK && face!=Direction.UP;
            case "mainframe:device_dock","mainframe:software_expansion_bay" -> domain==CableRoutes.Domain.NETWORK && face==state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
            case "mainframe:network_router" -> routerSocket(face,domain);
            case "mainframe:group_hub","mainframe:network_controller","mainframe:simulation_network_port" -> domain==CableRoutes.Domain.NETWORK;
            default -> true;
        };
    }
    static boolean facingSocket(String id,Direction facing,Direction face,CableRoutes.Domain domain) {
        return switch(id){
            case "mainframe:terminal" -> domain==CableRoutes.Domain.DISPLAY && face.getAxis().isHorizontal() && face!=facing;
            case "mainframe:wireless_bridge" -> domain==CableRoutes.Domain.NETWORK && face.getAxis().isHorizontal()
                    && face!=facing;
            case "mainframe:advanced_computer","mainframe:basic_computer" -> domain==CableRoutes.Domain.NETWORK;
            case "mainframe:sensor","mainframe:actuator" -> domain==CableRoutes.Domain.NETWORK
                    && face!=facing.getOpposite();
            case "mainframe:display_panel" -> domain==CableRoutes.Domain.DISPLAY
                    && face.getAxis()!=facing.getAxis();
            default -> false;
        };
    }
    static boolean routerSocket(Direction face,CableRoutes.Domain domain) {
        return domain==CableRoutes.Domain.NETWORK && face.getAxis().isHorizontal();
    }
    static Vec3 routerSocketCentre(Direction face) {
        return new Vec3(.5,4.5/16,.5).add(PortGeometry.normal(face).scale(7/16d));
    }
    static Vec3 computerRearSocket(Direction rear) {
        return new Vec3(.5,10.25/16,.5).add(PortGeometry.normal(rear).scale(7/16d))
                .add(JackFixtureBlock.right(rear).scale(4.5/16));
    }
    static Vec3 graphicsOutputSocket(Direction face) {
        var centre = new Vec3(.5,.5,.5).add(PortGeometry.normal(face).scale(7.5/16));
        return face.getAxis().isHorizontal() ? centre.add(0,-.5/16,0) : centre.add(0,0,1/16d);
    }
    static Vec3 dockSocket(Direction face,boolean power) {
        return new Vec3(.5,.3125,.5).add(PortGeometry.normal(face).scale(.5))
                .add(JackFixtureBlock.right(face).scale((power?-3.5:3.5)/16));
    }

    static Vec3 housingSocket(BlockState state,Direction face) {
        String id=CableRoutes.id(state);
        if(id.equals("mainframe:recall_pad"))return face==Direction.DOWN?new Vec3(.5,0,.5):new Vec3(.5,.125,.5).add(PortGeometry.normal(face).scale(.5));
        if(id.equals("mainframe:device_dock"))return dockSocket(face,false);
        if(id.equals("mainframe:graphics_output"))return graphicsOutputSocket(face);
        if(id.equals("mainframe:network_controller") || id.equals("mainframe:software_expansion_bay") || id.equals("mainframe:simulation_network_port"))return new Vec3(.5,.5,.5).add(PortGeometry.normal(face).scale(.5));
        if(id.equals("mainframe:network_router") && face.getAxis().isHorizontal())return routerSocketCentre(face);
        boolean computer=(id.equals("mainframe:basic_computer") || id.equals("mainframe:advanced_computer"));
        boolean terminal=id.equals("mainframe:terminal");
        if(!computer && !terminal && !id.equals("mainframe:wireless_bridge"))return null;
        Direction front=state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        if(computer && face==front.getOpposite())return computerRearSocket(face);
        var centre=new Vec3(.5,.5,.5);
        if(face==Direction.DOWN)return centre.add(0,-.5,0);
        if(face==Direction.UP){
            return centre.add(0,computer?5/16d:.5,0);
        }
        var jack=centre.add(PortGeometry.normal(face).scale(7/16d));
        return computer && face==front ? jack.add(0,-5/16d,0) : jack;
    }
}
