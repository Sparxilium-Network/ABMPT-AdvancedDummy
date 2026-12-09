// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mcp;

import org.junit.jupiter.api.Test;

import java.net.ServerSocket;

import static org.junit.jupiter.api.Assertions.*;

class McpHttpServerTest {
    /** 遊戲內設定畫面套用時會停止後馬上用同一個埠重新啟動。 */
    @Test
    void restartsOnSamePort() throws Exception {
        int port;
        try (ServerSocket s = new ServerSocket(0)) {
            port = s.getLocalPort();
        }
        McpProtocol p = new McpProtocol("test", "1.0", "", s -> {});
        HttpGuard guard = new HttpGuard("abmpt-advanced_0123456789abcdef", port);
        McpHttpServer first = new McpHttpServer(p, guard, port, s -> {});
        first.start();
        first.stop();
        McpHttpServer second = new McpHttpServer(p, guard, port, s -> {});
        assertDoesNotThrow(second::start);
        second.stop();
    }

    @Test
    void secondServerOnBusyPortFails() throws Exception {
        try (ServerSocket busy = new ServerSocket(0, 50, java.net.InetAddress.getLoopbackAddress())) {
            int port = busy.getLocalPort();
            McpHttpServer s = new McpHttpServer(new McpProtocol("t", "1", "", x -> {}), new HttpGuard("abmpt-advanced_0123456789abcdef", port), port, x -> {});
            assertThrows(Exception.class, s::start);
            s.stop();
        }
    }
}
