package net.sprocketgames.mainframe.hardware;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.sprocketgames.mainframe.client.ScreenFrame;
import net.sprocketgames.mainframe.client.LocateControl;
import net.sprocketgames.mainframe.terminal.DesktopTable;
import net.sprocketgames.mainframe.terminal.DesktopChrome;
import net.sprocketgames.mainframe.terminal.StationClient;
import net.minecraft.world.item.ItemStack;
import static net.sprocketgames.mainframe.hardware.CpuInspectionPacket.*;
import static net.sprocketgames.mainframe.hardware.CpuInspection.tr;

abstract class CpuInspectionScreen extends Screen {
    private record Meter(int y,double fraction) {}
    private final List<Meter> meters=new ArrayList<>();
    private record Line(int x,int y,FormattedCharSequence text,int color, int divider) {}
    interface Surface extends ScreenFrame.Surface, DesktopTable.Surface, DesktopChrome.Surface {
        void item(ItemStack stack,int x,int y);
        @Override default void text(String text,int x,int y,int color) { ScreenFrame.Surface.super.text(text,x,y,color); }
    }
    private record ShowAt(BlockPos target,int right,int y) {}
    private final List<ShowAt> detailTargets=new ArrayList<>();
    private final List<Button> showButtons=new ArrayList<>();
    private final Map<Button,BlockPos> shown=new HashMap<>();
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
        b.setX(left+right-width);b.setY(top+27+y);b.visible=true;
        shown.put(b,target);
        LocateControl.describe(b,target);
    }
    final BlockPos control;
    private final String article;
    private final ItemStack icon;
    private boolean openingHelp;

    private static net.minecraft.world.level.block.Block block(BlockPos pos){
        var level=Minecraft.getInstance().level;
        return level==null?net.minecraft.world.level.block.Blocks.AIR:level.getBlockState(pos).getBlock();
    }
    private record FuelIcon(int y,ItemStack stack){}
    private final List<FuelIcon> fuels=new ArrayList<>();
    private List<Row> rows;
    private final List<Line> lines = new ArrayList<>();
    private final List<Button> buttons = new ArrayList<>();
    private int left,top,w,h,scroll,maxScroll;
    private int availableStart,availableEnd;
    private Button helpButton, guideButton;
    CpuInspectionScreen(CpuInspectionPacket packet) {
        super(block(packet.control()) instanceof net.sprocketgames.mainframe.hardware.power.ReservoirBlock
                ?Component.translatable("mainframe.thermal.reservoir"):block(packet.control()).getName());
        control=packet.control();
        rows=packet.rows();
        article=packet.article();
        icon=block(control).asItem().getDefaultInstance();
    }
    static void receive(CpuInspectionPacket packet) {
        var mc=Minecraft.getInstance();
        if (mc.level==null) return;
        if(packet.article().isEmpty()){
            CpuPostScreen.receive(packet);
            return;
        }
        if (packet.action()==Action.OPEN) mc.setScreen(new NativeEquipmentInspection(packet));
        else {
            var current=mc.screen instanceof CpuInspectionScreen?mc.screen:StationClient.contextHelpParent();
            if(!(current instanceof CpuInspectionScreen screen) || !screen.control.equals(packet.control())
                    || !screen.article.equals(packet.article())) return;
            if (packet.action()==Action.CLOSE) mc.setScreen(null);
            else { screen.rows=packet.rows(); screen.layout(); }
        }
    }
    abstract void unsubscribe();
    abstract void requestGuide();
    abstract void requestLocation(BlockPos fault);
    private int locateWidth(){return Math.max(30,font.width(LocateControl.label())+10);}
    @Override public void removed() { if (!openingHelp && Minecraft.getInstance().getConnection()!=null) unsubscribe(); super.removed(); }
    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        buttons.clear(); showButtons.clear(); shown.clear();
        w=Math.min(article.isEmpty()?340:280,width-8);
        h=Math.min(240,height-8);
        left=(width-w)/2; top=(height-h)/2;
        helpButton=button(DesktopChrome.HELP_FROM_RIGHT,Component.translatable("mainframe.station.help"),()->{
            openingHelp=true;
            try {
                StationClient.openContextHelp(this,article.isEmpty()?"hardware.cpu":article);
            } finally {
                openingHelp=false;
            }
        });
        button(DesktopChrome.CLOSE_FROM_RIGHT,Component.translatable("gui.mainframe.peripheral.close"),this::onClose);
        guideButton=null;
        if(article.isEmpty()){
            var label=BoardGuide.tr("open");
            int guideWidth=Math.min(w-16,font.width(label)+12);
            guideButton=addWidget(Button.builder(label,b->requestGuide()).bounds(left+w-guideWidth-9,0,guideWidth,16).build());
        }
        layout();
    }
    private Button button(int fromRight,Component name,Runnable click) {
        var button=addWidget(Button.builder(name,b->click.run())
                .bounds(left+w-fromRight,top+DesktopChrome.TITLE_CONTROL_Y,
                        DesktopChrome.TITLE_CONTROL_WIDTH,DesktopChrome.TITLE_CONTROL_HEIGHT).build());
        buttons.add(button); return button;
    }
    private int footerHeight(){return guideButton==null?0:23;}
    private int visibleHeight() { return h-33-footerHeight(); }
    private void fitHeight(int contentHeight) {
        h=Math.min(height-8,Math.max(72,33+contentHeight+footerHeight()));
        int nextTop=(height-h)/2;
        for(var button:buttons) button.setY(button.getY()+nextTop-top);
        top=nextTop;
        if(guideButton!=null)guideButton.setY(top+h-21);
    }
    private void move(int amount) {
        scroll=Math.clamp(scroll+amount,0,maxScroll);
        shown.clear();
        for(var b:showButtons)b.visible=false;
        for(var marker:detailTargets)showAt(marker.target(),marker.right(),marker.y()-scroll);
    }
    boolean pageKey(int key) {
        if(maxScroll==0)return false;
        int page=visibleHeight();
        switch(key) {
            case org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_DOWN -> move(page);
            case org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_UP -> move(-page);
            default -> { return false; }
        }
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) {
        if (dy==0 || maxScroll==0) return false;
        move(dy>0 ? -25 : 25); return true;
    }
    private int pair(Row row,int x,int y,int width){
        boolean fuel=row.tone()==Tone.FUEL;
        if(fuel){
            var icon=net.sprocketgames.mainframe.manufacturing.ProductionCatalogue.stack(row.label(),1);
            if(!icon.isEmpty())fuels.add(new FuelIcon(y,icon));
            x+=21;
            width-=21;
            y+=4;
        }
        boolean flow=row.tone()==Tone.FLOW;
        int column=width;
        if(flow){
            var arrow=Component.literal("→").getVisualOrderText();
            int offset=(width-font.width(arrow))/2;
            lines.add(new Line(x+offset,y,arrow,ScreenFrame.MUTED,0));
            column=Math.max(1,offset-4);
        }
        var first=font.split(row.value(),column);
        var second=font.split(row.right(),column);
        int end=y;
        for(var line:first){
            lines.add(new Line(x,end,line,ScreenFrame.TEXT,0));
            end+=11;
        }
        // Keep each measurement together on a separate line when the pair cannot fit.
        if(!flow && font.width(row.value())+8+font.width(row.right())>width)y=end;
        for(var line:second){
            lines.add(new Line(x+width-font.width(line),y,line,ScreenFrame.TEXT,0));
            y+=11;
        }
        return Math.max(end,y)+(fuel?4:2);
    }
    private void layout() {
        lines.clear(); meters.clear(); fuels.clear(); detailTargets.clear();
        availableStart=availableEnd=0;
        int content=w-22;
        int x=9,y=0;
        var display=new ArrayList<Row>();
        if(article.isEmpty()){
            rows.stream().filter(row->row.system() && row.label().equals("boot")).findFirst().ifPresent(display::add);
            rows.stream().filter(row->!row.system()).forEach(display::add);
            rows.stream().filter(row->row.system() && !row.label().equals("boot")).forEach(display::add);
        }else display.addAll(rows);
        int column=content;
        for (Row row : display) {
            int rowStart=y;
            var label=row.label().isEmpty()?Component.empty():row.label().startsWith("mainframe.")
                    ?Component.translatable(row.label()):tr(row.label());
            if(row.tone().paired()){
                y=pair(row,x,y,column);
            }else if(row.tone()==Tone.METER){
                double fraction=Double.parseDouble(row.value().getString());
                if(row.label().isEmpty()){
                    meters.add(new Meter(y,fraction));
                    y+=10;
                }else{
                    var meterLabel=Component.translatable(row.label());
                    String percent=String.format(java.util.Locale.ROOT,"%.0f%%",fraction*100);
                    lines.add(new Line(x,y,meterLabel.getVisualOrderText(),ScreenFrame.MUTED,0));
                    lines.add(new Line(x+column-font.width(percent),y,Component.literal(percent).getVisualOrderText(),ScreenFrame.TEXT,0));
                    meters.add(new Meter(y+12,fraction));
                    y+=22;
                }
            } else if (row.tone()==Tone.SECTION) {
                if (y>0) y+=5;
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
                    lines.add(new Line(x,y,line,color(row.tone()),0)); y+=11;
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
            if(row.label().equals("mainframe.thermal.available")){
                availableStart=rowStart;
                availableEnd=y;
            }
        }
        fitHeight(y);
        maxScroll=Math.max(0,y-visibleHeight());
        move(0);
    }
    private static int color(Tone tone) {
        return switch(tone) {
            case READY -> 0xff55ff55;
            case WARNING -> HardwareDiagnosis.Severity.WARNING.colour();
            case ERROR -> HardwareDiagnosis.Severity.ERROR.colour();
            case ABSENT,DETAIL -> ScreenFrame.MUTED;
            default -> ScreenFrame.TEXT;
        };
    }
    void draw(Surface s,int mx,int my) {
        DesktopChrome.window(s,left,top,w,h,ScreenFrame.PANEL,ScreenFrame.TITLE,ScreenFrame.ACCENT);
        s.item(icon,left+4,top+3);
        s.text(font.plainSubstrByWidth(title.getString(),Math.max(0,w-70)),left+24,top+7,ScreenFrame.TEXT);
        for(var b:buttons) {
            boolean hot=b.isMouseOver(mx,my) || b.isFocused();
            boolean pressed=b.isMouseOver(mx,my) && Minecraft.getInstance().mouseHandler.isLeftPressed();
            DesktopChrome.iconButton(s,b==helpButton?"help_button":"close",b.getX(),b.getY(),
                    b.getWidth(),b.getHeight(),hot,pressed,0xff34474a,ScreenFrame.TITLE);
        }
        for(var line:lines) {
            int y=line.y-scroll;
            if (y<0 || y+font.lineHeight>visibleHeight()) continue;
            int px=left+line.x,py=top+27+y;
            s.text(line.text,px,py,line.color);
            if(line.divider>0) s.rect(px,py+10,line.divider,1,ScreenFrame.LINE);
        }
        for(var fuel:fuels){
            int y=fuel.y-scroll;
            if(y>=0 && y+16<=visibleHeight())s.item(fuel.stack,left+9,top+27+y);
        }
        for(var meter:meters){
            int y=meter.y-scroll;
            if(y>=0 && y+5<=visibleHeight())
                DesktopChrome.progress(s,left+9,top+27+y,w-22,5,meter.fraction,ScreenFrame.ACCENT);
        }
        for(var b:showButtons)if(b.visible)ScreenFrame.button(s,font,b,mx,my,null,false,false);
        if(maxScroll>0) {
            int v=visibleHeight();
            int thumb=Math.max(8,v*v/(v+maxScroll));
            s.rect(left+w-5,top+27,2,v,ScreenFrame.FIELD);
            s.rect(left+w-5,top+27+(v-thumb)*scroll/maxScroll,2,thumb,ScreenFrame.MUTED);
        }
        if(guideButton!=null){
            s.rect(left+9,top+h-24,w-22,1,ScreenFrame.LINE);
            ScreenFrame.button(s,font,guideButton,mx,my,null,false,false);
        }
        BlockPos hovered=null;
        for(var entry:shown.entrySet())if(entry.getKey().isMouseOver(mx,my))hovered=entry.getValue();
        int contentY=my-top-27;
        boolean available=mx>=left+9 && mx<left+w-13 && contentY>=0 && contentY<visibleHeight()
                && contentY+scroll>=availableStart && contentY+scroll<availableEnd;
        if(hovered!=null || available){
            var tip=hovered!=null?Component.literal(LocateControl.coordinates(hovered))
                    :Component.translatable("mainframe.thermal.available_hint");
            var wrapped=font.split(tip,Math.min(width-8,hovered!=null?width:220));
            int tw=wrapped.stream().mapToInt(font::width).max().orElse(0)+8,th=font.lineHeight*wrapped.size()+6;
            int tx=Math.max(0,Math.min(width-tw,mx+8)),ty=my+th+10<=height?my+10:Math.max(0,my-th-2);
            s.rect(tx,ty,tw,th,ScreenFrame.LINE);s.rect(tx+1,ty+1,tw-2,th-2,ScreenFrame.FIELD);
            for(var line:wrapped){
                s.text(line,tx+4,ty+3,ScreenFrame.TEXT);
                ty+=font.lineHeight;
            }
        }
    }
}
