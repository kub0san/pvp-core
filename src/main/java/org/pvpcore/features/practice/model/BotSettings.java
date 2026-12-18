package org.pvpcore.features.practice.model;

import org.bukkit.inventory.ItemStack;
import org.pvpcore.features.practice.config.PracticeConfig;

/** Mutable per-session bot settings plus the 41-slot kit template (36 main, 4 armor, offhand). */
public final class BotSettings {

    public static final int MAIN_SLOTS = 36;
    public static final int ARMOR_OFFSET = 36;
    public static final int OFFHAND_SLOT = 40;
    public static final int KIT_SLOTS = 41;

    private volatile int pingMs;
    private boolean autoTotem;
    private boolean autoShield;
    private BotHand totemHand;
    private BotHand shieldHand;
    private boolean doubleTotem;
    private double shieldCooldownSeconds;
    private RegearMode regearMode;
    private double regearHealthThreshold;
    private boolean knockbackEnabled;
    private boolean naturalRegen;
    private boolean gravity;
    private boolean invulnerable;
    private ItemStack[] kitContents = new ItemStack[KIT_SLOTS];
    private String activeKitLabel = "";

    public BotSettings(PracticeConfig defaults) {
        this.pingMs = defaults.defaultPingMs();
        this.autoTotem = defaults.defaultAutoTotem();
        this.autoShield = defaults.defaultAutoShield();
        this.totemHand = defaults.defaultTotemHand() == null ? BotHand.AUTO : defaults.defaultTotemHand();
        this.shieldHand = defaults.defaultShieldHand() == null ? BotHand.AUTO : defaults.defaultShieldHand();
        this.doubleTotem = defaults.defaultDoubleTotem();
        this.shieldCooldownSeconds = defaults.defaultShieldCooldownSeconds();
        this.regearMode = defaults.defaultRegearMode();
        this.regearHealthThreshold = defaults.defaultRegearHealthThreshold();
        this.knockbackEnabled = defaults.defaultKnockback();
        this.naturalRegen = defaults.defaultNaturalRegen();
        this.gravity = defaults.defaultGravity();
        this.invulnerable = defaults.defaultInvulnerable();
    }

    private BotSettings(BotSettings other) {
        this.pingMs = other.pingMs;
        this.autoTotem = other.autoTotem;
        this.autoShield = other.autoShield;
        this.totemHand = other.totemHand;
        this.shieldHand = other.shieldHand;
        this.doubleTotem = other.doubleTotem;
        this.shieldCooldownSeconds = other.shieldCooldownSeconds;
        this.regearMode = other.regearMode;
        this.regearHealthThreshold = other.regearHealthThreshold;
        this.knockbackEnabled = other.knockbackEnabled;
        this.naturalRegen = other.naturalRegen;
        this.gravity = other.gravity;
        this.invulnerable = other.invulnerable;
        this.kitContents = copyContents(other.kitContents);
        this.activeKitLabel = other.activeKitLabel;
    }

    public BotSettings copy() {
        return new BotSettings(this);
    }

    public int getPingMs() { return pingMs; }

    public void setPingMs(int pingMs) {
        this.pingMs = Math.max(0, Math.min(500, pingMs));
    }

    public boolean isAutoTotem() { return autoTotem; }
    public void setAutoTotem(boolean autoTotem) { this.autoTotem = autoTotem; }

    public boolean isAutoShield() { return autoShield; }
    public void setAutoShield(boolean autoShield) { this.autoShield = autoShield; }

    public BotHand getTotemHand() { return totemHand; }

    /** Null clamps to {@link BotHand#AUTO}. */
    public void setTotemHand(BotHand hand) { this.totemHand = hand == null ? BotHand.AUTO : hand; }

    public BotHand getShieldHand() { return shieldHand; }

    /** Null clamps to {@link BotHand#AUTO}. */
    public void setShieldHand(BotHand hand) { this.shieldHand = hand == null ? BotHand.AUTO : hand; }

    public boolean isDoubleTotem() { return doubleTotem; }
    public void setDoubleTotem(boolean doubleTotem) { this.doubleTotem = doubleTotem; }

    /** Resolved hand layout for {@code applyKit}/totem refill; settings-based, so it survives entity recreation. */
    public BotHands.Layout handLayout(boolean kitHasShield) {
        return BotHands.resolve(totemHand, shieldHand, doubleTotem, autoTotem, autoShield, kitHasShield);
    }

    public double getShieldCooldownSeconds() { return shieldCooldownSeconds; }

    public void setShieldCooldownSeconds(double seconds) {
        this.shieldCooldownSeconds = Math.max(0.0, seconds);
    }

    public RegearMode getRegearMode() { return regearMode; }
    public void setRegearMode(RegearMode regearMode) { this.regearMode = regearMode; }

    public double getRegearHealthThreshold() { return regearHealthThreshold; }

    public void setRegearHealthThreshold(double threshold) {
        this.regearHealthThreshold = Math.max(0.0, threshold);
    }

    public boolean isKnockbackEnabled() { return knockbackEnabled; }
    public void setKnockbackEnabled(boolean enabled) { this.knockbackEnabled = enabled; }

    public boolean isNaturalRegen() { return naturalRegen; }
    public void setNaturalRegen(boolean naturalRegen) { this.naturalRegen = naturalRegen; }

    public boolean isGravityEnabled() { return gravity; }
    public void setGravityEnabled(boolean gravity) { this.gravity = gravity; }

    public boolean isInvulnerable() { return invulnerable; }
    public void setInvulnerable(boolean invulnerable) { this.invulnerable = invulnerable; }

    /** Defensive copy of the kit template. */
    public ItemStack[] kitContents() {
        return copyContents(kitContents);
    }

    /** Alias used by the plan's tests; same defensive copy as {@link #kitContents()}. */
    public ItemStack[] getKitContents() {
        return kitContents();
    }

    public void setKitContents(ItemStack[] contents, String label) {
        this.kitContents = copyContents(contents);
        this.activeKitLabel = label == null ? "" : label;
    }

    public String activeKitLabel() { return activeKitLabel; }

    private static ItemStack[] copyContents(ItemStack[] source) {
        ItemStack[] copy = new ItemStack[KIT_SLOTS];
        if (source == null) {
            return copy;
        }
        for (int i = 0; i < KIT_SLOTS && i < source.length; i++) {
            copy[i] = source[i] == null ? null : source[i].clone();
        }
        return copy;
    }
}
