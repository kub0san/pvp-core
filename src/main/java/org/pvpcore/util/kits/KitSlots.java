package org.pvpcore.util.kits;

/**
 * Stateless slot-number helpers. The configured slot limit is owned by
 * {@code KitsContext#maxKits()}; this class deliberately holds no configuration.
 */
public final class KitSlots {

    /** Absolute bounds for any slot number, independent of the configured limit. */
    public static final int MIN_LIMIT = 1;
    public static final int MAX_LIMIT = 99;
    public static final int SLOTS_PER_PAGE = 9;
    public static final int DEFAULT_LIMIT = 9;

    private KitSlots() {
    }

    /**
     * Parses a slot suffix as it appears in command labels ("k12") and storage
     * IDs ("&lt;uuid&gt;12"): digits only, no leading zero, within 1..{@link #MAX_LIMIT}.
     * Returns null when invalid. Not bounded by the configured limit: the database
     * may hold slots above a lowered limit, and callers enforce the configured bound.
     */
    public static Integer parseSlotSuffix(String suffix) {
        if (suffix == null || suffix.isEmpty() || suffix.charAt(0) == '0') {
            return null;
        }
        try {
            int slot = Integer.parseInt(suffix);
            return slot < MIN_LIMIT || slot > MAX_LIMIT ? null : slot;
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }
}
