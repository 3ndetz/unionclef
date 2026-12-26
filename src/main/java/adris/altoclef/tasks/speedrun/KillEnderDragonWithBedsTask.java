package adris.altoclef.tasks.speedrun;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.construction.DestroyBlockTask;
import adris.altoclef.tasks.construction.PlaceFromSpotTask;
import adris.altoclef.tasks.movement.GetToBlockTask;
import adris.altoclef.tasks.movement.GetToXZTask;
import adris.altoclef.tasks.movement.RunAwayFromPositionTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.time.TimerGame;
import kaptainwutax.tungsten.path.movements.Input;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.AreaEffectCloudEntity;
import net.minecraft.entity.boss.dragon.EnderDragonEntity;
import net.minecraft.entity.boss.dragon.EnderDragonPart;
import net.minecraft.entity.boss.dragon.phase.LandingApproachPhase;
import net.minecraft.entity.boss.dragon.phase.LandingPhase;
import net.minecraft.entity.boss.dragon.phase.Phase;
import net.minecraft.entity.boss.dragon.phase.PhaseType;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.Arrays;
import java.util.List;

public class KillEnderDragonWithBedsTask extends Task {
    TimerGame placeBedTimer = new TimerGame(0.3);
    TimerGame waiTimer = new TimerGame(0.15);
    TimerGame waitBeforePlaceTimer = new TimerGame(0.5);
    boolean waited = false;
    /**
     * The dragon shrugs off a second hit within ten ticks of the last one. Half a second here was too short with the
     * way to the server and back: four of ten beds took 0 to 8 health and it left with 52 (post48-a1, 2026-12-27).
     */
    private final TimerGame hurtAgainTimer = new TimerGame(0.8);
    /** What a head hit takes against the open-air sum: the pillar and the obsidian stand in the way. Same run. */
    private static final double HIT_SHARE = 0.75;
    private double lastHit = 0;
    private PhaseType<?> loggedPhase;
    private boolean bedWasDown = false, bedClicked = false;
    private BlockPos endPortalTop;
    private Task freePortalTopTask = null;
    private boolean dragonDead = false;
    /** The landing dragon hurts by touch. Below the first number wait it out, back at the second. */
    private static final float HURT = 12, HEALED = 18;
    private static final double AWAY = 30;
    private boolean recovering = false;
    /** When the body last stood still on purpose, waiting for the dragon or for health. */
    private static volatile long heldAt;

    /** True while standing still is the plan, so that no stuck rescue walks the body off. */
    public static boolean holding() {
        return System.currentTimeMillis() - heldAt < 1000;
    }

    public static BlockPos locateExitPortalTop(AltoClef mod) {
        if (!mod.getChunkTracker().isChunkLoaded(new BlockPos(0, 64, 0))) return null;
        int height = WorldHelper.getGroundHeight(0, 0, Blocks.BEDROCK);
        if (height != -1) return new BlockPos(0, height, 0);
        return null;
    }

    @Override
    protected void onStart() {
        // do not block our view
        // The pillar itself is left out: the rule is asked about the block clicked as well, and the support for
        // the obsidian is clicked against the pillar's side. drill-post41, 2026-12-24: forty seconds on the
        // right spot, "no face".
        AltoClef.getInstance().getBehaviour().avoidBlockPlacing((pos) -> pos.getZ() == 0 && Math.abs(pos.getX()) < 5
                && !(pos.getX() == 0 && endPortalTop != null && pos.getY() <= endPortalTop.getY()));
        // Nor on the spot the beds are clicked from: a pillar put a block there, and the rest of the fight went
        // into digging it out (drill-post45, 2026-12-24).
        AltoClef.getInstance().getBehaviour().avoidBlockPlacing(pos -> endPortalTop != null
                && (pos.equals(waitingStand()) || pos.equals(waitingStand().up())));
    }

    private static boolean landing(Phase phase) {
        return phase instanceof LandingPhase || phase instanceof LandingApproachPhase || phase.isSittingOrHovering();
    }

    public static boolean dragonLanding(AltoClef mod) {
        return mod.getEntityTracker().getTrackedEntities(EnderDragonEntity.class).stream()
                .anyMatch(dragon -> landing(dragon.getPhaseManager().getCurrent()));
    }

    private BlockPos waitingStand() {
        return clickStand(endPortalTop.up(), Direction.SOUTH);
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();

        /*
            If dragon is perching:
                If we're not in position (XZ):
                    Get in position (XZ)
                If there's no bed:
                    If we can't "reach" the top of the pillar:
                        Jump
                    Place a bed
                If the dragon's head hitbox is close enough to the bed:
                    Right click the bed
            Else:
                // Perform "Default Wander" mode and avoid dragon breath.
         */
        if (endPortalTop == null) {
            endPortalTop = locateExitPortalTop(mod);
        }

        if (endPortalTop == null) {
            setDebugState("Searching for end portal top.");
            return new GetToXZTask(0, -5);   // beside the pillar, 0,0 is inside it
        }

        // drill-post43, 2026-12-24: walked back under the landing dragon with four health left, slain by its touch.
        float health = mod.getPlayer().getHealth();
        recovering = !dragonDead && health < (recovering ? HEALED : HURT);
        if (recovering) {
            mod.getFoodChain().shouldStop(false);
            setDebugState("Hurt: healing away from the fountain");
            if (WorldHelper.inRangeXZ(mod.getPlayer().getPos(), new Vec3d(0, 0, 0), AWAY - 2)) {
                return new RunAwayFromPositionTask(AWAY, endPortalTop);
            }
            heldAt = System.currentTimeMillis();
            return null;
        }

        BlockPos obsidianTarget = endPortalTop.up().offset(Direction.NORTH);
        if (!mod.getWorld().getBlockState(obsidianTarget).getBlock().equals(Blocks.OBSIDIAN)) {
            // Ten blocks were less than the detours round the breath, so the goal changed at every crossing.
            if (WorldHelper.inRangeXZ(mod.getPlayer().getPos(), new Vec3d(0, 0, 0), 20)) {
                return placeAnchor(mod, obsidianTarget);
            } else {
                return new GetToXZTask(0, -5);   // beside the pillar, 0,0 is inside it
            }
        }
        BlockState stateAtPortal = mod.getWorld().getBlockState(endPortalTop.up());
        if (!stateAtPortal.isAir() && !stateAtPortal.getBlock().equals(Blocks.FIRE) &&
                !Arrays.stream(ItemHelper.itemsToBlocks(ItemHelper.BED)).toList().contains(stateAtPortal.getBlock())) {

            if (freePortalTopTask == null) {
                freePortalTopTask = new DestroyBlockTask(endPortalTop.up());
            }
            return freePortalTopTask;
        }


        if (dragonDead) {
            setDebugState("Waiting for overworld portal to spawn.");
            return new GetToBlockTask(endPortalTop.down(4).west());
        }

        if (!mod.getEntityTracker().entityFound(EnderDragonEntity.class) || dragonDead) {
            setDebugState("No dragon found.");

            if (!WorldHelper.inRangeXZ(mod.getPlayer(), endPortalTop, 1)) {
                setDebugState("Going to end portal top at" + endPortalTop.toString() + ".");
                return new GetToBlockTask(endPortalTop);
            }
        }
        List<EnderDragonEntity> dragons = mod.getEntityTracker().getTrackedEntities(EnderDragonEntity.class);
        for (EnderDragonEntity dragon : dragons) {
            Phase dragonPhase = dragon.getPhaseManager().getCurrent();

            if (dragonPhase.getType() == PhaseType.DYING) {
                Debug.logMessage("Dragon is dead.");
                if (mod.getPlayer().getPitch() != -90) {
                    mod.getPlayer().setPitch(-90);
                }
                dragonDead = true;
                return null;
            }

            boolean perching = landing(dragonPhase);
            if (dragonPhase.getType() != loggedPhase) {
                loggedPhase = dragonPhase.getType();
                Debug.logMessage(String.format(java.util.Locale.ROOT, "dragon: %s at %s, %.0f from me, my health %.0f",
                        loggedPhase, dragon.getBlockPos().toShortString(), dragon.distanceTo(mod.getPlayer()), health));
            }
            if (dragon.getY() < endPortalTop.getY() + 2) {
                // Dragon is already perched.
                perching = false;
            }

            if (perching) {
                return performOneCycle(mod, dragon);
            }
        }
        mod.getFoodChain().shouldStop(false);
        // This built a 42-block tower at (0, 75) and threw a pearl in when the dragon came down. The dragon
        // throws the body a hundred blocks on a pass (drill-post35, 2026-12-24), and off that tower a pass is
        // the end. It lands on this fountain by itself, so wait where the bed is clicked from.
        setDebugState("Waiting by the fountain for the dragon to land");
        waited = false;
        // Breath on the spot: thirty seconds of walking in and out of it cost the health the landing then took
        // (post47-a1, 2026-12-27). The clouds are gone in a few seconds, and the landing is seen from afar.
        Vec3d spot = WorldHelper.toVec3d(waitingStand());
        boolean breath = mod.getEntityTracker().getTrackedEntities(AreaEffectCloudEntity.class).stream()
                .anyMatch(cloud -> distanceIgnoreY(WorldHelper.toVec3d(cloud.getBlockPos()), spot) < cloud.getRadius() + 2);
        if (breath) {
            setDebugState("Breath by the fountain: waiting aside");
            if (WorldHelper.inRangeXZ(mod.getPlayer().getPos(), spot, 12)) {
                return new RunAwayFromPositionTask(14, waitingStand());
            }
            heldAt = System.currentTimeMillis();
            return null;
        }
        return standOn(mod, waitingStand());
    }

    /**
     * Goes to the spot and then stands still. Handing out {@link GetToBlockTask} after the arrival made it wander
     * off every ten seconds, and the stuck rescue shook the body off the spot with the bed down and the dragon
     * two blocks short of it (drill-post45, 2026-12-24: twelve minutes, no bed set off).
     */
    private Task standOn(AltoClef mod, BlockPos stand) {
        if (distanceIgnoreY(WorldHelper.toVec3d(stand), mod.getPlayer().getPos()) <= 0.7
                && Math.abs(mod.getPlayer().getY() - stand.getY()) < 0.3) {
            heldAt = System.currentTimeMillis();
            return null;
        }
        for (BlockPos cell : new BlockPos[]{stand.up(), stand}) {
            if (!mod.getWorld().getBlockState(cell).getCollisionShape(mod.getWorld(), cell).isEmpty()) {
                return new DestroyBlockTask(cell);
            }
        }
        return new GetToBlockTask(stand);
    }

    /**
     * The obsidian the beds are clicked against hangs beside the top of the bedrock pillar, one above it, with
     * nothing around to place it on. drill-post35, 2026-12-24: ninety seconds of tries from the floor, not one
     * block. So: up beside the pillar until the feet are level with its top block, a block against its side,
     * the obsidian on that. From up there both faces are in view.
     */
    private Task placeAnchor(AltoClef mod, BlockPos obsidianTarget) {
        BlockPos support = obsidianTarget.down(), stand = support.offset(Direction.NORTH);
        boolean supported = !mod.getWorld().getBlockState(support).getCollisionShape(mod.getWorld(), support).isEmpty();
        setDebugState(supported ? "Placing the obsidian" : "Placing the support for the obsidian");
        return supported ? new PlaceFromSpotTask(stand, obsidianTarget, Blocks.OBSIDIAN)
                : new PlaceFromSpotTask(stand, support, Blocks.COBBLESTONE, Blocks.END_STONE, Blocks.NETHERRACK,
                Blocks.DIRT, Blocks.COBBLED_DEEPSLATE);
    }

    /** Where the body stands to place and click the beds: outside the fountain, off the bed's corner. */
    private static BlockPos clickStand(BlockPos bedCell, Direction awayFromAnchor) {
        Direction side = awayFromAnchor.getAxis() == Direction.Axis.X ? Direction.SOUTH : Direction.WEST;
        return bedCell.down(3).offset(side, 3).offset(awayFromAnchor);
    }

    private Task performOneCycle(AltoClef mod, EnderDragonEntity dragon) {
        mod.getFoodChain().shouldStop(true);
        if (mod.getInputControls().isHeldDown(Input.SNEAK)) {
            mod.getInputControls().release(Input.SNEAK);
        }
        // do not let shield fuck up our moment :3
        mod.getSlotHandler().forceEquipItemToOffhand(Items.AIR);

        BlockPos endPortalTop = KillEnderDragonWithBedsTask.locateExitPortalTop(mod).up();
        BlockPos obsidian = null;
        Direction dir = null;

        for (Direction direction : new Direction[]{Direction.EAST, Direction.WEST, Direction.NORTH, Direction.SOUTH}) {
            if (mod.getWorld().getBlockState(endPortalTop.offset(direction)).getBlock().equals(Blocks.OBSIDIAN)) {
                obsidian = endPortalTop.offset(direction);
                dir = direction.getOpposite();
                break;
            }
        }

        if (dir == null) {
            mod.log("no obisidan? :(");
            return null;
        }

        BlockPos targetBlock = clickStand(endPortalTop, dir);

        Task walk = standOn(mod, targetBlock);
        if (walk != null) {
            setDebugState("The dragon is landing: getting to the bed");
            return walk;
        } else if (!waited) {
            waited = true;
            waitBeforePlaceTimer.reset();
        }
        if (!waitBeforePlaceTimer.elapsed()) {
            return null;
        }

        LookHelper.lookAt(mod, obsidian, dir);

        BlockPos bedHead = WorldHelper.getBedHead(endPortalTop);
        mod.getSlotHandler().forceEquipItem(ItemHelper.BED);

        if (bedHead == null) {
            if (bedWasDown && !bedClicked) {
                Debug.logMessage(String.format(java.util.Locale.ROOT, "bed lost without a click, last hit %.0f", lastHit));
            }
            bedWasDown = false;
            bedClicked = false;
            lastHit = 0;
            Box cell = new Box(endPortalTop).union(new Box(endPortalTop.offset(Direction.EAST)));
            if (placeBedTimer.elapsed() && !frontTouches(dragon, cell) && Math.abs(dragon.getY() - endPortalTop.getY()) < 10) {
                mod.getInputControls().tryPress(Input.CLICK_RIGHT);
                waiTimer.reset();
            }
            return null;
        }
        bedWasDown = true;
        if (!waiTimer.elapsed()) {
            return null;
        }

        // The thresholds here were tuned by eye. One landing took 124 health with about five explosions out of
        // eleven beds (drill-post46, 2026-12-26), so the hit is worked out the way the explosion does it.
        double hit = explosionDamage(dragon.head, bedHead);
        boolean touching = frontTouches(dragon, new Box(bedHead).union(new Box(endPortalTop)));
        int beds = mod.getItemStorage().getItemCount(ItemHelper.BED) + 1;
        // The crystals give back two health a second and it stays for about twenty seconds: with beds to spare a
        // fair hit now is worth more than a good one later.
        double wanted = Math.clamp(1.2 * dragon.getHealth() / beds, 16, 26);
        boolean leaving = hit < lastHit && lastHit >= 0.8 * wanted;
        lastHit = hit;
        if (touching || hurtAgainTimer.elapsed() && (hit >= wanted || leaving || hit >= dragon.getHealth())) {
            Debug.logMessage(String.format(java.util.Locale.ROOT,
                    "bed set off: head hit %.0f of %.0f wanted, dragon %.0f, %d beds, %s", hit, wanted,
                    dragon.getHealth(), beds, touching ? "touching" : leaving ? "leaving" : "in range"));
            mod.getInputControls().tryPress(Input.CLICK_RIGHT);
            bedClicked = true;
            lastHit = 0;
            hurtAgainTimer.reset();
            placeBedTimer.reset();
        }
        return null;
    }

    /** Whatever the dragon's head, neck or body touches is gone without an explosion. */
    private static boolean frontTouches(EnderDragonEntity dragon, Box bed) {
        for (int i = 0; i < 3; i++) {
            if (dragon.getBodyParts()[i].getBoundingBox().intersects(bed.expand(0.5))) return true;
        }
        return false;
    }

    /** Damage of a bed (power 5) to the dragon's head: full there, a quarter on any other part. */
    private static double explosionDamage(EnderDragonPart part, BlockPos bedHead) {
        Box box = part.getBoundingBox();
        Vec3d feet = new Vec3d(box.getCenter().x, box.minY, box.getCenter().z);
        double impact = 1 - feet.distanceTo(WorldHelper.toVec3d(bedHead)) / 10;
        return impact <= 0 ? 0 : HIT_SHARE * ((impact * impact + impact) / 2 * 70 + 1);
    }

    public double distanceIgnoreY(Vec3d vec, Vec3d vec1) {
        double d = vec.x - vec1.x;
        double f = vec.z - vec1.z;
        return Math.sqrt(d * d + f * f);
    }

    @Override
    protected void onStop(Task interruptTask) {
        AltoClef.getInstance().getFoodChain().shouldStop(false);
    }

    @Override
    public boolean isFinished() {
        return super.isFinished();
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof KillEnderDragonWithBedsTask;
    }

    @Override
    protected String toDebugString() {
        return "Bedding the Ender Dragon";
    }
}