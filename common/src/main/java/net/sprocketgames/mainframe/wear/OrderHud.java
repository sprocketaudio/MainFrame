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

/** Pinned production order readout. Text and stack names change only on a fresh snapshot. */
final class OrderHud {
    private static final int AMBER=0xffffc570,RED=0xffff9082;
    private static final float SCALE=.75f;
    private static final int PITCH=8;
    private static final int STEP_GAP=3;
    private record Line(String text,int indent,int colour){}
    private static final List<List<Line>> blocks=new ArrayList<>();
    private static String product;
    private static String pinnedProduct;
    private static final List<Line> explanation=new ArrayList<>();
    private static OrderPins.Panel previous;
    private static int previousWidth;

    private static String status(String value){
        return Component.translatable("mainframe.station.orders.status."+value).getString();
    }

    private static void describe(OrderPins.Panel panel,Font font,int width){
        previous=panel;
        previousWidth=width;
        blocks.clear();
        explanation.clear();
        product=panel.product().isEmpty()?tr("order_offline"):panel.quantity()+" × "+MaterialRouteText.item(panel.product()).getString();
        var display=panel.display();
        pinnedProduct=product;
        if(display!=null && (display.restricted() || !display.machine().isEmpty())){
            pinnedProduct=display.quantity()+" × "+MaterialRouteText.item(display.pinned()).getString();
            int textWidth=(int)((width-8)/SCALE);
            String blocker=display.blockerIndex()>0
                    ?Component.translatableWithFallback("mainframe.visor.order_pinned_job","Job %s",display.blockerIndex()).getString()
                    :MaterialRouteText.item(panel.product()).getString();
            String reason=status("queued")+" - "+(display.restricted()?tr("order_private_blocker"):
                    Component.translatableWithFallback("mainframe.visor.order_waiting_for_job",
                            "Waiting for %s to release %s",blocker,display.machine()).getString());
            while(font.width(reason)>textWidth){
                String chunk=font.plainSubstrByWidth(reason,textWidth);
                int split=chunk.lastIndexOf(' ');
                if(split<=0)split=chunk.length();
                if(split==0)break;
                explanation.add(new Line(reason.substring(0,split),0,AMBER));
                reason=reason.substring(split).stripLeading();
            }
            explanation.add(new Line(reason,0,AMBER));
            if(!display.restricted()){
                String prefix=display.blockerIndex()>0?blocker+" · ":"";
                String suffix=" · "+panel.percent()+"%";
                explanation.add(new Line(prefix+fit(font,product,textWidth-font.width(prefix+suffix))+suffix,0,MINT));
            }
        }
        for(var job:panel.jobs()){
            var block=new ArrayList<Line>();
            String heading=job.number()+" · "+job.name();
            String output=MaterialRouteText.item(job.output()).getString();
            String title=heading+" → "+output;
            if(font.width(title)*SCALE<=width-8)block.add(new Line(title,0,MINT));
            else{
                block.add(new Line(heading,0,MINT));
                block.add(new Line("→ "+output,5,MINT));
            }
            switch(job.status()){
                case "ready","available","processing","queued" -> {}
                case "paused","reserved" -> block.add(new Line(status(job.status()),5,AMBER));
                default -> block.add(new Line(status(job.status()),5,RED));
            }
            for(var input:job.needs()){
                String quantity=" ×"+input.count();
                int nameWidth=(int)((width-13)/SCALE)-font.width(quantity);
                String ingredient=MaterialRouteText.item(input.item()).getString();
                block.add(new Line(fit(font,ingredient,nameWidth)+quantity,5,WHITE));
                if(input.sourceStep()>0){
                    String source=Component.translatable("mainframe.visor.order_from",input.sourceStep()).getString();
                    block.add(new Line(source,10,MUTED));
                }
            }
            blocks.add(block);
        }
    }

    static int visibleJobs(List<? extends List<?>> jobs,int total,int available){
        int used=0,shown=0;
        for(var job:jobs){
            int reserve=shown+1<total?PITCH:0;
            int height=job.size()*PITCH+(shown==0?0:STEP_GAP);
            if(used+height+reserve>available)break;
            used+=height;
            shown++;
        }
        return shown;
    }
    private static String fit(Font font,String label,int width){
        if(font.width(label)<=width)return label;
        return font.plainSubstrByWidth(label,Math.max(0,width-font.width("...")))+"...";
    }


    static void draw(HudLayout layout,Minecraft mc){
        var g=layout.g;
        int width=layout.width;
        boolean current=order!=null && chargedVisor() && mc.player.tickCount<orderUntil;
        if(!current || !enabled("pinned_order")){
            previous=null;
            blocks.clear();

            product=null;
            return;
        }

        int w=layout.materialWidth();
        boolean right=enabled("order_right");
        if(right)layout.startMaterials();
        int x=right?width-w-6:6;
        var display=order.display();
        boolean blocked=display!=null && (display.restricted() || !display.machine().isEmpty());
        if(w<92)return;
        if(previous!=order || previousWidth!=w)describe(order,mc.font,w);
        int extra=explanation.size()*PITCH;
        int available=Math.max(0,layout.bottom-layout.yAfter(right,w)-21-extra);
        int shown=visibleJobs(blocks,order.total(),available);
        int more=order.total()-shown;
        boolean showMore=more>0 && available>=PITCH;
        int visible=blocks.subList(0,shown).stream().mapToInt(List::size).sum()+(showMore?1:0);
        int h=21+extra+visible*PITCH+Math.max(0,shown-1)*STEP_GAP;
        int y=layout.panel(right,w,h,MINT);
        if(y<0)return;
        VisorArt.icon(g,"order",x+4,y+3,MINT);
        String progress=order.product().isEmpty()?"":order.percent()+"%";
        if(display!=null){
            String position=display.index()+"/"+display.count();
            if(blocked){
                progress=position;
            }else progress=position+"  "+progress;
        }
        int reserve=mc.font.width(progress);
        g.scaledShadow(x+18,y+5,fit(mc.font,pinnedProduct,(int)((w-26-reserve)/SCALE)),WHITE,SCALE);
        g.shadow(x+w-4-reserve,y+5,progress,MINT);
        g.box(x+3,y+15,w-6,1,0xff45595c);
        if(order.percent()>0)g.box(x+3,y+15,(w-6)*Math.min(order.percent(),100)/100,1,MINT);
        int lineY=y+19;
        for(var line:explanation){
            g.scaledShadow(x+4,lineY,line.text,line.colour,SCALE);
            lineY+=PITCH;
        }
        for(int i=0;i<shown;i++){
            if(i>0)lineY+=STEP_GAP;
            for(var line:blocks.get(i)){
                String text=fit(mc.font,line.text,(int)((w-8-line.indent)/SCALE));
                g.scaledShadow(x+4+line.indent,lineY,text,line.colour,SCALE);
                lineY+=PITCH;
            }
        }
        if(showMore){
            String label=Component.translatable("mainframe.visor.order_more"+(more==1?"_one":""),more).getString();
            g.scaledShadow(x+4,lineY,fit(mc.font,label,(int)((w-8)/SCALE)),MUTED,SCALE);
        }
        var stop=order.located();
        if(stop!=null && StationPlatform.clientDimension(mc.level).equals(order.dimension())){
            var pos=BlockPos.of(stop.pos());
            var v=layout.view;
            var delta=pos.getCenter().subtract(v.eye());
            double z=delta.dot(v.front());
            if(z<.25)return;
            layout.marker(pos.getCenter(),"order",fit(mc.font,stop.name(),96),AMBER,false);
        }
    }
}
