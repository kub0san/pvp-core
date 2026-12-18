package org.pvpcore.features.practice.bot;

import org.pvpcore.util.VersionSupport;

import java.util.function.Supplier;

/**
 * Eligibility gate for the internal ServerPlayer bot backend. It checks the
 * verified server range and then whether every required handle resolves;
 * nothing here loads a bridge class. Detail strings are composed for the
 * selector's reason and never expose a partial backend.
 *
 * <p>Containment is total: any throwable from the version lookup, the
 * {@link ServerPlayerAccess} class initialisation or the resolver itself is
 * turned into an ineligible status, so the selector always fails closed to
 * Mannequin instead of propagating out of the lazy bridge.</p>
 */
public final class NmsServerPlayerGate {

    public static final String MINECRAFT_MIN = "26.3";
    public static final String MINECRAFT_MAX = "26.4.1";

    public record Status(boolean eligible, String unavailableDetail) { }

    private NmsServerPlayerGate() {
    }

    public static Status status() {
        try {
            return status(VersionSupport.minecraftVersion(), ServerPlayerAccess::resolveAvailability);
        } catch (Throwable failure) {
            return new Status(false, "ServerPlayer backend unavailable: resolver failed ("
                    + failure + ")");
        }
    }

    /**
     * Version check first (the resolver is not even touched outside the range),
     * then the resolver under its own containment. Package-private test seam:
     * production passes {@link VersionSupport#minecraftVersion()} and
     * {@link ServerPlayerAccess#resolveAvailability()}.
     */
    static Status status(String version, Supplier<ServerPlayerAccess.Availability> resolver) {
        if (!supportsServer(version)) {
            return new Status(false, "ServerPlayer backend unavailable on " + version
                    + ": outside " + MINECRAFT_MIN + "-" + MINECRAFT_MAX);
        }
        ServerPlayerAccess.Availability availability;
        try {
            availability = resolver.get();
        } catch (Throwable failure) {
            return new Status(false, "ServerPlayer backend unavailable on " + version
                    + ": resolver failed (" + failure + ")");
        }
        if (availability == null || !availability.handled()) {
            String detail = availability == null
                    ? "resolver returned no result"
                    : availability.unavailableDetail();
            return new Status(false, "ServerPlayer backend unavailable on " + version
                    + ": " + detail);
        }
        return new Status(true, "ServerPlayer handles resolved on " + version);
    }

    public static boolean supportsServer(String minecraftVersion) {
        return minecraftVersion != null
                && VersionSupport.compare(minecraftVersion, MINECRAFT_MIN) >= 0
                && VersionSupport.compare(minecraftVersion, MINECRAFT_MAX) <= 0;
    }
}
