// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.game;

import net.minecraft.client.Minecraft;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** 把工作排到 Minecraft 的 client 主執行緒執行並等待結果。遊戲狀態只能在這個執行緒存取。 */
public final class ClientThread {
    public static final long DEFAULT_TIMEOUT_MS = 10_000;

    private ClientThread() {}

    @FunctionalInterface
    public interface Task<T> {
        T run() throws Exception;
    }

    public static <T> T call(Task<T> task) throws Exception {
        return call(task, DEFAULT_TIMEOUT_MS);
    }

    public static <T> T call(Task<T> task, long timeoutMs) throws Exception {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isSameThread()) return task.run();
        CompletableFuture<T> f = new CompletableFuture<>();
        mc.execute(() -> {
            try {
                f.complete(task.run());
            } catch (Throwable t) {
                f.completeExceptionally(t);
            }
        });
        try {
            return f.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new ToolException("The game did not respond within " + timeoutMs + " ms (client thread busy or frozen)");
        } catch (ExecutionException e) {
            if (e.getCause() instanceof Exception ex) throw ex;
            throw e;
        }
    }

    public static void run(Task<?> task) throws Exception {
        call(task);
    }
}
