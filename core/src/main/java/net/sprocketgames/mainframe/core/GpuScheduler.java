package net.sprocketgames.mainframe.core;

import java.util.*;
import net.sprocketgames.mainframe.core.GraphicsCard.Processor;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;

/** Per-computer GPU admission. Requests and effective card capacities are rebuilt each tick. */
public final class GpuScheduler {
    private static final long TURN_TICKS=20;
    private static final int MAX_PRIORITY=8;
    public static final int MAX_REQUESTS_PER_KIND=256;

    public enum Kind { MINING, SIMULATION }
    public enum Wait { CARD, PROCESSOR, CAPACITY, MEMORY, THERMAL }
    public record Key(Kind kind,String id) {}
    public record Card(Pos pos,int vram,int ratedOrdinary,int ratedMatrix,int ordinary,int matrix) {
        public int rated(){return ratedOrdinary+ratedMatrix;}
        public int effective(){return ordinary+matrix;}
    }
    public record Request(Key key,Pos pinned,Pos preferred,int priority,int cap,int vram,int demand) {
        public Request(Key key,Pos pinned,int priority,int cap,int vram,int demand){
            this(key,pinned,null,priority,cap,vram,demand);
        }
        public Request {
            Objects.requireNonNull(key);
            boolean mining=key.kind()==Kind.MINING;
            if(priority<0 || priority>MAX_PRIORITY || cap<1 || cap>100 || (mining?vram<1:vram!=0) || demand<1)
                throw new IllegalArgumentException("Invalid GPU request");
        }
    }
    public record Work(int ordinary,int matrix) {
        public static final Work ZERO=new Work(0,0);
        public int units(){return ordinary+matrix;}
        public int energyQuarters(){return ordinary*Processor.STANDARD.energyQuarters()+matrix*Processor.MATRIX.energyQuarters();}
    }
    public record Grant(Request request,Card card,Work work) {}
    public record Plan(List<Grant> grants,Map<Key,Wait> waiting) {}
    private record Lease(Pos card,long until,int priority) {}
    private static final Comparator<Pos> POS=Comparator.comparingInt(Pos::x).thenComparingInt(Pos::y).thenComparingInt(Pos::z);
    private final Map<Key,Lease> leases=new HashMap<>();
    private final Map<Key,Long> waitingSince=new HashMap<>();

    public Pos card(Key key){var lease=leases.get(key);return lease==null?null:lease.card();}
    public void release(Key key){leases.remove(key);waitingSince.remove(key);}

    private static final class Placed {
        final Request request;
        final int budget;
        int ordinary,matrix;
        Placed(Request request,Card card,long now){
            this.request=request;
            int phase=Math.floorMod(now,100);
            long cap=(long)card.rated()*request.cap();
            budget=Math.min(request.demand(),(int)(((phase+1)*cap)/100-phase*cap/100));
        }
        int room(){return budget-ordinary-matrix;}
        int weight(){int rank=request.priority();return rank<=4?4+rank:2*rank;}
    }
    private static final class Slot {
        final Card card;
        final List<Placed> jobs=new ArrayList<>();
        int free;
        Slot(Card card){this.card=card;free=card.vram();}
    }

    public Plan plan(long now,Collection<Card> cards,Collection<Request> requests){
        var slots=cards.stream().sorted(Comparator.comparing(Card::pos,POS)).map(Slot::new).toList();
        var keys=new HashSet<Key>();
        for(var request:requests)keys.add(request.key());
        leases.keySet().retainAll(keys);
        waitingSince.keySet().retainAll(keys);
        var order=requests.stream().sorted((a,b)->compare(a,b,now)).toList();
        var waiting=new HashMap<Key,Wait>();
        for(var request:order){
            var old=leases.get(request.key());
            Slot selected=null;
            Wait reason=Wait.CARD;
            for(var slot:slots){
                var card=slot.card;
                if(request.pinned()!=null && !request.pinned().equals(card.pos()))continue;
                Kind kind=request.key().kind();
                if(card.rated()==0){reason=later(reason,Wait.PROCESSOR);continue;}
                if(kind==Kind.MINING && request.vram()>card.vram()){reason=later(reason,Wait.CAPACITY);continue;}
                if(card.effective()==0){reason=later(reason,Wait.THERMAL);continue;}
                if(kind==Kind.MINING && request.vram()>slot.free){reason=later(reason,Wait.MEMORY);continue;}
                Pos preferred=old==null?request.preferred():old.card();
                if(card.pos().equals(preferred)){selected=slot;break;}
                if(selected==null || better(slot,selected,kind))selected=slot;
            }
            if(selected==null){
                waiting.put(request.key(),reason);
                waitingSince.putIfAbsent(request.key(),now);
                leases.remove(request.key());
                continue;
            }
            var card=selected.card;
            if(request.key().kind()==Kind.MINING)selected.free-=request.vram();
            selected.jobs.add(new Placed(request,card,now));
            waitingSince.remove(request.key());
            if(old==null || !old.card().equals(card.pos()) || old.until()<=now || old.priority()!=request.priority())
                leases.put(request.key(),new Lease(card.pos(),now+TURN_TICKS,request.priority()));
        }
        var groups=new ArrayList<List<Grant>>(MAX_PRIORITY+1);
        for(int i=0;i<=MAX_PRIORITY;i++)groups.add(null);
        var dispatch=new ArrayList<Grant>(order.size()-waiting.size());
        for(var slot:slots){
            share(slot.card.matrix(),slot.jobs,now,true);
            share(slot.card.ordinary(),slot.jobs,now,false);
            for(var job:slot.jobs){
                int rank=job.request.priority();
                var group=groups.get(rank);
                if(group==null){
                    group=new ArrayList<>();
                    groups.set(rank,group);
                }
                group.add(new Grant(job.request,slot.card,new Work(job.ordinary,job.matrix)));
            }
        }
        // Rotate ties at the point where admitted jobs compete for the same external FE supply.
        for(int priority=MAX_PRIORITY;priority>=0;priority--){
            var group=groups.get(priority);
            if(group==null)continue;
            int start=Math.floorMod(now,group.size());
            for(int i=0;i<group.size();i++)dispatch.add(group.get((i+start)%group.size()));
        }
        return new Plan(List.copyOf(dispatch),Map.copyOf(waiting));
    }

    // Highest priority first. Resolve lease and waiting ties before the stable job identity.
    private int compare(Request a,Request b,long now){
        int c=Integer.compare(b.priority(),a.priority());
        if(c==0)c=Integer.compare(turn(a,now),turn(b,now));
        if(c==0)c=Long.compare(since(a,now),since(b,now));
        if(c==0)c=Boolean.compare(a.pinned()==null,b.pinned()==null);
        if(c==0)c=a.key().kind().compareTo(b.key().kind());
        if(c==0)c=a.key().id().compareTo(b.key().id());
        return c;
    }
    private long since(Request request,long now){
        Long since=waitingSince.get(request.key());
        return since==null?now:since;
    }
    private int turn(Request request,long now){
        var lease=leases.get(request.key());
        if(lease==null || lease.priority()!=request.priority())return 1;
        return lease.until()>now?0:2;
    }
    private static Wait later(Wait a,Wait b){return a.ordinal()>b.ordinal()?a:b;}

    private static boolean better(Slot candidate,Slot current,Kind kind){
        int a=candidate.card.effective()*(current.jobs.size()+1);
        int b=current.card.effective()*(candidate.jobs.size()+1);
        return a>b || a==b && kind==Kind.MINING && candidate.free>current.free;
    }

    private static void share(int capacity,List<Placed> jobs,long now,boolean matrix){
        if(capacity==0 || jobs.isEmpty())return;
        int start=Math.floorMod(now,jobs.size());
        int total=0;
        for(var job:jobs)if(job.room()>0)total+=job.weight();
        if(total==0)return;
        int passed=0,left=capacity,offset=Math.floorMod(Math.floorDiv(now,jobs.size()),total);
        for(int i=0;i<jobs.size();i++){
            var job=jobs.get((i+start)%jobs.size());
            if(job.room()==0)continue;
            int next=passed+job.weight();
            int units=Math.min(job.room(),(next*capacity+offset)/total-(passed*capacity+offset)/total);
            grant(job,units,matrix);
            left-=units;
            passed=next;
        }
        // Work capped by a short batch or a usage limit is available to the other admitted jobs.
        for(int i=0;i<jobs.size() && left>0;i++){
            var job=jobs.get((i+start)%jobs.size());
            int units=Math.min(job.room(),left);
            grant(job,units,matrix);
            left-=units;
        }
    }
    private static void grant(Placed job,int units,boolean matrix){
        if(matrix)job.matrix+=units;
        else job.ordinary+=units;
    }
}
