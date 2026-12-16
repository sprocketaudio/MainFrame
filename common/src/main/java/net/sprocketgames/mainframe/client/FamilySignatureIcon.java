package net.sprocketgames.mainframe.client;

import java.util.List;

/** Digital family artwork shared by the desktop and JEI. */
public final class FamilySignatureIcon {
    public static final List<String> BUILTIN=List.of("crystalline","energetic","exotic","geological","hydric","metallic","substrata");
    private static final String PREFIX="mainframe:family/";

    private FamilySignatureIcon(){}

    public static String sprite(String family){
        for(var entry:net.sprocketgames.mainframe.manufacturing.MaterialRouteSync.view().families()){
            if(!entry.id().equals(family) || entry.sprite().isEmpty())continue;
            var path=entry.sprite().replace(":",":textures/gui/sprites/")+".png";
            if(net.sprocketgames.mainframe.hardware.SignatureSprite.exists(path))return entry.sprite();
            break;
        }
        if(!family.startsWith(PREFIX))return "family_signature/generic";
        String name=family.substring(PREFIX.length());
        return BUILTIN.contains(name)?"family_signature/"+name:"family_signature/generic";
    }
}
