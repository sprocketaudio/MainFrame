package net.sprocketgames.mainframe.hardware;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import mezz.jei.api.ingredients.IIngredientHelper;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.runtime.IIngredientManager;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.client.FamilySignatureIcon;
import net.sprocketgames.mainframe.manufacturing.MaterialRouteSync;

/** Family signatures in the recipe viewer. Recipe identity is independent of the displayed count and name. */
final class JeiSignatures {
    record Signature(String family, String name, int count) {
        Signature withCount(int count) { return new Signature(family, name, count); }
        Component title() { return text("name", name); }
        String texture() {
            String sprite = FamilySignatureIcon.sprite(family);
            if(sprite.contains(":"))return sprite.replace(":",":textures/gui/sprites/")+".png";
            return sprite.isEmpty() ? "textures/gui/jei_signature.png" : "textures/gui/sprites/desktop/" + sprite + ".png";
        }
        List<Component> tooltip() { return List.of(title(), text("digital")); }
    }

    static final Codec<Signature> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("family").forGetter(Signature::family),
            Codec.STRING.fieldOf("name").forGetter(Signature::name),
            Codec.intRange(1, Integer.MAX_VALUE).fieldOf("count").forGetter(Signature::count)
    ).apply(instance, Signature::new));

    static final IIngredientType<Signature> TYPE = new IIngredientType<>() {
        @Override public Class<Signature> getIngredientClass() { return Signature.class; }
        @Override public String getUid() { return "mainframe:family_signature"; }
    };

    abstract static class Helper implements IIngredientHelper<Signature> {
        @Override public IIngredientType<Signature> getIngredientType() { return TYPE; }
        @Override public String getDisplayName(Signature signature) { return signature.title().getString(); }
        @Override public String getDisplayModId(Signature signature) { return "mainframe"; }
        @Override public Signature copyIngredient(Signature signature) { return signature; }
        @Override public Signature normalizeIngredient(Signature signature) { return signature.withCount(1); }
        @Override public long getAmount(Signature signature) { return signature.count(); }
        @Override public Signature copyWithAmount(Signature signature, long count) {
            return signature.withCount((int) Math.clamp(count, 1, Integer.MAX_VALUE));
        }
        @Override public String getErrorInfo(Signature signature) { return String.valueOf(signature); }
    }

    private JeiSignatures() {}

    static Component text(String key, Object... args) {
        return Component.translatable("mainframe.jei.signature." + key, args);
    }

    static Signature output(MaterialRouteView.Family family) {
        return new Signature(family.id(), family.name(), 1);
    }

    static Signature input(MaterialRouteView.Route route) {
        String name = MaterialJeiRows.family(route.family()).map(MaterialRouteView.Family::name).orElse(route.family());
        return new Signature(route.family(), name, route.signatures());
    }

    static List<Signature> ingredients(MaterialRouteView view) {
        return view.families().stream().map(JeiSignatures::output).toList();
    }

    static void refresh(IIngredientManager manager, MaterialRouteView view) {
        Set<Signature> current = new HashSet<>(manager.getAllIngredients(TYPE));
        var ingredients = ingredients(view);
        var next = Set.copyOf(ingredients);
        var obsolete = current.stream().filter(signature -> !next.contains(signature)).toList();
        var additions = ingredients.stream().filter(signature -> !current.contains(signature)).toList();
        if (!obsolete.isEmpty()) manager.removeIngredientsAtRuntime(TYPE, obsolete);
        if (!additions.isEmpty()) manager.addIngredientsAtRuntime(TYPE, additions);
    }

    static MaterialJeiRows.Lookup<MaterialRouteView.Family> miningLookup() {
        return new MaterialJeiRows.Lookup<>(() -> MaterialRouteSync.view().families(), (family, ingredient) -> false,
                (family, ingredient) -> matches(ingredient, family.id()));
    }

    static boolean matches(ITypedIngredient<?> ingredient, String family) {
        return ingredient.getIngredient(TYPE).filter(signature -> family.equals(signature.family())).isPresent();
    }

    static String uid(Signature signature, UidContext context) {
        // JEI retains removed search entries by ingredient UID. Re-index a renamed family without changing its recipe UID.
        return context == UidContext.Ingredient ? signature.family() + "|" + signature.name() : signature.family();
    }
}
