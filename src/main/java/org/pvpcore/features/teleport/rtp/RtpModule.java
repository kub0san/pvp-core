package org.pvpcore.features.teleport.rtp;

import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;
import org.pvpcore.features.teleport.TeleportModule;
import org.pvpcore.features.teleport.TeleportService;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

/**
 * Lifecycle and wiring for random teleport. Owned by TeleportModule: it is enabled, reloaded
 * and disabled together with teleportation.
 */
public final class RtpModule {

    private final JavaPlugin plugin;
    private final TeleportModule teleport;
    private final TeleportService teleportService;
    private final File file;

    private RtpSettings settings;
    private RtpService service;
    private RtpCommand command;
    private RtpQueue rtpq;
    private RtpqCommand rtpqCommand;
    private RtpMatchmaker matchmaker;
    private RtpQueueListener rtpqListener;

    /** Denies every candidate; used when region avoidance is on but WorldGuard cannot be linked. */
    private static final LocationVerifier DENY_ALL = location -> false;

    /** Creates a location verifier; a seam for the WorldGuard linkage-failure branch. */
    @FunctionalInterface
    interface VerifierFactory {
        LocationVerifier create() throws LinkageError;
    }

    public RtpModule(JavaPlugin plugin, TeleportModule teleport, TeleportService teleportService, File folder) {
        this.plugin = plugin;
        this.teleport = teleport;
        this.teleportService = teleportService;
        this.file = new File(folder, "rtp.yml");
    }

    /** Called from TeleportModule#enable, after the teleport service exists. */
    public void enable() {
        settings = load();
        service = new RtpService(plugin, teleport);
        command = new RtpCommand(teleport, teleportService, this);
        service.configure(settings, buildVerifiers(settings));

        rtpq = new RtpQueue();
        matchmaker = new RtpMatchmaker(plugin, teleportService, this::settings,
                () -> teleport.messages(), (region, player) -> service.acquire(region, player));
        rtpq.setMatchSink(matchmaker::startMatch);
        rtpqCommand = new RtpqCommand(teleport, this);
        rtpqListener = new RtpQueueListener(rtpq);
        plugin.getServer().getPluginManager().registerEvents(rtpqListener, plugin);

        log("enabled");
    }

    /** Called from TeleportModule#reload. Re-reads rtp.yml and clears the pools. */
    public void reload() {
        if (service == null) {
            return;
        }
        if (rtpq != null) {
            rtpq.clear();
        }
        settings = load();
        service.configure(settings, buildVerifiers(settings));
        log("reloaded");
    }

    /** Called from TeleportModule#disable. */
    public void disable() {
        if (rtpq != null) {
            rtpq.clear();
        }
        if (rtpqListener != null) {
            HandlerList.unregisterAll(rtpqListener);
        }
        if (service != null) {
            service.shutdown();
        }
    }

    public RtpSettings settings() {
        return settings;
    }

    public RtpService service() {
        return service;
    }

    public RtpCommand command() {
        return command;
    }

    public RtpQueue rtpq() {
        return rtpq;
    }

    public RtpqCommand rtpqCommand() {
        return rtpqCommand;
    }

    public RtpMatchmaker matchmaker() {
        return matchmaker;
    }

    public TeleportModule teleport() {
        return teleport;
    }

    private RtpSettings load() {
        return RtpSettings.from(org.pvpcore.config.teleport.TeleportConfig.loadRtp(plugin, file.getParentFile()), plugin.getLogger());
    }

    private List<LocationVerifier> buildVerifiers(RtpSettings loaded) {
        return buildVerifiers(loaded,
                plugin.getServer().getPluginManager().isPluginEnabled("WorldGuard"),
                plugin.getLogger(),
                WorldGuardRegionVerifier::new);
    }

    /**
     * Builds the verifier list for {@code loaded}. When region avoidance is on and WorldGuard is
     * enabled, a linkage failure while creating the verifier installs a deny-all verifier so RTP
     * still fails closed instead of dropping players into unchecked regions (issue #144).
     */
    static List<LocationVerifier> buildVerifiers(RtpSettings loaded, boolean worldGuardEnabled,
                                                 Logger logger, VerifierFactory factory) {
        List<LocationVerifier> verifiers = new ArrayList<>();
        if (loaded.avoidWorldGuardRegions() && worldGuardEnabled) {
            try {
                verifiers.add(factory.create());
            } catch (LinkageError e) {
                logger.warning("rtp: WorldGuard is installed but its API could not be used; "
                        + "denying all RTP candidates while region avoidance is on: " + e);
                verifiers.add(DENY_ALL);
            }
        }
        return verifiers;
    }

    private void log(String what) {
        plugin.getLogger().info("rtp: " + what + " (" + settings.regions().size() + " region(s), pool "
                + (settings.poolEnabled() ? settings.poolSize() + " per region" : "off") + ").");
    }

    public boolean updateSetting(String path, int value) {
        return applyEdit(yaml -> yaml.set(path, value));
    }

    public boolean createRegion(String regionId, String worldName) {
        return applyEdit(yaml -> {
            String path = "regions." + regionId;
            yaml.set(path + ".world", worldName);
            yaml.set(path + ".shape", "circle");
            yaml.set(path + ".center", "border");
            yaml.set(path + ".min-radius", 100);
            yaml.set(path + ".max-radius", 8096);
            yaml.set(path + ".vertical", "surface");
        });
    }

    public boolean updateRegionSetting(String regionId, String key, int value) {
        return applyEdit(yaml -> yaml.set("regions." + regionId + "." + key, value));
    }

    public boolean deleteRegion(String regionId) {
        return applyEdit(yaml -> yaml.set("regions." + regionId, null));
    }

    /** Strict edit: a corrupt rtp.yml is reported and left untouched. Returns false if nothing was saved. */
    private boolean applyEdit(java.util.function.Consumer<org.bukkit.configuration.file.YamlConfiguration> edit) {
        try {
            org.pvpcore.config.store.SafeYaml.update(file.toPath(), edit);
            reload();
            return true;
        } catch (java.io.IOException e) {
            plugin.getLogger().severe("RTP settings were NOT changed: " + e.getMessage());
            return false;
        }
    }
}
