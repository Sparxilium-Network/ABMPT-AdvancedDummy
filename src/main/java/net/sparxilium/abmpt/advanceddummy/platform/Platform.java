// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.platform;

import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Path;

/** 和載入器有關的路徑（NeoForge 版）。mixin plugin 也會用到，所以不能依賴模組初始化。 */
public final class Platform {
    private Platform() {
    }

    /** 遊戲的 config 目錄。 */
    public static Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }
}
