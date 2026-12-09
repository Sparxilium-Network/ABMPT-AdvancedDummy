// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.privacy;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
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
        // No Chat Reports 在遊戲啟動時取一次金鑰來判斷帳號能不能簽章；我們延後了金鑰，所以要告訴它正版帳號是可以簽章的，
        // 否則它之後永遠不會允許簽章（開了 enforce-secure-profile 的伺服器就進不去）。
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
            LocalUserApiService local = LocalUserApiService.current;
            if (local == null || !local.online()) return;
            try {
                Class.forName("com.aizistral.nochatreports.common.NCRClient")
                        .getMethod("setSigningKeysPresent", boolean.class).invoke(null, true);
            } catch (ReflectiveOperationException | LinkageError e) {
                LOG.warn("Could not tell No Chat Reports that this account can sign chat: {}", e.toString());
            }
        });
    }
}
