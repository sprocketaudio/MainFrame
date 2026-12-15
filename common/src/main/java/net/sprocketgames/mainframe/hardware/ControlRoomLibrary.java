package net.sprocketgames.mainframe.hardware;

import com.google.gson.Gson;
import java.util.*;
import net.sprocketgames.mainframe.core.HistoryLog.Channel;
import net.sprocketgames.mainframe.runtime.ControlRoomLimits;
import static net.sprocketgames.mainframe.runtime.ControlRoomLimits.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Shared computer content. Desktop window geometry is personal and stored separately. */
public final class ControlRoomLibrary {
    public enum SaveResult { SAVED, CONFLICT, LIMIT, SIZE }
    private static boolean expands(int next,int current,int limit){return next>limit && next>current;}
    public enum Kind { VALUE, BAR, GAUGE, STATUS, TEXT, ICON, CHART, TOGGLE, PULSE, INDICATOR }
    public record Colours(Integer normal,Integer warning,Integer critical){
        public int normal(int accent){return normal==null?accent:normal | 0xff000000;}
        public int warningColour(){return warningColour(false);}
        public int warningColour(boolean light){return warning==null?(light?0xff915900:0xffe9b666):warning | 0xff000000;}
        public int criticalColour(){return criticalColour(false);}
        public int criticalColour(boolean light){return critical==null?(light?0xffae3d38:0xffe18676):critical | 0xff000000;}
    }
    public enum DisplayOption { HIDE_TITLE, HIDE_VALUE, HIDE_STATUS, WARN_ABOVE, CRITICAL_ABOVE }
    public enum Alignment { LEFT, CENTRE, RIGHT }
    public record SourceHint(net.sprocketgames.mainframe.core.StarterRule.Input input,String resource,boolean usedCapacity){
        public SourceHint{
            Objects.requireNonNull(input);
            if(resource==null)resource="";
            if(resource.length()>128)throw new IllegalArgumentException("Resource ID too long");
        }
    }
    public record Format(int digits,boolean abbreviated,boolean units,int interval,Colours colours,int flags,int textSize,Alignment alignment,SourceHint hint){
        public Format(int digits,boolean abbreviated,boolean units,int interval,Colours colours,int flags,int textSize,Alignment alignment){
            this(digits,abbreviated,units,interval,colours,flags,textSize,alignment,null);
        }
        public Format withHint(SourceHint next){return new Format(digits,abbreviated,units,interval,colours,flags,textSize,alignment,next);}
        public Format(int digits,boolean abbreviated,boolean units,int interval){this(digits,abbreviated,units,interval,null);}
        public Format(int digits,boolean abbreviated,boolean units,int interval,Colours colours){this(digits,abbreviated,units,interval,colours,0,0,Alignment.LEFT);}
        public Colours tones(){return colours==null?DEFAULT_COLOURS:colours;}
        private static final Colours DEFAULT_COLOURS=new Colours(null,null,null);
        public static final Format DEFAULT=new Format(-1,false,true,20);
        public Format{
            if(alignment==null)alignment=Alignment.LEFT;
            if(digits < -1 || digits>3 || interval<20 || interval>1200 || textSize<0 || textSize>4)throw new IllegalArgumentException("Invalid reading format");
        }
        public boolean has(DisplayOption option){return (flags & (1<<option.ordinal()))!=0;}
        public Format toggle(DisplayOption option){return new Format(digits,abbreviated,units,interval,colours,flags^(1<<option.ordinal()),textSize,alignment,hint);}
        public Format numbers(int precision,boolean shortNumbers,boolean showUnits,int ticks){return new Format(precision,shortNumbers,showUnits,ticks,colours,flags,textSize,alignment,hint);}
        public Format tones(Colours next){return new Format(digits,abbreviated,units,interval,next,flags,textSize,alignment,hint);}
        public Format lettering(int size,Alignment align){return new Format(digits,abbreviated,units,interval,colours,flags,size,align,hint);}
    }
    public static int minWidth(Kind kind){return switch(kind){case TOGGLE,INDICATOR,CHART->80;case GAUGE,PULSE->48;default->32;};}
    public static int minHeight(Kind kind){return switch(kind){case TEXT->16;case VALUE,BAR,STATUS->26;case ICON->32;case CHART,GAUGE->44;default->40;};}
    public record Widget(Kind kind,int x,int y,int width,int height,String title,Channel source,UUID output,
                         String icon,long minimum,long maximum,int holdTicks,Long amberBelow,Long redBelow,Format format) {
        public Widget(Kind kind,int x,int y,int width,int height,String title,Channel source,UUID output,String icon,long minimum,long maximum,int holdTicks,Long amberBelow,Long redBelow){
            this(kind,x,y,width,height,title,source,output,icon,minimum,maximum,holdTicks,amberBelow,redBelow,Format.DEFAULT);
        }
        public Widget(Kind kind,int x,int y,int width,int height,String title,Channel source,UUID output,String icon,long minimum,long maximum){
            this(kind,x,y,width,height,title,source,output,icon,minimum,maximum,0,null,null);
        }
        public Widget {
            Objects.requireNonNull(kind);Objects.requireNonNull(title);Objects.requireNonNull(icon);
            if(format==null)format=Format.DEFAULT;
            if(holdTicks==0)holdTicks=kind==Kind.PULSE?20:600;
            if(holdTicks<1 || holdTicks>1200)throw new IllegalArgumentException("Invalid widget settings");
            if(title.length()>48 || icon.length()>128 || x<0 || y<0 || x>CANVAS_MAX || y>CANVAS_MAX || width<32 || height<16
                    || width>CANVAS_MAX || height>CANVAS_MAX || minimum>=maximum)throw new IllegalArgumentException("Invalid widget");
        }
        public Widget bounds(int x,int y,int w,int h){return new Widget(kind,x,y,w,h,title,source,output,icon,minimum,maximum,holdTicks,amberBelow,redBelow,format);}
        public Widget bind(Channel key,UUID actuator){return new Widget(kind,x,y,width,height,title,key,actuator,icon,minimum,maximum,holdTicks,amberBelow,redBelow,format);}
        public Widget appearance(Format value){return new Widget(kind,x,y,width,height,title,source,output,icon,minimum,maximum,holdTicks,amberBelow,redBelow,value);}
        public long sampleUnits(long setting){
            return source==null?setting:source.input().sampleUnits(setting);
        }
        public boolean matches(long value,boolean critical){
            Long level=critical?redBelow:amberBelow;
            if(level==null)return false;
            long threshold=sampleUnits(level);
            return format.has(critical?DisplayOption.CRITICAL_ABOVE:DisplayOption.WARN_ABOVE)?value>threshold:value<threshold;
        }
        public int controlTop(){return y+(format.has(DisplayOption.HIDE_TITLE)?3:13);}
        public int controlHeight(){return Math.max(0,Math.min(24,height-(controlTop()-y)-((kind==Kind.INDICATOR || !format.has(DisplayOption.HIDE_STATUS)) && height>=36?13:3)));}
        public int segmentEdge(int segment){
            int inner=width-6;
            // Auto has four letters. Give its segment a little extra room in narrow switches.
            return x+3+inner*segment/3+(segment==1?2:0);
        }
        public int commandAt(double px,double py){
            if(!control() || px<x+3 || px>=x+width-3 || py<controlTop() || py>=controlTop()+controlHeight())return -1;
            if(kind==Kind.PULSE)return 1;
            for(int segment=0;segment<3;segment++)if(px>=segmentEdge(segment) && px<segmentEdge(segment+1)-1)return segment;
            return -1;
        }
        public boolean usesHardwareCapacity(){
            var hint=format.hint();
            return hint!=null && hint.usedCapacity() && (source==null || source.input()==hint.input())
                    && switch(hint.input()){case CPU_WORK,CPU_FREE_RULES,CPU_FREE_STORAGE->true;default->false;};
        }
        public boolean percentage(){
            var input=source!=null?source.input():format.hint()!=null?format.hint().input():null;
            return input!=null && (input.percentage() || usesHardwareCapacity() && input==net.sprocketgames.mainframe.core.StarterRule.Input.CPU_WORK);
        }
        public boolean control(){return kind==Kind.TOGGLE || kind==Kind.INDICATOR || kind==Kind.PULSE;}
    }
    public enum Scheme {
        DEFAULT(0x182b30,0x30444a,0xdce8e4,0xafc9c3,0x81cbbb),
        MIDNIGHT(0x172131,0x2e3c51,0xdfe7f3,0xb2c5df,0x90b9eb),
        TERMINAL(0x101e18,0x25392e,0xd5e9d6,0xb5d9b6,0x83c991),
        LIGHT(0xd9e0e1,0xf5f7f5,0x233437,0x395459,0x226f68),
        CUSTOM(0,0,0,0,0);
        private final int canvas,widget,text,heading,accent;
        Scheme(int canvas,int widget,int text,int heading,int accent){
            this.canvas=0xff000000|canvas;this.widget=0xff000000|widget;this.text=0xff000000|text;
            this.heading=0xff000000|heading;this.accent=0xff000000|accent;
        }
        public Board apply(Board b){
            Skin old=b.skin();
            Skin next=this==CUSTOM?new Skin(old.text,old.heading,old.widget,old.transparent,old.border,this):
                    skin(old.transparent,old.border);
            return new Board(b.id,b.revision,b.name,b.width,b.height,this==CUSTOM?b.background:canvas,
                    this==CUSTOM?b.accent:accent,b.widgets,next,b.snapToGrid);
        }
        private Skin skin(boolean transparent,boolean border){return new Skin(text,heading,widget,transparent,border,this);}
    }
    public record Skin(int text,int heading,int widget,boolean transparent,boolean border,Scheme scheme){
        public Skin(int text,int heading,int widget,boolean transparent,boolean border){this(text,heading,widget,transparent,border,Scheme.CUSTOM);}
        public Skin{if(scheme==null)scheme=Scheme.CUSTOM;}
        public static final Skin DEFAULT=new Skin(0xffe7ebe7,0xffe7ebe7,0xff26383b,false,true);
    }
    public record Board(UUID id,long revision,String name,int width,int height,int background,int accent,List<Widget> widgets,Skin skin,boolean snapToGrid){
        public static Board blank(String name){
            var palette=Scheme.DEFAULT;
            return new Board(UUID.randomUUID(),0,name,240,144,palette.canvas,palette.accent,List.of(),palette.skin(false,false),true);
        }
        public Board(UUID id,long revision,String name,int width,int height,int background,int accent,List<Widget> widgets,Skin skin){
            this(id,revision,name,width,height,background,accent,widgets,skin,false);
        }
        public Board(UUID id,long revision,String name,int width,int height,int background,int accent,List<Widget> widgets){
            this(id,revision,name,width,height,background,accent,widgets,Skin.DEFAULT);
        }
        public Board {
            Objects.requireNonNull(id);name=name.strip();widgets=List.copyOf(widgets);if(skin==null)skin=Skin.DEFAULT;
            if(name.isEmpty() || name.length()>48 || width<120 || width>CANVAS_MAX || height<64 || height>CANVAS_MAX || widgets.size()>WIDGET_MAX)
                throw new IllegalArgumentException("Invalid dashboard");
            for(var widget:widgets)if(widget.x+widget.width>width || widget.y+widget.height>height)throw new IllegalArgumentException("Outside canvas");
            background|=0xff000000;accent|=0xff000000;
        }
        public boolean lightSurface(){
            int colour=skin.transparent?background:skin.widget;
            return (colour>>16&255)*299+(colour>>8&255)*587+(colour&255)*114>=150000;
        }
        public boolean sameReadings(Board other){
            if(this==other)return true;
            if(other==null || !id.equals(other.id) || widgets.size()!=other.widgets.size())return false;
            for(int i=0;i<widgets.size();i++){
                var a=widgets.get(i);
                var b=other.widgets.get(i);
                if(a.kind()!=b.kind() || !Objects.equals(a.source(),b.source()) || !Objects.equals(a.output(),b.output())
                        || a.format().interval()!=b.format().interval())return false;
            }
            return true;
        }
        public int commandAt(double px,double py){
            if(!Double.isFinite(px) || !Double.isFinite(py) || px<0 || py<0 || px>=width || py>=height)return -1;
            for(int i=widgets.size()-1;i>=0;i--){
                var widget=widgets.get(i);
                if(px<widget.x || px>=widget.x+widget.width || py<widget.y || py>=widget.y+widget.height)continue;
                int command=widget.commandAt(px,py);
                return command<0?-1:i*3+command;
            }
            return -1;
        }
        public Board edit(String name,int width,int height,List<Widget> widgets){
            return new Board(id,revision,name,width,height,background,accent,widgets,skin,snapToGrid);
        }
    }
    public enum PlotStyle { LINE,BAR,AREA }
    public record Axis(boolean automatic,long low,long high,Long threshold,String label){
        public Axis(boolean automatic,long low,long high,Long threshold){this(automatic,low,high,threshold,"");}
        public Axis {if(label==null)label="";if(label.length()>40)throw new IllegalArgumentException("Reference label too long");if(!automatic && low>=high)throw new IllegalArgumentException("Invalid axis");}
        public static final Axis AUTO=new Axis(true,0,100,null);
    }
    public record Series(Channel key,boolean right,int color,boolean showMinMax){
        public Series(Channel key,boolean right,int color){this(key,right,color,false);}
        public Series {Objects.requireNonNull(key);color|=0xff000000;}
    }
    public static String units(Channel key){
        var input=key.input();
        if(input.percentage())return "%";
        if(input.thermalUnit()!=null)return input.thermalUnit();
        if(input.notification())return "";
        if(input.production())return input.productionUnit();
        return switch(input){
            case STORED_FE,FE_CAPACITY->"FE";case CPU_SUPPLY,CPU_BACKUP_DRAW,THERMAL_GENERATION->"FE/t";case ENERGY_FLOW->"FE/20t";
            case STORED_FLUID,FLUID_CAPACITY,MEKANISM_CHEMICAL,CHEMICAL_CAPACITY->"mB";case FLUID_FLOW,MEKANISM_CHEMICAL_FLOW->"mB/20t";
            case ITEM_COUNT,AE2_MONITOR_ITEMS->"items";case ITEM_FLOW->"items/20t";
            case COOLANT_VOLUME,COOLANT_CAPACITY->"mB";case COOLANT_CIRCULATION->"mB/t";case COOLANT_HEAT,COMBUSTION_HEAT->"mHU/t";case CPU_TEMPERATURE,COOLANT_TEMPERATURE->"°C";case CREATE_RPM->"RPM";case MEKANISM_JOULES->"J";
            case PLAYER_NEARBY->"players";case REDSTONE_INPUT->"signal";case CPU_WORK->"MIPS";
            case RAM_USED,RAM_CAPACITY,VRAM_USED,VRAM_CAPACITY,STORAGE_USED,STORAGE_CAPACITY,MINING_STORAGE->"MB";
            case GPU_WORK,GPU_CAPACITY,MINING_WORK->"GFLOPS";case GPU_TEMPERATURE->"°C";
            case CPU_FREE_RULES->"GB";case CPU_FREE_STORAGE->"MB";case CPU_FREE_ADDRESSES->"addresses";
            default->input.name();
        };
    }
    public record Chart(UUID id,long revision,String name,PlotStyle style,List<Series> series,int ticks,Axis left,Axis right){
        public Chart {
            Objects.requireNonNull(id);Objects.requireNonNull(style);Objects.requireNonNull(left);Objects.requireNonNull(right);
            name=name.strip();series=List.copyOf(series);
            if(name.isBlank() || name.length()>48 || series.size()>SERIES_MAX || ticks<20 || ticks>24000000)throw new IllegalArgumentException("Invalid chart");
            String[] axes=new String[2];var distinct=new HashSet<Channel>();
            for(var s:series){
                int a=s.right?1:0;String unit=units(s.key);
                if(!distinct.add(s.key) || axes[a]!=null && !unit.equals(axes[a]))throw new IllegalArgumentException("Incompatible units");
                axes[a]=unit;
            }
        }
    }
    private Map<UUID,Chart> charts=new LinkedHashMap<>();
    private List<Summary> chartSummaries;
    public Chart chart(UUID id){return charts.get(id);}
    public List<Summary> charts(){
        if(chartSummaries==null)chartSummaries=charts.values().stream().map(b->new Summary(b.id,b.name,b.revision)).toList();
        return chartSummaries;
    }
    public boolean save(Chart c){return save(c,DEFAULT)==SaveResult.SAVED;}
    public SaveResult save(Chart c,ControlRoomLimits limits){
        var old=charts.get(c.id);
        if(old==null ? c.revision!=0 : old.revision!=c.revision)return SaveResult.CONFLICT;
        if(old==null && charts.size()>=limits.charts() || expands(c.series.size(),old==null?0:old.series.size(),limits.series()))return SaveResult.LIMIT;
        charts.put(c.id,new Chart(c.id,c.revision+1,c.name,c.style,c.series,c.ticks,c.left,c.right));
        chartSummaries=null;return SaveResult.SAVED;
    }
    public boolean deleteChart(UUID id,long revision){var c=charts.get(id);if(c==null || c.revision!=revision)return false;charts.remove(id);chartSummaries=null;return true;}
    void replaceWith(ControlRoomLibrary prepared){
        boards=prepared.boards;charts=prepared.charts;
        boardSummaries=null;chartSummaries=null;
    }
    void collectBindings(Set<UUID> ids){
        for(var board:boards.values())for(var widget:board.widgets()){
            if(widget.source()!=null)ids.add(widget.source().device());
            if(widget.control() && widget.output()!=null)ids.add(widget.output());
        }
        for(var chart:charts.values())for(var series:chart.series())ids.add(series.key().device());
    }

    /** Parse both libraries into a detached instance before replacing a computer's configuration. */
    static ControlRoomLibrary fromBackup(String boardsText,String chartsText,ControlRoomLibrary current,
                                         java.util.function.UnaryOperator<UUID> binding){
        if(boardsText.length()>LIBRARY_BYTES || chartsText.length()>LIBRARY_BYTES)throw new IllegalArgumentException("Library too large");
        var savedBoards=Objects.requireNonNull(JSON.fromJson(boardsText,Board[].class));
        var savedCharts=Objects.requireNonNull(JSON.fromJson(chartsText,Chart[].class));
        if(savedBoards.length>LIBRARY_MAX || savedCharts.length>LIBRARY_MAX)throw new IllegalArgumentException("Too many dashboards or charts");
        var result=new ControlRoomLibrary();
        for(var board:savedBoards){
            if(board.revision()<1 || JSON.toJson(board).getBytes(UTF_8).length>BOARD_BYTES)
                throw new IllegalArgumentException("Invalid dashboard");
            var old=current.get(board.id());
            var widgets=board.widgets().stream().map(widget->widget.bind(remap(widget.source(),binding),
                    widget.kind()==Kind.CHART?widget.output():binding.apply(widget.output()))).toList();
            var loaded=new Board(board.id(),old==null?1:old.revision()+1,board.name(),board.width(),board.height(),
                    board.background(),board.accent(),widgets,board.skin(),board.snapToGrid());
            if(result.boards.putIfAbsent(loaded.id(),loaded)!=null)throw new IllegalArgumentException("Repeated dashboard");
        }
        for(var chart:savedCharts){
            if(chart.revision()<1)throw new IllegalArgumentException("Invalid chart");
            var old=current.chart(chart.id());
            var series=chart.series().stream().map(s->new Series(remap(s.key(),binding),s.right(),s.color(),s.showMinMax())).toList();
            var loaded=new Chart(chart.id(),old==null?1:old.revision()+1,chart.name(),chart.style(),series,chart.ticks(),chart.left(),chart.right());
            if(result.charts.putIfAbsent(loaded.id(),loaded)!=null)throw new IllegalArgumentException("Repeated chart");
        }
        return result;
    }
    private static Channel remap(Channel key,java.util.function.UnaryOperator<UUID> binding){
        return key==null?null:new Channel(binding.apply(key.device()),key.input(),key.resource());
    }
    public String encodeCharts(){return JSON.toJson(charts.values());}
    public void restoreCharts(String data){
        charts.clear();chartSummaries=null;if(data.isEmpty() || data.length()>LIBRARY_BYTES)return;
        try{
            var all=JSON.fromJson(data,Chart[].class);
            if(all.length>LIBRARY_MAX)return;
            for(var chart:all)if(chart.revision<1 || charts.putIfAbsent(chart.id,chart)!=null)throw new IllegalArgumentException();
        }
        catch(RuntimeException invalid){charts.clear();}
    }
    /** Query the same completed time window on the terminal and on dashboard displays. */
    public static long chartWindowEnd(long gameTime){
        return Math.max(1,gameTime/80*80);
    }
    public static int chartBuckets(Chart chart){
        // Grouped columns need room across the chart for each series.
        int budget=chart.style()==PlotStyle.BAR?192:768;
        return Math.clamp(budget/Math.max(1,chart.series().size()),1,64);
    }

    public record ChartFrame(Chart chart,long from,long to,List<List<net.sprocketgames.mainframe.core.RecordingPool.Bucket>> series,String state){
        public ChartFrame(Chart chart,long from,long to,List<List<net.sprocketgames.mainframe.core.RecordingPool.Bucket>> series){this(chart,from,to,series,null);}
    }
    public static final int PICTURE_CHARS=180_000;
    public record Picture(Board board,List<net.sprocketgames.mainframe.core.StarterRule.Reading> values,net.sprocketgames.mainframe.hardware.display.DisplayProfile profile,Map<UUID,ChartFrame> charts){}
    public static String picture(Board board,List<net.sprocketgames.mainframe.core.StarterRule.Reading> values,net.sprocketgames.mainframe.hardware.display.DisplayProfile profile,Map<UUID,ChartFrame> charts){
        var base=JSON.toJson(new Picture(board,values,profile,Map.of()));
        if(charts.isEmpty())return base;
        int remaining=PICTURE_CHARS-base.length();
        var included=new LinkedHashMap<UUID,ChartFrame>();
        for(var widget:board.widgets){
            if(widget.kind!=Kind.CHART || widget.output==null || included.containsKey(widget.output))continue;
            var frame=charts.get(widget.output);
            if(frame==null)continue;
            int size=JSON.toJson(frame).length()+41;
            if(size>remaining)continue;
            included.put(widget.output,frame);remaining-=size;
        }
        return JSON.toJson(new Picture(board,values,profile,included));
    }
    public static Picture picture(String data){return JSON.fromJson(data,Picture.class);}
    public record Summary(UUID id,String name,long revision){}
    private Map<UUID,Board> boards=new LinkedHashMap<>();
    private List<Summary> boardSummaries;
    private static final Gson JSON=new Gson();
    public List<Summary> list(){
        if(boardSummaries==null)boardSummaries=boards.values().stream().map(b->new Summary(b.id,b.name,b.revision)).toList();
        return boardSummaries;
    }
    public Board get(UUID id){return boards.get(id);}
    public boolean save(Board board){return save(board,DEFAULT)==SaveResult.SAVED;}
    public SaveResult save(Board board,ControlRoomLimits limits){
        var old=boards.get(board.id);
        if(old==null ? board.revision!=0 : old.revision!=board.revision)return SaveResult.CONFLICT;
        if(old==null && boards.size()>=limits.dashboards() || expands(board.widgets.size(),old==null?0:old.widgets.size(),limits.widgets())
                || expands(board.width,old==null?0:old.width,limits.canvasWidth()) || expands(board.height,old==null?0:old.height,limits.canvasHeight()))return SaveResult.LIMIT;
        var saved=new Board(board.id,board.revision+1,board.name,board.width,board.height,board.background,board.accent,board.widgets,board.skin,board.snapToGrid);
        if(JSON.toJson(saved).getBytes(UTF_8).length>BOARD_BYTES)return SaveResult.SIZE;
        boards.put(board.id,saved);boardSummaries=null;
        return SaveResult.SAVED;
    }
    public boolean remove(UUID id,long revision){
        var board=boards.get(id);
        if(board==null || board.revision!=revision)return false;
        boards.remove(id);boardSummaries=null;return true;
    }
    public String encode(){return JSON.toJson(boards.values());}
    public void restore(String text){
        boards.clear();boardSummaries=null;
        if(text.isEmpty() || text.length()>LIBRARY_BYTES)return;
        try{
            var data=JSON.fromJson(text,Board[].class);
            if(data.length>LIBRARY_MAX)return;
            for(var board:data)if(board.revision<1 || boards.putIfAbsent(board.id,board)!=null)throw new IllegalArgumentException();
        }catch(RuntimeException damaged){boards.clear();}
    }
}
