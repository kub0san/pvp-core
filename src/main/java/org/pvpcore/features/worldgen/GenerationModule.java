package org.pvpcore.features.worldgen;

import org.bukkit.GameRules;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.event.HandlerList;
import org.pvpcore.PvPCorePlugin;
import org.pvpcore.config.managed.ManagedConfig;
import org.pvpcore.module.PvPCoreModule;

import java.lang.reflect.Method;

/**
 * Entry point for the optional PvP world generator.
 *
 * <p>The generator itself is pure Bukkit API and needs no external plugin: Multiverse or any
 * other world manager just needs to pass {@code "pvp-core:DESERT"} (or another
 * {@link ArenaBiome} id) as the generator when the world is created. Multiverse is only used
 * later for lifecycle events (pregen on create, reset on demand); none of that is active
 * yet.</p>
 *
 * <p>The generator is always offered. It only affects a world when that world is created with
 * {@code -g pvp-core:<BIOME_ID>}; other worlds are untouched.</p>
 */
public final class GenerationModule implements PvPCoreModule {

    private final PvPCorePlugin plugin;
    private final WorldGenSettings settings = new WorldGenSettings();

    private WorldSettingsListener listener;
    private volatile boolean enabled = false;

    /** Whether the generator and world rules are active (`enabled` in worldgen/config.yml). */
    public boolean isEnabled() {
        return enabled;
    }

    /** Reads the {@code enabled} master switch and settings through the managed layer. */
    private WorldGenConfigCodec.Loaded loadConfig() {
        ManagedConfig.Loaded<WorldGenConfigCodec.Loaded> loaded = WorldGenConfigCodec.MANAGED.load(plugin);
        loaded.report(plugin.getLogger(), "worldgen");
        WorldGenConfigCodec.Loaded value = loaded.value();
        settings.apply(value.snapshot());
        enabled = value.enabled();
        return value;
    }

    public GenerationModule(PvPCorePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "worldgen";
    }

    @Override
    public void enable(PvPCorePlugin plugin) {
        enable();
    }

    /** Called from PvPCorePlugin#onEnable. */
    public void enable() {
        loadConfig();
        if (enabled) {
            registerListenerIfNeeded();
            applyToLoadedWorlds();
            plugin.getLogger().info("worldgen: available generators: " + ids()
                    + " (radius=" + settings.maxRadiusBlocks()
                    + ", border=" + settings.worldBorderDiameter() + ").");
        } else {
            plugin.getLogger().info("worldgen: disabled in worldgen/config.yml (enabled: false);"
                    + " no generator offered and no world rules applied.");
        }
    }

    /** Called from PvPCorePlugin#onDisable. */
    @Override
    public void disable() {
        if (listener != null) {
            HandlerList.unregisterAll(listener);
            listener = null;
        }
    }

    /** Called from /pvp-core reload. */
    @Override
    public void reload() {
        ManagedConfig.Loaded<WorldGenConfigCodec.Loaded> loaded = WorldGenConfigCodec.MANAGED.load(plugin);
        loaded.report(plugin.getLogger(), "worldgen");
        if (loaded.keepPrevious()) {
            plugin.getLogger().severe("worldgen: config could not be reloaded; keeping the previous settings.");
            return;
        }
        WorldGenConfigCodec.Loaded value = loaded.value();
        settings.apply(value.snapshot());
        boolean wasEnabled = enabled;
        enabled = value.enabled();
        if (!enabled) {
            if (listener != null) {
                HandlerList.unregisterAll(listener);
                listener = null;
            }
            plugin.getLogger().info("worldgen: disabled (enabled: false in worldgen/config.yml).");
            return;
        }
        registerListenerIfNeeded();
        applyToLoadedWorlds();
        plugin.getLogger().info("worldgen: settings reloaded (radius=" + settings.maxRadiusBlocks()
                + ", border=" + settings.worldBorderDiameter() + "). "
                + "Existing chunks keep their blocks; only new chunks use the new settings."
                + (wasEnabled ? "" : " Worldgen was re-enabled."));
    }

    private void registerListenerIfNeeded() {
        if (listener == null) {
            listener = new WorldSettingsListener(this);
            plugin.getServer().getPluginManager().registerEvents(listener, plugin);
        }
    }

    /**
     * Bukkit entry point. Returns a generator for every known {@link ArenaBiome} id, or
     * {@code null} for an unknown id (including {@code null} and the empty string).
     *
     * <p>Returning {@code null} for an unknown id is deliberate: a typo such as
     * {@code pvp-core:DESRT} fails loudly at world creation instead of silently producing
     * vanilla terrain. Known ids are matched case-insensitively.</p>
     *
     * <p>Bukkit re-asks {@code getDefaultWorldGenerator} on every world load with the id the
     * world was created with. Because the id is always a valid {@link ArenaBiome} name, a
     * world created with {@code pvp-core:DESERT} keeps working across reloads. The legacy
     * {@code PvPCore:} prefix is still accepted by {@link ArenaBiome#byId(String)}.</p>
     */
    public org.bukkit.generator.ChunkGenerator createGenerator(String worldName, String id) {
        ArenaBiome biome = ArenaBiome.byId(id);
        if (biome == null) {
            return null;
        }
        if (!enabled) {
            plugin.getLogger().warning("worldgen: generator requested for world '" + worldName
                    + "' but worldgen is disabled (enabled: false in worldgen/config.yml);"
                    + " falling back to vanilla generation for new chunks.");
            return null;
        }
        return new ChunkGenerator(settings, biome);
    }

    /** True when the world is listed in the root-level {@code expected-worlds} key of {@code worldgen/config.yml}. */
    public boolean isExpectedArenaWorld(String name) {
        return settings.snapshot().expectedWorlds().contains(name);
    }

    /** Logs the "world loaded without the pvp-core generator" warning. */
    public void logMissingGenerator(World world) {
        plugin.getLogger().warning("worldgen: world '" + world.getName()
                + "' loaded WITHOUT the pvp-core generator; new chunks will use vanilla "
                + "generation. Common causes: the plugin was not enabled when the world "
                + "loaded (check load order), the world was created with a different "
                + "generator id, or the world manager did not pass the id through. "
                + "Recreate the world with '-g pvp-core:<BIOME_ID>' (" + biomeIds()
                + ") to regenerate.");
    }

    /**
     * Applies the arena rules to a world created with {@link ChunkGenerator}: a border
     * centered on 0,0, the configured mob-spawning flag, the weather/daylight-cycle rules,
     * and the locator-bar rule. Vanilla worlds and worlds from other generators are left
     * alone.
     */
    void applyWorldSettings(World world) {
        if (!(world.getGenerator() instanceof ChunkGenerator)) {
            return;
        }
        WorldBorder border = world.getWorldBorder();
        border.setCenter(0.0, 0.0);
        border.setSize(settings.worldBorderDiameter());

        boolean allowSpawning = settings.allowMobSpawning();
        boolean allowWeather = settings.allowWeatherCycle();
        boolean allowDayCycle = settings.allowDayCycle();
        boolean allowLocatorBar = settings.allowLocatorBar();
        long dayTime = settings.dayTime();

        setAllowMonsterSpawning(world, allowSpawning);
        world.setGameRule(GameRules.SPAWN_MOBS, allowSpawning);

        if (!allowWeather) {
            world.setStorm(false);
            world.setThundering(false);
        }
        world.setGameRule(GameRules.ADVANCE_WEATHER, allowWeather);

        world.setGameRule(GameRules.ADVANCE_TIME, allowDayCycle);
        if (!allowDayCycle) {
            world.setTime(dayTime);
        }

        world.setGameRule(GameRules.LOCATOR_BAR, allowLocatorBar);

        plugin.getLogger().info("worldgen: applied to '" + world.getName()
                + "' (border=" + settings.worldBorderDiameter()
                + ", mob-spawning=" + allowSpawning
                + ", weather-cycle=" + allowWeather
                + ", day-cycle=" + allowDayCycle
                + ", locator-bar=" + allowLocatorBar + ").");
    }

    private void applyToLoadedWorlds() {
        for (World world : plugin.getServer().getWorlds()) {
            applyWorldSettings(world);
        }
    }

    /**
     * Calls {@code World#setAllowMonsterSpawning(boolean)} when the server exposes it.
     *
     * <p>On Paper builds that expose the method, it sets the world-level monster flag in
     * addition to the {@code SPAWN_MOBS} game rule. On builds that do not, {@code SPAWN_MOBS}
     * alone already prevents natural spawning, so a missing method is a normal, silent
     * fallback.</p>
     */
    private void setAllowMonsterSpawning(World world, boolean value) {
        try {
            Method method = World.class.getMethod("setAllowMonsterSpawning", boolean.class);
            method.invoke(world, value);
        } catch (NoSuchMethodException ignored) {
            // Build does not expose the method; SPAWN_MOBS covers it.
        } catch (Throwable t) {
            plugin.getLogger().warning("worldgen: could not update the world monster-spawn flag on '"
                    + world.getName() + "': " + t);
        }
    }

    /** Comma-separated full ids, e.g. {@code pvp-core:DESERT, pvp-core:PLAINS}. */
    private static String ids() {
        StringBuilder sb = new StringBuilder();
        for (ArenaBiome biome : ArenaBiome.values()) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append("pvp-core:").append(biome.id());
        }
        return sb.toString();
    }

    /** Comma-separated bare ids, e.g. {@code DESERT, PLAINS}. */
    private static String biomeIds() {
        StringBuilder sb = new StringBuilder();
        for (ArenaBiome biome : ArenaBiome.values()) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(biome.id());
        }
        return sb.toString();
    }
}