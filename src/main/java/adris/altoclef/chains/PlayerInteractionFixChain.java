package adris.altoclef.chains;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.TaskChain;
import adris.altoclef.tasksystem.TaskRunner;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.slots.PlayerSlot;
import adris.altoclef.util.slots.Slot;
import adris.altoclef.util.time.TimerGame;
import kaptainwutax.tungsten.path.movements.Rotation;
import kaptainwutax.tungsten.path.movements.Input;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.DeathScreen;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import java.util.Optional;

public class PlayerInteractionFixChain extends TaskChain {

    /** Cursor stacks kept instead of being dropped after canThrowAwayStack said no. */
    public static volatile int fixKeptCursor;

    private final TimerGame stackHeldTimeout = new TimerGame(1);
    private final TimerGame generalDuctTapeSwapTimeout = new TimerGame(30);
    private final TimerGame shiftDepressTimeout = new TimerGame(10);
    private final TimerGame betterToolTimer = new TimerGame(0);
    /** G71: tool swaps this chain made for a block being broken; a run that reads thousands here
     *  has a second writer of the hand fighting it. Read fixToolSwaps. */
    public static volatile int fixToolSwaps;
    private static long toolSwapLogMs = 0L;
    private final TimerGame mouseMovingButScreenOpenTimeout = new TimerGame(1);
    private ItemStack lastHandStack = null;

    private Screen lastScreen;
    private Rotation lastLookRotation;

    public PlayerInteractionFixChain(TaskRunner runner) {
        super(runner);
    }

    @Override
    protected void onStop() {

    }

    @Override
    public void onInterrupt(TaskChain other) {

    }

    @Override
    protected void onTick() {
    }

    @Override
    public float getPriority() {
        if (!AltoClef.inGame()) return Float.NEGATIVE_INFINITY;

        AltoClef mod = AltoClef.getInstance();

        if (mod.getUserTaskChain().isActive() && betterToolTimer.elapsed()) {
            // Equip the right tool for the job if we're not using one.
            betterToolTimer.reset();
            // ⛔ DO NOT FIGHT TUNGSTEN'S DELIBERATE BRIDGE/PILLAR PLACEMENT FOR THE HAND.
            // While the executor is placing a planned block (isPlacingNow), altoclef's own
            // equipBlockHook has ALREADY put a build block in the hand on purpose. Ripping it back
            // out for a mining tool every tick is a two-authority fight: the operator caught it on a
            // cobblestone-mining clip as "Found better tool in inventory, equipping." spamming while
            // the bot mined bare-handed -- the bot mines AND pillars in its own excavation, so this
            // chain and the place hook alternate the hand at the break/place boundary. Placing wins
            // the hand while it is active; the tool re-equips the moment placing ends and breaking
            // resumes. (Found 2026-09-10 from a live @gamer run the operator was watching.)
            boolean tungstenPlacing =
                    kaptainwutax.tungsten.TungstenModDataContainer.builderOwnsInputs();
            // InventoryBehavior.java:64-66 leaves container slots to the
            // open screen. In shelterU the old break target survived opening
            // a crafting table and kept requesting an axe during grid moves.
            if (mod.getPlayer().currentScreenHandler == mod.getPlayer().playerScreenHandler
                    && mod.getControllerExtras().isBreakingBlock() && !tungstenPlacing) {
                BlockState state = mod.getWorld().getBlockState(mod.getControllerExtras().getBreakingBlockPos());
                Optional<Slot> bestToolSlot = StorageHelper.getBestToolSlot(mod, state);
                Slot currentEquipped = PlayerSlot.getEquipSlot();

                if (bestToolSlot.isPresent()) {
                    Item before = StorageHelper.getItemStackInSlot(currentEquipped).getItem();
                    if (StorageHelper.equipMiningTool(mod, bestToolSlot.get(), state)) {
                        fixToolSwaps++;
                        long now = System.currentTimeMillis();
                        if (now - toolSwapLogMs > 1000L) {
                            toolSwapLogMs = now;
                            Debug.logMessage("Mining tool swap: " + before + " -> "
                                    + mod.getPlayer().getMainHandStack().getItem()
                                    + " slot=" + bestToolSlot.get().getInventorySlot() + " swaps=" + fixToolSwaps);
                        }
                    }
                }
            }
        }

        // Unpress shift (it gets stuck for some reason???)
        if (mod.getInputControls().isHeldDown(Input.SNEAK)) {
            if (shiftDepressTimeout.elapsed()) {
                mod.getInputControls().release(Input.SNEAK);
            }
        } else {
            shiftDepressTimeout.reset();
        }

        // Refresh inventory
        if (generalDuctTapeSwapTimeout.elapsed()) {
            if (!mod.getControllerExtras().isBreakingBlock()) {
                Debug.logMessage("Refreshed inventory...");
                mod.getSlotHandler().refreshInventory();
                generalDuctTapeSwapTimeout.reset();
                return Float.NEGATIVE_INFINITY;
            }
        }

        ItemStack currentStack = StorageHelper.getItemStackInCursorSlot();

        if (currentStack != null && !currentStack.isEmpty()) {
            //noinspection PointlessNullCheck
            if (lastHandStack == null || !ItemStack.areEqual(currentStack, lastHandStack)) {
                // We're holding a new item in our stack!
                stackHeldTimeout.reset();
                lastHandStack = currentStack.copy();
            }
        } else {
            stackHeldTimeout.reset();
            lastHandStack = null;
        }

        // If we have something in our hand for a period of time...
        if (lastHandStack != null && stackHeldTimeout.elapsed()) {
            if (!StorageHelper.stowCursor(mod)) fixKeptCursor++;
            return Float.NEGATIVE_INFINITY;
        }

        if (shouldCloseOpenScreen()) {
            if (StorageHelper.getItemStackInCursorSlot().isEmpty()) StorageHelper.closeScreen();
            else if (!StorageHelper.stowCursor(mod)) fixKeptCursor++;
        }

        return Float.NEGATIVE_INFINITY;
    }

    private boolean shouldCloseOpenScreen() {
        if (!AltoClef.getInstance().getModSettings().shouldCloseScreenWhenLookingOrMining())
            return false;

        // Only check look if we've had the same screen open for a while
        Screen openScreen = MinecraftClient.getInstance().currentScreen;
        if (openScreen != lastScreen) {
            mouseMovingButScreenOpenTimeout.reset();
        }
        // We're in the player screen/a screen we DON'T want to cancel out of
        if (openScreen == null || openScreen instanceof ChatScreen || openScreen instanceof GameMenuScreen || openScreen instanceof DeathScreen) {
            mouseMovingButScreenOpenTimeout.reset();
            return false;
        }
        // Check for rotation change
        Rotation look = LookHelper.getLookRotation();
        if (lastLookRotation != null && mouseMovingButScreenOpenTimeout.elapsed()) {
            Rotation delta = look.subtract(lastLookRotation);
            if (Math.abs(delta.getYaw()) > 0.1f || Math.abs(delta.getPitch()) > 0.1f) {
                lastLookRotation = look;
                return true;
            }
            // do NOT update our last look rotation, just because we want to measure long term rotation.
        } else {
            lastLookRotation = look;
        }
        lastScreen = openScreen;
        return false;
    }

    @Override
    public boolean isActive() {
        return true;
    }

    @Override
    public String getName() {
        return "Hand Stack Fix Chain";
    }
}
