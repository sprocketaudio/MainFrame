package net.sprocketgames.mainframe.hardware;

import java.util.List;
import java.util.Map;
import java.util.HashMap;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.ingredients.rendering.IIngredientRenderContext;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IModIngredientRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.TooltipFlag;
import net.sprocketgames.mainframe.core.GraphicsCard.Processor;
import net.sprocketgames.mainframe.hardware.JeiSignatures.Signature;
import net.sprocketgames.mainframe.hardware.MaterialRouteView.Family;
import net.sprocketgames.mainframe.manufacturing.MaterialRouteSync;
import net.sprocketgames.mainframe.manufacturing.ProductionCatalogue;

final class NativeJeiSignatures {
    static final IRecipeType<Family> MINING = IRecipeType.create("mainframe", "signature_mining", Family.class);

    private NativeJeiSignatures() {}

    static void register(IModIngredientRegistration registration) {
        registration.register(JeiSignatures.TYPE, JeiSignatures.ingredients(MaterialRouteSync.view()),
                new SignatureHelper(), new Renderer(), JeiSignatures.CODEC);
    }

    static IRecipeCategory<Family> category(IGuiHelper gui, IDrawable gpuWork) {
        var icons = new HashMap<String, IDrawable>();
        for (var processor : Processor.values()) icons.put(processor.itemId(), item(gui, processor.itemId()));
        icons.put(SignatureMiningRecipeCard.WORK_ICON, gpuWork);
        for (String id : List.of(SignatureMiningRecipeCard.RAM_ICON, SignatureMiningRecipeCard.VRAM_ICON,
                SignatureMiningRecipeCard.STORAGE_ICON)) icons.put(id, item(gui, id));
        return new MiningCategory(Map.copyOf(icons));
    }

    static void registerCatalysts(IRecipeCatalystRegistration registration) {
        for (var processor : Processor.values()) {
            registration.addCraftingStation(MINING, ProductionCatalogue.stack("mainframe:" + processor.itemId(), 1).getItem());
        }
    }

    private static IDrawable item(IGuiHelper gui, String id) {
        return gui.createDrawableItemStack(ProductionCatalogue.stack("mainframe:" + id, 1));
    }

    private static final class SignatureHelper extends JeiSignatures.Helper {
        @Override public Object getUid(Signature signature, UidContext context) {
            return JeiSignatures.uid(signature, context);
        }

        @Override public Identifier getIdentifier(Signature signature) {
            return MiningPlatform.id(signature.family());
        }
    }

    private static final class Renderer implements IIngredientRenderer<Signature> {
        @Override public void render(GuiGraphicsExtractor graphics, Signature signature) {
            draw(graphics, signature, 0, 0);
        }

        @Override public void render(GuiGraphicsExtractor graphics, Signature signature, int x, int y,
                                     IIngredientRenderContext context) {
            draw(graphics, signature, x, y);
        }

        private void draw(GuiGraphicsExtractor graphics, Signature signature, int x, int y) {
            var path = signature.texture();
            var texture = Identifier.parse(path.contains(":")?path:"mainframe:"+path);
            graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0, 0, 16, 16, 16, 16);
            if (signature.count() > 1) {
                var font = Minecraft.getInstance().font;
                var count = Integer.toString(signature.count());
                graphics.text(font, count, x + 17 - font.width(count), y + 9, 0xffffffff, true);
            }
        }

        @Override public List<Component> getTooltip(Signature signature, TooltipFlag flag) {
            return signature.tooltip();
        }
    }

    private record MiningCategory(Map<String, IDrawable> icons) implements IRecipeCategory<Family> {
        @Override public IRecipeType<Family> getRecipeType() { return MINING; }
        @Override public Component getTitle() { return JeiSignatures.text("mining"); }
        @Override public IDrawable getIcon() { return icons.get(Processor.STANDARD.itemId()); }
        @Override public int getWidth() { return SignatureMiningRecipeCard.WIDTH; }
        private static final Identifier FRAME = Identifier.fromNamespaceAndPath("jei", "single_recipe_background_v2");
        @Override public boolean needsRecipeBorder() { return false; }
        @Override public int getHeight() {
            var client = Minecraft.getInstance();
            return SignatureMiningRecipeCard.pageHeight(SignatureMiningRecipeCard.height(client.font), client.getWindow().getGuiScaledHeight());
        }
        @Override public Identifier getIdentifier(Family family) { return MiningPlatform.id(family.id()); }

        @Override public void setRecipe(IRecipeLayoutBuilder layout, Family family, IFocusGroup focuses) {
            layout.moveRecipeTransferButton(getWidth() - SignatureMiningRecipeCard.BUTTON,
                    SignatureMiningRecipeCard.height(Minecraft.getInstance().font) + SignatureMiningRecipeCard.BUTTON_GAP);
            layout.addOutputSlot(SignatureMiningRecipeCard.OUTPUT_X, SignatureMiningRecipeCard.OUTPUT_Y)
                    .add(JeiSignatures.TYPE, JeiSignatures.output(family));
        }

        @Override public void draw(Family family, IRecipeSlotsView slots, GuiGraphicsExtractor graphics, double x, double y) {
            var font = Minecraft.getInstance().font;
            graphics.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, FRAME, 0, 0, getWidth(), SignatureMiningRecipeCard.height(font));
            SignatureMiningRecipeCard.drawFrame(graphics::fill);
            NativeGuideJei.drawFitted(graphics, font, SignatureMiningRecipeCard.heading(family));
            for (var option : SignatureMiningRecipeCard.processors()) {
                icons.get(option.processor().itemId()).draw(graphics, option.x(), SignatureMiningRecipeCard.OUTPUT_Y);
            }
            NativeGuideJei.drawFitted(graphics, font, SignatureMiningRecipeCard.alternative(font));
            for (var reading : SignatureMiningRecipeCard.readings(family)) {
                icons.get(reading.icon()).draw(graphics, reading.x(), reading.y());
                NativeGuideJei.drawFitted(graphics, font, reading.text());
            }
            int lineY = SignatureMiningRecipeCard.explanationY();
            for (var line : SignatureMiningRecipeCard.description(font)) {
                graphics.text(font, line, SignatureMiningRecipeCard.PADDING, lineY, ProductionRecipeLayout.TEXT, false);
                lineY += SignatureMiningRecipeCard.LINE_HEIGHT;
            }
        }

        @Override public void getTooltip(ITooltipBuilder tooltip, Family family, IRecipeSlotsView slots, double x, double y) {
            for (var option : SignatureMiningRecipeCard.processors()) {
                if (option.contains(x, y)) {
                    tooltip.add(option.name());
                    tooltip.add(option.hint());
                    return;
                }
            }
            for (var reading : SignatureMiningRecipeCard.readings(family)) {
                if (reading.contains(x, y)) {
                    tooltip.add(reading.label());
                    tooltip.add(reading.hint());
                    return;
                }
            }
        }
    }
}
