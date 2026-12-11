package org.pvpcore.features.kits;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import io.papermc.paper.registry.set.RegistryKeySet;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import io.papermc.paper.enchantments.EnchantmentRarity;
import org.bukkit.enchantments.EnchantmentTarget;
import org.bukkit.entity.EntityCategory;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.inventory.ItemType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.pvpcore.config.kits.CustomizeRules;
import org.pvpcore.config.kits.ItemFilterRules;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Parity between the offered browser ceiling and what Apply actually enforces. */
class ItemFilterEnchantPolicyTest {

    @BeforeEach
    void setUp() {
        MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void absentCapWithoutOverLevelledStopsAtVanillaMax() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("item-filter.enabled", true);
        ItemFilter filter = new ItemFilter(ItemFilterRules.parse(config), null);
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        int vanilla = Enchantment.SHARPNESS.getMaxLevel();

        assertEquals(vanilla, filter.effectiveMaxLevel(sword, Enchantment.SHARPNESS));
        assertTrue(filter.allowed(enchanted(sword, vanilla)));
        assertFalse(filter.allowed(enchanted(sword, vanilla + 1)));
    }

    @Test
    void absentCapWithOverLevelledIsUnbounded() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("item-filter.enabled", true);
        config.set("item-filter.enchantments.allow-over-levelled", true);
        ItemFilter filter = new ItemFilter(ItemFilterRules.parse(config), null);
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        int beyond = Enchantment.SHARPNESS.getMaxLevel() + 3;

        assertEquals(ItemFilter.UNBOUNDED_ENCHANT_LEVEL, filter.effectiveMaxLevel(sword, Enchantment.SHARPNESS));
        assertTrue(filter.allowed(enchanted(sword, beyond)));
        assertTrue(filter.allowed(enchanted(sword, beyond + 1)));

        ItemStack conflicting = enchanted(sword, beyond);
        ItemMeta meta = conflicting.getItemMeta();
        meta.addEnchant(Enchantment.SMITE, 1, true);
        conflicting.setItemMeta(meta);
        assertFalse(filter.allowed(conflicting), "over-levelled does not waive the conflict rule");
    }

    @Test
    void explicitPositiveCapIsTheEffectiveCeiling() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("item-filter.enabled", true);
        config.set("item-filter.enchantments.max-levels.sharpness", 2);
        ItemFilter filter = new ItemFilter(ItemFilterRules.parse(config), null);
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);

        assertEquals(2, filter.effectiveMaxLevel(sword, Enchantment.SHARPNESS));
        assertTrue(filter.allowed(enchanted(sword, 2)));
        assertFalse(filter.allowed(enchanted(sword, 3)));
    }

    @Test
    void explicitZeroCapIsUnboundedEvenWithoutOverLevelled() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("item-filter.enabled", true);
        config.set("item-filter.enchantments.max-levels.sharpness", 0);
        ItemFilter filter = new ItemFilter(ItemFilterRules.parse(config), null);
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        int beyond = Enchantment.SHARPNESS.getMaxLevel() + 3;

        assertEquals(ItemFilter.UNBOUNDED_ENCHANT_LEVEL, filter.effectiveMaxLevel(sword, Enchantment.SHARPNESS));
        assertTrue(filter.allowed(enchanted(sword, beyond)));
        assertTrue(filter.allowed(enchanted(sword, beyond + 1)));
    }

    @Test
    void disabledFilterUsesFallbackVanillaCapIgnoringStaleCaps() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("item-filter.enabled", false);
        config.set("item-filter.enchantments.max-levels.sharpness", 1);
        config.set("item-filter.enchantments.allow-over-levelled", false);
        ItemFilter filter = new ItemFilter(ItemFilterRules.parse(config), null);
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        int vanilla = Enchantment.SHARPNESS.getMaxLevel();

        assertFalse(filter.enabled());
        assertEquals(vanilla, filter.effectiveMaxLevel(sword, Enchantment.SHARPNESS),
                "stale caps ignored: fallback (customize defaults) caps at vanilla, not 1 and not unbounded");
        assertFalse(filter.allowed(enchanted(sword, vanilla + 1)));
        assertTrue(filter.allowed(enchanted(sword, vanilla)));
        assertFalse(filter.allowsIncompatible(sword));
        assertTrue(filter.allowedIgnoringEnchants(enchanted(sword, vanilla + 1)));
    }

    @Test
    void fallbackUnrestrictedAllowsOverLevelledAndConflictingAndSanitizeIsNoOpClone() {
        ItemFilter filter = new ItemFilter(disabledSettings(), null, customize(true, true));
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        int beyond = Enchantment.SHARPNESS.getMaxLevel() + 4;
        ItemStack item = enchanted(sword, beyond);
        ItemMeta meta = item.getItemMeta();
        meta.addEnchant(Enchantment.SMITE, 1, true);
        item.setItemMeta(meta);

        assertEquals(ItemFilter.UNBOUNDED_ENCHANT_LEVEL, filter.effectiveMaxLevel(sword, Enchantment.SHARPNESS));
        assertTrue(filter.allowsIncompatible(sword));
        assertTrue(filter.allowed(item));

        ItemStack sanitized = filter.sanitizeEnchants(item);
        assertNotSame(item, sanitized);
        assertEquals(item.getEnchantments(), sanitized.getEnchantments());
        assertEquals(beyond, item.getEnchantments().get(Enchantment.SHARPNESS), "source never mutated");
        assertNull(filter.sanitizeEnchants(null));
        assertNull(filter.sanitizeKit(null));
    }

    @Test
    void snapshotIsPerFilterInstance() {
        ItemFilter restricted = new ItemFilter(disabledSettings(), null, customize(false, false));
        ItemFilter open = new ItemFilter(disabledSettings(), null, customize(true, false));
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);

        assertEquals(Enchantment.SHARPNESS.getMaxLevel(), restricted.effectiveMaxLevel(sword, Enchantment.SHARPNESS));
        assertEquals(ItemFilter.UNBOUNDED_ENCHANT_LEVEL, open.effectiveMaxLevel(sword, Enchantment.SHARPNESS));
        // Building the second filter does not disturb the first snapshot.
        assertEquals(Enchantment.SHARPNESS.getMaxLevel(), restricted.effectiveMaxLevel(sword, Enchantment.SHARPNESS));
    }

    @Test
    void enabledFilterIgnoresCustomizeFallbackToggles() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("item-filter.enabled", true);
        ItemFilter filter = new ItemFilter(ItemFilterRules.parse(config), null, customize(true, true));
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);

        assertEquals(Enchantment.SHARPNESS.getMaxLevel(), filter.effectiveMaxLevel(sword, Enchantment.SHARPNESS));
        assertFalse(filter.allowsIncompatible(sword));
    }

    @Test
    void sanitizeClampsOverLevelledKeepsItemAndDoesNotMutateSource() {
        ItemFilter filter = new ItemFilter(disabledSettings(), null);
        ItemStack sword = enchanted(new ItemStack(Material.DIAMOND_SWORD), 9);

        ItemStack sanitized = filter.sanitizeEnchants(sword);

        assertEquals(Enchantment.SHARPNESS.getMaxLevel(), sanitized.getEnchantments().get(Enchantment.SHARPNESS));
        assertEquals(9, sword.getEnchantments().get(Enchantment.SHARPNESS));
    }

    @Test
    void sanitizeStripsNonApplicableButKeepsItem() {
        ItemFilter filter = new ItemFilter(disabledSettings(), null);
        ItemStack stick = enchanted(new ItemStack(Material.STICK), 1);

        ItemStack sanitized = filter.sanitizeEnchants(stick);

        assertEquals(Material.STICK, sanitized.getType());
        assertTrue(sanitized.getEnchantments().isEmpty(), "SHARPNESS on a stick is stripped: " + sanitized.getEnchantments());
        assertFalse(stick.getEnchantments().isEmpty(), "source never mutated");
    }

    @Test
    void sanitizeResolvesConflictsAlphabeticallyFirstKept() {
        ItemFilter filter = new ItemFilter(disabledSettings(), null);
        ItemStack sword = enchanted(new ItemStack(Material.DIAMOND_SWORD), 1);
        ItemMeta meta = sword.getItemMeta();
        meta.addEnchant(Enchantment.SMITE, 1, true);
        sword.setItemMeta(meta);

        ItemStack sanitized = filter.sanitizeEnchants(sword);

        assertTrue(sanitized.getEnchantments().containsKey(Enchantment.SHARPNESS),
                "minecraft:sharpness sorts before minecraft:smite");
        assertFalse(sanitized.getEnchantments().containsKey(Enchantment.SMITE));
    }

    @Test
    void sanitizePassOrderNonApplicableFirstDoesNotKnockOutValidSecond() {
        ItemFilter filter = new ItemFilter(disabledSettings(), null);
        Enchantment first = stubEnchant("minecraft:aaa_first", 5, false, Set.of("minecraft:zzz_second"));
        Enchantment second = stubEnchant("minecraft:zzz_second", 5, true, Set.of("minecraft:aaa_first"));
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        ItemMeta meta = sword.getItemMeta();
        meta.addEnchant(first, 1, true);
        meta.addEnchant(second, 2, true);
        sword.setItemMeta(meta);
        assertFalse(first.canEnchantItem(sword));
        assertTrue(second.canEnchantItem(sword));

        ItemStack sanitized = filter.sanitizeEnchants(sword);

        assertFalse(sanitized.getEnchantments().containsKey(first), "pass 1 strips the non-applicable enchant");
        assertEquals(2, sanitized.getEnchantments().get(second),
                "pass 2 must not knock out the valid enchant for a conflict with an already-stripped one");
    }

    @Test
    void sanitizeBookBothMaps() {
        // MockBukkit keeps applied and stored maps separate (verified empirically:
        // addEnchant lands in getEnchantments, addStoredEnchant in getStoredEnchants).
        ItemFilter filter = new ItemFilter(disabledSettings(), null);
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        Enchantment appliedOk = stubEnchant("minecraft:aaa_applied", 5, true, Set.of());
        ItemMeta meta = book.getItemMeta();
        meta.addEnchant(Enchantment.SHARPNESS, 9, true);
        meta.addEnchant(appliedOk, 9, true);
        EnchantmentStorageMeta stored = (EnchantmentStorageMeta) meta;
        stored.addStoredEnchant(Enchantment.SHARPNESS, 9, true);
        stored.addStoredEnchant(Enchantment.SMITE, 9, true);
        book.setItemMeta(meta);

        ItemStack sanitized = filter.sanitizeEnchants(book);
        ItemMeta cleaned = sanitized.getItemMeta();

        // Verified in MockBukkit: SHARPNESS.canEnchantItem(book) is false, so the applied
        // map (stored=false semantics, applicability checked) strips it rather than clamping.
        assertFalse(Enchantment.SHARPNESS.canEnchantItem(book));
        assertFalse(sanitized.getEnchantments().containsKey(Enchantment.SHARPNESS),
                "applied map stripped for non-applicable enchant");
        assertEquals(5, sanitized.getEnchantments().get(appliedOk), "applied map clamped for applicable enchant");
        assertEquals(Enchantment.SHARPNESS.getMaxLevel(),
                ((EnchantmentStorageMeta) cleaned).getStoredEnchants().get(Enchantment.SHARPNESS),
                "stored map clamped, applicability skipped");
        assertFalse(((EnchantmentStorageMeta) cleaned).getStoredEnchants().containsKey(Enchantment.SMITE),
                "stored conflicts resolved within the stored map");
        assertEquals(9, book.getEnchantments().get(Enchantment.SHARPNESS), "source never mutated");
    }

    @Test
    void sanitizeBundleNestedClamps() {
        ItemFilter filter = new ItemFilter(disabledSettings(), null);
        ItemStack bundle = bundleWith(enchanted(new ItemStack(Material.DIAMOND_SWORD), 9));

        ItemStack sanitized = filter.sanitizeEnchants(bundle);
        List<ItemStack> nested = ((BundleMeta) sanitized.getItemMeta()).getItems();

        assertEquals(1, nested.size());
        assertEquals(Enchantment.SHARPNESS.getMaxLevel(), nested.get(0).getEnchantments().get(Enchantment.SHARPNESS));
        assertEquals(9, ((BundleMeta) bundle.getItemMeta()).getItems().get(0).getEnchantments().get(Enchantment.SHARPNESS),
                "source bundle nested item never mutated");
    }

    @Test
    void sanitizeShulkerNestedClamps() {
        ItemFilter filter = new ItemFilter(disabledSettings(), null);
        ItemStack shulker = shulkerWith(enchanted(new ItemStack(Material.DIAMOND_SWORD), 9));

        ItemStack sanitized = filter.sanitizeEnchants(shulker);
        ItemStack nested = shulkerContents(sanitized)[0];

        assertEquals(Enchantment.SHARPNESS.getMaxLevel(), nested.getEnchantments().get(Enchantment.SHARPNESS));
    }

    @Test
    void filterSplitEnabledKeepsEnchantOnlyIllegalNullsUnbreakable() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("item-filter.enabled", true);
        ItemFilter filter = new ItemFilter(ItemFilterRules.parse(config), null);

        ItemStack[] out = filter.filterItemStack(new ItemStack[]{
                enchanted(new ItemStack(Material.DIAMOND_SWORD), 9), unbreakable(new ItemStack(Material.DIAMOND_SWORD))});

        assertEquals(Enchantment.SHARPNESS.getMaxLevel(), out[0].getEnchantments().get(Enchantment.SHARPNESS),
                "enchant-only failure is sanitized and kept");
        assertNull(out[1], "allow-unbreakable=false (default) nulls the item");
    }

    @Test
    void filterSplitDisabledRestrictedSanitizesDisabledUnrestrictedCopies() {
        ItemStack sword = enchanted(new ItemStack(Material.DIAMOND_SWORD), 9);

        ItemFilter restricted = new ItemFilter(disabledSettings(), null);
        ItemStack[] out = restricted.filterItemStack(new ItemStack[]{sword});
        assertEquals(Enchantment.SHARPNESS.getMaxLevel(), out[0].getEnchantments().get(Enchantment.SHARPNESS),
                "disabled + restricted fallback sanitizes instead of returning an untouched copy");
        assertEquals(9, sword.getEnchantments().get(Enchantment.SHARPNESS));

        ItemFilter open = new ItemFilter(disabledSettings(), null, customize(true, true));
        ItemStack[] openOut = open.filterItemStack(new ItemStack[]{sword});
        assertEquals(9, openOut[0].getEnchantments().get(Enchantment.SHARPNESS));
        assertNotSame(sword, openOut[0]);
    }

    @Test
    void filterEnabledNestedUnbreakableNullsNestedOverLevelledClamps() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("item-filter.enabled", true);
        ItemFilter filter = new ItemFilter(ItemFilterRules.parse(config), null);

        ItemStack[] bundleOut = filter.filterItemStack(new ItemStack[]{
                bundleWith(unbreakable(new ItemStack(Material.DIAMOND_SWORD)))});
        assertTrue(((BundleMeta) bundleOut[0].getItemMeta()).getItems().isEmpty(),
                "enabled-mode filter traversal nulls nested non-enchant violations");

        ItemStack[] swordOut = filter.filterItemStack(new ItemStack[]{
                bundleWith(enchanted(new ItemStack(Material.DIAMOND_SWORD), 9))});
        List<ItemStack> nested = ((BundleMeta) swordOut[0].getItemMeta()).getItems();
        assertEquals(1, nested.size());
        assertEquals(Enchantment.SHARPNESS.getMaxLevel(), nested.get(0).getEnchantments().get(Enchantment.SHARPNESS));
    }

    @Test
    void filterDisabledNestedUnbreakableSurvivesSanitized() {
        ItemFilter filter = new ItemFilter(disabledSettings(), null);

        ItemStack[] out = filter.filterItemStack(new ItemStack[]{
                bundleWith(enchanted(unbreakable(new ItemStack(Material.DIAMOND_SWORD)), 9))});
        List<ItemStack> nested = ((BundleMeta) out[0].getItemMeta()).getItems();

        assertEquals(1, nested.size(), "disabled-mode sanitize-only traversal never nulls nested items");
        assertTrue(nested.get(0).getItemMeta().isUnbreakable());
        assertEquals(Enchantment.SHARPNESS.getMaxLevel(), nested.get(0).getEnchantments().get(Enchantment.SHARPNESS));
    }

    @Test
    void sanitizeKitBypassesFilterSavesGateButFilterKitStillNullsUnbreakable() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("item-filter.enabled", true);
        config.set("item-filter.filter-saves", false);
        ItemFilter filter = new ItemFilter(ItemFilterRules.parse(config), null);
        assertFalse(filter.filtersSaves());

        ItemStack[] sanitized = filter.sanitizeKit(new ItemStack[]{
                enchanted(new ItemStack(Material.DIAMOND_SWORD), 9), unbreakable(new ItemStack(Material.DIAMOND_SWORD))});
        assertEquals(Enchantment.SHARPNESS.getMaxLevel(), sanitized[0].getEnchantments().get(Enchantment.SHARPNESS),
                "sanitize runs regardless of filtersSaves()");
        assertTrue(sanitized[1].getItemMeta().isUnbreakable(), "sanitize never nulls for non-enchant violations");

        ItemStack[] filtered = filter.filterKit(new ItemStack[]{
                enchanted(new ItemStack(Material.DIAMOND_SWORD), 9), unbreakable(new ItemStack(Material.DIAMOND_SWORD))}, null);
        assertEquals(Enchantment.SHARPNESS.getMaxLevel(), filtered[0].getEnchantments().get(Enchantment.SHARPNESS));
        assertNull(filtered[1], "whole-item filtering still nulls when filterKit is invoked");
    }

    @Test
    void bookStoredEnchantsShareTheEffectiveCap() {
        YamlConfiguration capped = new YamlConfiguration();
        capped.set("item-filter.enabled", true);
        capped.set("item-filter.overrides.ENCHANTED_BOOK.enchantments.max-levels.sharpness", 2);
        ItemFilter bookFilter = new ItemFilter(ItemFilterRules.parse(capped), null);
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);

        assertEquals(2, bookFilter.effectiveMaxLevel(book, Enchantment.SHARPNESS));
        assertTrue(bookFilter.allowed(bookWithStored(book, 2)));
        assertFalse(bookFilter.allowed(bookWithStored(book, 3)));
        assertEquals(Enchantment.SHARPNESS.getMaxLevel(),
                bookFilter.effectiveMaxLevel(new ItemStack(Material.DIAMOND_SWORD), Enchantment.SHARPNESS));

        YamlConfiguration unbounded = new YamlConfiguration();
        unbounded.set("item-filter.enabled", true);
        unbounded.set("item-filter.overrides.ENCHANTED_BOOK.enchantments.max-levels.sharpness", 0);
        ItemFilter looseFilter = new ItemFilter(ItemFilterRules.parse(unbounded), null);
        int beyond = Enchantment.SHARPNESS.getMaxLevel() + 3;

        assertEquals(ItemFilter.UNBOUNDED_ENCHANT_LEVEL, looseFilter.effectiveMaxLevel(book, Enchantment.SHARPNESS));
        assertTrue(looseFilter.allowed(bookWithStored(book, beyond)));
    }

    @Test
    void potionViolationFailsIgnoringEnchantsAndFilterNullsInEnabledMode() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("item-filter.enabled", true);
        config.set("item-filter.potions.max-level", 1);
        ItemFilter filter = new ItemFilter(ItemFilterRules.parse(config), null);
        ItemStack potion = overLevelPotion();

        assertFalse(filter.allowed(potion));
        assertFalse(filter.allowedIgnoringEnchants(potion));
        assertNull(filter.filterItemStack(new ItemStack[]{potion})[0],
                "potion failures keep pre-split whole-item nulling in enabled mode");
    }

    @Test
    void potionViolationIgnoredWhenFilterDisabled() {
        ItemStack potion = overLevelPotion();
        ItemFilter filter = new ItemFilter(disabledSettings(), null);

        assertTrue(filter.allowed(potion), "potion dimension stays off when filter disabled and item is enchant-clean");
        assertTrue(filter.allowedIgnoringEnchants(potion));
        assertEquals(Material.POTION, filter.filterItemStack(new ItemStack[]{potion})[0].getType());
    }

    private static ItemStack overLevelPotion() {
        ItemStack potion = new ItemStack(Material.POTION);
        PotionMeta meta = (PotionMeta) potion.getItemMeta();
        meta.addCustomEffect(new PotionEffect(PotionEffectType.SPEED, 100, 1), true); // level 2 > cap 1
        potion.setItemMeta(meta);
        return potion;
    }

    private static ItemStack enchanted(ItemStack source, int level) {
        ItemStack item = source.clone();
        ItemMeta meta = item.getItemMeta();
        meta.addEnchant(Enchantment.SHARPNESS, level, true);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack bookWithStored(ItemStack source, int level) {
        ItemStack book = source.clone();
        ItemMeta meta = book.getItemMeta();
        ((EnchantmentStorageMeta) meta).addStoredEnchant(Enchantment.SHARPNESS, level, true);
        book.setItemMeta(meta);
        return book;
    }

    private static ItemFilterRules.Settings disabledSettings() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("item-filter.enabled", false);
        config.set("item-filter.enchantments.max-levels.sharpness", 1);
        return ItemFilterRules.parse(config);
    }

    private static CustomizeRules customize(boolean allowOver, boolean allowIncompatible) {
        MemoryConfiguration section = new MemoryConfiguration();
        section.set("enchantments.allow-over-levelled", allowOver);
        section.set("enchantments.allow-incompatible", allowIncompatible);
        return CustomizeRules.parse(section);
    }

    private static ItemStack unbreakable(ItemStack item) {
        ItemStack clone = item.clone();
        ItemMeta meta = clone.getItemMeta();
        meta.setUnbreakable(true);
        clone.setItemMeta(meta);
        return clone;
    }

    private static ItemStack bundleWith(ItemStack nested) {
        ItemStack bundle = new ItemStack(Material.BUNDLE);
        BundleMeta meta = (BundleMeta) bundle.getItemMeta();
        meta.setItems(List.of(nested));
        bundle.setItemMeta(meta);
        return bundle;
    }

    private static ItemStack shulkerWith(ItemStack nested) {
        ItemStack shulker = new ItemStack(Material.SHULKER_BOX);
        BlockStateMeta meta = (BlockStateMeta) shulker.getItemMeta();
        org.bukkit.block.Container container = (org.bukkit.block.Container) meta.getBlockState();
        ItemStack[] contents = new ItemStack[27];
        contents[0] = nested;
        container.getInventory().setContents(contents);
        meta.setBlockState(container);
        shulker.setItemMeta(meta);
        return shulker;
    }

    private static ItemStack[] shulkerContents(ItemStack shulker) {
        BlockStateMeta meta = (BlockStateMeta) shulker.getItemMeta();
        return ((org.bukkit.block.Container) meta.getBlockState()).getInventory().getContents();
    }

    /** Minimal mock enchantment (pattern from EnchantmentCatalogTest) with configurable applicability/conflicts. */
    private static Enchantment stubEnchant(String key, int maxLevel, boolean applicable, Set<String> conflictKeys) {
        return new Enchantment() {
            @Override public NamespacedKey getKey() { return NamespacedKey.fromString(key); }
            @Override public String getName() { return key; }
            @Override public int getMaxLevel() { return maxLevel; }
            @Override public int getStartLevel() { return 1; }
            @Override public EnchantmentTarget getItemTarget() { return EnchantmentTarget.ALL; }
            @Override public boolean isTreasure() { return false; }
            @Override public boolean isCursed() { return false; }
            @Override public boolean conflictsWith(Enchantment other) {
                return other != null && conflictKeys.contains(other.getKey().toString());
            }
            @Override public boolean canEnchantItem(ItemStack item) { return applicable; }
            @Override public Component displayName(int level) { return Component.text(key); }
            @Override public boolean isTradeable() { return false; }
            @Override public boolean isDiscoverable() { return false; }
            @Override public int getMinModifiedCost(int level) { return 0; }
            @Override public int getMaxModifiedCost(int level) { return 0; }
            @Override public int getAnvilCost() { return 0; }
            @Override public EnchantmentRarity getRarity() { return null; }
            @Override public float getDamageIncrease(int level, EntityCategory category) { return 0; }
            @Override public float getDamageIncrease(int level, EntityType type) { return 0; }
            @Override public Set<EquipmentSlotGroup> getActiveSlotGroups() { return Set.of(); }
            @Override public Component description() { return Component.text(key); }
            @Override public RegistryKeySet<ItemType> getSupportedItems() { throw new UnsupportedOperationException(); }
            @Override public RegistryKeySet<ItemType> getPrimaryItems() { throw new UnsupportedOperationException(); }
            @Override public int getWeight() { return 0; }
            @Override public RegistryKeySet<Enchantment> getExclusiveWith() { return null; }
            @Override public String getTranslationKey() { return key; }
            @Override public String translationKey() { return key; }
            @Override public boolean equals(Object other) {
                return other instanceof Enchantment e && e.getKey().equals(getKey());
            }
            @Override public int hashCode() { return getKey().hashCode(); }
        };
    }
}
