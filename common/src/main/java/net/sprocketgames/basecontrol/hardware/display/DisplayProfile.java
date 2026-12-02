package net.sprocketgames.basecontrol.hardware.display;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Settings for one physical screen. Page timing uses elapsed world ticks. */
public record DisplayProfile(long revision,String name,Scale scale,int brightness,boolean interactive,List<UUID> playlist,int interval,long epoch,Boolean cycling){
    public enum Scale{FIT,FILL,STRETCH}
    public static final DisplayProfile DEFAULT=new DisplayProfile(0,"",Scale.FIT,100,false,List.of(),200,0);
    public DisplayProfile(long revision,String name,Scale scale,int brightness,boolean interactive,List<UUID> playlist,int interval,long epoch){
        this(revision,name,scale,brightness,interactive,playlist,interval,epoch,null);
    }
    public record Configuration(UUID board,DisplayProfile profile){}
    public DisplayProfile{
        name=name.strip();Objects.requireNonNull(scale);playlist=List.copyOf(playlist);
        if(cycling==null)cycling=!playlist.isEmpty();
        if(name.length()>48 || brightness<10 || brightness>100 || interval<20 || interval>72000 || playlist.size()>net.sprocketgames.basecontrol.runtime.ControlRoomLimits.PLAYLIST_MAX ||
                new HashSet<>(playlist).size()!=playlist.size())throw new IllegalArgumentException("Invalid display settings");
    }
    public UUID current(UUID primary,long now){
        if(!cycling || playlist.isEmpty())return primary;
        return playlist.get((int)(Math.max(0,now-epoch)/interval%playlist.size()));
    }
    public DisplayProfile saved(long next,long now){return new DisplayProfile(next,name,scale,brightness,interactive,playlist,interval,now,cycling);}
    public record Mapping(double sx,double sy,double x,double y,int left,int top,int right,int bottom){
        public boolean contains(double px,double py){return px>=left && px<right && py>=top && py<bottom;}
    }
    public Mapping mapping(double width,double height,int canvasW,int canvasH){
        double sx=width/canvasW,sy=height/canvasH;
        if(scale!=Scale.STRETCH)sx=sy=scale==Scale.FIT?Math.min(sx,sy):Math.max(sx,sy);
        double x=(width-canvasW*sx)*.5,y=(height-canvasH*sy)*.5;
        return new Mapping(sx,sy,x,y,Math.max(0,(int)Math.ceil(-x/sx)),Math.max(0,(int)Math.ceil(-y/sy)),
                Math.min(canvasW,(int)Math.floor((width-x)/sx)),Math.min(canvasH,(int)Math.floor((height-y)/sy)));
    }
}
