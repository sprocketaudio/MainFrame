package net.sprocketgames.mainframe.core;

import java.util.*;
import net.sprocketgames.mainframe.core.HistoryLog.Channel;
import net.sprocketgames.mainframe.core.HistoryLog.Point;

/** Schedules belong to the computer. Each platter owns its chronological archive. */
public final class RecordingPool implements RecordingStore {
    public static final int PER_PLATTER=1024;
    private final List<HistoryLog> platters;
    private final HistoryLog schedule;

    public RecordingPool(List<HistoryLog> platters,HistoryLog schedule){
        this.platters=List.copyOf(platters);
        this.schedule=schedule;
    }
    public int capacity(){return platters.stream().mapToInt(HistoryLog::recordingCapacity).sum();}
    public int count(){return platters.stream().mapToInt(HistoryLog::count).sum();}
    public Map<Channel,Integer> schedules(){return schedule.schedules();}
    public int interval(Channel c){return schedule.interval(c);}
    public boolean configure(Channel c,int ticks){return !platters.isEmpty() && schedule.configure(c,ticks);}
    public Channel next(long now,int capacity){return schedule.next(now,Math.min(capacity,capacity()));}
    public void record(Channel c,StarterRule.Reading reading,long now,int capacity){
        append(c, reading, now, capacity, 20);
    }
    public Channel due(long now, int admitted) { return schedule.next(now, capacity(), admitted); }
    public boolean append(Channel c, StarterRule.Reading reading, long now, int capacity, int maxAge) {
        return append(c,reading,now,capacity,maxAge,"");
    }
    public String sourceName(Channel channel){
        for(var disk:platters){String name=disk.sourceName(channel);if(!name.isBlank())return name;}return "";
    }
    public boolean append(Channel c,StarterRule.Reading reading,long now,int capacity,int maxAge,String sourceName){
        if (capacity <= 0 || platters.isEmpty() || interval(c) == 0 || schedule.paused(c)) return false;
        var limit=schedule.retention(c);
        if(!limit.equals(HistoryLog.Retention.ALL)){
            int excess=limit.count()==0?0:span(c).count()+1-limit.count();
            discard(c,limit.age()==0?Long.MIN_VALUE:now-limit.age(),excess,16,false);
        }
        var prior=span(c);
        var platter=destination();platter.store(c,reading,now,maxAge,prior.count()==0?-1:prior.last(),interval(c));platter.sourceName(c,sourceName);
        schedule.recorded(c,now);
        return true;
    }
    public HistoryLog.Span span(Channel channel){
        int count=0;long first=Long.MAX_VALUE,last=Long.MIN_VALUE;
        for(var platter:platters){
            var part=platter.span(channel);
            if(part.count()==0)continue;
            count+=part.count();first=Math.min(first,part.first());last=Math.max(last,part.last());
        }
        return new HistoryLog.Span(count,count==0?0:first,count==0?0:last);
    }
    public List<Channel> datasets(Channel after,int limit){
        var result=new ArrayList<Channel>();
        for(int i=0;i<Math.clamp(limit,0,32);i++){
            Channel next=null;
            for(var platter:platters){
                var candidate=platter.nextDataset(after);
                if(candidate!=null && (next==null || HistoryLog.CHANNEL_ORDER.compare(candidate,next)<0))next=candidate;
            }
            if(next==null)break;
            result.add(next);after=next;
        }
        return List.copyOf(result);
    }
    public int discard(Channel channel,long before,int excess,int budget){
        return discard(channel,before,excess,budget,true);
    }
    private int discard(Channel channel,long before,int excess,int budget,boolean explicit){
        int removed=0;
        for(;removed<Math.clamp(budget,0,32);removed++){
            HistoryLog oldest=null;long tick=Long.MAX_VALUE;
            for(var platter:platters){
                var part=platter.span(channel);
                if(part.count()>0 && (oldest==null || part.first()<tick)){oldest=platter;tick=part.first();}
            }
            if(oldest==null || tick>=before && removed>=excess)break;
            oldest.discardFirst(channel,explicit);
        }
        return removed;
    }
    /** Returns the first eight observations in a visible interval, merging the mounted time indexes. */
    public List<Point> details(Channel key,long from,long to){
        if(from<0 || to<=from)return List.of();
        record Stream(int disk,Map.Entry<HistoryLog.TimeKey,Point> head,Iterator<Map.Entry<HistoryLog.TimeKey,Point>> rest){}
        var queue=new PriorityQueue<Stream>(Comparator.comparing((Stream s)->s.head().getKey()).thenComparingInt(Stream::disk));
        for(int disk=0;disk<platters.size();disk++){
            var it=platters.get(disk).indexed(key).subMap(new HistoryLog.TimeKey(from,Long.MIN_VALUE),true,
                    new HistoryLog.TimeKey(to,Long.MIN_VALUE),false).entrySet().iterator();
            if(it.hasNext())queue.add(new Stream(disk,it.next(),it));
        }
        var selected=new ArrayList<Point>(8);
        while(!queue.isEmpty() && selected.size()<8){
            var stream=queue.remove();selected.add(stream.head().getValue());
            if(stream.rest().hasNext())queue.add(new Stream(stream.disk(),stream.rest().next(),stream.rest()));
        }
        return List.copyOf(selected);
    }
    public record Bucket(long start,long end,int count,long min,long max,double mean,boolean gap,long sampleAt){}
    /** A cursor processes at most one bounded slice before returning to the computer scheduler. */
    public final class RangeQuery {
        private final Channel channel;
        private final long from,to;
        private final int bins;
        private final int[] count;
        private final long[] min,max,earliest,latest,predecessor,firstSample,lastSample;
        private final double[] sum;
        private final boolean[] gap;
        private final HistoryLog.TimeKey[] first,last;
        private final long[] generations,sequences;
        private int disk;
        private HistoryLog.TimeKey position;
        RangeQuery(Channel c,long from,long to,int bins){
            if(from<0 || to<=from || to-from>Integer.MAX_VALUE || bins<1 || bins>192)throw new IllegalArgumentException("Invalid plot range");
            this.channel=c;this.from=from;this.to=to;
            first=new HistoryLog.TimeKey[platters.size()];last=new HistoryLog.TimeKey[first.length];
            generations=new long[first.length];sequences=new long[first.length];
            int cadence=Integer.MAX_VALUE;
            for(int i=0;i<first.length;i++){
                generations[i]=platters.get(i).editGeneration();sequences[i]=platters.get(i).sequence();
                var range=range(i);
                if(range.isEmpty())continue;
                var start=range.firstEntry();var end=range.lastEntry();
                first[i]=start.getKey();last[i]=end.getKey();
                int firstCadence=start.getValue().cadence(),lastCadence=end.getValue().cadence();
                if(firstCadence>0)cadence=Math.min(cadence,firstCadence);
                if(lastCadence>0)cadence=Math.min(cadence,lastCadence);
            }
            // The resolution is a ceiling. Narrower bins would create holes in regularly sampled data.
            if(cadence==Integer.MAX_VALUE)cadence=20;
            this.bins=Math.min(bins,Math.max(1,(int)((to-from)/cadence)));
            count=new int[this.bins];min=new long[this.bins];max=new long[this.bins];sum=new double[this.bins];gap=new boolean[this.bins];
            earliest=new long[this.bins];latest=new long[this.bins];predecessor=new long[this.bins];
            firstSample=new long[this.bins];lastSample=new long[this.bins];
        }
        private java.util.NavigableMap<HistoryLog.TimeKey,Point> range(int index){
            return platters.get(index).indexed(channel).subMap(new HistoryLog.TimeKey(from,Long.MIN_VALUE),true,
                    new HistoryLog.TimeKey(to,Long.MIN_VALUE),false);
        }
        /** Normal rollover can move the first sample while a funded query is still running. */
        public boolean readable(){
            for(int i=0;i<generations.length;i++)if(platters.get(i).editGeneration()!=generations[i])return false;
            return true;
        }
        public boolean valid(){
            if(!readable())return false;
            for(int i=0;i<first.length;i++){
                var range=range(i);
                if(range.isEmpty()){if(first[i]!=null)return false;}
                else if(!range.firstKey().equals(first[i]) || !range.lastKey().equals(last[i]))return false;
            }
            return true;
        }
        public boolean complete(){return disk>=platters.size();}
        public void step(){
            if(complete())return;
            if(last[disk]==null){disk++;return;}
            var range=range(disk).headMap(last[disk],true);
            var it=(position==null?range:range.tailMap(position,false)).entrySet().iterator();
            int budget=64;
            while(budget-->0 && it.hasNext()){
                var entry=it.next();var point=entry.getValue();position=entry.getKey();
                if(position.sequence()>sequences[disk])continue;
                int b=(int)((position.tick()-from)*bins/(to-from));
                if(!point.available()){gap[b]=true;continue;}
                if(count[b]==0 || point.tick()<earliest[b]){
                    earliest[b]=point.tick();predecessor[b]=point.previous();
                }
                firstSample[b]=count[b]==0?position.tick():Math.min(firstSample[b],position.tick());
                lastSample[b]=Math.max(lastSample[b],position.tick());
                latest[b]=Math.max(latest[b],point.tick());
                if(point.cadence()>0 && point.previous()>=0 && point.tick()-point.previous()>point.cadence()+20L)gap[b]=true;
                min[b]=count[b]==0?point.value():Math.min(min[b],point.value());
                max[b]=count[b]==0?point.value():Math.max(max[b],point.value());
                sum[b]+=point.value();count[b]++;
            }
            if(!it.hasNext()){disk++;position=null;}
        }
        public List<Bucket> buckets(){
            if(!complete())return List.of();
            var result=new ArrayList<Bucket>();
            long lastWrite=-1;
            for(int b=0;b<bins;b++)if(count[b]>0 || gap[b]){
                boolean missing=lastWrite>=0 && predecessor[b]>lastWrite;
                if(count[b]>0)lastWrite=Math.max(lastWrite,latest[b]);
                long start=from+Math.ceilDiv((to-from)*b,bins);
                long anchor=count[b]==0?start:firstSample[b]+(lastSample[b]-firstSample[b])/2;
                result.add(new Bucket(start,from+Math.ceilDiv((to-from)*(b+1),bins),
                    count[b],min[b],max[b],count[b]==0?0:sum[b]/count[b],gap[b] || missing,anchor));
            }
            return List.copyOf(result);
        }
    }
    public RangeQuery query(Channel channel,long from,long to,int resolution){return new RangeQuery(channel,from,to,resolution);}
    private HistoryLog destination(){
        HistoryLog oldest=platters.getFirst();
        for(var platter:platters){
            if(platter.count()<platter.recordingCapacity())return platter;
            if(platter.oldestTick()<oldest.oldestTick())oldest=platter;
        }
        oldest.discardOldest();
        return oldest;
    }
    void restore(Channel channel,Point point){
        if(platters.stream().allMatch(p->p.count()>=p.recordingCapacity() && p.oldestTick()>=point.tick()))return;
        destination().restorePoint(channel,point);
    }
    private record Cursor(Point point,Iterator<Point> rest,int index){}
    public List<Point> recent(Channel channel,int limit,int capacity){
        if(capacity<=0 || limit<=0)return List.of();
        var queue=new PriorityQueue<>(Comparator.<Cursor>comparingLong(c->c.point.tick()).reversed().thenComparingInt(Cursor::index));
        for(int i=0;i<platters.size();i++){
            var points=platters.get(i).descending(channel);
            if(points.hasNext())queue.add(new Cursor(points.next(),points,i));
        }
        var result=new ArrayList<Point>();
        while(!queue.isEmpty() && result.size()<Math.min(limit,capacity)){
            var cursor=queue.remove();result.add(cursor.point);
            if(cursor.rest.hasNext())queue.add(new Cursor(cursor.rest.next(),cursor.rest,cursor.index));
        }
        return result.reversed();
    }
    public StarterRule.Reading trend(Channel channel,int ticks,long now,int capacity){
        return HistoryLog.trend(recent(channel,256,capacity).reversed().iterator(),interval(channel),ticks,now,capacity);
    }
}
