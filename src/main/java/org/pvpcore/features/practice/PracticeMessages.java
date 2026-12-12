package org.pvpcore.features.practice;

import org.bukkit.command.CommandSender;
import org.pvpcore.config.Messages;

/** MiniMessage messages for the practice feature, loaded from the {@code practice} section. */
public final class PracticeMessages {

    private final Messages messages;

    public PracticeMessages(Messages messages) {
        this.messages = messages;
    }

    private void send(CommandSender sender, String key, String... pairs) {
        if (messages != null) {
            // The full messages.yml is loaded; practice keys live under its section.
            messages.send(sender, "practice." + key, pairs);
        }
    }

    /** Sends any practice message key, for callers that own their own key choice. */
    public void sendMessage(CommandSender sender, String key, String... pairs) {
        send(sender, key, pairs);
    }

    public void notReady(CommandSender sender) { send(sender, "not-ready"); }    public void noPermission(CommandSender sender) { send(sender, "no-permission"); }
    public void combatTagged(CommandSender sender) { send(sender, "combat-tagged"); }
    public void unavailable(CommandSender sender, String reason) { send(sender, "unavailable", "reason", reason); }
    public void sessionStarted(CommandSender sender) { send(sender, "session-started"); }
    public void sessionEnded(CommandSender sender) { send(sender, "session-ended"); }
    public void arenaReset(CommandSender sender) { send(sender, "arena-reset"); }
    public void botSummoned(CommandSender sender) { send(sender, "bot-summoned"); }
    public void botDespawned(CommandSender sender) { send(sender, "bot-despawned"); }
    public void kitApplied(CommandSender sender, String kit) { send(sender, "kit-applied", "kit", kit); }
}
