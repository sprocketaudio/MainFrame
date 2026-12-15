package net.sprocketgames.mainframe.terminal;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Prepare shared, language-dependent Help content once the client reaches a screen. */
@EventBusSubscriber(modid="mainframe",value=Dist.CLIENT)
public final class HelpStartup {
    private static boolean classesLoaded;
    private static Language warmedLanguage;
    private static boolean resourcesReady;
    public static void resourcesReloaded(){
        DesktopResource.invalidate();HelpIndexCache.invalidate();warmedLanguage=null;resourcesReady=true;
    }
    @SubscribeEvent static void tick(ClientTickEvent.Post event){
        var game=Minecraft.getInstance();
        if(!resourcesReady || game.screen==null || game.getOverlay()!=null)return;
        if(!classesLoaded){
            try{
                var loader=HelpStartup.class.getClassLoader();
                for(String name:List.of("StationClient","StationScreen","StationScreenBase","GuideProgress","DesktopReference","DesktopResource"))
                    Class.forName("net.sprocketgames.mainframe.terminal."+name,false,loader);
                classesLoaded=true;
            }catch(ClassNotFoundException error){throw new IllegalStateException("Could not prepare Help classes",error);}
        }
        var language=Language.getInstance();
        // Building the search index reads item stack names. On 26.1.2 their components bind after the title screen.
        if(warmedLanguage==language || !NativeResources.itemComponentsReady())return;
        var server=List.of("ae2","mekanism","create").stream().filter(StationPlatform::provider).toList();
        var tablet=List.of("ae2","create","mekanism").stream().filter(StationPlatform::provider).toList();
        HelpIndexCache.get(server);
        HelpIndexCache.get(tablet);
        warmedLanguage=language;
    }
    private HelpStartup(){}
}
