// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.privacy;

import com.mojang.authlib.services.FriendsService;
import com.mojang.authlib.services.response.FriendData;
import com.mojang.authlib.services.response.PresenceResponse;

import java.util.UUID;
import java.util.function.Consumer;

/** 停用的好友服務：不連線，一律回報服務無法使用。 */
public final class NoFriendsService implements FriendsService {
    @Override
    public ResultCode getFriendData(Consumer<FriendData> consumer) {
        return ResultCode.SERVICE_NOT_AVAILABLE;
    }

    @Override
    public ResultCode removeFriend(UUID id) {
        return ResultCode.SERVICE_NOT_AVAILABLE;
    }

    @Override
    public ResultCode acceptIncomingFriendRequest(UUID id) {
        return ResultCode.SERVICE_NOT_AVAILABLE;
    }

    @Override
    public ResultCode declineIncomingFriendRequest(UUID id) {
        return ResultCode.SERVICE_NOT_AVAILABLE;
    }

    @Override
    public ResultCode sendFriendRequest(String name) {
        return ResultCode.SERVICE_NOT_AVAILABLE;
    }

    @Override
    public ResultCode sendFriendRequest(UUID id) {
        return ResultCode.SERVICE_NOT_AVAILABLE;
    }

    @Override
    public ResultCode revokeOutgoingFriendRequest(UUID id) {
        return ResultCode.SERVICE_NOT_AVAILABLE;
    }

    @Override
    public ResultCode updateFriendSettings(boolean a, boolean b) {
        return ResultCode.SERVICE_NOT_AVAILABLE;
    }

    @Override
    public PresenceResponse presence(String status) {
        return null;
    }
}
