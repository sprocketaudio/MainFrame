package net.sprocketgames.mainframe.core;

import java.io.*;
import java.util.*;

/** One physical drive stores the bounded set of recording schedules and samples. */
public final class HistoryLog implements RecordingStore {
    private int capacity=RecordingPool.PER_PLATTER;
    public int recordingCapacity(){return capacity;}
    public void reserveSoftware(int mb){
        if(mb<0 || mb>=RecordingPool.PER_PLATTER || mb>0 && count()>RecordingPool.PER_PLATTER-mb)throw new IllegalArgumentException();
        capacity=RecordingPool.PER_PLATTER-mb;
    }
    public static final int MAX_RECORDS = 65536;
    public static final int MAX_CHANNELS = 1024;
    public record Channel(UUID device, StarterRule.Input input,String resource) {
        public Channel(UUID device,StarterRule.Input input) { this(device,input,""); }
        public Channel {
            Objects.requireNonNull(device);Objects.requireNonNull(input);Objects.requireNonNull(resource);
            if (!resource.isEmpty() && (!input.selectable() || !TransferProfile.validId(resource))) throw new IllegalArgumentException("Invalid selector");
        }
    }
    public record Point(long tick,long value,boolean available,long observed,long previous,int cadence) {
        public Point(long tick,long value,boolean available,long observed){this(tick,value,available,observed,-1,0);}
        public Point(long tick,long value,boolean available) { this(tick,value,available,tick); }
    }
    public record Statistics(long observedTicks,double mean,int activePercent) {}
    public static Statistics statistics(List<Point> points,int interval) {
        long covered=0,active=0;
        double integral=0;
        for(int i=1;i<points.size();i++) {
            var start=points.get(i-1);var end=points.get(i);
            long duration=end.tick-start.tick;
            if(!start.available || !end.available || duration<=0 || interval<=0 || duration>interval+20L)continue;
            covered+=duration;
            integral+=duration*(double)start.value;
            if(start.value>0)active+=duration;
        }
        return new Statistics(covered,covered==0?0:integral/covered,covered==0?0:(int)Math.round(100.0*active/covered));
    }
    private static final class Entry {
        final Channel channel;
        final Point point;
        long sequence;
        Entry(Channel channel, Point point) { this.channel=channel; this.point=point; }
    }
    public record Retention(long age,int count) {
        public static final Retention ALL=new Retention(0,0);
        public Retention {
            if(age<0 || age>Integer.MAX_VALUE || count<0 || count>MAX_RECORDS)throw new IllegalArgumentException("Invalid retention");
        }
    }
    public record Span(int count,long first,long last) {}
    private final Map<Channel,String> sourceNames=new HashMap<>();
    String sourceName(Channel channel){return sourceNames.getOrDefault(channel,"");}
    void sourceName(Channel channel,String name){
        if(!name.isBlank())sourceNames.put(channel,name.substring(0,Math.min(48,name.length())));
    }
    private long sequence,editGeneration;
    record TimeKey(long tick,long sequence) implements Comparable<TimeKey> {
        public int compareTo(TimeKey other){
            int order=Long.compare(tick,other.tick);
            return order!=0?order:Long.compare(sequence,other.sequence);
        }
    }
    private static TimeKey key(Entry e){
        return new TimeKey(e.point.available() && e.point.observed()>=0?e.point.observed():e.point.tick(),e.sequence);
    }
    private final Map<Channel,NavigableMap<TimeKey,Point>> indexed=new HashMap<>();
    long editGeneration(){return editGeneration;}
    long sequence(){return sequence;}
    NavigableMap<TimeKey,Point> indexed(Channel channel){return indexed.getOrDefault(channel,Collections.emptyNavigableMap());}
    private void forget(Entry entry){
        var index=indexed.get(entry.channel);
        index.remove(key(entry));
        if(index.isEmpty()){indexed.remove(entry.channel);sourceNames.remove(entry.channel);}
    }
    private final Set<Channel> paused=new HashSet<>();
    private final Map<Channel,Retention> limits=new HashMap<>();
    public boolean paused(Channel c){return paused.contains(c);}
    public boolean pause(Channel c,boolean value){
        if(!writable || !intervals.containsKey(c))return false;
        if(value?paused.add(c):paused.remove(c)){channelOrder=null;due.remove(c);changed();}
        return true;
    }
    public Retention retention(Channel c){return limits.getOrDefault(c,Retention.ALL);}
    public boolean retention(Channel c,Retention limit){
        if(!writable || !intervals.containsKey(c))return false;
        if(limit.equals(Retention.ALL))limits.remove(c);else limits.put(c,limit);
        changed();return true;
    }
    private final LinkedHashMap<Channel,Integer> intervals = new LinkedHashMap<>();
    private final LinkedHashSet<Entry> records = new LinkedHashSet<>();
    public static final Comparator<Channel> CHANNEL_ORDER=Comparator.comparing(Channel::device).thenComparing(Channel::input).thenComparing(Channel::resource);
    private final NavigableMap<Channel,ArrayDeque<Entry>> series=new TreeMap<>(CHANNEL_ORDER);
    private final Map<Channel,Long> due = new HashMap<>();
    private long revision;
    private int cursor;
    private List<Channel> channelOrder;
    private Runnable dirty=()->{};
    private boolean writable=true;
    public static HistoryLog unavailable() {
        var log=new HistoryLog();log.writable=false;return log;
    }
    public void onChanged(Runnable listener) {dirty=Objects.requireNonNull(listener);}
    public boolean empty(){return intervals.isEmpty() && records.isEmpty();}
    private void changed(){revision++;dirty.run();}
    public long revision() { return revision; }
    public int count() { return records.size(); }
    public Map<Channel,Integer> schedules() { return Map.copyOf(intervals); }
    public int scheduleCount(){return intervals.size();}
    public int interval(Channel channel) { return intervals.getOrDefault(channel,0); }
    public boolean configure(Channel c,int ticks) {
        if(!writable)return false;
        channelOrder = null;
        if (ticks==0) { intervals.remove(c); paused.remove(c); limits.remove(c); due.remove(c); changed(); return true; }
        if (ticks<20 || ticks>72000 || !intervals.containsKey(c) && intervals.size()>=MAX_CHANNELS) return false;
        intervals.put(c,ticks); due.remove(c); changed(); return true;
    }
    public Channel next(long now,int capacity) { return next(now,capacity,intervals.size()); }
    Channel next(long now,int capacity,int admitted) {
        int count = Math.min(admitted, channels().size());
        if (capacity <= 0 || count <= 0) return null;
        var channels = channels();
        for (int i = 0; i < count; i++) {
            int index = Math.floorMod(cursor + i, count);
            var channel = channels.get(index);
            if (now >= due.getOrDefault(channel, Long.MIN_VALUE)) {
                cursor = (index + 1) % count;
                return channel;
            }
        }
        return null;
    }
    void recorded(Channel channel, long now) { due.put(channel, now + intervals.get(channel)); }
    public List<Channel> channels() {
        if (channelOrder == null) channelOrder = intervals.keySet().stream().filter(c->!paused.contains(c)).toList();
        return channelOrder;
    }
    public void record(Channel c,StarterRule.Reading reading,long now,int capacity) {
        if (!writable || capacity<=0 || paused.contains(c) || !intervals.containsKey(c)) return;
        store(c,reading,now,20);
        trim(capacity);
        recorded(c,now);
    }
    void store(Channel c,StarterRule.Reading reading,long now,int maxAge){
        store(c,reading,now,maxAge,-1,0);
    }
    void store(Channel c,StarterRule.Reading reading,long now,int maxAge,long previous,int cadence){
        append(c,new Point(now,reading.value(),reading.available() && reading.sampledAt()>=0 && reading.sampledAt()<=now && now-reading.sampledAt()<=maxAge,reading.sampledAt(),previous,cadence));
        changed();
    }
    long oldestTick(){return records.isEmpty()?Long.MAX_VALUE:records.getFirst().point.tick;}
    /** Moves an existing controller archive onto physical media before new samples are taken. */
    public void moveTo(RecordingPool pool){
        if(!writable || pool.capacity()==0)return;
        for(var entry:intervals.entrySet())if(pool.interval(entry.getKey())==0)pool.configure(entry.getKey(),entry.getValue());
        for(var entry:records)pool.restore(entry.channel,entry.point);
        records.clear();series.clear();indexed.clear();editGeneration++;paused.clear();limits.clear();intervals.clear();due.clear();channelOrder=null;changed();
    }
    void restorePoint(Channel channel,Point point){
        if(records.isEmpty() || records.getLast().point.tick<=point.tick)append(channel,point);
        else{
            var entries=new ArrayList<>(records);
            entries.add(new Entry(channel,point));entries.sort(Comparator.comparingLong(e->e.point.tick));
            records.clear();series.clear();indexed.clear();editGeneration++;for(var entry:entries)append(entry.channel,entry.point);
        }
        changed();
    }
    void discardOldest(){
        var e=records.removeFirst();forget(e);var points=series.get(e.channel);points.removeFirst();
        if(points.isEmpty())series.remove(e.channel);
        changed();
    }
    Iterator<Point> descending(Channel channel){
        var points=series.get(channel);
        if(points==null)return Collections.emptyIterator();
        var iterator=points.descendingIterator();
        return new Iterator<>() {
            public boolean hasNext(){return iterator.hasNext();}
            public Point next(){return iterator.next().point;}
        };
    }
    public void trim(int capacity) {
        if(!writable || capacity<=0 || records.size()<=Math.min(capacity,MAX_RECORDS))return;
        editGeneration++;
        while(records.size()>Math.min(capacity,MAX_RECORDS)) {
            var e=records.removeFirst();forget(e); var points=series.get(e.channel); points.removeFirst();
            if (points.isEmpty()) series.remove(e.channel);
        }
        changed();
    }
    private void append(Channel c,Point p) {
        var entry=new Entry(c,p);entry.sequence=++sequence;
        indexed.computeIfAbsent(c,k->new TreeMap<>()).put(key(entry),p);records.add(entry); series.computeIfAbsent(c,k->new ArrayDeque<>()).addLast(entry);
    }
    public Span span(Channel c){
        var q=series.get(c);
        return q==null?new Span(0,0,0):new Span(q.size(),q.getFirst().point.tick,q.getLast().point.tick);
    }
    Channel nextDataset(Channel after){return after==null?(series.isEmpty()?null:series.firstKey()):series.higherKey(after);}
    void discardFirst(Channel c,boolean explicit){
        if(explicit)editGeneration++;
        var q=series.get(c);var entry=q.removeFirst();records.remove(entry);forget(entry);
        if(q.isEmpty())series.remove(c);
        changed();
    }
    public List<Point> recent(Channel channel,int limit,int capacity) {
        if (capacity<=0 || limit<=0) return List.of();
        var source=series.get(channel); if (source==null) return List.of();
        var result=new ArrayList<Point>();
        for(var it=source.descendingIterator();it.hasNext() && result.size()<Math.min(limit,capacity);) result.add(it.next().point);
        return List.copyOf(result.reversed());
    }
    public StarterRule.Reading trend(Channel channel,int ticks,long now,int capacity) {
        return trend(descending(channel),interval(channel),ticks,now,capacity);
    }
    static StarterRule.Reading trend(Iterator<Point> it,int interval,int ticks,long now,int capacity){
        if(capacity<=0 || ticks<1 || interval<=0 || !it.hasNext())return StarterRule.Reading.missing();
        Point latest=it.next();
        if (latest.observed<0 || latest.observed>latest.tick || !latest.available || latest.tick>now || now-latest.tick>interval+20L) return StarterRule.Reading.missing();
        long newer=latest.tick;
        int visited=1;
        while(it.hasNext() && ++visited<=Math.min(256,capacity)){
            var p=it.next(); if(!p.available || newer-p.tick>interval+20L) return StarterRule.Reading.missing();
            newer=p.tick;
            if(p.observed<=latest.observed-ticks && p.observed<latest.observed) {
                try {
                    return new StarterRule.Reading(Math.subtractExact(latest.value,p.value),latest.observed,true,0,0,latest.observed-p.observed);
                } catch (ArithmeticException outsideRange) { return StarterRule.Reading.missing(); }
            }
        }
        return StarterRule.Reading.missing();
    }
    /** Only logging policy belongs to a computer backup. Samples and due times stay local. */
    public HistoryLog settingsCopy(java.util.function.UnaryOperator<UUID> binding,long nextRevision) {
        if(!writable)throw new IllegalArgumentException("Unreadable logging policy");
        var copy=new HistoryLog();
        intervals.forEach((key,ticks)->{
            var mapped=new Channel(binding.apply(key.device()),key.input(),key.resource());
            copy.configure(mapped,ticks);
            copy.pause(mapped,paused(key));
            copy.retention(mapped,retention(key));
            copy.sourceName(mapped,sourceName(key));
        });
        copy.revision=nextRevision;
        return copy;
    }

    public byte[] bytes() {
        try {
            var bytes=new ByteArrayOutputStream();
            try(var out=new DataOutputStream(bytes)) {
                out.writeByte(6);
                var channels=new LinkedHashSet<>(intervals.keySet());channels.addAll(series.keySet());
                var ids=new HashMap<Channel,Integer>();out.writeInt(channels.size());
                for(var c:channels) {
                    ids.put(c,ids.size());out.writeLong(c.device.getMostSignificantBits());out.writeLong(c.device.getLeastSignificantBits());
                    out.writeUTF(c.input.name());out.writeUTF(c.resource);out.writeInt(interval(c));out.writeBoolean(paused(c));out.writeLong(retention(c).age());out.writeInt(retention(c).count());out.writeUTF(sourceName(c));
                }
                out.writeInt(records.size());
                for(var e:records) {
                    out.writeInt(ids.get(e.channel));out.writeLong(e.point.tick);out.writeLong(e.point.observed);out.writeLong(e.point.value);out.writeBoolean(e.point.available);out.writeLong(e.point.previous);out.writeInt(e.point.cadence);
                }
            }
            return bytes.toByteArray();
        } catch(IOException impossible){throw new IllegalStateException(impossible);}
    }
    public static HistoryLog decode(byte[] data) {
        var log=new HistoryLog(); if(data.length==0)return log;
        if(data.length>8*1024*1024)throw new IllegalArgumentException("History exceeds storage limit");
        try(var in=new DataInputStream(new ByteArrayInputStream(data))) {
            int version=in.readUnsignedByte();if(version<2 || version>6)throw new IOException("Unsupported history");
            int count=in.readInt(); if(count<0 || count>MAX_RECORDS+MAX_CHANNELS)throw new IOException("Invalid channel count");
            var channels=new ArrayList<Channel>();var seen=new HashSet<Channel>();
            for(int i=0;i<count;i++) {
                var c=new Channel(new UUID(in.readLong(),in.readLong()),StarterRule.Input.valueOf(in.readUTF()),in.readUTF());
                if(!seen.add(c))throw new IOException("Duplicate channel");channels.add(c);
                int interval=in.readInt(); if(interval!=0 && !log.configure(c,interval))throw new IOException("Invalid interval");
                if(version>=3){
                    boolean paused=in.readBoolean();var limit=new Retention(in.readLong(),in.readInt());
                    if(paused && !log.pause(c,true) || !limit.equals(Retention.ALL) && !log.retention(c,limit))throw new IOException("Invalid settings");
                    if(version>=4)log.sourceName(c,in.readUTF());
                }
            }
            int records=in.readInt(); if(records<0 || records>MAX_RECORDS)throw new IOException("Invalid history size");
            for(int i=0;i<records;i++) {
                int c=in.readInt();if(c<0 || c>=count)throw new IOException("Missing channel");
                long time=in.readLong(),observed=in.readLong();
                var channel=channels.get(c);
                long value=in.readLong();
                if(version<6)value=channel.input().sampleUnits(value);
                log.append(channel,new Point(time,value,in.readBoolean(),observed,version>=5?in.readLong():-1,version>=5?in.readInt():0));
            }
            if(in.read()!=-1)throw new IOException("Invalid trailing history");
            log.revision=0;return log;
        } catch(IOException e){throw new IllegalArgumentException("Invalid history",e);}
    }
}
