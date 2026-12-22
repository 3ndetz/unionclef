package adris.altoclef.tasks.container;

import adris.altoclef.AltoClef;
import adris.altoclef.multiversion.recipemanager.WrappedRecipeEntry;
import adris.altoclef.tasks.CraftGenericManuallyTask;
import adris.altoclef.tasks.CraftGenericWithRecipeBooksTask;
import adris.altoclef.tasks.CraftInInventoryTask;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.resources.CollectRecipeCataloguedResourcesTask;
import adris.altoclef.tasks.slot.MoveInaccessibleItemToInventoryTask;
import adris.altoclef.tasks.slot.ReceiveCraftingOutputSlotTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.JankCraftingRecipeMapping;
import adris.altoclef.util.RecipeTarget;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.slots.PlayerSlot;
import adris.altoclef.util.slots.Slot;
import adris.altoclef.util.slots.CraftingTableSlot;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.util.math.BlockPos;

import java.util.*;

/**
 * Crafts an item in a crafting table, obtaining and placing the table down if none was found.
 */
public class CraftInTableTask extends ResourceTask {

    /**
     * Scanner lookups for a crafting table: asked / found, and the last distance. Read as tbl.
     *
     * <p>Declared here rather than on DoCraftInTableTask, which does the incrementing, because that
     * class is package-private and the py4j bridge lives outside the package. Same package, so the
     * writes still resolve.
     */
    public static volatile int tblAsked, tblFound, tblLastDist, tblLocal;

    /** A single log supplies the four planks of a new crafting table. */
    public static boolean hasTableMaterials(AltoClef mod) {
        var inv = mod.getItemStorage();
        return inv.getItemCountInventoryOnly(ItemHelper.PLANKS) >= 4
                || inv.getItemCountInventoryOnly(ItemHelper.LOG) > 0;
    }

    /** Whether the pack covers a table and the requested handles at this site. */
    public static boolean canCraftWithSticksHere(AltoClef mod, int sticks) {
        return (hasAccessibleTable(mod) || DoCraftInTableTask.hasTableSite(mod))
                && missingLogsForSticks(mod, sticks) == 0;
    }

    private static boolean hasAccessibleTable(AltoClef mod) {
        return mod.getBlockScanner().anyFound(
                p -> p.isWithinDistance(mod.getPlayer().getPos(), mod.getPlayer().getBlockInteractionRange())
                        && WorldHelper.canReach(p), Blocks.CRAFTING_TABLE);
    }

    /** Extra logs needed for the sticks and a table, independent of placement space. */
    public static int missingLogsForSticks(AltoClef mod, int sticks) {
        var inv = mod.getItemStorage();
        // Count input slots as well as the pack. Putting a stem in the grid
        // has not yet consumed it, and its planks are still unclaimed.
        int missing = Math.max(0, sticks - inv.getItemCount(Items.STICK));
        int wood = 2 * ((missing + 3) / 4);
        if (!inv.hasItem(Items.CRAFTING_TABLE) && !hasAccessibleTable(mod)) wood += 4;
        int planks = inv.getItemCount(ItemHelper.PLANKS) + 4 * inv.getItemCount(ItemHelper.LOG);
        return (Math.max(0, wood - planks) + 3) / 4;
    }

    static boolean isTableMaterial(Item item) {
        return org.apache.commons.lang3.ArrayUtils.contains(ItemHelper.PLANKS, item)
                || org.apache.commons.lang3.ArrayUtils.contains(ItemHelper.LOG, item);
    }

    private final RecipeTarget[] targets;

    private final DoCraftInTableTask craftTask;

    public CraftInTableTask(RecipeTarget[] targets) {
        super(extractItemTargets(targets));
        this.targets = targets;
        craftTask = new DoCraftInTableTask(this.targets);
    }

    public CraftInTableTask(RecipeTarget target, boolean collect, boolean ignoreUncataloguedSlots) {
        super(new ItemTarget(target.getOutputItem(), target.getTargetCount()));
        targets = new RecipeTarget[]{target};
        craftTask = new DoCraftInTableTask(targets, collect, ignoreUncataloguedSlots);
    }

    public CraftInTableTask(RecipeTarget target) {
        this(target, true, true);
    }

    /**
     * Extracts item targets from recipe targets.
     *
     * @param recipeTargets The array of recipe targets.
     * @return The array of item targets.
     */
    private static ItemTarget[] extractItemTargets(RecipeTarget[] recipeTargets) {
        // Use Java streams to map each recipe target to a new item target
        return Arrays.stream(recipeTargets)
                .map(t -> new ItemTarget(t.getOutputItem(), t.getTargetCount()))
                .toArray(ItemTarget[]::new);
    }

    /**
     * Determines whether the player should avoid picking up items.
     *
     * @param mod The AltoClef mod instance.
     * @return true if the player should avoid picking up items, false otherwise.
     */
    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    /**
     * Called when the resource starts.
     *
     * @param mod The AltoClef mod instance.
     */
    @Override
    protected void onResourceStart(AltoClef mod) {

    }

    /**
     * This method is called on each tick of the resource manager.
     * It returns the task that should be executed on each tick.
     *
     * @param mod The instance of the AltoClef mod.
     * @return The task to be executed on each tick.
     */
    @Override
    protected Task onResourceTick(AltoClef mod) {
        return craftTask;
    }

    /**
     * Override method called when the resource stops.
     *
     * @param mod           The AltoClef mod.
     * @param interruptTask The interrupt task.
     */
    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
        // A parent can stop us on the very tick the output arrives.
        // Leave the screen to the child that actually used the table.
        // Task.stop also stops that child, including on an interruption.
    }

    /**
     * Checks if the given ResourceTask is equal to this CraftInTableTask.
     *
     * @param other The ResourceTask to compare with.
     * @return true if the ResourceTask is a CraftInTableTask and its craftTask is equal to this task's craftTask, false otherwise.
     */
    @Override
    protected boolean isEqualResource(ResourceTask other) {
        // Check if the other task is an instance of CraftInTableTask
        if (other instanceof CraftInTableTask task) {
            // Compare the craftTask of the two tasks
            return craftTask.isEqual(task.craftTask);
        }
        // The other task is not a CraftInTableTask, return false
        return false;
    }

    /**
     * ⛔ A CRAFT TASK CRAFTS; IT DOES NOT DIG ACROSS THE WORLD FOR A DROPPED COPY (G93, 2026-09-18).
     * ResourceTask's pickup-before-craft returns a PickupDroppedItemTask for ANY drop of the target
     * while getPickupRange() allows it, and the default is getResourcePickupRange() == -1, i.e.
     * UNLIMITED -- range < 0 in ResourceTask.onTick is always true. The third 60-minute run spent
     * its first seven minutes chasing a wooden_pickaxe DROP a previous life left ten blocks
     * underground ("Getting to drop item.minecraft.wooden_pickaxe at 1236,56,-1406 (dig/build
     * allowed)"), digging down for it, while spruce to craft one stood across the lake. Its sibling
     * CraftInInventoryTask already returns 0 here (craft, do not scavenge); CraftInTableTask simply
     * never got the same override. Matching it: a table craft does not chase a dropped copy -- it
     * has, or gathers, the materials and makes one. (A drop still gets picked up by the ordinary
     * PickupDroppedItemTask paths when THAT is the goal; this only stops a CRAFT from detouring.)
     */
    @Override
    protected double getPickupRange(AltoClef mod) {
        return 0;
    }

    /**
     * Returns the debug string name of the craft task.
     * If the craft task is not null, it calls the toDebugString() method of the craft task and returns the result.
     * Otherwise, it returns null.
     *
     * @return the debug string name of the craft task, or null if the craft task is null.
     */
    @Override
    protected String toDebugStringName() {
        return (craftTask != null) ? craftTask.toDebugString() : null;
    }

    /**
     * Returns a copy of the recipe targets.
     *
     * @return The recipe targets.
     */
    public RecipeTarget[] getRecipeTargets() {
        return Arrays.copyOf(targets, targets.length);
    }
}


class DoCraftInTableTask extends DoStuffInContainerTask {

    private final RecipeTarget[] _targets;
    private final boolean usesWood;
    private final boolean usesTable;

    private final boolean _collect;

    private final CollectRecipeCataloguedResourcesTask _collectTask;
    private RecipeTarget requestedRecipe;
    private int _craftCount;

    public DoCraftInTableTask(RecipeTarget[] targets, boolean collect, boolean ignoreUncataloguedSlots) {
        super(Blocks.CRAFTING_TABLE, new ItemTarget("crafting_table"));
        _collectTask = new CollectRecipeCataloguedResourcesTask(false, targets);
        _targets = targets;
        Item[] materials = getMaterialsArray();
        usesWood = Arrays.stream(materials).anyMatch(CraftInTableTask::isTableMaterial);
        usesTable = Arrays.asList(materials).contains(Items.CRAFTING_TABLE);
        _collect = collect;
    }

    public DoCraftInTableTask(RecipeTarget[] targets) {
        this(targets, true, false);
    }

    /**
     * Override method called when the mod starts.
     * Refactored to handle item management and screen closing.
     * Resets the collect task.
     */
    @Override
    protected void onStart() {
        super.onStart();
        AltoClef mod = AltoClef.getInstance();
        // Save the current behaviour and craft count
        mod.getBehaviour().push();
        _craftCount = 0;

        // InventoryBehavior.java:108-130 performs one operation before
        // inspecting inventory again. A swap can change the cursor.
        if (!StorageHelper.getItemStackInCursorSlot().isEmpty()) {
            StorageHelper.stowCursor(mod);
        } else if (!StorageHelper.isBigCraftingOpen()) {
            StorageHelper.closeScreen();
        }

        // Reset the collect task
        _collectTask.reset();

        // Add protected items to the behaviour
        mod.getBehaviour().addProtectedItems(getMaterialsArray());
    }

    /**
     * This method is called when the task is interrupted or stopped.
     * It performs the necessary actions to handle the interruption or stopping of the task.
     *
     * @param interruptTask The task that caused the interruption, or null if the task was stopped manually.
     */
    @Override
    protected void onStop(Task interruptTask) {
        AltoClef mod = AltoClef.getInstance();
        try {
            // Baritone GetToBlockProcess.java:218-220 hands navigation
            // to the open container. MixinMinecraft.java:183-189 lets
            // pathing see input through it. Here the table has to give
            // control back before walking. In firmA a full pack left
            // the empty grid open for 452.7 s after the pick was made.
            if (StorageHelper.isBigCraftingOpen()) {
                // One cursor transaction only. Vanilla returns remaining
                // inputs when closing. Never repeat the stale clicks in
                // the outer task or click outside a different screen.
                if (!StorageHelper.getItemStackInCursorSlot().isEmpty()) {
                    StorageHelper.stowCursor(mod);
                }
                StorageHelper.closeScreen();
            }
        } finally {
            super.onStop(interruptTask);
            mod.getBehaviour().pop();
        }
    }

    /**
     * This method is called periodically to perform crafting-related tasks.
     *
     * @return The next task to execute.
     */
    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();

        // Avoid breaking crafting tables
        List<BlockPos> craftingTablePositions = mod.getBlockScanner().getKnownLocations(Blocks.CRAFTING_TABLE);
        for (BlockPos craftingTablePos : craftingTablePositions) {
            mod.getBehaviour().avoidBlockBreaking(craftingTablePos);
        }

        // Check if the player inventory is open and the cursor slot is empty
        if (StorageHelper.isPlayerInventoryOpen() && StorageHelper.getItemStackInCursorSlot().isEmpty()) {
            // Get the item in the craft output slot
            Item outputItem = StorageHelper.getItemStackInSlot(PlayerSlot.CRAFT_OUTPUT_SLOT).getItem();
            // Check if the output item matches any of the targets and the target count is not reached
            for (RecipeTarget target : _targets) {
                if (target.getOutputItem() == outputItem && mod.getItemStorage().getItemCount(target.getOutputItem()) < target.getTargetCount()) {
                    return new ReceiveCraftingOutputSlotTask(PlayerSlot.CRAFT_OUTPUT_SLOT, target.getTargetCount());
                }
            }
        }

        // GetToBlockProcess.java:218-220 ends navigation when the GUI
        // opens. An open table owns the input until its transaction ends.
        // shelterT timed out with a cobblestone in the grid, then tried
        // to mine through the GUI for the rest of the run.
        if (!isContainerOpen(mod)) {
            requestedRecipe = null;
        } else {
            ItemStack output = StorageHelper.getItemStackInSlot(CraftingTableSlot.OUTPUT_SLOT);
            for (RecipeTarget target : _targets) {
                if (!output.isEmpty() && output.getItem() == target.getOutputItem()
                        && mod.getItemStorage().getItemCount(target.getOutputItem()) < target.getTargetCount()) {
                    requestedRecipe = null;
                    return new ReceiveCraftingOutputSlotTask(CraftingTableSlot.OUTPUT_SLOT, target.getTargetCount());
                }
            }
        }

        // Check if we need to collect items and the collect task is not finished
        if (_collect && !_collectTask.isFinished() && !StorageHelper.hasRecipeMaterialsOrTarget(mod, _targets)) {
            return _collectTask;
        }

        // Check if there is any inaccessible item in the recipes and move it to the inventory
        if (!thisOrChildSatisfies(task -> task instanceof CraftInInventoryTask)) {
            for (RecipeTarget target : _targets) {
                for (int slot = 0; slot < target.getRecipe().getSlotCount(); ++slot) {
                    ItemTarget toCheck = target.getRecipe().getSlot(slot);
                    if (StorageHelper.isItemInaccessibleToContainer(mod, toCheck)) {
                        return new MoveInaccessibleItemToInventoryTask(toCheck);
                    }
                }
            }
        }

        // Call the parent method
        return super.onTick();
    }

    /**
     * Checks if the given DoStuffInContainerTask is equal to this task.
     *
     * @param other The other DoStuffInContainerTask to compare.
     * @return True if the tasks are equal, False otherwise.
     */
    @Override
    protected boolean isSubTaskEqual(DoStuffInContainerTask other) {
        // Check if the other task is an instance of DoCraftInTableTask
        if (other instanceof DoCraftInTableTask task) {
            // Compare the targets arrays of the two tasks
            return Arrays.equals(task._targets, _targets);
        }
        // The other task is not an instance of DoCraftInTableTask, so they are not equal
        return false;
    }

    /**
     * Checks if the container is open.
     *
     * @param mod The AltoClef mod instance.
     * @return True if the container is open, false otherwise.
     */
    @Override
    protected boolean isContainerOpen(AltoClef mod) {
        return mod.getPlayer().currentScreenHandler instanceof CraftingScreenHandler;
    }

    /**
     * Executes the container subtask.
     *
     * @param mod The AltoClef mod instance.
     * @return The subtask to be executed.
     */
    @Override
    protected Task containerSubTask(AltoClef mod) {
        // Iterate through each target recipe
        for (RecipeTarget target : _targets) {
            // Check if the output item count meets the target count
            if (mod.getItemStorage().getItemCount(target.getOutputItem()) >= target.getTargetCount()) {
                continue;
            }

            // Get the recipe to send based on the target recipe and output item
            Optional<WrappedRecipeEntry> recipeToSend = JankCraftingRecipeMapping.getMinecraftMappedRecipe(target.getRecipe(), target.getOutputItem());

            // Get the client player entity
            ClientPlayerEntity player = MinecraftClient.getInstance().player;

            // If crafting book is enabled, the recipe to send exists, and the player has the recipe in their recipe book, return a CraftGenericWithRecipeBooksTask
            //#if MC < 12111
            if (mod.getModSettings().shouldUseCraftingBookToCraft() && recipeToSend.isPresent()) {
                assert player != null;
                if (player.getRecipeBook().contains(recipeToSend.get().id())) {
                    return new CraftGenericWithRecipeBooksTask(target);
                }
            }
            //#else
            //$$ // Same algorithm CraftGenericWithRecipeBooksTask already proved correct for the
            //$$ // 2x2 inventory-grid case, adapted for the fact that -- unlike that task, called
            //$$ // standalone with no screen open -- this method only ever runs once
            //$$ // DoStuffInContainerTask has already opened the crafting TABLE
            //$$ // (isContainerOpen() gates every call here). Opening InventoryScreen the way that
            //$$ // task does would replace the already-open CraftingScreenHandler with the small
            //$$ // 2x2 grid and desync isContainerOpen() on the very next tick -- so this sends
            //$$ // clickRecipe against the screen that is ALREADY open instead of opening one.
            //$$ // Never repopulate the grid in the middle of a manual slot move.
            //$$ // Give the book one request per recipe, then complete partial
            //$$ // input with the regular slot mover if no output appeared.
            //$$ boolean emptyGrid = StorageHelper.getItemStackInCursorSlot().isEmpty();
            //$$ for (Slot slot : CraftingTableSlot.INPUT_SLOTS) {
            //$$     if (!StorageHelper.getItemStackInSlot(slot).isEmpty()) emptyGrid = false;
            //$$ }
            //$$ if (emptyGrid && requestedRecipe != target
            //$$         && mod.getModSettings().shouldUseCraftingBookToCraft() && player != null
            //$$         && mod.getWorld() != null && mod.getSlotHandler().canDoSlotAction()) {
            //$$     net.minecraft.util.context.ContextParameterMap ctx =
            //$$             net.minecraft.recipe.display.SlotDisplayContexts.createParameters(mod.getWorld());
            //$$     net.minecraft.recipe.RecipeFinder finder = new net.minecraft.recipe.RecipeFinder();
            //$$     for (int i = 0; i < player.getInventory().size(); i++) {
            //$$         finder.addInputIfUsable(player.getInventory().getStack(i));
            //$$     }
            //$$     for (net.minecraft.client.gui.screen.recipebook.RecipeResultCollection col
            //$$             : player.getRecipeBook().getOrderedResults()) {
            //$$         col.populateRecipes(finder, e -> true);
            //$$         for (net.minecraft.recipe.RecipeDisplayEntry entry : col.getAllRecipes()) {
            //$$             for (ItemStack shown : entry.getStacks(ctx)) {
            //$$                 if (shown.getItem() == target.getOutputItem() && col.isCraftable(entry.id())) {
            //$$                     requestedRecipe = target;
            //$$                     mod.getController().clickRecipe(
            //$$                             player.currentScreenHandler.syncId, entry.id(), true);
            //$$                     mod.getSlotHandler().registerSlotAction();
            //$$                     return null;
            //$$                 }
            //$$             }
            //$$         }
            //$$     }
            //$$ }
            //#endif

            // Return a CraftGenericManuallyTask by default
            return new CraftGenericManuallyTask(target);
        }

        return null;
    }

    /**
     * Checks if the specified mod is finished.
     *
     * @return True if the mod is finished, false otherwise.
     */
    @Override
    public boolean isFinished() {
        // Check if the craft count is greater than or equal to the number of targets
        return _craftCount >= _targets.length;
    }

    /**
     * Returns the cost to make a new AltoClef mod.
     *
     * @param mod The AltoClef mod instance.
     * @return The cost to make a new AltoClef mod.
     */
    @Override
    protected double getCostToMakeNew(AltoClef mod) {
        // Get the nearest crafting table.
        Optional<BlockPos> closestCraftingTable = mod.getBlockScanner().getNearestBlock(Blocks.CRAFTING_TABLE);
        // THE DECISION THAT craft_at_distant_table TURNS ON, AND IT WAS NEVER MEASURED.
        // If the scanner does not KNOW about a table, this returns a finite cost and the bot sets
        // out to CRAFT one -- and that course hands it three planks and two sticks on purpose, one
        // plank short of a table, so it can never finish and ends up wandering. That matches the
        // failure exactly: the bot stopped 19.7 blocks from a table it had 300 seconds to reach.
        // Whether the scanner sees a table 28 blocks away is therefore the whole question, and it
        // has been an assumption until now.
        CraftInTableTask.tblAsked++;
        if (closestCraftingTable.isPresent()) {
            CraftInTableTask.tblFound++;
            CraftInTableTask.tblLastDist = (int) Math.round(Math.sqrt(
                    closestCraftingTable.get().getSquaredDistance(mod.getPlayer().getPos())));
        }

        // A known table is preferable when the recipe needs the wood.
        // On campRaw the furnace needed only stone. Walking 37 blocks for
        // a table cost a minute of failed routes along the lava shore.
        if (closestCraftingTable.isPresent() && closestCraftingTable.get().isWithinDistance(mod.getPlayer().getPos(), 40)) {
            boolean spare = !usesTable && (mod.getItemStorage().hasItem(Items.CRAFTING_TABLE)
                    || (!usesWood && CraftInTableTask.hasTableMaterials(mod)));
            if (!spare || closestCraftingTable.get().isWithinDistance(mod.getPlayer().getPos(),
                    2 * mod.getPlayer().getBlockInteractionRange()) || !hasTableSite(mod)) {
                return Double.POSITIVE_INFINITY;
            }
            CraftInTableTask.tblLocal++;
            return 10;
        }
        return CraftInTableTask.hasTableMaterials(mod) ? 10 : 100;
    }

    // BuilderProcess.java:492-515 checks support and entity overlap before
    // choosing to place. Do not commit to a new station on a narrow bridge.
    static boolean hasTableSite(AltoClef mod) {
        if (!mod.getPlayer().isOnGround()) return false;
        BlockPos feet = mod.getPlayer().getBlockPos();
        for (var side : net.minecraft.util.math.Direction.Type.HORIZONTAL) {
            BlockPos site = feet.offset(side);
            if (mod.getWorld().getBlockState(site).isReplaceable()
                    && WorldHelper.canPlaceAgainst(site.down()) && WorldHelper.canPlace(site)
                    && !WorldHelper.wouldIntersectAnEntity(site, Blocks.CRAFTING_TABLE))
                return true;
        }
        return false;
    }

    /**
     * Returns an array of materials.
     *
     * @return the array of materials
     */
    private Item[] getMaterialsArray() {
        List<Item> result = new ArrayList<>();

        // Iterate over each target
        for (RecipeTarget target : _targets) {
            // Iterate over each slot in the recipe
            for (int i = 0; i < target.getRecipe().getSlotCount(); ++i) {
                ItemTarget materialTarget = target.getRecipe().getSlot(i);
                // Check if the material target is not null and has matches
                if (materialTarget != null && materialTarget.getMatches() != null) {
                    // Add all the matches to the result list
                    Collections.addAll(result, materialTarget.getMatches());
                }
            }
        }

        // Convert the result list to an array and return it
        return result.toArray(new Item[0]);
    }

}
