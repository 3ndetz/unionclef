package adris.altoclef.util.helpers;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.mixins.AbstractFurnaceScreenHandlerAccessor;
import adris.altoclef.multiversion.item.ItemVer;
import adris.altoclef.multiversion.ToolMaterialVer;
import adris.altoclef.multiversion.versionedfields.Blocks;
import adris.altoclef.tasks.CraftInInventoryTask;
import adris.altoclef.trackers.storage.ItemStorageTracker;
import adris.altoclef.util.CraftingRecipe;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.RecipeTarget;
import adris.altoclef.util.slots.CraftingTableSlot;
import adris.altoclef.util.slots.CursorSlot;
import adris.altoclef.util.slots.PlayerSlot;
import adris.altoclef.util.slots.Slot;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.option.GameOptionsScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.*;
import net.minecraft.screen.*;
import org.apache.commons.lang3.ArrayUtils;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Helper functions for interpreting containers/slots/windows/inventory
 */
@SuppressWarnings("rawtypes")
public class StorageHelper {

    public static List<PlayerSlot> INACCESSIBLE_PLAYER_SLOTS = Stream.concat(Stream.of(PlayerSlot.CRAFT_INPUT_SLOTS), Stream.of(PlayerSlot.ARMOR_SLOTS)).toList();
    private static final int OFF_HAND_SLOT = 40;

    public static void closeScreen() {
        if (MinecraftClient.getInstance().player == null)
            return;
        Screen screen = MinecraftClient.getInstance().currentScreen;
        if (
                screen != null &&
                        !(screen instanceof GameMenuScreen) &&
                        !(screen instanceof GameOptionsScreen) &&
                        !(screen instanceof ChatScreen)) {
            // Close the screen if we're in-game
            MinecraftClient.getInstance().player.closeHandledScreen();
        }
    }

    public static ItemStack getItemStackInSlot(Slot slot) {
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        if (player == null)
            return ItemStack.EMPTY;
        // Cursor slot
        if (Slot.isCursor(slot)) {
            return StorageHelper.getItemStackInCursorSlot();
        }
        // Inventory slot when inventory is NOT open
        PlayerInventory inv = player.getInventory();
        if (inv != null) {
            if (slot.equals(PlayerSlot.OFFHAND_SLOT))
                //#if MC >= 12111
                //$$ return inv.getStack(40);
                //#else
                return inv.offHand.stream().findFirst().orElse(ItemStack.EMPTY);
                //#endif
            if (slot.equals(PlayerSlot.ARMOR_HELMET_SLOT))
                //#if MC >= 12111
                //$$ return inv.getStack(39);
                //#else
                return inv.getArmorStack(3);
                //#endif
            if (slot.equals(PlayerSlot.ARMOR_CHESTPLATE_SLOT))
                //#if MC >= 12111
                //$$ return inv.getStack(38);
                //#else
                return inv.getArmorStack(2);
                //#endif
            if (slot.equals(PlayerSlot.ARMOR_LEGGINGS_SLOT))
                //#if MC >= 12111
                //$$ return inv.getStack(37);
                //#else
                return inv.getArmorStack(1);
                //#endif
            if (slot.equals(PlayerSlot.ARMOR_BOOTS_SLOT))
                //#if MC >= 12111
                //$$ return inv.getStack(36);
                //#else
                return inv.getArmorStack(0);
                //#endif
        }
        try {
            // We might have messed up and opened the wrong slot.
            net.minecraft.screen.slot.Slot mcSlot = player.currentScreenHandler.getSlot(slot.getWindowSlot());
            return (mcSlot != null) ? mcSlot.getStack() : ItemStack.EMPTY;
        } catch (Exception e) {
            Debug.logWarning("Screen Slot Error (ignored)");
            e.printStackTrace();
            return ItemStack.EMPTY;
        }
    }

    public static MiningRequirement getCurrentMiningRequirement() {
        MiningRequirement[] order = new MiningRequirement[]{
                MiningRequirement.DIAMOND, MiningRequirement.IRON, MiningRequirement.STONE, MiningRequirement.WOOD
        };
        for (MiningRequirement check : order) {
            if (miningRequirementMet(check)) {
                return check;
            }
        }
        return MiningRequirement.HAND;
    }

    private static boolean h(boolean inventoryOnly, Item... items) {
        if (inventoryOnly) {
            return AltoClef.getInstance().getItemStorage().hasItemInventoryOnly(items);
        }
        return AltoClef.getInstance().getItemStorage().hasItem(items);
    }

    private static boolean miningRequirementMetInner(boolean inventoryOnly, MiningRequirement requirement) {
        return switch (requirement) {
            case HAND -> true;
            case WOOD ->
                    h(inventoryOnly, Items.WOODEN_PICKAXE) || h(inventoryOnly, Items.STONE_PICKAXE) || h(inventoryOnly, Items.IRON_PICKAXE) || h(inventoryOnly, Items.GOLDEN_PICKAXE) || h(inventoryOnly, Items.DIAMOND_PICKAXE) || h(inventoryOnly, Items.NETHERITE_PICKAXE);
            case STONE ->
                    h(inventoryOnly, Items.STONE_PICKAXE) || h(inventoryOnly, Items.IRON_PICKAXE) || h(inventoryOnly, Items.GOLDEN_PICKAXE) || h(inventoryOnly, Items.DIAMOND_PICKAXE) || h(inventoryOnly, Items.NETHERITE_PICKAXE);
            case IRON ->
                    h(inventoryOnly, Items.IRON_PICKAXE) || h(inventoryOnly, Items.GOLDEN_PICKAXE) || h(inventoryOnly, Items.DIAMOND_PICKAXE) || h(inventoryOnly, Items.NETHERITE_PICKAXE);
            case DIAMOND ->
                    h(inventoryOnly, Items.DIAMOND_PICKAXE) || h(inventoryOnly, Items.NETHERITE_PICKAXE);
            default -> {
                Debug.logError("You missed a spot");
                yield false;
            }
        };
    }

    public static boolean miningRequirementMet(MiningRequirement requirement) {
        return miningRequirementMetInner(false, requirement);
    }

    public static boolean miningRequirementMetInventory(MiningRequirement requirement) {
        return miningRequirementMetInner(true, requirement);
    }

    public static Optional<Slot> getBestToolSlot(AltoClef mod, BlockState state) {
        // TODO: mod.configState.silkTouchOverrideMode {
        //      DONT_CARE (Default)
        //      PREFER (Always use silk touch if we have)
        //      AVOID  (Don't use silk touch if we can)
        //  }
        if (state.getBlock().getHardness() == 0) return Optional.ofNullable(PlayerSlot.getEquipSlot());

        Slot bestToolSlot = null;
        double highestSpeed = Double.NEGATIVE_INFINITY;
        // A TOOL BEING SAVED STILL BEATS BARE HANDS (G47, 2026-09-11). shouldSaveStack keeps a
        // worn iron pickaxe for diamond-grade blocks -- right when a stone pickaxe is there to
        // take the rest, and absurd when it is the only pickaxe: stone punched by hand takes 7.5 s
        // and drops NOTHING. Remember the best saved tool and fall back to it.
        Slot savedToolSlot = null;
        double savedSpeed = Double.NEGATIVE_INFINITY;
        for (Slot slot : Slot.getCurrentScreenSlots()) {
            if (!slot.isSlotInPlayerInventory())
                continue;
            ItemStack stack = getItemStackInSlot(slot);
            //#if MC < 12111
            if (stack.getItem() instanceof ToolItem) {
            //#else
            //$$ if (stack.getItem().getDefaultStack().isSuitableFor(state)) { // TODO [1.21.11] tool-class deleted — use isSuitableFor directly
            //#endif
                if (stack.getItem().getDefaultStack().isSuitableFor(state)) {
                    double speed = ItemHelper.miningSpeedVsBlock(stack, state);
                    if (shouldSaveStack(mod, state.getBlock(), stack)) {
                        if (speed > savedSpeed) { savedSpeed = speed; savedToolSlot = slot; }
                        continue;
                    }
                    if (speed > highestSpeed) {
                        highestSpeed = speed;
                        bestToolSlot = slot;
                    }
                }
            }
            if (stack.getItem() == Items.SHEARS) {
                // Shears take priority over leaf blocks.
                if (ItemHelper.areShearsEffective(state.getBlock())) {
                    bestToolSlot = slot;
                    break;
                }
            }
        }
        if (bestToolSlot == null && savedToolSlot != null) bestToolSlot = savedToolSlot;
        return Optional.ofNullable(bestToolSlot);
    }

    // ToolSet.java:147-152 and Settings.java:873. Keep a last tool usable
    // when there is no replacement (G47), but prefer an unworn one in
    // the same family. Durability is the number of usable breaks left.
    public static final int TOOL_RESERVE = 10;

    public static boolean shouldSaveStack(AltoClef mod, Block block, ItemStack stack) {
        if (stack.getMaxDamage() <= 1) return false;
        int left = stack.getMaxDamage() - stack.getDamage();
        if (!stack.isOf(Items.IRON_PICKAXE) || mod.getItemStorage().hasItem(Items.DIAMOND_PICKAXE))
            return left <= TOOL_RESERVE;

        // Reserve the last iron uses for the ore that requires them.
        if (left <= TOOL_RESERVE) {
            return block != Blocks.DIAMOND_BLOCK && block != Blocks.DIAMOND_ORE
                    && block != Blocks.DEEPSLATE_DIAMOND_ORE;
        }
        return left < 30 && MiningRequirement.getMinimumRequirementForBlock(block) != MiningRequirement.IRON;
    }

    /** Equip the ranked stack, including a replacement of exactly the same item. */
    public static boolean equipMiningTool(AltoClef mod, Slot best, BlockState state) {
        var player = mod.getPlayer();
        if (player.currentScreenHandler != player.playerScreenHandler
                || mod.getFoodChain().isTryingToEat() || !getItemStackInCursorSlot().isEmpty()) return false;
        Slot hand = PlayerSlot.getEquipSlot();
        if (hand == null || best.equals(hand) || best.getInventorySlot() < 0
                || best.getInventorySlot() >= 36 || !best.isSlotInPlayerInventory()) return false;
        ItemStack held = getItemStackInSlot(hand);
        ItemStack next = getItemStackInSlot(best);
        if (next.isEmpty()) return false;
        if (held.isOf(next.getItem()) && (!shouldSaveStack(mod, state.getBlock(), held)
                || shouldSaveStack(mod, state.getBlock(), next))) return false;
        // InventoryBehavior.java:108-130 swaps a specific slot. Looking the
        // item up again can swap every pick, ending on the worn one.
        mod.getSlotHandler().forceEquipSlot(best);
        return true;
    }

    /**
     * Resolve one cursor transaction, then let the client refresh its slot
     * view. Return false when no safe move exists. A swap can leave another
     * stack on the cursor, so the next call must read it afresh.
     */
    public static boolean stowCursor(AltoClef mod) {
        ItemStack cursor = getItemStackInCursorSlot();
        if (cursor.isEmpty()) return true;
        // InventoryBehavior.java:108-130 does one move per request. A
        // four-click sequence in DestroyBlockTask could put a pick away
        // and then discard a different stack from the same stale view.
        Optional<Slot> target = mod.getItemStorage().getSlotThatCanFitInPlayerInventory(cursor, false);
        if (target.isEmpty()) target = cursorOverflowTarget(mod, cursor);
        if (target.isEmpty()) return false;
        mod.getSlotHandler().clickSlot(target.get(), 0, net.minecraft.screen.slot.SlotActionType.PICKUP);
        return true;
    }

    /**
     * Resolve a full pack when a cursor stack cannot go back. UNDEFINED means
     * an allowed drop. Empty means neither a swap nor a drop is safe.
     */
    public static Optional<Slot> cursorOverflowTarget(AltoClef mod, ItemStack cursor) {
        if (cursor.isEmpty()) return Optional.empty();
        boolean canDrop = ItemHelper.canThrowAwayStack(mod, cursor);
        // Baritone InventoryBehavior.java:95-130 excludes unsuitable slots
        // before a single swap. stowNine dropped a spare plank while the
        // pack held stacks of disposable stone. Prefer explicit junk over
        // the general unused-item policy, in that direction only. Two
        // equally disposable stacks must never trade places every tick.
        var settings = mod.getModSettings();
        if (!canDrop || !settings.isThrowaway(cursor.getItem())) {
            Optional<Slot> swap = getGarbageSlot(mod).filter(slot -> {
                var player = mod.getPlayer();
                var handler = player.currentScreenHandler;
                int index = slot.getWindowSlot();
                if (index < 0 || index >= handler.slots.size()) return false;
                var cell = handler.getSlot(index);
                ItemStack victim = cell.getStack();
                return cell.inventory == player.getInventory() && cell.canTakeItems(player)
                        && cell.canInsert(cursor) && cursor.getCount() <= cell.getMaxItemCount(cursor)
                        && ItemHelper.canThrowAwayStack(mod, victim)
                        && (!canDrop || settings.isThrowaway(victim.getItem()));
            });
            if (swap.isPresent()) return swap;
        }
        return canDrop ? Optional.of(Slot.UNDEFINED) : Optional.empty();
    }

    /**
     * A cell of the player's own pack: not the crafting grid, not the chest on screen, not the cursor.
     */
    public static boolean isPackCell(AltoClef mod, Slot slot) {
        var player = mod.getPlayer();
        if (player == null) return false;
        var handler = player.currentScreenHandler;
        int index = slot.getWindowSlot();
        return index >= 0 && index < handler.slots.size()
                && handler.getSlot(index).inventory == player.getInventory();
    }

    /**
     * Gets a slot with an item we can throw away, always one of our own pack. Baritone
     * InventoryBehavior.java:94-130 only ever looks at the pack. This walked every cell on screen,
     * the crafting grid among them: with a full pack post52-b1 threw the plank out of the recipe to
     * make room for the table it made, which frees nothing, and did it for ten minutes.
     */
    public static Optional<Slot> getGarbageSlot(AltoClef mod) {
        // Throwaway items, but keep a few for building.
        Slot throwawayStackSlot = null;
        int throwawayStackBlockCount = Integer.MAX_VALUE;

        int totalBlockCount = 0;
        if (!mod.getItemStorage().getSlotsWithItemPlayerInventory(false, mod.getModSettings().getThrowawayItems(mod)).isEmpty()) {
            for (Slot slot : mod.getItemStorage().getSlotsWithItemPlayerInventory(false, mod.getModSettings().getThrowawayItems(mod))) {
                if (!isPackCell(mod, slot))
                    continue;
                ItemStack stack = StorageHelper.getItemStackInSlot(slot);
                if (!ItemHelper.canThrowAwayStack(mod, stack))
                    continue;
                if (stack.getItem() instanceof BlockItem) {
                    totalBlockCount += stack.getCount();

                    if (stack.getCount() < throwawayStackBlockCount) {
                        throwawayStackBlockCount = stack.getCount();
                        throwawayStackSlot = slot;
                    }
                } else {
                    // Throw away this non-block immediately.
                    return Optional.of(slot);
                }
            }
        }


        if (throwawayStackSlot != null && totalBlockCount-throwawayStackBlockCount > mod.getModSettings().getReservedBuildingBlockCount()) {
            return Optional.of(throwawayStackSlot);
        }

        // Try throwing away lower tier tools
        //#if MC < 12111
        final HashMap<Class, Integer> bestMaterials = new HashMap<>();
        final HashMap<Class, Slot> bestToolSlot = new HashMap<>();
        //#else
        //$$ final HashMap<net.minecraft.registry.tag.TagKey<Item>, Double> bestMaterials = new HashMap<>();
        //$$ final HashMap<net.minecraft.registry.tag.TagKey<Item>, Slot> bestToolSlot = new HashMap<>();
        //#endif

        for (Slot slot : PlayerSlot.getCurrentScreenSlots()) {
            if (!isPackCell(mod, slot))
                continue;
            ItemStack stack = StorageHelper.getItemStackInSlot(slot);
            if (!ItemHelper.canThrowAwayStack(mod, stack))
                continue;

            Item item = stack.getItem();

            //#if MC < 12111
            if (!(item instanceof ToolItem tool)) continue;

            Class clazz = tool.getClass();

            int level = ToolMaterialVer.getMiningLevel(tool);
            int prevBest = bestMaterials.getOrDefault(clazz, 0);

            if (level > prevBest) {
                // We had a WORSE tool before.
                if (bestMaterials.containsKey(clazz)) {
                    return Optional.of(bestToolSlot.get(clazz));
                }

                bestMaterials.put(clazz, level);
                bestToolSlot.put(clazz, slot);
            } else if (level < prevBest) {
                // We found something WORSE!
                return Optional.of(slot);
            }
            //#else
            //$$ net.minecraft.registry.tag.TagKey<Item> family = ItemHelper.toolFamily(item);
            //$$ if (family == null) continue;
            //$$
            //$$ double level = ItemHelper.toolQuality(item);
            //$$ double prevBest = bestMaterials.getOrDefault(family, 0.0);
            //$$
            //$$ if (level > prevBest) {
            //$$     // We had a WORSE tool before.
            //$$     if (bestMaterials.containsKey(family)) {
            //$$         return Optional.of(bestToolSlot.get(family));
            //$$     }
            //$$
            //$$     bestMaterials.put(family, level);
            //$$     bestToolSlot.put(family, slot);
            //$$ } else if (level < prevBest) {
            //$$     // We found something WORSE!
            //$$     return Optional.of(slot);
            //$$ }
            //#endif
        }

        // Now we're getting desparate
        if (mod.getModSettings().shouldThrowawayUnusedItems()) {

            // Also uh calculate how much food we have.
            int calcTotalFoodScore = 0;

            // Get all non-important items. For now there is no measure of value.
            final List<Slot> possibleSlots = new ArrayList<>();
            for (Slot slot : PlayerSlot.getCurrentScreenSlots()) {
                ItemStack stack = StorageHelper.getItemStackInSlot(slot);
                // If we're an armor slot, don't count us.
                if (slot instanceof PlayerSlot playerSlot) {
                    if (ArrayUtils.contains(PlayerSlot.ARMOR_SLOTS, playerSlot) ||
                            playerSlot.getWindowSlot() == PlayerSlot.OFFHAND_SLOT.getWindowSlot()) {
                        continue;
                    }
                }
                // Throw away-able slots are good!
                if (isPackCell(mod, slot) && ItemHelper.canThrowAwayStack(mod, stack)) {
                    possibleSlots.add(slot);
                }
                if (ItemVer.isFood(stack)) {
                    calcTotalFoodScore += Objects.requireNonNull(ItemVer.getFoodComponent(stack.getItem())).getHunger();
                }
            }

            final int totalFoodScore = calcTotalFoodScore;

            // ⛔ FOOD GOES LAST. This picked food like any other "unused" item whenever the inventory
            // filled -- in the nether, where it cannot be replaced. A 30-minute run on 0.95.41 lost
            // 26 sweet berries and 4 rotten flesh in one minute, hunger then fell to 8, health sat at
            // 7.5 and the pearl hunt stalled. Keep food whenever anything else can go.
            if (possibleSlots.stream().anyMatch(sl -> !ItemVer.isFood(StorageHelper.getItemStackInSlot(sl)))) {
                possibleSlots.removeIf(sl -> ItemVer.isFood(StorageHelper.getItemStackInSlot(sl)));
            }

            if (!possibleSlots.isEmpty()) {
                return possibleSlots.stream().min((leftSlot, rightSlot) -> {
                    ItemStack left = StorageHelper.getItemStackInSlot(leftSlot),
                            right = StorageHelper.getItemStackInSlot(rightSlot);
                    //#if MC < 12111
                    boolean leftIsTool = left.getItem() instanceof ToolItem;
                    boolean rightIsTool = right.getItem() instanceof ToolItem;
                    // Prioritize tools over materials.
                    if (rightIsTool && !leftIsTool) {
                        return -1;
                    } else if (leftIsTool && !rightIsTool) {
                        return 1;
                    }
                    if (rightIsTool) {
                        // Prioritize material type, then durability.
                        ToolItem leftTool = (ToolItem) left.getItem();
                        ToolItem rightTool = (ToolItem) right.getItem();
                        if (ToolMaterialVer.getMiningLevel(leftTool) != ToolMaterialVer.getMiningLevel(rightTool))
                            return ToolMaterialVer.getMiningLevel(leftTool) - ToolMaterialVer.getMiningLevel(rightTool);
                        // We want less damage.
                        return left.getDamage() - right.getDamage();
                    }
                    //#else
                    //$$ boolean leftIsTool = ItemHelper.isTool(left.getItem());
                    //$$ boolean rightIsTool = ItemHelper.isTool(right.getItem());
                    //$$ // Prioritize tools over materials.
                    //$$ if (rightIsTool && !leftIsTool) {
                    //$$     return -1;
                    //$$ } else if (leftIsTool && !rightIsTool) {
                    //$$     return 1;
                    //$$ }
                    //$$ if (rightIsTool) {
                    //$$     // Prioritize material type (via mining-speed/DPS proxy), then durability.
                    //$$     double leftQuality = ItemHelper.toolQuality(left.getItem());
                    //$$     double rightQuality = ItemHelper.toolQuality(right.getItem());
                    //$$     if (leftQuality != rightQuality) {
                    //$$         return Double.compare(leftQuality, rightQuality);
                    //$$     }
                    //$$     // We want less damage.
                    //$$     return left.getDamage() - right.getDamage();
                    //$$ }
                    //#endif

                    // Prioritize food over other things if we lack food.
                    boolean lacksFood = totalFoodScore < 8;
                    boolean leftIsFood = ItemVer.isFood(left) && left.getItem() != Items.SPIDER_EYE;
                    boolean rightIsFood = ItemVer.isFood(right) && right.getItem() != Items.SPIDER_EYE;
                    if (lacksFood) {
                        if (rightIsFood && !leftIsFood) {
                            return -1;
                        } else if (leftIsFood && !rightIsFood) {
                            return 1;
                        }
                    }
                    // If both are food, discard the one worth LESS. min() picks the smaller element, and
                    // this used to negate the difference -- so it threw away the MOST valuable stack.
                    if (leftIsFood && rightIsFood) {
                        assert ItemVer.getFoodComponent(left.getItem()) != null;
                        assert ItemVer.getFoodComponent(right.getItem()) != null;
                        int leftCost = ItemVer.getFoodComponent(left.getItem()).getHunger() * left.getCount(),
                                rightCost = ItemVer.getFoodComponent(right.getItem()).getHunger() * right.getCount();
                        return leftCost - rightCost;
                    }

                    // Just discard the one with the smallest quantity, but this doesn't really matter.
                    return left.getCount() - right.getCount();
                });
            }
        }
        return Optional.empty();
    }

    public static int getNumberOfThrowawayBlocks(AltoClef mod) {
        int totalBlockThrowaways = 0;
        if (!mod.getItemStorage().getSlotsWithItemPlayerInventory(false, mod.getModSettings().getThrowawayItems(mod)).isEmpty()) {
            for (Slot slot : mod.getItemStorage().getSlotsWithItemPlayerInventory(false, mod.getModSettings().getThrowawayItems(mod))) {
                // Our cursor slot is NOT a garbage slot
                ItemStack stack = StorageHelper.getItemStackInSlot(slot);
                if (!ItemHelper.canThrowAwayStack(mod, stack))
                    continue;
                if (stack.getItem() instanceof BlockItem) {
                    totalBlockThrowaways += stack.getCount();
                }
            }
        }
        return totalBlockThrowaways;
    }

    public static Optional<Slot> getSlotWithThrowawayBlock(AltoClef mod) {
        return getSlotWithThrowawayBlock(mod, false);
    }
    public static Optional<Slot> getSlotWithThrowawayBlock(AltoClef mod, boolean limitToHotbar) {
        final List<Slot> throwawayBlockItems = new ArrayList<>();
        int totalBlockThrowaways = 0;
        if (!mod.getItemStorage().getSlotsWithItemPlayerInventory(false, mod.getModSettings().getThrowawayItems(mod)).isEmpty()) {
            for (Slot slot : mod.getItemStorage().getSlotsWithItemPlayerInventory(false, mod.getModSettings().getThrowawayItems(mod))) {
                // Our cursor slot is NOT a garbage slot
                if (Slot.isCursor(slot))
                    continue;
                if(limitToHotbar && (slot.getInventorySlot() > 8 || slot.getInventorySlot() < 0))
                    continue;
                ItemStack stack = StorageHelper.getItemStackInSlot(slot);
                if (!ItemHelper.canThrowAwayStack(mod, stack))
                    continue;
                if (stack.getItem() instanceof BlockItem) {
                    totalBlockThrowaways += stack.getCount();
                    throwawayBlockItems.add(slot);
                }
            }
        }
        if (!throwawayBlockItems.isEmpty()) {
            for (Slot throwawayBlockItem : throwawayBlockItems) {
                return Optional.ofNullable(throwawayBlockItem);
            }
        }
        return Optional.empty();
    }



    /**
     * @return whether EVERY item target in {@code targetsToMeet} is met in our inventory or conversion slots.
     */
    public static boolean itemTargetsMet(AltoClef mod, ItemTarget... targetsToMeet) {
        return Arrays.stream(targetsToMeet).allMatch(target -> mod.getItemStorage().getItemCount(target.getMatches()) >= target.getTargetCount());
    }

    /**
     * AVOID using this unless it's the end goal to keep an item in our inventory.
     *
     * @return whether EVERY item target in {@code targetsToMeet} is strictly in our inventory.
     */
    public static boolean itemTargetsMetInventory(ItemTarget... targetsToMeet) {
        return Arrays.stream(targetsToMeet).allMatch(target -> AltoClef.getInstance().getItemStorage().getItemCountInventoryOnly(target.getMatches()) >= target.getTargetCount());
    }

    /**
     * Same as {@code itemTargetsMetInventory} but it ignores the cursor slot.
     */
    public static boolean itemTargetsMetInventoryNoCursor(ItemTarget... targetsToMeet) {
        ItemStack cursorStack = getItemStackInCursorSlot();
        return Arrays.stream(targetsToMeet).allMatch(target -> {
            int count = AltoClef.getInstance().getItemStorage().getItemCountInventoryOnly(target.getMatches());
            if (target.matches(cursorStack.getItem()))
                count -= cursorStack.getCount();
            return count >= target.getTargetCount();
        });
    }

    public static boolean isArmorEquipped(Item... any) {
        ClientPlayerEntity player = AltoClef.getInstance().getPlayer();

        for (Item item : any) {
            //#if MC < 12111
            if (item instanceof ArmorItem armor) {
                ItemStack equippedStack = player.getEquippedStack(armor.getSlotType());
                if (equippedStack.getItem().equals(item))
                    return true;
            }
            //#else
            //$$ net.minecraft.entity.EquipmentSlot armorSlot = adris.altoclef.util.helpers.ItemHelper.getArmorSlot(item);
            //$$ if (armorSlot != null) {
            //$$     ItemStack equippedStack = player.getEquippedStack(armorSlot);
            //$$     if (equippedStack.getItem().equals(item))
            //$$         return true;
            //$$ }
            //#endif
            if (item instanceof ShieldItem shield) {
                ItemStack equippedStack = player.getInventory().getStack(OFF_HAND_SLOT);
                if (equippedStack.getItem().equals(shield))
                    return true;
            }
        }
        return false;
    }

    public static int getBuildingMaterialCount() {
        return AltoClef.getInstance().getItemStorage().getItemCount(getBuildingMaterials());
    }

    /**
     * The throwaways a bridge can be laid with here. The same test the placer uses: post60
     * (2026-12-27) counted eleven magma blocks towards its bridge and could place none of them.
     */
    public static Item[] getBuildingMaterials() {
        return Arrays.stream(AltoClef.getInstance().getModSettings().getThrowawayItems(true))
                .filter(item -> item instanceof BlockItem block
                        && kaptainwutax.tungsten.helpers.BlockPlaceHelper.isScaffoldBlock(block.getBlock()))
                .toArray(Item[]::new);
    }

    private static boolean isScreenOpenInner(Predicate<ScreenHandler> pNotNull) {
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        if (player != null)
            return pNotNull.test(player.currentScreenHandler);
        return false;
    }

    public static boolean isBigCraftingOpen() {
        return isScreenOpenInner(screen -> screen instanceof CraftingScreenHandler);
    }

    /**
     * Is the inventory GUI actually on screen?
     *
     * <p>Distinct from {@link #isPlayerInventoryOpen()}, which asks about the screen HANDLER and
     * therefore answers true unconditionally: {@code PlayerScreenHandler} is the default handler
     * and stays current when nothing is open. That mattered -- the craft task believed a screen
     * was already up, never opened one, and the server dropped every recipe click it sent.
     *
     * <p>Deliberately a NEW method rather than a correction to the old one: that has eleven
     * callers, and "always true" may have become load-bearing in some of them.
     */
    public static boolean isPlayerInventoryScreenOpen() {
        return MinecraftClient.getInstance().currentScreen
                instanceof net.minecraft.client.gui.screen.ingame.InventoryScreen;
    }

    public static boolean isPlayerInventoryOpen() {
        return isScreenOpenInner(screen -> screen instanceof PlayerScreenHandler);
    }

    public static boolean isFurnaceOpen() {
        return isScreenOpenInner(screen -> screen instanceof FurnaceScreenHandler);
    }

    public static boolean isChestOpen() {
        return isScreenOpenInner(screen -> screen instanceof GenericContainerScreenHandler);
    }

    public static boolean isSmokerOpen() {
        return isScreenOpenInner(screen -> screen instanceof SmokerScreenHandler);
    }

    public static boolean isBlastFurnaceOpen() {
        return isScreenOpenInner(screen -> screen instanceof BlastFurnaceScreenHandler);
    }

    public static boolean isArmorEquippedAll(Item... items) {
        return Arrays.stream(items).allMatch(item -> isArmorEquipped(item));
    }

    public static boolean isEquipped(Item... items) {
        return ArrayUtils.contains(items, StorageHelper.getItemStackInSlot(PlayerSlot.getEquipSlot()).getItem());
    }

    public static int calculateInventoryFoodScore() {
        ItemStorageTracker itemStorage = AltoClef.getInstance().getItemStorage();

        int result = 0;
        if (!itemStorage.getItemStacksPlayerInventory(true).isEmpty()) {
            for (ItemStack stack : itemStorage.getItemStacksPlayerInventory(true)) {
                if (ItemVer.isFood(stack))
                    result += Objects.requireNonNull(ItemVer.getFoodComponent(stack.getItem())).getHunger() * stack.getCount();
            }
        }
        return result;
    }

    public static double calculateInventoryFuelCount(AltoClef mod) {
        return calculateInventoryFuelCount(mod, item -> true);
    }

    /** Available smelts after reserving any materials needed for the station. */
    public static double calculateInventoryFuelCount(AltoClef mod, Predicate<Item> available) {
        double result = 0;
        for (ItemStack stack : mod.getItemStorage().getItemStacksPlayerInventory(true)) {
            if (mod.getModSettings().isSupportedFuel(stack.getItem()) && available.test(stack.getItem())) {
                // The ItemStack overload already includes the count. Two coal
                // support sixteen smelts and cannot supply a batch of seventeen.
                result += ItemHelper.getFuelAmount(stack);
            }
        }
        return result;
    }

    /**
     * Number of batches left for an absolute inventory target. Baritone
     * MineProcess.java:78-84 counts what is already in the pack against
     * the requested total. Apply that count before rounding up by yield.
     * The preview in the crafting output slot is not in the pack yet.
     */
    public static int remainingCrafts(AltoClef mod, RecipeTarget target) {
        if (target.getOutputItem() == null) return 0;
        int have = mod.getItemStorage().getItemCountInventoryOnly(target.getOutputItem());
        int missing = target.getTargetCount() - have;
        return missing <= 0 ? 0 : 1 + (missing - 1) / target.getRecipe().outputCount();
    }

    /**
     * Returns whether we have the items in our inventory (or currently crafting)
     */
    @SuppressWarnings("BooleanMethodIsAlwaysInverted")
    public static boolean hasRecipeMaterialsOrTarget(AltoClef mod, RecipeTarget... targets) {
        HashMap<Integer, Integer> slotUsedCounts = new HashMap<>();
        for (RecipeTarget target : targets) {
            CraftingRecipe recipe = target.getRecipe();
            int materialsPerSlotNeeded = remainingCrafts(mod, target);
            for (int i = 0; i < materialsPerSlotNeeded; ++i) {
                for (int slot = 0; slot < recipe.getSlotCount(); ++slot) {
                    ItemTarget needs = recipe.getSlot(slot);

                    // Satisfied by default.
                    if (needs == null || needs.isEmpty()) continue;

                    // do NOT include craft or armor slots. This would include the OUTPUT (which we DO NOT want)
                    List<Slot> slotsWithItem = mod.getItemStorage().getSlotsWithItemPlayerInventory(false, needs.getMatches());

                    // Other slots may have our crafting supplies.
                    ScreenHandler screen = mod.getPlayer().currentScreenHandler;
                    if (screen instanceof PlayerScreenHandler || screen instanceof CraftingScreenHandler) {
                        // Check crafting slots
                        boolean bigCrafting = (screen instanceof CraftingScreenHandler);
                        boolean bigRecipe = recipe.isBig();
                        for (int craftSlotIndex = 0; craftSlotIndex < (bigCrafting ? 9 : 4); ++craftSlotIndex) {
                            Slot craftSlot = bigCrafting ? CraftingTableSlot.getInputSlot(craftSlotIndex, bigRecipe) : PlayerSlot.getCraftInputSlot(craftSlotIndex);
                            ItemStack stack = StorageHelper.getItemStackInSlot(craftSlot);
                            if (needs.matches(stack.getItem())) {
                                slotsWithItem.add(craftSlot);
                            }
                        }
                    }

                    // Try to satisfy THIS slot.
                    boolean satisfied = false;
                    if (!slotsWithItem.isEmpty()) {
                        for (Slot checkSlot : slotsWithItem) {
                            int windowSlot = checkSlot.getWindowSlot();
                            if (!slotUsedCounts.containsKey(windowSlot)) {
                                slotUsedCounts.put(windowSlot, 0);
                            }
                            int usedFromSlot = slotUsedCounts.get(windowSlot);
                            ItemStack stack = StorageHelper.getItemStackInSlot(checkSlot);

                            if (usedFromSlot < stack.getCount()) {
                                slotUsedCounts.put(windowSlot, slotUsedCounts.get(windowSlot) + 1);
                                //Debug.logMessage("Satisfied " + slot + " with " + checkInvSlot);
                                satisfied = true;
                                break;
                            }
                        }
                    }

                    if (!satisfied) {
                        //Debug.logMessage("FAILED TO SATISFY " + slot + " : needs " + needs);
                        // We couldn't satisfy this slot in either the inventory or crafting output.
                        return false;
                    }
                }
            }
        }
        return true;
    }

    public static boolean hasCataloguedItem(AltoClef mod, String cataloguedName) {
        return mod.getItemStorage().hasItem(TaskCatalogue.getItemMatches(cataloguedName));
    }

    /**
     * There are slots in our inventory that can't be accessed by containers
     * <p>
     * Mainly the crafting + armor + shield slot.
     *
     * @return A slot of {@code withItem} that is inaccessible to open containers, or {@code Optional.empty} if there
     * are none.
     */
    public static Optional<Slot> getFilledInventorySlotInaccessibleToContainer(AltoClef mod, ItemTarget withItem) {
        // First check if we have anything within our regular inventory.
        if (!StorageHelper.isPlayerInventoryOpen() || withItem.isEmpty() || itemTargetsMetInventory(withItem)) {
            return Optional.empty();
        }
        // Then check our "invalid" slots for our item.
        for (Slot slot : INACCESSIBLE_PLAYER_SLOTS) {
            if (withItem.matches(getItemStackInSlot(slot).getItem())) {
                return Optional.of(slot);
            }
        }
        // Consider Cursor slot only if we have our player inventory open AND we're not crafting it...
        if (StorageHelper.isPlayerInventoryOpen() && withItem.matches(getItemStackInCursorSlot().getItem())) {
            if (!mod.getUserTaskChain().getCurrentTask().thisOrChildSatisfies(task -> {
                if (task instanceof CraftInInventoryTask invCraft) {
                    return withItem.matches(invCraft.getRecipeTarget().getOutputItem());
                }
                return false;
            })) {
                return Optional.of(CursorSlot.SLOT);
            }
        }
        return Optional.empty();
    }

    public static boolean isItemInaccessibleToContainer(AltoClef mod, ItemTarget item) {
        return getFilledInventorySlotInaccessibleToContainer(mod, item).isPresent();
    }

    public static ItemStack getItemStackInCursorSlot() {
        if (MinecraftClient.getInstance().player != null) {
            if (MinecraftClient.getInstance().player.currentScreenHandler != null) {
                return MinecraftClient.getInstance().player.currentScreenHandler.getCursorStack();
            }
        }
        return ItemStack.EMPTY;
    }

    public static int getBrewingStandFuel() {
        if (MinecraftClient.getInstance().player != null && MinecraftClient.getInstance().player.currentScreenHandler instanceof BrewingStandScreenHandler stand)
            return getBrewingStandFuel(stand);
        return -1;
    }

    public static int getBrewingStandFuel(BrewingStandScreenHandler handler) {
        return handler.getFuel();
    }

    public static double getFurnaceFuel(AbstractFurnaceScreenHandler handler) {
        PropertyDelegate d = ((AbstractFurnaceScreenHandlerAccessor) handler).getPropertyDelegate();
        return (double) d.get(0) / 200.0;
    }

    public static double getSmokerFuel(AbstractFurnaceScreenHandler handler) {
        PropertyDelegate d = ((AbstractFurnaceScreenHandlerAccessor) handler).getPropertyDelegate();
        return (double) d.get(0) / 200.0;
    }

    public static double getBlastFurnaceFuel(AbstractFurnaceScreenHandler handler) {
        PropertyDelegate d = ((AbstractFurnaceScreenHandlerAccessor) handler).getPropertyDelegate();
        return (double) d.get(0) / 200.0;
    }

    public static double getFurnaceFuel() {
        if (MinecraftClient.getInstance().player != null && MinecraftClient.getInstance().player.currentScreenHandler instanceof AbstractFurnaceScreenHandler furnace)
            return getFurnaceFuel(furnace);
        return -1;
    }

    public static double getSmokerFuel() {
        if (MinecraftClient.getInstance().player != null && MinecraftClient.getInstance().player.currentScreenHandler instanceof AbstractFurnaceScreenHandler smoker)
            return getSmokerFuel(smoker);
        return -1;
    }

    public static double getBlastFurnaceFuel() {
        if (MinecraftClient.getInstance().player != null && MinecraftClient.getInstance().player.currentScreenHandler instanceof AbstractFurnaceScreenHandler blastFurnace)
            return getBlastFurnaceFuel(blastFurnace);
        return -1;
    }

    public static double getFurnaceCookPercent(AbstractFurnaceScreenHandler handler) {
        return (double) handler.getCookProgress() / 24.0;
    }

    public static double getSmokerCookPercent(AbstractFurnaceScreenHandler handler) {
        return (double) handler.getCookProgress() / 24.0;
    }

    public static double getBlastFurnaceCookPercent(AbstractFurnaceScreenHandler handler) {
        return (double) handler.getCookProgress() / 24.0;
    }

    public static double getFurnaceCookPercent() {
        if (MinecraftClient.getInstance().player != null && MinecraftClient.getInstance().player.currentScreenHandler instanceof AbstractFurnaceScreenHandler furnace)
            return getFurnaceCookPercent(furnace);
        return -1;
    }

    public static double getSmokerCookPercent() {
        if (MinecraftClient.getInstance().player != null && MinecraftClient.getInstance().player.currentScreenHandler instanceof AbstractFurnaceScreenHandler smoker)
            return getSmokerCookPercent(smoker);
        return -1;
    }

    public static double getBlastFurnaceCookPercent() {
        if (MinecraftClient.getInstance().player != null && MinecraftClient.getInstance().player.currentScreenHandler instanceof AbstractFurnaceScreenHandler blastFurnace)
            return getBlastFurnaceCookPercent(blastFurnace);
        return -1;
    }

    public static ItemTarget[] getAllInventoryItemsAsTargets(Predicate<Slot> accept) {
        HashMap<Item, Integer> counts = new HashMap<>();
        for (Slot slot : Slot.getCurrentScreenSlots()) {
            if (slot.isSlotInPlayerInventory() && accept.test(slot)) {
                ItemStack stack = getItemStackInSlot(slot);
                if (!stack.isEmpty()) {
                    counts.put(stack.getItem(), counts.getOrDefault(stack.getItem(), 0) + stack.getCount());
                }
            }
        }
        ItemTarget[] results = new ItemTarget[counts.size()];
        int i = 0;
        if (!counts.keySet().isEmpty()) {
            for (Item item : counts.keySet()) {
                results[i++] = new ItemTarget(item, counts.get(item));
            }
        }
        return results;
    }
}
