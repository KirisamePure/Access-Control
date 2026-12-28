package dev.kirisame.accesscontrol.client;

import dev.kirisame.accesscontrol.*;
import java.util.*;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.*;
import net.minecraft.text.Text;

public final class BiometricConfigScreen extends Screen {
    private static final int PAGE_SIZE = 4;
    private final BiometricNetworking.OpenConfig config;
    private final Map<UUID, String> candidates = new LinkedHashMap<>();
    private final Map<UUID, String> online = new LinkedHashMap<>();
    private final Set<UUID> selected = new LinkedHashSet<>();
    private final Set<String> selectedTeams = new LinkedHashSet<>();
    private final Set<String> teamCandidates = new LinkedHashSet<>();
    private final String[] rowTeams = new String[PAGE_SIZE];
    private enum Tab { PLAYERS, TEAMS, RULES }
    private Tab tab = Tab.PLAYERS;
    private int clearance;
    private boolean maskBypass;
    private final ButtonWidget[] clearances = new ButtonWidget[5];
    private CheckboxWidget maskBox;
    private final VoicePicker voice;
    private final ButtonWidget[] rows = new ButtonWidget[PAGE_SIZE];
    private final UUID[] rowIds = new UUID[PAGE_SIZE];
    private TextFieldWidget input;
    private ButtonWidget previous;
    private ButtonWidget next;
    private ButtonWidget playersTab;
    private ButtonWidget teamsTab;
    private ButtonWidget rulesTab;
    private ButtonWidget add;
    private int page;
    private Text error = Text.empty();

    public BiometricConfigScreen(BiometricNetworking.OpenConfig config) {
        super(Text.translatable("screen.accesscontrol.biometric_title"));
        this.config = config;
        candidates.putAll(BiometricNetworking.decodeProfiles(config.whitelist()));
        selected.addAll(candidates.keySet());
        online.putAll(BiometricNetworking.decodeProfiles(config.online()));
        candidates.putAll(online);
        selectedTeams.addAll(BiometricWhitelist.parseTeams(config.teams()));
        teamCandidates.addAll(selectedTeams);
        clearance = config.clearance();
        maskBypass = config.maskBypass();
        voice = new VoicePicker(config.voice());
        config.availableTeams().lines().filter(name -> !name.isBlank()).forEach(teamCandidates::add);
    }
    @Override protected void init() {
        int left = width / 2 - 155, top = height / 2 - 117;
        playersTab = addDrawableChild(ButtonWidget.builder(Text.translatable("screen.accesscontrol.players_tab"), b -> switchTab(Tab.PLAYERS))
                .dimensions(left + 12, top + 25, 92, 20).build());
        teamsTab = addDrawableChild(ButtonWidget.builder(Text.translatable("screen.accesscontrol.teams_tab"), b -> switchTab(Tab.TEAMS))
                .dimensions(left + 109, top + 25, 92, 20).build());
        rulesTab = addDrawableChild(ButtonWidget.builder(Text.translatable("screen.accesscontrol.rules_tab"), b -> switchTab(Tab.RULES))
                .dimensions(left + 206, top + 25, 92, 20).build());
        for (int i = 0; i < clearances.length; i++) {
            int level = i;
            clearances[i] = addDrawableChild(ButtonWidget.builder(
                    level == 0 ? Text.translatable("screen.accesscontrol.no_clearance") : Text.literal("L" + level),
                    b -> { clearance = level; refresh(); }).dimensions(left + 12 + i * 58, top + 64, 54, 20).build());
        }
        voice.init(left + 12, top + 116, 286, this::addDrawableChild);
        maskBox = addDrawableChild(CheckboxWidget.builder(Text.translatable("screen.accesscontrol.mask_bypass"), textRenderer)
                .pos(left + 12, top + 148).checked(maskBypass).callback((box, checked) -> maskBypass = checked).build());
        for (int i = 0; i < PAGE_SIZE; i++) {
            int index = i;
            rows[i] = addDrawableChild(ButtonWidget.builder(Text.empty(), button -> {
                error = Text.empty();
                if (tab == Tab.TEAMS) {
                    String name = rowTeams[index];
                    if (selectedTeams.contains(name)) selectedTeams.remove(name);
                    else if (selectedTeams.size() < BiometricWhitelist.MAX_TEAMS) selectedTeams.add(name);
                    else error = Text.translatable("screen.accesscontrol.teams_full");
                } else {
                    UUID id = rowIds[index];
                    if (selected.contains(id)) selected.remove(id);
                    else if (selected.size() < BiometricWhitelist.MAX_PLAYERS) selected.add(id);
                    else error = Text.translatable("screen.accesscontrol.whitelist_full");
                }
                refresh();
            }).dimensions(left + 12, top + 60 + i * 22, 286, 20).build());
        }
        previous = addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> { page--; refresh(); })
                .dimensions(left + 12, top + 152, 30, 18).build());
        next = addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> { page++; refresh(); })
                .dimensions(left + 268, top + 152, 30, 18).build());
        input = addDrawableChild(new TextFieldWidget(textRenderer, left + 12, top + 177, 220, 20,
                Text.translatable("screen.accesscontrol.player_input")));
        input.setMaxLength(36);
        input.setPlaceholder(Text.translatable("screen.accesscontrol.player_input"));
        add = addDrawableChild(ButtonWidget.builder(Text.translatable("screen.accesscontrol.add"), button -> addInput())
                .dimensions(left + 238, top + 177, 60, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.translatable("screen.accesscontrol.save"), button -> {
            ClientPlayNetworking.send(new BiometricNetworking.SetWhitelist(config.pos(), config.dimension(),
                    selected.stream().map(UUID::toString).collect(Collectors.joining("\n")), String.join("\n", selectedTeams),
                    clearance, maskBypass, voice.selected()));
            close();
        }).dimensions(left + 12, top + 202, 139, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.cancel"), button -> close())
                .dimensions(left + 159, top + 202, 139, 20).build());
        refresh();
    }
    private void addInput() {
        String value = input.getText().trim();
        if (tab == Tab.TEAMS) {
            if (!teamCandidates.contains(value)) { error = Text.translatable("screen.accesscontrol.invalid_team"); return; }
            if (selectedTeams.size() >= BiometricWhitelist.MAX_TEAMS && !selectedTeams.contains(value)) {
                error = Text.translatable("screen.accesscontrol.teams_full"); return;
            }
            selectedTeams.add(value);
            input.setText("");
            error = Text.empty();
            page = new ArrayList<>(teamCandidates).indexOf(value) / PAGE_SIZE;
            refresh();
            return;
        }
        UUID id = online.entrySet().stream().filter(e -> e.getValue().equalsIgnoreCase(value))
                .map(Map.Entry::getKey).findFirst().orElse(null);
        if (id == null) {
            try {
                var parsed = BiometricWhitelist.parse(value);
                if (parsed.size() != 1) throw new IllegalArgumentException();
                id = parsed.iterator().next();
            } catch (IllegalArgumentException exception) {
                error = Text.translatable("screen.accesscontrol.invalid_player"); return;
            }
        }
        if (selected.size() >= BiometricWhitelist.MAX_PLAYERS && !selected.contains(id)) {
            error = Text.translatable("screen.accesscontrol.whitelist_full"); return;
        }
        candidates.putIfAbsent(id, id.toString());
        selected.add(id);
        input.setText("");
        error = Text.empty();
        page = new ArrayList<>(candidates.keySet()).indexOf(id) / PAGE_SIZE;
        refresh();
    }
    private void switchTab(Tab next) {
        tab = next;
        page = 0;
        error = Text.empty();
        input.setText("");
        refresh();
    }
    private void refresh() {
        boolean teamTab = tab == Tab.TEAMS, lists = tab != Tab.RULES;
        var entries = new ArrayList<>(candidates.entrySet());
        var names = new ArrayList<>(teamCandidates);
        int count = teamTab ? names.size() : entries.size();
        page = Math.max(0, Math.min(page, Math.max(0, (count - 1) / PAGE_SIZE)));
        playersTab.active = tab != Tab.PLAYERS;
        teamsTab.active = tab != Tab.TEAMS;
        rulesTab.active = tab != Tab.RULES;
        input.visible = add.visible = previous.visible = next.visible = lists;
        maskBox.visible = !lists;
        voice.setVisible(!lists);
        for (int i = 0; i < clearances.length; i++) {
            clearances[i].visible = !lists;
            clearances[i].active = clearance != i;
        }
        input.setMaxLength(teamTab ? 64 : 36);
        input.setPlaceholder(Text.translatable(teamTab ? "screen.accesscontrol.team_input" : "screen.accesscontrol.player_input"));
        for (int i = 0; i < PAGE_SIZE; i++) {
            int index = page * PAGE_SIZE + i;
            rows[i].visible = lists && index < count;
            if (rows[i].visible) {
                if (teamTab) {
                    String name = names.get(index);
                    rowTeams[i] = name;
                    rows[i].setMessage(Text.literal((selectedTeams.contains(name) ? "[+] " : "[ ] ") + name));
                } else {
                    var entry = entries.get(index);
                    rowIds[i] = entry.getKey();
                    rows[i].setMessage(Text.literal((selected.contains(entry.getKey()) ? "[+] " : "[ ] ") + entry.getValue()));
                }
            }
        }
        previous.active = page > 0;
        next.active = (page + 1) * PAGE_SIZE < count;
    }
    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        int left = width / 2 - 155, top = height / 2 - 117;
        context.fill(left - 2, top - 2, left + 312, top + 234, 0xFF59E0CA);
        context.fill(left, top, left + 310, top + 232, 0xFF111C27);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, top + 9, 0xFFE5F7FF);
        if (tab == Tab.RULES) {
            context.drawTextWithShadow(textRenderer, Text.translatable("screen.accesscontrol.clearance_label"), left + 12, top + 52, 0xFFA9C0CE);
            context.drawTextWithShadow(textRenderer, clearance == 0 ? Text.translatable("screen.accesscontrol.clearance_none")
                    : Text.translatable("screen.accesscontrol.clearance_rule", clearance), left + 12, top + 88, 0xFF67E2CD);
            context.drawTextWithShadow(textRenderer, Text.translatable("screen.accesscontrol.voice_label"), left + 12, top + 104, 0xFFA9C0CE);
            context.drawTextWithShadow(textRenderer, Text.translatable("screen.accesscontrol.mask_hint"), left + 12, top + 170, 0xFFA9C0CE);
            super.render(context, mouseX, mouseY, delta);
            return;
        }
        boolean teamTab = tab == Tab.TEAMS;
        context.drawCenteredTextWithShadow(textRenderer, Text.translatable(teamTab ? "screen.accesscontrol.teams_count" : "screen.accesscontrol.whitelist_count",
                teamTab ? selectedTeams.size() : selected.size()), width / 2, top + 48, 0xFF67E2CD);
        context.drawCenteredTextWithShadow(textRenderer, error.getString().isEmpty() ? Text.literal((page + 1) + " / "
                + Math.max(1, ((teamTab ? teamCandidates.size() : candidates.size()) + PAGE_SIZE - 1) / PAGE_SIZE)) : error, width / 2, top + 158, 0xFFFFCE79);
        super.render(context, mouseX, mouseY, delta);
    }
    @Override public boolean shouldPause() { return false; }
}
