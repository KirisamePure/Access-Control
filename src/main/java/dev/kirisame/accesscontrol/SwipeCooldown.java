package dev.kirisame.accesscontrol;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Per-device, per-player throttle. Keyed by player so that someone spamming a
 * reader cannot lock everybody else out of it. Transient: never saved.
 */
public final class SwipeCooldown {
    private final Map<UUID, Long> readyAt = new HashMap<>();

    /** Returns false while cooling down; ignored attempts do not extend the wait. */
    public boolean tryUse(UUID player, long now) {
        readyAt.values().removeIf(ready -> ready <= now);
        return readyAt.putIfAbsent(player, now + AccessRules.COOLDOWN_TICKS) == null;
    }
    void reset() { readyAt.clear(); }
}
