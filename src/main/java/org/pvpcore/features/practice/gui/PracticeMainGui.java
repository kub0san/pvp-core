package org.pvpcore.features.practice.gui;

import com.github.stefvanschie.inventoryframework.pane.StaticPane;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.pvpcore.features.practice.PracticeManager;
import org.pvpcore.features.practice.PracticeMode;
import org.pvpcore.features.practice.PracticeModule;
import org.pvpcore.features.practice.model.PracticeSession;
import org.pvpcore.features.practice.model.BotHand;
import org.pvpcore.features.practice.model.BotSettings;
import org.pvpcore.features.practice.model.RegearMode;
import org.pvpcore.gui.base.GuiClick;
import org.pvpcore.gui.base.GuiDock;
import org.pvpcore.gui.base.GuiFrame;
import org.pvpcore.gui.base.GuiScreen;
import org.pvpcore.gui.base.GuiSession;
import org.pvpcore.gui.base.GuiTheme;
import org.pvpcore.util.kits.SoundManager;

/** Main /practice screen: bot controls, settings and arena controls. */
public final class PracticeMainGui extends GuiScreen {

    private static final int[] PING_STEPS = {0, 25, 50, 70, 100, 150};
    private static final double[] COOLDOWN_STEPS = {0, 5, 10};

    private final PracticeModule module;

    public PracticeMainGui(GuiSession session, Player player, PracticeModule module) {
        super(session, player, 6, GuiFrame.Density.BORDER, "pvpcore.practice.use", null);
        this.module = module;
    }

    public static void open(PracticeModule module, Player player) {
        new PracticeMainGui(GuiSession.ofPlugin(module.plugin()), player, module).show();
    }

    @Override
    protected String title() {
        return "Practice";
    }

    @Override
    protected void renderContent(StaticPane content) {
        // Resolve per render: a GUI opened before /pvpcore reload must not keep
        // driving the dead manager (and allocating overlapping arena slots).
        PracticeManager manager = module.manager();
        if (manager == null) {
            return;
        }
        PracticeSession session = manager.session(player.getUniqueId());
        BotSettings settings = session == null ? null : session.settings();

        boolean hasBot = session != null && session.bot() != null;
        place(content, 2, 1, button(hasBot ? Material.BARRIER : Material.ARMOR_STAND,
                        (hasBot ? GuiTheme.RED : GuiTheme.GREEN) + "<bold>"
                                + (hasBot ? "Despawn bot" : "Summon bot"),
                        GuiTheme.hint("Click", hasBot ? "despawn" : "summon")),
                (p, e) -> {
                    if (hasBot) {
                        manager.despawn(p);
                    } else {
                        manager.summon(p);
                    }
                    refresh();
                });

        place(content, 4, 1, button(Material.CHEST, GuiTheme.AQUA + "<bold>Edit bot inventory</bold>",
                        GuiTheme.hint("Click", "edit")),
                (p, e) -> BotInventoryEditorGui.open(module, p));

        place(content, 6, 1, button(Material.BOOK, GuiTheme.AQUA + "<bold>Load kit</bold>",
                        GuiTheme.hint("Click", "browse")),
                (p, e) -> BotKitSelectorGui.open(module, p));

        if (settings != null) {
            place(content, 2, 2, toggle("Gravity", Material.ELYTRA, settings.isGravityEnabled()),
                    (p, e) -> {
                        settings.setGravityEnabled(!settings.isGravityEnabled());
                        refresh();
                    });
            place(content, 4, 2, toggle("Invulnerable", Material.NETHERITE_CHESTPLATE, settings.isInvulnerable()),
                    (p, e) -> {
                        settings.setInvulnerable(!settings.isInvulnerable());
                        refresh();
                    });
            place(content, 1, 3, button(Material.FEATHER, GuiTheme.TEXT + "<bold>Ping</bold>",
                            GuiTheme.value("Now", settings.getPingMs() + " ms"),
                            GuiTheme.hint("Click", "next value")),
                    (p, e) -> {
                        settings.setPingMs(next(PING_STEPS, settings.getPingMs()));
                        refresh();
                    });
            place(content, 2, 3, toggle("Auto totem", Material.TOTEM_OF_UNDYING, settings.isAutoTotem()),
                    (p, e) -> {
                        settings.setAutoTotem(!settings.isAutoTotem());
                        refresh();
                    });
            place(content, 3, 3, toggle("Auto shield", Material.SHIELD, settings.isAutoShield()),
                    (p, e) -> {
                        settings.setAutoShield(!settings.isAutoShield());
                        refresh();
                    });
            place(content, 4, 3, button(Material.CLOCK, GuiTheme.TEXT + "<bold>Shield disable cooldown (vanilla 5s)</bold>",
                            GuiTheme.value("Now", formatSeconds(settings.getShieldCooldownSeconds())),
                            GuiTheme.hint("Click", "next value")),
                    (p, e) -> {
                        settings.setShieldCooldownSeconds(next(COOLDOWN_STEPS, settings.getShieldCooldownSeconds()));
                        refresh();
                    });
            place(content, 5, 3, button(Material.ANVIL, GuiTheme.TEXT + "<bold>Regear</bold>",
                            GuiTheme.value("Mode", settings.getRegearMode().name()),
                            GuiTheme.hint("Click", "next mode")),
                    (p, e) -> {
                        settings.setRegearMode(nextRegear(settings.getRegearMode()));
                        refresh();
                    });
            place(content, 6, 3, toggle("Knockback", Material.IRON_SWORD, settings.isKnockbackEnabled()),
                    (p, e) -> {
                        settings.setKnockbackEnabled(!settings.isKnockbackEnabled());
                        refresh();
                    });
            place(content, 7, 3, toggle("Natural regen", Material.GOLDEN_APPLE, settings.isNaturalRegen()),
                    (p, e) -> {
                        settings.setNaturalRegen(!settings.isNaturalRegen());
                        refresh();
                    });
            place(content, 1, 4, button(Material.TOTEM_OF_UNDYING, GuiTheme.TEXT + "<bold>Totem hand</bold>",
                            GuiTheme.value("Now", handLabel(settings.getTotemHand())),
                            GuiTheme.hint("Click", "next value")),
                    (p, e) -> {
                        settings.setTotemHand(nextHand(settings.getTotemHand()));
                        refresh();
                    });
            String shieldName = "Shield hand" + (settings.isDoubleTotem() && settings.isAutoShield()
                    ? " (off: double totem)" : "");
            place(content, 2, 4, button(Material.SHIELD, GuiTheme.TEXT + "<bold>" + shieldName + "</bold>",
                            GuiTheme.value("Now", handLabel(settings.getShieldHand())),
                            GuiTheme.hint("Click", "next value")),
                    (p, e) -> {
                        settings.setShieldHand(nextHand(settings.getShieldHand()));
                        refresh();
                    });
            place(content, 3, 4, toggle("Double totem", Material.TOTEM_OF_UNDYING, settings.isDoubleTotem()),
                    (p, e) -> {
                        settings.setDoubleTotem(!settings.isDoubleTotem());
                        refresh();
                    });
        }

        boolean inArena = session != null && session.gridSlot() >= 0;
        if (inArena) {
            place(content, 2, 5, button(Material.TNT, GuiTheme.GOLD + "<bold>Reset arena</bold>",
                            GuiTheme.hint("Click", "restore blocks")),
                    (p, e) -> {
                        manager.resetArena(p);
                        refresh();
                    });
            place(content, 6, 5, button(Material.OAK_DOOR, GuiTheme.RED + "<bold>Leave practice dimension</bold>",
                            GuiTheme.hint("Click", "leave")),
                    (p, e) -> {
                        manager.leave(p);
                        p.closeInventory();
                    });
        } else {
            place(content, 2, 5, button(Material.END_STONE, GuiTheme.GREEN + "<bold>Enter void arena</bold>",
                            GuiTheme.hint("Click", "enter")),
                    (p, e) -> {
                        manager.switchToVoid(p);
                        p.closeInventory();
                    });
            if (module.config() != null && module.config().localSpawnEnabled()) {
                place(content, 6, 5, button(Material.GRASS_BLOCK, GuiTheme.GREEN + "<bold>Practice locally</bold>",
                                GuiTheme.hint("Click", "stay here")),
                        (p, e) -> {
                            manager.start(p, PracticeMode.LOCAL);
                            refresh();
                        });
            }
            if (session != null) {
                // LOCAL sessions have no arena, but they still need a way out.
                place(content, 8, 5, button(Material.OAK_DOOR, GuiTheme.RED + "<bold>Leave practice</bold>",
                                GuiTheme.hint("Click", "leave")),
                        (p, e) -> {
                            manager.leave(p);
                            p.closeInventory();
                        });
            }
        }
    }

    @Override
    protected void renderChrome(StaticPane chrome) {
        GuiDock.of(this)
                .back((p, e) -> {
                    SoundManager.playClick(p);
                    p.closeInventory();
                })
                .applyTo(chrome);
    }

    private ItemStack toggle(String name, Material icon, boolean on) {
        return button(icon, GuiTheme.TEXT + "<bold>" + name + "</bold>",
                GuiTheme.status(on ? GuiTheme.GREEN : GuiTheme.MUTED, on, on ? "On" : "Off"),
                GuiTheme.hint("Click", "toggle"));
    }

    private ItemStack button(Material icon, String name, String... lore) {
        return GuiTheme.named(icon, GuiTheme.TEXT, name, lore);
    }

    private void place(StaticPane pane, int col, int row, ItemStack item, GuiClick click) {
        pane.addItem(GuiScreen.wrap(session.plugin(), item, (p, e) -> {
            SoundManager.playClick(p);
            click.on(p, e);
        }, player), col, row);
    }

    private static int next(int[] steps, int current) {
        for (int step : steps) {
            if (step > current) {
                return step;
            }
        }
        return steps[0];
    }

    private static double next(double[] steps, double current) {
        for (double step : steps) {
            if (step > current + 1e-9) {
                return step;
            }
        }
        return steps[0];
    }

    private static String handLabel(BotHand hand) {
        return switch (hand == null ? BotHand.AUTO : hand) {
            case AUTO -> "Auto";
            case MAINHAND -> "Mainhand";
            case OFFHAND -> "Offhand";
        };
    }

    private static BotHand nextHand(BotHand hand) {
        BotHand[] values = BotHand.values();
        return values[((hand == null ? BotHand.AUTO : hand).ordinal() + 1) % values.length];
    }

    private static RegearMode nextRegear(RegearMode mode) {
        RegearMode[] values = RegearMode.values();
        return values[(mode.ordinal() + 1) % values.length];
    }

    private static String formatSeconds(double seconds) {
        return (seconds == Math.rint(seconds) ? String.valueOf((int) seconds) : String.valueOf(seconds)) + " s";
    }
}
