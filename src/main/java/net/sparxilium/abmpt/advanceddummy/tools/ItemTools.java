// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.sparxilium.abmpt.advanceddummy.game.Items;
import net.sparxilium.abmpt.advanceddummy.game.MessageLog;
import net.sparxilium.abmpt.advanceddummy.game.Texts;
import net.sparxilium.abmpt.advanceddummy.mcp.Args;
import net.sparxilium.abmpt.advanceddummy.mcp.McpProtocol;
import net.sparxilium.abmpt.advanceddummy.mcp.Schema;
import net.sparxilium.abmpt.advanceddummy.mcp.Tool;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolException;
import net.sparxilium.abmpt.advanceddummy.mcp.ToolResult;

import java.util.Locale;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/** 手持物品、使用物品、丟物品、轉頭與用戶端設定，名稱與參數沿用 ABMPT-TestDummy。 */
public final class ItemTools {
    private final MessageLog log;

    /** set-settings 覆寫過的值（重新連線後清除）；null 表示沿用遊戲設定。 */
    private static volatile ClientInformation override;
    /** override 所屬的連線；重新連線後就不再沿用。 */
    private static volatile Object overrideConnection;

    public ItemTools(MessageLog log) {
        this.log = log;
    }

    public void register(McpProtocol p) {
        p.register(new Tool("hold-item",
                "Choose what the player holds: select a hotbar slot (0-8), or move an inventory item into the main hand, off-hand or an "
                        + "armor slot (like pressing a number key / F over it in the inventory). Returns what is held afterwards.",
                withBot(Schema.object()
                        .integer("hotbar", "Hotbar slot to select (0 = leftmost).", false)
                        .string("item", "Item id (e.g. \"compass\") or part of its custom name.", false)
                        .enumeration("to", "Where \"item\" goes. Default hand.", false, "hand", "off-hand", "head", "torso", "legs", "feet")).build(),
                a -> holdItem(new Args(a))));

        p.register(new Tool("use-item",
                "Right-click with the held item into the air (menu compass, wand, food, bow...). With holdMs the use is held and then "
                        + "released (eating, drawing a bow). Returns the messages received and any window it opened. To right-click a block "
                        + "or an entity use interact-block / interact-entity.",
                formatParam(withBot(Schema.object()
                        .enumeration("hand", "Default main.", false, "main", "off")
                        .integer("holdMs", "Hold the use this long, then release. Default 0 (click).", false)
                        .bool("sneak", "Sneak while using. Default false.", false)
                        .integer("settleMs", "How long to collect messages afterwards. Default 1000.", false))).build(),
                a -> useItem(new Args(a))));

        p.register(new Tool("toss-item",
                "Drop items from the inventory (Q), e.g. to test pickup or drop restrictions. The rest of the stack stays in its slot. "
                        + "Returns the messages received.",
                formatParam(withBot(Schema.object()
                        .integer("slot", "Inventory slot (from list-inventory: 0-8 hotbar, 9-35 main, 36-39 armor, 40 off-hand).", false)
                        .string("item", "Item id or part of its custom name, instead of slot.", false)
                        .integer("count", "How many. Default: the whole stack.", false)
                        .integer("settleMs", "How long to collect messages afterwards. Default 1000.", false))).build(),
                a -> tossItem(new Args(a))));

        p.register(new Tool("look",
                "Turn the player's head: to yaw/pitch in Minecraft degrees (as in F3: yaw 0 = south, 90 = west; pitch -90 = up), or to "
                        + "look at a point. Returns the new angles.",
                withBot(Schema.object()
                        .number("yaw", "Minecraft yaw, -360 to 360.", false)
                        .number("pitch", "Minecraft pitch, -90 (up) to 90 (down).", false)
                        .number("x", "Point to look at (x, y, z together).", false)
                        .number("y", "", false)
                        .number("z", "", false)).build(),
                a -> look(new Args(a))));

        p.register(new Tool("set-settings",
                "Change the client settings the server sees: language (e.g. \"zh_tw\", for testing translated plugin messages), view "
                        + "distance, chat visibility, chat colors, main hand. Only the given ones change. The game's own display language "
                        + "and options are not changed; the values last until reconnecting.",
                withBot(Schema.object()
                        .string("locale", "Language code, e.g. \"en_us\", \"zh_tw\".", false)
                        .integer("viewDistance", "2-32.", false)
                        .enumeration("chat", "Chat visibility.", false, "enabled", "commandsOnly", "disabled")
                        .bool("colors", "Chat colors enabled.", false)
                        .enumeration("mainHand", "Main hand.", false, "left", "right")).build(),
                a -> setSettings(new Args(a))));
    }

    // ---- 背包格位 ----

    /** list-inventory 的格位（Inventory 索引）轉成玩家背包選單（InventoryMenu）的格位。 */
    static int menuSlot(int invSlot) throws ToolException {
        if (invSlot >= 0 && invSlot < 9) return 36 + invSlot;
        if (invSlot < 36) return invSlot;
        return switch (invSlot) {
            case 36 -> 8; // feet
            case 37 -> 7; // legs
            case 38 -> 6; // chest
            case 39 -> 5; // head
            case 40 -> 45; // off-hand
            default -> throw new ToolException("slot must be 0-40");
        };
    }

    /** 依物品 id（完全相同優先、再來是包含）或自訂名稱的一部分找背包物品，回傳 Inventory 索引。需在 client 執行緒呼叫。 */
    static int findItem(Minecraft mc, String query) throws ToolException {
        String q = query.toLowerCase(Locale.ROOT).replaceFirst("^minecraft:", "");
        Inventory inv = mc.player.getInventory();
        for (int pass = 0; pass < 3; pass++) {
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack s = inv.getItem(i);
                if (s.isEmpty()) continue;
                String id = Items.id(s).replaceFirst("^minecraft:", "");
                boolean hit = switch (pass) {
                    case 0 -> id.equals(q);
                    case 1 -> id.contains(q);
                    default -> s.getCustomName() != null && Texts.plain(s.getCustomName()).toLowerCase(Locale.ROOT).contains(q);
                };
                if (hit) return i;
            }
        }
        throw new ToolException("No inventory item matches \"" + query + "\". Use list-inventory to see the items.");
    }

    static void requireNoWindow(Minecraft mc) throws ToolException {
        if (openMenu(mc) != null) throw new ToolException("Close the open window first (close-window).");
    }

    /** 把背包物品拿到主手：在快捷欄時直接切換，否則像在背包畫面按數字鍵一樣換到目前的快捷欄格。需在 client 執行緒呼叫。 */
    static void equipToHand(Minecraft mc, int invSlot) throws ToolException {
        Inventory inv = mc.player.getInventory();
        if (invSlot < 9) {
            inv.setSelectedSlot(invSlot);
            return;
        }
        requireNoWindow(mc);
        mc.gameMode.handleContainerInput(mc.player.inventoryMenu.containerId, menuSlot(invSlot), inv.getSelectedSlot(),
                ContainerInput.SWAP, mc.player);
    }

    static JsonObject held(Minecraft mc) {
        JsonObject o = new JsonObject();
        o.addProperty("heldSlot", mc.player.getInventory().getSelectedSlot());
        o.addProperty("mainHand", Items.brief(mc.player.getMainHandItem()));
        o.addProperty("offHand", Items.brief(mc.player.getOffhandItem()));
        return o;
    }

    private ToolResult holdItem(Args a) throws Exception {
        boolean hasHotbar = a.has("hotbar");
        String item = a.optString("item", null);
        if (hasHotbar == (item != null)) throw new ToolException("Pass either hotbar or item.");
        int hotbar = hasHotbar ? a.integer("hotbar", 0, 8) : -1;
        String to = a.optString("to", "hand");
        onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            if (hasHotbar) {
                mc.player.getInventory().setSelectedSlot(hotbar);
                return null;
            }
            int slot = findItem(mc, item);
            int menuId = mc.player.inventoryMenu.containerId;
            switch (to) {
                case "hand" -> equipToHand(mc, slot);
                case "off-hand" -> {
                    requireNoWindow(mc);
                    if (slot != 40) mc.gameMode.handleContainerInput(menuId, menuSlot(slot), 40, ContainerInput.SWAP, mc.player);
                }
                case "head", "torso", "legs", "feet" -> {
                    requireNoWindow(mc);
                    int armor = switch (to) {
                        case "head" -> 5;
                        case "torso" -> 6;
                        case "legs" -> 7;
                        default -> 8;
                    };
                    int from = menuSlot(slot);
                    if (from != armor) {
                        // 拿起物品、放到裝備欄（原本的裝備回到游標），再把游標上的東西放回原格
                        mc.gameMode.handleContainerInput(menuId, from, 0, ContainerInput.PICKUP, mc.player);
                        mc.gameMode.handleContainerInput(menuId, armor, 0, ContainerInput.PICKUP, mc.player);
                        if (!mc.player.inventoryMenu.getCarried().isEmpty()) {
                            mc.gameMode.handleContainerInput(menuId, from, 0, ContainerInput.PICKUP, mc.player);
                        }
                    }
                }
                default -> throw new ToolException("Unknown target: " + to);
            }
            return null;
        });
        sleep(150);
        return json(onClient(() -> held(Minecraft.getInstance())));
    }

    private ToolResult useItem(Args a) throws Exception {
        InteractionHand hand = "off".equals(a.optString("hand", "main")) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        long holdMs = a.optLong("holdMs", 0, 0, 10_000);
        boolean sneak = a.optBool("sneak", false);
        long settle = a.optLong("settleMs", 1000, 0, 30_000);
        boolean tagged = tagged(a);
        WindowSnapshot before = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            if (sneak) mc.options.keyShift.setDown(true);
            return WindowSnapshot.take(mc);
        });
        String used;
        long cursor;
        try {
            if (sneak) sleep(150);
            Object[] r = onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                requireInWorld(mc);
                long c = log.lastId();
                String name = Items.brief(mc.player.getItemInHand(hand));
                mc.gameMode.useItem(mc.player, hand);
                // 持續使用（吃東西、拉弓）時要按住右鍵，否則遊戲下一個 tick 就會放開
                if (holdMs > 0 && mc.player.isUsingItem()) mc.options.keyUse.setDown(true);
                return new Object[] {c, name};
            });
            cursor = (Long) r[0];
            used = (String) r[1];
            if (holdMs > 0) {
                sleep(holdMs);
                onClient(() -> {
                    Minecraft.getInstance().options.keyUse.setDown(false);
                    return null;
                });
            }
            sleep(settle);
        } finally {
            onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                mc.options.keyUse.setDown(false);
                if (sneak) mc.options.keyShift.setDown(false);
                return null;
            });
        }
        String window = onClient(() -> before.changes(Minecraft.getInstance(), tagged));
        return ToolResult.text("Used " + used + (holdMs > 0 ? " for " + holdMs + " ms" : "") + ". cursor=" + cursor
                + window + "\n" + messages(log, cursor, tagged));
    }

    private ToolResult tossItem(Args a) throws Exception {
        boolean hasSlot = a.has("slot");
        String item = a.optString("item", null);
        if (hasSlot == (item != null)) throw new ToolException("Pass either slot or item.");
        int slotArg = hasSlot ? a.integer("slot", 0, 40) : -1;
        Integer count = a.has("count") ? (int) a.optLong("count", 1, 1, 64 * 36) : null;
        long settle = a.optLong("settleMs", 1000, 0, 30_000);
        boolean tagged = tagged(a);
        Object[] r = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            requireNoWindow(mc);
            int slot = hasSlot ? slotArg : findItem(mc, item);
            ItemStack stack = mc.player.getInventory().getItem(slot);
            if (stack.isEmpty()) throw new ToolException("Inventory slot " + slot + " is empty.");
            long c = log.lastId();
            String what = Items.id(stack);
            int have = stack.getCount();
            boolean whole = count == null || count >= have;
            int menuId = mc.player.inventoryMenu.containerId;
            // 像在背包畫面對格子按 Q／Ctrl+Q：丟一個或整疊，其餘留在原格
            if (whole) mc.gameMode.handleContainerInput(menuId, menuSlot(slot), 1, ContainerInput.THROW, mc.player);
            else for (int i = 0; i < count; i++) mc.gameMode.handleContainerInput(menuId, menuSlot(slot), 0, ContainerInput.THROW, mc.player);
            return new Object[] {c, slot, what, whole ? have : count};
        });
        long cursor = (Long) r[0];
        int slot = (Integer) r[1];
        sleep(settle);
        String left = onClient(() -> {
            ItemStack s = Minecraft.getInstance().player.getInventory().getItem(slot);
            return s.isEmpty() ? "nothing" : s.getCount() + " " + Items.id(s);
        });
        return ToolResult.text("Tossed " + r[3] + " " + r[2] + "; slot " + slot + " now holds " + left + ". cursor=" + cursor
                + "\n" + messages(log, cursor, tagged));
    }

    private ToolResult look(Args a) throws Exception {
        boolean point = a.has("x") || a.has("y") || a.has("z");
        Double yaw = a.has("yaw") ? a.optDouble("yaw", 0, -360, 360) : null;
        Double pitch = a.has("pitch") ? a.optDouble("pitch", 0, -90, 90) : null;
        if (point && !(a.has("x") && a.has("y") && a.has("z"))) throw new ToolException("Pass x, y and z together.");
        if (!point && yaw == null && pitch == null) throw new ToolException("Pass yaw/pitch or x/y/z.");
        Vec3 target = point ? new Vec3(a.optDouble("x", 0, -30_000_000, 30_000_000), a.optDouble("y", 0, -2048, 2048),
                a.optDouble("z", 0, -30_000_000, 30_000_000)) : null;
        onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            if (target != null) {
                BlockTools.lookAt(mc, target);
            } else {
                float y = yaw != null ? yaw.floatValue() : mc.player.getYRot();
                float p = pitch != null ? pitch.floatValue() : mc.player.getXRot();
                mc.player.setYRot(y);
                mc.player.setYHeadRot(y);
                mc.player.setXRot(p);
            }
            return null;
        });
        sleep(100);
        return json(onClient(() -> angles(Minecraft.getInstance())));
    }

    static JsonObject angles(Minecraft mc) {
        JsonObject o = new JsonObject();
        o.addProperty("yaw", Math.round(net.minecraft.util.Mth.wrapDegrees(mc.player.getYRot()) * 100) / 100.0);
        o.addProperty("pitch", Math.round(mc.player.getXRot() * 100) / 100.0);
        return o;
    }

    private ToolResult setSettings(Args a) throws Exception {
        String locale = a.optString("locale", null);
        if (locale != null && !locale.matches("(?i)[a-z]{2,3}_[a-z]{2,3}")) throw new ToolException("locale must look like en_us or zh_tw");
        Integer view = a.has("viewDistance") ? a.integer("viewDistance", 2, 32) : null;
        String chat = a.optString("chat", null);
        Boolean colors = a.has("colors") ? a.optBool("colors", true) : null;
        String hand = a.optString("mainHand", null);
        if (locale == null && view == null && chat == null && colors == null && hand == null) throw new ToolException("Nothing to change.");
        ClientInformation info = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            ClientInformation base = override != null && overrideConnection == mc.getConnection() ? override : mc.options.buildPlayerInformation();
            ClientInformation next = new ClientInformation(
                    locale != null ? locale.toLowerCase(Locale.ROOT) : base.language(),
                    view != null ? view : base.viewDistance(),
                    chat == null ? base.chatVisibility() : switch (chat) {
                        case "commandsOnly" -> ChatVisiblity.SYSTEM;
                        case "disabled" -> ChatVisiblity.HIDDEN;
                        default -> ChatVisiblity.FULL;
                    },
                    colors != null ? colors : base.chatColors(),
                    base.modelCustomisation(),
                    hand == null ? base.mainHand() : "left".equals(hand) ? HumanoidArm.LEFT : HumanoidArm.RIGHT,
                    base.textFilteringEnabled(),
                    base.allowsListing(),
                    base.particleStatus());
            mc.player.connection.send(new ServerboundClientInformationPacket(next));
            override = next;
            overrideConnection = mc.getConnection();
            return next;
        });
        JsonObject o = new JsonObject();
        o.addProperty("locale", info.language());
        o.addProperty("viewDistance", info.viewDistance());
        o.addProperty("chat", switch (info.chatVisibility()) {
            case SYSTEM -> "commandsOnly";
            case HIDDEN -> "disabled";
            default -> "enabled";
        });
        o.addProperty("colors", info.chatColors());
        o.addProperty("mainHand", info.mainHand() == HumanoidArm.LEFT ? "left" : "right");
        o.addProperty("note", "Only what the server sees changed; the values last until the client reconnects or its options change.");
        return json(o);
    }

}
