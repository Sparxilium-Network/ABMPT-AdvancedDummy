// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.privacy;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 減少對外連線的進入點，和 MCP 無關。 */
public final class PrivacyClient implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("ABMPT-AdvancedDummy/privacy");

    @Override
    public void onInitializeClient() {
        if (!PrivacyConfig.enabled()) {
            LOG.info("Mojang services are not blocked (privacy.properties: blockMojangServices=false)");
            return;
        }
        LOG.info("Blocking telemetry, Realms, friends, account properties, block list and early profile key requests");
    }
}
