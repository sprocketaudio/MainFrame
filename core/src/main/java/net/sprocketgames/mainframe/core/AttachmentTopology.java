package net.sprocketgames.mainframe.core;

import java.util.function.Function;
import java.util.function.BiPredicate;

/** Bounded topology reconstructed from block identities and saved facing states. */
public final class AttachmentTopology {
    public enum Kind { HOST, CONNECTOR, THERMAL, RESONANCE, REAGENT }
    public record Part(Kind kind, int front) {}
    public record Connection<P>(P host, P connector) {}
    @FunctionalInterface public interface Step<P> { P apply(P pos, int face); }

    private AttachmentTopology() {}

    public static <P> Connection<P> resolve(P pos, Function<P,Part> read, Step<P> step,
                                            BiPredicate<P,Kind> supports) {
        Part source = read.apply(pos);
        if (source == null) return null;
        if (source.kind == Kind.HOST) return new Connection<>(pos, null);
        P next = step.apply(pos, source.front);
        Part peer = read.apply(next);
        if (peer == null) return null;
        if (peer.kind == Kind.HOST && source.front == peer.front
                && (source.kind == Kind.CONNECTOR || supports.test(next, source.kind))) {
            return new Connection<>(next, source.kind == Kind.CONNECTOR ? pos : null);
        }
        if (source.kind == Kind.CONNECTOR || peer.kind != Kind.CONNECTOR
                || (source.front ^ 1) == peer.front) return null;
        P root = step.apply(next, peer.front);
        Part host = read.apply(root);
        return host != null && host.kind == Kind.HOST && host.front == peer.front && supports.test(root, source.kind)
                ? new Connection<>(root, next) : null;
    }

    public static <P> boolean exposed(P pos, int face, Function<P,Part> read, Step<P> step) {
        Part part = read.apply(pos);
        return part != null && face == (part.front ^ 1) && read.apply(step.apply(pos, face)) == null;
    }
}
