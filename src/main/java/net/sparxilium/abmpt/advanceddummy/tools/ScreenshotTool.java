// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/**
 * screenshot：TestDummy 做不到的功能。讀取遊戲的主畫面（含 GUI），可裁切區域並縮小，以 PNG 回傳。
 * 視窗最小化時畫面不會更新，因此回傳錯誤；視窗在背景（未取得焦點）時可以正常截圖。
 */
public final class ScreenshotTool {
    public void register(McpProtocol p) {
        p.register(new Tool("screenshot",
                "Capture what the game window shows (world and GUI) as a PNG. Use only when the visual result matters; prefer the "
                        + "text tools. Optionally crop to a region (in framebuffer pixels, origin top-left) and scale down. "
                        + "Fails while the game window is minimized; an unfocused window is fine.",
                withBot(Schema.object()
                        .number("scale", "Scale factor 0.05-1 applied after cropping (default 0.5).", false)
                        .integer("x", "Region left edge (default 0).", false)
                        .integer("y", "Region top edge (default 0).", false)
                        .integer("width", "Region width (default: full width).", false)
                        .integer("height", "Region height (default: full height).", false)).build(),
                a -> capture(new Args(a))));
    }

    private ToolResult capture(Args a) throws Exception {
        double scale = a.optDouble("scale", 0.5, 0.05, 1.0);
        long rx = a.optLong("x", 0, 0, 100_000);
        long ry = a.optLong("y", 0, 0, 100_000);
        long rw = a.optLong("width", -1, 1, 100_000);
        long rh = a.optLong("height", -1, 1, 100_000);

        CompletableFuture<byte[]> png = new CompletableFuture<>();
        int[] size = new int[4];
        onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.getWindow().isIconified()) {
                throw new ToolException("The game window is minimized, so nothing is rendered. Restore it (it may stay in the background).");
            }
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), img -> {
                try (img) {
                    int fw = img.getWidth(), fh = img.getHeight();
                    int x = (int) Math.min(rx, fw - 1), y = (int) Math.min(ry, fh - 1);
                    int w = (int) Math.min(rw < 0 ? fw : rw, fw - x);
                    int h = (int) Math.min(rh < 0 ? fh : rh, fh - y);
                    int ow = Math.max(1, (int) Math.round(w * scale));
                    int oh = Math.max(1, (int) Math.round(h * scale));
                    size[0] = fw; size[1] = fh; size[2] = ow; size[3] = oh;
                    Path tmp = Files.createTempFile("advanceddummy-", ".png");
                    try (NativeImage out = new NativeImage(ow, oh, false)) {
                        img.resizeSubRectTo(x, y, w, h, out);
                        out.writeToFile(tmp);
                        png.complete(Files.readAllBytes(tmp));
                    } finally {
                        Files.deleteIfExists(tmp);
                    }
                } catch (Throwable t) {
                    png.completeExceptionally(t);
                }
            });
            return null;
        });
        byte[] bytes;
        try {
            bytes = png.get(10, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new ToolException("Screenshot did not complete within 10 s (is the game rendering?)");
        }
        return new ToolResult()
                .addText("Framebuffer " + size[0] + "x" + size[1] + ", image " + size[2] + "x" + size[3] + ", " + bytes.length + " bytes PNG")
                .addImage(Base64.getEncoder().encodeToString(bytes), "image/png");
    }
}
