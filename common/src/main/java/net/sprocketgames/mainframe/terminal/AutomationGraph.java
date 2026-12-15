package net.sprocketgames.mainframe.terminal;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.sprocketgames.mainframe.core.LogicProgram.Kind;
import net.sprocketgames.mainframe.core.LogicProgram.Node;

/** Editor coordinates and wiring only. Stored positions, node identities and evaluation belong to LogicProgram. */
final class AutomationGraph {
    // Retain existing relative positions while giving old compact layouts room for the new cards.
    static final int SCALE=2, LIMIT=4096;
    static final double MIN_ZOOM=.004, MAX_ZOOM=2;
    record Layout(int width,int height,int panelWidth,boolean panelHidden) {
        int divider(){
            if(panelHidden)return width-6;
            return width-Math.clamp(panelWidth>0?panelWidth:width*28/100,128,Math.max(128,width-152));
        }
        boolean compact(){return width<440;}
        int header(){return 55;}
        int canvas(){return 77;}
        int footer(){return height-25;}
        int canvasWidth(){return divider()-7;}
        int canvasHeight(){return footer()-canvas();}
        int centreX(Box box,double zoom){return (int)Math.round((canvasWidth()-(box.x()+box.right())*zoom)/2);}
        int centreY(Box box,double zoom){return (int)Math.round((canvasHeight()-(box.y()+box.bottom())*zoom)/2);}
    }
    record Point(int x,int y){}
    record Viewport(double left,double top,double right,double bottom){
        static Viewport of(int panX,int panY,double zoom,int width,int height){
            // Include the eight-unit arrowheads, sockets and a screen pixel for rounding.
            return new Viewport((-1-panX)/zoom-8,(-1-panY)/zoom-8,(width+1-panX)/zoom+8,(height+1-panY)/zoom+8);
        }
        boolean visible(Point point){
            return point.x>=left && point.x<=right && point.y>=top && point.y<=bottom;
        }
        boolean visible(Edge edge){
            // Only reject a path if all its bends lie beyond the same boundary.
            int outside=15;
            for(var p:edge.path){
                outside&=(p.x<left?1:p.x>right?2:0)|(p.y<top?4:p.y>bottom?8:0);
                if(outside==0)return true;
            }
            return false;
        }
    }
    record Port(int node,int index) {
        boolean output(){return index<0;}
    }
    record Box(int x,int y,int width,int height) {
        int right(){return x+width;}
        int bottom(){return y+height;}
        boolean contains(double px,double py){return px>=x && px<right() && py>=y && py<bottom();}
        boolean intersects(Box other,int gap){
            return x<other.right()+gap && right()+gap>other.x && y<other.bottom()+gap && bottom()+gap>other.y;
        }
        Point port(int index,int inputs){
            if(index<0)return new Point(right(),y+height/2);
            return new Point(x,y+height/2+(inputs==2?(index==0?-10:10):0));
        }
    }
    record Edge(int source,int destination,int index,List<Point> path){
        boolean hit(double x,double y,double tolerance){
            for(int i=1;i<path.size();i++){
                var a=path.get(i-1);var b=path.get(i);
                if(x>=Math.min(a.x,b.x)-tolerance && x<=Math.max(a.x,b.x)+tolerance
                        && y>=Math.min(a.y,b.y)-tolerance && y<=Math.max(a.y,b.y)+tolerance)return true;
            }
            return false;
        }
    }
    enum Problem { SAME_SIDE, SELF, COMPARE, NUMBER, OCCUPIED, DUPLICATE, CYCLE, MISSING }
    final Map<Integer,Node> nodes=new LinkedHashMap<>();
    final Map<Integer,Box> boxes=new LinkedHashMap<>();
    final List<Edge> edges=new ArrayList<>();
    final Map<Port,Point> ports=new LinkedHashMap<>();
    private Port cycleOrigin;
    private final HashSet<Integer> cycleTargets=new HashSet<>();

    AutomationGraph(List<Node> items){this(items,java.util.Set.of());}
    private final java.util.Set<Integer> bottomOnly;
    AutomationGraph(List<Node> items,java.util.Set<Integer> bottomOnly){
        this.bottomOnly=java.util.Set.copyOf(bottomOnly);
        for(var node:items){
            nodes.put(node.id(),node);
            var box=box(node);
            boxes.put(node.id(),box);
            for(int i=node.type()==net.sprocketgames.mainframe.core.LogicProgram.Type.OUTPUT?0:-1;i<node.sockets();i++)
                ports.put(new Port(node.id(),i),box.port(i,node.sockets()));
        }
        for(var n:items)for(int i=0;i<n.sources().size();i++){
            int source=n.sources().get(i);
            int socket=singleBottom(n)?1:i;
            var a=ports.get(new Port(source,-1));var b=ports.get(new Port(n.id(),socket));
            if(a!=null && b!=null)edges.add(new Edge(source,n.id(),socket,route(a,b,boxes.get(source),boxes.get(n.id()))));
        }
    }

    static boolean binary(Node n){return n.kind()==Kind.SENSOR && n.input().binary();}
    static Box box(Node n){
        int width=switch(n.kind()){
            case SENSOR,TREND,ACTION->136;
            case NOTIFICATION->154;
            case THRESHOLD,CLOCK,DELAY->126;
            default->106;
        };
        return new Box(n.x()*SCALE,n.y()*SCALE,width,switch(n.kind()){
            case ACTION,TREND->80;
            case SENSOR->68;
            default->58;
        });
    }
    private static List<Point> route(Point a,Point b,Box from,Box to){
        if(b.x-a.x>=16){
            int mid=(a.x+b.x)/2;
            return List.of(a,new Point(mid,a.y),new Point(mid,b.y),b);
        }
        int via;
        if(from.bottom()+12<to.y)via=(from.bottom()+to.y)/2;
        else if(to.bottom()+12<from.y)via=(to.bottom()+from.y)/2;
        else via=Math.min(from.y,to.y)-11;
        return List.of(a,new Point(a.x+10,a.y),new Point(a.x+10,via),new Point(b.x-10,via),new Point(b.x-10,b.y),b);
    }
    Port portAt(double x,double y,double zoom){
        double radius=Math.clamp(6/zoom,5,9);
        Port closest=null;
        for(var entry:ports.entrySet()){
            var p=entry.getValue();
            double distance=Math.hypot(x-p.x,y-p.y);
            if(distance<=radius){radius=distance;closest=entry.getKey();}
        }
        return closest;
    }
    Edge edgeAt(double x,double y,double zoom){
        for(var edge:edges.reversed())if(edge.hit(x,y,Math.clamp(3/zoom,2,6)))return edge;
        return null;
    }
    // Only the editor remembers a lone B input. Saved AND/OR sources are a compact list.
    private boolean singleBottom(Node node){
        return node.sockets()==2 && node.sources().size()==1 && bottomOnly.contains(node.id());
    }
    int sourceAt(Node node,int index){
        if(singleBottom(node))return index==1?node.sources().getFirst():-1;
        return index<node.sources().size()?node.sources().get(index):-1;
    }
    boolean occupied(Port input){
        return !input.output() && nodes.containsKey(input.node) && sourceAt(nodes.get(input.node),input.index)>=0;
    }
    Problem check(Port start,Port end){
        if(start==null || end==null || !ports.containsKey(start) || !ports.containsKey(end))return Problem.MISSING;
        if(start.output()==end.output())return Problem.SAME_SIDE;
        var input=start.output()?end:start;
        var from=nodes.get(start.output()?start.node:end.node);
        var to=nodes.get(input.node);
        if(from==to)return Problem.SELF;
        if(!to.accepts(from))return to.kind()==Kind.THRESHOLD?Problem.NUMBER:Problem.COMPARE;
        if(to.sources().contains(from.id()))return Problem.DUPLICATE;
        // Replacing a wire requires explicitly picking up the occupied input.
        if(start.output() && occupied(input))return Problem.OCCUPIED;
        if(!start.equals(cycleOrigin))findCycleTargets(start);
        return cycleTargets.contains(end.node)?Problem.CYCLE:null;
    }

    // A drag tests many sockets against one origin on an immutable graph snapshot.
    // From an output, exclude its ancestors. From an input, exclude its descendants.
    private void findCycleTargets(Port start){
        var downstream=new HashMap<Integer,List<Integer>>();
        if(!start.output())for(var node:nodes.values())for(int source:node.sources())
            downstream.computeIfAbsent(source,k->new ArrayList<>()).add(node.id());
        cycleOrigin=start;
        cycleTargets.clear();
        var pending=new ArrayDeque<Integer>();
        pending.add(start.node);
        while(!pending.isEmpty()){
            int id=pending.remove();
            if(!cycleTargets.add(id))continue;
            if(!start.output())pending.addAll(downstream.getOrDefault(id,List.of()));
            else if(nodes.containsKey(id))pending.addAll(nodes.get(id).sources());
        }
    }
    Node wired(Port start,Port end){
        if(check(start,end)!=null)throw new IllegalArgumentException("Invalid connection");
        Port input=start.output()?end:start;
        int source=start.output()?start.node:end.node;
        Node target=nodes.get(input.node);
        var ids=new ArrayList<>(target.sources());
        if(occupied(input))ids.set(singleBottom(target)?0:input.index,source);
        else ids.add(Math.min(input.index,ids.size()),source);
        return target.withSources(ids);
    }
    Box bounds(){
        if(boxes.isEmpty())return new Box(0,0,1,1);
        int left=Integer.MAX_VALUE,top=Integer.MAX_VALUE,right=Integer.MIN_VALUE,bottom=Integer.MIN_VALUE;
        for(var b:boxes.values()){
            left=Math.min(left,b.x);top=Math.min(top,b.y);
            right=Math.max(right,b.right());bottom=Math.max(bottom,b.bottom());
        }
        return new Box(left-16,top-16,right-left+32,bottom-top+32);
    }
    static double fit(Box b,Layout layout){
        return Math.clamp(Math.min((double)layout.canvasWidth()/b.width,(double)layout.canvasHeight()/b.height),MIN_ZOOM,1);
    }
    static int coordinate(double display){return Math.clamp(Math.round(display/SCALE),-LIMIT,LIMIT);}
    Node place(Node node,int left,int top,int right){
        var size=box(node);
        int x=coordinate(left),y=coordinate(top);
        for(int attempt=0;attempt<=nodes.size()*2+2;attempt++){
            var candidate=node.move(x,y);
            var b=box(candidate);
            int next=x;
            for(var other:boxes.values())if(b.intersects(other,18))next=Math.max(next,coordinate(other.right()+20));
            if(next==x && boxes.values().stream().noneMatch(other->b.intersects(other,18)))return candidate;
            if(next==x || next*SCALE+size.width>right){
                x=coordinate(left);
                y=y*SCALE+size.height+20>LIMIT*SCALE?-LIMIT:y+(size.height+20)/SCALE;
            }else x=next;
        }
        return node.move(x,y);
    }
}
