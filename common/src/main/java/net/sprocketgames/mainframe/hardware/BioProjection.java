package net.sprocketgames.mainframe.hardware;

/** Lightweight model shared by the world and the remote chamber viewer. */
public record BioProjection(int x,int offsetY,int z,int width,int depth,int height,int side,int instances,
                            String terrain,String target,float scale,float dx,float dy,float dz,long tick) {
    public interface Boxes {
        void box(float x,float y,float z,float w,float h,float d,int colour);
    }
    public void draw(Boxes out,double time,int budget){
        if(budget<1 || side<1 || width<side || depth<side || instances<=0)return;
        String species=target.substring(target.lastIndexOf(':')+1);
        int ground=switch(terrain){
            case "minecraft:water" -> 0x3475c3;
            case "minecraft:farmland","minecraft:podzol","minecraft:soul_sand","minecraft:soul_soil" -> 0x875b47;
            case "minecraft:netherrack" -> 0x904552;
            case "minecraft:end_stone" -> 0xd2cba1;
            case "minecraft:sculk" -> 0x265357;
            case "minecraft:stone" -> 0x797484;
            default -> 0x709953;
        };
        out.box(0,.01f,0,width,.055f,depth,ground);
        int columns=width/side;
        for(int n=0;n<instances;n+=Math.max(1,(instances+budget-1)/budget)){
            double phase=n*2.4+time*.047;
            float u=(n%columns+.5f)*side,v=(n/columns+.5f)*side;
            if(v>=depth)break;
            float a=(float)Math.sin(phase);
            boolean plant=target.startsWith("block/");
            boolean water=terrain.equals("minecraft:water");
            boolean flying=water || switch(target){
                case "entity/minecraft:bee","entity/minecraft:ghast","entity/minecraft:wither",
                        "entity/minecraft:ender_dragon","entity/minecraft:blaze","entity/minecraft:phantom" -> true;
                default -> false;
            };
            float size=Math.clamp(scale*(target.endsWith(":ender_dragon")?7:target.endsWith(":ghast")?3:1),
                    .1f,Math.min(side*.72f,(height-.14f)/1.8f));
            float room=Math.max(0,(side-size*1.25f)/2);
            float cx=u+Math.clamp(dx+(plant?0:room*a*.42f),-room,room);
            float cz=v+Math.clamp(dz,-room,room);
            float y=.07f+Math.clamp(dy+(flying?(height-size*1.8f)*(.5f+.32f*a):0),0f,Math.max(0,height-size*1.8f-.1f));
            if(plant){
                boolean tree=target.endsWith("_leaves");
                float growth=.6f+.35f*(float)Math.sin(phase*.2);
                float tall=tree?Math.min(height*.58f,2.7f):Math.min(height*.75f,growth);
                float crown=tree?Math.min(side*.88f,1.6f):.38f;
                float leaves=tree?Math.min(height*.35f,1.8f):.2f;
                cx=Math.clamp(cx,u-(side-crown)/2,u+(side-crown)/2);
                cz=Math.clamp(cz,v-(side-crown)/2,v+(side-crown)/2);
                y=Math.min(y,height-.02f-Math.max(tall,tall*.7f+leaves));
                float r=tree?.17f:.055f;
                out.box(cx-r,y,cz-r,2*r,tall,2*r,tree?0x835637:0x64b967);
                out.box(cx-crown/2,y+tall*.7f,cz-crown/2,crown,leaves,crown,tree?0x418355:growth>.75?0xe3c672:0x86d06c);
                continue;
            }
            if(water){
                out.box(cx-size*.42f,y,cz-size*.15f,size*.84f,size*.4f,size*.3f,0x7fdfdf);
                out.box(cx-size*.59f,y,cz-size*.05f,size*.2f,size*.5f,size*.1f,0xac88f6);
                continue;
            }
            float b=size;
            switch(species){
                case "ender_dragon","phantom","bee" -> {
                    boolean bee=species.equals("bee");
                    int skin=bee?0xf9b835:0x372b4e;
                    out.box(cx-.18f*b,y+.25f*b,cz-.47f*b,.36f*b,.32f*b,.83f*b,skin);
                    out.box(cx-.15f*b,y+.34f*b,cz+.32f*b,.3f*b,.23f*b,.30f*b,skin);
                    for(int i=-1;i<=1;i+=2){
                        out.box(cx+(i*.09f-.03f)*b,y+.44f*b,cz+.61f*b,.06f*b,.05f*b,.015f*b,bee?0x372b4e:0xe79cff);
                        for(int k=0;k<3;k++)
                            out.box(cx+(i*(.21f+.15f*k)-.075f)*b,y+(.52f+k*.065f*a)*b,cz-.22f*b,
                                    .15f*b,.05f*b,(.48f-.065f*k)*b,bee?0xdedffc:0x655289);
                    }
                    continue;
                }
                case "ghast","slime","magma_cube","shulker","blaze","wither" -> {
                    int skin=switch(species){
                        case "ghast" -> 0xe7dff3;
                        case "slime" -> 0x73c377;
                        case "magma_cube","blaze" -> 0xcb582f;
                        case "shulker" -> 0x985d9d;
                        default -> 0x383245;
                    };
                    boolean wither=species.equals("wither");
                    float w=wither?.38f:.85f;
                    out.box(cx-w*b/2,y+.48f*b,cz-w*b/2,w*b,w*b,w*b,skin);
                    for(int i=-1;i<=1;i+=2){
                        if(wither)out.box(cx+(i*.43f-.16f)*b,y+.43f*b,cz-.16f*b,.32f*b,.32f*b,.32f*b,skin);
                        out.box(cx+(i*.21f-.05f)*w*b,y+(.48f+.6f*w)*b,cz+w*b/2,.1f*b,.07f*b,.01f*b,wither?0xfdf1ed:0x472349);
                        if(flying)for(int k=-1;k<=1;k++){
                            float h=(.33f+.1f*i*k*a)*b;
                            out.box(cx+(.24f*i-.07f)*b,y+.48f*b-h,cz+(.22f*k-.07f)*b,.14f*b,h,.14f*b,skin);
                        }
                    }
                    continue;
                }
                case "enderman","zombie","husk","drowned","stray","skeleton","wither_skeleton","warden","witch","zombified_piglin","creeper" -> {
                    int skin=switch(species){
                        case "warden" -> 0x23555e;
                        case "skeleton","stray" -> 0xcecad7;
                        case "wither_skeleton","enderman" -> 0x342642;
                        case "witch" -> 0x744590;
                        default -> 0x6c9f52;
                    };
                    out.box(cx-.25f*b,y+.62f*b,cz-.15f*b,.5f*b,.65f*b,.3f*b,species.equals("zombie")?0x469898:skin);
                    out.box(cx-.25f*b,y+1.27f*b,cz-.25f*b,.5f*b,.5f*b,.5f*b,skin);
                    for(int i=-1;i<=1;i+=2){
                        out.box(cx+(.12f*i-.1f)*b,y,cz+(.08f*a*i-.1f)*b,.2f*b,.62f*b,.2f*b,skin);
                        if(!species.equals("creeper"))out.box(cx+(.34f*i-.09f)*b,y+.59f*b,cz-.1f*b,.18f*b,.67f*b,.2f*b,skin);
                        out.box(cx+(.13f*i-.05f)*b,y+1.53f*b,cz+.25f*b,.1f*b,.06f*b,.01f*b,species.equals("enderman")?0xde97ff:0x261731);
                    }
                    continue;
                }
            }
            boolean chicken=target.endsWith(":chicken");
            float s=chicken?size*.56f:size;
            int colour=chicken?0xe8e4f0:target.endsWith(":cow")?0x795448:0x8872c6;
            for(int i=-1;i<=1;i+=2)for(int k=chicken?0:-1;k<=1;k+=2)
                out.box(cx+(i*.25f-.08f)*s,y,cz+(k*.32f-.08f)*s,.16f*s,.44f*s,.16f*s,chicken?0xd39140:0x544363);
            float base=y+s*(.41f+.018f*a);
            out.box(cx-.36f*s,base,cz-.55f*s,.72f*s,.66f*s,1.02f*s,colour);
            out.box(cx-.27f*s,base+.32f*s,cz+.08f*s,.54f*s,.55f*s,.5f*s,colour);
            out.box(cx-.2f*s,base+.39f*s,cz+.575f*s,.4f*s,.16f*s,.05f*s,chicken?0xffad49:0xe8aea4);
            for(int i=-1;i<=1;i+=2){
                out.box(cx+(i*.18f-.045f)*s,base+.64f*s,cz+.57f*s,.09f*s,.09f*s,.02f*s,0x251835);
                if(target.endsWith(":cow")){
                    out.box(cx+(i*.35f-.025f)*s,base+.19f*s,cz-.31f*s,.05f*s,.48f*s,.32f*s,0xf2ecfc);
                    out.box(cx+(i*.25f-.06f)*s,base+.82f*s,cz+.19f*s,.12f*s,.16f*s,.15f*s,0xd4c9be);
                }
            }
        }
    }
}
