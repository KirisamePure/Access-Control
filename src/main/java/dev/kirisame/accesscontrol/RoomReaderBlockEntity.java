package dev.kirisame.accesscontrol;

import net.minecraft.block.BlockState;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.util.math.BlockPos;

public final class RoomReaderBlockEntity extends ReaderBlockEntity {
    private String room = "";
    public RoomReaderBlockEntity(BlockPos pos, BlockState state) { super(AccessControl.ROOM_ENTITY, pos, state); }
    public String room() { return room; }
    public void setRoom(String number) {
        if (!RoomCardItem.validRoom(number)) throw new IllegalArgumentException("Invalid room number");
        room = number;
        markDirty();
    }
    @Override protected void readData(ReadView view) {
        super.readData(view);
        String saved = view.getString("room", "");
        room = RoomCardItem.validRoom(saved) ? saved : "";
    }
    @Override protected void writeData(WriteView view) {
        super.writeData(view);
        if (!room.isEmpty()) view.putString("room", room);
    }
}
