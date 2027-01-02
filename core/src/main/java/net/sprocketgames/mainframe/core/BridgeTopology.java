package net.sprocketgames.mainframe.core;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.function.Function;

/** A point-to-point radio joins two wired trees. Each resulting tree may contain one computer. */
public final class BridgeTopology {
    public static final int RANGE=1024;
    public static final int MAX_FREQUENCY=1024;

    // Zero disconnects the bridge. A rename can leave an older frequency intact.
    public static boolean acceptsFrequency(int current,int requested){
        return requested>=0 && (requested<=MAX_FREQUENCY || requested==current);
    }

    public static int freeFrequency(int seed,java.util.function.IntPredicate occupied){
        int start=Math.floorMod(seed,MAX_FREQUENCY);
        for(int i=0;i<MAX_FREQUENCY;i++){
            int frequency=1+(start+i)%MAX_FREQUENCY;
            if(!occupied.test(frequency))return frequency;
        }
        return 0;
    }
    public enum State { UNCONFIGURED, WAITING, RANGE, AMBIGUOUS, DENIED, UNCABLED, INVALID, LOOP, COMPUTERS, CONNECTED }
    public record Segment<T>(T key,List<T> ports,int computers,State state){}
    public record Channel<D>(D dimension,java.util.UUID owner,int frequency){}
    public record Match<T>(State state,T peer){}
    private record Point(int x,int y,int z){
        Point cell(){return new Point(x>>10,y>>10,z>>10);}
        boolean inRange(Point other){
            double dx=(double)x-other.x,dy=(double)y-other.y,dz=(double)z-other.z;
            return dx*dx+dy*dy+dz*dz<=RANGE*(double)RANGE;
        }
    }
    /** A frequency can be reused beyond the range of both endpoints. Both directions must be unambiguous. */
    public static final class ChannelMembers<T>{
        private final Map<Point,Map<T,Point>> cells=new HashMap<>();
        private final Map<T,Point> positions=new HashMap<>();
        public boolean empty(){return positions.isEmpty();}
        public void add(T device,int x,int y,int z){
            var point=new Point(x,y,z);
            remove(device);
            cells.computeIfAbsent(point.cell(),k->new HashMap<>()).put(device,point);
            positions.put(device,point);
        }
        public void remove(T device){
            var point=positions.remove(device);
            if(point==null)return;
            var cell=point.cell();var members=cells.get(cell);
            members.remove(device);
            if(members.isEmpty())cells.remove(cell);
        }
        public Match<T> match(T source){
            var local=neighbour(source);
            if(local.peer==null)return local;
            return source.equals(neighbour(local.peer).peer)?local:new Match<>(State.AMBIGUOUS,null);
        }
        private Match<T> neighbour(T source){
            var point=positions.get(source);
            if(point==null || positions.size()<2)return new Match<>(State.WAITING,null);
            var centre=point.cell();
            T peer=null;
            for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++){
                var nearby=cells.get(new Point(centre.x+dx,centre.y+dy,centre.z+dz));
                if(nearby==null)continue;
                for(var entry:nearby.entrySet()){
                    if(entry.getKey().equals(source) || !point.inRange(entry.getValue()))continue;
                    if(peer!=null)return new Match<>(State.AMBIGUOUS,null);
                    peer=entry.getKey();
                }
            }
            return new Match<>(peer==null?State.RANGE:State.CONNECTED,peer);
        }
    }
    private record Visit<T>(T port,boolean first){}
    public static <T> State verify(T start, Function<T,Segment<T>> wiring, Function<T,T> partner){
        var pending=new ArrayDeque<Visit<T>>();
        var visited=new HashSet<T>();
        pending.add(new Visit<>(start,true));
        int computers=0;
        while(!pending.isEmpty()){
            var visit=pending.remove();
            var segment=wiring.apply(visit.port);
            if(segment.state()!=State.CONNECTED)return segment.state();
            if(!visited.add(segment.key()))return State.LOOP;
            if(visited.size()>64)return State.INVALID;
            computers+=segment.computers();
            if(computers>1)return State.COMPUTERS;
            for(var port:segment.ports()){
                if(!visit.first && port.equals(visit.port))continue;
                var other=partner.apply(port);
                if(other!=null)pending.add(new Visit<>(other,false));
            }
        }
        return State.CONNECTED;
    }
    private BridgeTopology(){}
}
