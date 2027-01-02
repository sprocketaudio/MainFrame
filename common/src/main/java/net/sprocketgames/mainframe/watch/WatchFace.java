package net.sprocketgames.mainframe.watch;


/** Wrist-local model in player skin pixels. All display strokes are on the glass plane. */
public final class WatchFace {
    public interface Mesh {
        void box(float x1,float y1,float z1,float x2,float y2,float z2,int argb);
        default void face(float x1,float y1,float x2,float y2,float z,int argb){
            box(x1,y1,z-.001f,x2,y2,z,argb);
        }
    }

    private static final int RUBBER=0xff20252b, STRAP=0xff30353b, EDGE=0xff151c20,
            FRAME=0xff3c4349, LIP=0xff5c686d, COPPER=0xffc58258, GLASS=0xff081b20,
            INK=0xffd8faf4, TEAL=0xff71e4cf, BLUE=0xff79c7dc, DIM=0xff85a7ac,
            AMBER=0xffffc16d, RED=0xffff7969, TRACK=0xff204048;
    private final Mesh mesh;
    private final float z;
    private WatchFace(Mesh mesh,float z){this.mesh=mesh;this.z=z;}

    public static void draw(Mesh mesh,int entityId,boolean firstPerson,boolean slim,boolean armour,boolean left){
        float depth=armour?3:2.25f,width=armour?3:slim?1.75f:2.25f;
        boolean powered=WatchClient.powered(entityId);
        var watch=new WatchFace(mesh,armour?3.7f:3);
        watch.casework(width,depth,powered,left);
        if(!powered)return;
        float progress=firstPerson?WatchClient.raise(entityId):0;
        var display=WatchClient.screen;
        long ms=System.nanoTime()/1_000_000;
        long bootAge=ms-WatchClient.boot;
        Ability flash=Wheel.flashing(entityId);
        if(flash!=null)watch.symbol(flash,30,20,4,Wheel.flashTint);
        else if(progress<.38f || display==null)watch.clock();
        else if(WatchClient.boot>0 && bootAge<1450)watch.start(bootAge);
        else watch.monitor(display,ms);
    }
    private void casework(float w,float d,boolean powered,boolean left){
        mesh.box(-w-.12f,-1.22f,-d-.16f,w+.12f,1.22f,-d,RUBBER);
        mesh.box(-w-.12f,-1.22f,d,w+.12f,1.22f,d+.16f,RUBBER);
        for(int side:new int[]{-1,1}){
            float x=side<0?-w-.16f:w;
            mesh.box(x,-1.22f,-d,x+.16f,1.22f,d,RUBBER);
            int count=Math.round(2*d/.9f);
            for(int i=0;i<count;i++){
                float low=-d+i*2*d/count;
                mesh.box(x-.04f,-1.13f,low+.04f,x+.20f,1.13f,low+2*d/count-.04f,STRAP);
            }
            float a=side<0?-w-.12f:w-.52f;
            mesh.box(a,-1.28f,d+.12f,a+.64f,1.28f,d+.25f,FRAME);
        }
        mesh.box(-.48f,-1.30f,-d-.23f,.48f,1.30f,-d-.15f,FRAME);
        mesh.box(-2.09f,-1.91f,d+.15f,2.09f,1.91f,z-.17f,EDGE);
        mesh.box(-2.16f,-1.78f,z-.39f,2.16f,1.78f,z-.06f,FRAME);
        mesh.box(-2,-1.97f,z-.38f,2,1.97f,z-.05f,FRAME);
        mesh.box(-1.95f,-1.68f,z-.07f,1.95f,1.68f,z-.01f,RUBBER);
        mesh.box(-1.81f,-1.49f,z-.02f,1.81f,1.49f,z,powered?GLASS:EDGE);
        for(int sign:new int[]{-1,1}){
            float rim=sign<0?-2.01f:1.83f;
            mesh.box(rim,-1.7f,z-.065f,rim+.18f,1.7f,z+.06f,FRAME);
            float y=sign<0?-1.77f:1.53f;
            mesh.box(-1.83f,y,z-.06f,1.83f,y+.24f,z+.06f,FRAME);
            mesh.box(rim,-1.04f,z+.058f,rim+.18f,-.64f,z+.073f,COPPER);
        }
        float x=left?2.16f:-2.36f;
        mesh.box(x,.27f,z-.36f,x+.20f,1.07f,z-.095f,LIP);
        mesh.box(x,-.88f,z-.36f,x+.20f,-.27f,z-.095f,COPPER);
        mesh.box(-1.65f,1.63f,z+.06f,-1.14f,1.71f,z+.075f,powered?TEAL:RUBBER);
        text(34,91,face("brand"),1,DIM);
    }

    // Compact 4 x 6 type with a one-pixel gutter. Runs share one quad.
    private static final String GLYPHS="0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ:-./%?+ ";
    private static final int[] BITS={
        0x699996,0x262227,0x69124f,0xe1611e,0x359f11,0xf8e11e,0x68e996,0xf11244,0x696996,0x699716,
        0x699f99,0xe9e99e,0x788887,0xe9999e,0xf8e88f,0xf8e888,0x788b97,0x99f999,0x722227,
        0x111196,0x9aca99,0x88888f,0x9ff999,0x9ddbb9,0x699996,0xe99e88,0x6999b7,0xe99ea9,
        0x78611e,0xf22222,0x999996,0x999966,0x999ff9,0x996699,0x996222,0xf1248f,
        0x020020,0x000f00,0x000002,0x112488,0x912489,0x691202,0x002720,0
    };
    private void pixel(int x,int y,int w,int h,int color){
        float depth=z+(y>=91?.076f:.008f);
        mesh.face((x-54)/30f,(44-y-h)/30f,(x+w-54)/30f,(44-y)/30f,depth,color);
    }
    private void text(int x,int y,String value,int scale,int color){
        for(int i=0;i<value.length();i++,x+=scale*5){
            int index=GLYPHS.indexOf(Character.toUpperCase(value.charAt(i)));
            int glyph=BITS[index<0?GLYPHS.indexOf('?'):index];
            for(int row=0;row<6;row++){
                int bits=(glyph>>(20-4*row))&15;
                for(int col=0;col<4;){
                    if((bits&(8>>col))==0){col++;continue;}
                    int start=col++;
                    while(col<4 && (bits&(8>>col))!=0)col++;
                    pixel(x+start*scale,y+row*scale,(col-start)*scale,scale,color);
                }
            }
        }
    }
    private void centre(int y,String value,int scale,int color){
        text(54-(value.length()*5-1)*scale/2,y,value,scale,color);
    }
    private void right(int y,String value,int color){text(104-value.length()*5,y,value,1,color);}
    private void symbol(Ability a,int x,int y,int scale,int colour){
        var rows=Augments.icon(a);
        for(int j=0;j<12;j++)for(int i=0;i<12;i++)
            if(rows[j].charAt(i)=='X')pixel(x+i*scale,y+j*scale,scale,scale,colour);
    }
    private void abilities(WatchReading data){
        for(int i=0;i<3;i++){
            var a=Abilities.slot(i);
            int top=21+19*i;
            if(a==null){text(5,top+4,face("slot",i+1),1,DIM);continue;}
            symbol(a,5,top+1,1,Augments.tint(a));
            text(21,top,a==Ability.TEMPORAL_ACCELERATION?face("temporal_accel"):net.minecraft.client.resources.language.I18n.get("mainframe.watch.ability."+a.id()),1,INK);
            int seconds=(Abilities.remaining(i)+19)/20;
            int tint=AMBER;
            String label;
            if(Abilities.active(i)){
                tint=Augments.tint(a);
                int cost=data.diagnostics().amount(i);
                label=seconds>0?face("timer",seconds):cost==0?face("active"):face("draw",compact(cost));
            }else if(seconds>0){
                label=face("cooldown",seconds);
            }else if(!data.status().equals("connected")){
                label=connection(data.status());
                if(!data.status().equals("range"))tint=RED;
            }else{
                var check=data.diagnostics().check(i);
                int amount=data.diagnostics().amount(i);
                label=switch(check){
                    case READY -> face("ready");
                    case RATING -> face("rating",amount);
                    case BUSY -> face("busy",amount);
                    case ENERGY -> face("low_energy");
                    case POWER -> face("not_enough_power");
                    case DISABLED -> face("disabled");
                    case HEALTH -> face("full_health");
                    case TARGET -> face("no_target");
                    case LANDING -> face("no_safe_landing");
                    case COMBAT -> face("in_combat");
                    case RANGE -> face("out_of_range");
                    case DENIED -> face("access_denied");
                    case OFFLINE -> face("computer_offline");
                };
                tint=switch(check){
                    case READY -> TEAL;
                    case RATING,DISABLED,DENIED,OFFLINE -> RED;
                    default -> AMBER;
                };
            }
            text(21,top+8,label,1,tint);
        }
        right(79,face("page",2),DIM);
    }
    private static String face(String key,Object... args){
        return net.minecraft.client.resources.language.I18n.get("mainframe.watch.face."+key,args);
    }
    private String connection(String status){
        return switch(status){
            case "range" -> face("out_of_range");
            case "offline" -> face("computer_offline");
            case "hot" -> face("cpu_overheated");
            case "denied" -> face("access_denied");
            default -> face("unpaired");
        };
    }
    private void clock(){
        int minute=(int)((Math.floorMod(WatchInput.time(),24000L)*60/1000+360)%1440);
        int h=minute/60,m=minute%60;
        centre(32,(h<10?"0":"")+h+":"+(m<10?"0":"")+m,4,TEAL);
        int elapsed=Math.max(1,76*(minute%60)/60);
        pixel(16,65,elapsed,2,TEAL);
        pixel(16+elapsed,65,76-elapsed,2,TRACK);
    }
    private void start(long elapsed){
        centre(24,net.minecraft.client.resources.language.I18n.get("item.mainframe.smart_watch"),2,INK);
        int head=(int)Math.min(95,Math.max(0,(elapsed-250)/10));
        for(int i=0;i<=head;i++){
            int val=Math.max(0,6-Math.abs(i-32)*2)-Math.max(0,12-Math.abs(i-42)*3)+Math.max(0,10-Math.abs(i-49)*2);
            pixel(6+i,58+val,1,3,i>head-10?INK:TEAL);
        }
    }
    private void monitor(WatchService.Display display,long ms){
        var data=display.data();
        boolean connected=data.status().equals("connected");
        int charge=Math.clamp(100L*display.charge()/Watches.CAPACITY,0,100);
        int color=charge<10?RED:charge<20?AMBER:TEAL;
        for(int i=0;i<3;i++)pixel(5+3*i,10-i*2,2,3+i*2,!connected?AMBER:i<data.signal()?TEAL:TRACK);
        text(16,6,connected?face("online"):face("brand"),1,connected?TEAL:DIM);
        text(65,6,charge+"%",1,color);
        pixel(87,5,14,1,DIM);pixel(87,12,14,1,DIM);
        pixel(87,6,1,6,DIM);pixel(100,6,1,6,DIM);pixel(101,7,2,4,DIM);
        if(charge>0)pixel(89,7,Math.max(1,charge/10),4,color);
        pixel(5,16,98,1,TRACK);
        if(WatchClient.page==1){abilities(data);return;}
        if(!connected){
            String message=connection(data.status());
            for(int i=0;i<3;i++){
                int top=43-6*i;
                for(int x=43+8*i;x<49+8*i;x++){
                    int line=90-x;
                    if(line>top)pixel(x,top,1,line-top,TRACK);
                    if(line+3<49)pixel(x,line+3,1,46-line,TRACK);
                }
            }
            for(int i=0;i<23;i++)pixel(42+i,48-i,1,3,AMBER);
            centre(58,message,1,data.status().equals("range")?AMBER:RED);
            text(5,79,display.charge()+" FE",1,DIM);
            right(79,face("page",1),DIM);
            return;
        }
        String name=data.name();
        if(name.length()>19){
            String scroll=name+"   "+name;
            int start=(int)((ms/325)%(name.length()+3));
            name=scroll.substring(start,start+19);
        }
        text(5,21,name,1,INK);
        int cpu=data.free()==0?RED:data.throttled() || data.free()*5<data.rating()?AMBER:TEAL;
        int power=data.deliverable()==0?RED:data.stored()<data.capacity()/10?AMBER:BLUE;
        for(int i=0;i<3;i++){
            switch(data.diagnostics().check(i)){
                case POWER,ENERGY -> {if(power!=RED)power=AMBER;}
                case BUSY -> {if(cpu!=RED)cpu=AMBER;}
                default -> {}
            }
        }
        text(5,31,face("cpu"),1,INK);
        right(31,data.rating()+" MIPS",INK);
        text(5,40,face("cpu_free"),1,DIM);
        right(40,data.free()+" MIPS",cpu);
        bar(48,data.rating()-data.free(),data.rating(),cpu);
        text(5,55,face("stored"),1,INK);
        right(55,compact(data.stored())+" FE",power);
        bar(63,data.stored(),data.capacity(),power);
        text(5,70,face("spare"),1,DIM);
        right(70,compact(data.deliverable())+" FE/T",power);
        if(data.throttled())text(5,79,face("cpu_hot"),1,AMBER);
        right(79,face("page",1),DIM);
    }
    private void bar(int y,long value,long maximum,int colour){
        int size=maximum<=0?0:Math.clamp(Math.round(98d*value/maximum),0,98);
        if(size>0)pixel(5,y,size,4,colour);
        if(size<98)pixel(5+size,y,98-size,4,TRACK);
    }
    private String compact(long n){
        if(n<10000)return Long.toString(n);
        long scale=n>=1000000000?1000000000:n>=1000000?1000000:1000;
        return (n/scale)+"."+(n%scale*10/scale)+(scale==1000?"K":scale==1000000?"M":"G");
    }
}
