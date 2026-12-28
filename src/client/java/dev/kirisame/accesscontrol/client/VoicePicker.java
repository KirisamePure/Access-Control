package dev.kirisame.accesscontrol.client;

import dev.kirisame.accesscontrol.VoiceLine;
import java.util.function.Consumer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.text.Text;

/** Row of buttons choosing a granted-access line; picking one plays it. */
final class VoicePicker {
    private final ButtonWidget[] buttons = new ButtonWidget[VoiceLine.values().length];
    private int selected;
    private SoundInstance preview;

    VoicePicker(int selected) { this.selected = selected; }
    int selected() { return selected; }

    void init(int left, int top, int width, Consumer<ButtonWidget> add) {
        // Share spare room equally on top of each label's own width, so long labels are never clipped.
        var font = MinecraftClient.getInstance().textRenderer;
        int gap = 4, spare = width - gap * (buttons.length - 1), x = left;
        for (VoiceLine line : VoiceLine.values()) spare -= font.getWidth(line.label);
        for (VoiceLine line : VoiceLine.values()) {
            int index = line.ordinal();
            int each = font.getWidth(line.label) + spare / buttons.length;
            buttons[index] = ButtonWidget.builder(Text.literal(line.label), button -> {
                selected = index;
                update();
                var sounds = MinecraftClient.getInstance().getSoundManager();
                if (preview != null) sounds.stop(preview);
                preview = PositionedSoundInstance.master(line.sound(), 1);
                sounds.play(preview);
            }).dimensions(x, top, each, 20).build();
            x += each + gap;
            add.accept(buttons[index]);
        }
        update();
    }
    void setVisible(boolean visible) { for (ButtonWidget button : buttons) button.visible = visible; }
    private void update() { for (int i = 0; i < buttons.length; i++) buttons[i].active = selected != i; }
}
