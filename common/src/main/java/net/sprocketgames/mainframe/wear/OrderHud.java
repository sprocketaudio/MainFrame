package net.sprocketgames.mainframe.wear;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.manufacturing.MaterialRouteText;
import net.sprocketgames.mainframe.terminal.StationPlatform;

import static net.sprocketgames.mainframe.wear.VisorClient.*;

/** Compact Machine Diagnostics readout. Text and stack names change only on a fresh snapshot. */
final class OrderHud {
    private static final int AMBER=0xffffc570,RED=0xffff9082;
    private record Line(String text,int indent,int colour){}
    private static final List<Line> lines=new ArrayList<>();
    private static String product;
    private static OrderPins.Panel previous;

    private static String status(String value){
        return Component.translatable("mainframe.station.orders.status."+value).getString();
    }

    private static void describe(OrderPins.Panel panel){
        previous=panel;
        lines.clear();
        product=panel.product().isEmpty()?tr("order_offline"):panel.quantity()+" × "+MaterialRouteText.item(panel.product()).getString();
        if(panel.product().isEmpty())return;
        if(panel.status().equals("paused"))lines.add(new Line(status("paused"),0,AMBER));
        for(var stop:panel.stops()){
            if(stop.name().isEmpty()){
                lines.add(new Line(status("disconnected"),0,RED));
                continue;
            }
            lines.add(new Line(stop.name(),0,stop.located()?AMBER:MINT));
            boolean duplicate=panel.stops().stream().anyMatch(other->other!=stop && other.name().equals(stop.name()));
            if((stop.located() || duplicate) && !stop.status().equals("disconnected"))
                lines.add(new Line(BlockPos.of(stop.pos()).toShortString(),5,MUTED));
            switch(stop.status()){
                case "awaiting_materials","awaiting_components","awaiting_transfer" -> {}
                case "processing","complete","ready","available" -> lines.add(new Line(status(stop.status()),5,MUTED));
                case "paused","queued","reserved" -> lines.add(new Line(status(stop.status()),5,AMBER));
                default -> lines.add(new Line(status(stop.status()),5,RED));
            }
            for(var need:stop.needs()){
                String label=need.count()+" × "+MaterialRouteText.item(need.item()).getString();
                lines.add(new Line(label,5,WHITE));
                if(need.transfer()){
                    String source=need.from().isEmpty()?status("disconnected"):Component.translatable("mainframe.visor.order_from",need.from()).getString();
                    lines.add(new Line(source,10,MUTED));
                }
            }
            if(stop.more()>0)lines.add(new Line(more(stop.more()),5,MUTED));
        }
        if(panel.more()>0)lines.add(new Line(more(panel.more()),0,MUTED));
    }

    private static String more(int n){
        return Component.translatable("mainframe.visor.order_more",n).getString();
    }

    private static String fit(Font font,String label,int width){
        if(font.width(label)<=width)return label;
        return font.plainSubstrByWidth(label,Math.max(0,width-font.width("...")))+"...";
    }


    static void draw(HudLayout layout,Minecraft mc){
        var g=layout.g;
        int width=layout.width;
        if(order==null || !hud(OrderPins.APP) || !enabled("pinned_order") || mc.player.tickCount>=orderUntil){
            previous=null;
            lines.clear();
            product=null;
            return;
        }
        if(previous!=order)describe(order);
        int w=layout.materialWidth();
        boolean right=enabled("order_right");
        if(right)layout.startMaterials();
        int x=right?width-w-6:6;
        int rows=Math.clamp((layout.bottom-layout.yAfter(right,w)-21)/10,0,16);
        if(w<92)return;
        int visible=Math.min(lines.size(),rows);
        int h=21+visible*10;
        int y=layout.panel(right,w,h,MINT);
        if(y<0)return;
        VisorArt.icon(g,"order",x+4,y+3,MINT);
        String progress=order.product().isEmpty()?"":order.percent()+"%";
        int reserve=mc.font.width(progress);
        g.shadow(x+18,y+5,fit(mc.font,product,w-26-reserve),WHITE);
        g.shadow(x+w-4-reserve,y+5,progress,MINT);
        g.box(x+3,y+15,w-6,1,0xff45595c);
        if(order.percent()>0)g.box(x+3,y+15,(w-6)*Math.min(order.percent(),100)/100,1,MINT);
        for(int i=0;i<visible;i++){
            boolean overflow=i==visible-1 && lines.size()>visible;
            Line line=overflow?new Line(more(lines.size()-i),0,MUTED):lines.get(i);
            String text=fit(mc.font,line.text,w-8-line.indent);
            g.shadow(x+4+line.indent,y+19+i*10,text,line.colour);
        }
        if(enabled("order_machines")){
            String here=StationPlatform.clientDimension(mc.level);
            for(var stop:order.stops()){
                if(!here.equals(stop.dimension()) || stop.status().equals("disconnected"))continue;
                var pos=BlockPos.of(stop.pos());
                String label=stop.located()?fit(mc.font,stop.name(),96):"";
                var v=layout.view;
                var delta=pos.getCenter().subtract(v.eye());
                double z=delta.dot(v.front());
                if(z<.25)continue;
                int r=Math.clamp((int)(v.scale()*.5/z),5,42);
                int colour=stop.located()?AMBER:MINT;
                layout.brackets(v.x(delta,z),v.y(delta,z),r,r,colour);
                if(!label.isBlank())layout.marker(pos.getCenter(),"order",label,colour,false);
            }
        }
    }
}
