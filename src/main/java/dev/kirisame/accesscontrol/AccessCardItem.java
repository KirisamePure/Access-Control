package dev.kirisame.accesscontrol;

import net.minecraft.item.Item;

public final class AccessCardItem extends Item {
    private final int level;
    private final boolean master;

    public AccessCardItem(int level, boolean master, Settings settings) {
        super(settings.maxCount(1));
        if (!AccessRules.validLevel(level)) throw new IllegalArgumentException("Card level must be 1–4");
        this.level = level;
        this.master = master;
    }

    public int level() { return level; }
    public boolean isMaster() { return master; }
    /** The master card opens every device, whatever its configuration. */
    public boolean grants(int requiredLevel) { return master || AccessRules.grants(level, requiredLevel); }
}
