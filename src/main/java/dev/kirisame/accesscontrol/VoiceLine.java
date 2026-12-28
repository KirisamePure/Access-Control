package dev.kirisame.accesscontrol;

import net.minecraft.sound.SoundEvent;

/** Spoken lines a reader can use when it grants access. Order is the network id; names are saved. */
public enum VoiceLine {
    WELCOME("welcome", "Welcome"), GOODBYE("goodbye", "Goodbye"), ACCESS_ALLOWED("access_allowed", "Access allowed");

    /** Sent to the config screen for devices whose line is fixed. */
    public static final int FIXED = -1;
    public final String id;
    /** Shown untranslated: the clips are English in every language. */
    public final String label;
    VoiceLine(String id, String label) { this.id = id; this.label = label; }

    public SoundEvent sound() {
        return switch (this) {
            case WELCOME -> AccessControl.VOICE_WELCOME;
            case GOODBYE -> AccessControl.VOICE_GOODBYE;
            case ACCESS_ALLOWED -> AccessControl.VOICE_ALLOWED;
        };
    }
    public static boolean valid(int index) { return index >= 0 && index < values().length; }
    public static VoiceLine byId(String id) {
        for (VoiceLine line : values()) if (line.id.equals(id)) return line;
        return WELCOME;
    }
}
