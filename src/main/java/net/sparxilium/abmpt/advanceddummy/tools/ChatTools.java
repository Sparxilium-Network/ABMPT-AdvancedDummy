// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.sparxilium.abmpt.advanceddummy.game.MessageLog;
import net.sparxilium.abmpt.advanceddummy.game.Texts;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;

import java.util.List;
import java.util.Locale;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/** 聊天、指令、訊息讀取與聊天按鈕，名稱與參數沿用 ABMPT-TestDummy。 */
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
                formatParam(typesParam(withBot(Schema.object()
                        .string("command", "Command, with or without the leading '/'.", true)
                        .string("expect", "Java regular expression matched against the plain text of incoming messages.", false)
                        .bool("ignoreCase", "Case-insensitive expect.", false)
                        .integer("timeoutMs", "How long to wait for expect (default 5000, max 120000).", false)
                        .integer("settleMs", "Extra collection time (default 500 with expect, 1500 without).", false)
                        .bool("includeJson", "Also return the raw chat component JSON.", false)))).build(),
                a -> runCommand(new Args(a))));

        p.register(new Tool("read-chat",
                "Read the message log (chat, system, actionbar, title, subtitle, event). With sinceId returns the oldest entries "
                        + "after it first (page forward); without it returns the newest ones.",
                formatParam(typesParam(withBot(Schema.object()
                        .integer("sinceId", "Only messages with id greater than this cursor.", false)
                        .integer("limit", "Maximum entries (default 50, max 500).", false)
                        .string("match", "Java regular expression on the plain text.", false)
                        .bool("ignoreCase", "Case-insensitive match.", false)
                        .bool("includeJson", "Also return the raw chat component JSON (click_event, hover_event, ...).", false)))).build(),
                a -> readChat(new Args(a))));

        p.register(new Tool("wait-for-message",
                "Wait for a message matching match. Without sinceId only messages received after the call count. isError on timeout.",
                formatParam(typesParam(withBot(Schema.object()
                        .string("match", "Java regular expression on the plain text.", true)
                        .bool("ignoreCase", "Case-insensitive match.", false)
                        .integer("sinceId", "Also consider messages after this cursor that already arrived.", false)
                        .integer("timeoutMs", "Default 10000, max 120000.", false)
                        .bool("includeJson", "Also return the raw chat component JSON.", false)))).build(),
                a -> waitForMessage(new Args(a))));

        p.register(new Tool("click-chat",
                "Click a button in a received chat message, as a player would: run_command runs the command, custom sends the "
                        + "custom click action to the server, suggest_command / shift-click insertion only fill the chat box (sent only "
                        + "with send: true), open_url and copy_to_clipboard are only reported. Messages with buttons are listed by "
                        + "read-chat / run-command with lines like `button [1] \"Accept\" run_command /trade accept`. Without button and "
                        + "index, lists the buttons of the message. Returns the messages received afterwards.",
                formatParam(withBot(Schema.object()
                        .integer("messageId", "Message id (#n) from read-chat, run-command or wait-for-message.", true)
                        .string("button", "Part of the button text (case-insensitive).", false)
                        .integer("index", "Button number [n] in the message; picks among several matches.", false)
                        .bool("shift", "Shift-click: use the insertion text instead of the click action. Default false.", false)
                        .bool("send", "For suggest_command and insertion: also send the text. Default false.", false)
                        .string("append", "Text appended to a suggested command or insertion before sending.", false)
                        .integer("settleMs", "How long to collect messages afterwards. Default 1000.", false))).build(),
                a -> clickChat(new Args(a))));
    }

    private ToolResult sendChat(Args a) throws Exception {
        String message = a.string("message");
        if (message.isBlank()) throw new ToolException("message is empty");
        long cursor = send(message);
        return ToolResult.text("Sent. cursor=" + cursor);
    }

    /** 以 / 開頭時當作指令送出，否則送出聊天；回傳送出前的游標。 */
    private long send(String text) throws Exception {
        // 和遊戲的聊天欄一樣最多 256 字（含指令開頭的 /），超過時伺服器會斷線
        if (text.length() > 256) {
            throw new ToolException("Chat messages and commands are limited to 256 characters (like the chat box); this one has "
                    + text.length() + ". Run long setup commands from the server console instead.");
        }
        return onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            long cursor = log.lastId();
            if (text.startsWith("/")) mc.player.connection.sendCommand(text.substring(1));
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
        boolean tagged = tagged(a);

        long cursor = send("/" + command);
        boolean matched = true;
        if (hasExpect) {
            MessageLog.Filter f = new MessageLog.Filter(cursor, expect.types(), expect.pattern());
            matched = log.waitFor(f, timeout) != null;
        }
        sleep(settle);
        MessageLog.Filter all = filter(a, cursor, "__none__");
        MessageLog.Query q = log.query(all, 200);
        String body = "cursor=" + cursor + "\n" + (q.entries().isEmpty() ? "(no messages)\n" : formatEntries(q.entries(), includeJson, tagged));
        if (!matched) return ToolResult.error("expect did not match within " + timeout + " ms\n" + body);
        return ToolResult.text(body);
    }

    private ToolResult readChat(Args a) throws Exception {
        Long since = a.has("sinceId") ? a.optLong("sinceId", 0, 0, Long.MAX_VALUE) : null;
        int limit = (int) a.optLong("limit", 50, 1, 500);
        MessageLog.Query q = log.query(filter(a, since, "match"), limit);
        StringBuilder sb = new StringBuilder("lastId=").append(q.lastId());
        if (q.truncated()) sb.append(" (more entries available)");
        sb.append('\n').append(q.entries().isEmpty() ? "(no messages)\n"
                : formatEntries(q.entries(), a.optBool("includeJson", false), tagged(a)));
        return ToolResult.text(sb.toString());
    }

    private ToolResult waitForMessage(Args a) throws Exception {
        a.string("match");
        Long since = a.has("sinceId") ? a.optLong("sinceId", 0, 0, Long.MAX_VALUE) : log.lastId();
        long timeout = a.optLong("timeoutMs", 10_000, 0, 120_000);
        MessageLog.Entry e = log.waitFor(filter(a, since, "match"), timeout);
        if (e == null) return ToolResult.error("No matching message within " + timeout + " ms. lastId=" + log.lastId());
        return ToolResult.text(formatEntries(List.of(e), a.optBool("includeJson", false), tagged(a)));
    }

    private ToolResult clickChat(Args a) throws Exception {
        long id = a.optLong("messageId", 0, 1, Long.MAX_VALUE);
        String button = a.optString("button", null);
        Integer index = a.has("index") ? (int) a.optLong("index", 1, 1, 1000) : null;
        boolean shift = a.optBool("shift", false);
        boolean send = a.optBool("send", false);
        String append = a.optString("append", "");
        long settle = a.optLong("settleMs", 1000, 0, 10_000);
        boolean tagged = tagged(a);

        MessageLog.Entry entry = log.get(id);
        if (entry == null) throw new ToolException("Message #" + id + " is not in the log (wrong id, or already trimmed).");
        if (!(entry.component() instanceof Component component)) throw new ToolException("Message #" + id + " has no buttons.");
        List<Texts.Button> buttons = onClient(() -> Texts.buttons(component));
        if (buttons.isEmpty()) throw new ToolException("Message #" + id + " has no buttons.");
        String list = describeAll(buttons, tagged);
        if (button == null && index == null) return ToolResult.text("Buttons of #" + id + ":\n" + list);

        int target;
        if (index != null) {
            if (index > buttons.size()) throw new ToolException("Message #" + id + " has no button [" + index + "]. Buttons:\n" + list);
            target = index;
            if (button != null && !matchesText(buttons.get(target - 1), button)) {
                throw new ToolException("Button [" + index + "] does not contain \"" + button + "\". Buttons:\n" + list);
            }
        } else {
            List<Integer> found = new java.util.ArrayList<>();
            for (int i = 0; i < buttons.size(); i++) if (matchesText(buttons.get(i), button)) found.add(i + 1);
            if (found.isEmpty()) throw new ToolException("No button of #" + id + " contains \"" + button + "\". Buttons:\n" + list);
            if (found.size() > 1) {
                StringBuilder m = new StringBuilder();
                for (int i : found) m.append(Texts.describe(i, buttons.get(i - 1), tagged)).append('\n');
                throw new ToolException("Several buttons contain \"" + button + "\"; pass index. Matches:\n" + m);
            }
            target = found.getFirst();
        }
        Texts.Button b = buttons.get(target - 1);
        String label = "[" + target + "] \"" + Texts.stripLegacy(b.text()).strip() + "\"";

        String did;
        long cursor;
        if (shift) {
            if (b.insertion() == null) throw new ToolException("Button [" + target + "] has no insertion text.");
            if (!send) return ToolResult.text(notSent("Shift-click", b.insertion()));
            String full = checkLength(b.insertion() + append);
            cursor = send(full);
            did = "Shift-click: sent " + Texts.quote(full) + ".";
        } else {
            ClickEvent click = b.click();
            switch (click) {
                case null -> throw new ToolException("Button [" + target + "] has no click action"
                        + (b.insertion() != null ? " (it has an insertion: use shift: true)." : "."));
                case ClickEvent.RunCommand r -> {
                    String command = r.command().startsWith("/") ? r.command().substring(1) : r.command();
                    cursor = send("/" + command);
                    did = "Ran /" + command + ".";
                }
                case ClickEvent.SuggestCommand s -> {
                    if (!send) return ToolResult.text(notSent("suggest_command", s.command()));
                    String full = checkLength(s.command() + append);
                    cursor = send(full);
                    did = "suggest_command: sent " + Texts.quote(full) + ".";
                }
                case ClickEvent.Custom c -> {
                    cursor = onClient(() -> {
                        Minecraft mc = Minecraft.getInstance();
                        requireInWorld(mc);
                        long cur = log.lastId();
                        mc.player.connection.send(new ServerboundCustomClickActionPacket(c.id(), c.payload()));
                        return cur;
                    });
                    did = "Sent custom click action " + c.id() + c.payload().map(t -> " with payload " + t).orElse("") + ".";
                }
                case ClickEvent.OpenUrl u -> {
                    return ToolResult.text("Button " + label + " is open_url " + Texts.quote(u.uri().toString())
                            + "; it only acts on the client, nothing was sent.");
                }
                case ClickEvent.CopyToClipboard cc -> {
                    return ToolResult.text("Button " + label + " is copy_to_clipboard " + Texts.quote(cc.value())
                            + "; it only acts on the client, nothing was sent.");
                }
                default -> throw new ToolException("Click action \"" + click.action().getSerializedName() + "\" is not supported.");
            }
        }
        sleep(settle);
        MessageLog.Query q = log.query(new MessageLog.Filter(cursor, null, null), 100);
        return ToolResult.text("Clicked " + label + ". " + did + " cursor=" + cursor + "\n"
                + (q.entries().isEmpty() ? "(no messages)\n" : formatEntries(q.entries(), false, tagged)));
    }

    private static boolean matchesText(Texts.Button b, String query) {
        return Texts.stripLegacy(b.text()).toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT));
    }

    private static String describeAll(List<Texts.Button> buttons, boolean tagged) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < buttons.size(); i++) sb.append(Texts.describe(i + 1, buttons.get(i), tagged)).append('\n');
        return sb.toString();
    }

    private static String notSent(String what, String text) {
        return what + " would put " + Texts.quote(text) + " into the chat box (not sent; pass send: true to send it).";
    }

    private static String checkLength(String text) throws ToolException {
        if (text.length() > 256) throw new ToolException("The text to send is longer than 256 characters.");
        if (text.isBlank()) throw new ToolException("The text to send is empty.");
        return text;
    }
}
