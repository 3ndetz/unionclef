package adris.altoclef.control;

import adris.altoclef.AltoClef;
import adris.altoclef.eventbus.EventBus;
import adris.altoclef.eventbus.events.BlockBreakingCancelEvent;
import adris.altoclef.eventbus.events.BlockBreakingEvent;
import adris.altoclef.util.helpers.LookHelper;
import kaptainwutax.tungsten.path.movements.Input;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;

public class PlayerExtraController {

    private final AltoClef mod;
    /** Wall-clock of the last block-breaking progress event; 0 until one arrives. */
    public static volatile long lastBreakProgressMs = 0L;

    private BlockPos blockBreakPos;
    private double blockBreakProgress;
    public static boolean IsPvpRotating;
    private static boolean _succesfulHit = false;

    public PlayerExtraController(AltoClef mod) {
        this.mod = mod;

        EventBus.subscribe(BlockBreakingEvent.class, evt -> onBlockBreak(evt.blockPos, evt.progress));
        EventBus.subscribe(BlockBreakingCancelEvent.class, evt -> onBlockStopBreaking());
    }

    private void onBlockBreak(BlockPos pos, double progress) {
        // WHEN DID A BREAK LAST MAKE PROGRESS? UnstuckChain needs to tell a bot DIGGING
        // from a bot STRANDED, and both stand still pressing nothing. Arming the rescue on
        // the key-press test alone fired it 127 times in one course and turned mine_diamond
        // red, because a bot digging downward looks exactly like a wedged one.
        lastBreakProgressMs = System.currentTimeMillis();
        blockBreakPos = pos;
        blockBreakProgress = progress;
        kaptainwutax.tungsten.render.RouteOverlay.noteMining(pos, progress);
    }

    private void onBlockStopBreaking() {
        blockBreakPos = null;
        blockBreakProgress = 0;
        kaptainwutax.tungsten.render.RouteOverlay.noteMining(null, 0);
    }

    public BlockPos getBreakingBlockPos() {
        return blockBreakPos;
    }

    public boolean isBreakingBlock() {
        return blockBreakPos != null;
    }

    public double getBreakingBlockProgress() {
        return blockBreakProgress;
    }

    public boolean inRange(Entity entity) {
        return LookHelper.canHitEntity(mod, entity); // checks both LOS and reach range (matching autoclef)
    }

    /**
     * Attack entity via simulated left-click (anti-cheat safe).
     * Only attacks if the game's crosshair is actually targeting an attackable entity.
     * This naturally prevents through-wall attacks without explicit LOS checks.
     */
    public boolean attack(Entity entity, boolean doRotates) {
        _succesfulHit = false;
        LookHelper.smoothLook(mod, entity);
        Entity target = MinecraftClient.getInstance().targetedEntity;
        return pressAttack(entity, target != null && target.isAttackable());
    }

    /** Keep an already chosen aim point and wait for that exact entity under the crosshair. */
    public boolean attackIfTargeted(Entity entity) {
        _succesfulHit = false;
        var hit = MinecraftClient.getInstance().crosshairTarget;
        return pressAttack(entity, hit instanceof net.minecraft.util.hit.EntityHitResult target
                && target.getEntity() == entity && entity.isAttackable());
    }

    private boolean pressAttack(Entity entity, boolean attackable) {
        if (attackable) {
            // Don't release RMB while eating — slot/key changes during eating
            // generate suspicious packets that trigger server anti-cheat.
            if (!mod.getFoodChain().isTryingToEat()) {
                mod.getInputControls().release(Input.CLICK_RIGHT);
            }
            mod.getInputControls().tryPress(Input.CLICK_LEFT);
            mod.getDamageTracker().onClientMeleeAttack(entity);
            kaptainwutax.tungsten.combat.VoidGuard.meleeAtMs = System.currentTimeMillis();
            _succesfulHit = true;
        }
        return _succesfulHit;
    }

    public boolean attack(Entity entity) {
        return this.attack(entity, false);
    }
}
