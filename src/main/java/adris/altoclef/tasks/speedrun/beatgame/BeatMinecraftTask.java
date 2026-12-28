package adris.altoclef.tasks.speedrun.beatgame;

import adris.altoclef.control.Nav;
import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.trackers.BlockScanner;
import adris.altoclef.commands.SetGammaCommand;
import adris.altoclef.multiversion.blockpos.BlockPosVer;
import adris.altoclef.multiversion.versionedfields.Blocks;
import adris.altoclef.tasks.*;
import adris.altoclef.tasks.construction.DestroyBlockTask;
import adris.altoclef.tasks.construction.PlaceBlockNearbyTask;
import adris.altoclef.tasks.container.*;
import adris.altoclef.tasks.misc.EquipArmorTask;
import adris.altoclef.tasks.misc.PlaceBedAndSetSpawnTask;
import adris.altoclef.tasks.misc.SleepThroughNightTask;
import adris.altoclef.tasks.movement.*;
import adris.altoclef.tasks.resources.*;
import adris.altoclef.tasks.speedrun.*;
import adris.altoclef.tasks.speedrun.beatgame.prioritytask.prioritycalculators.CollectFoodPriorityCalculator;
import adris.altoclef.tasks.speedrun.beatgame.prioritytask.prioritycalculators.DistanceItemPriorityCalculator;
import adris.altoclef.tasks.speedrun.beatgame.prioritytask.prioritycalculators.StaticItemPriorityCalculator;
import adris.altoclef.tasks.speedrun.beatgame.prioritytask.tasks.*;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.trackers.EntityTracker;
import adris.altoclef.trackers.storage.ItemStorageTracker;
import adris.altoclef.util.*;
import adris.altoclef.util.helpers.*;
import adris.altoclef.util.slots.Slot;
import adris.altoclef.util.time.TimerGame;
import kaptainwutax.tungsten.path.movements.Input;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.EndPortalFrameBlock;
import net.minecraft.client.gui.screen.CreditsScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.*;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.*;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.*;
import net.minecraft.world.Difficulty;
import org.apache.commons.lang3.ArrayUtils;
import adris.altoclef.multiversion.versionedfields.Items;
//#if MC <= 12006
//$$ import adris.altoclef.mixins.EntityAccessor;
//#endif

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static adris.altoclef.tasks.resources.CollectMeatTask.COOKABLE_FOODS;
import static net.minecraft.client.MinecraftClient.getInstance;


public class BeatMinecraftTask extends Task {

    private static final Item[] COLLECT_EYE_ARMOR = new Item[]{
            Items.DIAMOND_CHESTPLATE,
            Items.DIAMOND_LEGGINGS,
            Items.DIAMOND_BOOTS
    };

    private static final Item[] COLLECT_IRON_ARMOR = ItemHelper.IRON_ARMORS;
    private static final Item[] COLLECT_EYE_ARMOR_END = ItemHelper.DIAMOND_ARMORS;


    private static final ItemTarget[] COLLECT_EYE_GEAR_MIN = combine(
            ItemTarget.of(Items.DIAMOND_SWORD),
            ItemTarget.of(Items.DIAMOND_PICKAXE)
    );

    private static final int END_PORTAL_FRAME_COUNT = 12;
    private static final double END_PORTAL_BED_SPAWN_RANGE = 8;

    // We don't want curse of binding
    private static final Predicate<ItemStack> noCurseOfBinding = stack -> !EnchantmentHelper.hasAnyEnchantmentsWith(stack, net.minecraft.component.EnchantmentEffectComponentTypes.PREVENT_ARMOR_CHANGE);

    private static BeatMinecraftConfig config;
    private static GoToStrongholdPortalTask locateStrongholdTask;
    private static boolean openingEndPortal = false;

    static {
        ConfigHelper.loadConfig("configs/beat_minecraft.json", BeatMinecraftConfig::new, BeatMinecraftConfig.class, newConfig -> config = newConfig);
    }

    private final UselessItems uselessItems;
    private final HashMap<Item, Integer> cachedEndItemDrops = new HashMap<>();
    // For some reason, after death there's a frame where the game thinks there are NO items in the end.
    private final TimerGame cachedEndItemNothingWaitTime = new TimerGame(10);
    private final Task buildMaterialsTask;
    private final RestockForBridgeTask bridgeRestockTask = new RestockForBridgeTask();
    private final PlaceBedAndSetSpawnTask setBedSpawnTask = new PlaceBedAndSetSpawnTask();
    private final Task getOneBedTask = TaskCatalogue.getItemTask("bed", 1);
    private final Task sleepThroughNightTask = new SleepThroughNightTask();
    /** Nights worked through because no bed was held or visible. Proof this fired. */
    public static volatile int sleepDeclined = 0;
    private final Task killDragonBedStratsTask = new KillEnderDragonWithBedsTask();
    // End specific dragon breath avoidance
    private final DragonBreathTracker dragonBreathTracker = new DragonBreathTracker();
    private final TimerGame timer1 = new TimerGame(5);
    private final TimerGame timer2 = new TimerGame(35);
    private final TimerGame timer3 = new TimerGame(60);
    private final List<PriorityTask> gatherResources = new LinkedList<>();
    /** Food fetched from inside the Nether (see the NETHER branch). */
    private Task netherFoodTask;
    private Task tunnelPicks;
    /** Gold helmet fetched before the nether trip, on a budget; see "Getting a gold helmet". */
    private static final int GOLD_BUDGET_S = 360;
    private Task goldHelmetTask;
    private long goldSinceMs;
    private boolean goldGivenUp;
    public static volatile int goldHelmetGivenUp;

    /**
     * Iron worn into the nether. The plan only ever knew diamond armour, and the diamonds for it were
     * cut from the trip (TungstenConfig.diamondsBeforeNether), so the bot arrived at every fortress in
     * a gold helmet with a stone sword. Same checkpoint, 2026-12-22: nine replays like that, nine
     * deaths; with these four pieces handed over, one of three lived out its eight minutes and another
     * killed a blaze. The helmet stays gold, for the piglins. Best value for the iron first.
     */
    private static final Item[] IRON_GEAR = {Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_SWORD, Items.IRON_BOOTS};
    private static final Item[] IRON_GEAR_BETTER = {Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_SWORD, Items.DIAMOND_BOOTS};
    private static final int[] IRON_GEAR_COST = {8, 7, 2, 4};
    private static final int IRON_GEAR_TOTAL = 21;
    /** Pickaxe, two buckets, shield, flint and steel. */
    private static final int CORE_IRON = 11;
    /** Time the gear may add to the trip; after it the bot goes with what it has (cf. GOLD_BUDGET_S). */
    private static final long IRON_GEAR_BUDGET_MS = 900_000L;
    private long ironGearSpentMs, ironGearLastMs;
    private boolean ironGearGivenUp;
    /**
     * Nothing left to gather: make what the iron at hand allows. The full set was all or nothing, and
     * with no more ore in sight the bot took 15 raw iron, coal and cobblestone into the Nether and was
     * killed there with a stone sword and no armour (2026-12-27).
     */
    private boolean gearFromHeldIron;

    private static boolean hasGearPiece(AltoClef mod, int piece) {
        return hasItem(mod, IRON_GEAR[piece]) || hasItem(mod, IRON_GEAR_BETTER[piece]);
    }

    /** Ingots for the pieces still missing. */
    private static int missingIronGear(AltoClef mod) {
        int iron = 0;
        for (int i = 0; i < IRON_GEAR.length; i++) {
            if (!hasGearPiece(mod, i)) iron += IRON_GEAR_COST[i];
        }
        return iron;
    }

    /** Ingots for the missing pieces the held iron covers, best first, after the tools have had theirs. */
    private static int affordableIronGear(AltoClef mod) {
        ItemStorageTracker items = mod.getItemStorage();
        int left = items.getItemCount(Items.RAW_IRON) + items.getItemCount(Items.IRON_INGOT)
                - Math.max(0, missingCoreIron(mod));
        int iron = 0;
        for (int i = 0; i < IRON_GEAR.length; i++) {
            if (hasGearPiece(mod, i) || iron + IRON_GEAR_COST[i] > left) continue;
            iron += IRON_GEAR_COST[i];
        }
        return iron;
    }

    /** Ingots the tools come first for: the gear must not eat the pickaxe or the bucket. */
    private static int missingCoreIron(AltoClef mod) {
        ItemStorageTracker items = mod.getItemStorage();
        int needed = CORE_IRON;
        if (items.hasItem(Items.FLINT_AND_STEEL)) needed--;
        if (hasItem(mod, Items.SHIELD)) needed--;
        if (items.hasItem(Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE)) needed -= 3;
        return needed - Math.min(items.getItemCount(Items.BUCKET, Items.WATER_BUCKET, Items.LAVA_BUCKET), 2) * 3;
    }

    /** Counts the time gear alone keeps us in the overworld. Called once a tick while gathering. */
    private void tickIronGearBudget(AltoClef mod) {
        long now = System.currentTimeMillis();
        if (!ironGearGivenUp && missingIronGear(mod) > 0 && missingCoreIron(mod) <= 1) {
            if (ironGearLastMs > 0) ironGearSpentMs += Math.min(1000, now - ironGearLastMs);
            if (ironGearSpentMs > IRON_GEAR_BUDGET_MS) {
                ironGearGivenUp = true;
                Debug.logMessage("No full iron gear within " + IRON_GEAR_BUDGET_MS / 1000 + " s, "
                        + missingIronGear(mod) + " ingots short; going on without it");
            }
        }
        ironGearLastMs = now;
    }

    private static boolean hasAnyGoldArmor(AltoClef mod) {
        return mod.getItemStorage().hasItem(Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE,
                Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS);
    }
    /** The night's shelter when there is no bed (see the sleep branch). */
    private adris.altoclef.tasks.movement.NightShelterTask nightShelterTask;
    /** Time spent on the bed hunt today (see the bed priority task); capped per day. */
    private long bedHuntDay = -1, bedHuntSpentMs, bedHuntLastMs;
    private static final long BED_HUNT_BUDGET_MS = 180_000;
    /**
     * Time allowed per night to get into a bed that is at hand; after it the night is waited out
     * like a bedless one. full51 and a full52 resume spent whole nights on "Placing a bed nearby"
     * on the surface, losing health to mobs (14.6 -> 6.6), because nothing ever gave up on it.
     * In game ticks, and forty seconds: post88 (2026-12-28) had grass on every side and a bed in the pack, was
     * called away by a creeper and a skeleton each time it chose a site, and was dead a hundred blocks on.
     */
    private static final long SLEEP_TRY_BUDGET_TICKS = 800;
    private long sleepTryNight = -1, sleepTryStart;

    /** True once this night's attempt to sleep has used up SLEEP_TRY_BUDGET_TICKS. */
    private boolean sleepGivenUpTonight(AltoClef mod) {
        long night = mod.getWorld().getTimeOfDay() / 24000;
        long now = mod.getWorld().getTime();
        if (night != sleepTryNight) {
            sleepTryNight = night;
            sleepTryStart = now;
        }
        return !mod.getPlayer().isSleeping() && now - sleepTryStart > SLEEP_TRY_BUDGET_TICKS;
    }
    private static final int NETHER_MIN_FOOD_UNITS = 16;
    private static final int NETHER_FOOD_UNITS = 40;
    /** Pieces of raw meat worth stopping for, how far a hostile must be, and how often to ask again. */
    private static final int RAW_BATCH = 4;
    private static final double QUIET_RADIUS = 20;
    /** Cooking takes a minute or more, a blaze spawner makes four in thirty seconds. */
    private static final double SPAWNER_RADIUS = 28;
    private static final long COOK_RETRY_MS = 60_000;
    private long cookAskedMs;

    /**
     * Nobody hostile near and not on fire. A furnace is no place to be shot at: post12, 2026-12-23,
     * went from 19 health to none in its screen, twelve blocks from the spawner, and the open screen
     * kept the walls from going up.
     */
    private static boolean quiet(AltoClef mod) {
        var player = mod.getPlayer();
        return !player.isOnFire() && !player.isInLava() && player.hurtTime == 0
                && mod.getEntityTracker().getHostiles().stream().noneMatch(h -> h.isInRange(player, QUIET_RADIUS));
    }

    /**
     * Raw meat is cooked before it is needed. Healing behind walls eats whatever is there, and raw mutton
     * gives a third of the hunger and an eighth of the saturation of cooked. post7 replay 2 (2026-12-23)
     * went into the fortress with fourteen raw pieces, ate all of them raw in ten minutes and left for the
     * Overworld with one blaze rod. The rule below 16 units comes too late: by then it is eaten.
     */
    private Task cookRawMeatWhileQuiet(AltoClef mod) {
        long now = System.currentTimeMillis();
        if (now - cookAskedMs < COOK_RETRY_MS) return null;
        var player = mod.getPlayer();
        if (mod.getItemStorage().getItemCountInventoryOnly(Items.BEEF, Items.PORKCHOP, Items.MUTTON,
                Items.CHICKEN, Items.RABBIT) < RAW_BATCH
                || player.getHealth() < 14 || !player.isOnGround() || !quiet(mod)
                || adris.altoclef.tasks.movement.ClimbFortressPierTask.inShaft(mod)
                || mod.getBlockScanner().anyFoundWithinDistance(SPAWNER_RADIUS, Blocks.SPAWNER)) {
            return null;
        }
        cookAskedMs = now;
        Task task = CollectFoodTask.cookFromSupplies(mod);
        if (task != null) Debug.logMessage("Nether: quiet here, cooking the raw meat");
        return task;
    }
    private final TimerGame changedTaskTimer = new TimerGame(3);
    private final TimerGame forcedTaskTimer = new TimerGame(10);
    private final List<BlockPos> blacklistedChests = new LinkedList<>();
    private final TimerGame fortressTimer = new TimerGame(20);
    private final AltoClef mod;
    private PriorityTask lastGather = null;
    private Task lastTask = null;
    private ClientPlayerEntity resourcePlayer = null;
    private boolean pickupFurnace = false;
    private boolean pickupSmoker = false;
    private boolean pickupCrafting = false;
    private Task rePickupTask = null;
    private Task searchTask = null;
    private final ExploreChunksTask fortressSearch = new ExploreChunksTask(
            adris.altoclef.tasks.movement.StructureGrid.netherComplexes());
    private boolean hasRods = false;
    private boolean gotToBiome = false;
    private GetRidOfExtraWaterBucketTask getRidOfExtraWaterBucketTask = null;
    private boolean gettingPearls = false;
    private SafeNetherPortalTask safeNetherPortalTask;
    private boolean escaped = false;
    private boolean gotToFortress = false;
    /** Close enough for the scanner to see the bricks again. */
    private static final int FORTRESS_NEAR = 32;
    private static final int FORTRESS_BRICKS_NEAR = 40;
    private Task fortressReturn;

    private static final double SPAWNER_NEAR = 48;

    private static boolean blazeSpawnerNear(AltoClef mod) {
        return mod.getBlockScanner().getNearestBlock(Blocks.SPAWNER)
                .filter(p -> WorldHelper.getSpawnerEntity(p) instanceof net.minecraft.entity.mob.BlazeEntity)
                .filter(p -> p.isWithinDistance(mod.getPlayer().getPos(), SPAWNER_NEAR)).isPresent();
    }

    /** Back to the fortress the scanner has forgotten, or null when it is in sight or was never seen. */
    private Task returnToFortress(AltoClef mod, double bricksDistance) {
        var memory = mod.getChunkTracker();
        // Bricks far off come and go with every few steps, and are not the mark the return is heading for:
        // the two goals took turns for 18 minutes on one spot (post18, 2026-12-24).
        boolean far = bricksDistance > FORTRESS_BRICKS_NEAR;
        BlockPos seen = memory.fortress();
        if (Double.isFinite(bricksDistance) && !(far && seen != null)) {
            // The spawner is the better mark: the bricks nearest to the body move with it.
            BlockPos mark = mod.getBlockScanner().getNearestBlock(Blocks.SPAWNER)
                    .filter(p -> WorldHelper.getSpawnerEntity(p) instanceof net.minecraft.entity.mob.BlazeEntity)
                    .orElse(memory.fortress() == null
                            ? mod.getBlockScanner().getNearestBlock(Blocks.NETHER_BRICKS).orElse(null) : null);
            if (mark != null) memory.rememberFortress(mark);
            fortressReturn = null;
            return null;
        }
        BlockPos known = memory.fortress();
        if (known == null || known.isWithinDistance(mod.getPlayer().getPos(), FORTRESS_NEAR)) return null;
        if (fortressReturn == null) {
            Debug.logMessage("Nether: back to the fortress at " + known.toShortString());
            fortressReturn = new GetWithinRangeOfBlockTask(known, FORTRESS_NEAR - 4);
        }
        return fortressReturn;
    }
    private GetWithinRangeOfBlockTask cachedFortressTask = null;
    private boolean resetFortressTask = false;
    private BlockPos prevPos = null;
    private Task goToNetherTask = new DefaultGoToDimensionTask(Dimension.NETHER); // To keep the portal build cache.
    private boolean dragonIsDead = false;
    private BlockPos endPortalCenterLocation;
    private boolean ranStrongholdLocator;
    private boolean endPortalOpened;
    private BlockPos bedSpawnLocation;
    private int cachedFilledPortalFrames = 0;
    // Controls whether we CAN walk on the end portal.
    private Task lootTask;
    private boolean collectingEyes;
    private boolean escapingDragonsBreath = false;
    private Task getBedTask;
    private List<TaskChange> taskChanges = new ArrayList<>();
    private PriorityTask prevLastGather = null;
    private BlockPos biomePos = null;
    /** Farther than this from any forest block, the way there starts again. The hunt itself moves up to 48. */
    private static final double FOREST_LEFT = 64;
    private static final long PEARL_WAIT_MS = 30_000, PEARL_WANDER_MS = 60_000;
    private Task pearlWander = null;
    private long pearlWaitMs, pearlTickMs;

    public BeatMinecraftTask(AltoClef mod) {
        this.mod = mod;

        locateStrongholdTask = new GoToStrongholdPortalTask(config.targetEyes);
        buildMaterialsTask = new GetBuildingMaterialsTask(config.buildMaterialCount);
        uselessItems = new UselessItems(config);

        SetGammaCommand.changeGamma(20d);

        // A WARNING MUST NOT ABORT THE COMMAND. `@gamer` issued before the world finishes
        // loading — which is exactly what happens when a script connects and starts the bot in
        // one breath — made getWorld() null here and threw a NullPointerException out of the
        // CONSTRUCTOR. The task never existed, the bot sat "busy" and motionless, and the smoke
        // test recorded it as a pathfinding failure: measured 5 minutes, one distinct position,
        // zero items, with the walker never once active (WALKMODE off=10503 bfs=97).
        // The difficulty check is a courtesy message. It waits for a world; it does not get to
        // decide whether the run happens.
        if (mod.getWorld() == null) {
            mod.logWarning("World not loaded yet — skipping the difficulty check.");
        } else if (mod.getWorld().getDifficulty() != Difficulty.EASY) {
            mod.logWarning("Detected that the difficulty is other than easy!");
            if (mod.getWorld().getDifficulty() == Difficulty.PEACEFUL) {
                mod.logWarning("No mobs spawn on peaceful difficulty, so the bot will not be able to beat the game. Please change it!");
            } else {
                mod.logWarning("This could cause the bot to die sooner, please consider changing it...");
            }
        }

        ItemStorageTracker itemStorage = mod.getItemStorage();

        gatherResources.add(new MineBlockPriorityTask(
                ItemHelper.itemsToBlocks(ItemHelper.LOG), ItemHelper.LOG, MiningRequirement.STONE,
                new DistanceItemPriorityCalculator(1050, 450, 5, 4, 10),

                a -> itemStorage.hasItem(Items.STONE_AXE, Items.IRON_AXE, Items.GOLDEN_AXE, Items.DIAMOND_AXE)
                        && itemStorage.getItemCount(ItemHelper.LOG) < 5
        ));

        addOreMiningTasks();
        addCollectFoodTask(mod);

        // gear
        addStoneToolsTasks();
        addPickaxeTasks(mod);
        addDiamondArmorTasks(mod);
        addLootChestsTasks(mod);
        addPickupImportantItemsTask(mod);

        gatherResources.add(new MineBlockPriorityTask(new Block[]{Blocks.GRAVEL}, new Item[]{Items.FLINT}, MiningRequirement.STONE,
                new DistanceItemPriorityCalculator(17500, 7500, 5, 1, 1),
                a -> itemStorage.hasItem(Items.STONE_SHOVEL) && !itemStorage.hasItem(Items.FLINT_AND_STEEL)
        ));

        gatherResources.add(new MineBlockPriorityTask(ItemHelper.itemsToBlocks(ItemHelper.BED), ItemHelper.BED, MiningRequirement.HAND,
                new DistanceItemPriorityCalculator(25_000, 25_000, 5, getTargetBeds(mod), getTargetBeds(mod))
        ));

        // ⛔ A BED BY DAY WHEN SHEEP ARE AROUND (2026-09-28). Without one, the night is either
        // worked through on the surface (where the rung-bucket replays lost 20 -> 1.7 health and
        // full47 died) or waited out underground, which full48 measured at about nine minutes of
        // every twenty. Sleeping skips it in seconds. Beds used to come only from villages
        // (MineBlockPriorityTask above); three sheep are usually closer. By day only -- chasing
        // sheep at night is the surface work the shelter exists to avoid.
        gatherResources.add(new ActionPriorityTask(a -> {
            Pair<Task, Double> pair = new Pair<>(null, Double.NEGATIVE_INFINITY);
            if (!config.sleepThroughNight || WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) return pair;
            if (a.getItemStorage().hasItem(ItemHelper.BED) || WorldHelper.canSleep()) return pair;
            // Not before iron tools, and not more than a few minutes a day. full50: the bed task
            // took 4.5 minutes of the first day, before any iron, and brought no bed; the night
            // then came with stone tools. A bed is worth a short detour, not the day.
            if (!a.getItemStorage().hasItem(Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE)) return pair;
            long day = a.getWorld().getTimeOfDay() / 24000L;
            if (day != bedHuntDay) {
                bedHuntDay = day;
                bedHuntSpentMs = 0;
            }
            if (bedHuntSpentMs > BED_HUNT_BUDGET_MS) return pair;
            if (getOneBedTask.isActive()) {
                long now = System.currentTimeMillis();
                if (bedHuntLastMs > 0) bedHuntSpentMs += Math.min(1000, now - bedHuntLastMs);
                bedHuntLastMs = now;
            } else {
                bedHuntLastMs = 0;
            }
            // Three of ONE colour: with a mixed three the recipe never matched, and the errand wandered
            // "for Infinity" at 350 for six minutes (post15, 2026-12-23).
            int wool = java.util.Arrays.stream(ItemHelper.WOOL)
                    .mapToInt(w -> a.getItemStorage().getItemCount(w)).max().orElse(0);
            boolean sheepNear = a.getEntityTracker().getClosestEntity(a.getPlayer().getPos(),
                    net.minecraft.entity.passive.SheepEntity.class)
                    .map(e -> e.squaredDistanceTo(a.getPlayer()) < 48 * 48).orElse(false);
            if (wool < 3 && !sheepNear) return pair;
            pair.setLeft(getOneBedTask);
            pair.setRight(wool >= 3 ? 350d : 180d);
            return pair;
        }));

        gatherResources.add(new CraftItemPriorityTask(200, getRecipeTarget(Items.SHIELD),
                a -> itemStorage.hasItem(Items.IRON_INGOT)
        ));

        // From the catalogue, not the recipe book: a new player has not unlocked the bucket when this list
        // is built, so the book gave a null recipe and the client crashed once six ingots were ready
        // (first playthrough from an empty inventory, 2026-12-27).
        gatherResources.add(new CraftItemPriorityTask(300, getRecipeTarget(Items.BUCKET, 2),
                a -> itemStorage.getItemCount(Items.IRON_INGOT) >= 6)
        );

        gatherResources.add(new CraftItemPriorityTask(100, getRecipeTarget(Items.FLINT_AND_STEEL),
                a -> itemStorage.hasItem(Items.IRON_INGOT) && itemStorage.hasItem(Items.FLINT)
        ));

        gatherResources.add(new CraftItemPriorityTask(330, getRecipeTarget(Items.DIAMOND_SWORD), a -> itemStorage.getItemCount(Items.DIAMOND) >= 2 && StorageHelper.miningRequirementMet(MiningRequirement.DIAMOND)));
        for (int i = 0; i < IRON_GEAR.length; i++) {
            final int piece = i;
            gatherResources.add(new CraftItemPriorityTask(345 - i, getRecipeTarget(IRON_GEAR[i]),
                    a -> !hasGearPiece(a, piece) && itemStorage.getItemCount(Items.IRON_INGOT)
                            >= IRON_GEAR_COST[piece] + (missingCoreIron(a) <= 1 ? 0 : missingCoreIron(a))));
        }
        gatherResources.add(new CraftItemPriorityTask(400, getRecipeTarget(Items.GOLDEN_HELMET), a -> itemStorage.getItemCount(Items.GOLD_INGOT) >= 5));

        addSleepTask(mod);

        gatherResources.add(new ActionPriorityTask(a -> {
            Pair<Task, Double> pair = new Pair<>(TaskCatalogue.getItemTask(Items.WATER_BUCKET, 1), Double.NEGATIVE_INFINITY);

            if (itemStorage.hasItem(Items.WATER_BUCKET) || hasItem(mod, Items.WATER_BUCKET))
                return pair;

            Optional<BlockPos> optionalPos = mod.getBlockScanner().getNearestBlock(
                    pos -> adris.altoclef.tasks.resources.CollectBucketLiquidTask.isSafeSource(mod, Blocks.WATER, pos),
                    Blocks.WATER);
            if (optionalPos.isEmpty()) return pair;

            double distance = Math.sqrt(BlockPosVer.getSquaredDistance(optionalPos.get(),mod.getPlayer().getPos()));
            if (distance > 55) return pair;

            pair.setRight(10 / distance * 77.3);

            return pair;
        }, a -> itemStorage.hasItem(Items.BUCKET), false, true, true));

        addSmeltTasks(mod);
        addCookFoodTasks(mod);
    }

    /**
     * Returns the BeatMinecraftConfig instance.
     * If it is not already initialized, it initializes and returns a new instance.
     *
     * @return the BeatMinecraftConfig instance
     */
    public static BeatMinecraftConfig getConfig() {
        if (config == null) {
            Debug.logInternal("Initializing BeatMinecraftConfig");
            config = new BeatMinecraftConfig();
        }
        return config;
    }

    /**
     * Retrieves the frame blocks surrounding the end portal center.
     *
     * @param endPortalCenter the center position of the end portal
     * @return a list of block positions representing the frame blocks
     */
    private static List<BlockPos> getFrameBlocks(AltoClef mod,BlockPos endPortalCenter) {
        List<BlockPos> frameBlocks = new ArrayList<>();

        for (BlockPos pos : mod.getBlockScanner().getKnownLocations(Blocks.END_PORTAL_FRAME)) {
            // distance is arbitrary for now, dont think this can run into any edge cases in a normal mc world
            if (pos.isWithinDistance(endPortalCenter, 20)) {
                frameBlocks.add(pos);
            }
        }

        Debug.logInternal("Frame blocks: " + frameBlocks);

        return frameBlocks;
    }

    /**
     * Combines multiple arrays of ItemTarget objects into a single array.
     *
     * @param targets The arrays of ItemTarget objects to combine.
     * @return The combined array of ItemTarget objects.
     */
    private static ItemTarget[] combine(ItemTarget[]... targets) {
        List<ItemTarget> combinedTargets = new ArrayList<>();

        for (ItemTarget[] targetArray : targets) {
            combinedTargets.addAll(Arrays.asList(targetArray));
        }

        Debug.logInternal("Combined Targets: " + combinedTargets);

        ItemTarget[] combinedArray = combinedTargets.toArray(new ItemTarget[0]);
        Debug.logInternal("Combined Array: " + Arrays.toString(combinedArray));

        return combinedArray;
    }

    /**
     * Checks if the End Portal Frame at the given position is filled with an Eye of Ender.
     *
     * @param mod The AltoClef mod instance.
     * @param pos The position of the End Portal Frame.
     * @return True if the End Portal Frame is filled, false otherwise.
     */
    private static boolean isEndPortalFrameFilled(AltoClef mod, BlockPos pos) {
        if (!mod.getChunkTracker().isChunkLoaded(pos)) {
            Debug.logInternal("Chunk is not loaded");
            return false;
        }


        BlockState blockState = mod.getWorld().getBlockState(pos);
        if (blockState.getBlock() != Blocks.END_PORTAL_FRAME) {
            Debug.logInternal("Block is not an End Portal Frame");
            return false;
        }

        boolean isFilled = blockState.get(EndPortalFrameBlock.EYE);

        Debug.logInternal("End Portal Frame is " + (isFilled ? "filled" : "not filled"));
        return isFilled;
    }

    /**
     * Checks if a task is running eg. task is active and not finished.
     *
     * @param mod  The AltoClef mod.
     * @param task The task to check.
     * @return True if the task is running, false otherwise.
     */
    public static boolean isTaskRunning(AltoClef mod, Task task) {
        if (task == null) {
            Debug.logInternal("Task is null");
            return false;
        }

        boolean taskActive = task.isActive();
        boolean taskFinished = task.isFinished();

        Debug.logInternal("Task is not null");
        Debug.logInternal("Task is " + (taskActive ? "active" : "not active"));
        Debug.logInternal("Task is " + (taskFinished ? "finished" : "not finished"));

        return taskActive && !taskFinished;
    }

    // InventoryBehavior.java:108-130 defers optional inventory work and
    // uses one slot transaction. In gamer_mine_chamber, tidying the pack
    // mid-dig dropped the same two sand five times and the spare pick six
    // times in 14 s. Actual space requests still use EnsureFreeInventorySlotTask.
    private static boolean canTidyPack(AltoClef mod) {
        ClientPlayerEntity player = mod.getPlayer();
        return player.currentScreenHandler == player.playerScreenHandler
                && player.getInventory().getEmptySlot() < 0
                && StorageHelper.getItemStackInCursorSlot().isEmpty()
                && !player.isUsingItem() && !mod.getControllerExtras().isBreakingBlock()
                && Nav.isExecutingRoute() && player.isOnGround()
                && player.getVelocity().horizontalLengthSquared() > 0.01
                && mod.getWorld().isSkyVisible(player.getBlockPos().up());
    }

    public static void throwAwayItems(AltoClef mod, Item... items) {
        if (canTidyPack(mod))
            throwAwaySlots(mod, mod.getItemStorage().getSlotsWithItemPlayerInventory(false, items));
    }

    /** Item types this task has asked to throw away, by name. Read over py4j as thrown=[...]. */
    public static final java.util.Map<String, Integer> thrownByType =
            java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>());
    public static String thrownDump() {
        synchronized (thrownByType) {
            if (thrownByType.isEmpty()) return "none";
            return thrownByType.entrySet().stream()
                    .sorted((x, y) -> y.getValue() - x.getValue())
                    .limit(5)
                    .map(e -> e.getKey() + "x" + e.getValue())
                    .reduce((x, y) -> x + " " + y).orElse("none");
        }
    }

    public static void throwAwaySlots(AltoClef mod, List<Slot> slots) {
        if (!canTidyPack(mod)) return;
        Slot hand = adris.altoclef.util.slots.PlayerSlot.getEquipSlot();
        for (Slot slot : slots) {
            if (Slot.isCursor(slot) || slot.equals(hand) || slot.getInventorySlot() < 0
                    || slot.getInventorySlot() >= 36 || !slot.isSlotInPlayerInventory()) continue;
            ItemStack stack = StorageHelper.getItemStackInSlot(slot);
            if (!ItemHelper.canThrowAwayStack(mod, stack)) continue;
            String name = stack.getItem().getTranslationKey().replace("item.minecraft.", "")
                    .replace("block.minecraft.", "");
            // THROW with button one acts on the entire stack without putting
            // it on the crafting cursor, even for one non-stackable tool.
            mod.getSlotHandler().clickSlot(slot, 1, SlotActionType.THROW);
            thrownByType.merge(name, 1, Integer::sum);
            return;
        }
    }

    public static boolean hasItem(AltoClef mod, Item item) {
        ClientPlayerEntity player = mod.getPlayer();
        PlayerInventory inv = player.getInventory();
        //#if MC >= 12111
        //$$ for (int i = 0; i < 41; ++i) {
        //$$     if (inv.getStack(i).getItem().equals(item)) return true;
        //$$ }
        //#else
        List<DefaultedList<ItemStack>> combinedInventory = List.of(inv.main, inv.armor, inv.offHand);

        for (List<ItemStack> list : combinedInventory) {
            for (ItemStack itemStack : list) {
                if (itemStack.getItem().equals(item)) return true;
            }
        }
        //#endif

        return false;
    }

    //TODO move to ItemHelper
    public static int getCountWithCraftedFromOre(AltoClef mod, Item item) {
        ItemStorageTracker itemStorage = mod.getItemStorage();

        if (item == Items.COAL) {
            return itemStorage.getItemCount(item);
        } else if (item == Items.RAW_IRON) {
            int count = itemStorage.getItemCount(Items.RAW_IRON, Items.IRON_INGOT);
            count += itemStorage.getItemCount(Items.BUCKET, Items.WATER_BUCKET, Items.LAVA_BUCKET, Items.AXOLOTL_BUCKET, Items.POWDER_SNOW_BUCKET) * 3;
            count += hasItem(mod, Items.SHIELD) ? 1 : 0;
            count += hasItem(mod, Items.FLINT_AND_STEEL) ? 1 : 0;

            count += hasItem(mod, Items.IRON_PICKAXE) ? 3 : 0;

            count += hasItem(mod, Items.IRON_HELMET) ? 5 : 0;
            for (int i = 0; i < IRON_GEAR.length; i++) {
                if (hasGearPiece(mod, i)) count += IRON_GEAR_COST[i];
            }

            return count;
        } else if (item == Items.RAW_GOLD) {
            int count = itemStorage.getItemCount(Items.RAW_GOLD, Items.GOLD_INGOT);
            count += hasItem(mod, Items.GOLDEN_PICKAXE) ? 3 : 0;

            count += hasItem(mod, Items.GOLDEN_HELMET) ? 5 : 0;
            count += hasItem(mod, Items.GOLDEN_CHESTPLATE) ? 8 : 0;
            count += hasItem(mod, Items.GOLDEN_LEGGINGS) ? 7 : 0;
            count += hasItem(mod, Items.GOLDEN_BOOTS) ? 4 : 0;

            return count;
        } else if (item == Items.DIAMOND) {
            int count = itemStorage.getItemCount(Items.DIAMOND);
            count += hasItem(mod, Items.DIAMOND_SWORD) ? 2 : 0;
            count += hasItem(mod, Items.DIAMOND_PICKAXE) ? 3 : 0;

            count += hasItem(mod, Items.DIAMOND_HELMET) ? 5 : 0;
            count += hasItem(mod, Items.DIAMOND_CHESTPLATE) ? 8 : 0;
            count += hasItem(mod, Items.DIAMOND_LEGGINGS) ? 7 : 0;
            count += hasItem(mod, Items.DIAMOND_BOOTS) ? 4 : 0;

            return count;
        }

        throw new IllegalStateException("Invalid ore item: " + item);
    }

    private static Block[] mapOreItemToBlocks(Item item) {
        if (item.equals(Items.RAW_IRON)) {
            return new Block[]{Blocks.DEEPSLATE_IRON_ORE, Blocks.IRON_ORE};
        } else if (item.equals(Items.RAW_GOLD)) {
            return new Block[]{Blocks.DEEPSLATE_GOLD_ORE, Blocks.GOLD_ORE};
        } else if (item.equals(Items.DIAMOND)) {
            return new Block[]{Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.DIAMOND_ORE};
        } else if (item.equals(Items.COAL)) {
            return new Block[]{Blocks.DEEPSLATE_COAL_ORE, Blocks.COAL_ORE};
        }

        throw new IllegalStateException("Invalid ore: " + item);
    }

    private void addSleepTask(AltoClef mod) {
        boolean[] skipNight = new boolean[]{false};

        gatherResources.add(new ActionPriorityTask(a -> new PlaceBedAndSetSpawnTask(),
                () -> {
                    if (!WorldHelper.canSleep()) {
                        skipNight[0] = false;
                        return Double.NEGATIVE_INFINITY;
                    }

                    if (lastTask instanceof PlaceBedAndSetSpawnTask && lastTask.isFinished()) {
                        skipNight[0] = true;
                        mod.log("Failed to sleep :(");
                        mod.log("Skipping night");
                    }
                    if (skipNight[0]) return Double.NEGATIVE_INFINITY;

                    Optional<BlockPos> pos = mod.getBlockScanner().getNearestBlock(ItemHelper.itemsToBlocks(ItemHelper.BED));
                    if (pos.isPresent() && pos.get().isWithinDistance(mod.getPlayer().getPos(), 30)) return 1_000_000;

                    return Double.NEGATIVE_INFINITY;
                }
        ));
    }

    // FIXME again, this is stupid.. but without a rewrite I cant use CraftingRecipeTracker due to the fact some recipes arent catalogued :')
    private RecipeTarget getRecipeTarget(Item item) {
        return getRecipeTarget(item, 1);
    }

    private RecipeTarget getRecipeTarget(Item item, int count) {
        ResourceTask task = TaskCatalogue.getItemTask(item, count);
        if (task instanceof CraftInTableTask craftInTableTask) {
            return craftInTableTask.getRecipeTargets()[0];
        } else if (task instanceof CraftInInventoryTask craftInInventoryTask) {
            return craftInInventoryTask.getRecipeTarget();
        }

        throw new IllegalStateException("Item isn't cataloged");
        //  return mod.getCraftingRecipeTracker().getFirstRecipeTarget(item, 1);
    }

    private static boolean hasMeleeWeapon(AltoClef mod) {
        for (Item w : new Item[]{Items.WOODEN_SWORD, Items.STONE_SWORD, Items.IRON_SWORD, Items.GOLDEN_SWORD,
                Items.DIAMOND_SWORD, Items.NETHERITE_SWORD, Items.WOODEN_AXE, Items.STONE_AXE, Items.IRON_AXE,
                Items.DIAMOND_AXE, Items.NETHERITE_AXE}) {
            if (mod.getItemStorage().hasItem(w)) return true;
        }
        return false;
    }

    private void addPickupImportantItemsTask(AltoClef mod) {
        List<Item> importantItems = List.of(Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE, Items.GOLDEN_HELMET, Items.DIAMOND_SWORD,
                Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS, Items.FLINT_AND_STEEL,
                Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS, Items.IRON_SWORD);

        gatherResources.add(new ActionPriorityTask(mod1 -> {
            Pair<Task, Double> pair = new Pair<>(null, 0d);

            for (Item item : importantItems) {
                if (item == Items.IRON_PICKAXE && mod1.getItemStorage().hasItem(Items.DIAMOND_PICKAXE)) continue;
                // The iron sword is thrown out once there is a diamond one; do not go back for it.
                int gear = java.util.Arrays.asList(IRON_GEAR).indexOf(item);
                if (gear >= 0 && hasGearPiece(mod1, gear)) continue;

                if (!mod1.getItemStorage().hasItem(item) && mod1.getEntityTracker().itemDropped(item)) {
                    pair.setLeft(new PickupDroppedItemTask(item, 1));
                    // ⛔ NOT UNARMED INTO THE DARK WHERE IT JUST DIED (2026-09-24, full playthrough).
                    // The dropped gear lies where the body died, and that is where whatever killed it
                    // still is. At 8000 this run outranked everything, weapons included, so the bot
                    // respawned empty and walked straight back: measured on a recorded run from
                    // scratch -- killed underground at y~-2 carrying diamond gear, respawned at the
                    // spawn, "Pickup Dropped Items: diamond_pickaxe" at 8000, back down the cave with
                    // nothing in hand (y 125 -> 69 -> 39), "slain by Spider"; respawn, same again,
                    // "slain by Spider". Earlier frontier runs looped the same way on zombies. So at
                    // NIGHT with NO WEAPON the recovery waits below the wooden tools (400), which
                    // include a sword; by day, or armed, it still goes at once -- drops despawn in five
                    // minutes and the gear is worth the walk when the walk is survivable.
                    boolean armed = hasMeleeWeapon(mod1);
                    long tod = mod1.getWorld().getTimeOfDay() % 24000L;
                    boolean night = tod >= 13000L && tod <= 23000L;
                    pair.setRight(!armed && night ? 300d : 8000d);

                    return pair;
                }
            }

            return pair;
        }));
    }

    //TODO add some checks for how many food we already have, how hungry we are etc...
    private void addCookFoodTasks(AltoClef mod) {
        gatherResources.add(new ActionPriorityTask(a -> {
            Pair<Task, Double> pair = new Pair<>(null, Double.NEGATIVE_INFINITY);

            int rawFoodCount = a.getItemStorage().getItemCount(ItemHelper.RAW_FOODS);
            int readyFoodCount = a.getItemStorage().getItemCount(ItemHelper.COOKED_FOODS) + a.getItemStorage().getItemCount(Items.BREAD);

            double priority = rawFoodCount >= 8 ? 450 : rawFoodCount * 25;

            if (lastTask instanceof SmeltInSmokerTask || adris.altoclef.tasks.container.CookFood.isCooking(lastTask)) {
                priority = Double.POSITIVE_INFINITY;
            }

            if (readyFoodCount > 5 && priority < Double.POSITIVE_INFINITY) {
                // always smelt the food at some point
                // smelt all at once to waste as little coal as possible
                priority = 0.01;
            }

            for (CollectMeatTask.CookableFoodTarget cookable : COOKABLE_FOODS) {
                int rawCount = a.getItemStorage().getItemCount(cookable.getRaw());
                if (rawCount == 0) continue;

                int toSmelt = rawCount + a.getItemStorage().getItemCount(cookable.getCooked());

                SmeltTarget target = new SmeltTarget(new ItemTarget(cookable.cookedFood, toSmelt), new ItemTarget(cookable.rawFood, rawCount));

                pair.setLeft(adris.altoclef.tasks.container.CookFood.task(a, target, false));
                pair.setRight(priority);

                return pair;
            }

            return pair;
        }, a -> StorageHelper.miningRequirementMet(MiningRequirement.STONE), true, false, false));
    }

    private void addSmeltTasks(AltoClef mod) {
        ItemStorageTracker itemStorage = mod.getItemStorage();

        gatherResources.add(new ActionPriorityTask(a -> {
            Pair<Task, Double> pair = new Pair<>(null, Double.NEGATIVE_INFINITY);

            boolean hasSufficientPickaxe = itemStorage.hasItem(Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE);

            int neededIron = missingCoreIron(mod);
            if (gearFromHeldIron || ironGearGivenUp) {
                int gear = affordableIronGear(mod);
                if (gear > 0) neededIron = Math.max(0, neededIron) + gear;
                else gearFromHeldIron = false;
            }
            // The tools are made; the gear is smelted in one go once there is iron for all of it.
            else if (neededIron <= 1) {
                int gear = missingIronGear(mod);
                int raw = itemStorage.getItemCount(Items.RAW_IRON) + itemStorage.getItemCount(Items.IRON_INGOT);
                if (gear > 0 && raw >= gear + neededIron) neededIron += gear;
            }

            int count = itemStorage.getItemCount(Items.RAW_IRON);
            int ingots = itemStorage.getItemCount(Items.IRON_INGOT);
            // Smelt targets count the total desired output, including existing ingots.
            // Do not schedule an already-satisfied target just because raw iron remains.
            if (ingots >= neededIron) return pair;
            int includedCount = count + ingots;

            if ((!hasSufficientPickaxe && includedCount >= 3) || (!hasItem(mod, Items.SHIELD) && includedCount >= 1) || includedCount >= neededIron) {
                int toSmelt = Math.min(includedCount, neededIron);
                if (toSmelt <= 0) return pair;

                pair.setLeft(new SmeltInFurnaceTask(new SmeltTarget(new ItemTarget(Items.IRON_INGOT, toSmelt), new ItemTarget(Items.RAW_IRON, toSmelt))));
                pair.setRight(350d);
                return pair;
            }


            return pair;
        }, a -> itemStorage.hasItem(Items.RAW_IRON), true, false, false));

        gatherResources.add(new ActionPriorityTask(
                a -> new SmeltInFurnaceTask(new SmeltTarget(new ItemTarget(Items.GOLD_INGOT, 5), new ItemTarget(Items.RAW_GOLD, 5))),
                () -> 140, a -> itemStorage.getItemCount(Items.RAW_GOLD, Items.GOLD_INGOT) >= 5 && !itemStorage.hasItem(Items.GOLDEN_HELMET),
                true, true, false
        ));

    }

    private void addLootChestsTasks(AltoClef mod) {
        // TODO lower priority is player already has most of the items
        gatherResources.add(new ActionPriorityTask(a -> {
            Pair<Task, Double> pair = new Pair<>(null, Double.NEGATIVE_INFINITY);

            Optional<BlockPos> chest = locateClosestUnopenedChest(mod);
            if (chest.isEmpty()) {
                return pair;
            }

            double dst = Math.sqrt(BlockPosVer.getSquaredDistance(chest.get(),mod.getPlayer().getPos()));
            pair.setRight(30d / dst * 175);
            pair.setLeft(new GetToBlockTask(chest.get().up()));

            return pair;
        }, a -> true, false, false, true));


        gatherResources.add(new ActionPriorityTask(m -> {
            Pair<Task, Double> pair = new Pair<>(null, Double.NEGATIVE_INFINITY);

            Optional<BlockPos> chest = locateClosestUnopenedChest(mod);
            if (chest.isEmpty()) return pair;

            if (LookHelper.cleanLineOfSight(mod.getPlayer(), chest.get(), 10) && chest.get().isWithinDistance(mod.getPlayer().getEyePos(), 5)) {
                pair.setLeft(new LootContainerTask(chest.get(), lootableItems(mod), noCurseOfBinding));
                pair.setRight(Double.POSITIVE_INFINITY);
            }

            return pair;
        }, a -> true, true, false, true));

    }

    /** Half a bar. Below it the bot may gather food without waiting for stone tools and a sword —
     *  see the gate in {@link #addCollectFoodTask}. */
    private static final float LOW_HEALTH_FOOD_OVERRIDE = 10.0f;

    /** Wool positions whose surroundings have already been examined for ancient-city blocks.
     *  The answer cannot change for a fixed position, so it is asked once. */
    private final java.util.Set<BlockPos> ancientCityCheckedWool = new java.util.HashSet<>();

    private void addCollectFoodTask(AltoClef mod) {
        List<Item> food = new LinkedList<>(ItemHelper.cookableFoodMap.values());
        food.addAll(ItemHelper.cookableFoodMap.keySet());
        food.addAll(List.of(Items.WHEAT, Items.BREAD));

        gatherResources.add(new ResourcePriorityTask(
                new CollectFoodPriorityCalculator(mod, config.foodUnits, config.minFoodUnits),
                // STARVING BEATS UNARMED. The stone+sword gate is right for the OPENING — do not
                // send a barehanded bot to punch cows before it has tools. But it also means a bot
                // that gets hurt before it reaches stone tier CANNOT GO FOR FOOD AT ALL, and
                // altoclef's FoodChain has nothing to eat, so it keeps mining until it dies.
                // Measured on a live @gamer run: SIX MINUTES standing at 1.1 HP with one item in
                // the inventory, then repeated deaths.
                //
                // Below half a bar that trade inverts: food is survival, not convenience, and
                // plenty of it — bread, wheat, hay, berries, apples — needs no sword whatsoever.
                // Urgent hunger also bypasses the tool gate: waiting for damage before
                // seeking unknown food wastes the remaining reserve. Ordinary collection
                // keeps the existing equipment requirement.
                a -> (CollectFoodPriorityCalculator.needsEmergencyFood(a)
                        || a.getPlayer() != null && a.getPlayer().getHealth() <= LOW_HEALTH_FOOD_OVERRIDE
                        || StorageHelper.miningRequirementMet(MiningRequirement.STONE)
                        && mod.getItemStorage().hasItem(Items.STONE_SWORD, Items.IRON_SWORD, Items.DIAMOND_SWORD))
                        && CollectFoodTask.calculateFoodPotential(mod) < config.foodUnits,

                new CollectFoodTask(config.foodUnits), ItemTarget.of(food.toArray(new Item[]{}))
        ));

        gatherResources.add(new ActionPriorityTask(mod12 -> {
            Pair<Task, Double> pair = new Pair<>(null, 0d);

            pair.setLeft(TaskCatalogue.getItemTask(Items.WHEAT, mod12.getItemStorage().getItemCount(Items.HAY_BLOCK) * 9 + mod12.getItemStorage().getItemCount(Items.WHEAT)));

            pair.setRight(10d);
            if (StorageHelper.calculateInventoryFoodScore() < 5) {
                pair.setRight(270d);
            }

            return pair;
        }, a -> mod.getItemStorage().hasItem(Items.HAY_BLOCK)));

        gatherResources.add(new ActionPriorityTask(mod1 -> {
            Pair<Task, Double> pair = new Pair<>(null, 0d);

            pair.setLeft(TaskCatalogue.getItemTask("bread", mod1.getItemStorage().getItemCount(Items.WHEAT) / 3 + mod1.getItemStorage().getItemCount(Items.BREAD)));

            pair.setRight(5d);
            if (StorageHelper.calculateInventoryFoodScore() < 5) {
                pair.setRight(250d);
            }

            return pair;
        }, a -> mod.getItemStorage().getItemCount(Items.WHEAT) >= 3));
    }

    private void addOreMiningTasks() {
        gatherResources.add(getOrePriorityTask(Items.COAL, MiningRequirement.STONE, 1050, 250, 5, 4, 7));
        gatherResources.add(getOrePriorityTask(Items.RAW_IRON, MiningRequirement.STONE, 1050, 250, 5,
                CORE_IRON + IRON_GEAR_TOTAL, CORE_IRON + IRON_GEAR_TOTAL));
        gatherResources.add(getOrePriorityTask(Items.RAW_GOLD, MiningRequirement.IRON, 1050, 250, 5, 5, 5));
        // Was minCount 27 (full diamond armour before the nether): any known diamond ore then outranked
        // the nether for as long as the count was short, and full58 spent its last hour at y=9-13
        // mining for it. See TungstenConfig.diamondsBeforeNether.
        int diamondsNeeded = kaptainwutax.tungsten.TungstenConfig.get().diamondsBeforeNether;
        gatherResources.add(getOrePriorityTask(Items.DIAMOND, MiningRequirement.IRON, 1050, 250, 5, diamondsNeeded, Math.max(diamondsNeeded, 30)));
    }

    private PriorityTask getOrePriorityTask(Item item, MiningRequirement requirement, int multiplier, int unneededMultiplier, int unneededThreshold, int minCount, int maxCount) {
        Block[] blocks = mapOreItemToBlocks(item);

        return new MineBlockPriorityTask(blocks, new Item[]{item}, requirement,
                new DistanceOrePriorityCalculator(item, multiplier, unneededMultiplier, unneededThreshold, minCount, maxCount));
    }

    /**
     * Adds stone tools not including pickaxe
     */
    private void addStoneToolsTasks() {
        // ⛔ 520 FLAT BEATS ORE AT ANY USEFUL RANGE, AND THAT IS THE PLAYTHROUGH CEILING.
        //
        // The ore tasks look like priority 1050, double this. They are not: their calculator
        // returns (1 / distance) * 1050, while this one returns a flat 520. Ore therefore has
        // to be nearer than 1050/520 = 2.02 blocks to win.
        //
        // Measured on the bench: coal visible on 841 of 847 samples, iron on 847 of 847,
        // nearest coal 2.5 blocks and nearest iron 4.6 -- and 69% of every post-stone-tools
        // run goes to this task instead, collecting a shovel and a hoe the run never uses.
        //
        // A convenience must yield to progression. Lowered so ore wins at a working radius.
        gatherResources.add(new ResourcePriorityTask(StaticItemPriorityCalculator.of(
                kaptainwutax.tungsten.TungstenConfig.get().toolsetYieldsToOre
                        ? kaptainwutax.tungsten.TungstenConfig.get().toolsetPriorityWhenOreMatters
                        : 520),
                altoClef -> StorageHelper.miningRequirementMet(MiningRequirement.STONE),
                true, true, false,
                ItemTarget.of(Items.STONE_AXE, Items.STONE_SWORD, Items.STONE_SHOVEL, Items.STONE_HOE)
        ));

        gatherResources.add(new CraftItemPriorityTask(300, getRecipeTarget(Items.STONE_SWORD),
                a -> StorageHelper.miningRequirementMet(MiningRequirement.STONE)
                        && !mod.getItemStorage().hasItem(Items.DIAMOND_SWORD, Items.IRON_SWORD)
        ));

        gatherResources.add(new CraftItemPriorityTask(300, getRecipeTarget(Items.STONE_AXE),
                a -> StorageHelper.miningRequirementMet(MiningRequirement.STONE)
                        && !mod.getItemStorage().hasItem(Items.DIAMOND_AXE, Items.IRON_AXE)
        ));
    }

    /**
     * adds tasks for CRAFTING diamond armor from already obtained diamonds.
     * the helmet isnt crafted because we have a golden one
     */

    private void addDiamondArmorTasks(AltoClef mod) {
        gatherResources.add(new CraftItemPriorityTask(350, getRecipeTarget(Items.DIAMOND_CHESTPLATE), a -> mod.getItemStorage().getItemCount(Items.DIAMOND) >= 8));
        gatherResources.add(new CraftItemPriorityTask(300, getRecipeTarget(Items.DIAMOND_LEGGINGS), a -> mod.getItemStorage().getItemCount(Items.DIAMOND) >= 7));
        gatherResources.add(new CraftItemPriorityTask(220, getRecipeTarget(Items.DIAMOND_BOOTS), a -> mod.getItemStorage().getItemCount(Items.DIAMOND) >= 5));
    }

    private void addPickaxeTasks(AltoClef mod) {
        gatherResources.add(new ResourcePriorityTask(StaticItemPriorityCalculator.of(400),
                a -> !(mod.getItemStorage().hasItem(Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE)),
                ItemTarget.of(Items.WOODEN_PICKAXE)));

        gatherResources.add(new RecraftableItemPriorityTask(410, 10_000, getRecipeTarget(Items.STONE_PICKAXE),
                a -> {
                    // ToolSet.java:147-152. Count the durability of an actual
                    // iron pick. Asking for zero item types returns zero slots.
                    // gamer_mine_iron crafted a stone pick in both trials despite using iron
                    // on all five blocks in each trial.
                    boolean hasSafeIronPick = mod.getItemStorage().getItemStacksPlayerInventory(false)
                            .stream().anyMatch(stack -> stack.isOf(Items.IRON_PICKAXE)
                                    && !StorageHelper.shouldSaveStack(mod, Blocks.STONE, stack));

                    // ⛔ COBBLESTONE IN HAND NEEDS NO PICKAXE TO BECOME ONE (2026-10-27). The wood gate is
                    // there to MINE the cobblestone; with three already carried it only blocks the
                    // craft. Measured from repro-lava-stuck-cell: the iron pickaxe wore out 30 s in,
                    // underground, with 64 cobblestone in the inventory, and the bot spent the next
                    // five minutes on "Collecting resource: wooden_pickaxe" (priority 400) because
                    // this, at 410, read -inf until a wooden one existed.
                    boolean canGetStone = StorageHelper.miningRequirementMet(MiningRequirement.WOOD)
                            || mod.getItemStorage().getItemCount(Items.COBBLESTONE) >= 3;
                    return canGetStone && !mod.getItemStorage().hasItem(Items.STONE_PICKAXE) && !hasSafeIronPick && !mod.getItemStorage().hasItem(Items.DIAMOND_PICKAXE);
                }));

        gatherResources.add(new CraftItemPriorityTask(420, getRecipeTarget(Items.IRON_PICKAXE),
                a -> !mod.getItemStorage().hasItem(Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE) && mod.getItemStorage().getItemCount(Items.IRON_INGOT) >= 3));


        gatherResources.add(new CraftItemPriorityTask(430, getRecipeTarget(Items.DIAMOND_PICKAXE), a -> mod.getItemStorage().getItemCount(Items.DIAMOND) >= 3));
    }

    /**
     * Checks if the task is finished.
     *
     * @return True if the task is finished, false otherwise.
     */
    @Override
    public boolean isFinished() {
        if (getInstance().currentScreen instanceof CreditsScreen) {
            Debug.logInternal("isFinished - Current screen is CreditsScreen");
            return true;
        }

        if (WorldHelper.getCurrentDimension() == Dimension.OVERWORLD && dragonIsDead) {
            Debug.logInternal("isFinished - Dragon is dead in the Overworld");
            return true;
        }

        Debug.logInternal("isFinished - Returning false");
        return false;
    }

    /**
     * Checks if the mod needs building materials.
     *
     * @param mod The AltoClef mod instance.
     * @return True if building materials are needed, false otherwise.
     */
    /** Farther than this the surface at night costs more than the shelter does. */
    private static final int NIGHT_PORTAL_DISTANCE = 64;

    /**
     * Packed for the fortress, at night, with the portal in reach. The second post16 replay
     * (2026-12-23) dug in five blocks from its portal and waited two minutes for the morning.
     */
    private boolean nightPortalAtHand(AltoClef mod) {
        if (WorldHelper.getCurrentDimension() != Dimension.OVERWORLD || !WorldHelper.canSleep()
                || mod.getPlayer().getHealth() < 14 || needsBuildingMaterials(mod)
                || !mod.getItemStorage().hasItem(Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE, Items.STONE_PICKAXE)) {
            return false;
        }
        BlockPos portal = mod.getMiscBlockTracker().snapshot().get(Dimension.OVERWORLD);
        return portal != null && portal.isWithinDistance(mod.getPlayer().getPos(), NIGHT_PORTAL_DISTANCE)
                && adris.altoclef.tasks.speedrun.beatgame.prioritytask.prioritycalculators
                        .CollectFoodPriorityCalculator.readyForFortress(mod);
    }

    private boolean needsBuildingMaterials(AltoClef mod) {
        int materialCount = StorageHelper.getBuildingMaterialCount();
        boolean shouldForce = isTaskRunning(mod, buildMaterialsTask);

        // Check if the material count is below the minimum required count
        // or if the build materials task should be forced.
        if (materialCount < config.minBuildMaterialCount || shouldForce) {
            Debug.logInternal("Building materials needed: " + materialCount);
            Debug.logInternal("Force build materials: " + shouldForce);
            return true;
        } else {
            Debug.logInternal("Building materials not needed");
            return false;
        }
    }

    /**
     * Updates the cached end items based on the dropped items in the entity tracker.
     *
     * @param mod The AltoClef mod instance.
     */
    private void updateCachedEndItems(AltoClef mod) {
        List<ItemEntity> droppedItems = mod.getEntityTracker().getDroppedItems();

        // If there are no dropped items and the cache wait time has not elapsed, return.
        if (droppedItems.isEmpty() && !cachedEndItemNothingWaitTime.elapsed()) {
            Debug.logInternal("No dropped items and cache wait time not elapsed.");
            return;
        }

        // Reset the cache wait time and clear the cached end item drops.
        cachedEndItemNothingWaitTime.reset();
        cachedEndItemDrops.clear();

        for (ItemEntity entity : droppedItems) {
            Item item = entity.getStack().getItem();
            int count = entity.getStack().getCount();

            cachedEndItemDrops.put(item, cachedEndItemDrops.getOrDefault(item, 0) + count);

            Debug.logInternal("Added dropped item: " + item + " with count: " + count);
        }
    }

    /**
     * Retrieves a list of lootable items based on certain conditions.
     *
     * @param mod The AltoClef mod instance.
     * @return The list of lootable items.
     */
    private List<Item> lootableItems(AltoClef mod) {
        List<Item> lootable = new ArrayList<>();

        // Add initial lootable items
        lootable.add(Items.APPLE);
        lootable.add(Items.GOLDEN_APPLE);
        lootable.add(Items.ENCHANTED_GOLDEN_APPLE);
        lootable.add(Items.GOLDEN_CARROT);
        lootable.add(Items.OBSIDIAN);
        lootable.add(Items.STICK);
        lootable.add(Items.COAL);
        lootable.addAll(Arrays.stream(ItemHelper.LOG).toList());

        lootable.add(Items.BREAD);

        // Check if golden helmet is equipped or available in inventory
        boolean isGoldenHelmetEquipped = StorageHelper.isArmorEquipped(Items.GOLDEN_HELMET);
        boolean hasGoldenHelmet = mod.getItemStorage().hasItemInventoryOnly(Items.GOLDEN_HELMET);

        if (!mod.getItemStorage().hasItem(Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE)) {
            lootable.add(Items.IRON_PICKAXE);
        }
        if (mod.getItemStorage().getItemCount(Items.BUCKET, Items.WATER_BUCKET, Items.LAVA_BUCKET) < 2) {
            lootable.add(Items.BUCKET);
        }

        // Check if there are enough gold ingots
        boolean hasEnoughGoldIngots = mod.getItemStorage().getItemCountInventoryOnly(Items.GOLD_INGOT) >= 5;

        // Add golden helmet if not equipped or available in inventory
        if (!isGoldenHelmetEquipped && !hasGoldenHelmet) {
            lootable.add(Items.GOLDEN_HELMET);
        }


        if ((!hasEnoughGoldIngots && !isGoldenHelmetEquipped && !hasGoldenHelmet) || config.barterPearlsInsteadOfEndermanHunt) {
            lootable.add(Items.GOLD_INGOT);
        }

        // Add flint and steel and fire charge if not available in inventory
        if (!mod.getItemStorage().hasItemInventoryOnly(Items.FLINT_AND_STEEL)) {
            lootable.add(Items.FLINT_AND_STEEL);
            if (!mod.getItemStorage().hasItemInventoryOnly(Items.FIRE_CHARGE)) {
                lootable.add(Items.FIRE_CHARGE);
            }
        }

        // Add iron ingot if neither bucket nor water bucket is available in inventory
        if (!mod.getItemStorage().hasItemInventoryOnly(Items.BUCKET) && !mod.getItemStorage().hasItemInventoryOnly(Items.WATER_BUCKET)) {
            lootable.add(Items.IRON_INGOT);
        }

        // Add diamond if item targets for eye gear are not met in inventory
        if (!StorageHelper.itemTargetsMetInventory(COLLECT_EYE_GEAR_MIN)) {
            lootable.add(Items.DIAMOND);
        }

        // Add flint if not available in inventory
        if (!mod.getItemStorage().hasItemInventoryOnly(Items.FLINT)) {
            lootable.add(Items.FLINT);
        }

        Debug.logInternal("Lootable items: " + lootable); // Logging statement

        return lootable;
    }

    /**
     * Overrides the onStop method.
     * Performs necessary cleanup and logging when the task is interrupted or stopped.
     *
     * @param interruptTask The task that interrupted the current task.
     */
    @Override
    protected void onStop(Task interruptTask) {
        mod.getBehaviour().pop();

        Debug.logInternal("Stopped onStop method");
        Debug.logInternal("Behaviour popped");
        Debug.logInternal("Stopped tracking BED blocks");
        Debug.logInternal("Stopped tracking TRACK_BLOCKS");
    }

    /**
     * Check if the given task is equal to this BeatMinecraftTask.
     *
     * @param other The task to compare.
     * @return True if the tasks are equal, false otherwise.
     */
    @Override
    protected boolean isEqual(Task other) {
        boolean isSameTask = other instanceof BeatMinecraftTask;

        if (!isSameTask)
            Debug.logInternal("The 'other' task is not of type BeatMinecraftTask");

        return isSameTask;
    }

    /**
     * Returns a debug string for the object.
     *
     * @return The debug string.
     */
    @Override
    protected String toDebugString() {
        return "Beating the game (Miran version).";
    }

    /**
     * Checks if the end portal has been found.
     *
     * @param mod             The instance of the AltoClef mod.
     * @param endPortalCenter The center position of the end portal.
     * @return True if the end portal has been found, false otherwise.
     */
    private boolean endPortalFound(AltoClef mod, BlockPos endPortalCenter) {
        if (endPortalCenter == null) {
            Debug.logInternal("End portal center is null");
            return false;
        }
        return true;

        /*if (endPortalOpened(mod, endPortalCenter)) {
            Debug.logInternal("End portal is already opened");
            return true;
          }

        List<BlockPos> frameBlocks = getFrameBlocks(endPortalCenter);

        for (BlockPos frame : frameBlocks) {
            // Check if the frame block is a valid end portal frame
            if (mod.getBlockTracker().blockIsValid(frame, Blocks.END_PORTAL_FRAME)) {
                Debug.logInternal("Found valid end portal frame at " + frame.toString());
                return true;
            }
        }

        Debug.logInternal("No valid end portal frame found");
        return false;*/
    }

    /**
     * Checks if the end portal is opened.
     *
     * @param mod             The AltoClef mod instance.
     * @param endPortalCenter The center position of the end portal.
     * @return True if the end portal is opened, false otherwise.
     */
    private boolean endPortalOpened(AltoClef mod, BlockPos endPortalCenter) {
        if (endPortalOpened && endPortalCenter != null) {
            BlockScanner blockTracker = mod.getBlockScanner();

            if (blockTracker != null) {
                boolean isValid = blockTracker.isBlockAtPosition(endPortalCenter, Blocks.END_PORTAL);

                Debug.logInternal("End Portal is " + (isValid ? "valid" : "invalid"));
                return isValid;
            }
        }

        Debug.logInternal("End Portal is not opened yet");
        return false;
    }

    /**
     * Checks if the bed spawn location is near the given end portal center.
     *
     * @param mod             The AltoClef mod instance.
     * @param endPortalCenter The center position of the end portal.
     * @return True if the bed spawn location is near the end portal, false otherwise.
     */
    private boolean spawnSetNearPortal(AltoClef mod, BlockPos endPortalCenter) {
        if (bedSpawnLocation == null) {
            Debug.logInternal("Bed spawn location is null");
            return false;
        }

        BlockScanner blockTracker = mod.getBlockScanner();
        boolean isValid = blockTracker.isBlockAtPosition(bedSpawnLocation, ItemHelper.itemsToBlocks(ItemHelper.BED));

        Debug.logInternal("Spawn set near portal: " + isValid);

        return isValid;
    }

    /**
     * Finds the closest unopened chest.
     *
     * @param mod The AltoClef mod instance.
     * @return An Optional containing the closest BlockPos of the unopened chest, or empty if not found.
     */
    private Optional<BlockPos> locateClosestUnopenedChest(AltoClef mod) {
        if (!WorldHelper.getCurrentDimension().equals(Dimension.OVERWORLD)) {
            return Optional.empty();
        }

        // Find the nearest tracking block position
        return mod.getBlockScanner().getNearestBlock(blockPos -> {
            if (blacklistedChests.contains(blockPos)) return false;

            boolean isUnopenedChest = WorldHelper.isUnopenedChest(blockPos);
            boolean isWithinDistance = mod.getPlayer().getBlockPos().isWithinDistance(blockPos, 150);
            boolean isLootableChest = canBeLootablePortalChest(mod, blockPos);

            // TODO make more sophisticated
            //dont open spawner chests
            Optional<BlockPos> nearestSpawner = mod.getBlockScanner().getNearestBlock(WorldHelper.toVec3d(blockPos), Blocks.SPAWNER);
            if (nearestSpawner.isPresent() && nearestSpawner.get().isWithinDistance(blockPos, 6)) {
                blacklistedChests.add(blockPos);
                return false;
            }

            // TODO use shipwreck finder instead

            Box box = new Box(blockPos.getX() - 5, blockPos.getY() - 5, blockPos.getZ() - 5,
                    blockPos.getX() + 5, blockPos.getY() + 5, blockPos.getZ() + 5);

            Stream<BlockState> states = BlockPos.stream(box).map(pos -> mod.getWorld().getBlockState(pos));

            if (states.anyMatch((state) -> state.getBlock().equals(Blocks.WATER))) {
                blacklistedChests.add(blockPos);
                return false;
            }

            Debug.logInternal("isUnopenedChest: " + isUnopenedChest);
            Debug.logInternal("isWithinDistance: " + isWithinDistance);
            Debug.logInternal("isLootableChest: " + isLootableChest);

            return isUnopenedChest && isWithinDistance && isLootableChest;
        }, Blocks.CHEST);
    }

    /**
     * This method is called when the mod starts.
     * It performs several tasks to set up the mod.
     */
    @Override
    protected void onStart() {
        resetTimers();
        mod.getBehaviour().push();
        addThrowawayItemsWarning(mod);
        addProtectedItems(mod);
        avoidDragonBreath(mod);
        avoidBreakingBed(mod);

        mod.getBehaviour().avoidBlockBreaking((pos) -> mod.getWorld().getBlockState(pos).getBlock().equals(Blocks.NETHER_PORTAL));
    }

    /**
     * Resets the timers.
     */
    private void resetTimers() {
        timer1.reset();
        timer2.reset();
        timer3.reset();
    }

    /**
     * Adds a warning message if certain conditions are not met.
     *
     * @param mod The AltoClef mod instance.
     */
    private void addThrowawayItemsWarning(AltoClef mod) {
        // Warning message tail that will be appended to the warning message.
        String settingsWarningTail = "in \".minecraft/altoclef_settings.json\". @gamer may break if you don't add this! (sorry!)";

        // Check if "end_stone" is not part of the "throwawayItems" list and log a warning.
        if (!ArrayUtils.contains(mod.getModSettings().getThrowawayItems(mod), Items.END_STONE)) {
            Debug.logWarning("\"end_stone\" is not part of your \"throwawayItems\" list " + settingsWarningTail);
        }

        // Check if "throwawayUnusedItems" is not set to true and log a warning.
        if (!mod.getModSettings().shouldThrowawayUnusedItems()) {
            Debug.logWarning("\"throwawayUnusedItems\" is not set to true " + settingsWarningTail);
        }
    }

    /**
     * Adds protected items to the behaviour of the given AltoClef instance.
     *
     * @param mod The AltoClef instance.
     */
    private void addProtectedItems(AltoClef mod) {
        mod.getBehaviour().addProtectedItems(Items.ENDER_EYE, Items.BLAZE_ROD, Items.BLAZE_POWDER, Items.ENDER_PEARL, Items.CRAFTING_TABLE, Items.IRON_INGOT, Items.WATER_BUCKET, Items.FLINT_AND_STEEL, Items.SHIELD, Items.SHEARS, Items.BUCKET, Items.GOLDEN_HELMET, Items.SMOKER, Items.FURNACE,
                Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS, Items.IRON_SWORD);

        // Add protected items using helper classes
        mod.getBehaviour().addProtectedItems(ItemHelper.BED);
        mod.getBehaviour().addProtectedItems(ItemHelper.IRON_ARMORS);
        mod.getBehaviour().addProtectedItems(ItemHelper.LOG);

        Debug.logInternal("Protected items added successfully.");
    }

    /**
     * Avoids walking through dragon breath in the End dimension.
     *
     * @param mod The AltoClef mod instance.
     */
    private void avoidDragonBreath(AltoClef mod) {
        mod.getBehaviour().avoidWalkingThrough(blockPos -> {
            Dimension currentDimension = WorldHelper.getCurrentDimension();
            boolean isEndDimension = currentDimension == Dimension.END;
            boolean isTouchingDragonBreath = dragonBreathTracker.isTouchingDragonBreath(blockPos);

            if (isEndDimension && !escapingDragonsBreath && isTouchingDragonBreath) {
                Debug.logInternal("Avoiding dragon breath at blockPos: " + blockPos);
                return true;
            } else {
                return false;
            }
        });
    }

    /**
     * Avoid breaking the bed by adding a behavior to avoid breaking specific block positions.
     *
     * @param mod The AltoClef mod instance.
     */
    private void avoidBreakingBed(AltoClef mod) {
        mod.getBehaviour().avoidBlockBreaking(blockPos -> {
            if (bedSpawnLocation != null) {
                // Get the head and foot positions of the bed
                BlockPos bedHead = WorldHelper.getBedHead(bedSpawnLocation);
                BlockPos bedFoot = WorldHelper.getBedFoot(bedSpawnLocation);

                boolean shouldAvoidBreaking = blockPos.equals(bedHead) || blockPos.equals(bedFoot);

                if (shouldAvoidBreaking) {
                    Debug.logInternal("Avoiding breaking bed at block position: " + blockPos);
                }

                return shouldAvoidBreaking;
            }

            return false;
        });
    }

    /** G80: a utility block worth a detour -- twelve blocks across at most and within two of the
     *  feet in height; anything further is cheaper to make again. */
    private static boolean onTheWay(AltoClef mod, BlockPos pos) {
        try {
            var p = mod.getPlayer().getBlockPos();
            int dx = pos.getX() - p.getX(), dz = pos.getZ() - p.getZ();
            return dx * dx + dz * dz <= 12 * 12 && Math.abs(pos.getY() - p.getY()) <= 2;
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * ⛔ A CRAFTING TABLE IS FOUR PLANKS — RECLAIM IT ONLY WHEN YOU CANNOT CHEAPLY MAKE ONE (G103,
     * 2026-09-16). The reclaim ("Picking up the crafting table while we are at it") is a
     * convenience, and it became a 46-minute deadlock: the third 60-minute run wanted a table to
     * craft bread, had no table item, saw a placed one "on the way", and returned
     * MineAndCollectTask(CRAFTING_TABLE) every tick — but the break kept false-failing on the
     * survival world ("Block … failed to break! Maybe private area", WorldSurvivalChain's 0.5 s
     * verdict), so it never obtained the table, never crafted the bread, and cycled with
     * "Blacklisting extra crafting table" x41. The bot had four spruce logs the whole time. G80
     * already ruled a table is worth four planks, not a climb or a dig; the same holds for a dig
     * INTO a table that will not break. So: skip the reclaim when the pack can make a table now
     * (four planks in hand, or a log to make them), and let DoStuffInContainerTask craft a fresh
     * one — the deadlock cannot form because obtaining a table no longer depends on a break that
     * fails.
     */
    private static boolean canCheaplyMakeCraftingTable(AltoClef mod) {
        return adris.altoclef.tasks.container.CraftInTableTask.hasTableMaterials(mod);
    }

    // ToolSet.java:147-152 reserves the last uses of each tool. Navigation
    // can dig without a MineAndCollectTask. Include the approach to known
    // bricks: in gravelA the last picks broke below the nearest source of
    // sticks, then the bot came all the way back for its second pick.
    private Task tunnelPicks(AltoClef mod, int rodsNeeded) {
        if (tunnelPicks != null && isTaskRunning(mod, tunnelPicks)) return tunnelPicks;
        tunnelPicks = null;
        // InventoryBehavior.java:115-125 serializes inventory moves. Do not
        // take a log out of a running recipe to satisfy a new wood request.
        // brickB alternated between placing and retrieving it every 20 ticks.
        if (thisOrChildSatisfies(task -> task.isActive()
                && (task instanceof CraftInTableTask || task instanceof CraftInInventoryTask))) return null;
        var inv = mod.getItemStorage();
        var player = mod.getPlayer();
        int stone = inv.getItemCountInventoryOnly(Items.COBBLESTONE);
        if (stone < 2 || !player.isOnGround() || player.isUsingItem()
                || player.currentScreenHandler != player.playerScreenHandler
                || !StorageHelper.getItemStackInCursorSlot().isEmpty()
                || mod.getControllerExtras().isBreakingBlock() || !Nav.isSafeToCancel()) return null;

        int held = 0, uses = 0, swords = 0, fights = 0;
        for (ItemStack stack : inv.getItemStacksPlayerInventory(true)) {
            int left = stack.getMaxDamage() - stack.getDamage();
            if (stack.isOf(Items.STONE_PICKAXE)) {
                held++;
                uses += left;
            } else {
                boolean axe = stack.isIn(net.minecraft.registry.tag.ItemTags.AXES);
                if (!axe && !stack.isIn(net.minecraft.registry.tag.ItemTags.SWORDS)) continue;
                if (stack.isOf(Items.STONE_SWORD)) swords++;
                fights += TunnelSupplies.blazes(left, axe, 1 + ItemHelper.meleeDamageOf(stack.getItem()));
            }
        }
        boolean armed = fights >= rodsNeeded;
        boolean better = inv.hasItem(Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE, Items.IRON_PICKAXE);
        int capacity = Items.STONE_PICKAXE.getDefaultStack().getMaxDamage();
        if (armed && (better || uses >= capacity)) return null;
        BlockPos here = player.getBlockPos();
        Optional<BlockPos> bricks = mod.getBlockScanner().getNearestBlock(Blocks.NETHER_BRICKS);
        int reserve = StorageHelper.TOOL_RESERVE;
        int cuts = bricks.map(pos -> tunnelCuts(here, pos)).orElse(0);
        int picks = 0;
        if (bricks.isPresent()) {
            // Let the normal fortress handoff own the last five blocks.
            if (bricks.get().isWithinDistance(player.getPos(), 5)) return null;
            if (!better) picks = Math.min(stone / 3, TunnelSupplies.picks(cuts, uses, capacity, reserve));
        } else if (!better && stone >= 6 && held <= 1 && uses <= reserve) {
            picks = 2;
        }
        boolean sword = bricks.isPresent() && !armed && stone >= 3 * picks + 2;
        if ((picks == 0 && !sword)
                || (!inv.hasEmptyInventorySlot() && StorageHelper.getGarbageSlot(mod).isEmpty())) return null;

        int sticks = 2 * picks + (sword ? 1 : 0);
        // A spare must be craftable here. With no pick left the normal task
        // already has to find or place a table, so budget the whole trip there.
        boolean required = picks > 0 && held == 0;
        int logs = CraftInTableTask.missingLogsForSticks(mod, sticks);
        if (logs > 0 || (!required && !CraftInTableTask.canCraftWithSticksHere(mod, sticks))) {
            if (bricks.isPresent() && picks > 0 && logs > 0) {
                // GetToBlockProcess.java:94-103 selects a known reachable source.
                // Reuse the catalogue's mining, pickup and unreachable handling.
                var stem = mod.getBlockScanner().getNearestBlock(Blocks.WARPED_STEM, Blocks.CRIMSON_STEM);
                if (stem.isPresent() && TunnelSupplies.fetchWood(
                        tunnelCuts(here, stem.get()), cuts, uses, capacity, reserve)) {
                    Debug.logMessage("Collecting tunnel handles before the last pick breaks");
                    tunnelPicks = TaskCatalogue.getItemTask("log", inv.getItemCountInventoryOnly(ItemHelper.LOG) + logs);
                    return tunnelPicks;
                }
            }
            // An optional sword must never cost us the picks we can already make.
            if (!sword || picks == 0 || (required
                    ? CraftInTableTask.missingLogsForSticks(mod, 2 * picks) > 0
                    : !CraftInTableTask.canCraftWithSticksHere(mod, 2 * picks))) return null;
            sword = false;
        }
        if (picks == 2) Debug.logMessage("Preparing two tunnel picks with " + held + " worn pick(s)");
        if (sword) {
            Debug.logMessage("Preparing a stone sword for the fortress with " + picks + " new pick(s)");
            tunnelPicks = picks == 0 ? TaskCatalogue.getItemTask(Items.STONE_SWORD, swords + 1)
                    : TaskCatalogue.getSquashedItemTask(new ItemTarget(Items.STONE_PICKAXE, held + picks),
                            new ItemTarget(Items.STONE_SWORD, swords + 1));
        } else {
            tunnelPicks = TaskCatalogue.getItemTask(Items.STONE_PICKAXE, held + picks);
        }
        return tunnelPicks;
    }

    /**
     * Logs taken into the Nether. A stone pick lasts 65 blocks of tunnel, cobblestone is everywhere and
     * wood is not: post82 (2026-12-27) wore out four picks on the way to the fortress and stood 19 blocks
     * short of it with eight stacks of stone, no table and the nearest stem on the far side of a lava sea.
     * Eight logs are three tables and the handles for ten picks.
     */
    private static final int NETHER_LOGS = 8;
    private static final long WOOD_BUDGET_MS = 180_000, NO_PICK_PATIENCE_MS = 120_000;
    private long woodSpentMs, woodLastMs, noPickSinceMs, noPickLastMs;
    private Task netherWoodTask;
    private Task backForWoodTask;

    /** Wood for the trip while the budget lasts (cf. GOLD_BUDGET_S), or null. */
    private Task woodForTheNether(AltoClef mod) {
        if (goToNetherTask.isActive() || mod.getItemStorage().getItemCount(ItemHelper.LOG) >= NETHER_LOGS
                || woodSpentMs > WOOD_BUDGET_MS) return null;
        long now = System.currentTimeMillis();
        if (now - woodLastMs < 5_000) woodSpentMs += now - woodLastMs;
        woodLastMs = now;
        if (woodSpentMs > WOOD_BUDGET_MS) {
            Debug.logMessage("No " + NETHER_LOGS + " logs within " + WOOD_BUDGET_MS / 1000
                    + " s; going to the nether with what there is");
            return null;
        }
        if (netherWoodTask == null) netherWoodTask = TaskCatalogue.getItemTask("log", NETHER_LOGS);
        return netherWoodTask;
    }

    /** No pick, nothing to make one of, and none come by in two minutes: back to where the trees are. */
    private Task backForWood(AltoClef mod) {
        if (backForWoodTask != null && isTaskRunning(mod, backForWoodTask)) return backForWoodTask;
        backForWoodTask = null;
        long now = System.currentTimeMillis();
        boolean stranded = !mod.getItemStorage().hasItem(Items.STONE_PICKAXE, Items.IRON_PICKAXE,
                Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE, Items.GOLDEN_PICKAXE, Items.WOODEN_PICKAXE)
                && CraftInTableTask.missingLogsForSticks(mod, 2) > 0;
        if (!stranded || now - noPickLastMs > 5_000) noPickSinceMs = now;
        noPickLastMs = now;
        if (!stranded || now - noPickSinceMs < NO_PICK_PATIENCE_MS) return null;
        Debug.logMessage("Nether: no pickaxe and no wood for one, back to the Overworld for it");
        woodSpentMs = 0;
        backForWoodTask = new DefaultGoToDimensionTask(Dimension.OVERWORLD);
        return backForWoodTask;
    }

    private static int tunnelCuts(BlockPos here, BlockPos there) {
        return TunnelSupplies.cuts(there.getX() - here.getX(), there.getY() - here.getY(), there.getZ() - here.getZ());
    }

    /** G78: a cell the sky does not reach -- a cave, by the only test that survives a valley at
     *  y=52. The brightest sky light among the block's six neighbours, under four: an opaque
     *  neighbour (the next log of a trunk) reads zero and must not decide, which is what the
     *  first cut of this test got wrong -- "the cell above" a trunk log is the next log, and the
     *  01:12 run called every dark oak trunk in sight dangerous and walked a hundred blocks for
     *  one whose top happened to be free. The air beside a trunk under its own canopy reads
     *  eleven or more; the air in a cave reads nothing. */
    private static boolean underground(AltoClef mod, BlockPos pos) {
        try {
            int best = 0;
            for (net.minecraft.util.math.Direction d : net.minecraft.util.math.Direction.values()) {
                int l = mod.getWorld().getLightLevel(net.minecraft.world.LightType.SKY, pos.offset(d));
                if (l > best) best = l;
            }
            return best < 4;
        } catch (Throwable t) {
            return pos.getY() < 62;   // the old rule, only if the light cannot be read
        }
    }

    private void blackListDangerousBlock(AltoClef mod, Block block) {
        Optional<BlockPos> nearestTracking = mod.getBlockScanner().getNearestBlock(block);

        if (nearestTracking.isPresent()) {
            Iterable<Entity> entities = mod.getWorld().getEntities();
            for (Entity entity : entities) {

                if (mod.getBlockScanner().isUnreachable(nearestTracking.get()) || !(entity instanceof HostileEntity))
                    continue;

                if (mod.getPlayer().squaredDistanceTo(entity.getPos()) < 150 && nearestTracking.get().isWithinDistance(entity.getPos(), 30)) {

                    Debug.logMessage("Blacklisting dangerous " + block.toString());
                    mod.getBlockScanner().requestBlockUnreachable(nearestTracking.get(), 0);
                }
            }
        }
    }

    @Override
    protected Task onTick() {
        // Respawn and reconnect replace the player while the user task survives.
        // Resource commitments belong to that player's inventory and location;
        // ordinary defence interruptions keep the same player and retain them.
        if (resourcePlayer != mod.getPlayer()) {
            if (resourcePlayer != null) {
                lastTask = null;
                lastGather = null;
                prevLastGather = null;
                taskChanges.clear();
                rePickupTask = null;
                pickupFurnace = false;
                pickupSmoker = false;
                pickupCrafting = false;
                mod.log("Player replaced: re-evaluating resource tasks.");
            }
            resourcePlayer = mod.getPlayer();
        }
        ItemStorageTracker itemStorage = mod.getItemStorage();

        double blockPlacementPenalty = 10;
        if (StorageHelper.getNumberOfThrowawayBlocks(mod) > 128) {
            blockPlacementPenalty = 5;
        } else if (StorageHelper.getNumberOfThrowawayBlocks(mod) > 64) {
            blockPlacementPenalty = 7.5;
        }

        // G-0: the legacy place penalty is gone with its cost model; the behaviour state
        // below is what altoclef still reads.

        // GET THE EYE OUT OF THE HAND. On 1.21.11 this whole block was a TODO comment, so the bot
        // walked the stronghold approach holding an eye of ender with nothing to fight with. Asking
        // for the best melee weapon replaces both the version split and the old loop, which equipped
        // EVERY sword it found in turn and kept whichever happened to be last.
        if (mod.getPlayer().getMainHandStack().getItem() instanceof EnderEyeItem && !openingEndPortal) {
            Item weapon = adris.altoclef.tasks.entity.AbstractKillEntityTask.bestWeapon(mod);
            if (weapon != null && adris.altoclef.util.helpers.ItemHelper.meleeDamageOf(weapon) > 0) {
                mod.getSlotHandler().forceEquipItem(weapon);
            }
        }


        boolean shouldSwap = false;
        boolean hasInHotbar = false;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mod.getPlayer().getInventory().getStack(i);

            //FIXME do some more general approach
            if (stack.getItem().equals(Items.IRON_PICKAXE) && StorageHelper.shouldSaveStack(mod, Blocks.STONE, stack)) {
                shouldSwap = true;
            }
            if (stack.getItem().equals(Items.STONE_PICKAXE)) {
                hasInHotbar = true;
            }
        }

        if (shouldSwap && !hasInHotbar) {
            if (itemStorage.hasItem(Items.STONE_PICKAXE)) {
                mod.getSlotHandler().forceEquipItem(Items.STONE_PICKAXE);
            }
        }


        boolean eyeGearSatisfied = StorageHelper.isArmorEquippedAll(COLLECT_EYE_ARMOR);
        boolean ironGearSatisfied = StorageHelper.isArmorEquippedAll(COLLECT_IRON_ARMOR);

        if (itemStorage.hasItem(Items.DIAMOND_PICKAXE)) {
            mod.getBehaviour().setBlockBreakAdditionalPenalty(1.2);
        } else {
            mod.getBehaviour().setBlockBreakAdditionalPenalty(0);   // G-0: legacy default was 0
        }
        Predicate<Task> isCraftingTableTask = task -> {
            if (task instanceof DoStuffInContainerTask cont) {
                return cont.getContainerTarget().matches(Items.CRAFTING_TABLE);
            }
            return false;
        };
        List<BlockPos> craftingTables = mod.getBlockScanner().getKnownLocations(Blocks.CRAFTING_TABLE);
        for (BlockPos craftingTable : craftingTables) {
            if (itemStorage.hasItem(Items.CRAFTING_TABLE) && !thisOrChildSatisfies(isCraftingTableTask) && (!mod.getBlockScanner().isUnreachable(craftingTable))) {
                Debug.logMessage("Blacklisting extra crafting table.");
                mod.getBlockScanner().requestBlockUnreachable(craftingTable, 0);

            }
            if (!mod.getBlockScanner().isUnreachable(craftingTable)) {
                BlockState craftingTablePosUp = mod.getWorld().getBlockState(craftingTable.up(2));
                if (mod.getEntityTracker().entityFound(WitchEntity.class)) {
                    Optional<Entity> witch = mod.getEntityTracker().getClosestEntity(WitchEntity.class);
                    if (witch.isPresent() && (craftingTable.isWithinDistance(witch.get().getPos(), 15))) {
                        Debug.logMessage("Blacklisting witch crafting table.");
                        mod.getBlockScanner().requestBlockUnreachable(craftingTable, 0);

                    }
                }
                if (craftingTablePosUp.getBlock() == Blocks.WHITE_WOOL) {
                    Debug.logMessage("Blacklisting pillage crafting table.");
                    mod.getBlockScanner().requestBlockUnreachable(craftingTable, 0);
                }
            }
        }
        List<BlockPos> smokers = mod.getBlockScanner().getKnownLocations(Blocks.SMOKER);

        for (BlockPos smoker : smokers) {
            if (itemStorage.hasItem(Items.SMOKER) && !mod.getBlockScanner().isUnreachable(smoker)) {
                Debug.logMessage("Blacklisting extra smoker.");
                mod.getBlockScanner().requestBlockUnreachable(smoker, 0);
            }
        }

        List<BlockPos> furnaces = mod.getBlockScanner().getKnownLocations(Blocks.FURNACE);

        for (BlockPos furnace : furnaces) {
            if (itemStorage.hasItem(Items.FURNACE) && !goToNetherTask.isActive() && !ranStrongholdLocator && !mod.getBlockScanner().isUnreachable(furnace)) {
                Debug.logMessage("Blacklisting extra furnace.");
                mod.getBlockScanner().requestBlockUnreachable(furnace, 0);
            }
        }

        // CalculationContext.java:107 checks the dimension before applying
        // Overworld rules. A Nether forest has no sky light. In hillA this
        // classified every stem as a cave log, 750 exclusions before death.
        boolean avoidCaveLogs = !ironGearSatisfied && !eyeGearSatisfied
                && WorldHelper.getCurrentDimension() == Dimension.OVERWORLD;
        var pillagers = mod.getEntityTracker().getTrackedEntities(PillagerEntity.class);
        if (avoidCaveLogs || !pillagers.isEmpty()) {
            for (BlockPos log : mod.getBlockScanner().getKnownLocations(ItemHelper.itemsToBlocks(ItemHelper.LOG))) {
                if (mod.getBlockScanner().isUnreachable(log)) continue;
                if (pillagers.stream().anyMatch(entity -> log.isWithinDistance(entity.getPos(), 40))) {
                    Debug.logMessage("Blacklisting pillage log.");
                    mod.getBlockScanner().requestBlockUnreachable(log, 0);
                } else if (avoidCaveLogs && underground(mod, log)) {
                    Debug.logMessage("Blacklisting dangerous log.");
                    mod.getBlockScanner().requestBlockUnreachable(log, 0);
                }
            }
        }

        if (!ironGearSatisfied && !eyeGearSatisfied) {
            blackListDangerousBlock(mod, Blocks.DEEPSLATE_COAL_ORE);
            blackListDangerousBlock(mod, Blocks.COAL_ORE);
            blackListDangerousBlock(mod, Blocks.DEEPSLATE_IRON_ORE);
            blackListDangerousBlock(mod, Blocks.IRON_ORE);
        }

        List<Block> ancientCityBlocks = List.of(Blocks.DEEPSLATE_BRICKS, Blocks.SCULK, Blocks.SCULK_VEIN, Blocks.SCULK_SENSOR, Blocks.SCULK_SHRIEKER, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.CRACKED_DEEPSLATE_BRICKS, Blocks.SOUL_LANTERN, Blocks.DEEPSLATE_TILES, Blocks.POLISHED_DEEPSLATE);
        final int radius = 5;
        for (BlockPos pos : mod.getBlockScanner().getKnownLocations(ItemHelper.itemsToBlocks(ItemHelper.WOOL))) {
            // ASK ONCE PER WOOL, NOT ONCE PER TICK. "Is this wool inside an ancient city" is a
            // property of the world around a FIXED position, and this loop ran on every tick,
            // reading a 10x10x10 cube — a THOUSAND block states — for every known wool, then
            // re-blacklisting positions it had already blacklisted. Measured on a live @gamer
            // run: 695 "Blacklisting ancient city wool" lines, all of them repeats, with that
            // cube scanned again behind each one on the client thread.
            if (!ancientCityCheckedWool.add(pos.toImmutable())) {
                continue;
            }

            searchLoop:
            for (int x = -radius; x < radius; x++) {
                for (int y = -radius; y < radius; y++) {
                    for (int z = -radius; z < radius; z++) {
                        BlockPos p = pos.add(x,y,z);
                        Block block = mod.getWorld().getBlockState(p).getBlock();

                        if (ancientCityBlocks.contains(block)) {
                            Debug.logMessage("Blacklisting ancient city wool " + pos);
                            mod.getBlockScanner().requestBlockUnreachable(pos, 0);
                            break searchLoop;
                        }
                    }
                }
            }
        }

        if (locateStrongholdTask.isActive() && WorldHelper.getCurrentDimension() == Dimension.OVERWORLD && !Nav.isExploring() && timer1.elapsed()) {
            timer1.reset();
        }
        if ((getOneBedTask != null && getOneBedTask.isActive() || (sleepThroughNightTask.isActive() && !itemStorage.hasItem(ItemHelper.BED))) && getBedTask == null && !Nav.isExploring() && timer3.elapsed()) {
            timer3.reset();
        }

        //armor quipping logic
        // ⛔ ONLY WHAT IS NOT ALREADY WORN (2026-09-26). hasItem counts the armour slots, so a bot
        // wearing diamond boots got a fresh EquipArmorTask every tick, finished at once, and never
        // reached the dimension logic below: n53/n54 stood five minutes at 0.6 health by the lava
        // sea, leaf "Equipping armor {[diamond_boots]}".
        if (WorldHelper.getCurrentDimension() != Dimension.END && itemStorage.hasItem(Items.SHIELD) && !itemStorage.hasItemInOffhand(Items.SHIELD)) {
            return new EquipArmorTask(Items.SHIELD);
        }

        if (WorldHelper.getCurrentDimension() == Dimension.NETHER) {
            if (itemStorage.hasItem(Items.GOLDEN_HELMET) && !StorageHelper.isArmorEquipped(Items.GOLDEN_HELMET)) {
                return new EquipArmorTask(Items.GOLDEN_HELMET);
            } else if (itemStorage.hasItem(Items.DIAMOND_HELMET) && !StorageHelper.isArmorEquipped(Items.DIAMOND_HELMET) && !hasItem(mod, Items.GOLDEN_HELMET)) {
                return new EquipArmorTask(Items.DIAMOND_HELMET);
            }
        } else {
            if (itemStorage.hasItem(Items.DIAMOND_HELMET) && !StorageHelper.isArmorEquipped(Items.DIAMOND_HELMET)) {
                return new EquipArmorTask(Items.DIAMOND_HELMET);
            }
        }

        if (itemStorage.hasItem(Items.DIAMOND_CHESTPLATE) && !StorageHelper.isArmorEquipped(Items.DIAMOND_CHESTPLATE)) {
            return new EquipArmorTask(Items.DIAMOND_CHESTPLATE);
        }
        if (itemStorage.hasItem(Items.DIAMOND_LEGGINGS) && !StorageHelper.isArmorEquipped(Items.DIAMOND_LEGGINGS)) {
            return new EquipArmorTask(Items.DIAMOND_LEGGINGS);
        }
        if (itemStorage.hasItem(Items.DIAMOND_BOOTS) && !StorageHelper.isArmorEquipped(Items.DIAMOND_BOOTS)) {
            return new EquipArmorTask(Items.DIAMOND_BOOTS);
        }


        for (int i = 0; i < IRON_GEAR.length; i++) {
            Item piece = IRON_GEAR[i];
            if (piece != Items.IRON_SWORD && itemStorage.hasItem(piece) && !StorageHelper.isArmorEquipped(piece)
                    && !hasItem(mod, IRON_GEAR_BETTER[i])) {
                return new EquipArmorTask(piece);
            }
        }

        if (!StorageHelper.isBigCraftingOpen() && !StorageHelper.isFurnaceOpen() && !StorageHelper.isSmokerOpen() && !StorageHelper.isBlastFurnaceOpen() && !StorageHelper.isChestOpen()) {
            //can cause the bot to get stuck
            if (itemStorage.getItemCount(Items.FURNACE) > 1) {
                return new PlaceBlockNearbyTask(Blocks.FURNACE);
            }
            if (itemStorage.getItemCount(Items.CRAFTING_TABLE) > 1) {
                return new PlaceBlockNearbyTask(Blocks.CRAFTING_TABLE);
            }
            if (canTidyPack(mod)) {
                throwAwayItems(mod, Items.SAND, Items.RED_SAND);
                throwAwayItems(mod, Items.TORCH);
                throwAwayItems(mod, uselessItems.uselessItems);

                if (itemStorage.hasItem(Items.STONE_PICKAXE, Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE)) {
                    throwAwayItems(mod, Items.WOODEN_PICKAXE);
                }
                if (itemStorage.hasItem(Items.DIAMOND_PICKAXE)) {
                    throwAwayItems(mod, Items.IRON_PICKAXE, Items.STONE_PICKAXE);
                }

                if (itemStorage.hasItem(Items.DIAMOND_SWORD)) {
                    throwAwayItems(mod, Items.STONE_SWORD, Items.IRON_SWORD);
                }

                if (itemStorage.hasItem(Items.GOLDEN_HELMET)) {
                    throwAwayItems(mod, Items.RAW_GOLD, Items.GOLD_INGOT);
                }

                if (itemStorage.hasItem(Items.FLINT) || itemStorage.hasItem(Items.FLINT_AND_STEEL)) {
                    throwAwayItems(mod, Items.GRAVEL);
                }
                if (itemStorage.hasItem(Items.FLINT_AND_STEEL)) {
                    throwAwayItems(mod, Items.FLINT);
                }
                if (itemStorage.getItemCount(Items.FLINT_AND_STEEL) > 1) {
                    throwAwayItems(mod, Items.FLINT_AND_STEEL);
                }
                if (itemStorage.getItemCount(ItemHelper.BED) > getTargetBeds(mod) && !endPortalFound(mod, endPortalCenterLocation) && WorldHelper.getCurrentDimension() != Dimension.END) {
                    throwAwayItems(mod, ItemHelper.BED);
                }
            }
            if (isTaskRunning(mod, getRidOfExtraWaterBucketTask)) {
                return getRidOfExtraWaterBucketTask;
            }
            if (itemStorage.getItemCount(Items.WATER_BUCKET) > 1) {
                getRidOfExtraWaterBucketTask = new GetRidOfExtraWaterBucketTask();
                return getRidOfExtraWaterBucketTask;
            }

        }


        /*
        if in the overworld:
          if end portal found:
            if end portal opened:
              @make sure we have iron gear and enough beds to kill the dragon first, considering whether that gear was dropped in the end
              @enter end portal
            else if we have enough eyes of ender:
              @fill in the end portal
          else if we have enough eyes of ender:
            @locate the end portal
          else:
            if we don't have diamond gear:
              if we have no food:
                @get a little bit of food
              @get diamond gear
            @go to the nether
        if in the nether:
          if we don't have enough blaze rods:
            @kill blazes till we do
          else if we don't have enough pearls:
            @kill enderman till we do
          else:
            @leave the nether
        if in the end:
          if we have a bed:
            @do bed strats
          else:
            @just hit the dragon normally
         */

        // End stuff.
        if (WorldHelper.getCurrentDimension() == Dimension.END) {
            if (!mod.getWorld().isChunkLoaded(0, 0)) {
                setDebugState("Waiting for chunks to load");
                return null;
            }

            // If we have bed, do bed strats, otherwise punk normally.
            updateCachedEndItems(mod);
            // Grab beds
            // Not while the dragon is down with another bed in the pack: the landing breaks the placed bed, and the
            // drop lies right under it.
            if (mod.getEntityTracker().itemDropped(ItemHelper.BED)
                    && !(itemStorage.hasItem(ItemHelper.BED) && KillEnderDragonWithBedsTask.dragonLanding(mod)))
                return new PickupDroppedItemTask(new ItemTarget(ItemHelper.BED), true);
            // Grab tools
            if (!itemStorage.hasItem(Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE)) {
                if (mod.getEntityTracker().itemDropped(Items.IRON_PICKAXE))
                    return new PickupDroppedItemTask(Items.IRON_PICKAXE, 1);
                if (mod.getEntityTracker().itemDropped(Items.DIAMOND_PICKAXE))
                    return new PickupDroppedItemTask(Items.DIAMOND_PICKAXE, 1);
            }
            if (!itemStorage.hasItem(Items.WATER_BUCKET) && mod.getEntityTracker().itemDropped(Items.WATER_BUCKET))
                return new PickupDroppedItemTask(Items.WATER_BUCKET, 1);
            // Grab armor
            for (Item armorCheck : COLLECT_EYE_ARMOR_END) {
                if (!StorageHelper.isArmorEquipped(armorCheck)) {
                    if (itemStorage.hasItem(armorCheck)) {
                        setDebugState("Equipping armor.");
                        return new EquipArmorTask(armorCheck);
                    }
                    if (mod.getEntityTracker().itemDropped(armorCheck)) {
                        return new PickupDroppedItemTask(armorCheck, 1);
                    }
                }
            }
            // Dragons breath avoidance
            dragonBreathTracker.updateBreath(mod);
            for (BlockPos playerIn : WorldHelper.getBlocksTouchingPlayer()) {
                if (dragonBreathTracker.isTouchingDragonBreath(playerIn)) {
                    setDebugState("ESCAPE dragons breath");
                    escapingDragonsBreath = true;
                    return dragonBreathTracker.getRunAwayTask();
                }
            }
            escapingDragonsBreath = false;

            Task exit = EnterEndPortalTask.find(mod);
            if (exit != null) {
                setDebugState("Returning through the exit fountain");
                dragonIsDead = true;
                return exit;
            }
            if (itemStorage.hasItem(ItemHelper.BED) || mod.getBlockScanner().anyFound(ItemHelper.itemsToBlocks(ItemHelper.BED))) {
                setDebugState("Bed strats");
                return killDragonBedStratsTask;
            }
            setDebugState("No beds, regular strats.");
            return new KillEnderDragonTask();
        } else {
            // We're not in the end so reset our "end cache" timer
            cachedEndItemNothingWaitTime.reset();
        }

        // Check for end portals. Always.
        if (!endPortalOpened(mod, endPortalCenterLocation) && WorldHelper.getCurrentDimension() == Dimension.OVERWORLD) {
            Optional<BlockPos> endPortal = mod.getBlockScanner().getNearestBlock(Blocks.END_PORTAL);
            if (endPortal.isPresent()) {
                endPortalCenterLocation = endPortal.get();
                endPortalOpened = true;
            } else {
                // TODO: Test that this works, for some reason the bot gets stuck near the stronghold and it keeps "Searching" for the portal
                endPortalCenterLocation = doSimpleSearchForEndPortal(mod);
            }
        }
        if (isTaskRunning(mod, rePickupTask)) {
            return rePickupTask;
        }


        // Portable crafting table.
        // If we're NOT using our crafting table right now and there's one nearby, grab it.
        // ⛔ A CRAFTING TABLE IS WORTH FOUR PLANKS, NOT A CLIMB OR A DIG (G80, 2026-09-13). "While
        // we are at it" was the reason for three of the last four playthrough stands: a table
        // left at y=17 by an earlier life dug toward from y=98 (00:01), a table seven blocks down
        // dug to and a smoker then impossible to place in the shaft (00:20), a table two blocks up
        // a bank reached for through forty-six shimmies (00:38). A player picks the table up when
        // it is a step away and otherwise makes another. So: only a table on the way -- twelve
        // blocks across at most and within two of the feet in height -- is picked up.
        boolean reclaimTable = !endPortalOpened && config.rePickupCraftingTable
                && WorldHelper.getCurrentDimension() != Dimension.END
                && !itemStorage.hasItem(Items.CRAFTING_TABLE)
                && !thisOrChildSatisfies(isCraftingTableTask)
                && !canCheaplyMakeCraftingTable(mod);
        // Baritone MineProcess.java:349-362 considers drops separately from
        // placed blocks. In stepNine the route mined our table after a craft,
        // outside the gather task that sets pickupCrafting. Only make space
        // on actual contact. Never send the player back to dig out a table.
        if (reclaimTable && !itemStorage.hasEmptyInventorySlot()
                && mod.getPlayer().currentScreenHandler == mod.getPlayer().playerScreenHandler
                && StorageHelper.getItemStackInCursorSlot().isEmpty()
                && mod.getPlayer().isOnGround() && !mod.getPlayer().isUsingItem()
                && !mod.getControllerExtras().isBreakingBlock() && Nav.isSafeToCancel()
                && mod.getEntityTracker().getClosestItemDrop(
                        drop -> mod.getEntityTracker().isCollidingWithPlayer(drop), Items.CRAFTING_TABLE).isPresent()
                && StorageHelper.getGarbageSlot(mod).filter(slot -> mod.getModSettings()
                        .isThrowaway(StorageHelper.getItemStackInSlot(slot).getItem())).isPresent()) {
            setDebugState("Making room for a loose crafting table");
            return new adris.altoclef.tasks.slot.EnsureFreeInventorySlotTask();
        }
        if (reclaimTable && pickupCrafting && (mod.getBlockScanner().anyFound(
                blockPos -> WorldHelper.canBreak(blockPos) && WorldHelper.canReach(blockPos)
                        && onTheWay(mod, blockPos), Blocks.CRAFTING_TABLE)
                || mod.getEntityTracker().itemDropped(Items.CRAFTING_TABLE))) {
            setDebugState("Picking up the crafting table while we are at it.");
            return new MineAndCollectTask(Items.CRAFTING_TABLE, 1, new Block[]{Blocks.CRAFTING_TABLE}, MiningRequirement.HAND);
        }
        // The reclaim is off the table (G103): if the pack can make one, drop the flag so the
        // convenience does not keep re-arming and the container task crafts a fresh table.
        if (pickupCrafting && canCheaplyMakeCraftingTable(mod)) pickupCrafting = false;
        if (config.rePickupSmoker && !endPortalOpened && WorldHelper.getCurrentDimension() != Dimension.END && !itemStorage.hasItem(Items.SMOKER) && (mod.getBlockScanner().anyFound(blockPos -> WorldHelper.canBreak(blockPos) && WorldHelper.canReach(blockPos), Blocks.SMOKER) || mod.getEntityTracker().itemDropped(Items.SMOKER)) && pickupSmoker) {
            setDebugState("Picking up the smoker while we are at it.");
            rePickupTask = new MineAndCollectTask(Items.SMOKER, 1, new Block[]{Blocks.SMOKER}, MiningRequirement.WOOD);
            return rePickupTask;
        }
        if (config.rePickupFurnace && !endPortalOpened && WorldHelper.getCurrentDimension() != Dimension.END && !itemStorage.hasItem(Items.FURNACE) && (mod.getBlockScanner().anyFound(blockPos -> WorldHelper.canBreak(blockPos) && WorldHelper.canReach(blockPos), Blocks.FURNACE) || mod.getEntityTracker().itemDropped(Items.FURNACE)) && !goToNetherTask.isActive() && !ranStrongholdLocator && pickupFurnace) {
            setDebugState("Picking up the furnace while we are at it.");
            rePickupTask = new MineAndCollectTask(Items.FURNACE, 1, new Block[]{Blocks.FURNACE}, MiningRequirement.WOOD);
            return rePickupTask;
        }
        pickupFurnace = false;
        pickupSmoker = false;
        pickupCrafting = false;

        if (nightPortalAtHand(mod)) {
            setDebugState("Night: through the portal, there is none behind it");
            return goToNetherTask;
        }

        // A night shelter is held until the sun is up, not just until the night ends (the
        // sleep branch below only runs at night): the undead outside burn a little after dawn.
        // ...but not while a bed is at hand at night: sleeping ends the night, the shelter only
        // waits it out. full51 placed its bed two blocks from where it then dug in, and spent
        // the whole night in the hole next to it.
        if (isTaskRunning(mod, nightShelterTask) && !(WorldHelper.canSleep() && bedAtHand(mod))) {
            setDebugState("No bed: waiting out the night underground");
            return nightShelterTask;
        }

        // Sleep through night. Not at the portal: it is underground, where the night changes nothing.
        if (config.sleepThroughNight && !endPortalOpened && !endPortalFound(mod, endPortalCenterLocation) && WorldHelper.getCurrentDimension() == Dimension.OVERWORLD) {
            if (WorldHelper.canSleep()) {
                if (timer2.elapsed()) {
                    timer2.reset();
                }

                if (timer2.getDuration() >= 30 && !mod.getPlayer().isSleeping()) {
                    if (mod.getEntityTracker().itemDropped(ItemHelper.BED) && needsBeds(mod)) {
                        setDebugState("Resetting sleep through night task.");
                        return new PickupDroppedItemTask(new ItemTarget(ItemHelper.BED), true);
                    }
                    // Only the bed that just failed, next to us. This took ANY known bed: full53 walked
                    // at night to one ~80 blocks off to break it, twice, for two minutes. And not once
                    // tonight's sleep budget is spent -- the shelter takes over then.
                    if (!sleepGivenUpTonight(mod) && mod.getBlockScanner().anyFoundWithinDistance(
                            BED_NEAR_RADIUS, ItemHelper.itemsToBlocks(ItemHelper.BED))) {
                        setDebugState("Resetting sleep through night task.");
                        return new DoToClosestBlockTask(DestroyBlockTask::new, ItemHelper.itemsToBlocks(ItemHelper.BED));
                    }
                }

                // ⛔ SLEEPING IS AN OPTIMISATION; BUILDING A BED FROM NOTHING AT NIGHT IS NOT.
                //
                // This returned the sleep task on any night, with no bed, no wool and no sheep in
                // sight -- and the task then blocks on crafting one, which needs three wool, which
                // needs sheep. Measured on the first 30-minute run ever taken here: nine minutes
                // motionless inside one block, ladder empty, on exactly that chain. Every earlier
                // measurement was 14 minutes, so night never came and this never appeared.
                //
                // The branch below already asks the right question -- it only chases a bed that is
                // VISIBLE and breakable. Ask it here too: skipping the night is not worth spending
                // the night failing to build the thing that would skip it.
                if (kaptainwutax.tungsten.TungstenConfig.get().sleepNeedsAnObtainableBed
                        && !bedAtHand(mod) || sleepGivenUpTonight(mod)) {
                    sleepDeclined++;
                    // ⛔ NOT ON THE SURFACE (2026-09-28). "Working through the night" on the surface
                    // is where the night's damage came from on the rung-bucket checkpoint: skeletons
                    // shot the bot on a long haul, a food search wandered the slopes, 20 -> 1.7
                    // health in four minutes, and full47 died there. Underground the night changes
                    // nothing; on the surface, dig in and wait for the morning (NightShelterTask).
                    BlockPos head = mod.getPlayer().getBlockPos().up();
                    // canSleep() is also true in a daytime thunderstorm (right for a bed);
                    // whether that alone is a shelter night is TungstenConfig.nightShelterInStorm.
                    if (kaptainwutax.tungsten.TungstenConfig.get().nightShelterOnSurface
                            && WorldHelper.isShelterNight()
                            && !adris.altoclef.tasks.movement.NightShelterTask.givenUpTonight(mod.getWorld())
                            && mod.getWorld().isSkyVisible(head)) {
                        // No block needed up front: the two cells it digs drop the cap (full50 spent
                        // its first night on the surface for want of one, with 25 items in the pack).
                        if (nightShelterTask == null || nightShelterTask.isFinished()) {
                            nightShelterTask = new adris.altoclef.tasks.movement.NightShelterTask();
                        }
                        setDebugState("No bed: waiting out the night underground");
                        return nightShelterTask;
                    }
                    if (isTaskRunning(mod, nightShelterTask)) {
                        return nightShelterTask;
                    }
                    setDebugState("No bed and none in sight -- working through the night");
                } else {
                    setDebugState("Sleeping through night");
                    return sleepThroughNightTask;
                }
            }
            if (!itemStorage.hasItem(ItemHelper.BED) && bedToTakeAlong(mod)) {
                setDebugState("Getting one bed to sleep in at night.");
                return getOneBedTask;
            }
        }

        if (WorldHelper.getCurrentDimension() == Dimension.NETHER) {
            if (bridgeRestockTask.needed(mod)) {
                setDebugState("Getting blocks for the bridge");
                return bridgeRestockTask;
            }
        }

        // Do we need more eyes?
        boolean needsEyes = !endPortalOpened(mod, endPortalCenterLocation) && WorldHelper.getCurrentDimension() != Dimension.END;

        int filledPortalFrames = getFilledPortalFrames(mod, endPortalCenterLocation);
        int eyesNeededMin = needsEyes ? config.minimumEyes - filledPortalFrames : 0;
        // One short with the portal not seen yet: go and look first. A frame comes filled one time in
        // ten, so seven portals in ten have one, and the other way is a trip to the nether and back.
        if (endPortalCenterLocation == null) eyesNeededMin--;
        int eyesNeeded = needsEyes ? config.targetEyes - filledPortalFrames : 0;

        int eyes = itemStorage.getItemCount(Items.ENDER_EYE);
        if (eyes < eyesNeededMin || (!ranStrongholdLocator && collectingEyes && eyes < eyesNeeded)) {
            collectingEyes = true;
            return getEyesOfEnderTask(mod, eyesNeeded);
        } else {
            collectingEyes = false;
        }

        // make new pickaxe if old one breaks
        if (itemStorage.getItemCount(Items.DIAMOND) >= 3 && !itemStorage.hasItem(Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE)) {
            return TaskCatalogue.getItemTask(Items.DIAMOND_PICKAXE, 1);
        } else if (itemStorage.getItemCount(Items.IRON_INGOT) >= 3 && !itemStorage.hasItem(Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE)) {
            return TaskCatalogue.getItemTask(Items.IRON_PICKAXE, 1);
        } else if (!itemStorage.hasItem(Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE, Items.STONE_PICKAXE)) {
            return TaskCatalogue.getItemTask(Items.STONE_PICKAXE, 1);
        }
        if (!itemStorage.hasItem(Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE, Items.STONE_PICKAXE, Items.WOODEN_PICKAXE)) {
            return TaskCatalogue.getItemTask(Items.WOODEN_PICKAXE, 1);
        }

        // We have eyes. Locate our portal + enter.
        if (WorldHelper.getCurrentDimension() == Dimension.OVERWORLD) {
            ranStrongholdLocator = true;
            if (wayBeforeFood(mod)) {
                setDebugState("One eye for the direction, then food on the way");
                return locateStrongholdTask;
            }
            Task provisions = provisionsForTheEnd(mod);
            if (provisions != null) {
                setDebugState("Getting food before the stronghold");
                return provisions;
            }
            // Get beds before starting our portal location.
            if (WorldHelper.getCurrentDimension() == Dimension.OVERWORLD && needsBeds(mod)) {
                setDebugState("Getting beds before stronghold search.");
                if (!Nav.isExploring() && timer1.elapsed()) {
                    timer1.reset();
                }
                getBedTask = getBedTask(mod);
                return getBedTask;
            } else {
                getBedTask = null;
            }
            if (!itemStorage.hasItem(Items.WATER_BUCKET)) {
                setDebugState("Getting water bucket.");
                return TaskCatalogue.getItemTask(Items.WATER_BUCKET, 1);
            }
            if (!itemStorage.hasItem(Items.FLINT_AND_STEEL)) {
                setDebugState("Getting flint and steel.");
                return TaskCatalogue.getItemTask(Items.FLINT_AND_STEEL, 1);
            }
            if (needsBuildingMaterials(mod)) {
                setDebugState("Collecting building materials.");
                return buildMaterialsTask;
            }

            // The block the beds are clicked against in the End. It was cast in the portal room, before anything
            // asked for the pickaxe that takes it out again: post42, 2026-12-24, broke its last iron one there
            // and cast at a different pool on every try. The general task gets the pickaxe first.
            if (!endPortalOpened(mod, endPortalCenterLocation) && !itemStorage.hasItem(Items.OBSIDIAN)) {
                setDebugState("Getting obsidian for the dragon's beds");
                return TaskCatalogue.getItemTask(Items.OBSIDIAN, 1);
            }

            if (!endPortalFound(mod, endPortalCenterLocation)) {
                // Portal Location
                setDebugState("Locating End Portal...");
                return locateStrongholdTask;
            }

            // WE FOUND END PORTAL AND SHOULD HAVE ALL THE NECESSARY STUFF
            // Destroy silverfish spawner
            if (StorageHelper.miningRequirementMetInventory(MiningRequirement.WOOD)) {
                Optional<BlockPos> silverfish = mod.getBlockScanner().getNearestBlock(blockPos -> (WorldHelper.getSpawnerEntity(blockPos) instanceof SilverfishEntity)
                        , Blocks.SPAWNER);

                if (silverfish.isPresent()) {
                    setDebugState("Breaking silverfish spawner.");
                    return new DestroyBlockTask(silverfish.get());
                }
            }
            if (endPortalOpened(mod, endPortalCenterLocation)) {
                openingEndPortal = false;
                if (needsBuildingMaterials(mod)) {
                    setDebugState("Collecting building materials.");
                    return buildMaterialsTask;
                }
                if (config.placeSpawnNearEndPortal && itemStorage.hasItem(ItemHelper.BED) && (!spawnSetNearPortal(mod, endPortalCenterLocation))) {
                    setDebugState("Setting spawn near end portal");
                    return setSpawnNearPortalTask(mod);

                }
                // We're as ready as we'll ever be, hop into the portal!
                setDebugState("Entering End");
                Task entry = EnterEndPortalTask.find(mod);
                if (entry != null) return entry;
                // The known stronghold can be outside the scan after a
                // supply trip. Verify the surface once the chunk loads.
                return new GetToXZTask(endPortalCenterLocation.getX(), endPortalCenterLocation.getZ());
            } else {
                // Open the portal! (we have enough eyes, do it)
                setDebugState("Opening End Portal");
                openingEndPortal = true;
                // Back from a supply trip the frames are known but not loaded, and the task below wanders until it
                // stumbles on them: five minutes above ground in post44-a1, 2026-12-24.
                if (!endPortalCenterLocation.isWithinDistance(mod.getPlayer().getPos(), 16)) {
                    setDebugState("Returning to the End portal");
                    return new GetWithinRangeOfBlockTask(endPortalCenterLocation, 8);
                }
                return new DoToClosestBlockTask(blockPos -> new InteractWithBlockTask(Items.ENDER_EYE, blockPos), blockPos -> !isEndPortalFrameFilled(mod, blockPos), Blocks.END_PORTAL_FRAME);
            }
        } else if (WorldHelper.getCurrentDimension() == Dimension.NETHER) {
            // The sword, the picks and spare armour used to be thrown out here, once the eyes were made. post31,
            // 2026-12-24: 51 throws in fifty seconds, each picked up again, with one block to dig and the
            // blazes shooting. It died there with fourteen eyes.
            // Portal Location
            setDebugState("Locating End Portal...");
            return locateStrongholdTask;
        }
        return null;
    }

    private long wayMs, wayLastMs;
    private boolean wayGiven;
    private static final long WAY_BUDGET_MS = 60_000;

    /**
     * One eye before the food hunt, so that the hunt walks towards the stronghold. post85, 2026-12-28, came out
     * of the portal with fourteen eyes at hunger 7, went 400 blocks east through badlands, away from the
     * stronghold, and died there after 45 minutes, for most of them too hungry to heal.
     */
    private boolean wayBeforeFood(AltoClef mod) {
        if (wayGiven) return false;
        var player = mod.getPlayer();
        if (endPortalCenterLocation != null || wayMs > WAY_BUDGET_MS) {
            wayGiven = true;
            return false;
        }
        long now = System.currentTimeMillis();
        boolean flying = mod.getEntityTracker().entityFound(net.minecraft.entity.EyeOfEnderEntity.class);
        var way = adris.altoclef.tasks.movement.LocateStrongholdCoordinatesTask.heading();
        if (way != null && !flying) {
            boolean dropped = mod.getEntityTracker().getClosestItemDrop(player.getPos(), Items.ENDER_EYE)
                    .map(e -> e.isInRange(player, 24)).orElse(false);
            if (!dropped) {
                wayGiven = true;
                adris.altoclef.tasks.movement.ExploreOutwardTask.towards(way.x, way.z);
                Debug.logMessage(String.format(java.util.Locale.ROOT, "The stronghold lies towards %.0f, %.0f", way.x, way.z));
                return false;
            }
        } else if (!flying && (player.getHealth() < 8 || !mod.getWorld().isSkyVisible(player.getBlockPos().up()))) {
            return false;   // an eye that comes down inside the rock is lost
        }
        wayMs += Math.min(now - wayLastMs, 1000);
        wayLastMs = now;
        return true;
    }

    /** The road to the stronghold takes about fifty units, and animals are met on it. */
    private static final int PROVISION_UNITS = 80;
    private Task provisionTask;
    private long provisionSpentMs, provisionLastMs;
    /** Under this the pack is as good as empty: about five cooked pieces. */
    private static final double PROVISION_LOW = 40;
    private static final long PROVISION_BUDGET_MS = 12 * 60_000;

    /**
     * Food once the eyes are made, or null. The food task lives in the gather list, and that list is only
     * asked while eyes are missing: both post32 replays (2026-12-24) came home with fourteen eyes, hunger 5
     * and nothing to eat, and went for eleven beds.
     */
    private Task provisionsForTheEnd(AltoClef mod) {
        long now = System.currentTimeMillis();
        long since = Math.min(now - provisionLastMs, 1000);
        provisionLastMs = now;
        boolean emergency = CollectFoodPriorityCalculator.needsEmergencyFood(mod);
        if (provisionTask != null) {
            provisionSpentMs += since;
            if (!provisionTask.isFinished() && (emergency || provisionSpentMs < PROVISION_BUDGET_MS)) return provisionTask;
            Debug.logMessage("Provisions: done with " + StorageHelper.calculateInventoryFoodScore() + " units after "
                    + provisionSpentMs / 1000 + " s");
            provisionTask = null;
            return null;
        }
        // At the portal the way back up costs more than the food brings.
        boolean low = CollectFoodTask.calculateFoodPotential(mod) < PROVISION_LOW
                && provisionSpentMs < PROVISION_BUDGET_MS && !endPortalFound(mod, endPortalCenterLocation);
        if (!emergency && !low) return null;
        provisionTask = new CollectFoodTask(Math.min(config.foodUnits, PROVISION_UNITS));
        return provisionTask;
    }

    /**
     * Sets the spawn point near the portal.
     *
     * @param mod The AltoClef mod instance.
     * @return The task to set the spawn point near the portal.
     */
    private Task setSpawnNearPortalTask(AltoClef mod) {
        if (setBedSpawnTask.isSpawnSet()) {
            bedSpawnLocation = setBedSpawnTask.getBedSleptPos();
        } else {
            bedSpawnLocation = null;
        }

        if (isTaskRunning(mod, setBedSpawnTask)) {
            setDebugState("Setting spawnpoint now.");
            return setBedSpawnTask;
        }

        // Check if the player is within range of the portal
        if (WorldHelper.inRangeXZ(mod.getPlayer(), WorldHelper.toVec3d(endPortalCenterLocation), END_PORTAL_BED_SPAWN_RANGE)) {
            return setBedSpawnTask;
        } else {
            setDebugState("Approaching portal (to set spawnpoint)");
            return new GetToXZTask(endPortalCenterLocation.getX(), endPortalCenterLocation.getZ());
        }
    }

    /**
     * Returns a Task to handle Blaze Rods based on the given count.
     *
     * @param mod   The AltoClef mod instance.
     * @param count The desired count of Blaze Rods.
     * @return A Task to handle Blaze Rods.
     */
    private Task getBlazeRodsTask(AltoClef mod, int count) {
        EntityTracker entityTracker = mod.getEntityTracker();

        if (entityTracker.itemDropped(Items.BLAZE_ROD)) {
            Debug.logInternal("Blaze Rod dropped, picking it up.");
            return new PickupDroppedItemTask(Items.BLAZE_ROD, 1);
        } else if (entityTracker.itemDropped(Items.BLAZE_POWDER)) {
            Debug.logInternal("Blaze Powder dropped, picking it up.");
            return new PickupDroppedItemTask(Items.BLAZE_POWDER, 1);
        } else {
            Debug.logInternal("No Blaze Rod or Blaze Powder dropped, collecting Blaze Rods.");
            return new CollectBlazeRodsTask(count);
        }
    }

    /**
     * Returns a Task to obtain Ender Pearls.
     *
     * @param mod   The mod instance.
     * @param count The desired number of Ender Pearls.
     * @return The Task to obtain Ender Pearls.
     */
    private Task getEnderPearlTask(AltoClef mod, int count) {
        if (mod.getEntityTracker().itemDropped(Items.ENDER_PEARL)) {
            return new PickupDroppedItemTask(Items.ENDER_PEARL, 1);
        }

        // Check if we should barter Pearls instead of hunting Endermen.
        if (config.barterPearlsInsteadOfEndermanHunt) {
            // Check if Golden Helmet is not equipped, and equip it.
            if (!StorageHelper.isArmorEquipped(Items.GOLDEN_HELMET)) {
                return new EquipArmorTask(Items.GOLDEN_HELMET);
            }
            // Trade with Piglins for Ender Pearls.
            return new TradeWithPiglinsTask(32, Items.ENDER_PEARL, count);
        }

        boolean endermanFound = mod.getEntityTracker().entityFound(EndermanEntity.class);
        boolean pearlDropped = mod.getEntityTracker().itemDropped(Items.ENDER_PEARL);

        // Check if we have found an Enderman or Ender Pearl and have enough Twisting Vines.
        if (endermanFound || pearlDropped) {
            Optional<Entity> toKill = mod.getEntityTracker().getClosestEntity(EndermanEntity.class);
            if (toKill.isPresent() && mod.getEntityTracker().isEntityReachable(toKill.get())) {
                return new KillEndermanTask(count);
            }
        }

        // Search for Ender Pearls within the warped forest biome.
        // They spawn 24 blocks and more away. Standing still forever is no way to meet one.
        long now = System.currentTimeMillis();
        if (pearlWander != null) {
            if (!(pearlWander.isActive() && pearlWander.isFinished()) && now - pearlWaitMs < PEARL_WANDER_MS) {
                setDebugState("No enderman here, trying the next part of the forest");
                return pearlWander;
            }
            pearlWander = null;
            pearlWaitMs = now;
        }
        if (now - pearlTickMs > 2_000) pearlWaitMs = now;
        pearlTickMs = now;
        if (now - pearlWaitMs > PEARL_WAIT_MS) {
            pearlWander = new TimeoutWanderTask(24);
            pearlWaitMs = now;
            return pearlWander;
        }
        setDebugState("Waiting for endermen to spawn... ");
        return null;
    }

    /**
     * Calculates the target number of beds based on the configuration settings.
     *
     * @param mod The AltoClef mod instance.
     * @return The target number of beds.
     */
    private int getTargetBeds(AltoClef mod) {
        // Check if spawn needs to be set near the end portal
        boolean needsToSetSpawn = config.placeSpawnNearEndPortal && (!spawnSetNearPortal(mod, endPortalCenterLocation) && !isTaskRunning(mod, setBedSpawnTask));

        // Calculate the number of beds in the end
        int bedsInEnd = Arrays.stream(ItemHelper.BED).mapToInt(bed -> cachedEndItemDrops.getOrDefault(bed, 0)).sum();

        // Calculate the target number of beds
        int targetBeds = config.requiredBeds + (needsToSetSpawn ? 1 : 0) - bedsInEnd;

        // Output debug information
        Debug.logInternal("needsToSetSpawn: " + needsToSetSpawn);
        Debug.logInternal("bedsInEnd: " + bedsInEnd);
        Debug.logInternal("targetBeds: " + targetBeds);

        return targetBeds;
    }

    /**
     * Checks if the player needs to acquire more beds.
     *
     * @param mod The instance of the AltoClef mod.
     * @return True if the player needs more beds, false otherwise.
     */
    private boolean needsBeds(AltoClef mod) {
        // Calculate the total number of end items obtained from breaking beds
        int totalEndItems = 0;
        for (Item bed : ItemHelper.BED) {
            totalEndItems += cachedEndItemDrops.getOrDefault(bed, 0);
        }

        // Get the current number of beds in the player's inventory
        int itemCount = mod.getItemStorage().getItemCount(ItemHelper.BED);

        // Get the target number of beds to have
        int targetBeds = getTargetBeds(mod);

        // Log the values for debugging purposes
        Debug.logInternal("Total End Items: " + totalEndItems);
        Debug.logInternal("Item Count: " + itemCount);
        Debug.logInternal("Target Beds: " + targetBeds);

        // Check if the player needs to acquire more beds
        boolean needsBeds = (itemCount + totalEndItems) < targetBeds;

        // Log the result for debugging purposes
        Debug.logInternal("Needs Beds: " + needsBeds);

        // Return whether the player needs more beds
        return needsBeds;
    }

    /**
     * Retrieves a task to obtain the desired number of beds.
     *
     * @param mod The AltoClef mod instance.
     * @return The task to obtain the beds.
     */
    private Task getBedTask(AltoClef mod) {
        int targetBeds = getTargetBeds(mod);
        if (!mod.getItemStorage().hasItem(Items.SHEARS) && !anyBedsFound(mod)) {
            Debug.logInternal("Getting shears.");
            return TaskCatalogue.getItemTask(Items.SHEARS, 1);
        }
        Debug.logInternal("Getting beds.");
        return TaskCatalogue.getItemTask("bed", targetBeds);
    }

    /**
     * A bed in the inventory, a known breakable bed block within a short walk, or a bed block right
     * next to the player.
     *
     * <p>Any known bed used to do. post64 (2026-12-27) stood on the surface at dusk for a minute and a
     * half, digging in one tick and setting off the next for a bed 109 blocks below, in a trial chamber.
     *
     * <p>The last check reads the world directly. The block scanner learns about a bed placed a
     * moment ago only on its next rescan, and in that gap the bed is neither in the inventory nor
     * "found": full51 placed its bed at night, the sleep branch saw no bed at all, and the bot dug a
     * night shelter two blocks away from it.
     */
    private boolean bedAtHand(AltoClef mod) {
        if (mod.getItemStorage().hasItem(ItemHelper.BED)) return true;
        BlockPos feet = mod.getPlayer().getBlockPos();
        if (mod.getBlockScanner().anyFound(bed -> Math.abs(bed.getY() - feet.getY()) <= BED_WALK_DROP
                && bed.isWithinDistance(feet, BED_WALK) && WorldHelper.canBreak(bed),
                ItemHelper.itemsToBlocks(ItemHelper.BED))) {
            return true;
        }
        for (BlockPos p : BlockPos.iterate(feet.add(-BED_NEAR_RADIUS, -3, -BED_NEAR_RADIUS),
                feet.add(BED_NEAR_RADIUS, 3, BED_NEAR_RADIUS))) {
            if (mod.getWorld().getBlockState(p).getBlock() instanceof net.minecraft.block.BedBlock) return true;
        }
        return false;
    }

    private static final int BED_NEAR_RADIUS = 8;
    /** How far, and how far up or down, a bed is still worth walking to at nightfall. */
    private static final int BED_WALK = 48, BED_WALK_DROP = 16;

    /**
     * Is there a bed to pick up, and has today's time for it not run out?
     *
     * <p>⛔ This held on for as long as its own task ran, found bed or not. In both replays of
     * 2026-12-22 from the lava lake, iron armour on and the portal half cast, the collector had
     * given the bed up and wandered "for Infinity blocks": 23 minutes in one spot, then 19 minutes
     * round the caves. A bed is a convenience; a minute a day is what it is worth.
     */
    private boolean bedToTakeAlong(AltoClef mod) {
        long day = mod.getWorld().getTimeOfDay() / 24000L;
        if (day != bedTakeDay) {
            bedTakeDay = day;
            bedTakeSpentMs = 0;
        }
        if (bedTakeSpentMs > BED_TAKE_BUDGET_MS) return false;
        if (!mod.getEntityTracker().itemDropped(ItemHelper.BED)
                && !mod.getBlockScanner().anyFound(WorldHelper::canBreak, ItemHelper.itemsToBlocks(ItemHelper.BED))) return false;
        long now = System.currentTimeMillis();
        if (bedTakeLastMs > 0) bedTakeSpentMs += Math.min(1000, now - bedTakeLastMs);
        bedTakeLastMs = now;
        return true;
    }

    private long bedTakeDay = -1, bedTakeSpentMs, bedTakeLastMs;
    private static final long BED_TAKE_BUDGET_MS = 60_000;

    /**
     * Checks if any beds are found in the game.
     *
     * @param mod The AltoClef mod instance.
     * @return true if beds are found either in blocks or entities, false otherwise.
     */
    private boolean anyBedsFound(AltoClef mod) {
        // Get the block and entity trackers from the mod instance.
        BlockScanner blockTracker = mod.getBlockScanner();
        EntityTracker entityTracker = mod.getEntityTracker();

        // Check if any beds are found in blocks.
        boolean bedsFoundInBlocks = blockTracker.anyFound(ItemHelper.itemsToBlocks(ItemHelper.BED));

        // Check if any beds are dropped by entities.
        boolean bedsFoundInEntities = entityTracker.itemDropped(ItemHelper.BED);

        // Log a message if beds are found in blocks.
        if (bedsFoundInBlocks) {
            Debug.logInternal("Beds found in blocks");
        }

        // Log a message if beds are found in entities.
        if (bedsFoundInEntities) {
            Debug.logInternal("Beds found in entities");
        }

        // Return true if beds are found either in blocks or entities.
        return bedsFoundInBlocks || bedsFoundInEntities;
    }

    /**
     * Searches for the position of an end portal frame by averaging the known locations of the frames.
     * Returns the center position of the frames if enough frames are found, otherwise returns null.
     *
     * @param mod The AltoClef instance.
     * @return The position of the end portal frame, or null if not enough frames are found.
     */

    // FIXED (was: FIXME note that this doesnt work correctly and only returns a postion that is
    // WITHIN the end portal, not its center -MiranCZ). TODOS.md, 2026-09-03/04:
    // Math.round(bpos.getX() + 0.5) here always equals bpos.getX() + 1 -- an integer plus an
    // exact .5 always rounds UP in Math.round -- so every accumulated term carried a systematic
    // (+1,+1,+1) shift instead of the frame's own value. A symmetric 12-frame ring's raw
    // coordinate average already IS the portal's center block, so the shift landed the computed
    // "center" one block off on every axis instead -- exactly the FIXME's own complaint, and
    // worse than cosmetic: endPortalOpened() (below) checks Blocks.END_PORTAL at this EXACT
    // position, and the portal's fill sits on the SAME Y layer as its frame ring, so a +1 on Y
    // alone can point the check one block ABOVE the actual portal and read "not open" on a
    // portal that genuinely is.
    /** G102: the portal's average was logged every tick -- 13446 lines in one run, all the same
     *  value, printed 1700 blocks away after a respawn. Once per change is the whole story. */
    private static Vec3d lastLoggedPortalAverage = null;

    private BlockPos doSimpleSearchForEndPortal(AltoClef mod) {
        List<BlockPos> frames = mod.getBlockScanner().getKnownLocations(Blocks.END_PORTAL_FRAME);

        if (frames.size() >= END_PORTAL_FRAME_COUNT) {
            // Calculate the average position of the frames.
            Vec3d average = frames.stream().reduce(Vec3d.ZERO, (accum, bpos) -> accum.add(bpos.getX(), bpos.getY(), bpos.getZ()), Vec3d::add).multiply(1d / frames.size());

            // Log the average position -- once per value (G102).
            if (lastLoggedPortalAverage == null || !lastLoggedPortalAverage.equals(average)) {
                mod.log("Average Position: " + average);
                lastLoggedPortalAverage = average;
            }

            // Round to the nearest block rather than truncate: a symmetric ring averages to an
            // exact integer already, but rounding is the honest operation if it ever does not
            // (an extra or missing frame in the known-locations list).
            return new BlockPos(new Vec3i(Math.round((float) average.x), Math.round((float) average.y), Math.round((float) average.z)));
        }

        // Log that there are not enough frames.
        Debug.logInternal("Not enough frames");

        return null;
    }

    /**
     * Returns the number of filled portal frames around the end portal center.
     *
     * @param mod             The AltoClef mod instance.
     * @param endPortalCenter The center position of the end portal.
     * @return The number of filled portal frames.
     */
    private int getFilledPortalFrames(AltoClef mod, BlockPos endPortalCenter) {
        if (endPortalCenter == null) {
            return 0;
        }

        // Get all the frame blocks around the end portal center.
        List<BlockPos> frameBlocks = getFrameBlocks(mod,endPortalCenter);

        // Check if all the frame blocks are loaded.
        if (frameBlocks.stream().allMatch(blockPos -> mod.getChunkTracker().isChunkLoaded(blockPos))) {
            // Calculate the sum of filled frames using a stream and mapToInt.
            cachedFilledPortalFrames = frameBlocks.stream().mapToInt(blockPos -> {
                boolean isFilled = isEndPortalFrameFilled(mod, blockPos);
                // Log whether the frame is filled or not.
                if (isFilled) {
                    Debug.logInternal("Portal frame at " + blockPos + " is filled.");
                } else {
                    Debug.logInternal("Portal frame at " + blockPos + " is not filled.");
                }
                return isFilled ? 1 : 0;
            }).sum();
        }

        return cachedFilledPortalFrames;
    }

    /**
     * Checks if a chest at the given block position can be looted.
     *
     * @param mod      The instance of the mod.
     * @param blockPos The block position of the chest to check.
     * @return True if the chest can be looted as a portal chest, false otherwise.
     */
    private boolean canBeLootablePortalChest(AltoClef mod, BlockPos blockPos) {
        // Check if the block above is water or if the y-coordinate is below 50
        return mod.getWorld().getBlockState(blockPos.up()).getBlock() != Blocks.WATER && blockPos.getY() >= 50;

       /* // Define the minimum and maximum positions to scan for NETHERRACK blocks
        BlockPos minPos = blockPos.add(-4, -2, -4);
        BlockPos maxPos = blockPos.add(4, 2, 4);

        // Log the scanning region
        Debug.logInternal("Scanning region from " + minPos + " to " + maxPos);

        // Scan the region defined by minPos and maxPos
        for (BlockPos checkPos : WorldHelper.scanRegion(mod, minPos, maxPos)) {
            // Check if the block at checkPos is NETHERRACK
            if (mod.getWorld().getBlockState(checkPos).getBlock() == Blocks.NETHERRACK) {
                return true;
            }
        }

        // Log that the blockPos is added to the list of not ruined portal chests
        Debug.logInternal("Adding blockPos " + blockPos + " to the list of not ruined portal chests");

        // Add the blockPos to the list of not ruined portal chests
        notRuinedPortalChests.add(blockPos);

        return false;*/
    }

    private Task getEyesOfEnderTask(AltoClef mod, int targetEyes) {
        if (mod.getEntityTracker().itemDropped(Items.ENDER_EYE)) {
            setDebugState("Picking up Dropped Eyes");
            return new PickupDroppedItemTask(Items.ENDER_EYE, targetEyes);
        }

        int eyeCount = mod.getItemStorage().getItemCount(Items.ENDER_EYE);
        int blazePowderCount = mod.getItemStorage().getItemCount(Items.BLAZE_POWDER);
        int blazeRodCount = mod.getItemStorage().getItemCount(Items.BLAZE_ROD);

        int blazeRodTarget = (int) Math.ceil(((double) targetEyes - eyeCount - blazePowderCount) / 2.0);
        int enderPearlTarget = targetEyes - eyeCount;

        boolean needsBlazeRods = blazeRodCount < blazeRodTarget;
        boolean needsBlazePowder = eyeCount + blazePowderCount < targetEyes;
        boolean needsEnderPearls = mod.getItemStorage().getItemCount(Items.ENDER_PEARL) < enderPearlTarget;

        if (needsBlazePowder && !needsBlazeRods) {
            // We have enough blaze rods.
            setDebugState("Crafting blaze powder");
            return TaskCatalogue.getItemTask(Items.BLAZE_POWDER, targetEyes - eyeCount);
        }

        if (!needsBlazePowder && !needsEnderPearls) {
            // Craft ender eyes
            setDebugState("Crafting Ender Eyes");
            return TaskCatalogue.getItemTask(Items.ENDER_EYE, targetEyes);
        }


        // Get blaze rods + pearls...
        switch (WorldHelper.getCurrentDimension()) {
            case OVERWORLD -> {
                PriorityTask toGather = null;
                // The nether step competes as a priority of its own (TungstenConfig.netherPriority):
                // a gather task must beat it to run first, where anything above zero used to.
                double netherFloor = kaptainwutax.tungsten.TungstenConfig.get().netherPriority;
                double maxPriority = netherFloor;

                if (!gatherResources.isEmpty()) {
                    if (!forcedTaskTimer.elapsed() && isTaskRunning(mod, lastTask) && lastGather != null && lastGather.calculatePriority(mod) > netherFloor) {
                        return lastTask;
                    }

                    if (!changedTaskTimer.elapsed() && lastTask != null && !lastGather.bypassForceCooldown && isTaskRunning(mod, lastTask)) {
                        return lastTask;
                    }
                    if (isTaskRunning(mod, lastTask) && lastGather != null && lastGather.shouldForce()) {
                        return lastTask;
                    }

                    for (PriorityTask gatherResource : gatherResources) {
                        double priority = gatherResource.calculatePriority(mod);

                        if (priority > maxPriority) {
                            maxPriority = priority;
                            toGather = gatherResource;
                        }
                    }
                }
                if (toGather != null) {
                    boolean sameTask = lastGather == toGather;

                    setDebugState("Priority: " + String.format(Locale.US, "%.2f", maxPriority) + ", " + toGather);
                    if (!sameTask && prevLastGather == toGather && lastTask != null && lastGather.calculatePriority(mod) > netherFloor && isTaskRunning(mod, lastTask)) {
                        mod.logWarning("might be stuck or switching too much, forcing current resource for a bit more");
                        changedTaskTimer.reset();
                        prevLastGather = null; //do not force infinitely, 3 sec should be enough I hope
                        setDebugState("Priority: FORCED, " + lastGather);
                        return lastTask;
                    }


                    if (sameTask && toGather.canCache()) {
                        return lastTask;
                    }
                    if (!sameTask) {
                        taskChanges.add(0, new TaskChange(lastGather, toGather, mod.getPlayer().getBlockPos()));
                    }

                    if (taskChanges.size() >= 3 && !sameTask) {
                        TaskChange t1 = taskChanges.get(0);
                        TaskChange t2 = taskChanges.get(1);
                        TaskChange t3 = taskChanges.get(2);

                        if (t1.original == t2.interrupt && t1.pos.isWithinDistance(t3.pos, 5) && t3.original == t1.interrupt) {
                            forcedTaskTimer.reset();
                            mod.logWarning("Probably stuck! Forcing timer...");
                            taskChanges.clear();
                            return lastTask;
                        }
                        if (taskChanges.size() > 3) {
                            taskChanges.remove(taskChanges.size() - 1);
                        }
                    }


                    prevLastGather = lastGather;
                    lastGather = toGather;

                    Task task = toGather.getTask(mod);


                    if (!sameTask) {
                        if (lastTask instanceof SmeltInFurnaceTask && !(task instanceof SmeltInFurnaceTask) && !mod.getItemStorage().hasItem(Items.FURNACE)) {
                            pickupFurnace = true;
                            lastGather = null;
                            lastTask = null;
                            StorageHelper.closeScreen();
                            return null;
                        } else if (lastTask instanceof SmeltInSmokerTask && !(task instanceof SmeltInSmokerTask) && !mod.getItemStorage().hasItem(Items.SMOKER)) {
                            pickupSmoker = true;
                            lastGather = null;
                            lastTask = null;
                            StorageHelper.closeScreen();
                            return null;
                            // TODO implement crafting
                        } else if (lastTask != null && task != null && !toGather.needCraftingOnStart(mod)) {
                            pickupCrafting = true;
                            lastGather = null;
                            lastTask = null;
                            StorageHelper.closeScreen();
                            return null;
                        }
                    }

                    lastTask = task;

                    changedTaskTimer.reset();
                    return task;
                }


                if (needsBuildingMaterials(mod)) {
                    setDebugState("Collecting building materials.");
                    return buildMaterialsTask;
                }
                if (!gearFromHeldIron && !goToNetherTask.isActive() && affordableIronGear(mod) > 0
                        && mod.getItemStorage().hasItem(Items.RAW_IRON)) {
                    gearFromHeldIron = true;
                    Debug.logMessage("No more iron to gather: making gear from what is held, "
                            + affordableIronGear(mod) + " ingots' worth");
                    return null;
                }
                // Then go to the nether.
                setDebugState("Going to Nether");

                // make new pickaxe if old one breaks
                // TODO refactor duplicated code
                ItemStorageTracker itemStorage = mod.getItemStorage();
                if (itemStorage.getItemCount(Items.DIAMOND) >= 3 && !itemStorage.hasItem(Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE)) {
                    return TaskCatalogue.getItemTask(Items.DIAMOND_PICKAXE, 1);
                } else if (itemStorage.getItemCount(Items.IRON_INGOT) >= 3 && !itemStorage.hasItem(Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE)) {
                    return TaskCatalogue.getItemTask(Items.IRON_PICKAXE, 1);
                } else if (!itemStorage.hasItem(Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE, Items.STONE_PICKAXE)) {
                    return TaskCatalogue.getItemTask(Items.STONE_PICKAXE, 1);
                }
                if (!itemStorage.hasItem(Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE, Items.STONE_PICKAXE, Items.WOODEN_PICKAXE)) {
                    return TaskCatalogue.getItemTask(Items.WOODEN_PICKAXE, 1);
                }

                Task wood = woodForTheNether(mod);
                if (wood != null) {
                    setDebugState("Getting wood for the tools of the trip");
                    return wood;
                }

                // ⛔ PIGLINS ATTACK A PLAYER WITH NO GOLD ON (2026-10-22). Measured from nether-fresh:
                // "slain by Piglin", and a piglin fight that ended "fell from a high place", in runs
                // that otherwise survived; the gold helmet was only ever made from gold that happened
                // to be in the pack. Fetch one before the trip -- mined, smelted, crafted -- but on a
                // budget: the food gate taught that an unbounded "first collect X" stalls where X is
                // scarce, so after GOLD_BUDGET_S the trip goes ahead without it.
                if (!goToNetherTask.isActive() && !hasAnyGoldArmor(mod) && !goldGivenUp
                        && itemStorage.hasItem(Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE)) {
                    if (goldSinceMs == 0) goldSinceMs = System.currentTimeMillis();
                    if (System.currentTimeMillis() - goldSinceMs < GOLD_BUDGET_S * 1000L) {
                        if (goldHelmetTask == null) goldHelmetTask = TaskCatalogue.getItemTask(Items.GOLDEN_HELMET, 1);
                        setDebugState("Getting a gold helmet for the piglins");
                        return goldHelmetTask;
                    }
                    goldGivenUp = true;
                    goldHelmetGivenUp++;
                    Debug.logMessage("No gold helmet within " + GOLD_BUDGET_S + " s; going to the nether without it");
                }

                // DO NOT INTERRUPT GOING TO NETHER
                gatherResources.clear();

                //prevents from getting stuck
                if (!(lastTask instanceof DefaultGoToDimensionTask)) {
                    goToNetherTask = new DefaultGoToDimensionTask(Dimension.NETHER);
                }
                lastTask = goToNetherTask;
                return goToNetherTask;
            }
            case NETHER -> {
                if (isTaskRunning(mod, safeNetherPortalTask)) {
                    return safeNetherPortalTask;
                }

                if (mod.getPlayer().getPortalCooldown() != 0 && safeNetherPortalTask == null) {
                    safeNetherPortalTask = new SafeNetherPortalTask();
                    return safeNetherPortalTask;
                }

                mod.getInputControls().release(Input.MOVE_FORWARD);
                mod.getInputControls().release(Input.MOVE_LEFT);
                mod.getInputControls().release(Input.SNEAK);

                BlockPos pos = mod.getPlayer().getSteppingPos();
                if (!escaped && mod.getWorld().getBlockState(pos).getBlock().equals(Blocks.SOUL_SAND) &&
                        (mod.getWorld().getBlockState(pos.east()).getBlock().equals(Blocks.OBSIDIAN) ||
                                mod.getWorld().getBlockState(pos.west()).getBlock().equals(Blocks.OBSIDIAN) ||
                                mod.getWorld().getBlockState(pos.south()).getBlock().equals(Blocks.OBSIDIAN) ||
                                mod.getWorld().getBlockState(pos.north()).getBlock().equals(Blocks.OBSIDIAN))) {

                    LookHelper.lookAt(mod, pos);
                    mod.getInputControls().hold(Input.CLICK_LEFT);
                    return null;
                }
                if (!escaped) {
                    escaped = true;
                    mod.getInputControls().release(Input.CLICK_LEFT);
                }

                // Avoidance.java:78 treats angry endermen as threats.
                // Keep the shelter's pickup veto in force in the parent
                // task too. Otherwise the first drop can call us off the
                // roof while the second enderman is still attacking.
                if (needsEnderPearls && adris.altoclef.tasks.entity.EndermanShelterTask.fightingFromCover()) {
                    setDebugState("Finishing the encounter under cover");
                    return new KillEndermanTask(enderPearlTarget);
                }

                // ⛔ FOOD IN THE NETHER (2026-09-26). The food priority task lives in the Overworld
                // gather list; this branch never asked. n51 ended 30 minutes with 9 pearls, no food
                // and health falling; resumed, it wandered "Searching for fortress" at 0.6 health by
                // the lava sea and died. CollectFoodTask in the Nether hunts hoglins, or goes back to
                // the Overworld when there is no food in sight. Held until it finishes.
                if (isTaskRunning(mod, netherFoodTask)) {
                    if (adris.altoclef.tasks.container.CookFood.isCooking(netherFoodTask) && !quiet(mod)) {
                        Debug.logMessage("Nether: company while cooking, leaving the furnace");
                        StorageHelper.closeScreen();
                        netherFoodTask = null;
                        cookAskedMs = System.currentTimeMillis();
                    } else {
                        setDebugState("Restocking food in the Nether");
                        return netherFoodTask;
                    }
                }
                Task trees = backForWood(mod);
                if (trees != null) {
                    setDebugState("Back to the Overworld for wood");
                    return trees;
                }
                int stock = StorageHelper.calculateInventoryFoodScore();
                boolean emergency = CollectFoodPriorityCalculator.needsEmergencyFood(mod);
                if (emergency || stock < NETHER_MIN_FOOD_UNITS) {
                    // Baritone CalculationContext.java:108 checks current hunger
                    // for sprinting. It has no cooking task. Recheck actual food
                    // after a local batch before travelling for supplies. In
                    // threeNearA three porkchops would yield 24 units, enough
                    // to keep hunting without a round trip through the portal.
                    netherFoodTask = quiet(mod) ? CollectFoodTask.cookFromSupplies(mod) : null;
                    if (netherFoodTask == null) netherFoodTask = new CollectFoodTask(NETHER_FOOD_UNITS);
                    Debug.logMessage("Nether restock: units=" + stock + " emergency=" + emergency
                            + " hunger=" + mod.getPlayer().getHungerManager().getFoodLevel()
                            + " eating=" + mod.getPlayer().isUsingItem()
                            + " cursor=" + StorageHelper.getItemStackInCursorSlot()
                            + " task=" + netherFoodTask.getClass().getSimpleName());
                    setDebugState("Restocking food in the Nether");
                    return netherFoodTask;
                }
                Task cooking = cookRawMeatWhileQuiet(mod);
                if (cooking != null) {
                    netherFoodTask = cooking;
                    setDebugState("Cooking the raw meat while it is quiet");
                    return netherFoodTask;
                }

                if (!needsEnderPearls && !gotToFortress && !hasRods && needsBlazeRods) {
                    Task batch = tunnelPicks(mod, blazeRodTarget - blazeRodCount);
                    if (batch != null) {
                        setDebugState("Preparing tools for the fortress approach");
                        return batch;
                    }
                }

                // make new pickaxe if old one breaks
                ItemStorageTracker itemStorage = mod.getItemStorage();
                if (itemStorage.getItemCount(Items.DIAMOND) >= 3 && !itemStorage.hasItem(Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE)) {
                    return TaskCatalogue.getItemTask(Items.DIAMOND_PICKAXE, 1);
                } else if (itemStorage.getItemCount(Items.IRON_INGOT) >= 3 && !itemStorage.hasItem(Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE)) {
                    return TaskCatalogue.getItemTask(Items.IRON_PICKAXE, 1);
                } else if (!itemStorage.hasItem(Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE, Items.STONE_PICKAXE)) {
                    return TaskCatalogue.getItemTask(Items.STONE_PICKAXE, 1);
                }
                if (!itemStorage.hasItem(Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE, Items.STONE_PICKAXE, Items.WOODEN_PICKAXE)) {
                    return TaskCatalogue.getItemTask(Items.WOODEN_PICKAXE, 1);
                }

                if (mod.getItemStorage().getItemCount(Items.BLAZE_ROD) * 2 + mod.getItemStorage().getItemCount(Items.BLAZE_POWDER) + mod.getItemStorage().getItemCount(Items.ENDER_EYE) >= 14) {
                    hasRods = true;
                }

                double rodDistance = mod.getBlockScanner().distanceToClosest(Blocks.NETHER_BRICKS);
                Task backToFortress = returnToFortress(mod, rodDistance);
                if (backToFortress != null && !needsEnderPearls && !hasRods) {
                    setDebugState("Returning to the fortress");
                    return backToFortress;
                }
                Optional<BlockPos> forest = WarpedForest.nearest(mod);
                double pearlDistance = forest.map(p -> Math.sqrt(p.getSquaredDistance(mod.getPlayer().getPos())))
                        .orElse(Double.POSITIVE_INFINITY);

                // ExploreProcess.java:100-105 routes to unexplored chunks.
                // With enough pearls, finding the same forest cannot finish
                // the search. groveA spent 250 s between two lava banks.
                if (!needsEnderPearls && !gotToFortress && !Double.isFinite(rodDistance)) {
                    setDebugState("Searching for fortress");
                    return fortressSearch;
                }
                if (pearlDistance == Double.POSITIVE_INFINITY && rodDistance == Double.POSITIVE_INFINITY) {
                    setDebugState("Neither fortress or warped forest found... wandering");
                    if (isTaskRunning(mod, searchTask)) {
                        return searchTask;
                    }

                    searchTask = new SearchChunkForBlockTask(p -> WarpedForest.grows(mod.getWorld(), p),
                            Blocks.TWISTING_VINES, Blocks.TWISTING_VINES_PLANT, Blocks.WARPED_HYPHAE, Blocks.WARPED_NYLIUM, Blocks.NETHER_BRICKS);
                    return searchTask;
                }

                if ((rodDistance < pearlDistance && !hasRods && !gettingPearls) || !needsEnderPearls) {
                    if (!gotToFortress) {
                        // Bricks alone were not enough: post26, 2026-12-24, bridged at y=78 over the spawner at
                        // y=63 and on towards the next one, through the blazes. From here the hunt has its way in.
                        if (mod.getBlockScanner().anyFoundWithinDistance(5, Blocks.NETHER_BRICKS) || blazeSpawnerNear(mod)) {
                            gotToFortress = true;
                        } else {
                            if (!mod.getBlockScanner().anyFound(Blocks.NETHER_BRICKS)) {
                                setDebugState("Searching for fortress");
                                return fortressSearch;
                            }

                            if (WorldHelper.inRangeXZ(mod.getPlayer().getPos(),
                                    WorldHelper.toVec3d(mod.getBlockScanner().getNearestBlock(Blocks.NETHER_BRICKS).get()), 2)) {

                                setDebugState("trying to get to fortress");
                                return new GetToBlockTask(mod.getBlockScanner().getNearestBlock(Blocks.NETHER_BRICKS).get());
                            }

                            setDebugState("Getting close to fortress");

                            if ((cachedFortressTask != null && !fortressTimer.elapsed() &&
                                    mod.getPlayer().getPos().distanceTo(WorldHelper.toVec3d(cachedFortressTask.blockPos)) - 1 > prevPos.getManhattanDistance(cachedFortressTask.blockPos) / 2d
                            ) || !Nav.isSafeToCancel()) {
                                if (cachedFortressTask != null) {
                                    mod.log(mod.getPlayer().getPos().distanceTo(WorldHelper.toVec3d(cachedFortressTask.blockPos)) + " : " + prevPos.getManhattanDistance(cachedFortressTask.blockPos) / 2);
                                    return cachedFortressTask;
                                }
                            }

                            // 'isEqual' is fucking me up here, so I have to reset the task
                            if (resetFortressTask) {
                                resetFortressTask = false;
                                return null;
                            }
                            resetFortressTask = true;

                            fortressTimer.reset();
                            mod.log("new");

                            prevPos = mod.getPlayer().getBlockPos();

                            BlockPos p = mod.getBlockScanner().getNearestBlock(Blocks.NETHER_BRICKS).get();
                            int distance = (int) (mod.getPlayer().getPos().distanceTo(WorldHelper.toVec3d(p)) / 2);
                            if (cachedFortressTask != null) {
                                // prevents from getting stuck in place
                                distance = Math.min(cachedFortressTask.range - 1, distance);
                            }
                            if (distance < 0) {
                                gotToFortress = true;
                            } else {
                                cachedFortressTask = new GetWithinRangeOfBlockTask(p, distance);
                                return cachedFortressTask;
                            }
                        }
                    }
                    setDebugState("Getting Blaze Rods");
                    return getBlazeRodsTask(mod, blazeRodTarget);
                }


                if (forest.isEmpty()) {
                    gotToBiome = false;
                    biomePos = null;
                    setDebugState("Looking for a warped forest");
                    return new TimeoutWanderTask();
                }
                // "Got there" used to hold for good. A hunt or a fall can leave the forest behind.
                if (gotToBiome && pearlDistance > FOREST_LEFT) {
                    gotToBiome = false;
                    biomePos = null;
                }

                // In three dimensions: iron7 stopped in its own tunnel 11 blocks under the goal.
                if (!gotToBiome && (biomePos == null
                        || !biomePos.isWithinDistance(mod.getPlayer().getPos(), 24) || !Nav.isSafeToCancel())) {
                    if (biomePos != null) {
                        setDebugState("Going to biome");

                        return new GetWithinRangeOfBlockTask(biomePos, 20);
                    } else {
                        gettingPearls = true;
                        setDebugState("Getting Ender Pearls");
                        biomePos = forest.get();
                        Debug.logMessage("Warped forest at " + biomePos.toShortString());
                        return new TimeoutWanderTask();
                    }
                } else {
                    gotToBiome = true;
                }

                return getEnderPearlTask(mod, enderPearlTarget);

            }
            case END -> throw new UnsupportedOperationException("You're in the end. Don't collect eyes here.");
        }
        return null;
    }

    private record TaskChange(PriorityTask original, PriorityTask interrupt, BlockPos pos) {
    }

    private class DistanceOrePriorityCalculator extends DistanceItemPriorityCalculator {

        private final Item oreItem;

        public DistanceOrePriorityCalculator(Item oreItem, double multiplier, double unneededMultiplier, double unneededDistanceThreshold, int minCount, int maxCount) {
            super(multiplier, unneededMultiplier, unneededDistanceThreshold, minCount, maxCount);
            this.oreItem = oreItem;
        }

        @Override
        public void update(int count) {
            int have = getCountWithCraftedFromOre(mod, oreItem);
            if (oreItem == Items.RAW_IRON) {
                tickIronGearBudget(mod);
                // Out of time: what is still missing counts as had, and the trip goes ahead.
                if (ironGearGivenUp) have += missingIronGear(mod);
            }
            super.update(have);
        }

    }


}
