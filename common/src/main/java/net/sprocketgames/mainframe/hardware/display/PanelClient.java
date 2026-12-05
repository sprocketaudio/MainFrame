package net.sprocketgames.mainframe.hardware.display;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.client.ScreenFrame;

final class PanelClient {
    private static long token;
    private PanelClient() {}
    static void enlarge(BlockPos pos){Minecraft.getInstance().setScreen(new PanelScreen(pos));}
    static long openReading(BlockPos pos){
        var level=Minecraft.getInstance().level;
        if(level==null || !(level.getBlockEntity(pos) instanceof PanelEntity panel))return Long.MAX_VALUE;
        request(panel,level.getGameTime());
        return panel.requestToken;
    }
    private static void request(PanelEntity panel,long now){
        panel.requestedAt=now;panel.requestToken=++token;
        PanelRenderer.watch(new DisplayPacket.Watch(panel.getBlockPos(),panel.requestToken));
    }
    static void click(PanelEntity panel){
        var picture=panel.dashboardPicture;
        PanelRenderer.touch(new DisplayPacket.Touch(panel.getBlockPos(),picture==null?new java.util.UUID(0,0):picture.board().id(),
                picture==null?-1:picture.board().revision(),picture==null?-1:picture.profile().revision(),false,0,0));
    }
    static DisplayPacket.Reading view(PanelEntity panel, boolean fullscreen) {
        var level=panel.getLevel();
        if (level == null) return null;
        long now=level.getGameTime();
        boolean grouped = panel.picture != null && !panel.picture.anchor().equals(panel.getBlockPos());
        long interval = fullscreen ? 10 : grouped ? 75 : 20;
        if (panel.requestedAt == Long.MIN_VALUE || now < panel.requestedAt || now-panel.requestedAt >= interval && Math.floorMod(now + panel.getBlockPos().hashCode(),5) == 0) {
            request(panel,now);
        }
        return panel.picture != null && now < panel.expires && (fullscreen || panel.getBlockPos().equals(panel.picture.anchor())) ? panel.picture : null;
    }
    static void receive(DisplayPacket.Reading reading) {
        var world=Minecraft.getInstance().level;
        if (world != null && world.hasChunkAt(reading.panel()) && world.getBlockEntity(reading.panel()) instanceof PanelEntity panel
                && panel.requestToken == reading.token()) {
            if(reading.width()<1 || reading.width()>8 || reading.height()<1 || reading.height()>8){
                panel.picture=null;panel.dashboardPicture=null;panel.expires=0;return;
            }
            panel.picture=reading;
            panel.dashboardPicture=reading.dashboard().isEmpty()?null:net.sprocketgames.mainframe.hardware.ControlRoomLibrary.picture(reading.dashboard());
            panel.expires=world.getGameTime()+35;
        }
    }
    static net.minecraft.world.phys.AABB bounds(PanelEntity panel) {
        var pos = panel.getBlockPos();
        var box = new net.minecraft.world.phys.AABB(pos);
        var view = panel.picture;
        if (view == null || !pos.equals(view.anchor())) return box;
        var face = panel.getBlockState().getValue(BlockStateProperties.FACING);
        var far = pos.relative(DisplayPanelBlock.horizontal(face),view.width()-1)
                .relative(DisplayPanelBlock.vertical(face),1-view.height());
        return box.minmax(new net.minecraft.world.phys.AABB(far));
    }
    static void transform(PoseStack pose, Direction face, DisplayPacket.Reading reading,net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Picture picture) {
        pose.translate(0.5,0.5,0.5);
        switch (face) {
            case NORTH -> pose.mulPose(Axis.YP.rotationDegrees(180));
            case EAST -> pose.mulPose(Axis.YP.rotationDegrees(90));
            case WEST -> pose.mulPose(Axis.YP.rotationDegrees(-90));
            case UP -> pose.mulPose(Axis.XP.rotationDegrees(-90));
            case DOWN -> pose.mulPose(Axis.XP.rotationDegrees(90));
            default -> {}
        }
        pose.translate(-0.405,0.445,-0.309);
        if(picture==null){float scale=scale(reading);pose.scale(scale,-scale,scale);return;}
        var map=map(reading,picture);
        pose.translate(map.x(),-map.y(),0);pose.scale((float)map.sx(),(float)-map.sy(),0.002f);
    }
    static DisplayProfile.Mapping map(DisplayPacket.Reading reading,net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Picture picture){
        return picture.profile().mapping(reading.width()-.19,reading.height()-.12,picture.board().width(),picture.board().height());
    }
    record Preview(int left,int top,int width,int height,DisplayProfile.Mapping map){
        boolean contains(double x,double y){return x>=left && x<left+width && y>=top && y<top+height;}
        double boardX(double x){return (x-left-map.x())/map.sx();}
        double boardY(double y){return (y-top-map.y())/map.sy();}
    }
    static Preview preview(DisplayPacket.Reading reading,net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Picture picture,int screenWidth,int screenHeight){
        int bodyTop=ScreenFrame.BODY_TOP,bodyHeight=screenHeight-bodyTop-6;
        int bodyWidth=screenWidth-12;
        if(bodyHeight<=0 || bodyWidth<=0)return null;
        double panelWidth=reading.width()-.19,panelHeight=reading.height()-.12;
        double scale=Math.min(bodyWidth/panelWidth,bodyHeight/panelHeight);
        int width=Math.max(1,(int)(panelWidth*scale)),height=Math.max(1,(int)(panelHeight*scale));
        var map=picture.profile().mapping(width,height,picture.board().width(),picture.board().height());
        return new Preview((screenWidth-width)/2,bodyTop+(bodyHeight-height)/2,width,height,map);
    }
    private static float scale(DisplayPacket.Reading reading) {
        var font = Minecraft.getInstance().font;
        int textWidth = legacyMeter(reading) ? Math.max(font.width(metric(reading)),font.width(value(reading)))
                : font.width(status(reading));
        textWidth = Math.max(56,textWidth);
        return Math.min((reading.width() - 0.20f)/textWidth, reading.height()/52f);
    }
    interface Text { void line(Component text, int x, int y, int color); }
    private static boolean unassigned(DisplayPacket.Reading reading) {
        return reading != null && reading.metric() == DisplaySystem.Metric.UNASSIGNED && reading.dashboard().isEmpty();
    }
    private static boolean legacyMeter(DisplayPacket.Reading reading) {
        return reading != null && reading.metric() != DisplaySystem.Metric.UNASSIGNED && reading.dashboard().isEmpty();
    }
    private static Component status(DisplayPacket.Reading reading) {
        return Component.translatable(unassigned(reading) ? "mainframe.panel.unassigned" : "mainframe.panel.unavailable");
    }
    static void paintScreenStatus(DisplayPacket.Reading reading,net.minecraft.client.gui.Font font,int width,int height,
                                  net.sprocketgames.mainframe.client.ScreenFrame.Surface surface){
        var lines=new java.util.ArrayList<Component>();
        drawScreenStatus(reading,(text,x,y,color)->lines.add(text));
        int columns=Math.min(235,width-28);
        var heading=font.split(lines.getFirst(),columns);
        var body=lines.size()>1?font.split(lines.get(1),columns):List.<net.minecraft.util.FormattedCharSequence>of();
        int cardHeight=24+(heading.size()+body.size())*12;
        int x=(width-columns-18)/2;
        int y=(height+net.sprocketgames.mainframe.client.ScreenFrame.BODY_TOP-cardHeight)/2;
        surface.rect(x,y,columns+18,cardHeight,0xff43595b);
        surface.rect(x+1,y+1,columns+16,cardHeight-2,0xff172428);
        int lineY=y+11;
        for(var text:heading){surface.text(text,x+9,lineY,net.sprocketgames.mainframe.client.ScreenFrame.ACCENT);lineY+=12;}
        for(var text:body){surface.text(text,x+9,lineY,net.sprocketgames.mainframe.client.ScreenFrame.TEXT);lineY+=12;}
    }
    static void drawScreenStatus(DisplayPacket.Reading reading, Text target) {
        if (legacyMeter(reading)) {
            target.line(metric(reading),8,8,0xff92d7d4);
            target.line(value(reading),8,21,reading.available() ? 0xfff1fff1 : 0xffe0d2a8);
            return;
        }
        target.line(status(reading),8,8,unassigned(reading) ? 0xffafc6c5 : 0xffe0d2a8);
        if (unassigned(reading)) target.line(Component.translatable("mainframe.panel.assign_hint"),8,21,0xffe0eceb);
    }
    static void draw(DisplayPacket.Reading reading, Text target) {
        if (!legacyMeter(reading)) {
            target.line(status(reading),0,3,unassigned(reading) ? 0xffafc6c5 : 0xffe0d2a8);
            return;
        }
        var label = metric(reading);
        var count = value(reading);
        target.line(label,0,3,0xff92d7d4);
        target.line(count,0,17,reading.available() ? 0xfff1fff1 : 0xffc6a283);
        if (reading.graph().size() > 1) {
            var samples = reading.graph();
            long first=samples.getFirst().tick(), span=Math.max(1,samples.getLast().tick()-first);
            long min=Long.MAX_VALUE,max=Long.MIN_VALUE;
            for (var sample : samples) if (sample.available()) { min=Math.min(min,sample.value()); max=Math.max(max,sample.value()); }
            for (var sample : samples) {
                int x=Math.clamp((sample.tick()-first)*50/span,0,50);
                int h=sample.available() ? (int)Math.clamp((sample.value()-(double)min)*14 / Math.max(1.0,max-(double)min),0,14) : 0;
                target.line(Component.literal(sample.available() ? "▪" : "·"),x,45-h,sample.available() ? 0xff58dcb7 : 0xff936949);
            }
        }
        if (reading.capacity() > 0) {
            int filled = Math.clamp((int)(10L*reading.value()/reading.capacity()),0,10);
            int span = (int)((reading.width()-0.20f)/scale(reading))-6;
            for (int i=0;i<10;i++) target.line(Component.literal("■"),span*i/9,35,i<filled ? 0xff57e2bd : 0xff365957);
        }
    }
    static Component metric(DisplayPacket.Reading p) {
        if (p.input() >= 0) return Component.translatable("gui.mainframe.input."+p.input());
        return Component.translatable("mainframe.panel." + p.metric().name().toLowerCase(java.util.Locale.ROOT));
    }
    static Component value(DisplayPacket.Reading p) {
        if (!p.available()) return Component.translatable("mainframe.panel.unavailable");
        if (p.metric() == DisplaySystem.Metric.RULE_CAPACITY && p.input() < 0)
            return Component.literal(net.sprocketgames.mainframe.core.ComputingResources.memory(p.value()));
        String key = switch (p.metric()) {
            case TEMPERATURE -> "degrees"; case POWER -> "fe"; case PROCESSING -> "work"; case RULE_CAPACITY -> "slots";
            case SENSOR, HISTORY -> "raw";
            case UNASSIGNED -> throw new IllegalArgumentException("An unassigned panel has no metric value");
        };
        if(p.input()>=0) return Component.literal(net.sprocketgames.mainframe.core.StarterRule.Input.values()[p.input()].format(p.value()));
        return Component.translatable("mainframe.panel.value."+key,p.value(),p.capacity());
    }
}
