package adris.altoclef.tasks.slot;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.ITaskUsesCraftingGrid;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.slots.CraftingTableSlot;
import adris.altoclef.util.slots.PlayerSlot;
import adris.altoclef.util.slots.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.SlotActionType;

import java.util.Optional;

public class ReceiveCraftingOutputSlotTask extends Task implements ITaskUsesCraftingGrid {

    private final int _toTake;
    private final Slot _slot;

    public ReceiveCraftingOutputSlotTask(Slot slot, int toTake) {
        _slot = slot;
        _toTake = toTake;
    }

    public ReceiveCraftingOutputSlotTask(Slot slot, boolean all) {
        this(slot, all ? Integer.MAX_VALUE : 1);
    }

    // How many multiples of the current crafting recipe can we craft?
    private static int getCraftMultipleCount(AltoClef mod) {
        int minNonZero = Integer.MAX_VALUE;
        boolean found = false;
        for (Slot check : (StorageHelper.isBigCraftingOpen() ? CraftingTableSlot.INPUT_SLOTS : PlayerSlot.CRAFT_INPUT_SLOTS)) {
            ItemStack stack = StorageHelper.getItemStackInSlot(check);
            if (!stack.isEmpty()) {
                minNonZero = Math.min(stack.getCount(), minNonZero);
                found = true;
            }
        }
        if (!found)
            return 0;
        return minNonZero;
    }

    /** A cell of the player's own pack (not the grid) that the result may be put into. */
    private static boolean canHold(AltoClef mod, Slot slot, ItemStack result) {
        var player = mod.getPlayer();
        var handler = player.currentScreenHandler;
        int index = slot.getWindowSlot();
        if (index < 0 || index >= handler.slots.size()) return false;
        var cell = handler.getSlot(index);
        return cell.inventory == player.getInventory() && cell.canTakeItems(player)
                && cell.canInsert(result) && result.getCount() <= cell.getMaxItemCount(result);
    }

    @Override
    protected void onStart() {

    }

    @Override
    protected Task onTick() {
        ItemStack inOutput = StorageHelper.getItemStackInSlot(_slot).copy();
        if (inOutput.isEmpty()) return null;
        if (!StorageHelper.getItemStackInCursorSlot().isEmpty()) {
            return new EnsureFreeCursorSlotTask();
        }

        AltoClef mod = AltoClef.getInstance();

        // Baritone InventoryBehavior.java:94-130 chooses the destination
        // before the swap and performs one move at a time. In latchA the
        // last slot held two spare sticks. Taking the pick on the cursor
        // let the parent close the table before the pick had a destination.
        // Quick move may split the output across several compatible stacks.
        int room = 0;
        for (Slot slot : mod.getItemStorage().getSlotsThatCanFitInPlayerInventory(inOutput, true)) {
            ItemStack stack = StorageHelper.getItemStackInSlot(slot);
            room += stack.isEmpty() ? inOutput.getMaxCount() : stack.getMaxCount() - stack.getCount();
        }
        if (room < inOutput.getCount()) {
            // Never open a free slot here. Junk thrown in a one-wide tunnel lands at our own
            // feet, and the next piece lying there takes the slot before the result does:
            // post52-b1 stood ten minutes over one crafting table, throwing granite, gravel and
            // cobblestone in turn. Baritone InventoryBehavior.java:94-130 swaps two stacks and
            // never empties a slot either. The result goes to the cursor and straight into the
            // junk stack's place; the junk is then on the cursor and the pack is still full, so
            // what is thrown stays thrown. Both clicks go out in one tick: a result left on the
            // cursor would be dropped by whoever closes the screen next.
            Optional<Slot> junk = StorageHelper.getGarbageSlot(mod).filter(s -> canHold(mod, s, inOutput));
            if (junk.isPresent()) {
                if (!mod.getSlotHandler().canDoSlotAction()) return null;
                setDebugState("Swapping junk for the crafting result");
                mod.getSlotHandler().forceAllowNextSlotAction();
                mod.getSlotHandler().clickSlot(_slot, 0, SlotActionType.PICKUP);
                if (ItemStack.areItemsEqual(StorageHelper.getItemStackInCursorSlot(), inOutput)) {
                    mod.getSlotHandler().forceAllowNextSlotAction();
                    mod.getSlotHandler().clickSlot(junk.get(), 0, SlotActionType.PICKUP);
                }
                return null;
            }
            setDebugState("Making room for the crafting result");
            return new EnsureFreeInventorySlotTask();
        }

        int craftCount = inOutput.getCount() * getCraftMultipleCount(mod);
        int weWantToAddToInventory = _toTake - mod.getItemStorage().getItemCountInventoryOnly(inOutput.getItem());
        if (weWantToAddToInventory >= craftCount && room >= craftCount) {
            setDebugState("Quick moving output");
            mod.getSlotHandler().clickSlot(_slot, 0, SlotActionType.QUICK_MOVE);
            return null;
        }
        setDebugState("Picking up output");
        mod.getSlotHandler().clickSlot(_slot, 0, SlotActionType.PICKUP);
        return null;
    }

    @Override
    protected void onStop(Task interruptTask) {
    }

    @Override
    protected boolean isEqual(Task other) {
        if (other instanceof ReceiveCraftingOutputSlotTask task) {
            return task._slot.equals(_slot) && task._toTake == _toTake;
        }
        return false;
    }

    @Override
    protected String toDebugString() {
        return "Receiving output";
    }
}
