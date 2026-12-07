import java.util.HashMap;
import java.util.Map;
import net.sprocketgames.mainframe.core.AttachmentTopology;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;
import net.sprocketgames.mainframe.core.AttachmentTopology.Part;

public final class AttachmentTopologyCheck {
    private static final int DOWN=0, UP=1, NORTH=2, SOUTH=3, WEST=4, EAST=5;
    private record Pos(int x, int y, int z) {
        Pos step(int face) {
            return switch(face) {
                case DOWN -> new Pos(x,y-1,z);
                case UP -> new Pos(x,y+1,z);
                case NORTH -> new Pos(x,y,z-1);
                case SOUTH -> new Pos(x,y,z+1);
                case WEST -> new Pos(x-1,y,z);
                case EAST -> new Pos(x+1,y,z);
                default -> throw new AssertionError(face);
            };
        }
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private static AttachmentTopology.Connection<Pos> resolve(Map<Pos,Part> blocks, Pos from) {
        return AttachmentTopology.resolve(from, blocks::get, Pos::step,
                (host, kind) -> kind == Kind.THERMAL || kind == Kind.REAGENT);
    }
    private static boolean exposed(Map<Pos,Part> blocks, Pos at, int face) {
        return AttachmentTopology.exposed(at,face,blocks::get,Pos::step);
    }
    public static void main(String[] args) {
        for (int front : new int[] { NORTH, SOUTH, WEST, EAST }) {
            var host = new Pos(0,0,0);
            var rear = host.step(front ^ 1);
            var blocks = new HashMap<Pos,Part>();
            blocks.put(host,new Part(Kind.HOST,front));
            for(int side=0;side<6;side++){
                if(side==(front^1))continue;
                var invalid=host.step(side);
                blocks.put(invalid,new Part(Kind.THERMAL,side^1));
                check(resolve(blocks,invalid)==null,"ordinary machine face does not accept placement");
                blocks.remove(invalid);
            }
            check(exposed(blocks,host,front ^ 1),"bare host rear");
            blocks.put(rear,new Part(Kind.THERMAL,front));
            check(host.equals(resolve(blocks,rear).host()),"direct attachment");
            check(!exposed(blocks,host,front ^ 1) && exposed(blocks,rear,front ^ 1),"direct socket exposure");
            blocks.put(rear,new Part(Kind.RESONANCE,front));
            check(resolve(blocks,rear)==null,"incompatible attachment");
            blocks.put(rear,new Part(Kind.REAGENT,front ^ 1));
            check(resolve(blocks,rear)==null,"wrong rotation");
            blocks.put(rear,new Part(Kind.CONNECTOR,front));
            check(host.equals(resolve(blocks,rear).host()),"connector root");
            for (int side=0;side<6;side++) {
                if (side==front) continue;
                var module=rear.step(side);
                blocks.put(module,new Part(Kind.REAGENT,side ^ 1));
                var connection=resolve(blocks,module);
                check(host.equals(connection.host()) && rear.equals(connection.connector()),"connector face "+side);
                check(exposed(blocks,module,side),"module socket exposure");
            }
            check(!exposed(blocks,rear,front ^ 1),"occupied connector rear");
            var roof=rear.step(UP);
            var stack=roof.step(UP);
            blocks.put(stack,new Part(Kind.THERMAL,DOWN));
            check(resolve(blocks,stack)==null,"attachment chain");
            var reloaded=new HashMap<>(Map.copyOf(blocks));
            check(host.equals(resolve(reloaded,roof).host()),"reconstructed saved topology");
            reloaded.remove(host);
            check(resolve(reloaded,roof)==null,"host removed or unavailable");
            reloaded.put(host,new Part(Kind.HOST,front));
            check(host.equals(resolve(reloaded,roof).host()),"restored host");
            reloaded.put(rear,new Part(Kind.CONNECTOR,front ^ 1));
            check(resolve(reloaded,roof)==null,"connector rotation");
            reloaded.put(rear,new Part(Kind.THERMAL,front));
            check(resolve(reloaded,roof)==null,"connector replacement");
        }
        System.out.println("Attachment topology checks passed");
    }
}
