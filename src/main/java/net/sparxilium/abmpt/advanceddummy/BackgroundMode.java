// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy;

/**
 * 背景模式（預設開啟，config.properties 的 backgroundMode）：讓測試客戶端不干擾使用者。
 * 失焦或最小化時不自動打開暫停畫面、從不鎖定滑鼠、所有聲音音量為 0、不顯示右上角提示（toast，內容仍記進訊息紀錄）。
 * 只在記憶體中生效（由 mixin 實作），不修改 options.txt。
 */
public final class BackgroundMode {
    private static volatile boolean enabled = true;

    private BackgroundMode() {}

    public static boolean enabled() {
        return enabled;
    }

    public static void set(boolean value) {
        enabled = value;
    }
}
