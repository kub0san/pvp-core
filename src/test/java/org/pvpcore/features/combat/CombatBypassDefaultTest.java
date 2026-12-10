package org.pvpcore.features.combat;

import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Issue #81: {@code pvpcore.combat.bypass} must not default to OP; only an explicit grant exempts.
 *
 * <p>MockBukkit's {@code loadPlugin} fabricates a description (0 permissions) and its
 * {@code PlayerMock} grants OP players every node, so neither can surface the declared
 * default. This pins it through Bukkit's own {@link PluginDescriptionFile} parser on the
 * bundled {@code plugin.yml} instead.</p>
 */
class CombatBypassDefaultTest {

    @Test
    void bypassDeclaredDefaultIsFalse() throws Exception {
        Permission permission;
        try (InputStream in = getClass().getResourceAsStream("/plugin.yml")) {
            assertNotNull(in, "bundled plugin.yml must be on the classpath");
            PluginDescriptionFile description =
                    new PluginDescriptionFile(new InputStreamReader(in, StandardCharsets.UTF_8));
            permission = description.getPermissions().stream()
                    .filter(p -> p.getName().equals(CombatTagFeature.BYPASS_PERMISSION))
                    .findFirst()
                    .orElse(null);
        }
        assertNotNull(permission,
                "plugin.yml must declare " + CombatTagFeature.BYPASS_PERMISSION);
        assertEquals(PermissionDefault.FALSE, permission.getDefault(),
                CombatTagFeature.BYPASS_PERMISSION + " must not default to OP");
    }
}
