package net.sprocketgames.mainframe.hardware;

import java.text.NumberFormat;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.sprocketgames.mainframe.client.AttachmentBacking;
import net.sprocketgames.mainframe.core.ComputingResources;
import net.sprocketgames.mainframe.core.GraphicsCard.Processor;

/** Shared recipe geometry, values and requirement tooltips for the native renderers. */
final class SignatureMiningRecipeCard {
    // Draw the usual JEI frame around the content and reserve a footer for the bookmark.
    private static final int BORDER = 4;
    static final int WIDTH = ProductionRecipeLayout.WIDTH + 2 * BORDER;
    static final int PADDING = BORDER + 4, LINE_HEIGHT = 10;
    static final int BUTTON = 13, BUTTON_GAP = 2;
    private static final int ICON = 16, SECTION_GAP = 8, ROW_HEIGHT = ICON + 8;
    private static final int TITLE_Y = BORDER + ProductionRecipeLayout.HEADER_Y, TITLE_RULE = TITLE_Y + 15;
    static final int OUTPUT_X = WIDTH - BORDER - 10 - ICON, OUTPUT_Y = TITLE_RULE + SECTION_GAP + 2;
    private static final int FLOW_RULE = OUTPUT_Y + ICON + SECTION_GAP + 1;
    private static final int FIRST_ROW = FLOW_RULE + 1 + SECTION_GAP;
    private static final int DESCRIPTION_RULE = FIRST_ROW + ROW_HEIGHT + ICON + SECTION_GAP;
    private static final int FIRST_PROCESSOR = BORDER + 10, PROCESSOR_SPACING = 48;
    private static final int OR_CENTER = FIRST_PROCESSOR + (PROCESSOR_SPACING + ICON) / 2;
    private static final ProductionRecipeLayout.ProgressBar BAR = new ProductionRecipeLayout.ProgressBar(
            FIRST_PROCESSOR + PROCESSOR_SPACING + ICON + 12, OUTPUT_X - 12);
    static final String WORK_ICON = "jei_gpu", RAM_ICON = "ram", VRAM_ICON = "graphics_capacity", STORAGE_ICON = "drive_platter";
    // Leave a little extra room for the grouped GPU Work figure.
    private static final int RIGHT = WIDTH / 2 + 8, COLUMN_GAP = 8, LABEL_OFFSET = ICON + 4;
    private static final List<Option> PROCESSORS = Arrays.stream(Processor.values())
            .map(processor -> new Option(processor, FIRST_PROCESSOR + PROCESSOR_SPACING * processor.ordinal())).toList();

    record Option(Processor processor, int x) {
        boolean contains(double px, double py) {
            return px >= x && px < x + ICON && py >= OUTPUT_Y && py < OUTPUT_Y + ICON;
        }

        Component name() { return Component.translatable("block.mainframe." + processor.itemId()); }

        Component hint() {
            var fe = NumberFormat.getNumberInstance().format(processor.fePerWork());
            return JeiSignatures.text("processor_hint", fe);
        }
    }

    record Reading(String icon, Component label, Component hint, int x, int y, int width) {
        SynthesisRecipeCard.Text text() {
            return new SynthesisRecipeCard.Text(label, x + LABEL_OFFSET, y + 4, width - LABEL_OFFSET, ProductionRecipeLayout.TEXT);
        }

        boolean contains(double px, double py) {
            return px >= x && px < x + width && py >= y && py < y + ICON;
        }
    }

    private SignatureMiningRecipeCard() {}

    static SynthesisRecipeCard.Text heading(MaterialRouteView.Family family) {
        return new SynthesisRecipeCard.Text(Component.literal(family.name()), PADDING, TITLE_Y,
                WIDTH - 2 * PADDING, ProductionRecipeLayout.TITLE);
    }

    static List<Option> processors() { return PROCESSORS; }

    static SynthesisRecipeCard.Text alternative(Font font) {
        var label = JeiSignatures.text("processor_or");
        int width = Math.min(20, font.width(label));
        return new SynthesisRecipeCard.Text(label, OR_CENTER - width / 2, OUTPUT_Y + 4, width, ProductionRecipeLayout.TEXT);
    }

    static void drawFrame(AttachmentBacking.Fill fill) {
        ProductionRecipeLayout.slotFrame(fill, OUTPUT_X, OUTPUT_Y, ProductionRecipeLayout.OUTPUT);
        BAR.draw(fill, OUTPUT_Y + ICON / 2);
        divider(fill, TITLE_RULE);
        divider(fill, FLOW_RULE);
        divider(fill, DESCRIPTION_RULE);
    }

    private static void divider(AttachmentBacking.Fill fill, int y) {
        fill.fill(PADDING, y, WIDTH - PADDING, y + 1, 0xffb3b8b3);
    }

    static List<FormattedCharSequence> description(Font font) {
        return font.split(JeiSignatures.text("mining_explanation"), WIDTH - 2 * PADDING);
    }

    static int explanationY() { return DESCRIPTION_RULE + 1 + SECTION_GAP; }

    static int height(Font font) {
        return explanationY() + LINE_HEIGHT * description(font).size() + SECTION_GAP + BORDER;
    }

    // JEI centres rows and has no category alignment flag. For one row, reserve
    // a page with room for navigation and search. Let tall screens keep multiple rows.
    static int pageHeight(int cardHeight, int screenHeight) {
        int available = screenHeight - 124;
        int rowHeight = cardHeight + BUTTON_GAP + BUTTON;
        if (available >= rowHeight * 2 + 4) return rowHeight;
        return Math.max(rowHeight, Math.min(available, 290));
    }

    static List<Reading> readings(MaterialRouteView.Family family) {
        return List.of(
                reading(WORK_ICON, "gpu_work", NumberFormat.getIntegerInstance(Locale.ROOT).format(family.gpuWork()), PADDING, FIRST_ROW),
                reading(VRAM_ICON, "vram", ComputingResources.memory(family.vramMb()), RIGHT, FIRST_ROW),
                reading(RAM_ICON, "ram", ComputingResources.memory(MiningService.COORDINATOR_RAM_MB), PADDING, FIRST_ROW + ROW_HEIGHT),
                reading(STORAGE_ICON, "storage", ComputingResources.memory(family.storageMb()), RIGHT, FIRST_ROW + ROW_HEIGHT));
    }

    private static Reading reading(String icon, String key, String amount, int x, int y) {
        int width = x == PADDING ? RIGHT - COLUMN_GAP - x : WIDTH - PADDING - x;
        return new Reading(icon, JeiSignatures.text(key, amount), JeiSignatures.text(key + "_hint"), x, y, width);
    }
}
