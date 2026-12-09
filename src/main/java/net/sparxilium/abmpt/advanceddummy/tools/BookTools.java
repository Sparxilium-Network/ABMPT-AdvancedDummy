// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundEditBookPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;
import net.sparxilium.abmpt.advanceddummy.game.Items;
import net.sparxilium.abmpt.advanceddummy.game.MessageLog;
import net.sparxilium.abmpt.advanceddummy.game.Texts;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;

import java.util.List;
import java.util.Optional;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/** 書：讀成書／書與羽毛筆的內容，編輯與簽名書與羽毛筆。打開的書（講台、插件 openBook）用 get-screen 讀。 */
public final class BookTools {
    private static final int MAX_PAGE_CHARS = 1024;
    private static final int MAX_TITLE_CHARS = 32;

    private final MessageLog log;

    public BookTools(MessageLog log) {
        this.log = log;
    }

    public void register(McpProtocol p) {
        p.register(new Tool("read-book",
                "Read a written book or book and quill in the inventory without opening it: title, author, generation and every "
                        + "page as text. Default: the main hand, then the off-hand. A book a plugin or lectern opened on screen is read "
                        + "with get-screen.",
                formatParam(withBot(Schema.object()
                        .integer("slot", "Inventory slot (0-8 hotbar, 9-35 main, 40 off-hand). Default: the held book.", false))).build(),
                a -> read(new Args(a))));
        p.register(new Tool("edit-book",
                "Write a book and quill held in the main hand or off-hand (hold-item first), like typing in the book screen and "
                        + "pressing Done; with title it is signed into a written book (cannot be undone). Pages replace the whole "
                        + "content. Returns the book afterwards and the messages received.",
                formatParam(withBot(Schema.object()
                        .stringArray("pages", "Page texts (max 100 pages, 1024 characters each; \\n for a new line).", true)
                        .string("title", "Sign the book with this title (max 32 characters).", false)
                        .integer("waitMs", "Wait afterwards (default 500).", false))).build(),
                a -> edit(new Args(a))));
    }

    private ToolResult read(Args a) throws Exception {
        boolean tagged = tagged(a);
        Integer slot = a.has("slot") ? a.integer("slot", 0, 40) : null;
        return ToolResult.text(onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            ItemStack stack;
            if (slot != null) {
                stack = mc.player.getInventory().getItem(slot);
            } else {
                stack = mc.player.getMainHandItem();
                if (!isBook(stack)) stack = mc.player.getOffhandItem();
            }
            if (!isBook(stack)) throw new ToolException((slot == null ? "The player holds" : "Slot " + slot + " holds") + " no book.");
            boolean filter = mc.isTextFilteringEnabled();
            StringBuilder sb = new StringBuilder(Items.brief(stack)).append('\n');
            WrittenBookContent written = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
            if (written != null) {
                sb.append("title: ").append(written.title().get(filter)).append('\n');
                sb.append("author: ").append(written.author()).append('\n');
                sb.append("generation: ").append(written.generation()).append(" (0 original, 1 copy, 2 copy of copy, 3 tattered)\n");
                List<net.minecraft.network.chat.Component> pages = written.getPages(filter);
                sb.append("pages: ").append(pages.size()).append('\n');
                for (int i = 0; i < pages.size(); i++) {
                    sb.append("  page ").append(i + 1).append(": ")
                      .append(Texts.render(pages.get(i), tagged).replace("\n", "\n    ")).append('\n');
                }
            } else {
                WritableBookContent writable = stack.get(DataComponents.WRITABLE_BOOK_CONTENT);
                List<String> pages = writable == null ? List.of() : writable.getPages(filter).toList();
                sb.append("book and quill, pages: ").append(pages.size()).append('\n');
                for (int i = 0; i < pages.size(); i++) {
                    sb.append("  page ").append(i + 1).append(": ").append(pages.get(i).replace("\n", "\n    ")).append('\n');
                }
            }
            return sb.toString();
        }));
    }

    private static boolean isBook(ItemStack s) {
        return s.has(DataComponents.WRITTEN_BOOK_CONTENT) || s.has(DataComponents.WRITABLE_BOOK_CONTENT)
                || s.is(net.minecraft.world.item.Items.WRITABLE_BOOK);
    }

    private ToolResult edit(Args a) throws Exception {
        List<String> pages = a.optStringList("pages");
        if (pages == null) throw new ToolException("pages is required.");
        if (pages.size() > WritableBookContent.MAX_PAGES) throw new ToolException("At most " + WritableBookContent.MAX_PAGES + " pages.");
        for (int i = 0; i < pages.size(); i++) {
            if (pages.get(i).length() > MAX_PAGE_CHARS) throw new ToolException("Page " + (i + 1) + " is over " + MAX_PAGE_CHARS + " characters.");
        }
        String title = a.optString("title", null);
        if (title != null && (title.isBlank() || title.length() > MAX_TITLE_CHARS)) {
            throw new ToolException("title must be 1-" + MAX_TITLE_CHARS + " characters.");
        }
        long wait = a.optLong("waitMs", 500, 0, 30_000);
        boolean tagged = tagged(a);
        InteractionHand[] hand = new InteractionHand[1];
        long cursor = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            if (mc.player.getMainHandItem().is(net.minecraft.world.item.Items.WRITABLE_BOOK)) hand[0] = InteractionHand.MAIN_HAND;
            else if (mc.player.getOffhandItem().is(net.minecraft.world.item.Items.WRITABLE_BOOK)) hand[0] = InteractionHand.OFF_HAND;
            else throw new ToolException("Hold a book and quill in the main hand or off-hand first (hold-item).");
            // 書本畫面開著時先關掉（它關閉時會送出自己的內容），再送新的內容
            if (mc.gui.screen() instanceof BookEditScreen) mc.gui.setScreen(null);
            long c = log.lastId();
            int slot = hand[0] == InteractionHand.MAIN_HAND ? mc.player.getInventory().getSelectedSlot() : 40;
            mc.getConnection().send(new ServerboundEditBookPacket(slot, pages, Optional.ofNullable(title)));
            return c;
        });
        sleep(wait);
        String book = onClient(() -> {
            var pl = Minecraft.getInstance().player;
            ItemStack s = hand[0] == InteractionHand.MAIN_HAND ? pl.getMainHandItem() : pl.getOffhandItem();
            return "Book now: " + Items.describe(s, tagged) + "\n";
        });
        MessageLog.Query q = log.query(new MessageLog.Filter(cursor, null, null), 100);
        return ToolResult.text(book + (q.entries().isEmpty() ? "" : "Messages:\n" + formatEntries(q.entries(), false, tagged)));
    }
}
