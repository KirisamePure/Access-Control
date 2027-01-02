package dev.kirisame.accesscontrol;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

/**
 * Blank until bound. The room lives in a data component, so cards for different rooms
 * (and blank ones) never stack, and renaming a card in an anvil changes nothing.
 */
public final class RoomCardItem extends Item {
    public static final int MAX_DIGITS = 5;
    public RoomCardItem(Settings settings) { super(settings.maxCount(16)); }

    /** Digits exactly as typed: 7 and 007 are different rooms. */
    public static boolean validRoom(String room) {
        return !room.isEmpty() && room.length() <= MAX_DIGITS && room.chars().allMatch(c -> c >= '0' && c <= '9');
    }
    /** The bound room, or an empty string for a blank card. */
    public static String room(ItemStack stack) { return stack.getOrDefault(AccessControl.ROOM, ""); }
    public static ItemStack bound(String room) {
        ItemStack stack = new ItemStack(AccessControl.ROOM_CARD);
        stack.set(AccessControl.ROOM, room);
        return stack;
    }
    /** An unconfigured reader has no room, so nothing matches it, blank cards included. */
    public static boolean opens(ItemStack stack, String room) {
        return !room.isEmpty() && stack.isOf(AccessControl.ROOM_CARD) && room(stack).equals(room);
    }
    @Override public Text getName(ItemStack stack) {
        String room = room(stack);
        return room.isEmpty() ? super.getName(stack) : Text.translatable("item.accesscontrol.room_card.bound", room);
    }
}
