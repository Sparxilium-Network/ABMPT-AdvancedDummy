// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy;

import net.sparxilium.abmpt.advanceddummy.mcp.HttpGuard;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Properties;

/**
 * 設定：{@code config/abmpt-advanceddummy/config.properties}（MCP 開關、埠號、綁定位址、允許的來源、背景模式）與
 * {@code config/abmpt-advanceddummy/token}（第一次啟動時隨機產生）。預設只綁定 127.0.0.1。
 */
public record DummyConfig(boolean mcpEnabled, int port, String bindAddress, String allowedClients, boolean backgroundMode,
                          String token, Path tokenFile) {
    public static final int DEFAULT_PORT = 3410;
    public static final String DEFAULT_BIND = "127.0.0.1";
    /** 新產生的 token 的前綴，方便辨認與讓秘密掃描工具找到（舊的純十六進位 token 仍然有效）。 */
    public static final String TOKEN_PREFIX = "abmpt-advanced_";
    private static final String COMMENT = "ABMPT-AdvancedDummy. bindAddress: IP the MCP server listens on (default 127.0.0.1; "
            + "other addresses send the token as plain HTTP). allowedClients: other IPs or networks (CIDR) that may connect, "
            + "comma-separated; this computer is always allowed.";

    /** 遊戲內設定畫面存檔用。 */
    public static void save(Path dir, boolean mcpEnabled, int port, String bindAddress, String allowedClients, boolean backgroundMode)
            throws IOException {
        if (port < 1 || port > 65535) throw new IOException("port must be 1-65535");
        checkNetwork(bindAddress, allowedClients);
        Files.createDirectories(dir);
        Properties props = new Properties();
        props.setProperty("mcpEnabled", Boolean.toString(mcpEnabled));
        props.setProperty("port", Integer.toString(port));
        props.setProperty("bindAddress", bindAddress.trim());
        props.setProperty("allowedClients", normalizeAllowed(allowedClients));
        props.setProperty("backgroundMode", Boolean.toString(backgroundMode));
        try (Writer w = Files.newBufferedWriter(dir.resolve("config.properties"), StandardCharsets.UTF_8)) {
            props.store(w, COMMENT);
        }
    }

    public static DummyConfig load(Path dir) throws IOException {
        Files.createDirectories(dir);
        Path propsFile = dir.resolve("config.properties");
        Properties props = new Properties();
        if (Files.exists(propsFile)) {
            try (Reader r = Files.newBufferedReader(propsFile, StandardCharsets.UTF_8)) {
                props.load(r);
            }
        } else {
            props.setProperty("mcpEnabled", "false"); // 預設關閉，使用者在設定畫面開啟
            props.setProperty("port", Integer.toString(DEFAULT_PORT));
            props.setProperty("bindAddress", DEFAULT_BIND);
            props.setProperty("allowedClients", "");
            props.setProperty("backgroundMode", "true");
            try (Writer w = Files.newBufferedWriter(propsFile, StandardCharsets.UTF_8)) {
                props.store(w, COMMENT);
            }
        }
        int port;
        try {
            port = Integer.parseInt(props.getProperty("port", Integer.toString(DEFAULT_PORT)).trim());
        } catch (NumberFormatException e) {
            throw new IOException("config.properties: port must be a number");
        }
        if (port < 1 || port > 65535) throw new IOException("config.properties: port must be 1-65535");

        String bind = props.getProperty("bindAddress", DEFAULT_BIND).trim();
        String allowed = props.getProperty("allowedClients", "").trim();
        checkNetwork(bind, allowed);

        String bg = props.getProperty("backgroundMode", "true").trim();
        if (!bg.equals("true") && !bg.equals("false")) throw new IOException("config.properties: backgroundMode must be true or false");
        boolean backgroundMode = Boolean.parseBoolean(bg);
        String mcp = props.getProperty("mcpEnabled", "false").trim();
        if (!mcp.equals("true") && !mcp.equals("false")) throw new IOException("config.properties: mcpEnabled must be true or false");
        boolean mcpEnabled = Boolean.parseBoolean(mcp);

        Path tokenFile = dir.resolve("token");
        String token;
        if (Files.exists(tokenFile)) {
            token = Files.readString(tokenFile, StandardCharsets.UTF_8).trim();
            if (token.length() < 16) throw new IOException("token file must contain at least 16 characters");
        } else {
            byte[] b = new byte[32];
            new SecureRandom().nextBytes(b);
            token = TOKEN_PREFIX + HexFormat.of().formatHex(b);
            Files.writeString(tokenFile, token, StandardCharsets.UTF_8);
            try {
                Files.setPosixFilePermissions(tokenFile, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException ignored) {
                // Windows：使用者設定檔目錄本身已限制其他使用者存取
            }
        }
        return new DummyConfig(mcpEnabled, port, bind, normalizeAllowed(allowed), backgroundMode, token, tokenFile);
    }

    /** 檢查綁定位址與允許的來源；不合法時丟出說明原因的 IOException。 */
    public static void checkNetwork(String bindAddress, String allowedClients) throws IOException {
        try {
            HttpGuard.parseIp(bindAddress);
        } catch (IllegalArgumentException e) {
            throw new IOException("bindAddress: " + e.getMessage());
        }
        try {
            HttpGuard.parseAllowed(allowedClients);
        } catch (IllegalArgumentException e) {
            throw new IOException("allowedClients: " + e.getMessage());
        }
    }

    /** 白名單統一寫成「a, b/24」的格式。 */
    public static String normalizeAllowed(String allowedClients) {
        if (allowedClients == null) return "";
        return String.join(", ", java.util.Arrays.stream(allowedClients.split("[,\\s]+")).filter(x -> !x.isBlank()).toList());
    }
}
