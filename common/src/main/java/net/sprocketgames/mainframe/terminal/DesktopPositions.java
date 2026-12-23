package net.sprocketgames.mainframe.terminal;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Local presentation only. A world-scoped file contains at most 64 computer workspaces. */
final class DesktopPositions {
    private final Properties values=new Properties();
    private final Path file;
    private final String prefix;
    final UUID computer;
    DesktopPalette background,chrome;

    DesktopPositions(Path game,UUID player,UUID world,UUID computer){
        this.computer=computer;
        prefix=computer+".";
        file=game.resolve("config/mainframe-desktop").resolve(player.toString()).resolve(world+".properties");
        try {
            if(Files.isRegularFile(file) && Files.size(file)<=262144)
                try(var input=Files.newBufferedReader(file)){values.load(input);}
        } catch(IOException | IllegalArgumentException e){values.clear();}
        background=DesktopPalette.named(values.getProperty("background"));
        chrome=DesktopPalette.named(values.getProperty("chrome"));
        values.remove("motion");
    }
    String favourites(){return values.getProperty("favourites","");}
    void favourites(String slots){
        values.setProperty("favourites",slots);
        flush();
    }
    String read(String key){return values.getProperty(prefix+key,"");}
    int coordinate(String key,int fallback){
        try{return Integer.parseInt(read(key));}catch(NumberFormatException e){return fallback;}
    }
    UUID id(String key){
        try{return UUID.fromString(read(key));}catch(IllegalArgumentException e){return null;}
    }
    void set(String key,Object value){
        if(value==null)values.remove(prefix+key);else values.setProperty(prefix+key,value.toString());
    }
    void flush(){
        values.setProperty("background",background.name());values.setProperty("chrome",chrome.name());
        var recent=new LinkedHashSet<>(Arrays.asList(values.getProperty("recent","").split(",")));
        recent.remove(""); recent.remove(computer.toString()); recent.add(computer.toString());
        while(recent.size()>64){
            String oldest=recent.removeFirst()+".";
            values.keySet().removeIf(k->k.toString().startsWith(oldest));
        }
        values.setProperty("recent",String.join(",",recent));
        try{
            Files.createDirectories(file.getParent());
            var pending=Files.createTempFile(file.getParent(),"desktop-",".tmp");
            try{
                try(var out=Files.newBufferedWriter(pending)){values.store(out,null);}
                try{Files.move(pending,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
                catch(AtomicMoveNotSupportedException e){Files.move(pending,file,StandardCopyOption.REPLACE_EXISTING);}
            }finally{Files.deleteIfExists(pending);}
        }catch(IOException e){com.mojang.logging.LogUtils.getLogger().warn("Could not save desktop preferences",e);}
    }
}
