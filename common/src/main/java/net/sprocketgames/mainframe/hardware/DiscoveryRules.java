package net.sprocketgames.mainframe.hardware;

import com.google.gson.JsonObject;
import java.util.Set;

/** Rules for publication. Research and processing permissions are checked independently. */
public record DiscoveryRules(String visibility,String recipe,String hint,String discovery) {
    public enum Preview { SHOW, OMIT, MYSTERY }

    public static boolean enabled(JsonObject row){
        return !row.has("requires_mod") || net.neoforged.fml.ModList.get().isLoaded(row.get("requires_mod").getAsString());
    }

    public static DiscoveryRules read(JsonObject row){
        var visibility=value(row,"visibility","locked");
        var recipe=value(row,"recipe_visibility","always");
        var hint=value(row,"discovery_hint","");
        var discovery=value(row,"discovery","");
        if(!Set.of("locked","undiscovered","hidden").contains(visibility)
                || !Set.of("always","discovered","never","mystery").contains(recipe)
                || hint.length()>512 || discovery.length()>256)
            throw new IllegalArgumentException("Invalid discovery settings");
        return new DiscoveryRules(visibility,recipe,hint,discovery);
    }

    private static String value(JsonObject row,String key,String fallback){
        if(!row.has(key))return fallback;
        var field=row.getAsJsonPrimitive(key);
        if(!field.isString())throw new IllegalArgumentException("Expected string for "+key);
        return field.getAsString();
    }

    public Preview preview(boolean known){
        if(recipe.equals("never"))return Preview.OMIT;
        if(known)return Preview.SHOW;
        if(recipe.equals("mystery"))return Preview.MYSTERY;
        return recipe.equals("always") && visibility.equals("locked")?Preview.SHOW:Preview.OMIT;
    }
}
