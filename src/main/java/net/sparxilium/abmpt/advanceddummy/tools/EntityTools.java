// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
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
import net.sparxilium.abmpt.advanceddummy.mixin.BlockDisplayAccessor;
import net.sparxilium.abmpt.advanceddummy.mixin.FishingHookAccessor;
import net.sparxilium.abmpt.advanceddummy.mixin.InteractionAccessor;
import net.sparxilium.abmpt.advanceddummy.mixin.ItemDisplayAccessor;
import net.sparxilium.abmpt.advanceddummy.mixin.TextDisplayAccessor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static net.sparxilium.abmpt.advanceddummy.tools.ToolSupport.*;

/** 實體、交易與釣魚，名稱與參數沿用 ABMPT-TestDummy。 */
public final class EntityTools {
    private final MessageLog log;

    public EntityTools(MessageLog log) {
        this.log = log;
    }

    private static Schema selector(Schema s) {
        return s.integer("id", "Entity id (from list-entities).", false)
                .string("name", "Part of the player name, custom name, name tag or tab name (NPCs, named mobs).", false)
                .string("type", "Entity type id, e.g. \"villager\", \"armor_stand\", \"player\".", false)
                .number("maxDistance", "Search radius. Default 16, max 64.", false);
    }

    public void register(McpProtocol p) {
        p.register(new Tool("list-entities",
                "List entities near the player, nearest first: id, type, player name, custom name (NPCs, named mobs, holograms using "
                        + "armor stands), text of text_display entities (newer hologram plugins), item of item_display, block of "
                        + "block_display, size of interaction entities, name tag (team prefix + name + suffix), tab name, dropped item, "
                        + "position, distance and health.",
                formatParam(withBot(Schema.object()
                        .string("name", "Part of the player name, custom name, hologram text, name tag or tab name.", false)
                        .string("type", "Entity type id, e.g. \"villager\", \"text_display\".", false)
                        .number("maxDistance", "Search radius. Default 16, max 64.", false)
                        .integer("limit", "Default 20, max 100.", false))).build(),
                a -> listEntities(new Args(a))));

        p.register(new Tool("interact-entity",
                "Right-click (\"use\") or hit (\"attack\") the nearest matching entity: NPCs (FancyNpcs, Citizens), villagers, armor "
                        + "stands, mobs, players. The player turns toward it first; reach is checked like for a real player (3 blocks, 5 in "
                        + "creative; it does not walk there by itself: use move-to or run-command tp first). Returns any window it opened and the messages received.",
                formatParam(withBot(selector(Schema.object())
                        .enumeration("action", "Default use (right-click).", false, "use", "attack")
                        .integer("settleMs", "How long to collect messages afterwards. Default 1000.", false))).build(),
                a -> interactEntity(new Args(a))));

        p.register(new Tool("trade",
                "Trade with a merchant: a villager or wandering trader (pass id/name/type; the nearest villager or wandering trader by "
                        + "default) or a merchant window already open (plugin shops, after interact-entity). Without tradeIndex lists the "
                        + "offers. With tradeIndex makes that trade \"times\" times, like clicking the offer and taking the result; the "
                        + "inventory must hold the cost. Returns the inventory change.",
                formatParam(withBot(selector(Schema.object())
                        .integer("tradeIndex", "Offer number from the list (1-based).", false)
                        .integer("times", "Default 1, max 64.", false)
                        .bool("keepOpen", "Leave the trade window open afterwards. Default false.", false))).build(),
                a -> trade(new Args(a))));

        p.register(new Tool("fish",
                "Cast a fishing rod where the player looks (or at x/y/z) and reel in when the bobber dips, like a player (holds a "
                        + "fishing rod from the inventory first if needed). Returns the items gained and the messages received.",
                formatParam(withBot(Schema.object()
                        .number("x", "Point to cast at (e.g. a water block found with find-blocks); x, y and z together.", false)
                        .number("y", "", false)
                        .number("z", "", false)
                        .integer("timeoutMs", "Give up and reel in after this. Default 45000, max 120000.", false))).build(),
                a -> fish(new Args(a))));
    }

    // ---- 共用 ----

    private record Selector(Integer id, String name, String type, double maxDistance) {
        static Selector of(Args a) throws ToolException {
            return new Selector(a.has("id") ? (int) a.optLong("id", 0, 0, Integer.MAX_VALUE) : null,
                    a.optString("name", null), a.optString("type", null), a.optDouble("maxDistance", 16, 1, 64));
        }

        boolean empty() {
            return id == null && name == null && type == null;
        }

        @Override
        public String toString() {
            List<String> parts = new ArrayList<>();
            if (id != null) parts.add("id=" + id);
            if (name != null) parts.add("name=" + Texts.quote(name));
            if (type != null) parts.add("type=" + type);
            return String.join(", ", parts);
        }
    }

    static String type(Entity e) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
    }

    static double distance(Minecraft mc, Entity e) {
        return Math.sqrt(e.getBoundingBox().distanceToSqr(mc.player.getEyePosition()));
    }

    /** 玩家看到的實體名稱：自訂名稱、Text Display 的文字（全息圖）、名牌（隊伍前綴 + 名稱 + 後綴）、Tab 名稱。 */
    private static Map<String, Component> names(Minecraft mc, Entity e) {
        Map<String, Component> m = new LinkedHashMap<>();
        if (e.getCustomName() != null) m.put("customName", e.getCustomName());
        if (e instanceof Display.TextDisplay t) {
            Component text = ((TextDisplayAccessor) t).advanceddummy$getText();
            if (text != null && !text.getString().isEmpty()) m.put("text", text);
        }
        if (e instanceof Player p) {
            String user = p.getGameProfile().name();
            if (p.getTeam() != null) {
                Component tag = e.getDisplayName();
                if (!tag.getString().equals(user)) m.put("nameTag", tag);
            }
            PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(p.getUUID());
            if (info != null) {
                Component tab = mc.gui.hud.getTabList().getNameForDisplay(info);
                if (!tab.getString().equals(user)) m.put("tabName", tab);
            }
        }
        return m;
    }

    private static boolean matches(Minecraft mc, Entity e, Selector s) {
        if (e == mc.player) return false;
        if (s.id != null && e.getId() != s.id) return false;
        if (s.type != null && !type(e).equals(s.type.toLowerCase(Locale.ROOT).replaceFirst("^minecraft:", ""))) return false;
        if (s.name != null) {
            String q = s.name.toLowerCase(Locale.ROOT);
            List<String> all = new ArrayList<>();
            if (e instanceof Player p) all.add(p.getGameProfile().name());
            for (Component c : names(mc, e).values()) all.add(Texts.plain(c));
            if (all.stream().noneMatch(x -> x.toLowerCase(Locale.ROOT).contains(q))) return false;
        }
        return true;
    }

    private static List<Entity> near(Minecraft mc, Selector s) {
        List<Entity> out = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (matches(mc, e, s) && distance(mc, e) <= s.maxDistance) out.add(e);
        }
        out.sort(Comparator.comparingDouble(e -> distance(mc, e)));
        return out;
    }

    private static Entity find(Minecraft mc, Selector s) throws ToolException {
        if (s.empty()) throw new ToolException("Pass id, name or type.");
        List<Entity> found = near(mc, s);
        if (found.isEmpty()) {
            throw new ToolException("No entity matches " + s + " within " + s.maxDistance + " blocks. " + BlockTools.MOVE_HINT);
        }
        return found.getFirst();
    }

    static JsonObject describe(Minecraft mc, Entity e, boolean tagged) {
        JsonObject o = new JsonObject();
        o.addProperty("id", e.getId());
        o.addProperty("type", type(e));
        if (e instanceof Player p) o.addProperty("username", p.getGameProfile().name());
        names(mc, e).forEach((k, v) -> o.addProperty(k, Texts.render(v, tagged)));
        if (e instanceof ItemEntity item) {
            ItemStack s = item.getItem();
            o.addProperty("item", s.getCount() + " " + Items.id(s).replaceFirst("^minecraft:", ""));
        }
        if (e instanceof Display.ItemDisplay d) {
            ItemStack s = ((ItemDisplayAccessor) d).advanceddummy$getItemStack();
            if (!s.isEmpty()) o.addProperty("item", Items.describe(s, tagged));
        }
        if (e instanceof Display.BlockDisplay d) {
            o.addProperty("block", BlockTools.stateString(((BlockDisplayAccessor) d).advanceddummy$getBlockState()));
        }
        if (e instanceof Interaction i) {
            InteractionAccessor ia = (InteractionAccessor) i;
            o.addProperty("size", BlockTools.round(ia.advanceddummy$getWidth()) + "x" + BlockTools.round(ia.advanceddummy$getHeight()));
        }
        JsonObject pos = new JsonObject();
        pos.addProperty("x", BlockTools.round(e.getX()));
        pos.addProperty("y", BlockTools.round(e.getY()));
        pos.addProperty("z", BlockTools.round(e.getZ()));
        o.add("position", pos);
        o.addProperty("distance", BlockTools.round(distance(mc, e)));
        if (e instanceof LivingEntity l && !(e instanceof Player)) o.addProperty("health", BlockTools.round(l.getHealth()));
        return o;
    }

    private static String label(Minecraft mc, Entity e) {
        Map<String, Component> n = names(mc, e);
        String shown = n.isEmpty() ? (e instanceof Player p ? p.getGameProfile().name() : "") : Texts.plain(n.values().iterator().next());
        return type(e) + " " + Texts.quote(shown) + " (id " + e.getId() + ")";
    }

    private static void checkReach(Minecraft mc, Entity e) throws ToolException {
        if (!mc.player.isWithinEntityInteractionRange(e, 0)) {
            throw new ToolException(String.format(Locale.ROOT, "Out of reach: %s is %.2f blocks from the eyes (reach %.1f). %s",
                    label(mc, e), distance(mc, e), mc.player.entityInteractionRange(), BlockTools.MOVE_HINT));
        }
    }

    /** 看向實體中心，回傳視線打到碰撞箱的點（遊戲右鍵實體時送出的位置）。 */
    private static EntityHitResult aim(Minecraft mc, Entity e) {
        AABB box = e.getBoundingBox();
        Vec3 center = box.getCenter();
        BlockTools.lookAt(mc, center);
        Vec3 eye = mc.player.getEyePosition();
        Vec3 end = eye.add(center.subtract(eye).scale(2));
        return new EntityHitResult(e, box.clip(eye, end).orElse(center));
    }

    /** 像遊戲處理右鍵實體一樣：先主手、再副手，直到有一隻手被處理。 */
    private static void use(Minecraft mc, EntityHitResult hit) {
        for (InteractionHand hand : InteractionHand.values()) {
            InteractionResult r = mc.gameMode.interact(mc.player, hit.getEntity(), hit, hand);
            if (r.consumesAction()) return;
        }
    }

    private static void attack(Minecraft mc, Entity e) {
        mc.gameMode.attack(mc.player, e);
        mc.player.swing(InteractionHand.MAIN_HAND, mc.player.getMainHandItem().getAttackAnimation(), false);
        mc.player.connection.send(ServerboundPunchPacket.INSTANCE);
    }

    private static Map<String, Integer> countItems(Minecraft mc) {
        Map<String, Integer> m = new LinkedHashMap<>();
        var inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty()) m.merge(Items.id(s).replaceFirst("^minecraft:", ""), s.getCount(), Integer::sum);
        }
        // 交易視窗開著時，放在付款格與游標上的物品仍屬於玩家（關閉視窗時會回到背包）
        List<ItemStack> pending = new ArrayList<>();
        if (merchant(mc) != null) {
            pending.add(merchant(mc).getSlot(0).getItem());
            pending.add(merchant(mc).getSlot(1).getItem());
        }
        pending.add(mc.player.containerMenu.getCarried());
        for (ItemStack s : pending) {
            if (!s.isEmpty()) m.merge(Items.id(s).replaceFirst("^minecraft:", ""), s.getCount(), Integer::sum);
        }
        return m;
    }

    private static JsonObject gained(Map<String, Integer> before, Map<String, Integer> after) {
        JsonObject o = new JsonObject();
        Set<String> keys = new HashSet<>(before.keySet());
        keys.addAll(after.keySet());
        for (String k : keys.stream().sorted().toList()) {
            int d = after.getOrDefault(k, 0) - before.getOrDefault(k, 0);
            if (d != 0) o.addProperty(k, d);
        }
        return o;
    }

    // ---- 工具 ----

    private ToolResult listEntities(Args a) throws Exception {
        Selector s = new Selector(null, a.optString("name", null), a.optString("type", null), a.optDouble("maxDistance", 16, 1, 64));
        int limit = (int) a.optLong("limit", 20, 1, 100);
        boolean tagged = tagged(a);
        return json(onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            List<Entity> list = near(mc, s);
            JsonObject o = new JsonObject();
            o.addProperty("total", list.size());
            JsonArray arr = new JsonArray();
            for (Entity e : list.subList(0, Math.min(limit, list.size()))) arr.add(describe(mc, e, tagged));
            o.add("entities", arr);
            return o;
        }));
    }

    private ToolResult interactEntity(Args a) throws Exception {
        Selector s = Selector.of(a);
        boolean attack = "attack".equals(a.optString("action", "use"));
        long settle = a.optLong("settleMs", 1000, 0, 30_000);
        boolean tagged = tagged(a);
        Object[] prep = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            Entity e = find(mc, s);
            checkReach(mc, e);
            EntityHitResult hit = aim(mc, e);
            return new Object[] {hit, label(mc, e), WindowSnapshot.take(mc)};
        });
        EntityHitResult hit = (EntityHitResult) prep[0];
        WindowSnapshot before = (WindowSnapshot) prep[2];
        sleep(150);
        long cursor = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            long c = log.lastId();
            if (attack) attack(mc, hit.getEntity());
            else use(mc, hit);
            return c;
        });
        sleep(settle);
        String after = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            Entity now = mc.level.getEntity(hit.getEntity().getId());
            return (now != null ? "\nentity now: " + BlockTools.COMPACT.toJson(describe(mc, now, tagged)) : "\nentity is gone.")
                    + before.changes(mc, tagged);
        });
        return ToolResult.text((attack ? "Attacked " : "Right-clicked ") + prep[1] + ". cursor=" + cursor + after + "\n"
                + messages(log, cursor, tagged));
    }

    private static MerchantMenu merchant(Minecraft mc) {
        return mc.player != null && mc.player.containerMenu instanceof MerchantMenu m ? m : null;
    }

    private static JsonArray offers(MerchantMenu menu, boolean tagged) {
        JsonArray arr = new JsonArray();
        int i = 1;
        for (MerchantOffer offer : menu.getOffers()) {
            JsonObject o = new JsonObject();
            o.addProperty("index", i++);
            JsonArray cost = new JsonArray();
            cost.add(brief(offer.getCostA()));
            if (!offer.getCostB().isEmpty()) cost.add(brief(offer.getCostB()));
            o.add("cost", cost);
            o.addProperty("result", Items.describe(offer.getResult(), tagged));
            o.addProperty("uses", offer.getUses() + "/" + offer.getMaxUses());
            o.addProperty("disabled", offer.isOutOfStock());
            arr.add(o);
        }
        return arr;
    }

    private static String brief(ItemStack s) {
        return s.getCount() + " " + Items.id(s).replaceFirst("^minecraft:", "");
    }

    private ToolResult trade(Args a) throws Exception {
        Selector s = Selector.of(a);
        Integer tradeIndex = a.has("tradeIndex") ? (int) a.optLong("tradeIndex", 1, 1, 64) : null;
        int times = (int) a.optLong("times", 1, 1, 64);
        boolean keepOpen = a.optBool("keepOpen", false);
        boolean tagged = tagged(a);
        long cursor = log.lastId();
        try {
            boolean needOpen = onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                requireInWorld(mc);
                return !s.empty() || merchant(mc) == null;
            });
            if (needOpen) {
                EntityHitResult hit = onClient(() -> {
                    Minecraft mc = Minecraft.getInstance();
                    Entity e;
                    if (!s.empty()) {
                        e = find(mc, s);
                    } else {
                        e = near(mc, new Selector(null, null, null, s.maxDistance)).stream()
                                .filter(x -> type(x).equals("villager") || type(x).equals("wandering_trader")).findFirst()
                                .orElseThrow(() -> new ToolException("No merchant window is open and no villager or wandering trader is "
                                        + "within " + s.maxDistance + " blocks."));
                    }
                    checkReach(mc, e);
                    if (openMenu(mc) != null) mc.player.closeContainer();
                    return aim(mc, e);
                });
                sleep(150);
                onClient(() -> {
                    use(Minecraft.getInstance(), hit);
                    return null;
                });
                long deadline = System.currentTimeMillis() + 3000;
                while (System.currentTimeMillis() < deadline
                        && !onClient(() -> merchant(Minecraft.getInstance()) != null && !merchant(Minecraft.getInstance()).getOffers().isEmpty())) {
                    sleep(50);
                }
                if (!onClient(() -> merchant(Minecraft.getInstance()) != null)) {
                    String window = onClient(() -> WindowSnapshot.take(Minecraft.getInstance()).menu() != null
                            ? "\nwindow opened: " + describeWindow(Minecraft.getInstance(), tagged).strip() : "");
                    throw new ToolException("No trade window opened." + window + "\n" + messages(log, cursor, tagged));
                }
            }
            JsonObject listing = onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                MerchantMenu m = merchant(mc);
                JsonObject o = new JsonObject();
                o.addProperty("title", mc.gui.screen() != null ? Texts.render(mc.gui.screen().getTitle(), tagged) : "");
                o.add("offers", offers(m, tagged));
                return o;
            });
            if (tradeIndex == null) return json(listing);
            int count = listing.getAsJsonArray("offers").size();
            if (tradeIndex > count) throw new ToolException("There is no offer " + tradeIndex + "; there are " + count + ".");
            int idx = tradeIndex - 1;
            Map<String, Integer> before = onClient(() -> countItems(Minecraft.getInstance()));
            int done = 0;
            String stop = "";
            for (int i = 0; i < times; i++) {
                // 和點擊交易清單相同：選擇報價，把背包裡的材料放進付款格
                onClient(() -> {
                    Minecraft mc = Minecraft.getInstance();
                    MerchantMenu m = merchant(mc);
                    if (m == null) throw new ToolException("The trade window was closed.");
                    m.setSelectionHint(idx);
                    m.tryMoveItems(idx);
                    mc.player.connection.send(new ServerboundSelectTradePacket(idx));
                    return null;
                });
                sleep(300);
                String result = onClient(() -> {
                    Minecraft mc = Minecraft.getInstance();
                    MerchantMenu m = merchant(mc);
                    if (m == null) return "the trade window was closed";
                    if (m.getSlot(2).getItem().isEmpty()) return "empty";
                    mc.gameMode.handleContainerInput(m.containerId, 2, 0, ContainerInput.PICKUP, mc.player);
                    return depositCursor(mc, m) ? "" : "the inventory is full";
                });
                if ("empty".equals(result)) {
                    stop = done == 0 ? "the result slot stayed empty (missing cost items, or the offer is sold out)" : "the result slot is empty now";
                    break;
                }
                if (!result.isEmpty()) {
                    stop = result;
                    break;
                }
                done++;
                sleep(100);
            }
            sleep(500);
            int finalDone = done;
            String stopText = stop;
            return onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                String offer = BlockTools.COMPACT.toJson(listing.getAsJsonArray("offers").get(idx));
                return ToolResult.text("Traded offer " + tradeIndex + " " + finalDone + " of " + times + " time(s)"
                        + (stopText.isEmpty() ? "" : "; stopped: " + stopText) + ". cursor=" + cursor + "\noffer: " + offer
                        + "\ninventory change: " + BlockTools.COMPACT.toJson(gained(before, countItems(mc))) + "\n"
                        + messages(log, cursor, tagged));
            });
        } finally {
            if (!keepOpen) {
                onClient(() -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (merchant(mc) != null) mc.player.closeContainer();
                    return null;
                });
            }
        }
    }

    /** 把游標上的物品放進視窗中玩家背包的部分（先找同種可疊加的格子，再找空格）。 */
    private static boolean depositCursor(Minecraft mc, MerchantMenu m) {
        ItemStack held = m.getCarried();
        if (held.isEmpty()) return true;
        int target = -1;
        for (int i = 3; i < m.slots.size(); i++) {
            Slot slot = m.slots.get(i);
            ItemStack s = slot.getItem();
            if (!s.isEmpty() && ItemStack.isSameItemSameComponents(s, held) && s.getCount() + held.getCount() <= s.getMaxStackSize()) {
                target = i;
                break;
            }
        }
        if (target < 0) {
            for (int i = 3; i < m.slots.size(); i++) {
                if (m.slots.get(i).getItem().isEmpty()) {
                    target = i;
                    break;
                }
            }
        }
        if (target < 0) return false;
        mc.gameMode.handleContainerInput(m.containerId, target, 0, ContainerInput.PICKUP, mc.player);
        return true;
    }

    private ToolResult fish(Args a) throws Exception {
        boolean point = a.has("x") || a.has("y") || a.has("z");
        if (point && !(a.has("x") && a.has("y") && a.has("z"))) throw new ToolException("Pass x, y and z together.");
        Vec3 target = point ? new Vec3(a.optDouble("x", 0, -30_000_000, 30_000_000), a.optDouble("y", 0, -2048, 2048),
                a.optDouble("z", 0, -30_000_000, 30_000_000)) : null;
        long timeout = a.optLong("timeoutMs", 45_000, 1000, 120_000);
        boolean tagged = tagged(a);
        onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            if (!Items.id(mc.player.getMainHandItem()).equals("minecraft:fishing_rod")) {
                ItemTools.equipToHand(mc, ItemTools.findItem(mc, "fishing_rod"));
            }
            if (target != null) BlockTools.lookAt(mc, target);
            return null;
        });
        sleep(200);
        Object[] r = onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            requireInWorld(mc);
            Set<Integer> ids = new HashSet<>();
            for (Entity e : mc.level.entitiesForRendering()) ids.add(e.getId());
            long c = log.lastId();
            Map<String, Integer> before = countItems(mc);
            if (mc.player.fishing == null) mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            return new Object[] {c, before, ids};
        });
        long cursor = (Long) r[0];
        @SuppressWarnings("unchecked")
        Map<String, Integer> before = (Map<String, Integer>) r[1];
        @SuppressWarnings("unchecked")
        Set<Integer> beforeIds = (Set<Integer>) r[2];

        String result;
        long deadline = System.currentTimeMillis() + timeout;
        String state = "waiting";
        while (true) {
            state = onClient(() -> {
                var hook = Minecraft.getInstance().player.fishing;
                if (hook == null) return "gone";
                return ((FishingHookAccessor) hook).advanceddummy$biting() ? "bite" : "waiting";
            });
            if (!state.equals("waiting") || System.currentTimeMillis() > deadline) break;
            sleep(50);
        }
        // 收竿（浮標下沉、逾時，都和玩家一樣再按一次右鍵）
        boolean hookOut = onClient(() -> Minecraft.getInstance().player.fishing != null);
        if (hookOut) {
            onClient(() -> {
                Minecraft mc = Minecraft.getInstance();
                mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                return null;
            });
        }
        result = switch (state) {
            case "bite" -> "Caught something.";
            case "gone" -> "No catch: the bobber disappeared (it did not land in water, or the line broke).";
            default -> "No catch: nothing bit within " + timeout + " ms.";
        };
        if (state.equals("bite")) {
            long until = System.currentTimeMillis() + 3000;
            while (System.currentTimeMillis() < until
                    && onClient(() -> gained(before, countItems(Minecraft.getInstance())).isEmpty())) {
                sleep(100);
            }
        }
        sleep(1000);
        return onClient(() -> {
            Minecraft mc = Minecraft.getInstance();
            JsonObject change = gained(before, countItems(mc));
            JsonArray lying = new JsonArray();
            if (change.isEmpty()) {
                for (Entity e : mc.level.entitiesForRendering()) {
                    if (e instanceof ItemEntity && !beforeIds.contains(e.getId())) lying.add(describe(mc, e, false));
                }
            }
            return ToolResult.text(result + " cursor=" + cursor + "\ninventory change: " + BlockTools.COMPACT.toJson(change)
                    + (lying.isEmpty() ? "" : "\ncatch on the ground (not picked up; teleport onto it): " + BlockTools.COMPACT.toJson(lying))
                    + "\n" + messages(log, cursor, tagged));
        });
    }
}
