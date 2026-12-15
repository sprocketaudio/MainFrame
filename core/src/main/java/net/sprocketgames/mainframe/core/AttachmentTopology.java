package net.sprocketgames.mainframe.core;

import java.util.function.Function;
import java.util.function.BiPredicate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Bounded topology reconstructed from block identities and saved facing states. */
public final class AttachmentTopology {
    public static final int MAX_CONNECTORS=16;
    public enum Kind {
        HOST(""), CONNECTOR("attachment_connector"), THERMAL("thermal_regulator"), RESONANCE("resonance_controller"),
        REAGENT("reagent_injector"), COMPRESSION("compression_unit"), FIELD("field_modulator"),
        DIMENSIONAL("dimensional_transposer");
        public final String id;
        Kind(String id){this.id=id;}
    }
    public record Part(Kind kind, int front) {}
    public record Connection<P>(P host,List<P> connectors) {
        public P connector(){return connectors.isEmpty()?null:connectors.getFirst();}
    }
    @FunctionalInterface public interface Step<P> { P apply(P pos, int face); }

    private AttachmentTopology() {}

    public static <P> Connection<P> resolve(P pos, Function<P,Part> read, Step<P> step,
                                            BiPredicate<P,Kind> supports) {
        Part source = read.apply(pos);
        if (source == null) return null;
        if (source.kind == Kind.HOST) return new Connection<>(pos,List.of());
        List<P> path=new ArrayList<>();
        Set<P> seen=new HashSet<>();
        seen.add(pos);
        P current=pos;
        Part part=source;
        while(true){
            if(part.kind==Kind.CONNECTOR){
                if(path.size()==MAX_CONNECTORS)return null;
                path.add(current);
            }
            P next=step.apply(current,part.front);
            if(!seen.add(next))return null;
            Part peer=read.apply(next);
            if(peer==null)return null;
            if(peer.kind==Kind.HOST)return part.front==peer.front
                    && (source.kind==Kind.CONNECTOR || supports.test(next,source.kind))
                    ?new Connection<>(next,List.copyOf(path)):null;
            if(peer.kind!=Kind.CONNECTOR || (part.front^1)==peer.front)return null;
            current=next;
            part=peer;
        }
    }

    public static <P> boolean exposed(P pos, int face, Function<P,Part> read, Step<P> step) {
        Part part = read.apply(pos);
        return part != null && face == (part.front ^ 1) && read.apply(step.apply(pos, face)) == null;
    }
}
