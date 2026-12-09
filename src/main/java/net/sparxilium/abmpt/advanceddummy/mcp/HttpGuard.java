// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mcp;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * HTTP 請求的安全檢查（不依賴 Netty，可單元測試）：
 * Bearer token（雜湊後以固定時間比對）、Host 與 Origin 只接受本機（防 DNS rebinding）。
 */
public final class HttpGuard {
    private final byte[] tokenHash;
    private final int port;

    public HttpGuard(String token, int port) {
        if (token == null || token.length() < 16) throw new IllegalArgumentException("token must be at least 16 characters");
        this.tokenHash = sha256(token);
        this.port = port;
    }

    public boolean tokenOk(String authorizationHeader) {
        if (authorizationHeader == null) return false;
        String prefix = "Bearer ";
        if (!authorizationHeader.regionMatches(true, 0, prefix, 0, prefix.length())) return false;
        String presented = authorizationHeader.substring(prefix.length()).trim();
        return MessageDigest.isEqual(tokenHash, sha256(presented));
    }

    /** Host 標頭必須是本機位址加上本服務的埠號。 */
    public boolean hostOk(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        return h.equals("127.0.0.1:" + port) || h.equals("localhost:" + port) || h.equals("[::1]:" + port);
    }

    /** 沒有 Origin（非瀏覽器用戶端）時允許；有的話必須是本機。 */
    public boolean originOk(String origin) {
        if (origin == null) return true;
        try {
            URI u = URI.create(origin);
            String host = u.getHost();
            if (host == null) return false;
            host = host.toLowerCase(Locale.ROOT);
            return host.equals("127.0.0.1") || host.equals("localhost") || host.equals("[::1]") || host.equals("::1");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] sha256(String s) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
