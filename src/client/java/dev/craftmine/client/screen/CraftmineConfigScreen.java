package dev.craftmine.client.screen;

import java.util.List;

import dev.craftmine.CraftmineConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * In-game editor for config/craftmine.properties, opened from Mod Menu's config
 * button. One button per switch, in file order (master first, bosses last).
 * Every click writes the file straight away; changes take effect after a restart.
 */
public class CraftmineConfigScreen extends Screen {
    private static final int BUTTON_WIDTH = 240;
    private static final int BUTTON_HEIGHT = 20;
    private static final int ROW_HEIGHT = 24;
    private static final int LINE_HEIGHT = 12;

    private final Screen parent;

    public CraftmineConfigScreen(Screen parent) {
        super(Component.translatable("craftmine.config.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        List<String> keys = CraftmineConfig.SWITCH_KEYS;
        int x = this.width / 2 - BUTTON_WIDTH / 2;
        int y = this.firstRowY();
        for (String key : keys) {
            this.addRenderableWidget(Button.builder(this.label(key), button -> {
                    CraftmineConfig.setSwitch(key, !CraftmineConfig.switchValue(key));
                    button.setMessage(this.label(key));
                })
                .bounds(x, y, BUTTON_WIDTH, BUTTON_HEIGHT)
                .build());
            y += ROW_HEIGHT;
        }
        this.addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> this.onClose())
            .bounds(this.width / 2 - BUTTON_WIDTH / 2, y + 12, BUTTON_WIDTH, BUTTON_HEIGHT)
            .build());
    }

    private int firstRowY() {
        return this.height / 2 - (CraftmineConfig.SWITCH_KEYS.size() * ROW_HEIGHT) / 2 + 4;
    }

    private Component label(String key) {
        Component state = Component.translatable(CraftmineConfig.switchValue(key) ? "options.on" : "options.off");
        return Component.translatable("craftmine.config.toggle", Component.translatable("craftmine.config.option." + key), state);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        float partialTick = graphics.partialTicks();
        super.extractRenderState(graphics);
        int centerX = this.width / 2;
        graphics.text(this.font, this.title, centerX - this.font.width(this.title) / 2, this.firstRowY() - 28, 0xFFFFFFFF, true);
        int y = this.firstRowY() + CraftmineConfig.SWITCH_KEYS.size() * ROW_HEIGHT + 40;
        Component[] notes = {
            Component.translatable("craftmine.config.note.restart"),
            Component.translatable("craftmine.config.note.master"),
        };
        for (Component note : notes) {
            graphics.text(this.font, note, centerX - this.font.width(note) / 2, y, 0xFFA0A0A0, true);
            y += LINE_HEIGHT;
        }
    }

    @Override
    public void onClose() {
        this.minecraft.setScreenAndShow(this.parent);
    }
}
