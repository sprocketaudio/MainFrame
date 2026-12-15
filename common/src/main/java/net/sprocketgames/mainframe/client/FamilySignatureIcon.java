package net.sprocketgames.mainframe.client;

import java.util.List;

/** Digital family artwork shared by the desktop and JEI. */
public final class FamilySignatureIcon {
    public static final List<String> BUILTIN=List.of("crystalline","energetic","exotic","geological","hydric","metallic","substrata");
    private static final String PREFIX="mainframe:family/";

    private FamilySignatureIcon(){}

    public static String sprite(String family){
        if(!family.startsWith(PREFIX))return "";
        String name=family.substring(PREFIX.length());
        return BUILTIN.contains(name)?"family_signature/"+name:"";
    }
}
