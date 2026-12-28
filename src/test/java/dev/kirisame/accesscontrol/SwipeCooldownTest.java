package dev.kirisame.accesscontrol;

import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SwipeCooldownTest {
    @Test void spammingIsIgnoredWithoutExtendingTheWait() {
        var cooldown = new SwipeCooldown();
        UUID player = UUID.randomUUID();
        assertTrue(cooldown.tryUse(player, 100));
        for (int t = 100; t < 100 + AccessRules.COOLDOWN_TICKS; t++) assertFalse(cooldown.tryUse(player, t));
        assertTrue(cooldown.tryUse(player, 100 + AccessRules.COOLDOWN_TICKS));
    }
    @Test void onePlayerCannotBlockAnother() {
        var cooldown = new SwipeCooldown();
        assertTrue(cooldown.tryUse(UUID.randomUUID(), 0));
        assertTrue(cooldown.tryUse(UUID.randomUUID(), 0));
    }
    @Test void doorClosesBeforeTheSamePlayerCanRenewIt() {
        assertTrue(AccessRules.COOLDOWN_TICKS > AccessRules.PULSE_TICKS);
    }
}
