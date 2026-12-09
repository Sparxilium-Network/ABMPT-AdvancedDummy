// SPDX-License-Identifier: AGPL-3.0-or-later
//
// 開發環境準備：從 Mojang 官方下載指定版本的 Minecraft 客戶端與函式庫，
// 放進本機的 Maven 目錄（.mc/repo），讓 pom.xml 可以編譯；加上 --assets 時一併下載 assets，
// 供 tools/run-client.ps1 啟動開發用客戶端。下載的檔案只留在本機（.mc/ 不進版本控制）。
//
// 用法（Java 25 單檔執行）：
//   java tools/McDevSetup.java [版本，預設 26.3] [--assets]

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

public class McDevSetup {
    static final String MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    static final HttpClient HTTP = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
    static final Path ROOT = Path.of(".mc");
    static final Path REPO = ROOT.resolve("repo");

    public static void main(String[] args) throws Exception {
        String version = "26.3";
        boolean assets = false;
        for (String a : args) {
            if (a.equals("--assets")) assets = true;
            else version = a;
        }
        String os = currentOs();
        System.out.println("Minecraft " + version + "，作業系統：" + os);

        Map<String, Object> manifest = json(getString(MANIFEST));
        String versionUrl = null, versionSha1 = null;
        for (Object o : list(manifest.get("versions"))) {
            Map<String, Object> v = map(o);
            if (version.equals(v.get("id"))) {
                versionUrl = (String) v.get("url");
                versionSha1 = (String) v.get("sha1");
            }
        }
        if (versionUrl == null) throw new IllegalArgumentException("找不到版本 " + version);
        Path versionJson = ROOT.resolve("versions").resolve(version + ".json");
        download(versionUrl, versionSha1, versionJson);
        Map<String, Object> meta = json(Files.readString(versionJson));

        // 客戶端 jar
        Map<String, Object> client = map(map(meta.get("downloads")).get("client"));
        Path clientJar = REPO.resolve("com/mojang/minecraft-client/" + version + "/minecraft-client-" + version + ".jar");
        download((String) client.get("url"), (String) client.get("sha1"), clientJar);

        // 函式庫：依目前作業系統的規則篩選，原生函式庫以 classifier 區分
        List<String[]> deps = new ArrayList<>(); // {group, artifact, version, classifier|null}
        Set<String> poms = new LinkedHashSet<>();
        for (Object o : list(meta.get("libraries"))) {
            Map<String, Object> lib = map(o);
            if (!rulesAllow(lib.get("rules"), os)) continue;
            Object dl = lib.get("downloads");
            if (dl == null) continue;
            Map<String, Object> art = map(map(dl).get("artifact"));
            if (art == null) continue;
            String[] p = ((String) lib.get("name")).split(":");
            String classifier = p.length > 3 ? p[3] : null;
            download((String) art.get("url"), (String) art.get("sha1"), REPO.resolve((String) art.get("path")));
            deps.add(new String[] {p[0], p[1], p[2], classifier});
            poms.add(p[0] + ":" + p[1] + ":" + p[2]);
        }
        for (String gav : poms) {
            String[] p = gav.split(":");
            writePom(p[0], p[1], p[2], List.of());
        }
        writePom("com.mojang", "minecraft-client", version, deps);
        System.out.println("函式庫 " + deps.size() + " 個，已寫入 " + REPO);

        Map<String, Object> assetIndex = map(meta.get("assetIndex"));
        String assetId = (String) assetIndex.get("id");
        Files.writeString(ROOT.resolve("versions").resolve(version + ".assets"), assetId);
        if (assets) downloadAssets(assetIndex);
        System.out.println("完成。");
    }

    static void downloadAssets(Map<String, Object> assetIndex) throws Exception {
        Path assetsDir = ROOT.resolve("assets");
        Path indexFile = assetsDir.resolve("indexes").resolve(assetIndex.get("id") + ".json");
        download((String) assetIndex.get("url"), (String) assetIndex.get("sha1"), indexFile);
        Map<String, Object> objects = map(json(Files.readString(indexFile)).get("objects"));
        Set<String> hashes = new LinkedHashSet<>();
        for (Object o : objects.values()) hashes.add((String) map(o).get("hash"));
        System.out.println("assets：" + hashes.size() + " 個檔案");
        AtomicInteger done = new AtomicInteger();
        try (ExecutorService pool = Executors.newFixedThreadPool(16)) {
            List<Future<?>> fs = new ArrayList<>();
            for (String h : hashes) {
                fs.add(pool.submit(() -> {
                    String sub = h.substring(0, 2) + "/" + h;
                    download("https://resources.download.minecraft.net/" + sub, h, assetsDir.resolve("objects").resolve(sub));
                    int n = done.incrementAndGet();
                    if (n % 500 == 0) System.out.println("  " + n + "/" + hashes.size());
                    return null;
                }));
            }
            for (Future<?> f : fs) f.get();
        }
    }

    static void writePom(String g, String a, String v, List<String[]> deps) throws IOException {
        Path pom = REPO.resolve(g.replace('.', '/') + "/" + a + "/" + v + "/" + a + "-" + v + ".pom");
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<project xmlns=\"http://maven.apache.org/POM/4.0.0\">\n")
          .append("  <modelVersion>4.0.0</modelVersion>\n")
          .append("  <groupId>").append(g).append("</groupId>\n")
          .append("  <artifactId>").append(a).append("</artifactId>\n")
          .append("  <version>").append(v).append("</version>\n");
        if (!deps.isEmpty()) {
            sb.append("  <dependencies>\n");
            for (String[] d : deps) {
                sb.append("    <dependency><groupId>").append(d[0]).append("</groupId><artifactId>").append(d[1])
                  .append("</artifactId><version>").append(d[2]).append("</version>");
                if (d[3] != null) sb.append("<classifier>").append(d[3]).append("</classifier><scope>runtime</scope>");
                sb.append("</dependency>\n");
            }
            sb.append("  </dependencies>\n");
        }
        sb.append("</project>\n");
        Files.createDirectories(pom.getParent());
        Files.writeString(pom, sb.toString(), StandardCharsets.UTF_8);
    }

    static boolean rulesAllow(Object rules, String os) {
        if (rules == null) return true;
        boolean allowed = false;
        for (Object o : list(rules)) {
            Map<String, Object> r = map(o);
            boolean applies = true;
            if (r.get("os") != null) {
                Object name = map(r.get("os")).get("name");
                if (name != null && !name.equals(os)) applies = false;
            }
            if (r.get("features") != null) applies = false;
            if (applies) allowed = "allow".equals(r.get("action"));
        }
        return allowed;
    }

    static String currentOs() {
        String n = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        if (n.contains("win")) return "windows";
        if (n.contains("mac")) return "osx";
        return "linux";
    }

    // ---- 下載與 SHA-1 檢查 ----

    static String getString(String url) throws IOException, InterruptedException {
        HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) throw new IOException("HTTP " + r.statusCode() + " " + url);
        return r.body();
    }

    static void download(String url, String sha1, Path dest) throws Exception {
        if (Files.exists(dest) && sha1.equals(sha1(dest))) return;
        Files.createDirectories(dest.getParent());
        Path tmp = dest.resolveSibling(dest.getFileName() + ".part");
        for (int attempt = 1; ; attempt++) {
            try {
                HttpResponse<InputStream> r = HTTP.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofInputStream());
                if (r.statusCode() != 200) throw new IOException("HTTP " + r.statusCode() + " " + url);
                try (InputStream in = r.body()) {
                    Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
                }
                String got = sha1(tmp);
                if (!sha1.equals(got)) throw new IOException("SHA-1 不符：" + url);
                Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (IOException e) {
                if (attempt >= 3) throw e;
            }
        }
    }

    static String sha1(Path p) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        try (InputStream in = Files.newInputStream(p)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        return HexFormat.of().formatHex(md.digest());
    }

    // ---- 極簡 JSON 解析（只供本腳本讀取 Mojang 的中繼資料） ----

    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Object o) { return (Map<String, Object>) o; }

    @SuppressWarnings("unchecked")
    static List<Object> list(Object o) { return (List<Object>) o; }

    static Map<String, Object> json(String s) { return map(new Parser(s).value()); }

    static final class Parser {
        final String s;
        int i;

        Parser(String s) { this.s = s; }

        Object value() {
            ws();
            char c = s.charAt(i);
            return switch (c) {
                case '{' -> obj();
                case '[' -> arr();
                case '"' -> str();
                case 't' -> { i += 4; yield Boolean.TRUE; }
                case 'f' -> { i += 5; yield Boolean.FALSE; }
                case 'n' -> { i += 4; yield null; }
                default -> num();
            };
        }

        Map<String, Object> obj() {
            Map<String, Object> m = new LinkedHashMap<>();
            i++;
            ws();
            if (s.charAt(i) == '}') { i++; return m; }
            while (true) {
                ws();
                String k = str();
                ws();
                i++; // :
                m.put(k, value());
                ws();
                if (s.charAt(i++) == '}') return m;
            }
        }

        List<Object> arr() {
            List<Object> l = new ArrayList<>();
            i++;
            ws();
            if (s.charAt(i) == ']') { i++; return l; }
            while (true) {
                l.add(value());
                ws();
                if (s.charAt(i++) == ']') return l;
            }
        }

        String str() {
            StringBuilder b = new StringBuilder();
            i++;
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c == '\\') {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n' -> b.append('\n');
                        case 't' -> b.append('\t');
                        case 'r' -> b.append('\r');
                        case 'b' -> b.append('\b');
                        case 'f' -> b.append('\f');
                        case 'u' -> { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
                        default -> b.append(e);
                    }
                } else b.append(c);
            }
        }

        Object num() {
            int st = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            return Double.parseDouble(s.substring(st, i));
        }

        void ws() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        }
    }
}
