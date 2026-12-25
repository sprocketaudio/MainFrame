package net.sprocketgames.mainframe.cartography;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;


/** A page covers 16 x 16 x 16 blocks. Only surfaces, actual footsteps and explicit annotations occupy space. */
final class Atlas {
    static final int TERRAIN=0, FOOT=1, MARK=2, ORE=3, GONE=4, DEPLETED=5, SURFACE=6;
    record Point(int x,int y,int z){
        Point plus(int x,int y,int z){return new Point(this.x+x,this.y+y,this.z+z);}
        int distance(Point other){return Math.abs(x-other.x)+Math.abs(y-other.y)+Math.abs(z-other.z);}
        Point region(){return new Point(x>>4,y>>4,z>>4);}
        String file(){return x+"_"+y+"_"+z+".map";}
        @Override public String toString(){return x+" "+y+" "+z;}
    }
    record Spot(Point p,int type,int rgb,String label,long stamp,String previous){
        Spot(Point p,int type,int rgb,String label){this(p,type,rgb,label,System.currentTimeMillis(),"");}
        boolean terrain(){return type==TERRAIN || type==SURFACE;}
        int key(){return (type==GONE || type==SURFACE?TERRAIN:type==DEPLETED?ORE:type)<<12 | (p.x&15)<<8 | (p.y&15)<<4 | (p.z&15);}
        boolean same(Spot v){return (type==v.type || type==SURFACE && v.type==TERRAIN) && rgb==v.rgb && label.equals(v.label);}
    }
    // Traverse each crossed voxel exactly once. The first unknown or occluding cell ends the ray.
    interface Ray {boolean stop(int x,int y,int z);}
    static void trace(double x,double y,double z,double dx,double dy,double dz,int range,Ray ray){
        int a=(int)Math.floor(x),b=(int)Math.floor(y),c=(int)Math.floor(z);
        int u=dx<0?-1:1,v=dy<0?-1:1,w=dz<0?-1:1;
        double k=Math.abs(1/dx),l=Math.abs(1/dy),m=Math.abs(1/dz);
        double i=dx==0?k:(u<0?x-a:a+1-x)*k;
        double j=dy==0?l:(v<0?y-b:b+1-y)*l;
        double h=dz==0?m:(w<0?z-c:c+1-z)*m;
        for(int n=0;n<range*3;n++){
            if(ray.stop(a,b,c))return;
            if(Math.min(i,Math.min(j,h))>range)break;
            if(i<=j && i<=h){if(i>range)return;a+=u;i+=k;}
            else if(j<=h){if(j>range)return;b+=v;j+=l;}
            else{if(h>range)return;c+=w;h+=m;}
        }
    }
    static final class Page {
        final Map<Integer,Spot> cells=new HashMap<>();
        boolean dirty;
        byte[] frozen;
        int checksum;
        void put(Spot s){
            Spot old=cells.get(s.key());
            if(old==null && s.type==GONE && s.previous.isEmpty())return;
            if(old!=null){
                if(old.stamp>s.stamp || old.same(s) && s.stamp-old.stamp<60000)return;
                if(old.same(s) || old.terrain() && s.terrain() && old.label.equals(s.label))s=new Spot(s.p,old.type==SURFACE?SURFACE:s.type,s.rgb,s.label,s.stamp,old.previous);
                else if(s.previous.isEmpty())s=new Spot(s.p,s.type,s.rgb,s.label,s.stamp,old.label);
            }
            cells.put(s.key(),s);dirty=true;frozen=null;
        }
        byte[] encode()throws IOException{
            if(frozen!=null)return frozen;
            var bytes=new ByteArrayOutputStream();
            try(var out=new DataOutputStream(new GZIPOutputStream(bytes))){
                var labels=new LinkedHashMap<String,Integer>();
                for(Spot s:cells.values()){
                    labels.putIfAbsent(s.label,labels.size());
                    labels.putIfAbsent(s.previous,labels.size());
                }
                out.writeInt(labels.size());
                for(String name:labels.keySet())out.writeUTF(name);
                out.writeInt(cells.size());
                for(Spot s:cells.values()){
                    out.writeShort(s.key());out.writeByte(s.type);out.writeInt(s.rgb);
                    out.writeShort(labels.get(s.label));out.writeLong(s.stamp);out.writeShort(labels.get(s.previous));
                }
            }
            frozen=bytes.toByteArray();checksum=Arrays.hashCode(frozen);return frozen;
        }
        static Page read(Point region,byte[] bytes)throws IOException{
            Page page=new Page();
            try(var in=new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes)))){
                int count=in.readInt();
                if(count<0 || count>32768)throw new IOException("Invalid label count");
                var labels=new String[count];
                for(int i=0;i<count;i++)labels[i]=in.readUTF();
                int n=in.readInt();
                if(n<0 || n>16384)throw new IOException("Invalid region");
                for(int i=0;i<n;i++){
                    int key=in.readUnsignedShort();
                    var p=new Point(region.x*16+(key>>8&15),region.y*16+(key>>4&15),region.z*16+(key&15));
                    page.cells.put(key,new Spot(p,in.readUnsignedByte(),in.readInt(),labels[in.readUnsignedShort()],in.readLong(),labels[in.readUnsignedShort()]));
                }
                if(in.read()!=-1)throw new IOException("Trailing data");
            }
            page.frozen=bytes;page.checksum=Arrays.hashCode(bytes);
            return page;
        }
    }
    private record Address(Path dir,Point region){Path file(){return dir.resolve(region.file());}}
    private final LinkedHashMap<Address,Page> cache=new LinkedHashMap<>(128,.75f,true);
    private static void save(Address a,Page page)throws IOException{
        if(!page.dirty)return;
        Files.createDirectories(a.dir);
        Path tmp=a.dir.resolve(a.region.file()+".new");
        Files.write(tmp,page.encode());
        Files.move(tmp,a.file(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
        page.dirty=false;
    }
    // Archive worker only. Briefly remember holes, especially above and below the surface.
    private final LinkedHashMap<Address,Long> absent=new LinkedHashMap<>();
    private boolean missing(Address a){
        if(cache.containsKey(a))return false;
        long now=System.nanoTime();
        Long until=absent.get(a);
        if(until!=null && now-until<0)return true;
        if(Files.exists(a.file()))return false;
        absent.put(a,now+5_000_000_000L);
        if(absent.size()>8192)absent.pollFirstEntry();
        return true;
    }
    private Page get(Address a)throws IOException{
        absent.remove(a);
        var page=cache.get(a);
        if(page==null){
            if(cache.size()>=512){
                var first=cache.firstEntry();
                save(first.getKey(),first.getValue());cache.pollFirstEntry();
            }
            page=Files.exists(a.file())?Page.read(a.region,Files.readAllBytes(a.file())):new Page();
            cache.put(a,page);
        }
        return page;
    }
    void mark(Path dir,Point p,boolean os)throws IOException{
        var key=new Address(dir,p.region());
        var page=get(key);
        if(os){
            flush();
            if(volume(dir.getParent())>RESERVATION-1024)return;
        }
        var previous=page.cells.get(new Spot(p,TERRAIN,0,"").key());
        if(previous!=null && previous.terrain())page.put(new Spot(p,MARK,0x60e5c9,p.toString()));
    }
    void clearObserved(Path dir,Set<Point> clear)throws IOException{
        var visited=new HashMap<Point,Page>();
        for(var p:clear){
            Point region=p.region();
            if(!visited.containsKey(region)){
                var key=new Address(dir,region);
                if(missing(key)){visited.put(region,null);continue;}
                visited.put(region,get(key));
            }
            var page=visited.get(region);
            if(page!=null){
                int index=(p.x&15)<<8 | (p.y&15)<<4 | (p.z&15);
                var previous=page.cells.get(index);
                if(previous!=null && previous.terrain())page.put(new Spot(p,GONE,0,""));
            }
        }
    }
    void refreshOre(Path dir,Point centre,int range,String name,List<Spot> reports,Set<Point> scanned)throws IOException{
        var a=centre.plus(-range,-range,-range).region();
        var b=centre.plus(range,range,range).region();
        for(int x=a.x;x<=b.x;x++)for(int y=a.y;y<=b.y;y++)for(int z=a.z;z<=b.z;z++){
            var address=new Address(dir,new Point(x,y,z));
            if(!scanned.contains(new Point(x,y,z)))continue;
            if(missing(address))continue;
            var page=get(address);
            for(var s:page.cells.values())if(s.type==ORE && s.label.startsWith(name+" (")){
                int dx=s.p.x-centre.x,dy=s.p.y-centre.y,dz=s.p.z-centre.z;
                if(dx*dx+dy*dy+dz*dz<=range*range && reports.stream().noneMatch(r->r.p.equals(s.p)))
                    page.put(new Spot(s.p,DEPLETED,0,s.label));
            }
        }
        record(dir,reports);
    }
    /** Find face-connected groups without traversing intervening stone. */
    static List<Spot> deposits(Point eye,Collection<Point> points,String material){
        var remaining=new LinkedHashSet<>(points);
        var found=new ArrayList<Spot>();
        while(!remaining.isEmpty() && found.size()<128){
            var seed=remaining.removeFirst();
            var closest=seed;
            var queue=new ArrayDeque<Point>();
            queue.add(seed);
            int count=0;
            while(!queue.isEmpty()){
                var here=queue.removeFirst();count++;
                if(here.distance(eye)<closest.distance(eye))closest=here;
                for(int i=-1;i<=1;i+=2){
                    var x=here.plus(i,0,0);if(remaining.remove(x))queue.add(x);
                    var y=here.plus(0,i,0);if(remaining.remove(y))queue.add(y);
                    var z=here.plus(0,0,i);if(remaining.remove(z))queue.add(z);
                }
            }
            found.add(new Spot(closest,ORE,0xffc46c,material+" ("+count+")"));
        }
        found.sort(Comparator.comparingInt(s->s.p.distance(eye)));
        return List.copyOf(found);
    }
    void record(Path dir,Collection<Spot> observations)throws IOException{
        for(Spot s:observations)get(new Address(dir,s.p.region())).put(s);
    }
    byte[] data(Path dir,Point region)throws IOException{
        var a=new Address(dir,region);
        if(missing(a))return null;
        var page=get(a);
        return page.cells.isEmpty()?null:page.encode();
    }
    byte[] changed(Path dir,Point region,Integer known)throws IOException{
        byte[] bytes=data(dir,region);
        if(bytes==null || known==null)return bytes;
        return cache.get(new Address(dir,region)).checksum==known?null:bytes;
    }
    void flush()throws IOException{
        for(var e:cache.entrySet())save(e.getKey(),e.getValue());
    }
    // Changed pages only. A restore merges newer observations in both overlapping and separate regions.
    static final long RESERVATION=64L*1024*1024;
    private long volume(Path dir)throws IOException{
        if(!Files.exists(dir))return 0;
        try(var paths=Files.walk(dir,3)){
            return paths.filter(f->f.getFileName().toString().endsWith(".map")).mapToLong(f->{
                try{return Files.size(f);}catch(IOException e){throw new UncheckedIOException(e);}
            }).sum();
        }
    }
    void merge(Path source,Path destination)throws IOException{merge(source,destination,false);}
    boolean merge(Path source,Path destination,boolean limit)throws IOException{
        try(var copy=new Transfer(source,destination,limit)){
            while(!copy.step()){}
            return !copy.full;
        }
    }
    /** One archive worker owns this cursor. Yield between batches so live observers keep making progress. */
    final class Transfer implements AutoCloseable {
        private final Path source,destination;
        private final boolean limit;
        private java.util.stream.Stream<Path> stream;
        private Iterator<Path> files;
        private boolean sizing;
        private long used;
        boolean full;
        Transfer(Path source,Path destination,boolean limit)throws IOException{
            this.source=source;
            this.destination=destination;
            this.limit=limit;
            flush();
            sizing=limit && Files.isDirectory(destination);
            open(sizing?destination:source);
        }
        private void open(Path path)throws IOException{
            stream=Files.isDirectory(path)?Files.walk(path,2):java.util.stream.Stream.empty();
            files=stream.filter(f->f.getFileName().toString().endsWith(".map")).iterator();
        }
        boolean step()throws IOException{
            long deadline=System.nanoTime()+8_000_000L;
            int budget=sizing?64:12;
            do{
                if(!files.hasNext()){
                    if(!sizing)return true;
                    close();sizing=false;open(source);
                    return false;
                }
                Path file=files.next();
                if(sizing)used+=Files.size(file);
                else copy(file);
                if(full)return true;
            }while(--budget>0 && System.nanoTime()<deadline);
            return false;
        }
        private void copy(Path f)throws IOException{
            Path dir=f.getParent();
            var to=destination.resolve(dir.getFileName());
            var parts=f.getFileName().toString().replace(".map","").split("_");
            var r=new Point(Integer.parseInt(parts[0]),Integer.parseInt(parts[1]),Integer.parseInt(parts[2]));
            var target=new Address(to,r);
            var src=new Address(dir,r);
            // An active survey may have observed this region during another slice.
            if(cache.containsKey(src))save(src,cache.get(src));
            if(cache.containsKey(target))save(target,cache.get(target));
            if(!Files.exists(target.file())){
                long length=Files.size(f);
                if(limit && used+length>RESERVATION){full=true;return;}
                Files.createDirectories(to);
                // Pages are immutable on disk. Every edit atomically replaces just the writer's link.
                try{Files.createLink(target.file(),f);}
                catch(UnsupportedOperationException | IOException ex){
                    Path temp=to.resolve(r.file()+".new");
                    Files.copy(f,temp,StandardCopyOption.REPLACE_EXISTING);
                    Files.move(temp,target.file(),StandardCopyOption.ATOMIC_MOVE);
                }
                used+=length;cache.remove(target);absent.remove(target);return;
            }
            if(Files.isSameFile(f,target.file()) || Files.mismatch(f,target.file())==-1)return;
            var old=get(target);
            var into=new Page();
            into.cells.putAll(old.cells);
            for(var s:get(src).cells.values())into.put(s);
            if(!into.dirty)return;
            long delta=into.encode().length-Files.size(target.file());
            if(limit && used+delta>RESERVATION){full=true;return;}
            used+=delta;
            save(target,into);
            absent.remove(target);cache.put(target,into);
        }
        @Override public void close(){stream.close();}
    }
    private interface Cells { boolean contains(Point point); }
    private static Spot terrain(Map<Point,Page> regions,Point p){
        var page=regions.get(p.region());
        if(page==null)return null;
        var spot=page.cells.get((p.x&15)<<8 | (p.y&15)<<4 | (p.z&15));
        return spot!=null && spot.terrain()?spot:null;
    }

    static Plan route(Collection<Page> pages,Point player,Spot target,java.util.function.Predicate<String> floor){
        if(player==null)return Plan.EMPTY;
        // Footsteps may cross open air during flight. Only surveyed ground can support a route.
        // Received pages are immutable. Probe only the cells reached by the search.
        Map<Point,Page> regions=new HashMap<>();
        for(var page:pages)if(!page.cells.isEmpty())
            regions.put(page.cells.values().iterator().next().p.region(),page);
        Map<String,Boolean> support=new HashMap<>();
        Cells occupied=p->terrain(regions,p)!=null;
        Cells walk=p->{
            var ground=terrain(regions,p.plus(0,-1,0));
            return ground!=null && support.computeIfAbsent(ground.label,floor::test)
                    && !occupied.contains(p) && !occupied.contains(p.plus(0,1,0));
        };
        Point end=target.terrain()?target.p.plus(0,1,0):target.p;
        if(!walk.contains(end) && !target.terrain() && walk.contains(end.plus(0,1,0)))end=end.plus(0,1,0);
        // A player on a bottom slab can share the floor block coordinate.
        if(!walk.contains(player) && walk.contains(player.plus(0,1,0)))player=player.plus(0,1,0);
        else if(!walk.contains(player)){
            for(int drop=1;drop<=32;drop++){
                Point below=player.plus(0,-drop,0);
                if(occupied.contains(below))break;
                if(walk.contains(below)){player=below;break;}
            }
        }
        return straighten(path(walk,player,end,occupied),walk);
    }

    record Plan(List<Point> points,double[] offsets){
        static final Plan EMPTY=new Plan(List.of(),new double[0]);
        double offset(int i,boolean x){return offsets.length==0?0:offsets[2*i+(x?0:1)];}
    }

    // Keep one sample per step for tracking and floor projection. Interpolate
    // the samples along clear runs once, on the route worker.
    static Plan straighten(List<Point> path,Set<Point> walk){return straighten(path,walk::contains);}
    private static Plan straighten(List<Point> path,Cells walk){
        var points=new ArrayList<>(path);
        double[] offsets=new double[2*path.size()];
        for(int i=0;i+1<path.size();){
            Point a=path.get(i);
            int end=i+1;
            while(end<path.size() && end-i<=256){
                Point b=path.get(end);
                if(b.y!=a.y || Math.max(Math.abs(b.x-a.x),Math.abs(b.z-a.z))!=end-i)break;
                end++;
            }
            end=Math.max(i+1,end-1);
            while(end>i+1 && !clearRun(a,path.get(end),walk))end=i+(end-i)/2;
            Point b=path.get(end);
            for(int k=i+1;k<end;k++){
                double t=(double)(k-i)/(end-i);
                double x=a.x+(b.x-a.x)*t,z=a.z+(b.z-a.z)*t;
                Point p=new Point((int)Math.round(x),a.y,(int)Math.round(z));
                points.set(k,p);
                offsets[2*k]=x-p.x;
                offsets[2*k+1]=z-p.z;
            }
            i=end;
        }
        return new Plan(List.copyOf(points),offsets);
    }

    // Sweep the player's 0.6-block footprint along the dominant axis. Each
    // touched column needs surveyed support and headroom across the full span.
    private static boolean clearRun(Point a,Point b,Cells walk){
        int dx=b.x-a.x,dz=b.z-a.z;
        boolean alongX=Math.abs(dx)>=Math.abs(dz);
        int length=Math.max(Math.abs(dx),Math.abs(dz));
        double slope=(double)(alongX?dz:dx)/length;
        for(int k=0;k<=length;k++){
            double u=Math.max(0,k-.8)*slope,v=Math.min(length,k+.8)*slope;
            int low=(int)Math.ceil(Math.min(u,v)-.8),high=(int)Math.floor(Math.max(u,v)+.8);
            for(int q=low;q<=high;q++){
                Point p=alongX?a.plus(k*Integer.signum(dx),0,q):a.plus(q,0,k*Integer.signum(dz));
                if(!walk.contains(p))return false;
            }
        }
        return true;
    }

    static int progress(List<Point> path,int index,Point player){
        int best=index;
        double score=Double.MAX_VALUE;
        for(int i=Math.max(index-2,0);i<Math.min(path.size(),index+16);i++){
            Point p=path.get(i);
            double dx=p.x-player.x,dz=p.z-player.z;
            double cost=dx*dx+dz*dz+Math.min(4,Math.abs(p.y-player.y))*.25;
            if(cost<score){score=cost;best=i;}
        }
        return score<25?best:index;
    }

    // Octile distance is a lower bound even when climbing or detouring around obstacles.
    private record Step(Point point,long cost,long estimate,double deviation){
        static Step from(Point start,Point p,Point end,long cost){
            long dx=(long)end.x-p.x,dz=(long)end.z-p.z;
            long shortest=1000*Math.max(Math.abs(dx),Math.abs(dz))+414*Math.min(Math.abs(dx),Math.abs(dz));
            double deviation=Math.abs(dx*(double)(end.z-start.z)-dz*(double)(end.x-start.x));
            return new Step(p,cost,cost+shortest,deviation);
        }
    }
    private static List<Point> path(Cells walk,Point start,Point end,Cells occupied){
        if(start==null || end==null || !walk.contains(start) || !walk.contains(end))return List.of();
        Map<Point,Point> came=new HashMap<>();
        var best=new HashMap<Point,Long>();
        var queue=new PriorityQueue<>(Comparator.comparingLong(Step::estimate).thenComparingDouble(Step::deviation)
                .thenComparing(Comparator.comparingLong(Step::cost).reversed()));
        best.put(start,0L);
        queue.add(Step.from(start,start,end,0));
        while(!queue.isEmpty()){
            var step=queue.remove();
            var here=step.point;
            if(step.cost!=best.get(here))continue;
            if(here.equals(end)){
                var result=new ArrayDeque<Point>();
                for(Point p=end;!p.equals(start);p=came.get(p))result.addFirst(p);
                result.addFirst(start);
                return List.copyOf(result);
            }
            for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)if(x!=0 || z!=0) {
                // A walkable cell has a solid floor and two free blocks. The same
                // column cannot also support a step up or down from that height.
                var dest=here.plus(x,0,z);
                boolean diagonal=x*z!=0;
                long cost=step.cost+(diagonal?1414:1000);
                if(cost>=best.getOrDefault(dest,Long.MAX_VALUE))continue;
                if(!walk.contains(dest)){
                    if(diagonal)continue;
                    int dy=occupied.contains(dest)?1:-1;
                    dest=dest.plus(0,dy,0);
                    cost=step.cost+1414;
                    if(cost>=best.getOrDefault(dest,Long.MAX_VALUE) || !walk.contains(dest)
                            || occupied.contains((dy>0?here:dest).plus(0,2,0)))continue;
                }
                // Both intermediate cells must also have clear footing.
                if(diagonal && (!walk.contains(here.plus(x,0,0)) || !walk.contains(here.plus(0,0,z))))continue;
                came.put(dest,here);
                best.put(dest,cost);
                queue.add(Step.from(start,dest,end,cost));
            }
        }
        return List.of();
    }
}
