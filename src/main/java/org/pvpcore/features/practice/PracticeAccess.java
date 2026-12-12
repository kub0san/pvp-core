package org.pvpcore.features.practice;

/** Pure entry rules for /practice. */
public final class PracticeAccess {

    private PracticeAccess() {
    }

    public static boolean canEnter(boolean combatTagged, boolean bypassPermission,
                                   boolean blockWhenTagged) {
        return !combatTagged || bypassPermission || !blockWhenTagged;
    }
}
