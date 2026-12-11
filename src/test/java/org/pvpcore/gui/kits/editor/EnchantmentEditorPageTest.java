package org.pvpcore.gui.kits.editor;

import com.github.stefvanschie.inventoryframework.gui.GuiItem;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.pvpcore.config.kits.CustomizeRules;
import org.pvpcore.config.kits.ItemFilterRules;
import org.pvpcore.features.kits.ItemFilter;
import org.pvpcore.features.kits.KitsContext;
import org.pvpcore.features.kits.cosmetics.CustomizeSession;
import org.pvpcore.features.kits.cosmetics.EnchantmentCatalog;
import org.pvpcore.gui.base.GuiLayouts;
import org.pvpcore.gui.kits.GUI;
import org.pvpcore.util.kits.Lang;
import org.pvpcore.util.kits.StyleManager;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Contract for the compact enchantment screen: paging, level cycling and safe staging. */
class EnchantmentEditorPageTest {
    private ServerMock server;
    private GUI gui;
    private Player viewer;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        viewer = server.addPlayer();
        gui = new GUI(MockBukkit.createMockPlugin(), null);
    }

    @AfterEach
    void tearDown() {
        GUI.shutdown();
        MockBukkit.unmock();
    }

    @Test
    void pageUsesSixRowsAndTwentySevenEntrySlots() throws Exception {
        EnchantmentEditorPage page = page(session(Material.DIAMOND_SWORD, 0), 0, 1);
        assertNotNull(page);
        assertEquals(GuiLayouts.COSMETIC_BROWSER_ROWS, page.rows());
        assertEquals(GuiLayouts.COSMETIC_BROWSER_SIZE, page.topSize());
        assertEquals(27, EnchantmentEditorPage.ENTRIES_PER_PAGE);
        assertEquals(27, EnchantmentEditorPage.entrySlots().size());
        assertEquals(9, EnchantmentEditorPage.entrySlots().getFirst());
        assertEquals(35, EnchantmentEditorPage.entrySlots().getLast());
    }

    @Test
    void leftClickCyclesOneToMaxAndStaysAtMax() {
        int max = Enchantment.SHARPNESS.getMaxLevel();
        assertTrue(max > 1, "the registry must expose a multi-level enchantment");
        assertEquals(1, EnchantmentEditorPage.nextLevel(0, max));
        assertEquals(2, EnchantmentEditorPage.nextLevel(1, max));
        assertEquals(max, EnchantmentEditorPage.nextLevel(max, max));
    }

    @Test
    void requestedLevelIsReadFromTheDraftAtClickTime() {
        ItemStack draft = new ItemStack(Material.DIAMOND_SWORD);
        int max = Enchantment.SHARPNESS.getMaxLevel();
        assertEquals(1, EnchantmentEditorPage.requestedLevel(draft, Enchantment.SHARPNESS, ClickType.LEFT, max));

        draft.addEnchantment(Enchantment.SHARPNESS, 2);
        assertEquals(EnchantmentEditorPage.nextLevel(2, max),
                EnchantmentEditorPage.requestedLevel(draft, Enchantment.SHARPNESS, ClickType.LEFT, max));
        assertEquals(0, EnchantmentEditorPage.requestedLevel(draft, Enchantment.SHARPNESS, ClickType.RIGHT, max));
    }

    @Test
    void previewCloneStripsHintsAndLeavesTheDraftUntouched() {
        ItemStack draft = new ItemStack(Material.DIAMOND_SWORD);
        ItemMeta meta = draft.getItemMeta();
        meta.lore(List.of(Component.text("kept lore")));
        draft.setItemMeta(meta);

        ItemStack hinted = draft.clone();
        EditorHintLore.apply(hinted);
        assertTrue(EditorHintLore.has(hinted));

        ItemStack preview = EnchantmentEditorPage.preview(hinted);
        assertNotNull(preview);
        assertFalse(EditorHintLore.has(preview));
        assertEquals(1, preview.getItemMeta().lore().size());
        assertEquals("kept lore", net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                .plainText().serialize(preview.getItemMeta().lore().getFirst()));
        assertTrue(EditorHintLore.has(hinted), "the draft is never stripped in place");
        assertNull(EnchantmentEditorPage.preview(null));
        assertNull(EnchantmentEditorPage.preview(new ItemStack(Material.AIR)));
    }

    @Test
    void pagerIsHiddenForEmptyAndSinglePageCatalogs() {
        assertFalse(EnchantmentEditorPage.showsPager(0));
        assertFalse(EnchantmentEditorPage.showsPager(27));
        assertTrue(EnchantmentEditorPage.showsPager(28));

        assertTrue(EnchantmentEditorPage.pageSlice(List.of(), 0).isEmpty());
        var entries = EnchantmentCatalog.entries();
        assertEquals(Math.min(27, entries.size()), EnchantmentEditorPage.pageSlice(entries, 0).size());
        assertEquals(Math.max(0, Math.min(27, entries.size() - 27)),
                EnchantmentEditorPage.pageSlice(entries, 1).size());
    }

    @Test
    void conflictBadgeMirrorsPolicyInsteadOfTheApiAlone() {
        assertEquals(EnchantmentEditorPage.Status.AVAILABLE, EnchantmentEditorPage.status(false, false, true));
        assertEquals(EnchantmentEditorPage.Status.CONFLICT_ALLOWED, EnchantmentEditorPage.status(true, true, true));
        assertEquals(EnchantmentEditorPage.Status.CONFLICT_BLOCKED, EnchantmentEditorPage.status(true, false, true));
        assertEquals(EnchantmentEditorPage.Status.AVAILABLE, EnchantmentEditorPage.status(true, false, false));
    }

    @Test
    void bookTargetsSkipCanEnchantButStillDetectStoredConflicts() {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addEnchantment(Enchantment.SHARPNESS, 1);
        assertTrue(EnchantmentEditorPage.apiConflict(sword, Enchantment.SMITE));
        assertFalse(EnchantmentEditorPage.apiConflict(new ItemStack(Material.DIAMOND_SWORD), Enchantment.SMITE));

        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();
        ((EnchantmentStorageMeta) meta).addStoredEnchant(Enchantment.SHARPNESS, 1, true);
        book.setItemMeta(meta);
        assertTrue(EnchantmentEditorPage.apiConflict(book, Enchantment.SMITE));
        assertTrue(EnchantmentEditorPage.canEnchant(book, Enchantment.SHARPNESS),
                "stored enchants skip canEnchantItem just like ItemFilter");
    }

    @Test
    void cancelRestoresTheEntrySnapshotForBothInitialStagedStates() {
        CustomizeSession unstaged = session(Material.DIAMOND_SWORD, 3);
        unstaged.selectTarget(3);
        ItemStack original = unstaged.target();
        unstaged.stageTarget(new ItemStack(Material.IRON_SWORD));
        EnchantmentEditorPage.restoreOnCancel(unstaged, original, false);
        assertFalse(unstaged.isStaged(3));
        assertEquals(Material.DIAMOND_SWORD, unstaged.target().getType());

        CustomizeSession staged = session(Material.DIAMOND_SWORD, 3);
        staged.selectTarget(3);
        ItemStack entrySnapshot = new ItemStack(Material.IRON_SWORD);
        entrySnapshot.addEnchantment(Enchantment.UNBREAKING, 1);
        staged.stageTarget(entrySnapshot);
        staged.stageTarget(new ItemStack(Material.DIAMOND_SWORD));
        EnchantmentEditorPage.restoreOnCancel(staged, entrySnapshot, true);
        assertTrue(staged.isStaged(3), "Cancel restores the entry's staged snapshot");
        assertEquals(Material.IRON_SWORD, staged.target().getType());
        assertEquals(1, staged.target().getEnchantmentLevel(Enchantment.UNBREAKING));
    }

    @Test
    void unboundedPolicyOffersAndAcceptsLevelsBeyondVanilla() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.set("item-filter.enabled", true);
        config.set("item-filter.enchantments.allow-over-levelled", true);
        ItemFilter filter = filter(config);
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        int beyond = Enchantment.SHARPNESS.getMaxLevel() + 2;
        int ceiling = filter.effectiveMaxLevel(sword, Enchantment.SHARPNESS);

        assertEquals(ItemFilter.UNBOUNDED_ENCHANT_LEVEL, ceiling);
        assertEquals(beyond, EnchantmentEditorPage.nextLevel(beyond - 1, ceiling));
        assertEquals("∞", EnchantmentEditorPage.maxLabel(ceiling));

        CustomizeSession session = session(Material.DIAMOND_SWORD, 3);
        session.selectTarget(3);
        ItemStack candidate = sword.clone();
        ItemMeta meta = candidate.getItemMeta();
        meta.addEnchant(Enchantment.SHARPNESS, beyond, true);
        candidate.setItemMeta(meta);
        assertTrue(EnchantmentEditorPage.stageIfAllowed(session, candidate, filter::allowed));
        assertEquals(beyond, session.target().getEnchantmentLevel(Enchantment.SHARPNESS));
    }

    @Test
    void paintedSlotsAndReadOnlyPreviewMatchTheContract() throws Exception {
        var injected = EnchantmentCatalog.entries().subList(0, 28).stream()
                .map(EnchantmentCatalog.Entry::enchantment).toList();
        // A book draft shows every entry (stored enchants skip canEnchantItem), so the
        // 28 injected entries fill two pages regardless of the visible-set filter.
        EnchantmentEditorPage page = new EnchantmentEditorPage(gui, viewer,
                session(Material.ENCHANTED_BOOK, 3), 3, 3, new EnchantmentCatalog(injected));
        page.paintForTest();

        Map<Integer, GuiItem> content = page.paintedContent();
        for (int slot = 9; slot <= 35; slot++) {
            assertTrue(content.containsKey(slot), "entry slot " + slot);
        }
        for (int slot = 36; slot <= 38; slot++) {
            assertTrue(content.containsKey(slot), "card slot " + slot);
        }
        Map<Integer, GuiItem> firstChrome = page.paintedChrome();
        for (int slot : List.of(45, 49, 52, 53)) {
            assertTrue(firstChrome.containsKey(slot), "first-page nav slot " + slot);
        }
        page.pageForTest(1);
        page.paintForTest();
        Map<Integer, GuiItem> secondChrome = page.paintedChrome();
        for (int slot : List.of(45, 49, 52, 53)) {
            assertTrue(secondChrome.containsKey(slot), "second-page nav slot " + slot);
        }
        assertDoesNotThrow(() -> content.get(36).callAction(null), "preview has no click handler");
    }

    @Test
    void backPathKeepsStagedEdits() throws Exception {
        CustomizeSession session = session(Material.DIAMOND_SWORD, 3);
        session.selectTarget(3);
        ItemStack staged = new ItemStack(Material.IRON_SWORD);
        staged.addEnchantment(Enchantment.UNBREAKING, 1);
        session.stageTarget(staged);

        EnchantmentEditorPage page = page(session, 3, 3);
        page.back(viewer);

        assertTrue(session.isStaged(3));
        assertEquals(Material.IRON_SWORD, session.target().getType());
        assertEquals(1, session.target().getEnchantmentLevel(Enchantment.UNBREAKING));
    }

    @Test
    void backStagesDraftEditsLikeApply() throws Exception {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addEnchantment(Enchantment.FIRE_ASPECT, 2);
        ItemStack[] kit = new ItemStack[41];
        kit[3] = sword;
        CustomizeSession session = new CustomizeSession(kit);

        EnchantmentEditorPage page = page(session, 3, 3);
        Field draft = EnchantmentEditorPage.class.getDeclaredField("draft");
        draft.setAccessible(true);
        draft.set(page, EnchantmentEditorPage.withLevel(session.target(), Enchantment.FIRE_ASPECT, 3));
        // The null-kits harness makes the validator fail closed; allow this draft explicitly.
        Field validator = EnchantmentEditorPage.class.getDeclaredField("validator");
        validator.setAccessible(true);
        validator.set(page, (Predicate<ItemStack>) item -> true);

        page.back(viewer);

        assertTrue(session.isStaged(3), "Back must stage draft edits like Trim/Apply");
        assertEquals(3, session.target().getEnchantmentLevel(Enchantment.FIRE_ASPECT));
        assertEquals(3, session.working()[3].getEnchantmentLevel(Enchantment.FIRE_ASPECT));
    }

    @Test
    void backWithoutDraftChangesStaysUnstaged() throws Exception {
        CustomizeSession session = session(Material.DIAMOND_SWORD, 3);
        EnchantmentEditorPage page = page(session, 3, 3);

        page.back(viewer);

        assertFalse(session.isStaged(3), "a no-op Back must not flip the staged flag");
    }

    @Test
    void titleRendersTheKitSlotInsteadOfThePlaceholder() throws Exception {
        GUI loaded = new GUI(MockBukkit.createMockPlugin(), contextWithMessages());
        Constructor<EnchantmentEditorPage> constructor = EnchantmentEditorPage.class.getDeclaredConstructor(
                GUI.class, Player.class, CustomizeSession.class, int.class, int.class);
        constructor.setAccessible(true);
        EnchantmentEditorPage page = constructor.newInstance(loaded, viewer, session(Material.DIAMOND_SWORD, 3), 3, 3);

        String title = page.title();
        assertTrue(title.contains("Kit 3"), title);
        assertFalse(title.contains("{slot}"), title);
    }

    /** Minimal context carrying the real message template, without loading the final plugin class. */
    private static KitsContext contextWithMessages() throws Exception {
        KitsContext context = (KitsContext) allocate(KitsContext.class);
        YamlConfiguration messages = new YamlConfiguration();
        messages.set("pvpcore.gui.enchant-title", "<dark_aqua>Enchant Item - Kit {slot}</dark_aqua>");
        Constructor<Lang> langConstructor = Lang.class.getDeclaredConstructor(YamlConfiguration.class);
        langConstructor.setAccessible(true);
        Lang lang = langConstructor.newInstance(messages);
        context.setConfig(new YamlConfiguration());
        context.setLang(lang);
        context.setStyleManager(new StyleManager(context));
        return context;
    }

    private static ItemFilter filter(YamlConfiguration config) throws Exception {
        Constructor<ItemFilter> constructor = ItemFilter.class.getDeclaredConstructor(
                ItemFilterRules.Settings.class, Plugin.class);
        constructor.setAccessible(true);
        return constructor.newInstance(ItemFilterRules.parse(config), null);
    }

    private static Object allocate(Class<?> type) throws Exception {
        Field field = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        field.setAccessible(true);
        Object unsafe = field.get(null);
        Method method = unsafe.getClass().getMethod("allocateInstance", Class.class);
        return method.invoke(unsafe, type);
    }

    @Test
    void levelEditsPreserveUnrelatedEnchantmentsAndTheOriginal() {
        ItemStack sword = enchantedSword();
        ItemStack removed = EnchantmentEditorPage.withLevel(sword, Enchantment.SHARPNESS, 0);
        assertEquals(0, removed.getEnchantmentLevel(Enchantment.SHARPNESS));
        assertEquals(1, removed.getEnchantmentLevel(Enchantment.UNBREAKING));
        assertEquals(1, sword.getEnchantmentLevel(Enchantment.SHARPNESS), "the source item is never mutated");

        ItemStack bumped = EnchantmentEditorPage.withLevel(sword, Enchantment.SHARPNESS, 2);
        assertEquals(2, bumped.getEnchantmentLevel(Enchantment.SHARPNESS));
        assertEquals(1, bumped.getEnchantmentLevel(Enchantment.UNBREAKING));
    }

    @Test
    void invalidCandidateIsNeverStaged() {
        CustomizeSession session = session(Material.DIAMOND_SWORD, 3);
        session.selectTarget(3);
        ItemStack candidate = new ItemStack(Material.DIAMOND_SWORD);
        candidate.addEnchantment(Enchantment.SHARPNESS, 1);

        Predicate<ItemStack> rejectAll = item -> false;
        assertFalse(EnchantmentEditorPage.stageIfAllowed(session, candidate, rejectAll));
        assertFalse(session.isStaged(3), "a rejected item must not reach the session");

        assertTrue(EnchantmentEditorPage.stageIfAllowed(session, candidate, item -> true));
        assertTrue(session.isStaged(3));
        assertEquals(1, session.target().getEnchantmentLevel(Enchantment.SHARPNESS));
    }

    @Test
    void nullCandidatesAreRejectedBeforeStaging() {
        CustomizeSession session = session(Material.DIAMOND_SWORD, 3);
        session.selectTarget(3);
        assertFalse(EnchantmentEditorPage.stageIfAllowed(session, null, item -> true));
        assertFalse(EnchantmentEditorPage.stageIfAllowed(session, new ItemStack(Material.AIR), item -> true));
        assertFalse(session.isStaged(3));
    }

    private static ItemFilter disabledRestrictedFilter() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.set("item-filter.enabled", false);
        return filter(config); // 2-arg seam: customize defaults false/false
    }

    private static ItemStack withEnchant(ItemStack source, Enchantment enchantment, int level) {
        ItemStack item = source.clone();
        ItemMeta meta = item.getItemMeta();
        meta.addEnchant(enchantment, level, true);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack legacySword() {
        ItemStack sword = withEnchant(new ItemStack(Material.DIAMOND_SWORD), Enchantment.SHARPNESS, 9);
        return withEnchant(sword, Enchantment.SMITE, 1);
    }

    @Test
    void grandfatherAllowsUnrelatedRemovalAndLoweringRejectsRaiseAndNewConflict() throws Exception {
        ItemFilter filter = disabledRestrictedFilter();
        ItemStack entry = legacySword();
        assertFalse(filter.allowed(entry), "precondition: legacy sword is illegal under default policy");

        ItemStack unrelated = EnchantmentEditorPage.withLevel(entry, Enchantment.UNBREAKING, 1);
        assertTrue(EnchantmentEditorPage.grandfatherAllows(filter, entry, unrelated), "unrelated valid add");

        assertTrue(EnchantmentEditorPage.grandfatherAllows(filter, entry,
                EnchantmentEditorPage.withLevel(entry, Enchantment.SHARPNESS, 0)), "removal");
        assertTrue(EnchantmentEditorPage.grandfatherAllows(filter, entry,
                EnchantmentEditorPage.withLevel(entry, Enchantment.SHARPNESS,
                        Enchantment.SHARPNESS.getMaxLevel())), "left-click clamp-down to vanilla max");

        assertFalse(EnchantmentEditorPage.grandfatherAllows(filter, entry,
                EnchantmentEditorPage.withLevel(entry, Enchantment.SHARPNESS, 10)), "raising a violator");
        assertFalse(EnchantmentEditorPage.grandfatherAllows(filter, entry,
                EnchantmentEditorPage.withLevel(entry, Enchantment.BANE_OF_ARTHROPODS, 1)), "new conflicting enchant");

        assertFalse(EnchantmentEditorPage.grandfatherAllows(null, entry, entry.clone()), "null filter fails closed");
        assertFalse(EnchantmentEditorPage.grandfatherAllows(filter, null, entry.clone()),
                "null entry snapshot means strict allowed only");

        // Unchanged keeping stages via Apply/Back path (stageIfAllowed with the grandfather predicate).
        CustomizeSession session = session(Material.DIAMOND_SWORD, 3);
        session.selectTarget(3);
        assertTrue(EnchantmentEditorPage.stageIfAllowed(session, entry.clone(),
                item -> EnchantmentEditorPage.grandfatherAllows(filter, entry, item)),
                "unchanged Apply/Back staging");
        assertFalse(EnchantmentEditorPage.stageIfAllowed(session,
                EnchantmentEditorPage.withLevel(entry, Enchantment.SHARPNESS, 10),
                item -> EnchantmentEditorPage.grandfatherAllows(filter, entry, item)),
                "raised candidate must not stage");
    }

    @Test
    void grandfatherNonApplicableOnStickIsRemovalOnly() throws Exception {
        ItemFilter filter = disabledRestrictedFilter();
        ItemStack stick = new ItemStack(Material.STICK);
        assertFalse(Enchantment.SHARPNESS.canEnchantItem(stick), "precondition: SHARPNESS not applicable to stick");
        ItemStack entry = withEnchant(stick, Enchantment.SHARPNESS, 9);

        assertFalse(EnchantmentEditorPage.grandfatherAllows(filter, entry,
                EnchantmentEditorPage.withLevel(entry, Enchantment.SHARPNESS,
                        Enchantment.SHARPNESS.getMaxLevel())),
                "left-click clamp-and-keep of a non-applicable enchant is rejected");
        assertTrue(EnchantmentEditorPage.grandfatherAllows(filter, entry,
                EnchantmentEditorPage.withLevel(entry, Enchantment.SHARPNESS, 0)), "right-click removal");
        assertTrue(EnchantmentEditorPage.grandfatherAllows(filter, entry, entry.clone()),
                "unchanged keeping incl. non-applicable allowed");
    }

    @Test
    void badgeShowsConflictBlockedUnderDisabledRestrictedFilter() throws Exception {
        ItemStack[] kit = new ItemStack[41];
        kit[3] = legacySword();
        CustomizeSession session = new CustomizeSession(kit);
        EnchantmentEditorPage page = new EnchantmentEditorPage(gui, viewer, session, 3, 3,
                new EnchantmentCatalog(List.of(Enchantment.SHARPNESS, Enchantment.SMITE)));
        Field filterField = EnchantmentEditorPage.class.getDeclaredField("filter");
        filterField.setAccessible(true);
        filterField.set(page, disabledRestrictedFilter());

        page.paintForTest();
        ItemStack icon = page.paintedContent().get(GuiLayouts.COSMETIC_BROWSER_ENTRY_FIRST).getItem();
        String lore = icon.getItemMeta().lore().stream()
                .map(c -> net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(c))
                .reduce("", (a, b) -> a + " " + b);
        assertTrue(lore.contains("Incompatible with this item"), lore);
    }

    @Test
    void grandfatherUnrestrictedPolicyAcceptsOverLevelledAndConflicting() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.set("item-filter.enabled", true);
        config.set("item-filter.enchantments.allow-over-levelled", true);
        config.set("item-filter.enchantments.allow-incompatible", true);
        ItemFilter filter = filter(config);
        ItemStack entry = new ItemStack(Material.DIAMOND_SWORD);
        ItemStack candidate = legacySword();

        assertEquals(ItemFilter.UNBOUNDED_ENCHANT_LEVEL, filter.effectiveMaxLevel(entry, Enchantment.SHARPNESS));
        assertTrue(EnchantmentEditorPage.grandfatherAllows(filter, entry, candidate));
    }

    // ------------------------------------------------------------ visibleEntries (Task 3)

    private static boolean has(List<EnchantmentCatalog.Entry> visible, Enchantment enchantment) {
        return visible.stream().anyMatch(e -> e.enchantment().equals(enchantment));
    }

    private static ItemFilter filterWithFallback(boolean allowIncompatible) throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.set("item-filter.enabled", false);
        MemoryConfiguration customizeSection = new MemoryConfiguration();
        customizeSection.set("enchantments.allow-incompatible", allowIncompatible);
        Constructor<ItemFilter> constructor = ItemFilter.class.getDeclaredConstructor(
                ItemFilterRules.Settings.class, Plugin.class, CustomizeRules.class);
        constructor.setAccessible(true);
        return constructor.newInstance(ItemFilterRules.parse(config), null,
                CustomizeRules.parse(customizeSection));
    }

    @Test
    void visibleEntriesHidesNonApplicableOnPlainSword() {
        var visible = EnchantmentEditorPage.visibleEntries(EnchantmentCatalog.entries(),
                new ItemStack(Material.DIAMOND_SWORD), null);
        assertTrue(has(visible, Enchantment.SHARPNESS));
        assertFalse(has(visible, Enchantment.PROTECTION));
    }

    @Test
    void visibleEntriesHidesConflictsAndRestoresThemOnRemoval() {
        ItemStack sword = withEnchant(new ItemStack(Material.DIAMOND_SWORD), Enchantment.SHARPNESS, 1);
        assertFalse(has(EnchantmentEditorPage.visibleEntries(EnchantmentCatalog.entries(), sword, null),
                Enchantment.SMITE), "conflicting enchant hidden while Sharpness is on the draft");

        ItemStack removed = EnchantmentEditorPage.withLevel(sword, Enchantment.SHARPNESS, 0);
        assertNotNull(removed);
        assertTrue(has(EnchantmentEditorPage.visibleEntries(EnchantmentCatalog.entries(), removed, null),
                Enchantment.SMITE), "conflict returns once Sharpness is removed");
    }

    @Test
    void visibleEntriesKeepsGrandfatheredOnItemEnchants() {
        ItemStack sword = withEnchant(new ItemStack(Material.DIAMOND_SWORD), Enchantment.PROTECTION, 1);
        assertTrue(has(EnchantmentEditorPage.visibleEntries(EnchantmentCatalog.entries(), sword, null),
                Enchantment.PROTECTION), "on-item grandfathered enchant stays visible");
    }

    @Test
    void visibleEntriesNullContracts() {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        assertFalse(has(EnchantmentEditorPage.visibleEntries(EnchantmentCatalog.entries(), sword, null),
                Enchantment.PROTECTION), "null filter is strict");
        assertTrue(EnchantmentEditorPage.visibleEntries(EnchantmentCatalog.entries(), null, null).isEmpty());
        assertTrue(EnchantmentEditorPage.visibleEntries(
                EnchantmentCatalog.entries(), new ItemStack(Material.AIR), null).isEmpty());
    }

    @Test
    void visibleEntriesBookShowsStoredEnchants() {
        var visible = EnchantmentEditorPage.visibleEntries(EnchantmentCatalog.entries(),
                new ItemStack(Material.ENCHANTED_BOOK), null);
        assertTrue(has(visible, Enchantment.PROTECTION),
                "stored enchants skip canEnchantItem, so Protection is visible on a book");
    }

    @Test
    void visibleEntriesAreGroupedByCategoryThenLabel() {
        var visible = EnchantmentEditorPage.visibleEntries(EnchantmentCatalog.entries(),
                new ItemStack(Material.ENCHANTED_BOOK), null);
        for (int i = 1; i < visible.size(); i++) {
            var prev = visible.get(i - 1);
            var curr = visible.get(i);
            int byCategory = String.CASE_INSENSITIVE_ORDER.compare(prev.category(), curr.category());
            assertTrue(byCategory <= 0, "categories non-decreasing: " + prev.category() + " -> " + curr.category());
            if (byCategory == 0) {
                int byLabel = String.CASE_INSENSITIVE_ORDER.compare(
                        EnchantmentCatalog.plain(prev.label()), EnchantmentCatalog.plain(curr.label()));
                assertTrue(byLabel <= 0, "labels alphabetical within category: "
                        + EnchantmentCatalog.plain(prev.label()) + " -> " + EnchantmentCatalog.plain(curr.label()));
                if (byLabel == 0) {
                    assertTrue(prev.key().compareTo(curr.key()) <= 0, "key tie-break");
                }
            }
        }
    }

    @Test
    void visibleEntriesUsesResolvedAllowIncompatiblePolicy() throws Exception {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        assertFalse(has(EnchantmentEditorPage.visibleEntries(EnchantmentCatalog.entries(), sword,
                filterWithFallback(false)), Enchantment.PROTECTION),
                "item-filter disabled + fallback false is strict");
        assertTrue(has(EnchantmentEditorPage.visibleEntries(EnchantmentCatalog.entries(), sword,
                filterWithFallback(true)), Enchantment.PROTECTION),
                "item-filter disabled + fallback true shows everything");
    }

    @Test
    void cappedLinesCapsAtEightPlusMoreLine() {
        List<Component> twelve = new java.util.ArrayList<>();
        for (int i = 0; i < 12; i++) twelve.add(Component.text("line " + i));
        List<Component> capped = EnchantmentEditorPage.cappedLines(twelve);
        assertEquals(9, capped.size());
        assertEquals("+4 more", net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                .plainText().serialize(capped.getLast()));

        List<Component> eight = twelve.subList(0, 8);
        assertEquals(eight, EnchantmentEditorPage.cappedLines(eight));
    }

    private static ItemStack enchantedSword() {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addEnchantment(Enchantment.SHARPNESS, 1);
        sword.addEnchantment(Enchantment.UNBREAKING, 1);
        return sword;
    }

    private static CustomizeSession session(Material material, int slot) {
        ItemStack[] kit = new ItemStack[41];
        kit[slot] = new ItemStack(material);
        return new CustomizeSession(kit);
    }

    private EnchantmentEditorPage page(CustomizeSession session, int slot, int kitSlot) throws Exception {
        Constructor<EnchantmentEditorPage> constructor = EnchantmentEditorPage.class.getDeclaredConstructor(
                GUI.class, Player.class, CustomizeSession.class, int.class, int.class);
        constructor.setAccessible(true);
        return constructor.newInstance(gui, viewer, session, slot, kitSlot);
    }
}
