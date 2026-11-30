package starship.betterkeystrokes.screen;

import com.mojang.blaze3d.platform.InputConstants;
import starship.betterkeystrokes.compat.Compat;
import starship.betterkeystrokes.compat.CompatScreen;
import starship.betterkeystrokes.compat.Gfx;
import starship.betterkeystrokes.config.BKConfig;
import starship.betterkeystrokes.input.StrokeRecorder;
import starship.betterkeystrokes.model.Row;
import starship.betterkeystrokes.render.KeystrokeHud;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;
import java.util.function.ToDoubleFunction;

/**
 * Settings screen. A live preview of the overlay (recent input, or a sample sequence) is drawn at
 * its real position; it can be dragged directly, or in "move" mode, which hides everything else
 * so the overlay can be placed against the actual game view (arrow keys nudge it by one pixel).
 */
public class BKConfigScreen extends CompatScreen {
    private static final int BUTTON_W = 150;
    private static final int BUTTON_H = 20;
    private static final int SPACING = 4;
    private static final int HEADER = 34;
    private static final int OUTLINE = 0xFFFFE27A;

    private final @Nullable Screen parent;
    private Button historyKeyButton;
    /** Waiting for the key / mouse button to bind as the history key. */
    private boolean bindingHistoryKey;
    private Button highlightButton;
    private Button highlightAddButton;
    private Button highlightRemoveButton;
    /** Waiting for a key to add to the highlighted keys. */
    private boolean addingHighlight;
    private KeystrokeHud.Bounds previewBounds = new KeystrokeHud.Bounds(0, 0, 0, 0);
    private boolean dragging;
    private double dragOffsetX;
    private double dragOffsetY;

    public BKConfigScreen(@Nullable Screen parent) {
        super(Component.translatable("betterkeystrokes.config.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        BKConfig cfg = BKConfig.get();
        List<AbstractWidget> options = new ArrayList<>();

        options.add(toggle("enabled", cfg.enabled, v -> cfg.enabled = v));
        options.add(CycleButton.builder((BKConfig.Align v) -> Component.translatable(
                        "betterkeystrokes.config.align." + v.name().toLowerCase(Locale.ROOT)), cfg.align)
                .withValues(BKConfig.Align.values())
                .create(0, 0, BUTTON_W, BUTTON_H, Component.translatable("betterkeystrokes.config.align"),
                        (b, v) -> changed(() -> cfg.align = v)));
        options.add(CycleButton.booleanBuilder(Component.translatable("betterkeystrokes.config.newest.bottom"),
                        Component.translatable("betterkeystrokes.config.newest.top"), cfg.newestAtBottom)
                .create(0, 0, BUTTON_W, BUTTON_H, Component.translatable("betterkeystrokes.config.newest"),
                        (b, v) -> changed(() -> cfg.newestAtBottom = v)));
        options.add(toggle("timing", cfg.showTiming, v -> cfg.showTiming = v));
        options.add(withTooltip(toggle("tick_brackets", cfg.showTickBrackets, v -> cfg.showTickBrackets = v), "tick_brackets"));
        options.add(withTooltip(toggle("keys_movement", cfg.showMovementKeys, v -> cfg.showMovementKeys = v), "keys_movement"));
        options.add(withTooltip(toggle("keys_hotbar", cfg.showHotbarKeys, v -> cfg.showHotbarKeys = v), "keys_hotbar"));
        options.add(withTooltip(toggle("keys_function", cfg.showFunctionKeys, v -> cfg.showFunctionKeys = v), "keys_function"));
        options.add(withTooltip(toggle("keys_other", cfg.showOtherKeys, v -> cfg.showOtherKeys = v), "keys_other"));
        options.add(toggle("hit", cfg.showHit, v -> cfg.showHit = v));
        options.add(toggle("containers", cfg.recordInContainerScreens, v -> cfg.recordInContainerScreens = v));
        historyKeyButton = Button.builder(Component.empty(), b -> {
            bindingHistoryKey = true;
            updateHistoryKeyButton();
        }).build();
        withTooltip(historyKeyButton, "history_key");
        updateHistoryKeyButton();
        options.add(historyKeyButton);
        // [Highlight: W, Space][+][-] share one cell: "+" (or the wide button) adds a key, "-" removes the last one
        highlightButton = Button.builder(Component.empty(), b -> {
            addingHighlight = true;
            updateHighlightButtons();
        }).build(); // tooltip (with the key list) set in updateHighlightButtons
        highlightAddButton = withTooltip(Button.builder(Component.literal("+"), b -> {
            addingHighlight = true;
            updateHighlightButtons();
        }).build(), "highlight_add");
        highlightRemoveButton = withTooltip(Button.builder(Component.literal("-"), b -> {
            List<String> keys = cfg.highlightKeys;
            if (!keys.isEmpty()) {
                keys.removeLast();
                BKConfig.save();
            }
            updateHighlightButtons();
        }).build(), "highlight_remove");
        updateHighlightButtons();
        options.add(highlightButton);
        options.add(new Slider("scale", 0.5, 3.0, c -> c.scale,
                v -> cfg.scale = (float) (Math.round(v * 4) / 4.0),
                v -> String.format(Locale.ROOT, "%.2fx", Math.round(v * 4) / 4.0)));
        options.add(new Slider("fade", 0.5, 30, c -> c.fadeAfterMs / 1000.0,
                v -> cfg.fadeAfterMs = (int) (Math.round(v * 2) * 500),
                v -> String.format(Locale.ROOT, "%.1fs", Math.round(v * 2) / 2.0)));
        options.add(new Slider("new_row", 50, 1000, c -> c.newRowAfterMs,
                v -> cfg.newRowAfterMs = (int) (Math.round(v / 10) * 10),
                v -> (Math.round(v / 10) * 10) + "ms"));
        options.add(new Slider("max_rows", 1, 30, c -> c.maxRows,
                v -> cfg.maxRows = (int) Math.round(v),
                v -> String.valueOf(Math.round(v))));
        options.add(new Slider("max_groups", 2, 16, c -> c.maxGroupsPerRow,
                v -> cfg.maxGroupsPerRow = (int) Math.round(v),
                v -> String.valueOf(Math.round(v))));
        options.add(new Slider("background", 0, 255, c -> c.backgroundAlpha,
                v -> cfg.backgroundAlpha = (int) Math.round(v),
                v -> Math.round(v * 100 / 255) + "%"));

        // As many columns as needed so everything fits above the footer (GUI scale 4+ is short).
        int footer = BUTTON_H + 2 * SPACING;
        int cols = 2;
        int buttonW = BUTTON_W;
        for (int c = 2; c <= 4; c++) {
            cols = c;
            buttonW = Math.min(BUTTON_W, (this.width - 8) / c - SPACING);
            int rows = (options.size() + c - 1) / c;
            if (HEADER + rows * (BUTTON_H + SPACING) + footer <= this.height) {
                break;
            }
        }
        int gridW = cols * buttonW + (cols - 1) * SPACING;
        int x0 = (this.width - gridW) / 2;
        for (int i = 0; i < options.size(); i++) {
            AbstractWidget w = options.get(i);
            w.setWidth(buttonW);
            w.setX(x0 + (i % cols) * (buttonW + SPACING));
            w.setY(HEADER + (i / cols) * (BUTTON_H + SPACING));
            addRenderableWidget(w);
            if (w == highlightButton) {
                int x = w.getX();
                w.setWidth(buttonW - 2 * (BUTTON_H + 2));
                highlightAddButton.setWidth(BUTTON_H);
                highlightAddButton.setX(x + buttonW - 2 * BUTTON_H - 2);
                highlightAddButton.setY(w.getY());
                highlightRemoveButton.setWidth(BUTTON_H);
                highlightRemoveButton.setX(x + buttonW - BUTTON_H);
                highlightRemoveButton.setY(w.getY());
                addRenderableWidget(highlightAddButton);
                addRenderableWidget(highlightRemoveButton);
            }
        }

        int footerW = Math.min(BUTTON_W, (this.width - 8) / 2 - SPACING);
        int fx = (this.width - 2 * footerW - SPACING) / 2;
        int fy = this.height - BUTTON_H - SPACING;
        addRenderableWidget(Button.builder(Component.translatable("betterkeystrokes.config.reset"), b -> {
            BKConfig.reset();
            rebuildWidgets();
        }).bounds(fx, fy, footerW, BUTTON_H).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(fx + footerW + SPACING, fy, footerW, BUTTON_H).build());
    }

    /** "Keep history: Left Alt", or "> Left Alt <" in yellow while waiting for a key, like vanilla Controls. */
    private void updateHistoryKeyButton() {
        Component key = BKConfig.get().getHistoryKey().getDisplayName();
        Component value = bindingHistoryKey
                ? Component.literal("> ").append(key.copy().withStyle(ChatFormatting.UNDERLINE)).append(" <")
                        .withStyle(ChatFormatting.YELLOW)
                : key;
        historyKeyButton.setMessage(Component.translatable("betterkeystrokes.config.history_key").append(": ").append(value));
    }

    private void setHistoryKey(InputConstants.Key key) {
        BKConfig.get().historyKey = key.getName();
        bindingHistoryKey = false;
        BKConfig.save();
        updateHistoryKeyButton();
    }

    /**
     * "Highlight: 2 keys" (the keys themselves are listed in the hover text, so many keys still fit);
     * while waiting for a key, a yellow "> press a key to add <" and a yellow "+". "-" is greyed out
     * when there is nothing to remove.
     */
    private void updateHighlightButtons() {
        MutableComponent message = Component.translatable("betterkeystrokes.config.highlight_keys").append(": ");
        List<String> keys = BKConfig.get().highlightKeys;
        Component none = Component.translatable("betterkeystrokes.config.highlight_keys.none").withStyle(ChatFormatting.GRAY);
        if (addingHighlight) {
            message.append(Component.literal("> ").append(Component.translatable("betterkeystrokes.config.highlight_keys.add"))
                    .append(" <").withStyle(ChatFormatting.YELLOW));
        } else if (keys.isEmpty()) {
            message.append(none);
        } else {
            message.append(Component.translatable("betterkeystrokes.config.highlight_keys.count", keys.size())
                    .withColor(KeystrokeHud.HIGHLIGHT_COLOR));
        }
        highlightButton.setMessage(message);

        // hover: "Highlighted: W, Space" in the highlight colour, then how it works
        MutableComponent list = Component.empty();
        for (int i = 0; i < keys.size(); i++) {
            if (i > 0) {
                list.append(", ");
            }
            list.append(BKConfig.parseKey(keys.get(i)).getDisplayName().copy().withColor(KeystrokeHud.HIGHLIGHT_COLOR));
        }
        highlightButton.setTooltip(Tooltip.create(Component.translatable("betterkeystrokes.config.highlight_keys.list")
                .append(keys.isEmpty() ? none : list).append("\n")
                .append(Component.translatable("betterkeystrokes.config.highlight_keys.tooltip"))));
        highlightAddButton.setMessage(addingHighlight
                ? Component.literal("+").withStyle(ChatFormatting.YELLOW) : Component.literal("+"));
        highlightRemoveButton.active = !keys.isEmpty();
    }

    /** Adds {@code key} to the end of the highlighted keys (unless it is there already); Esc cancels. */
    private void addHighlight(InputConstants.Key key, boolean escape) {
        List<String> keys = BKConfig.get().highlightKeys;
        if (!escape && !keys.contains(key.getName())) {
            keys.add(key.getName());
            BKConfig.save();
        }
        addingHighlight = false;
        updateHighlightButtons();
    }

    /** Hover text from {@code betterkeystrokes.config.<key>.tooltip}. */
    private static <W extends AbstractWidget> W withTooltip(W widget, String key) {
        widget.setTooltip(Tooltip.create(Component.translatable("betterkeystrokes.config." + key + ".tooltip")));
        return widget;
    }

    private static CycleButton<Boolean> toggle(String key, boolean value, Consumer<Boolean> setter) {
        // only the ON / OFF value is coloured; the label keeps the normal button text colour
        return CycleButton.booleanBuilder(
                        Component.translatable("options.on").withStyle(ChatFormatting.GREEN),
                        Component.translatable("options.off").withStyle(ChatFormatting.RED), value)
                .create(0, 0, BUTTON_W, BUTTON_H,
                Component.translatable("betterkeystrokes.config." + key), (b, v) -> changed(() -> setter.accept(v)));
    }

    private static void changed(Runnable apply) {
        apply.run();
        BKConfig.save();
    }

    /** Where the preview was drawn last frame (the self test drags it). */
    public KeystrokeHud.Bounds previewBounds() {
        return previewBounds;
    }

    // ------------------------------------------------------------------------------- rendering

    @Override
    protected void draw(Gfx graphics, int mouseX, int mouseY, float partialTick) {
        super.draw(graphics, mouseX, mouseY, partialTick);
        // The preview goes above the widgets (and takes clicks first, see mouseClicked): wherever the
        // overlay sits, even over a button, it stays visible and can be dragged away.
        graphics.nextStratum();
        List<Row> rows = PreviewData.rows(StrokeRecorder.rows()); // laid out again with the current settings
        previewBounds = KeystrokeHud.render(graphics, rows, System.nanoTime(), true);
        if (!previewBounds.isEmpty()) {
            boolean hot = dragging || previewBounds.contains(mouseX, mouseY);
            int x0 = previewBounds.x0() - 2, y0 = previewBounds.y0() - 2;
            graphics.outline(x0, y0, previewBounds.x1() + 2 - x0, previewBounds.y1() + 2 - y0, hot ? OUTLINE : 0x80FFFFFF);
        }
        graphics.centeredText(this.font, this.title, this.width / 2, 8, 0xFFFFFFFF);
        graphics.centeredText(this.font, Component.translatable("betterkeystrokes.config.drag_hint"),
                this.width / 2, 20, 0xFFA0A0A0);
    }

    // ------------------------------------------------------------------------------- input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (bindingHistoryKey) {
            setHistoryKey(InputConstants.Type.MOUSE.getOrCreate(event.button()));
            return true;
        }
        if (addingHighlight) {
            addHighlight(InputConstants.Type.MOUSE.getOrCreate(event.button()), false);
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && previewBounds.contains(event.x(), event.y())) {
            BKConfig cfg = BKConfig.get();
            dragging = true;
            dragOffsetX = event.x() - cfg.posX * this.width;
            dragOffsetY = event.y() - cfg.posY * this.height;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging) {
            BKConfig cfg = BKConfig.get();
            cfg.posX = (float) Math.max(0, Math.min(1, (event.x() - dragOffsetX) / this.width));
            cfg.posY = (float) Math.max(0, Math.min(1, (event.y() - dragOffsetY) / this.height));
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging) {
            dragging = false;
            BKConfig.save();
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (bindingHistoryKey) {
            setHistoryKey(event.key() == InputConstants.KEY_ESCAPE ? InputConstants.UNKNOWN : InputConstants.getKey(event));
            return true;
        }
        if (addingHighlight) {
            addHighlight(InputConstants.getKey(event), event.key() == InputConstants.KEY_ESCAPE);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        BKConfig.save();
        Compat.setScreen(this.minecraft, this.parent);
    }

    /** Generic slider mapping [min, max] onto a config value. */
    private static final class Slider extends AbstractSliderButton {
        private final String key;
        private final double min;
        private final double max;
        private final Consumer<Double> setter;
        private final DoubleFunction<String> format;

        Slider(String key, double min, double max, ToDoubleFunction<BKConfig> getter,
               Consumer<Double> setter, DoubleFunction<String> format) {
            super(0, 0, BUTTON_W, BUTTON_H, Component.empty(),
                    (Math.max(min, Math.min(max, getter.applyAsDouble(BKConfig.get()))) - min) / (max - min));
            this.key = key;
            this.min = min;
            this.max = max;
            this.setter = setter;
            this.format = format;
            updateMessage();
        }

        private double current() {
            return min + this.value * (max - min);
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.translatable("betterkeystrokes.config." + key)
                    .append(": ").append(format.apply(current())));
        }

        @Override
        protected void applyValue() {
            setter.accept(current());
            BKConfig.save();
        }
    }
}
