package net.sprocketgames.mainframe.audio;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/** Client mixer. Keys identify loaded equipment instances, never individual recipes. */
public final class MachineMix<K> {
    static final int MACHINE_RANGE=10;
    public enum Voice {
        // The masters already have headroom. Keep active loops close to their recorded
        // level before motion, room density and Minecraft's positional attenuation.
        BOILER(14,.82f), ARRAY(12,.96f), COMPUTER(8,.80f),
        PRESS(MACHINE_RANGE,.94f), COMPRESSION(MACHINE_RANGE,.54f), EXTRACTOR(MACHINE_RANGE,.90f),
        FURNACE(MACHINE_RANGE,.90f), LASER(MACHINE_RANGE,.94f), SYNTHESISER(MACHINE_RANGE,.90f),
        STEAM_RELEASE(14,.90f);

        public final int range;
        public final float gain;
        Voice(int range,float gain){this.range=range;this.gain=gain;}
        public String path(){return "machinery."+name().toLowerCase(java.util.Locale.ROOT);}
    }
    public record Cue(Voice voice,float level,float pitch,boolean compress) {}
    interface Track {
        boolean live();
        void adjust(float volume,float pitch);
        void close();
    }
    interface Output<K> {
        Track play(K source,Voice voice,float volume,float pitch);
    }

    static final int MAX_ACTIVE=8, MAX_WITH_TAILS=10;
    private record Candidate<K>(K key,Cue cue,float proximity,float priority) {}
    private static final class Channel {
        final Voice voice;
        Track loop,contact;
        float volume,pitch=1;
        int retry;
        boolean selected;
        Channel(Voice voice){this.voice=voice;}
        void close(){
            if(loop!=null)loop.close();
            if(contact!=null)contact.close();
        }
    }
    private final Map<K,Channel> channels=new HashMap<>();
    private final ArrayList<Candidate<K>> candidates=new ArrayList<>();
    private final Output<K> output;

    MachineMix(Output<K> output){this.output=output;}

    // Percentages represent acoustic drive, not installed capacity or stored energy.
    public static int firing(double fired,int full){
        return fired>0 && full>0?Math.clamp(Math.round(100*fired/full),1,100):0;
    }
    public static int generation(int generated){
        // Soft knee so a small load remains distinct and large arrays approach unity.
        return generated>0?Math.max(1,Math.round(100f*generated/(generated+500f))):0;
    }
    static Cue operating(Voice voice,int percent){
        float x=Math.clamp(percent,0,100)*.01f;
        if(percent<=0)return new Cue(voice,0,1,false);
        return switch(voice){
            case BOILER -> new Cue(voice,.30f+.70f*x,1.035f-.065f*x,false);
            case ARRAY -> new Cue(voice,.38f+.62f*x,.993f+.012f*x,false);
            case COMPUTER -> new Cue(voice,.23f+.77f*x,.985f+.028f*x,false);
            default -> throw new IllegalArgumentException("Expected a metered assembly");
        };
    }

    void offer(K key,Cue cue,double distanceSquared){
        if(cue==null || cue.level<=0 || distanceSquared>=cue.voice.range*cue.voice.range)return;
        float proximity=1-(float)Math.sqrt(distanceSquared)/cue.voice.range;
        // Motion within a stroke must not change the priority of the machine.
        float weight=switch(cue.voice){
            case COMPUTER,BOILER,ARRAY -> .45f+.55f*cue.level;
            default -> 1;
        };
        var previous=channels.get(key);
        float preference=previous!=null && previous.selected?.10f:0;
        candidates.add(new Candidate<>(key,cue,proximity,proximity*weight+preference));
    }

    void tick(float master,Predicate<K> loaded){
        if(master<=0){clear();return;}
        channels.entrySet().removeIf(entry->{
            var ch=entry.getValue();
            if(!loaded.test(entry.getKey())){ch.close();return true;}
            ch.selected=false;
            return false;
        });
        candidates.sort(Comparator.comparingDouble(Candidate<K>::priority).reversed());
        int count=Math.min(MAX_ACTIVE,candidates.size());
        float density=0;
        for(int i=0;i<count;i++){
            float near=candidates.get(i).proximity;
            density+=near*near;
        }
        float gain=master/(float)Math.sqrt(1+.6f*Math.max(0,density-1));
        for(int i=0;i<count;i++){
            var candidate=candidates.get(i);
            K key=candidate.key;
            Cue cue=candidate.cue;
            var ch=channels.get(key);
            if(ch==null){
                if(channels.size()>=MAX_WITH_TAILS)continue;
                ch=new Channel(cue.voice);
                channels.put(key,ch);
            }
            ch.selected=true;
            float target=cue.voice.gain*gain*Math.clamp(cue.level,0f,1f);
            float response=switch(cue.voice){
                case PRESS -> .70f;
                case EXTRACTOR,LASER -> .44f;
                case FURNACE,SYNTHESISER -> .24f;
                default -> .14f;
            };
            ch.volume+=(target-ch.volume)*response;
            ch.pitch+=(cue.pitch-ch.pitch)*response;
            if(ch.loop!=null && !ch.loop.live()){
                ch.loop.close();
                ch.loop=null;
                ch.retry=30;
            }
            if(ch.loop!=null)ch.loop.adjust(ch.volume,ch.pitch);
            else if(ch.retry>0)ch.retry--;
            else ch.loop=output.play(key,ch.voice,ch.volume,ch.pitch);
            if(ch.contact!=null && !ch.contact.live())ch.contact=null;
            if(cue.compress && ch.voice==Voice.PRESS && ch.contact==null)
                ch.contact=output.play(key,Voice.COMPRESSION,Voice.COMPRESSION.gain*gain,1);
        }
        candidates.clear();
        channels.values().removeIf(ch->{
            if(ch.selected)return false;
            ch.volume*=ch.voice==Voice.PRESS?.53f:.71f;
            if(ch.volume<.002f || ch.loop==null){ch.close();return true;}
            ch.loop.adjust(ch.volume,ch.pitch);
            return false;
        });
    }

    void clear(){
        candidates.clear();
        channels.values().forEach(Channel::close);
        channels.clear();
    }
}
