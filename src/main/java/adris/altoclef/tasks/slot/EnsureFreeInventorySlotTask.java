package adris.altoclef.tasks.slot;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.slots.Slot;
import net.minecraft.screen.slot.SlotActionType;

import java.util.Optional;

public class EnsureFreeInventorySlotTask extends Task {
    @Override
    protected void onStart() {

    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();

        if (!StorageHelper.getItemStackInCursorSlot().isEmpty()) {
            StorageHelper.stowCursor(mod);
            return null;
        }
        if (mod.getItemStorage().hasEmptyInventorySlot()) return null;
        Optional<Slot> garbage = StorageHelper.getGarbageSlot(mod);
        if (garbage.isPresent()) {
            mod.getSlotHandler().clickSlot(garbage.get(), 1, SlotActionType.THROW);
            return null;
        }
        setDebugState("All items are protected.");
        return null;
    }

    @Override
    protected void onStop(Task interruptTask) {

    }

    @Override
    protected boolean isEqual(Task obj) {
        return obj instanceof EnsureFreeInventorySlotTask;
    }

    @Override
    protected String toDebugString() {
        return "Ensuring inventory is free";
    }
}
