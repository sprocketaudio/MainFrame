package net.sprocketgames.mainframe.terminal;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import java.util.EnumSet;
import java.util.UUID;

final class GuideProgress {
    private static final org.slf4j.Logger LOGGER=com.mojang.logging.LogUtils.getLogger();
    private final Path file;
    private final EnumSet<DesktopReference.HelpGroup> expanded = EnumSet.noneOf(DesktopReference.HelpGroup.class);
    private String chapterId = "help_discovery";
    private String article = "";
    private static final java.util.List<String> LEGACY_CHAPTERS=java.util.List.of(
            "help_discovery","first_steps","furnaces","power","basic_automation","wiring","modular_computer",
            "hardware","peripherals","operating_system","gpu_mining","material_synthesis","advanced_automation","monitoring","beyond_foundations");

    GuideProgress(Path gameDirectory, UUID player) {
        file=gameDirectory.resolve("config/mainframe-help").resolve(player+".properties");
        var values=new Properties();
        try {
            if(Files.isRegularFile(file) && Files.size(file)<=4096)
                try(var input=Files.newBufferedReader(file)){values.load(input);}
            String saved=values.getProperty("chapterId");
            if(saved!=null){
                if(DesktopReference.CHAPTERS.stream().anyMatch(chapter->chapter.slug().equals(saved)))chapterId=saved;
            }else{
                int index=Math.clamp(Integer.parseInt(values.getProperty("chapter","0")),0,LEGACY_CHAPTERS.size()-1);
                chapterId=LEGACY_CHAPTERS.get(index);
            }
        } catch(IOException | IllegalArgumentException ignored) {
            chapterId="help_discovery";
        }
        article=values.getProperty("article",(values.containsKey("chapter") || values.containsKey("chapterId"))
                ?"chapter."+chapterId:"");
        for(var group:DesktopReference.HelpGroup.values())
            if(Boolean.parseBoolean(values.getProperty("expanded."+group.name())))expanded.add(group);
    }

    String chapterId(){return chapterId;}
    String article(){return article;}
    boolean expanded(DesktopReference.HelpGroup group){return expanded.contains(group);}

    void toggle(DesktopReference.HelpGroup group){
        if(!expanded.add(group))expanded.remove(group);
        persist();
    }

    void select(String id, int chapterIndex){
        article=id;
        if(chapterIndex>=0)chapterId=DesktopReference.CHAPTERS.get(chapterIndex).slug();
        persist();
    }

    private void persist(){
        var values=new Properties();values.setProperty("chapterId",chapterId);
        values.setProperty("article",article);
        for(var group:expanded)values.setProperty("expanded."+group.name(),"true");
        try {
            Files.createDirectories(file.getParent());
            var pending=Files.createTempFile(file.getParent(),"guide-",".tmp");
            try {
                try(var output=Files.newBufferedWriter(pending)){values.store(output,null);}
                try{Files.move(pending,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
                catch(java.nio.file.AtomicMoveNotSupportedException unsupported){Files.move(pending,file,StandardCopyOption.REPLACE_EXISTING);}
            } finally {Files.deleteIfExists(pending);}
        } catch(IOException failure) {
            LOGGER.warn("Could not save Guide progress",failure);
        }
    }
}
