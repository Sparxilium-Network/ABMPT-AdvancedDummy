// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.activity;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * 切換 MCP 模式的按鍵（預設右 Alt），在「控制」設定裡可以改。按鍵本身由輸入鎖定的 mixin 處理：
 * 鎖定中其他按鍵都被擋掉，所以不靠 KeyMapping 的點擊計數，而是直接比對按下的鍵。
 */
public final class McpModeKey {
    public static final KeyMapping.Category CATEGORY =
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("abmpt-advanceddummy", "main"));
    public static final KeyMapping KEY = new KeyMapping("key.abmpt-advanceddummy.mcp_mode",
            InputConstants.KEY_RALT, CATEGORY);

    private McpModeKey() {}

    public static boolean matches(KeyEvent event) {
        return KEY.matches(event);
    }

    /** 目前綁定的按鍵名稱，給提示文字用。 */
    public static Component keyName() {
        return KEY.getTranslatedKeyMessage();
    }
}
