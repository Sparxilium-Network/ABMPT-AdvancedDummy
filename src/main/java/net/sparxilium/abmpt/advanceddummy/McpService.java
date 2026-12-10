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
    private String bindAddress;
    private String allowedClients;
    private McpHttpServer server;
    private String error;

    private McpService(McpProtocol protocol, Path configDir, DummyConfig config, Logger log) {
        this.protocol = protocol;
        this.configDir = configDir;
        this.token = config.token();
        this.enabled = config.mcpEnabled();
        this.port = config.port();
        this.bindAddress = config.bindAddress();
        this.allowedClients = config.allowedClients();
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

    public synchronized String bindAddress() {
        return bindAddress;
    }

    public synchronized String allowedClients() {
        return allowedClients;
    }

    /** 綁定的不是本機位址（token 以明文 HTTP 經過網路）。 */
    public synchronized boolean exposed() {
        return !HttpGuard.parseIp(bindAddress).isLoopbackAddress();
    }

    /** 綁定所有網卡（0.0.0.0 或 ::）。 */
    public synchronized boolean wildcard() {
        return HttpGuard.parseIp(bindAddress).isAnyLocalAddress();
    }

    /** 用戶端要連的網址：綁定所有網卡時用 127.0.0.1（其他電腦要自己換成這台電腦的位址）。 */
    public synchronized String url() {
        java.net.InetAddress a = HttpGuard.parseIp(bindAddress);
        String host = a.isAnyLocalAddress() ? "127.0.0.1"
                : a instanceof java.net.Inet6Address ? "[" + a.getHostAddress() + "]" : a.getHostAddress();
        return "http://" + host + ":" + port + "/mcp";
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
        java.net.InetAddress bind = HttpGuard.parseIp(bindAddress);
        HttpGuard guard = new HttpGuard(token, port, bind, HttpGuard.parseAllowed(allowedClients));
        McpHttpServer s = new McpHttpServer(protocol, guard, bind, port, log::warn);
        try {
            s.start();
            server = s;
            log.info("MCP server listening on http://{}:{}/mcp (token in {})", bindAddress, port, configDir.resolve("token"));
            if (!bind.isLoopbackAddress()) {
                log.warn("MCP server is reachable from the network on {}: the token is sent as plain HTTP; allowed clients: this computer{}",
                        bindAddress, allowedClients.isBlank() ? "" : ", " + allowedClients);
            }
        } catch (Exception e) {
            s.stop();
            Throwable c = e instanceof BindException ? e : e.getCause();
            error = c instanceof BindException
                    ? (c.getMessage() != null && c.getMessage().toLowerCase(java.util.Locale.ROOT).contains("assign")
                        ? "address " + bindAddress + " is not on this computer" : "port " + port + " is already in use (or the address cannot be used)")
                    : e.toString();
            log.error("Failed to start MCP server on {}:{}", bindAddress, port, e);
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
    public synchronized void apply(boolean enabled, int port, String bindAddress, String allowedClients, boolean backgroundMode)
            throws IOException {
        DummyConfig.save(configDir, enabled, port, bindAddress, allowedClients, backgroundMode);
        BackgroundMode.set(backgroundMode);
        String bind = bindAddress.trim();
        String allowed = DummyConfig.normalizeAllowed(allowedClients);
        boolean restart = enabled != this.enabled || port != this.port || !bind.equals(this.bindAddress)
                || !allowed.equals(this.allowedClients) || (enabled && server == null);
        this.enabled = enabled;
        this.port = port;
        this.bindAddress = bind;
        this.allowedClients = allowed;
        if (restart) start();
    }
}
