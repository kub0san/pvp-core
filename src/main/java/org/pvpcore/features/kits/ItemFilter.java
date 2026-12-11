/*
 * Copyright 2022-2025 Noah Ross
 *
 * This file is part of Kits.
 *
 * Kits is free software: you can redistribute it and/or modify it under
 * the terms of the GNU Affero General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Kits is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for
 * more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with Kits. If not, see <https://www.gnu.org/licenses/>.
 */
package org.pvpcore.features.kits;

import org.pvpcore.config.kits.CustomizeRules;
import org.pvpcore.config.kits.ItemFilterRules;
import org.pvpcore.util.PotionEffectsCompat;
import org.bukkit.entity.Player;
import org.bukkit.block.Container;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.*;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.pvpcore.PvPCorePlugin;

import java.util.*;

/** Applies one configured policy to copied items, including stored enchants and nested contents. */
public class ItemFilter {
    /** why: legacy static whitelist cache retained for external/legacy compatibility; instance filtering uses current kit-room whitelist state. */
    public static Set<String> whitelist = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final int MAX_CONTAINER_DEPTH = 16; // why: recursion guard constant retained for nested container/bundle filtering safety.

    /**
     * Effective ceiling for enchant levels when the configured policy imposes no upper bound.
     * This is an immutable sentinel, not a level to apply: the browser renders it as an infinity
     * sign and left-click simply keeps increasing. It mirrors the absence of a level check in
     * {@link #allowedEnchants} for explicit zero caps, over-levelled rules and disabled filters.
     */
    public static final int UNBOUNDED_ENCHANT_LEVEL = Integer.MAX_VALUE;
    private final KitsContext context;
    private final ItemFilterRules.Settings settings;
    private final Plugin plugin;
    private final boolean fallbackAllowOverLevelled;
    private final boolean fallbackAllowIncompatible;
    private final Set<String> warnings = new HashSet<>();

    public ItemFilter(KitsContext context) {
        this.context = java.util.Objects.requireNonNull(context, "context");
        this.plugin = context.plugin();
        this.settings = ItemFilterRules.parse(context.config());
        CustomizeRules customize = CustomizeRules.parse(
                context.config() == null ? null : context.config().getConfigurationSection("customize"));
        this.fallbackAllowOverLevelled = customize.allowOverLevelledEnchants();
        this.fallbackAllowIncompatible = customize.allowIncompatibleEnchants();
        whitelist.clear();
    }

    /** Test seam for policy queries without a live plugin context; no static state is touched. */
    ItemFilter(ItemFilterRules.Settings settings, Plugin plugin) {
        this(settings, plugin, CustomizeRules.parse(null));
    }

    /** Test seam carrying the customize.enchantments fallback snapshot; no static state is touched. */
    ItemFilter(ItemFilterRules.Settings settings, Plugin plugin, CustomizeRules customize) {
        this.context = null;
        this.plugin = plugin;
        this.settings = java.util.Objects.requireNonNull(settings, "settings");
        CustomizeRules resolved = customize == null ? CustomizeRules.parse(null) : customize;
        this.fallbackAllowOverLevelled = resolved.allowOverLevelledEnchants();
        this.fallbackAllowIncompatible = resolved.allowIncompatibleEnchants();
    }

    public KitsContext context() { return context; }

    /** why: stateless item-array copy utility retained for external/legacy compatibility. */
    public static ItemStack[] copy(ItemStack[] input) { return KitContents.copy(input); }

    public boolean isReady() { return !settings.enabled() || !settings.kitRoomOnly() || !whitelist.isEmpty(); }
    public boolean filtersImports() { return settings.enabled() && settings.imports(); }
    public boolean filtersSaves() { return settings.enabled() && settings.saves(); }
    public ItemStack[] filterItemStack(ItemStack[] input) { return filter(input, 0); }

    /** Refuse an entirely filtered kit instead of clearing the destination inventory/editor. */
    public ItemStack[] filterKit(ItemStack[] input, Player recipient) {
        ItemStack[] output = filterItemStack(input);
        if (!KitContents.isEmpty(input) && KitContents.isEmpty(output)) {
            if (recipient != null && context != null && context.lang() != null) {
                context.lang().send(recipient, "error.item-filter-empty");
            }
            return null;
        }
        return output;
    }

    private ItemStack[] filter(ItemStack[] input, int depth) {
        ItemStack[] output = KitContents.copy(input);
        if (output == null) return null;
        for (int i = 0; i < output.length; i++) {
            ItemStack item = output[i];
            if (item == null) continue;
            try {
                if (depth > MAX_CONTAINER_DEPTH || !allowedIgnoringEnchants(item)) { output[i] = null; continue; }
                ItemStack sanitized = sanitizeEnchants(item, depth);
                output[i] = sanitized;
                ItemMeta itemMeta = sanitized.getItemMeta();
                if (itemMeta instanceof BlockStateMeta meta && meta.getBlockState() instanceof Container container) {
                    container.getInventory().setContents(filter(container.getInventory().getContents(), depth + 1));
                    meta.setBlockState(container); sanitized.setItemMeta(meta);
                }
                if (itemMeta instanceof BundleMeta meta) {
                    ItemStack[] nested = filter(meta.getItems().toArray(new ItemStack[0]), depth + 1);
                    List<ItemStack> kept = new ArrayList<>();
                    for (ItemStack child : nested) if (child != null) kept.add(child);
                    meta.setItems(kept); sanitized.setItemMeta(meta);
                }
            } catch (RuntimeException | LinkageError error) {
                output[i] = null;
                String message = "Could not filter " + item.getType() + ": " + error;
                if (warnings.add(message) && plugin != null) plugin.getLogger().warning(message);
            }
        }
        return output;
    }

    /** Sanitized clone with illegal enchants clamped/stripped per the resolved policy; null in, null out. Source never mutated. */
    public ItemStack sanitizeEnchants(ItemStack item) {
        return sanitizeEnchants(item, 0);
    }

    private ItemStack sanitizeEnchants(ItemStack item, int depth) {
        if (item == null) return null;
        ItemStack clone = item.clone();
        if (clone.getType().isAir() || depth > MAX_CONTAINER_DEPTH) return clone;
        ItemMeta meta = clone.getItemMeta();
        if (meta != null) {
            Map<Enchantment, Integer> applied = sanitizeEnchantMap(clone, clone.getEnchantments(), false);
            meta.removeEnchantments();
            applied.forEach((enchant, level) -> meta.addEnchant(enchant, level, true));
            if (meta instanceof EnchantmentStorageMeta book) {
                Map<Enchantment, Integer> stored = sanitizeEnchantMap(clone, book.getStoredEnchants(), true);
                for (Enchantment enchant : new ArrayList<>(book.getStoredEnchants().keySet())) book.removeStoredEnchant(enchant);
                stored.forEach((enchant, level) -> book.addStoredEnchant(enchant, level, true));
            }
            clone.setItemMeta(meta);
        }
        ItemMeta after = clone.getItemMeta();
        if (after instanceof BlockStateMeta blockMeta && blockMeta.getBlockState() instanceof Container container) {
            ItemStack[] contents = container.getInventory().getContents();
            ItemStack[] cleaned = new ItemStack[contents.length];
            for (int i = 0; i < contents.length; i++) cleaned[i] = sanitizeEnchants(contents[i], depth + 1);
            container.getInventory().setContents(cleaned);
            blockMeta.setBlockState(container);
            clone.setItemMeta(blockMeta);
        }
        ItemMeta bundleMeta = clone.getItemMeta();
        if (bundleMeta instanceof BundleMeta bundle) {
            List<ItemStack> cleaned = new ArrayList<>();
            for (ItemStack child : bundle.getItems()) if (child != null) cleaned.add(sanitizeEnchants(child, depth + 1));
            bundle.setItems(cleaned);
            clone.setItemMeta(bundle);
        }
        return clone;
    }

    /** Per-item {@link #sanitizeEnchants} over a kit array; null in, null out. */
    public ItemStack[] sanitizeKit(ItemStack[] input) {
        if (input == null) return null;
        ItemStack[] output = new ItemStack[input.length];
        for (int i = 0; i < input.length; i++) output[i] = sanitizeEnchants(input[i]);
        return output;
    }

    // Exact pass order: (1) level/applicability, (2) conflicts sorted by key, (3) clamp to effective max.
    private Map<Enchantment, Integer> sanitizeEnchantMap(ItemStack item, Map<Enchantment, Integer> enchants, boolean stored) {
        boolean allowIncompatible = resolvedAllowIncompatible(item);
        Map<Enchantment, Integer> kept = new LinkedHashMap<>();
        for (var entry : enchants.entrySet()) {
            Enchantment enchant = entry.getKey();
            int level = entry.getValue();
            if (level < 1) continue;
            if (!allowIncompatible && !stored && !enchant.canEnchantItem(item)) continue;
            kept.put(enchant, level);
        }
        if (!allowIncompatible) {
            List<Map.Entry<Enchantment, Integer>> sorted = new ArrayList<>(kept.entrySet());
            sorted.sort(Comparator.comparing(entry -> entry.getKey().getKey().toString()));
            Map<Enchantment, Integer> resolved = new LinkedHashMap<>();
            for (var entry : sorted) {
                boolean conflict = false;
                for (Enchantment other : resolved.keySet()) {
                    if (entry.getKey().conflictsWith(other) || other.conflictsWith(entry.getKey())) { conflict = true; break; }
                }
                if (!conflict) resolved.put(entry.getKey(), entry.getValue());
            }
            kept = resolved;
        }
        Map<Enchantment, Integer> clamped = new LinkedHashMap<>();
        for (var entry : kept.entrySet()) {
            int level = entry.getValue();
            int max = effectiveMaxLevel(item, entry.getKey());
            if (max != UNBOUNDED_ENCHANT_LEVEL && level > max) level = max;
            if (level >= 1) clamped.put(entry.getKey(), level);
        }
        return clamped;
    }

    private boolean resolvedAllowIncompatible(ItemStack item) {
        if (settings.enabled()) return settings.forMaterial(item.getType()).incompatible();
        return fallbackAllowIncompatible;
    }

    private boolean resolvedAllowOverLevelled(ItemStack item) {
        if (settings.enabled()) return settings.forMaterial(item.getType()).overLevelled();
        return fallbackAllowOverLevelled;
    }

    /** why: legacy static safety-check shim retained for external/legacy compatibility; delegates to active context filter when available. */
    public static boolean isSafe(ItemStack item) {
        KitsContext kits = activeContext();
        if (kits != null && kits.itemFilter() != null) {
            return kits.itemFilter().allowed(item);
        }
        return true; // why: survivor fallback remains fail-open when kits context/filter unavailable to preserve legacy behavior.
    }

    /** Whether one item passes the configured kit-room policy; exposed for staged cosmetic edits. Strict against the resolved enchant policy. */
    public boolean allowed(ItemStack item) {
        if (item == null || item.getType().isAir()) return true;
        if (!allowedIgnoringEnchants(item)) return false;
        ItemFilterRules.Rule rule = settings.forMaterial(item.getType());
        Map<String, Integer> caps = settings.enabled() ? rule.enchantments() : Map.of();
        boolean allowOver = resolvedAllowOverLevelled(item);
        boolean allowIncompatible = resolvedAllowIncompatible(item);
        if (!allowedEnchants(item, item.getEnchantments(), caps, allowOver, allowIncompatible, false)) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof EnchantmentStorageMeta book
                && !allowedEnchants(item, book.getStoredEnchants(), caps, allowOver, allowIncompatible, true)) return false;
        return true;
    }

    /** Non-enchant checks plus potion rules (potion failures null items in {@link #filter}, unlike enchant-only failures which sanitize); {@code true} when the item-filter is disabled, or item is null/air. */
    public boolean allowedIgnoringEnchants(ItemStack item) {
        if (!settings.enabled() || item == null || item.getType().isAir()) return true;
        if (settings.kitRoomOnly() && !whitelist.contains(item.getType().name())) return false;
        if (item.getAmount() < 1 || item.getAmount() > item.getMaxStackSize()) return false;
        ItemFilterRules.Rule rule = settings.forMaterial(item.getType());
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (!rule.unbreakable() && meta.isUnbreakable()) return false;
            if (!rule.attributes() && meta.hasAttributeModifiers()) return false;
            if (!rule.flags() && !meta.getItemFlags().isEmpty()) return false;
        }
        if (meta instanceof PotionMeta potion && rule.checksPotions()) {
            for (PotionEffect effect : PotionEffectsCompat.baseEffects(potion)) if (!allowedEffect(effect, rule)) return false;
            for (PotionEffect effect : potion.getCustomEffects()) if (!allowedEffect(effect, rule)) return false;
        }
        return true;
    }

    /**
     * Configured level cap for one enchantment on an item, distinct from its effective ceiling.
     * Returns {@code 0} both when no cap is configured and when a cap is explicitly zero; use
     * {@link #configuredCap} to distinguish those states. The cap applies to stored enchants on
     * books as well as applied enchants on other items.
     */
    public int maxLevel(ItemStack item, Enchantment enchantment) {
        Integer max = configuredCap(item, enchantment);
        return max == null ? 0 : max;
    }

    /** Nullable raw rule value: absent cap versus explicit zero are deliberately different. */
    private Integer configuredCap(ItemStack item, Enchantment enchantment) {
        if (enchantment == null || item == null || item.getType().isAir()) return null;
        return settings.forMaterial(item.getType()).enchantments().get(enchantment.getKey().toString());
    }

    /** Read-only: whether this filter enforces any configured rules at all. */
    public boolean enabled() {
        return settings.enabled();
    }

    /**
     * The level ceiling the browser may offer, derived from the same tri-state rule
     * {@link #allowedEnchants} enforces: a positive configured cap is that cap; an explicit
     * zero cap and an absent cap with {@code allow-over-levelled} are unbounded; when the
     * item-filter is disabled the snapshotted customize fallback governs (unbounded only if
     * it allows over-levelled); otherwise the vanilla maximum applies. A browser offering
     * this ceiling can never offer a level Apply rejects, and never hides levels Apply accepts.
     */
    public int effectiveMaxLevel(ItemStack item, Enchantment enchantment) {
        if (enchantment == null || item == null || item.getType().isAir()) return 1;
        if (!settings.enabled()) {
            if (fallbackAllowOverLevelled) return UNBOUNDED_ENCHANT_LEVEL;
            try {
                return Math.max(1, enchantment.getMaxLevel());
            } catch (RuntimeException | LinkageError ex) {
                return 1;
            }
        }
        Integer cap = configuredCap(item, enchantment);
        if (cap != null) {
            return cap > 0 ? cap : UNBOUNDED_ENCHANT_LEVEL;
        }
        if (settings.forMaterial(item.getType()).overLevelled()) return UNBOUNDED_ENCHANT_LEVEL;
        try {
            return Math.max(1, enchantment.getMaxLevel());
        } catch (RuntimeException | LinkageError ex) {
            return 1;
        }
    }

    /**
     * Read-only view of the resolved conflicting-enchant rule for this item (item-filter
     * rule when enabled, snapshotted customize fallback when disabled).
     */
    public boolean allowsIncompatible(ItemStack item) {
        if (item == null || item.getType().isAir()) return true;
        return resolvedAllowIncompatible(item);
    }

    private boolean allowedEnchants(ItemStack item, Map<Enchantment, Integer> enchants, Map<String, Integer> caps,
                                    boolean allowOverLevelled, boolean allowIncompatible, boolean stored) {
        for (var entry : enchants.entrySet()) {
            Enchantment enchant = entry.getKey(); int level = entry.getValue();
            Integer max = caps.get(enchant.getKey().toString());
            if (level < 1) return false;
            if (max != null) {
                if (max > 0 && level > max) return false;
            } else if (!allowOverLevelled && level > enchant.getMaxLevel()) return false;
            if (!allowIncompatible) {
                if (!stored && !enchant.canEnchantItem(item)) return false;
                for (Enchantment other : enchants.keySet())
                    if (other != enchant && (enchant.conflictsWith(other) || other.conflictsWith(enchant))) return false;
            }
        }
        return true;
    }

    private boolean allowedEffect(PotionEffect effect, ItemFilterRules.Rule rule) {
        long level = (long) effect.getAmplifier() + 1;
        int duration = effect.getDuration();
        if (level < 1 || duration < -1 || exceeds(level, duration, rule.potionLevel(), rule.potionDuration())) return false;
        ItemFilterRules.EffectLimit limit = rule.effects().get(effect.getType().getKey().toString());
        return limit == null || !exceeds(level, duration, limit.level(), limit.durationSeconds());
    }

    private boolean exceeds(long level, int ticks, int maxLevel, int maxSeconds) {
        return (maxLevel > 0 && level > maxLevel) || (maxSeconds > 0 && (ticks < 0 || ticks > (long) maxSeconds * 20));
    }

    public void addToWhitelist(Collection<ItemStack[]> pages) {
        for (ItemStack[] page : pages) if (page != null) for (ItemStack item : page) addWhitelistedItem(item, 0);
    }

    private void addWhitelistedItem(ItemStack item, int depth) {
        if (item == null || item.getType().isAir() || depth > MAX_CONTAINER_DEPTH) return;
        whitelist.add(item.getType().name());
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof BlockStateMeta block && block.getBlockState() instanceof Container container)
            for (ItemStack nested : container.getInventory().getContents()) addWhitelistedItem(nested, depth + 1);
        if (meta instanceof BundleMeta bundle) for (ItemStack nested : bundle.getItems()) addWhitelistedItem(nested, depth + 1);
    }

    public void clearWhitelist() { whitelist.clear(); }

    /** why: static shutdown retained for module reload/disable lifecycle cleanup across singleton-style static state. */
    public static void shutdown() {
        if (whitelist != null) whitelist.clear();
    }

    /** why: legacy context lookup helper retained to support static safety-check compatibility path. */
    private static KitsContext activeContext() {
        try {
            PvPCorePlugin plugin = JavaPlugin.getPlugin(PvPCorePlugin.class);
            return plugin == null ? null : plugin.kitsContext();
        } catch (Throwable ignored) {
            return null;
        }
    }
}
