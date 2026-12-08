package net.sprocketgames.mainframe.hardware;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.sprocketgames.mainframe.client.DiagnosticIcon;
import net.sprocketgames.mainframe.client.ScreenFrame;
import net.sprocketgames.mainframe.client.LocateControl;
import net.sprocketgames.mainframe.terminal.DesktopTable;
import net.sprocketgames.mainframe.terminal.DesktopReference;
import static net.sprocketgames.mainframe.hardware.CpuInspectionPacket.*;
import static net.sprocketgames.mainframe.hardware.CpuInspection.tr;

abstract class CpuPostScreen extends Screen {
    private record Line(int x,int y,FormattedCharSequence text,int color, int divider) {}
    interface Surface extends ScreenFrame.Surface, DesktopTable.Surface {
        @Override default void text(String text,int x,int y,int color) { ScreenFrame.Surface.super.text(text,x,y,color); }
    }
    private final Set<String> expanded = new HashSet<>();
    private final Map<String,Button> toggles = new LinkedHashMap<>();
    private DesktopTable<String> table;
    private record ShowAt(BlockPos target,int right,int y) {}
    private final List<ShowAt> detailTargets=new ArrayList<>();
    private final Map<String,BlockPos> tableTargets=new HashMap<>();
    private final List<Button> showButtons=new ArrayList<>();
    private final Map<Button,BlockPos> shown=new HashMap<>();
    private int tableY;
    private void showAt(BlockPos target,int right,int y){
        if(y<0 || y+DesktopTable.ROW>visibleHeight())return;
        int slot=shown.size();
        int width=locateWidth();
        if(slot==showButtons.size()){
            showButtons.add(addWidget(Button.builder(LocateControl.label(),b->{
                var position=shown.get(b);
                if(position==null)return;
                requestLocation(position);
                onClose();
            }).bounds(0,0,width,DesktopTable.ROW-1).build()));
        }
        var b=showButtons.get(slot);
        b.setX(left+right-width);b.setY(top+46+y);b.visible=true;
        shown.put(b,target);
        LocateControl.describe(b,target);
    }
    final BlockPos control;
    private List<Row> rows;
    private final List<Line> lines = new ArrayList<>();
    private final List<Button> buttons = new ArrayList<>();
    private boolean system, help;
    private int left,top,w,h,scroll,maxScroll;
    private HardwareDiagnosis.Severity diagnosticSeverity=HardwareDiagnosis.Severity.NORMAL;
    private Button cpuTab,systemTab,guideButton,helpButton,closeButton;
    CpuPostScreen(CpuInspectionPacket packet) {
        super(tr("title")); control=packet.control(); rows=packet.rows();
    }
    static void receive(CpuInspectionPacket packet) {
        var mc=Minecraft.getInstance();
        if (mc.level==null) return;
        if (packet.action()==Action.OPEN) mc.setScreen(new NativeCpuInspection(packet));
        else {
            var current=mc.screen instanceof CpuPostScreen?mc.screen:net.sprocketgames.mainframe.terminal.StationClient.contextHelpParent();
            if(!(current instanceof CpuPostScreen screen) || !screen.control.equals(packet.control()) || !packet.article().isEmpty())return;
            if (packet.action()==Action.CLOSE) mc.setScreen(null);
            else { screen.rows=packet.rows(); screen.layout(); }
        }
    }
    abstract void unsubscribe();
    abstract void requestLocation(BlockPos fault);
    abstract void requestGuide();
    private int locateWidth(){return Math.max(30,font.width(LocateControl.label())+10);}
    @Override public void removed() { if (Minecraft.getInstance().getConnection()!=null) unsubscribe(); super.removed(); }
    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        buttons.clear(); toggles.clear(); showButtons.clear();shown.clear();
        w=Math.min(446,width-8); h=Math.min(282,height-8);
        left=(width-w)/2; top=(height-h)/2;
        helpButton=button(w-43,3,16,Component.literal("?"),()->{help=!help; scroll=0; layout();});
        closeButton=button(w-22,3,16,Component.literal("×"),this::onClose);
        cpuTab=button(7,25,46,tr("cpu"),()->select(false));
        systemTab=button(57,25,Math.max(95,font.width(tr("system"))+12),tr("system"),()->select(true));
        var guideLabel=BoardGuide.tr("open");
        int guideWidth=font.width(guideLabel)+12;
        guideButton=button(w-7-guideWidth,25,guideWidth,guideLabel,this::requestGuide);
        for (var category : net.sprocketgames.mainframe.core.HardwareSurvey.Category.values()) {
            String key=category.name().toLowerCase(Locale.ROOT);
            Button toggle=addWidget(Button.builder(tr(key),b->{
                if(!expanded.remove(key)) expanded.add(key);
                layout();
            }).bounds(left+9,0,w-22,DesktopTable.ROW).build());
            toggles.put(key,toggle);
        }
        layout();
    }
    private void select(boolean value) { system=value; help=false; scroll=0; layout(); }
    private Button button(int x,int y,int width,Component name,Runnable click) {
        var button=addWidget(Button.builder(name,b->click.run()).bounds(left+x,top+y,width,16).build());
        buttons.add(button); return button;
    }
    private int visibleHeight() { return h-52; }
    private void fitHeight(int contentHeight) {
        h=Math.min(height-8,Math.max(106,52+contentHeight));
        int nextTop=(height-h)/2;
        for(var button:buttons) button.setY(button.getY()+nextTop-top);
        top=nextTop;
    }
    private void move(int amount) {
        scroll=Math.clamp(scroll+amount,0,maxScroll);
        for(var toggle:toggles.values()) toggle.visible=false;
        shown.clear();
        for(var b:showButtons)b.visible=false;
        for(var marker:detailTargets)showAt(marker.target,marker.right,marker.y-(table==null?scroll:0));
        if(table!=null) for(int i=0;i<table.visibleRows();i++) {
            var row=table.row(0,DesktopTable.HEADER+i*DesktopTable.ROW,scroll);
            if(row==null)continue;
            var target=tableTargets.get(row.target());
            if(target!=null)showAt(target,w-14,tableY+DesktopTable.HEADER+i*DesktopTable.ROW);
            if(row.arrow().isEmpty())continue;
            var button=toggles.get(row.target());
            button.setY(top+46+tableY+DesktopTable.HEADER+i*DesktopTable.ROW);
            button.visible=true;
        }
    }
    boolean pageKey(int key) {
        if(maxScroll==0)return false;
        int page=table==null ? visibleHeight() : table.visibleRows();
        switch(key) {
            case org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_DOWN -> move(page);
            case org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_UP -> move(-page);
            default -> { return false; }
        }
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) {
        if (dy==0 || maxScroll==0) return false;
        int step=table==null?25:1; move(dy>0 ? -step : step); return true;
    }
    private void layout() {
        Tone severity=Tone.VALUE;
        for(var row:rows)if(row.system()){
            if(row.tone()==Tone.ERROR){severity=Tone.ERROR;break;}
            if(row.tone()==Tone.WARNING)severity=Tone.WARNING;
        }
        diagnosticSeverity=switch(severity){
            case WARNING -> HardwareDiagnosis.Severity.WARNING;
            case ERROR -> HardwareDiagnosis.Severity.ERROR;
            default -> HardwareDiagnosis.Severity.NORMAL;
        };
        Component caption=tr("system");
        systemTab.setMessage(caption);
        systemTab.setWidth(Math.max(95,font.width(caption)+12+diagnosticInset()));
        int preferred=Math.min(446,width-8);
        setPanelWidth(preferred);
        layoutContent();
        if(maxScroll>0 && preferred<width-8) {
            setPanelWidth(width-8);
            layoutContent();
        }
    }
    private void setPanelWidth(int nextWidth) {
        if(w==nextWidth)return;
        w=nextWidth;
        left=(width-w)/2;
        cpuTab.setX(left+7);
        systemTab.setX(left+57);
        helpButton.setX(left+w-43);
        closeButton.setX(left+w-22);
        guideButton.setX(left+w-7-guideButton.getWidth());
        for(var toggle:toggles.values()) {
            toggle.setX(left+9);
            toggle.setWidth(w-22);
        }
    }
    private void layoutContent() {
        lines.clear(); table=null;detailTargets.clear();tableTargets.clear();
        boolean split=!system && !help && w>=372;
        int gutter=14, content=w-22, column=split ? (content-gutter)/2 : content;
        int x=9,y=0,end=0;
        var display=rows;
        if (help) {
            display=new ArrayList<>();
            var article=DesktopReference.cpuHardwareArticle();
            display.add(new Row(system,Tone.SECTION,"",Component.literal(article.title())));
            display.add(new Row(system,Tone.DETAIL,"",Component.literal(article.text())));
            for(var part:article.parts()) {
                display.add(new Row(system,Tone.SECTION,"",Component.translatable("mainframe.help."+part.heading())));
                display.add(new Row(system,Tone.DETAIL,"",Component.literal(part.body())));
            }
        }
        for (Row row : display) {
            if (row.system()!=system) continue;
            if(system && !help && row.label().equals("hardware")) {
                layoutTable(display.subList(display.indexOf(row)+1,display.size()),y+4);
                return;
            }
            var label=row.label().isEmpty()?Component.empty():tr(row.label());
            if (split && row.label().equals("rated")) { end=y; y=0; x+=column+gutter; }
            if (row.tone()==Tone.SECTION) {
                if (y>0) y+=help?8:5;
                var title=row.value().getString().isEmpty()?label:row.value();
                var heading=font.split(title,column);
                for(int i=0;i<heading.size();i++){
                    boolean last=i+1==heading.size();
                    lines.add(new Line(x,y,heading.get(i),ScreenFrame.ACCENT,last?column:0));
                    y+=last?15:11;
                }
            } else if (row.label().isEmpty()) {
                int from=y;
                int reserved=row.target()==null?0:locateWidth()+5;
                if(row.target()!=null)detailTargets.add(new ShowAt(row.target(),x+column,y));
                for(var line:font.split(row.value(),Math.max(24,column-reserved))) {
                    lines.add(new Line(x,y,line,ScreenFrame.MUTED,0)); y+=11;
                }
                y=Math.max(y,from+(reserved==0?0:DesktopTable.ROW))+3;
            } else {
                int color=color(row.tone());
                int valueWidth=font.width(row.value());
                int labelSpace=column-valueWidth-9;
                if (labelSpace>=32 && labelSpace<font.width(label)) {
                    lines.add(new Line(x+column-valueWidth,y,row.value().getVisualOrderText(),color,0));
                    for(var line:font.split(label,labelSpace)) {
                        lines.add(new Line(x,y,line,ScreenFrame.MUTED,0)); y+=11;
                    }
                    y+=2;
                } else if (labelSpace<font.width(label)) {
                    for(var line:font.split(label,column)) {
                        lines.add(new Line(x,y,line,ScreenFrame.MUTED,0)); y+=11;
                    }
                    for(var line:font.split(row.value(),column)) {
                        lines.add(new Line(x+column-font.width(line),y,line,color,0)); y+=12;
                    }
                } else {
                    lines.add(new Line(x,y,label.getVisualOrderText(),ScreenFrame.MUTED,0));
                    lines.add(new Line(x+column-valueWidth,y,row.value().getVisualOrderText(),color,0)); y+=13;
                }
            }
        }
        fitHeight(Math.max(end,y));
        maxScroll=Math.max(0,Math.max(end,y)-visibleHeight());
        move(0);
    }
    private static int color(Tone tone) {
        return switch(tone) {
            case READY -> ScreenFrame.ACCENT;
            case WARNING -> HardwareDiagnosis.Severity.WARNING.colour();
            case ERROR -> HardwareDiagnosis.Severity.ERROR.colour();
            case ABSENT,DETAIL -> ScreenFrame.MUTED;
            default -> ScreenFrame.TEXT;
        };
    }
    private void layoutTable(List<Row> checks,int start) {
        tableY=start;
        int width=w-22;
        int statusWidth=font.width(tr("status_column"))+10;
        for(var check:checks) if(!check.label().isEmpty())
            statusWidth=Math.max(statusWidth,font.width(check.value())+10);
        if(checks.stream().anyMatch(r->r.target()!=null))statusWidth=Math.max(statusWidth,locateWidth()+10);
        var cols=List.of(new DesktopTable.Column("hardware",tr("hardware_column").getString(),42,false),
                new DesktopTable.Column("status",tr("status_column").getString(),statusWidth,true));
        var entries=new ArrayList<DesktopTable.Row<String>>();
        var expandable=new HashSet<String>();
        for(int i=0;i<checks.size();i++) {
            Row row=checks.get(i);
            if(row.label().isEmpty())continue;
            boolean details=(row.tone()==Tone.WARNING || row.tone()==Tone.ERROR)
                    && i+1<checks.size() && checks.get(i+1).label().isEmpty();
            if(details)expandable.add(row.label());
            boolean open=details && expanded.contains(row.label());
            entries.add(new DesktopTable.Row<>(row.label(),List.of(tr(row.label()).getString(),row.value().getString()),
                    10,details?(open?"table_open":"table_closed"):"",color(row.tone()),""));
            if(open) for(int j=i+1;j<checks.size() && checks.get(j).label().isEmpty();j++) {
                int room=Math.max(24,Math.min(260,width-statusWidth-26));
                var detail=checks.get(j);
                String target=null;
                if(detail.target()!=null){target="show/"+j;tableTargets.put(target,detail.target());}
                for(var line:font.getSplitter().splitLines(detail.value(),room,net.minecraft.network.chat.Style.EMPTY)){
                    entries.add(new DesktopTable.Row<>(target,List.of(line.getString(),""),18,"",ScreenFrame.MUTED,""));
                    target=null;
                }
            }
        }
        expanded.retainAll(expandable);
        fitHeight(start+DesktopTable.HEADER+entries.size()*DesktopTable.ROW);
        table=new DesktopTable<>(font,width,visibleHeight()-start,cols,entries);
        maxScroll=table.verticalMax();
        move(0);
    }
    void draw(Surface s,int mx,int my) {
        s.rect(left,top,w,h,ScreenFrame.LINE);
        s.rect(left+1,top+1,w-2,h-2,ScreenFrame.PANEL);
        s.rect(left+1,top+1,w-2,20,ScreenFrame.TITLE);
        s.text(title.getVisualOrderText(),left+8,top+7,ScreenFrame.TEXT);
        s.rect(left+1,top+20,w-2,1,ScreenFrame.ACCENT);
        for(var b:buttons) if(b.visible){
            boolean diagnostic=b==systemTab;
            int leading=diagnostic?diagnosticInset():0;
            ScreenFrame.button(s,font,b,mx,my,null,
                    b==helpButton && help || !help && (b==cpuTab && !system || diagnostic && system),false,
                    diagnostic?diagnosticSeverity.colour():0,leading);
            if(diagnostic && leading>0){
                int x=b.getX()+Math.max(4,(b.getWidth()-font.width(b.getMessage())-leading)/2);
                DiagnosticIcon.paint(s,x,b.getY()+(b.getHeight()-DiagnosticIcon.HEIGHT)/2,diagnosticSeverity);
            }
        }
        for(var line:lines) {
            int y=line.y-(table==null?scroll:0);
            if (y<0 || y+font.lineHeight>visibleHeight()) continue;
            int px=left+line.x,py=top+46+y;
            s.text(line.text,px,py,line.color);
            if(line.divider>0) s.rect(px,py+10,line.divider,1,ScreenFrame.LINE);
        }
        if(table!=null) {
            int tx=left+9,ty=top+46+tableY;
            var hover=table.row(mx-tx,my-ty,scroll);
            table.paint(s,tx,ty,scroll,0,ScreenFrame.ACCENT,hover!=null && !hover.arrow().isEmpty()?hover.target():null,1);
        }
        for(var b:showButtons)if(b.visible)ScreenFrame.button(s,font,b,mx,my,null,false,false);
        if(maxScroll>0) {
            int v=visibleHeight();
            int thumb=Math.max(8,v*v/(v+(table==null?maxScroll:maxScroll*DesktopTable.ROW)));
            s.rect(left+w-5,top+46,2,v,ScreenFrame.FIELD);
            s.rect(left+w-5,top+46+(v-thumb)*scroll/maxScroll,2,thumb,ScreenFrame.MUTED);
        }
        BlockPos hovered=null;
        for(var entry:shown.entrySet())if(entry.getKey().isMouseOver(mx,my))hovered=entry.getValue();
        if(hovered!=null){
            String tip=LocateControl.coordinates(hovered);
            int tw=font.width(tip)+8,th=font.lineHeight+6;
            int tx=Math.max(0,Math.min(width-tw,mx+8)),ty=my+th+10<=height?my+10:Math.max(0,my-th-2);
            s.rect(tx,ty,tw,th,ScreenFrame.LINE);s.rect(tx+1,ty+1,tw-2,th-2,ScreenFrame.FIELD);
            s.text(tip,tx+4,ty+3,ScreenFrame.TEXT);
        }
    }
    private int diagnosticInset(){
        return diagnosticSeverity==HardwareDiagnosis.Severity.NORMAL?0:DiagnosticIcon.WIDTH+4;
    }
}

