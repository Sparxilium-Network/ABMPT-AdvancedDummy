// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mcp;

import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * HTTP 請求的安全檢查（不依賴 Netty，可單元測試）：
 * Bearer token（雜湊後以固定時間比對）、來源 IP 白名單、Host 與 Origin（防 DNS rebinding）。
 * 綁定本機位址時 Host／Origin 只接受本機；綁定其他位址時接受 IP 位址（不接受網域名稱）。
 * 來源一律允許本機（loopback 與綁定的位址本身），其他只接受 {@code allowed} 列出的 IP 或網段。
 */
public final class HttpGuard {
    private static final InetAddress LOOPBACK = parseIp("127.0.0.1");

    /** 一個允許的來源：IP 或網段（CIDR）。 */
    public record Cidr(byte[] address, int prefix) {
        public boolean matches(InetAddress a) {
            byte[] b = a.getAddress();
            if (b.length != address.length) return false;
            int full = prefix / 8, rest = prefix % 8;
            for (int i = 0; i < full; i++) if (b[i] != address[i]) return false;
            if (rest == 0) return true;
            int mask = (0xFF << (8 - rest)) & 0xFF;
            return (b[full] & mask) == (address[full] & mask);
        }
    }

    private final byte[] tokenHash;
    private final int port;
    private final InetAddress bind;
    private final List<Cidr> allowed;

    /** 只綁定本機、只允許本機連線。 */
    public HttpGuard(String token, int port) {
        this(token, port, LOOPBACK, List.of());
    }

    public HttpGuard(String token, int port, InetAddress bind, List<Cidr> allowed) {
        if (token == null || token.length() < 16) throw new IllegalArgumentException("token must be at least 16 characters");
        this.tokenHash = sha256(token);
        this.port = port;
        this.bind = bind;
        this.allowed = List.copyOf(allowed);
    }

    /** 綁定的是本機位址（127.x、::1）。 */
    public boolean loopbackOnly() {
        return bind.isLoopbackAddress();
    }

    public boolean tokenOk(String authorizationHeader) {
        if (authorizationHeader == null) return false;
        String prefix = "Bearer ";
        if (!authorizationHeader.regionMatches(true, 0, prefix, 0, prefix.length())) return false;
        String presented = authorizationHeader.substring(prefix.length()).trim();
        return MessageDigest.isEqual(tokenHash, sha256(presented));
    }

    /** 連線的來源可以使用這個服務嗎：本機一律可以，其他要在白名單上。 */
    public boolean clientOk(InetAddress remote) {
        if (remote == null) return false;
        if (remote.isLoopbackAddress() || remote.equals(bind)) return true;
        for (Cidr c : allowed) if (c.matches(remote)) return true;
        return isOwnAddress(remote);
    }

    /** 這台電腦自己網卡上的位址（綁定 0.0.0.0 時從本機連進來會是這種）。 */
    private static boolean isOwnAddress(InetAddress a) {
        try {
            return java.net.NetworkInterface.getByInetAddress(a) != null;
        } catch (java.net.SocketException e) {
            return false;
        }
    }

    /** Host 標頭：本機名稱加本服務埠號；綁定非本機位址時也接受任何 IP 位址加埠號（不接受網域名稱）。 */
    public boolean hostOk(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        if (h.equals("127.0.0.1:" + port) || h.equals("localhost:" + port) || h.equals("[::1]:" + port)) return true;
        if (loopbackOnly()) return false;
        String suffix = ":" + port;
        if (!h.endsWith(suffix)) return false;
        String name = h.substring(0, h.length() - suffix.length());
        if (name.startsWith("[") && name.endsWith("]")) name = name.substring(1, name.length() - 1);
        else if (name.contains(":")) return false;
        return isIpLiteral(name);
    }

    /** 沒有 Origin（非瀏覽器用戶端）時允許；有的話必須是本機（綁定非本機位址時也接受 IP 位址）。 */
    public boolean originOk(String origin) {
        if (origin == null) return true;
        try {
            URI u = URI.create(origin);
            String host = u.getHost();
            if (host == null) return false;
            host = host.toLowerCase(Locale.ROOT);
            if (host.equals("127.0.0.1") || host.equals("localhost") || host.equals("[::1]") || host.equals("::1")) return true;
            if (loopbackOnly()) return false;
            if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
            return isIpLiteral(host);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    // ---- 設定值解析 ----

    /** 解析 IP 位址字面值（IPv4 或 IPv6，不查 DNS）；不合法時丟出 IllegalArgumentException。 */
    public static InetAddress parseIp(String s) {
        String t = s == null ? "" : s.trim();
        if (t.startsWith("[") && t.endsWith("]")) t = t.substring(1, t.length() - 1);
        if (t.isEmpty() || !t.matches("[0-9A-Fa-f:.]+")) throw new IllegalArgumentException("not an IP address: " + s);
        try {
            return InetAddress.ofLiteral(t);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("not an IP address: " + s);
        }
    }

    /** 解析「IP 或 IP/前綴長度」，以逗號或空白分隔；空字串回傳空清單。 */
    public static List<Cidr> parseAllowed(String s) {
        List<Cidr> out = new ArrayList<>();
        if (s == null) return out;
        for (String part : s.split("[,\\s]+")) {
            if (part.isBlank()) continue;
            int slash = part.indexOf('/');
            InetAddress a = parseIp(slash < 0 ? part : part.substring(0, slash));
            int max = a.getAddress().length * 8;
            int prefix = max;
            if (slash >= 0) {
                try {
                    prefix = Integer.parseInt(part.substring(slash + 1));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("bad prefix length: " + part);
                }
                if (prefix < 0 || prefix > max) throw new IllegalArgumentException("bad prefix length: " + part);
            }
            out.add(new Cidr(a.getAddress(), prefix));
        }
        return out;
    }

    private static boolean isIpLiteral(String s) {
        try {
            parseIp(s);
            return true;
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
