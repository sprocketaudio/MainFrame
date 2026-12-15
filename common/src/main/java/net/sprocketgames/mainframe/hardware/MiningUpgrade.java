package net.sprocketgames.mainframe.hardware;

import java.io.*;
import java.util.*;

/** Converts both checkpoint and floppy settings while retaining unresolved 0.2 work for review. */
final class MiningUpgrade {
    static final int MAX_NOTES=1024;
    record Note(String family,MiningService.Setting old,int work,boolean conflict) {}
    record Result(List<MiningService.Setting> settings,List<Note> notes) {}

    private MiningUpgrade(){}

    static Result migrate(List<Note> old){
        var groups=new LinkedHashMap<String,List<Note>>();
        for(var note:old){
            String family=MaterialCatalogue.oldFamily(note.old.item());
            groups.computeIfAbsent(family==null?note.old.item():family,id->new ArrayList<>())
                    .add(new Note(family==null?"":family,note.old,note.work,false));
        }
        var settings=new ArrayList<MiningService.Setting>();
        var notes=new ArrayList<Note>();
        for(var group:groups.entrySet()){
            var sources=group.getValue();
            var first=sources.getFirst();
            boolean mapped=!first.family.isEmpty();
            boolean conflict=sources.stream().anyMatch(note->!sameSettings(first.old,note.old));
            var previous=first.old;
            settings.add(new MiningService.Setting(group.getKey(),mapped && !conflict && previous.enabled(),
                    previous.priority(),previous.card(),previous.cap(),conflict));
            for(var note:sources)if(conflict || !mapped || note.work>0)
                notes.add(new Note(note.family,note.old,note.work,conflict));
        }
        return new Result(List.copyOf(settings),List.copyOf(notes));
    }

    private static boolean sameSettings(MiningService.Setting a,MiningService.Setting b){
        return a.enabled()==b.enabled() && a.priority()==b.priority() && a.cap()==b.cap() && a.card().equals(b.card());
    }

    static void writeSetting(DataOutputStream out,MiningService.Setting setting)throws IOException{
        out.writeUTF(setting.item());out.writeBoolean(setting.enabled());out.writeByte(setting.priority());
        out.writeUTF(setting.card());out.writeByte(setting.cap());out.writeBoolean(setting.conflict());
    }

    static int readPriority(DataInputStream in,boolean legacy)throws IOException{
        int value=in.readUnsignedByte();
        if(!legacy)return value;
        if(value>2)throw new IOException("Invalid legacy mining priority");
        return 1+4*value;
    }

    static MiningService.Setting readSetting(DataInputStream in,boolean modern,boolean legacyPriority)throws IOException{
        return new MiningService.Setting(in.readUTF(),in.readBoolean(),readPriority(in,legacyPriority),in.readUTF(),
                in.readUnsignedByte(),modern && in.readBoolean());
    }

    static void writeNotes(DataOutputStream out,List<Note> notes,boolean settingsOnly)throws IOException{
        var relevant=settingsOnly?notes.stream().filter(note->note.conflict || note.family.isEmpty())
                .map(note->new Note(note.family,note.old,0,note.conflict)).distinct().toList():notes;
        out.writeInt(relevant.size());
        for(var note:relevant){
            out.writeUTF(note.family);
            writeSetting(out,note.old);
            out.writeInt(note.work);
            out.writeBoolean(note.conflict);
        }
    }

    static List<Note> readNotes(DataInputStream in,boolean settingsOnly,boolean legacyPriority)throws IOException{
        int count=in.readInt();
        if(count<0 || count>MAX_NOTES)throw new IOException("Invalid mining upgrade notes");
        var notes=new ArrayList<Note>(count);
        for(int i=0;i<count;i++){
            String family=in.readUTF();
            var settings=readSetting(in,true,legacyPriority);
            MiningService.validate(settings);
            int work=in.readInt();
            boolean conflict=in.readBoolean();
            if(work<0 || family.length()>256 || settingsOnly && work!=0)throw new IOException("Invalid mining upgrade detail");
            notes.add(new Note(family,settings,work,conflict));
        }
        return List.copyOf(notes);
    }
}
