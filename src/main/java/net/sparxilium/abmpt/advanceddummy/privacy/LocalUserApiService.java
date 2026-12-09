// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.privacy;

import com.mojang.authlib.minecraft.TelemetrySession;
import com.mojang.authlib.minecraft.UserApiService;
import com.mojang.authlib.minecraft.report.AbuseReportLimits;
import com.mojang.authlib.services.request.AbuseReportRequest;
import com.mojang.authlib.services.response.KeyPairResponse;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;

/**
 * 取代 Mojang 的帳號服務：帳號屬性在本機決定（可進伺服器、可聊天；沒有 Realms、好友、遙測），
 * 不下載封鎖名單、不送遙測、不能檢舉。只有聊天簽章金鑰交給原本的服務，而且只在需要時才取
 * （見 {@code AccountProfileKeyPairManagerMixin}）。
 */
public final class LocalUserApiService implements UserApiService {
    public static final UserProperties PROPERTIES = new UserProperties(
            Set.of(UserFlag.SERVERS_ALLOWED, UserFlag.CHAT_ALLOWED), Map.of());

    /** 遊戲目前使用的帳號服務（遊戲啟動時建立一次）。 */
    public static volatile LocalUserApiService current;

    private final UserApiService real;

    public LocalUserApiService(UserApiService real) {
        this.real = real;
    }

    /** 是否為正版帳號（離線帳號沒有金鑰可取）。 */
    public boolean online() {
        return real != UserApiService.OFFLINE;
    }

    @Override
    public UserProperties fetchProperties() {
        return PROPERTIES;
    }

    @Override
    public boolean isBlockedPlayer(UUID playerID) {
        return false;
    }

    @Override
    public void refreshBlockList() {}

    @Override
    public TelemetrySession newTelemetrySession(Executor executor) {
        return TelemetrySession.DISABLED;
    }

    @Override
    public KeyPairResponse getKeyPair() {
        return real.getKeyPair();
    }

    @Override
    public void reportAbuse(AbuseReportRequest request) {
        throw new UnsupportedOperationException("Player reporting is disabled");
    }

    @Override
    public boolean canSendReports() {
        return false;
    }

    @Override
    public AbuseReportLimits getAbuseReportLimits() {
        return AbuseReportLimits.DEFAULTS;
    }
}
