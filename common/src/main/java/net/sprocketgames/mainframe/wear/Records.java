package net.sprocketgames.mainframe.wear;

import java.util.Locale;
import java.util.StringJoiner;
import net.minecraft.world.item.ItemStack;

import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.terminal.DesktopResource;
import static net.sprocketgames.mainframe.wear.VisorClient.*;

final class Records {
    static String variantName(String key){
        if(!key.startsWith("mutator."))return key;
        return Component.translatableWithFallback(key,VisorArt.readable(key.substring(key.lastIndexOf('.')+1))).getString();
    }
    static String species(String value){
        String key=value.replace(':','.').replace('/','.');
        return Component.translatableWithFallback(key,VisorArt.readable(value)).getString();
    }
    private static String description(FieldNotes.Note n){
        if(n.type().equals("threat"))return tr("database.encounters")+"   "+n.count();
        if(!n.type().equals("bio"))return n.description();
        if(n.description().equals("known"))return tr("catalogued");
        var result=new StringJoiner(", ");
        for(String event:n.description().split(", "))
            result.add(Component.translatableWithFallback("mainframe.visor.event."+event,VisorArt.readable(event)).getString());
        return result.toString();
    }
    static void draw(Panel p,Paint g,int x,int y,int bottom,int mx,int my){
        if(p.profile!=null){
            detail(p,g,x,y,bottom,mx,my);
            return;
        }
        boolean bio=p.page.equals("biological_analysis");
        g.sprite("software_"+p.page,x+8,y+24,16,16);
        g.label(x+29,y+28,tr(bio?"profiles":"encounters"),MINT);
        p.button(g,x+248,y+24,56,tr("back"),false,()->p.page("apps"),mx,my);
        g.box(x+8,y+43,296,1,0xff536c70);
        p.field(g,p.search,x+8,y+48,296);
        String query=p.search.getValue().toLowerCase(Locale.ROOT).strip();
        var list=notes.stream().filter(n->bio?n.type().equals("bio"):n.type().equals("threat"))
                .filter(n->query.isEmpty() || ((bio?species(n.title()):n.title()+" "+n.dimension())+" "+description(n)).toLowerCase(Locale.ROOT).contains(query)).toList();
        int rows=Math.max(1,(bottom-y-68)/27);
        p.limit=Math.max(0,list.size()-rows);p.offset=Math.min(p.offset,p.limit);
        p.scrollbar(g,x+304,y+68,rows*27-1,rows,list.size(),mx,my);
        if(list.isEmpty())g.label(x+12,y+77,tr(!query.isEmpty()?"no_matches":bio?"no_records":"database.scan"),MUTED);
        for(int i=p.offset;i<Math.min(list.size(),p.offset+rows);i++){
            var n=list.get(i);
            int yy=y+68+(i-p.offset)*27;
            boolean known=n.description().equals("known");
            int edge=x+(p.limit>0?295:304);
            boolean hover=mx>=x+8 && mx<edge && my>=yy && my<yy+25;
            g.box(x+8,yy,edge-x-8,25,!bio && hover?0xff365658:(i&1)==0?0xff1b2c30:0xff243438);
            if(bio)VisorArt.icon(g,n.title().startsWith("entity/")?"paw":"leaf",x+13,yy+7,known?VisorArt.SAFE:MUTED);
            else{
                p.recordRow(x+8,yy,edge-x-8,n);
                portrait(g,n.dimension(),x+11,yy+4);
                g.label(edge-13,yy+9,">",MINT);
            }
            String name=bio?species(n.title()):n.title();
            String details=description(n);
            int w=edge-x-(bio?34:48);
            g.label(x+29,yy+3,VisorArt.fit(name,w),bio?(known?VisorArt.SAFE:MUTED):MINT);
            g.label(x+29,yy+14,VisorArt.fit(details,w),bio?WHITE:MUTED);
            if(hover && (!bio || p.font().width(name)>w || p.font().width(details)>w))
                p.hoverTip=name+"   "+(bio?details:n.dimension());
        }
    }

    private static void portrait(Paint g,String id,int x,int y){
        var icon=DesktopResource.lookup("item",id+"_spawn_egg");
        if(icon.stack().isEmpty())VisorArt.icon(g,"skull",x+3,y+3,VisorArt.DANGER);
        else g.item(icon.stack(),x,y);
    }

    private static String number(double n){
        return java.math.BigDecimal.valueOf(n).setScale(1,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
    private static String range(double min,double max){
        if(min<0)return tr("database.unknown");
        String a=number(min),b=number(max);
        return a.equals(b)?a:a+" - "+b;
    }

    private static void detail(Panel p,Paint g,int x,int y,int bottom,int mx,int my){
        var a=p.profile;
        portrait(g,a.id,x+9,y+23);
        g.label(x+30,y+28,VisorArt.fit(a.name,210),MINT);
        if(mx>=x+8 && mx<x+243 && my>=y+23 && my<y+41)p.hoverTip=a.name+"   "+a.id;
        p.button(g,x+248,y+24,56,tr("back"),false,()->{
            p.profile=null;p.search.setVisible(true);p.offset=p.listOffset;
        },mx,my);
        g.box(x+8,y+43,296,1,0xff536c70);
        String[] labels={"health","armour","attack","damage","encounters","kills"};
        String[] values={range(a.minHealth,a.maxHealth),range(a.minArmour,a.maxArmour),
                range(a.minAttack,a.maxAttack),a.damage>0?number(a.damage):tr("database.unknown"),
                Integer.toString(a.encounters),Integer.toString(a.kills)};
        int variantRows=a.variants.isEmpty()?0:1+a.variants.size();
        int total=3+variantRows+1+Math.max(1,(a.drops.size()+13)/14);
        int rows=Math.max(1,(bottom-y-48)/20);
        p.scrollbar(g,x+304,y+48,rows*20,rows,total,mx,my);
        int edge=x+(p.limit>0?295:304);
        int col=(edge-x-12)/2;
        ItemStack tip=null;
        for(int i=p.offset;i<Math.min(total,p.offset+rows);i++){
            int yy=y+48+(i-p.offset)*20;
            if(i<3){
                for(int j=0;j<2;j++){
                    int left=x+8+j*(col+4),index=i*2+j;
                    String title=tr("database."+labels[index]),value=values[index];
                    g.box(left,yy,col,18,(i&1)==0?0xff1b2c30:0xff243438);
                    boolean hover=mx>=left && mx<left+col && my>=yy && my<yy+18;
                    if(hover)p.hoverTip=title+"   "+value;
                    int available=col-12-p.font().width(title);
                    g.label(left+4,yy+5,title,MUTED);
                    float scale=Math.min(1f,(float)available/Math.max(1,p.font().width(value)));
                    g.scaledShadow(left+col-4-Math.round(p.font().width(value)*scale),yy+9-Math.round(4*scale),value,WHITE,scale);
                }
            }else if(i==3+variantRows)g.label(x+9,yy+6,tr("database.drops"),MINT);
            else if(i==3)g.label(x+9,yy+6,tr("database.variants"),MINT);
            else if(i<3+variantRows){
                var variant=a.variants.entrySet().stream().skip(i-4).findFirst().orElseThrow();
                VisorArt.icon(g,"diamond",x+11,yy+4,VisorArt.GOLD);
                g.label(x+28,yy+6,VisorArt.fit(variantName(variant.getValue()),edge-x-32),WHITE);
                if(mx>=x+8 && mx<edge && my>=yy && my<yy+20)p.hoverTip=variantName(variant.getValue())+"   "+variant.getKey();
            }else if(a.drops.isEmpty())g.label(x+9,yy+5,tr("database.none"),MUTED);
            else{
                int left=x+8;
                for(var id:a.drops.stream().skip((i-4-variantRows)*14L).limit(14).toList()){
                    boolean hover=mx>=left && mx<left+19 && my>=yy && my<yy+19;
                    g.box(left,yy,19,19,hover?0xff365658:EDGE);
                    var stack=DesktopResource.lookup("item",id).stack();
                    if(stack.isEmpty()){
                        g.label(left+7,yy+5,"?",MUTED);
                        if(hover)p.hoverTip=id;
                    }else{
                        g.item(stack,left+2,yy+2);
                        if(hover)tip=stack;
                    }
                    left+=20;
                }
            }
        }
        if(tip!=null)g.itemTip(tip,mx,my);
    }
}
