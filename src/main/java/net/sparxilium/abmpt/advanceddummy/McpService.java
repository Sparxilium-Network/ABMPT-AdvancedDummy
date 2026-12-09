// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy;

import net.sparxilium.abmpt.advanceddummy.mcp.HttpGuard;
import net.sparxilium.abmpt.advanceddummy.mcp.McpHttpServer;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import org.slf4j.Logger;

import java.io.IOException;
import java.net.BindException;
import java.nio.file.Path;

/** MCP 服務的啟動、停止與狀態；遊戲內設定畫面用它當場重新啟動（不用重開遊戲）。 */
public final class McpService {
    private static McpService instance;

    private final McpProtocol protocol;
    private final Path configDir;
    private final String token;
    private final Logger log;
    private boolean enabled;
    private int port;
    private McpHttpServer server;
    private String error;

    private McpService(McpProtocol protocol, Path configDir, DummyConfig config, Logger log) {
        this.protocol = protocol;
        this.configDir = configDir;
        this.token = config.token();
        this.enabled = config.mcpEnabled();
        this.port = config.port();
        this.log = log;
    }

    static synchronized McpService init(McpProtocol protocol, Path configDir, DummyConfig config, Logger log) {
        instance = new McpService(protocol, configDir, config, log);
        return instance;
    }

    /** 沒有成功載入設定時為 null。 */
    public static synchronized McpService get() {
        return instance;
    }

    public synchronized boolean enabled() {
        return enabled;
    }

    public synchronized int port() {
        return port;
    }

    public synchronized boolean running() {
        return server != null;
    }

    /** 最近一次啟動失敗的原因，沒有時為 null。 */
    public synchronized String error() {
        return error;
    }

    public String token() {
        return token;
    }

    synchronized void start() {
        stop();
        error = null;
        if (!enabled) {
            log.info("MCP server disabled in config.properties");
            return;
        }
        McpHttpServer s = new McpHttpServer(protocol, new HttpGuard(token, port), port, log::warn);
        try {
            s.start();
            server = s;
            log.info("MCP server listening on http://127.0.0.1:{}/mcp (token in {})", port, configDir.resolve("token"));
        } catch (Exception e) {
            s.stop();
            error = e instanceof BindException || e.getCause() instanceof BindException
                    ? "port " + port + " is already in use" : e.toString();
            log.error("Failed to start MCP server on 127.0.0.1:{}", port, e);
        }
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop();
            server = null;
            log.info("MCP server stopped");
        }
    }

    /** 存檔並以新的設定重新啟動（或停止）服務。 */
    public synchronized void apply(boolean enabled, int port, boolean backgroundMode) throws IOException {
        DummyConfig.save(configDir, enabled, port, backgroundMode);
        BackgroundMode.set(backgroundMode);
        boolean restart = enabled != this.enabled || port != this.port || (enabled && server == null);
        this.enabled = enabled;
        this.port = port;
        if (restart) start();
    }
}
