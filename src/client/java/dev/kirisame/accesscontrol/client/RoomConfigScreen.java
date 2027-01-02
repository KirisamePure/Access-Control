package dev.kirisame.accesscontrol.client;

import dev.kirisame.accesscontrol.RoomCardItem;
import dev.kirisame.accesscontrol.RoomNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

public final class RoomConfigScreen extends Screen {
    private static final int GOLD = 0xFFD8B878, PANEL_HEIGHT = 194;
    private final RoomNetworking.OpenConfig config;
    private final VoicePicker voice;
    private String room;
    private ButtonWidget save;

    public RoomConfigScreen(RoomNetworking.OpenConfig config) {
        super(Text.translatable("screen.accesscontrol.room_title"));
        this.config = config;
        room = config.room();
        voice = new VoicePicker(config.voice());
    }
    @Override protected void init() {
        int left = width / 2 - 120, top = (height - PANEL_HEIGHT) / 2;
        var input = addDrawableChild(new TextFieldWidget(textRenderer, width / 2 - 45, top + 46, 90, 20,
                Text.translatable("screen.accesscontrol.room_label")));
        input.setMaxLength(RoomCardItem.MAX_DIGITS);
        input.setTextPredicate(text -> text.isEmpty() || RoomCardItem.validRoom(text));
        input.setText(room);
        voice.init(left + 15, top + 104, 210, this::addDrawableChild);
        save = addDrawableChild(ButtonWidget.builder(Text.translatable("screen.accesscontrol.save"), button -> {
            ClientPlayNetworking.send(new RoomNetworking.SetRoom(config.pos(), config.dimension(), room, voice.selected()));
            close();
        }).dimensions(left + 15, top + PANEL_HEIGHT - 50, 102, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.cancel"), button -> close())
                .dimensions(left + 123, top + PANEL_HEIGHT - 50, 102, 20).build());
        input.setChangedListener(text -> { room = text; save.active = RoomCardItem.validRoom(text); });
        save.active = RoomCardItem.validRoom(room);
        setInitialFocus(input);
    }
    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        int left = width / 2 - 120, top = (height - PANEL_HEIGHT) / 2;
        context.fill(left - 2, top - 2, left + 242, top + PANEL_HEIGHT + 2, GOLD);
        context.fill(left, top, left + 240, top + PANEL_HEIGHT, 0xFF1C1917);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, top + 12, 0xFFF6EEDF);
        context.drawCenteredTextWithShadow(textRenderer, Text.translatable("screen.accesscontrol.room_label"), width / 2, top + 32, 0xFFB9AD9A);
        context.drawCenteredTextWithShadow(textRenderer, Text.translatable("screen.accesscontrol.voice_label"), width / 2, top + 88, 0xFFB9AD9A);
        context.drawCenteredTextWithShadow(textRenderer, Text.translatable("screen.accesscontrol.room_hint"), width / 2, top + PANEL_HEIGHT - 18, GOLD);
        super.render(context, mouseX, mouseY, delta);
    }
    @Override public boolean shouldPause() { return false; }
}
