package net.sprocketgames.basecontrol.terminal;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/** A public presentation namespace shared by the dimensions of one save. */
final class DesktopWorld {
    private static final WeakHashMap<MinecraftServer,UUID> worlds=new WeakHashMap<>();
    static UUID id(MinecraftServer server){
        return worlds.computeIfAbsent(server,key->{
            var file=key.getWorldPath(LevelResource.ROOT).resolve("data/basecontrol-desktop.id");
            var fresh=UUID.randomUUID();
            try{
                if(Files.isRegularFile(file) && Files.size(file)<64)return UUID.fromString(Files.readString(file).trim());
                Files.createDirectories(file.getParent());
                Files.writeString(file,fresh.toString(),StandardOpenOption.CREATE_NEW);
            }catch(IOException | IllegalArgumentException e){
                com.mojang.logging.LogUtils.getLogger().warn("Using temporary desktop world identity",e);
            }
            return fresh;
        });
    }
}
