package org.pvpcore.features.teleport.rtp;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import org.bukkit.Location;

/**
 * Rejects spots inside any WorldGuard region, so /rtp never drops players into an arena, a
 * spawn or a claim. This is the only class in the rtp package that touches WorldGuard types.
 * RtpModule creates it only after confirming WorldGuard is enabled, so the JVM never loads it
 * (and never needs WorldGuard) on servers without the plugin.
 *
 * <p>Fails closed: a virtual region set (e.g. {@code FailedLoadRegionSet} returned when region
 * data cannot be loaded) is treated as unsafe rather than empty, so /rtp never teleports into a
 * protected area whose regions could not be verified (issue #55). A {@link LinkageError} from the
 * WorldGuard API (e.g. an incompatible WorldGuard update) is also treated as unsafe so players are
 * never dropped into a claim we could not check (issue #144).</p>
 */
final class WorldGuardRegionVerifier implements LocationVerifier {

    @Override
    public boolean allows(Location location) {
        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            RegionQuery query = container.createQuery();
            ApplicableRegionSet regions = query.getApplicableRegions(BukkitAdapter.adapt(location));
            // A virtual set means the region data failed to load; we cannot prove the spot is safe.
            if (regions.isVirtual()) {
                return false;
            }
            return regions.size() == 0;
        } catch (LinkageError e) {
            // The WorldGuard API is present but cannot be linked; deny the spot (fail closed).
            return false;
        }
    }
}