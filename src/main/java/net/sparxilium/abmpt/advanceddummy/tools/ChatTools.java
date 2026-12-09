// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.sparxilium.abmpt.advanceddummy.game.MessageLog;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/** 聊天、指令與訊息讀取，名稱與參數沿用 ABMPT-TestDummy。 */
public final class ChatTools {
    private final MessageLog log;

    public ChatTools(MessageLog log) {
        this.log = log;
    }

    public void register(McpProtocol p) {
        p.register(new Tool("send-chat",
                "Send a chat message, or a command when it starts with '/'. Returns the cursor (message id before sending).",
                withBot(Schema.object().string("message", "Chat text, or a command starting with '/'.", true)).build(),
                a -> sendChat(new Args(a))));

        p.register(new Tool("run-command",
                "Run a command (leading '/' optional) and return every message received afterwards. With expect, waits until a "
                        + "matching message arrives (isError on timeout), then collects settleMs more. Without expect, collects settleMs.",
                typesParam(withBot(Schema.object()
                        .string("command", "Command, with or without the leading '/'.", true)
                        .string("expect", "Java regular expression matched against the plain text of incoming messages.", false)
                        .bool("ignoreCase", "Case-insensitive expect.", false)
                        .integer("timeoutMs", "How long to wait for expect (default 5000, max 120000).", false)
                        .integer("settleMs", "Extra collection time (default 500 with expect, 1500 without).", false)
                        .bool("includeJson", "Also return the raw chat component JSON.", false))).build(),
                a -> runCommand(new Args(a))));

        p.register(new Tool("read-chat",
                "Read the message log (chat, system, actionbar, title, subtitle, event). With sinceId returns the oldest entries "
                        + "after it first (page forward); without it returns the newest ones.",
                typesParam(withBot(Schema.object()
                        .integer("sinceId", "Only messages with id greater than this cursor.", false)
                        .integer("limit", "Maximum entries (default 50, max 500).", false)
                        .string("match", "Java regular expression on the plain text.", false)
                        .bool("ignoreCase", "Case-insensitive match.", false)
                        .bool("includeJson", "Also return the raw chat component JSON (click_event, hover_event, ...).", false))).build(),
                a -> readChat(new Args(a))));

        p.register(new Tool("wait-for-message",
                "Wait for a message matching match. Without sinceId only messages received after the call count. isError on timeout.",
                typesParam(withBot(Schema.object()
                        .string("match", "Java regular expression on the plain text.", true)
                        .bool("ignoreCase", "Case-insensitive match.", false)
                        .integer("sinceId", "Also consider messages after this cursor that already arrived.", false)
                        .integer("timeoutMs", "Default 10000, max 120000.", false)
                        .bool("includeJson", "Also return the raw chat component JSON.", false))).build(),
                a -> waitForMessage(new Args(a))));
    }

    private ToolResult sendChat(Args a) throws Exception {
        String message = a.string("message");
        if (message.isBlank()) throw new ToolException("message is empty");
        long cursor = send(message.startsWith("/") ? message.substring(1) : message, message.startsWith("/"));
        return ToolResult.text("Sent. cursor=" + cursor);
    }

    private long send(String text, boolean command) throws Exception {
        return onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            long cursor = log.lastId();
            if (command) mc.player.connection.sendCommand(text);
            else mc.player.connection.sendChat(text);
            return cursor;
        });
    }

    private ToolResult runCommand(Args a) throws Exception {
        String command = a.string("command").strip();
        if (command.startsWith("/")) command = command.substring(1);
        if (command.isEmpty()) throw new ToolException("command is empty");
        boolean hasExpect = a.has("expect");
        MessageLog.Filter expect = hasExpect ? filter(a, null, "expect") : null;
        long timeout = a.optLong("timeoutMs", 5000, 0, 120_000);
        long settle = a.optLong("settleMs", hasExpect ? 500 : 1500, 0, 60_000);
        boolean includeJson = a.optBool("includeJson", false);

        long cursor = send(command, true);
        boolean matched = true;
        if (hasExpect) {
            MessageLog.Filter f = new MessageLog.Filter(cursor, expect.types(), expect.pattern());
            matched = log.waitFor(f, timeout) != null;
        }
        sleep(settle);
        MessageLog.Filter all = filter(a, cursor, "__none__");
        MessageLog.Query q = log.query(all, 200);
        String body = "cursor=" + cursor + "\n" + (q.entries().isEmpty() ? "(no messages)\n" : formatEntries(q.entries(), includeJson));
        if (!matched) return ToolResult.error("expect did not match within " + timeout + " ms\n" + body);
        return ToolResult.text(body);
    }

    private ToolResult readChat(Args a) throws Exception {
        Long since = a.has("sinceId") ? a.optLong("sinceId", 0, 0, Long.MAX_VALUE) : null;
        int limit = (int) a.optLong("limit", 50, 1, 500);
        MessageLog.Query q = log.query(filter(a, since, "match"), limit);
        StringBuilder sb = new StringBuilder("lastId=").append(q.lastId());
        if (q.truncated()) sb.append(" (more entries available)");
        sb.append('\n').append(q.entries().isEmpty() ? "(no messages)\n" : formatEntries(q.entries(), a.optBool("includeJson", false)));
        return ToolResult.text(sb.toString());
    }

    private ToolResult waitForMessage(Args a) throws Exception {
        a.string("match");
        Long since = a.has("sinceId") ? a.optLong("sinceId", 0, 0, Long.MAX_VALUE) : log.lastId();
        long timeout = a.optLong("timeoutMs", 10_000, 0, 120_000);
        MessageLog.Entry e = log.waitFor(filter(a, since, "match"), timeout);
        if (e == null) return ToolResult.error("No matching message within " + timeout + " ms. lastId=" + log.lastId());
        return ToolResult.text(formatEntries(java.util.List.of(e), a.optBool("includeJson", false)));
    }
}
