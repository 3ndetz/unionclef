package adris.altoclef.tasks.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.KillAuraHelper;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import kaptainwutax.tungsten.path.movements.Input;
import adris.altoclef.util.slots.PlayerSlot;
import adris.altoclef.util.time.TimerGame;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.AxeItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import adris.altoclef.tasks.movement.GetToEntityTask;

import net.minecraft.entity.LivingEntity;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Attacks an entity, but the target entity must be specified.
 * For PlayerEntity targets: uses smooth look (WindMouse) only — no instant rotation (anti-cheat).
 * For mob targets: keeps original instant-aim behavior so speedrun is not broken.
 */
public abstract class AbstractKillEntityTask extends AbstractDoToEntityTask {
    private static final double OTHER_FORCE_FIELD_RANGE = 2;

    // Not the "striking" distance, but the "ok we're close enough, lower our guard for other mobs and focus on this one" range.
    private static final double CONSIDER_COMBAT_RANGE = 10;

    // Player PvP strategy fields (player-only)
    private static final TimerGame _attackStrategyTimer = new TimerGame(15);

    /** Tungsten's duelling engine -- aim, spacing, strafe, crit timing, disengage. One per task. */
    private final kaptainwutax.tungsten.combat.CombatController _combat =
            new kaptainwutax.tungsten.combat.CombatController();
    private boolean controllerDrove;

    @Override
    protected void onStop(Task interruptTask) {
        // KillAuraHelper releases only its own approach. A close-range
        // handoff must also retire the controller's strafe, jump and aim.
        if (controllerDrove) {
            _combat.releaseKeys();
            controllerDrove = false;
        }
        super.onStop(interruptTask);
    }

    /** When we entered striking range with the target's health unchanged; 0 = not in reach. */
    private long _inReachSinceMs = 0L;
    /** How long in reach without the target losing health before we blame the angle. Set to match
     *  the old HITS_BEFORE_REPOSITION at roughly a swing a second, so giving up keeps its former
     *  patience rather than acquiring a new one by accident. */
    private static final long NO_DAMAGE_MS = 4000L;
    /** Ticks the fight ran on tungsten. Counted so "are mobs on tungsten" is a number. */
    public static volatile int kaTungstenTicks;
    /** Ticks this task ran at all, and ticks it was within reach. A probe put a zombie in front of
     *  the bot, told it to kill, watched it die in four seconds -- and read kaTungstenTicks=0. So
     *  the kill came from somewhere else. These two separate the candidates: no ticks at all means
     *  the task never ran (something else did the killing), ticks without reach means it never got
     *  close enough, and reach without tungsten ticks means equipWeapon held the branch. */
    public static volatile int kaTaskTicks, kaCanHitTicks, kaEquipTicks;
    private static boolean _aggressiveAttackStrategy = true;

    // No-damage detection: reposition when attacks aren't connecting
    private static final int HITS_BEFORE_REPOSITION = 15;
    private static final int REPOSITION_CYCLES_FOR_IMMUNITY = 5; // 5 × 15 = 75 total hits
    private static final long IMMUNITY_DURATION_MS = 5 * 60 * 1000; // 5 minutes
    private static int _swingCount = 0;
    private static float _targetHealthAtFirstSwing = -1;
    private static int _repositionEntityId = -1; // which entity we're repositioning against
    private static boolean _repositioning = false;
    private static final TimerGame _repositionCooldown = new TimerGame(8); // don't reposition too often
    private static long _lastSwingCountedMs = 0; // min interval between counted swings
    private static final long MIN_SWING_INTERVAL_MS = 500; // 0.5 sec — don't count spam clicks
    // Per-entity reposition cycle counter (entityId → how many times we repositioned without dealing damage)
    private static final Map<Integer, Integer> _repositionCycles = new HashMap<>();

    // ── Combat immunity: 5 reposition cycles without damage → 5 min ignore ──
    private static final Map<Integer, ImmunityRecord> immuneEntities = new HashMap<>();

    private static class ImmunityRecord {
        final long expiresAt;
        float lastKnownHealth;
        ImmunityRecord(float health) {
            this.expiresAt = System.currentTimeMillis() + IMMUNITY_DURATION_MS;
            this.lastKnownHealth = health;
        }
        boolean isExpired() { return System.currentTimeMillis() > expiresAt; }
    }

    /** Returns true if entity has combat immunity (5 reposition cycles without damage → 5 min ignore). */
    public static boolean hasImmunity(Entity entity) {
        if (entity == null) return false;
        ImmunityRecord rec = immuneEntities.get(entity.getId());
        if (rec == null) return false;
        if (rec.isExpired()) {
            immuneEntities.remove(entity.getId());
            return false;
        }
        return true;
    }

    /** Grant 5-minute combat immunity after confirmed invulnerability. */
    private static void grantImmunity(Entity entity, float health) {
        immuneEntities.put(entity.getId(), new ImmunityRecord(health));
        Debug.logMessage("[Combat] " + entity.getType().getName().getString()
                + " granted 5 min immunity (" + REPOSITION_CYCLES_FOR_IMMUNITY + " reposition cycles, no damage)");
    }

    /** Clear immunity for a specific entity (e.g. it attacked us or its HP dropped). */
    public static void clearImmunity(Entity entity) {
        if (entity == null) return;
        if (immuneEntities.remove(entity.getId()) != null) {
            Debug.logMessage("[Combat] " + entity.getType().getName().getString() + " immunity cleared");
        }
    }

    /**
     * Call once per tick from MobDefenseChain.
     * Clears immunity if: expired, HP dropped, entity got hurt by someone.
     */
    public static void tickImmunityWakeups(List<Entity> nearbyEntities) {
        if (immuneEntities.isEmpty()) return;
        Iterator<Map.Entry<Integer, ImmunityRecord>> it = immuneEntities.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, ImmunityRecord> entry = it.next();
            ImmunityRecord rec = entry.getValue();
            if (rec.isExpired()) {
                it.remove();
                continue;
            }
            // Check if the immune entity is still nearby and its HP dropped
            for (Entity e : nearbyEntities) {
                if (e.getId() == entry.getKey() && e instanceof LivingEntity living) {
                    if (living.getHealth() < rec.lastKnownHealth || living.hurtTime > 0) {
                        Debug.logMessage("[Combat] " + e.getType().getName().getString()
                                + " immunity cleared (took damage)");
                        it.remove();
                    }
                    break;
                }
            }
        }
    }

    protected AbstractKillEntityTask() {
        this(CONSIDER_COMBAT_RANGE, OTHER_FORCE_FIELD_RANGE);
    }

    protected AbstractKillEntityTask(double combatGuardLowerRange, double combatGuardLowerFieldRadius) {
        super(combatGuardLowerRange, combatGuardLowerFieldRadius);
    }

    protected AbstractKillEntityTask(double maintainDistance, double combatGuardLowerRange, double combatGuardLowerFieldRadius) {
        super(maintainDistance, combatGuardLowerRange, combatGuardLowerFieldRadius);
    }

    // --- Weapon helpers ---

    /**
     * Attack damage of an item. One reading, both versions -- see {@link ItemHelper#meleeDamageOf}.
     *
     * <p>The version split that used to live here returned 0 on 1.21.11 for EVERY item, because
     * its 1.21.11 half was an empty stub. Everything downstream that compared weapons therefore
     * compared zeroes.
     */
    public static float getAttackDamage(Item item) {
        return ItemHelper.meleeDamageOf(item);
    }

    /**
     * The best melee weapon in the pack, or what is already held if nothing beats it.
     *
     * <p>ON 1.21.11 THIS USED TO RETURN WHATEVER WAS IN THE HAND, ALWAYS. The inventory scan was
     * written against {@code instanceof SwordItem} and lived entirely inside the {@code
     * MC < 12111} branch; the 1.21.11 half was a TODO comment, so the loop simply did not exist
     * and the method degenerated to "read the equip slot". A bot with a diamond sword in its pack
     * and dirt in its hand went to fight with the dirt.
     *
     * <p>Now ranked by {@link ItemHelper#meleeDps} with no version split and no class test. Damage
     * per second rather than raw damage is what makes this correct without a sword class: it
     * prefers a sword to an axe the way the numbers do, not by naming the type.
     */
    public static Item bestWeapon(AltoClef mod) {
        if (kaptainwutax.tungsten.combat.WeaponSelector.sweepWouldAnger(mod.getPlayer())) {
            Item noSweep = highestDps(mod, false);
            if (noSweep instanceof AxeItem) return noSweep;
        }
        return highestDps(mod, true);
    }

    private static Item highestDps(AltoClef mod, boolean allowSweep) {
        ItemStack held = mod.getPlayer().getMainHandStack();
        Item bestItem = allowSweep || !held.isIn(net.minecraft.registry.tag.ItemTags.SWORDS)
                ? held.getItem() : null;
        float bestDps = bestItem == null ? -1 : ItemHelper.meleeDps(bestItem);
        for (ItemStack invStack : mod.getItemStorage().getItemStacksPlayerInventory(true)) {
            if (invStack.isEmpty() || (!allowSweep && invStack.isIn(net.minecraft.registry.tag.ItemTags.SWORDS))) {
                continue;
            }
            Item item = invStack.getItem();
            float dps = ItemHelper.meleeDps(item);
            if (dps > bestDps) {
                bestItem = item;
                bestDps = dps;
            }
        }

        return bestItem;
    }

    /**
     * Find the best weapon, optionally preferring an axe (to break shields).
     */
    public static Item bestWeapon(AltoClef mod, boolean preferAxe) {
        if (!preferAxe) return bestWeapon(mod);

        List<ItemStack> invStacks = mod.getItemStorage().getItemStacksPlayerInventory(true);
        Item bestItem = null;
        float bestDamage = Float.NEGATIVE_INFINITY;
        boolean hasAxe = false;

        for (ItemStack invStack : invStacks) {
            Item item = invStack.getItem();
            // Anything that hits harder than a fist counts as a candidate. The old test named the
            // two classes it would accept, which on 1.21.11 narrowed to axes only -- so preferAxe
            // could not fall back to a sword when no axe was carried, and the shield-breaking
            // caller silently got nothing. Asking for damage instead of for a type keeps the axe
            // preference below intact while letting swords back in.
            if (ItemHelper.meleeDamageOf(item) <= 0) continue;

            if (item instanceof AxeItem) {
                if (!hasAxe) {
                    bestItem = item;
                    bestDamage = getAttackDamage(item);
                    hasAxe = true;
                }
                // prefer any axe when preferAxe=true; take highest-damage axe
                float dmg = getAttackDamage(item);
                if (dmg > bestDamage) { bestItem = item; bestDamage = dmg; }
            } else if (!hasAxe) {
                float dmg = getAttackDamage(item);
                if (dmg > bestDamage) { bestItem = item; bestDamage = dmg; }
            }
        }

        return bestItem != null ? bestItem : bestWeapon(mod);
    }

    public static boolean equipWeapon(AltoClef mod) {
        return equipIfDifferent(mod, bestWeapon(mod));
    }

    public static boolean equipWeapon(AltoClef mod, boolean preferAxe) {
        return equipIfDifferent(mod, bestWeapon(mod, preferAxe));
    }

    /** Keep the ordinary DPS ranking, excluding items that can hit a bystander. */
    static boolean equipSingleTarget(AltoClef mod) {
        Item safe = highestDps(mod, false);
        if (safe != null) return equipIfDifferent(mod, safe);
        // Only swords. Stow the held one if there is an empty slot.
        var slot = mod.getItemStorage().getSlotThatCanFitInPlayerInventory(mod.getPlayer().getMainHandStack(), false);
        if (slot.isEmpty() || !StorageHelper.getItemStackInSlot(slot.get()).isEmpty()) return false;
        mod.getSlotHandler().forceEquipSlot(slot.get());
        return true;
    }

    private static boolean equipIfDifferent(AltoClef mod, Item bestWeapon) {
        Item equippedWeapon = StorageHelper.getItemStackInSlot(PlayerSlot.getEquipSlot()).getItem();
        if (bestWeapon != null && bestWeapon != equippedWeapon) {
            mod.getSlotHandler().forceEquipItem(bestWeapon);
            return true;
        }
        return false;
    }

    // --- Entity interaction ---

    @Override
    protected Task onEntityInteract(AltoClef mod, Entity entity) {
        if (entity instanceof PlayerEntity playerEntity) {
            // Player PvP: smooth look only, no instant rotation
            return onPlayerInteract(mod, playerEntity);
        }
        // Non-player mobs: instant aim (fine for speedrun), the swing on cooldown -- and LEGS.
        //
        // ⛔ THIS BRANCH HAD NO LEGS AT ALL (G61, second reading, 2026-09-12). Everything that
        // moves the body -- the sprint inside canHit, the rush below five blocks, the approach for
        // a target above or at an edge -- lived in onPlayerInteract, and this branch was one
        // instant aim and one click. The gate that calls it says "in range" from 4.5 blocks with a
        // line of sight; the click lands only when the crosshair is on the hitbox inside the
        // sword's 3.0. So a pig four blocks away was aimed at and clicked at, fifteen counted
        // clicks on nothing blacklisted it as "no damage", the blacklist ran out, and it was aimed
        // at again: the recording's motionless bot, and "Blacklist ... Try 1 / 3" exactly eight
        // seconds after the task started (pig_stare_test.py, round 18: dte=621/621, kaTung=0/0/0/0,
        // the body at 900.5 for the whole window). The first G61 change put the closing into the
        // PLAYER branch, which a pig never reaches.
        //
        // A real player runs at the animal and hits it when the sword reaches. So: while the
        // eye-to-hitbox distance (the metric the attack actually lands by) is beyond the press
        // distance, face it and sprint at it. A target above or at a drop, or a straight line that
        // stops shrinking the gap (a fence, a trunk), goes to the entity approach instead, as the
        // player branch does. The swing runs only in reach, so a counted swing that dealt nothing
        // now means what the blacklist takes it to mean.
        kaTaskTicks++;
        kaMobTicks++;
        boolean equipping = equipWeapon(mod);
        if (equipping) {
            kaEquipTicks++;
        }
        double eyeReach = kaptainwutax.tungsten.combat.TriggerBot.eyeToHitbox(mod.getPlayer(), entity);
        long nowMs = System.currentTimeMillis();
        // ONE OWNER OF THE LEGS. Against a hostile mob MobDefenseChain has committed to, its
        // controller is already driving inside 4.5 (mdTung) and this task is the one it set; two
        // writers on the movement keys was measured there as a bot that never arrives.
        //
        // ⛔ AND A HOSTILE MOB IS NOT AN ANIMAL: IT HITS BACK, SO THE APPROACH IS NOT MINE.
        // Measured on mob_trio the first time this branch closed on everything: damage taken 18.0
        // and 15.0 against a median of 4.5 for the shipped build -- a sprint into a knot of three
        // zombies is a sprint into three arms, and the whole reason MOB_STRIKE_DISTANCE is 2.9 is
        // to stay outside one. That fight already has an owner (MobDefenseChain's committed branch
        // plus the combat controller's close quarters, which do drive inside 4.5), and the
        // complaint this whole change answers was about a PIG. So the closing is for targets that
        // do not strike back; a hostile one keeps exactly the behaviour it had.
        boolean hostile = entity instanceof net.minecraft.entity.mob.HostileEntity;
        boolean controllerDrives = hostile || mod.getMobDefenseChain().tungstenDrives(entity);
        if (controllerDrives) {
            kaMobYielded++;
        }
        if (kaptainwutax.tungsten.TungstenConfig.get().combatClosesInsideCanHit
                && !controllerDrives && eyeReach > MOB_PRESS_UNTIL) {
            if (mobCloseEntityId != entity.getId()) {
                mobCloseEntityId = entity.getId();
                mobCloseBestReach = eyeReach;
                mobCloseSinceMs = nowMs;
                mobClosePathUntilMs = 0L;
            } else if (eyeReach < mobCloseBestReach - MOB_CLOSE_GAIN) {
                mobCloseBestReach = eyeReach;
                mobCloseSinceMs = nowMs;
            }
            boolean elevated = entity.getY() - mod.getPlayer().getY() > 1.0;
            boolean straightLineStalled = nowMs - mobCloseSinceMs > MOB_CLOSE_STALL_MS;
            if (straightLineStalled) {
                mobClosePathUntilMs = nowMs + MOB_CLOSE_PATH_MS;
                mobCloseSinceMs = nowMs;
                mobCloseBestReach = eyeReach;
            }
            if (elevated || isNearDangerousDrop(mod, entity) || nowMs < mobClosePathUntilMs) {
                KillAuraHelper.stopCombatMovement(mod);
                kaMobHandoff++;
                setDebugState(elevated ? "Mob above -- pathfinding underneath"
                        : nowMs < mobClosePathUntilMs ? "Straight line stalled -- pathfinding to the mob"
                        : "Mob at an edge -- pathfinding to it");
                return new GetToEntityTask(entity, 1.0);
            }
            LookHelper.lookAt(mod, entity.getEyePos());
            // Jump only when the body has met something -- a step up onto the next block, the way
            // a player takes a slope at a run. A free jump every tick would be the crit hop, which
            // is the controller's business, not the approach's.
            KillAuraHelper.GoJump(mod, false, mod.getPlayer().horizontalCollision);
            kaMobClosing++;
            setDebugState("Running at the mob (" + String.format("%.1f", eyeReach) + ")");
            return null;
        }
        mobCloseEntityId = -1;
        if (!controllerDrives && KillAuraHelper.isCombatMovementActive()) {
            KillAuraHelper.stopCombatMovement(mod);   // in reach: the swing owns the body now
        }
        if (!equipping) {
            float hitProg = mod.getPlayer().getAttackCooldownProgress(0);
            if (hitProg >= 1 && (mod.getPlayer().isOnGround()
                    || mod.getPlayer().getVelocity().getY() < 0
                    || mod.getPlayer().isTouchingWater())) {
                LookHelper.lookAt(mod, entity.getEyePos());
                if (mod.getControllerExtras().attack(entity)) {
                    kaMobSwings++;
                }

                // No-damage tracking for mobs too
                if (entity instanceof LivingEntity living) {
                    if (_repositionEntityId != entity.getId()) {
                        _repositionEntityId = entity.getId();
                        _swingCount = 0;
                        _targetHealthAtFirstSwing = living.getHealth();
                    }
                    // Only count hits toward immunity at ≥0.5s intervals (don't let CPS spam inflate the counter)
                    long now = System.currentTimeMillis();
                    if (now - _lastSwingCountedMs < MIN_SWING_INTERVAL_MS) {
                        // Too fast — still attack, just don't count for immunity detection
                    } else {
                        _lastSwingCountedMs = now;
                        _swingCount++;
                    }
                    if (living.getHealth() < _targetHealthAtFirstSwing) {
                        _swingCount = 0;
                        _targetHealthAtFirstSwing = living.getHealth();
                        _repositionCycles.remove(entity.getId()); // damage dealt, reset cycles
                    } else if (_swingCount >= HITS_BEFORE_REPOSITION && _repositionCooldown.elapsed()) {
                        _swingCount = 0;
                        _repositionCooldown.reset();
                        int cycles = _repositionCycles.merge(entity.getId(), 1, Integer::sum);
                        if (cycles >= REPOSITION_CYCLES_FOR_IMMUNITY) {
                            // 5 reposition cycles without damage → 5 min immunity
                            _repositionCycles.remove(entity.getId());
                            grantImmunity(entity, living.getHealth());
                        }
                        mod.getEntityTracker().requestEntityUnreachable(entity);
                    }
                }
            }
        }
        return null;
    }

    /**
     * Player-specific PvP interaction.
     * Uses smoothLook (WindMouse) — no instant rotation, no ban risk.
     * Matches autoclef behavior: canHit check, GoJump, shield→axe, hurtTime guard.
     */
    private Task onPlayerInteract(AltoClef mod, PlayerEntity player) {
        // Alternate between aggressive and passive strategy periodically
        if (_attackStrategyTimer.elapsed()) {
            _aggressiveAttackStrategy = !_aggressiveAttackStrategy;
            _attackStrategyTimer.reset();
        }

        kaTaskTicks++;
        boolean canHit = LookHelper.canHitEntity(mod, player);
        if (canHit) {
            kaCanHitTicks++;
        }
        boolean directViewing = LookHelper.cleanLineOfSight(player.getBoundingBox().getCenter(), 50.0);
        double dist = player.distanceTo(mod.getPlayer());
        double yDelta = player.getY() - mod.getPlayer().getY();

        // ── No-damage reposition: if we've swung N times and target HP hasn't changed,
        // wander for a bit to change angle, then re-engage ──
        // Sync baseline HP whenever it drops (DamageTracker-equivalent: real-time health check)
        if (_repositionEntityId == player.getId() && player.getHealth() < _targetHealthAtFirstSwing) {
            _swingCount = 0;
            _inReachSinceMs = 0L;   // it IS taking damage; the angle is fine
            _targetHealthAtFirstSwing = player.getHealth();
            _repositioning = false;
        }

        if (_repositioning && _repositionEntityId == player.getId()) {
            // Cancel when far enough away (repositioned successfully) or timed out
            if (dist > 7.0 || _repositionCooldown.elapsed()) {
                _repositioning = false;
                _swingCount = 0;
            } else {
                // Strafe sideways to change angle — no subtask, no loop
                KillAuraHelper.stopCombatMovement(mod);
                mod.getInputControls().hold(Input.MOVE_LEFT);
                mod.getInputControls().hold(Input.SPRINT);
                setDebugState("Repositioning — " + _swingCount + " hits, no damage");
                return null;
            }
        }

        // Track target entity changes — reset counters on new target
        if (_repositionEntityId != player.getId()) {
            _repositionEntityId = player.getId();
            _swingCount = 0;
            _targetHealthAtFirstSwing = player.getHealth();
            _repositioning = false;
        }

        // AIM BELONGS TO WHOEVER IS FIGHTING.
        // In reach, tungsten's controller aims (WindMouse, at a PREDICTED position); steering the
        // camera from here as well would mean two writers per tick and a crosshair that lands
        // between them. Out of reach there is no controller running, so this is the only aim.
        if (!canHit) {
            LookHelper.smoothLook(mod, player);
        }

        // Detect whether target is blocking with a shield → prefer axe to break it
        boolean preferAxe = false;
        if (player.isUsingItem()) {
            //#if MC >= 12111
            //$$ for (ItemStack stack : java.util.List.of(player.getMainHandStack(), player.getOffHandStack())) {
            //#else
            for (ItemStack stack : player.getHandItems()) {
            //#endif
                if (stack.isOf(Items.SHIELD)) {
                    preferAxe = true;
                    break;
                }
            }
        }

        // Edge-aware combat: don't sprint-jump into the void
        boolean nearEdge = isNearDangerousDrop(mod, player);
        boolean targetElevatedForBand = yDelta > 1.0;

        // PRIORITY 1: If we can hit, attack immediately — edge caution is for MOVEMENT only
        if (canHit) {
            // THE FIGHT ITSELF RUNS ON TUNGSTEN.
            // What stood here was a hand-rolled duel: swing on cooldown, sprint-jump when far
            // enough, shuffle when near an edge. Tungsten's CombatController already does that job
            // and more -- aim at a predicted position, hold a striking distance, circle-strafe,
            // time crit jumps, and break contact below half a bar -- and it is what the PvP side
            // has fought with since the duel work took it from 7/12 to 9/12. Mobs stayed on the
            // old code for no better reason than that nothing had rewired them.
            //
            // Approach is untouched: below this branch, altoclef's pathing still walks us in.
            // This is only the part where the target is already within reach.
            //
            // ⛔ AND THAT IS EXACTLY WHY mob_trio CANNOT PASS. MEASURED 2026-08-11.
            // MOB_STRIKE_DISTANCE is 2.9, chosen expressly to sit OUTSIDE a zombie's ~2.0 arm --
            // CombatController's own comment calls it "a band that hits without being hit". A
            // policy whose entire purpose is to keep the bot out of the arm can only run here,
            // once the bot is ALREADY within reach, i.e. already inside the arm. It cannot prevent
            // the first hits, and mob_trio's gate is ZERO damage.
            //
            // ⛔ HOW MUCH THE CONTROLLER PARTICIPATES IS WILDLY VARIABLE, AND I FIRST WROTE THAT
            // DOWN AS "BARELY". Across five runs on this course ctl read 0, 0, 4, 10 and 118 --
            // the last one over a fight of the same length as the zeros. So the honest statement
            // is that its participation is INCONSISTENT, not small, and any claim resting on a
            // two-run sample of ctl (including the one that used to be on this line) is worth
            // nothing. hurt=0/0/0 throughout, while TriggerBot evaluates 161-181 times.
            //
            // What does NOT vary is the ordering: whatever share the controller gets, it gets it
            // only after canHit, i.e. only after the approach has already delivered the bot inside
            // the arm.
            //
            // This is also why eight combat hypotheses died on that course judged on min_hp: they
            // were tuning constants that only take effect after the damage they exist to prevent.
            //
            // The fix is not widening this `if`. It is deciding who owns movement OUTSIDE reach,
            // because altoclef's pathing owns it today and adding a second writer is the exact bug
            // shape found twice elsewhere tonight (two writers on the aim; two on the movement
            // keys). Hand-off first, then the controller can hold its distance on the way in.
            //
            // ⛔ AND THE OBVIOUS HAND-OFF WAS TRIED AND IS WORSE. The `dist < 5.0` branch below
            // used to rush -- GoJump straight at the target -- so swapping THAT for _combat.tick()
            // looked clean: two alternative movers in different arms of one if/else, no second
            // writer, and the spacing engine finally owning the last five blocks.
            // Measured on mob_trio, two runs: damage 17.0 and 18.0 against 6-15 before, with
            // ctl=8 and ctl=4. Reverted.
            //
            // WHY, and this is the bit worth keeping: controlTicks only increments inside
            // closeQuarters, which the controller enters at COMBAT_RANGE = 3.4. Between 5 and 3.4
            // it drives NOTHING -- it assumes an external navigator is closing the gap. So the
            // swap replaced a rush that closed the distance with a dawdle that did not, and the
            // zombies simply walked in. A hand-off has to begin inside 3.4, or the controller
            // needs an approach mover of its own; those are the two shapes left to try.
            // mob_melee and mob_weapon_swap passed throughout, so the blast radius is this course.
            if (equipWeapon(mod, preferAxe)) {
                kaEquipTicks++;
            } else {
                // ⛔ "CAN HIT" IS 4.5 BLOCKS AND THE SWORD IS 3.0 -- SOMEBODY HAS TO WALK THE
                // DIFFERENCE (G61, 2026-09-12). canHitEntity says yes from 4.5 with a line of
                // sight, this branch then hands the fight to the controller, and the controller
                // drives nothing until it is inside its own close-quarters range (~3.4): between
                // 4.5 and 3.4 the bot stands aimed at a pig, swinging at nothing, and the note on
                // combatCloseToReach records that pulling this branch back to 3.0 was worse. So
                // the closing is done HERE, in the branch that owns the body at this distance:
                // sprint straight at the target until the controller's range, then let it fight.
                // Not when the target is above or at an edge -- those go to the approach below.
                if (kaptainwutax.tungsten.TungstenConfig.get().combatClosesInsideCanHit
                        && dist > BAND_CLOSE_UNTIL && !targetElevatedForBand && !nearEdge) {
                    KillAuraHelper.GoJump(mod, false, false);
                    kaClosedInBand++;
                    setDebugState("Closing to sword reach (" + String.format("%.1f", dist) + ")");
                } else if (kaptainwutax.tungsten.TungstenConfig.get().combatClosesInsideCanHit
                        && KillAuraHelper.isCombatMovementActive() && dist <= BAND_CLOSE_UNTIL) {
                    KillAuraHelper.stopCombatMovement(mod);   // the controller owns the keys from here
                }
                controllerDrove |= _combat.tick(mod.getPlayer(), player, mod.getWorld());
                kaTungstenTicks++;

                // NO-DAMAGE DETECTION HAS TO CHANGE ITS YARDSTICK.
                // It used to count OUR attack calls, which only exist while we do the swinging.
                // With the controller swinging, that counter would sit at zero for ever and the
                // machinery that gives up on an unreachable target would go quietly blind. Time
                // spent in reach measures the same thing without assuming who swings: if we have
                // been in range this long and its health has not moved, the angle is wrong.
                long now = System.currentTimeMillis();
                if (_inReachSinceMs == 0L) {
                    _inReachSinceMs = now;
                }
                if (now - _inReachSinceMs >= NO_DAMAGE_MS && !_repositioning
                        && _repositionCooldown.elapsed()) {
                    _repositioning = true;
                    _repositionCooldown.reset();
                    _inReachSinceMs = 0L;
                    int cycles = _repositionCycles.merge(player.getId(), 1, Integer::sum);
                    if (cycles >= REPOSITION_CYCLES_FOR_IMMUNITY) {
                        _repositionCycles.remove(player.getId());
                        grantImmunity(player, player.getHealth());
                        mod.getEntityTracker().requestEntityUnreachable(player);
                    }
                }
                setDebugState("Fighting (tungsten)");
            }
            return null;
        }

        // PRIORITY 2: Can't hit — movement to close the gap
        // When target is elevated (>1 block above), the bot needs to be directly underneath
        // to have any chance of hitting. Pathfind very close instead of spinning in place.
        boolean targetElevated = yDelta > 1.0;

        if (targetElevated) {
            // Target above us — must get directly below, sprint-jumping won't help
            KillAuraHelper.stopCombatMovement(mod);
            setDebugState("Target above — pathfinding underneath");
            return new GetToEntityTask(player, 0.5);
        } else if (nearEdge) {
            if (dist < 5.0) {
                KillAuraHelper.stopCombatMovement(mod);
                setDebugState("Edge: pathfinding closer (can't hit)");
                return new GetToEntityTask(player, 0.5);
            } else {
                KillAuraHelper.stopCombatMovement(mod);
                setDebugState("Edge: pathfinding to target");
                return new GetToEntityTask(player, 2);
            }
        } else if (dist < 5.0) {
            // Close but can't hit — keep rushing
            KillAuraHelper.GoJump(mod, true, true);
            setDebugState("Closing gap — can't hit yet");
        } else if (!directViewing || !_aggressiveAttackStrategy) {
            // Can't see target — fall back to pathfinding
            KillAuraHelper.stopCombatMovement(mod);
            setDebugState("Cannot hit player, getting closer");
            return new GetToEntityTask(player, 1);
        } else {
            KillAuraHelper.GoJump(mod, false, true);
            setDebugState("Leaping at player!");
        }
        return null;
    }

    /** G61: where this task stops closing and the combat controller's close quarters take over --
     *  the controller enters them at about 3.4 blocks (CombatController), just above the sword's
     *  3.0; the band between 4.5 (canHit) and here used to be walked by nobody. */
    private static final double BAND_CLOSE_UNTIL = 3.4;
    /** G61: ticks this task sprinted at a hittable target that was still beyond the sword. */
    public static volatile int kaClosedInBand;

    /** G61 (mobs): press until the eye-to-hitbox distance is this -- half a block inside the
     *  sword's 3.0, so sprint momentum and one knockback do not put the target back out. The
     *  controller's own mob band sits at 2.9 / 2.65 for a zombie's arm; an animal has no arm. */
    private static final double MOB_PRESS_UNTIL = kaptainwutax.tungsten.combat.TriggerBot.REACH - 0.5;
    /** G61 (mobs): a straight line that has not shrunk the gap by this much in MOB_CLOSE_STALL_MS
     *  is not closing -- a fence, a trunk, a slope -- and the pathfinder takes the target for
     *  MOB_CLOSE_PATH_MS before the straight line is tried again. */
    private static final double MOB_CLOSE_GAIN = 0.25;
    private static final long MOB_CLOSE_STALL_MS = 2_500L;
    private static final long MOB_CLOSE_PATH_MS = 4_000L;
    private int mobCloseEntityId = -1;
    private double mobCloseBestReach;
    private long mobCloseSinceMs, mobClosePathUntilMs;
    /** G61 (mobs): ticks in the mob branch / ticks it ran at the target / clicks that landed on
     *  the crosshair target / ticks it handed the target to the entity approach / ticks it left
     *  the legs to someone else (a hostile target, or MobDefenseChain's committed fight). */
    public static volatile int kaMobTicks, kaMobClosing, kaMobSwings, kaMobHandoff, kaMobYielded;

    // ── Edge / void detection ────────────────────────────────────────────────

    private static final int DANGEROUS_DROP = 5;

    /**
     * Returns true if the bot or the path toward the target has a dangerous drop (>5 blocks).
     * Checks: blocks under the bot (2-block forward strip toward target) and under the target.
     */
    private boolean isNearDangerousDrop(AltoClef mod, Entity target) {
        BlockPos botFeet = mod.getPlayer().getBlockPos();

        // Check under the bot itself
        if (getDropBelow(botFeet) > DANGEROUS_DROP) return true;

        // Check under the target
        BlockPos targetFeet = target.getBlockPos();
        if (getDropBelow(targetFeet) > DANGEROUS_DROP) return true;

        // Check 1-2 blocks ahead toward the target
        Vec3d dir = target.getPos().subtract(mod.getPlayer().getPos()).normalize();
        for (int i = 1; i <= 2; i++) {
            BlockPos ahead = botFeet.add((int) Math.round(dir.x * i), 0, (int) Math.round(dir.z * i));
            if (getDropBelow(ahead) > DANGEROUS_DROP) return true;
        }
        return false;
    }

    /** How many air blocks are below this position before hitting solid ground. */
    private int getDropBelow(BlockPos pos) {
        for (int dy = 1; dy <= DANGEROUS_DROP + 1; dy++) {
            if (WorldHelper.isSolidBlock(pos.down(dy))) return dy - 1;
        }
        return DANGEROUS_DROP + 1;
    }
}
