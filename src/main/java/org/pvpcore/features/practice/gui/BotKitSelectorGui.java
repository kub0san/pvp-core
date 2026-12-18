package org.pvpcore.features.practice.gui;

import com.github.stefvanschie.inventoryframework.pane.StaticPane;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.pvpcore.features.kits.KitManager;
import org.pvpcore.features.kits.KitsContext;
import org.pvpcore.features.practice.PracticeModule;
import org.pvpcore.features.practice.model.PracticeSession;
import org.pvpcore.gui.base.GuiDock;
import org.pvpcore.gui.base.GuiFrame;
import org.pvpcore.gui.base.GuiPager;
import org.pvpcore.gui.base.GuiScreen;
import org.pvpcore.gui.base.GuiSession;
import org.pvpcore.gui.base.GuiTheme;
import org.pvpcore.util.kits.SoundManager;

import java.util.List;

/** Paginated personal/public kit picker that applies a kit to the practice bot. */
public final class BotKitSelectorGui extends GuiScreen {

    private static final int PER_PAGE = 45;

    private final PracticeModule module;
    private final int page;
    private final boolean publicMode;

    public BotKitSelectorGui(GuiSession session, Player player, PracticeModule module,
                             int page, boolean publicMode) {
        super(session, player, 6, GuiFrame.Density.BORDER, "pvpcore.practice.use", null);
        this.module = module;
        this.page = page;
        this.publicMode = publicMode;
    }

    public static void open(PracticeModule module, Player player) {
        PracticeSession session = module.manager() == null ? null
                : module.manager().session(player.getUniqueId());
        if (session == null) {
            module.messages().notReady(player);
            return;
        }
        new BotKitSelectorGui(kitsSession(module), player, module, 0, false).show();
    }

    /** Kits-backed session so the selector can read the public kit seam. */
    private static GuiSession kitsSession(PracticeModule module) {
        return new GuiSession() {
            @Override
            public org.bukkit.plugin.Plugin plugin() {
                return module.plugin();
            }

            @Override
            public KitsContext kits() {
                return module.plugin().kitsContext();
            }
        };
    }

    @Override
    protected String title() {
        return publicMode ? "Load kit - public" : "Load kit - personal";
    }

    private List<PracticeKitSource.KitEntry> entries() {
        KitManager kits = kitManager();
        if (kits == null) {
            return List.of();
        }
        if (publicMode) {
            return PracticeKitSource.publicKits(kits);
        }
        int maxSlots = PracticeKitSource.maxSlots(maxSlotsConfig());
        return PracticeKitSource.personal(kits, player.getUniqueId(), maxSlots);
    }

    private KitManager kitManager() {
        KitsContext context = session.kits();
        return context == null ? null : context.kitManager();
    }

    private org.pvpcore.config.kits.KitsSettings maxSlotsConfig() {
        KitsContext context = session.kits();
        return context == null ? null : context.settings();
    }

    @Override
    protected void renderContent(StaticPane content) {
        List<PracticeKitSource.KitEntry> entries = entries();
        GuiPager pager = GuiPager.of(page, entries.size(), PER_PAGE);
        int index = 0;
        for (PracticeKitSource.KitEntry entry : pager.slice(entries)) {
            int col = index % 9;
            int row = index / 9;
            index++;
            ItemStack icon = GuiTheme.named(publicMode ? Material.ENDER_EYE : Material.CHEST,
                    GuiTheme.AQUA + "<bold>" + entry.label() + "</bold>",
                    GuiTheme.value("Id", entry.id()),
                    entry.available()
                            ? GuiTheme.hint("Click", "apply")
                            : GuiTheme.value("Unavailable", entry.state().name()));
            content.addItem(GuiScreen.wrap(session.plugin(), icon, (p, e) -> {
                if (!entry.available()) {
                    return; // unloaded/loading/missing/failed: never clear the bot kit
                }
                SoundManager.playClick(p);
                apply(entry);
                PracticeMainGui.open(module, p);
            }, player), col, row);
        }
    }

    private void apply(PracticeKitSource.KitEntry entry) {
        PracticeSession session = module.manager().session(player.getUniqueId());
        if (session == null || entry == null || !entry.available()) {
            return; // keep the previous kit when the selected one has no contents
        }
        session.settings().setKitContents(entry.contents(), entry.label());
        if (session.bot() != null && session.bot().entity() != null) {
            session.bot().applyKit(session.settings().kitContents());
        }
        module.messages().kitApplied(player, entry.label());
    }

    @Override
    protected void renderChrome(StaticPane chrome) {
        List<PracticeKitSource.KitEntry> entries = entries();
        GuiPager pager = GuiPager.of(page, entries.size(), PER_PAGE);
        GuiDock.of(this)
                .back((p, e) -> {
                    SoundManager.playClick(p);
                    PracticeMainGui.open(module, p);
                })
                .pager(pager, target -> {
                    new BotKitSelectorGui(session, player, module, target, publicMode).show();
                })
                .action(8, GuiTheme.named(publicMode ? Material.CHEST : Material.ENDER_EYE,
                                GuiTheme.GOLD + "<bold>" + (publicMode ? "Personal kits" : "Public kits"),
                                GuiTheme.hint("Click", "switch")),
                        (p, e) -> {
                            SoundManager.playClick(p);
                            new BotKitSelectorGui(session, player, module, 0, !publicMode).show();
                        })
                .applyTo(chrome);
    }
}
