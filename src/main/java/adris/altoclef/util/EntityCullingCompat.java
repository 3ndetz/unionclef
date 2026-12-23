package adris.altoclef.util;

import adris.altoclef.Debug;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.EntityType;
import net.minecraft.registry.Registries;

import java.util.Set;

/**
 * Entities behind the player have to tick too.
 *
 * <p>The EntityCulling mod (tr7zw, on by default: tickCulling=true) does not tick an entity the camera
 * does not see. Its age counts on, its place and speed stand still until the next server packet. Harmless
 * for a person, who does not act on what they cannot see; the bot does. nav_ghast_bridge 2026-12-23: a
 * fireball behind the head stood at 15.2 blocks for ten ticks, then was at 4.4, one tick from the body.
 *
 * <p>Only the tick whitelist is filled. Render culling and the config file of the mod stay as they are.
 */
public final class EntityCullingCompat {

    private EntityCullingCompat() {}

    /** How many entity types were exempted, -1 when the mod is absent or has changed. For lavaEntryStats. */
    public static volatile int exempted = -1;

    public static void keepEntitiesTicking() {
        if (!FabricLoader.getInstance().isModLoaded("entityculling")) return;
        try {
            Class<?> base = Class.forName("dev.tr7zw.entityculling.EntityCullingModBase");
            Object instance = base.getField("instance").get(null);
            @SuppressWarnings("unchecked")
            Set<EntityType<?>> ticking = (Set<EntityType<?>>) base.getField("tickCullWhitelists").get(instance);
            for (EntityType<?> type : Registries.ENTITY_TYPE) ticking.add(type);
            exempted = ticking.size();
        } catch (ReflectiveOperationException | RuntimeException e) {
            Debug.logWarning("EntityCulling stops entities behind the bot from ticking, and the exemption "
                    + "failed; set tickCulling=false in config/entityculling.json. " + e);
        }
    }
}
