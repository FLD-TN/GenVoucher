package com.dex.genvoucher;

import com.dex.gencore.api.GenMenuApi;
import com.dex.gencore.config.Cfg;
import com.dex.gencore.config.Messages;
import com.dex.gencore.util.Text;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.command.PluginCommand;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * GenVoucher: items held in hand and right clicked for rewards (owner 22/11/2026): Hòm KOTH, Hòm Bang Hội Chiến,
 * random generator / totem vouchers, set vouchers. Rewards are real GenCore / GenItems items; what does not fit in the
 * inventory drops at the player's feet. Not usable in combat.
 */
public final class GenVoucherPlugin extends JavaPlugin {

    /** Default voucher files, written when the vouchers folder is created. */
    static final List<String> DEFAULTS = List.of("hom-koth", "hom-bang-hoi-chien", "may-thuong", "may-hiem",
            "may-su-thi", "may-huyen-thoai", "totem-ngau-nhien", "bo-koth-dac-biet",
            "phieu-kit-legend", "phieu-kit-champion", "phieu-kit-zeus", "phieu-kit-ultimate",
            "warlord-conqueror", "warlord-vanguard", "warlord-weapon", "warlord-gear",
            "phieu-premium-pass", "goi-buff", "goi-qua-ngau-nhien",
            "phieu-hoa-tiet-ngau-nhien", "phieu-hoa-tiet-host", "phieu-hoa-tiet-shaper", "phieu-hoa-tiet-wild",
            "warlord-upgrade", "tui-do-boss", "hom-cau-ca-dong", "hom-cau-ca-bac", "hom-cau-ca-vang",
            "tui-do-boss-top2", "tui-do-boss-top3", "tui-do-boss-top4", "tui-do-boss-top5",
            "tui-do-noel", "goi-bom-noel", "frostbound-set");
    /** The defaults of 0.1.0 (a server that has its vouchers folder already got them). */
    private static final List<String> FIRST_DEFAULTS = DEFAULTS.subList(0, 8);

    private NamespacedKey key;
    private volatile Cfg cfg;
    private volatile Cfg gui;
    private volatile Messages messages;
    private volatile Map<String, Voucher> vouchers = Map.of();
    private final Map<String, Long> cooldowns = new HashMap<>();

    @Override
    public void onEnable() {
        key = new NamespacedKey(this, "id");
        reload();
        getServer().getPluginManager().registerEvents(new VoucherListener(this), this);
        PluginCommand c = getCommand("genvoucher");
        if (c != null) {
            Commands cmd = new Commands(this);
            c.setExecutor(cmd);
            c.setTabCompleter(cmd);
        }
        getLogger().info("GenVoucher " + getPluginMeta().getVersion() + " enabled: " + vouchers.size() + " voucher(s)");
    }

    /**
     * Each default voucher file is written once: a new default (a jar update, e.g. the kit vouchers of 29/11/2026)
     * reaches a server that has its folder already, a file the owner deleted is not written again
     * (vouchers/.defaults lists what was offered).
     */
    private void offerDefaults(File dir) {
        File list = new File(dir, ".defaults");
        java.util.Set<String> offered = new java.util.LinkedHashSet<>();
        try {
            if (list.isFile()) {
                for (String l : java.nio.file.Files.readAllLines(list.toPath())) if (!l.isBlank()) offered.add(l.trim());
            } else if (dir.isDirectory()) {
                offered.addAll(FIRST_DEFAULTS);
            }
        } catch (java.io.IOException ex) {
            getLogger().warning("Cannot read vouchers/.defaults: " + ex.getMessage());
        }
        boolean changed = false;
        for (String id : DEFAULTS) {
            if (offered.contains(id)) continue;
            if (!new File(dir, id + ".yml").isFile()) saveResource("vouchers/" + id + ".yml", false);
            offered.add(id);
            changed = true;
        }
        if (!changed) return;
        try {
            dir.mkdirs();
            java.nio.file.Files.write(list.toPath(), offered);
        } catch (java.io.IOException ex) {
            getLogger().warning("Cannot write vouchers/.defaults: " + ex.getMessage());
        }
    }

    public void reload() {
        cfg = Cfg.load(this, "config.yml");
        gui = Cfg.load(this, "gui.yml");
        messages = new Messages(Cfg.load(this, "messages.yml"));
        File dir = new File(getDataFolder(), "vouchers");
        offerDefaults(dir);
        Upgrade.vouchers(this, dir);
        Map<String, Voucher> out = new LinkedHashMap<>();
        Map<String, String> rewardsFrom = new LinkedHashMap<>();
        File[] files = dir.listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".yml"));
        if (files != null) {
            java.util.Arrays.sort(files);
            for (File f : files) {
                String id = f.getName().substring(0, f.getName().length() - 4).toLowerCase(Locale.ROOT);
                Cfg c = Cfg.load(this, "vouchers/" + f.getName());
                out.put(id, Voucher.read(id, c, getLogger()));
                String from = c.str("rewards-from", "").trim().toLowerCase(Locale.ROOT);
                if (!from.isEmpty()) rewardsFrom.put(id, from);
            }
        }
        // rewards-from: <id> = use that voucher's reward list (its own rewards: are ignored), one level only
        for (Map.Entry<String, String> e : rewardsFrom.entrySet()) {
            Voucher src = out.get(e.getValue());
            if (src == null || rewardsFrom.containsKey(e.getValue())) {
                getLogger().warning("[vouchers/" + e.getKey() + ".yml] rewards-from: '" + e.getValue()
                        + "' is not a voucher with its own rewards, left as is");
                continue;
            }
            out.put(e.getKey(), out.get(e.getKey()).withRewards(src.rewards()));
        }
        vouchers = out;
    }

    public Cfg cfg() {
        return cfg;
    }

    public Cfg gui() {
        return gui;
    }

    public Messages messages() {
        return messages;
    }

    public Map<String, Voucher> vouchers() {
        return vouchers;
    }

    public Voucher voucher(String id) {
        return id == null ? null : vouchers.get(id.toLowerCase(Locale.ROOT));
    }

    // ------------------------------------------------------------------ items

    /** The voucher item: name, the voucher's lore, the reward list and the click lines. */
    public ItemStack item(Voucher v, int amount) {
        ItemStack it = new ItemStack(material(v.material(), Material.PAPER), Math.max(1, Math.min(64, amount)));
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Text.color(v.name()));
        List<String> lore = new ArrayList<>(v.loreTop());
        lore.addAll(rewardLore(v));
        lore.addAll(gui.list("voucher.click-lines"));
        meta.lore(Text.color(lore));
        if (v.glint()) meta.setEnchantmentGlintOverride(true);
        if (!v.itemModel().isEmpty()) {
            NamespacedKey m = NamespacedKey.fromString(v.itemModel().toLowerCase(Locale.ROOT));
            if (m != null) meta.setItemModel(m);
        }
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, v.id());
        it.setItemMeta(meta);
        return it;
    }

    /** "Có thể nhận:" + every reward name (LOOTBOX also says how many rewards it gives). */
    private List<String> rewardLore(Voucher v) {
        List<String> out = new ArrayList<>();
        if (!v.showRewards()) {
            out.add("");
            if (!v.loreBottom().isEmpty()) {
                out.addAll(v.loreBottom());
                out.add("");
            }
            return out;
        }
        String line = v.rewardLine() != null ? v.rewardLine() : gui.str("voucher.reward-line", " &8- &f%amount%x %item%");
        String head = switch (v.type()) {
            case LOOTBOX -> Text.fill(gui.str("voucher.lootbox-head", "&7Mở ra &f%picks% &7phần thưởng trong:"),
                    "picks", v.picks());
            case RANDOM -> gui.str("voucher.random-head", "&7Nhận ngẫu nhiên 1 trong:");
            case FIXED -> gui.str("voucher.fixed-head", "&7Nhận được:");
        };
        if (v.contentsHead() != null) head = v.contentsHead();
        out.add("");
        out.add(head);
        int max = gui.integer("voucher.max-lines", 10);
        int shown = 0;
        for (Voucher.Reward r : v.rewards()) {
            if (shown++ >= max) {
                out.add(Text.fill(gui.str("voucher.more-line", "&7... và &f%count% &7món khác"),
                        "count", v.rewards().size() - max));
                break;
            }
            // a kit (owner 29/11/2026, Pika kit vouchers): every item of the kit
            List<ItemStack> kitItems = kitItems(r);
            if (kitItems != null) {
                for (ItemStack k : kitItems) {
                    out.add(Text.fill(line, "amount", k.getAmount(), "item", name(k)));
                }
                continue;
            }
            ItemStack shownItem = display(r, null);
            out.add(Text.fill(line, "amount", r.amountText(), "item", r.loreName().isEmpty() ? name(shownItem) : r.loreName()));
            // owner 29/11/2026 (Pika bundles): the enchants of each gear item under it, server enchant colours
            if (r.kind().equals("gear") && !r.enchants().isEmpty()) out.addAll(enchantLines(r.enchants()));
            // owner 30/11/2026: set pieces (gear-template) list the enchants of the GenItems template too
            if (r.kind().equals("gear-template") && shownItem != null && !shownItem.getEnchantments().isEmpty()) {
                Map<String, Integer> ench = new java.util.LinkedHashMap<>();
                shownItem.getEnchantments().entrySet().stream()
                        .sorted((a, b) -> enchantOrder(a.getKey().getKey().getKey()) - enchantOrder(b.getKey().getKey().getKey()))
                        .forEach(e -> ench.put(e.getKey().getKey().getKey(), e.getValue()));
                out.addAll(enchantLines(ench));
            }
        }
        out.add("");
        // lore-bottom: after the reward list (set boosts of a set voucher...)
        if (!v.loreBottom().isEmpty()) {
            out.addAll(v.loreBottom());
            out.add("");
        }
        return out;
    }

    /** Protection / Sharpness first, Unbreaking after, the rest at the end (template enchants come unordered). */
    private static int enchantOrder(String key) {
        return switch (key) {
            case "protection", "sharpness", "power" -> 0;
            case "unbreaking" -> 1;
            default -> 2;
        };
    }

    /** The enchants of a gear reward, full names in the colours of GenEnchant, voucher.enchants-per-line per line. */
    private List<String> enchantLines(Map<String, Integer> enchants) {
        var rules = GenMenuApi.enchantRules();
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Integer> e : enchants.entrySet()) {
            String key = e.getKey();
            String full = rules == null ? null : rules.displayName(key);
            String color = "&f";
            if (full != null) {
                var m = java.util.regex.Pattern.compile("^((?:&#[0-9A-Fa-f]{6}|&[0-9a-fk-orA-FK-OR])+)").matcher(full);
                if (m.find()) color = m.group(1);
            }
            // full names (owner 30/11/2026: short ones like Unb / FA nobody understands), voucher.enchant-names to rename
            String shown = gui.str("voucher.enchant-names." + key, full == null ? key : Text.plain(full));
            parts.add(color + shown + (e.getValue() > 1 ? " " + e.getValue() : ""));
        }
        // Pika: "(Sharpness 5, Unbreaking 5, ...)" under the item, wrapped every enchants-per-line names
        int per = Math.max(1, gui.integer("voucher.enchants-per-line", 2));
        String sep = gui.str("voucher.enchant-separator", "&8, ");
        List<String> out = new ArrayList<>();
        for (int i = 0; i < parts.size(); i += per) {
            boolean first = i == 0;
            boolean last = i + per >= parts.size();
            String joined = String.join(sep, parts.subList(i, Math.min(parts.size(), i + per)));
            String text = (first ? gui.str("voucher.enchant-open", "&8(") : " ") + joined
                    + (last ? gui.str("voucher.enchant-close", "&8)") : sep.trim());
            out.add(gui.str("voucher.enchant-indent", "    ") + text);
        }
        return out;
    }

    /** The voucher id of an item, {@code null} when it is not a voucher. */
    public String idOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    /** The item a reward gives ({@code owner} null = a menu copy). {@code null} for command rewards. */
    ItemStack build(Voucher.Reward r, int amount, UUID owner) {
        return switch (r.kind()) {
            case "gear" -> {
                ItemStack it = enchanted(new ItemStack(material(r.material(), Material.STONE)), r.enchants());
                yield owner == null ? GenMenuApi.gearLook(it) : GenMenuApi.gear(it, "voucher", owner);
            }
            case "gear-template" -> {
                String[] p = r.spec().split(":", 2);
                ItemStack it = p.length == 2 ? GenMenuApi.gearTemplate(p[0].trim().toUpperCase(Locale.ROOT), p[1].trim()) : null;
                if (it == null) yield null;
                yield owner == null ? GenMenuApi.gearLook(it) : GenMenuApi.gear(it, "voucher", owner);
            }
            case "gencore" -> {
                String[] p = r.spec().split("\\s+", 2);
                yield GenMenuApi.item(p[0], p.length > 1 ? p[1] : null, amount);
            }
            case "voucher" -> {
                Voucher inner = voucher(r.spec());
                yield inner == null ? null : item(inner, amount);
            }
            case "item" -> {
                ItemStack it = enchanted(new ItemStack(material(r.material(), Material.STONE), Math.min(64, amount)), r.enchants());
                yield it;
            }
            default -> null;
        };
    }

    /** What a reward looks like in menus and lore. */
    ItemStack display(Voucher.Reward r, Integer amount) {
        if (r.kind().equals("kit")) {
            var k = GenMenuApi.kitPreview(r.spec().toLowerCase(Locale.ROOT));
            if (k != null && r.displayName().isEmpty()) {
                ItemStack it = new ItemStack(k.icon() == null ? Material.CHEST : k.icon());
                ItemMeta meta = it.getItemMeta();
                meta.displayName(Text.color(k.name()));
                it.setItemMeta(meta);
                return it;
            }
        }
        ItemStack it = r.kind().equals("command") || r.kind().equals("kit") ? null
                : build(r, amount == null ? r.minAmount() : amount, null);
        if (it == null) {
            it = new ItemStack(material(r.displayMaterial(), Material.PAPER));
            ItemMeta meta = it.getItemMeta();
            meta.displayName(Text.color(r.displayName().isEmpty() ? "&f" + r.id() : r.displayName()));
            if (!r.displayLore().isEmpty()) meta.lore(Text.color(r.displayLore()));
            if (r.displayGlint()) meta.setEnchantmentGlintOverride(true);
            it.setItemMeta(meta);
        }
        return it;
    }

    private static ItemStack enchanted(ItemStack it, Map<String, Integer> enchants) {
        for (Map.Entry<String, Integer> e : enchants.entrySet()) {
            Enchantment en = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(e.getKey()));
            if (en != null) it.addUnsafeEnchantment(en, Math.max(1, e.getValue()));
        }
        return it;
    }

    static Material material(String name, Material fallback) {
        Material m = name == null ? null : Material.matchMaterial(name.trim());
        return m == null || !m.isItem() ? fallback : m;
    }

    /** Legacy (&) name of an item: its display name, else the vanilla name. */
    /** The items of a kit reward (copies, read only), {@code null} for other rewards or an unknown kit. */
    List<ItemStack> kitItems(Voucher.Reward r) {
        if (!r.kind().equals("kit")) return null;
        var k = GenMenuApi.kitPreview(r.spec().toLowerCase(Locale.ROOT));
        if (k == null || k.items().isEmpty()) return null;
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack it : k.items()) if (it != null) out.add(it.clone());
        return out;
    }

    static String name(ItemStack it) {
        if (it == null) return "?";
        ItemMeta meta = it.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            return LegacyComponentSerializer.legacyAmpersand().serialize(meta.displayName());
        }
        String raw = it.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        StringBuilder sb = new StringBuilder("&f");
        for (String w : raw.split(" ")) {
            if (w.isEmpty()) continue;
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' ');
        }
        return sb.toString().trim();
    }

    // ------------------------------------------------------------------ opening

    /** Rewards picked for one opening. */
    List<Voucher.Reward> roll(Voucher v, Player p) {
        List<Voucher.Reward> pool = new ArrayList<>();
        for (Voucher.Reward r : v.rewards()) {
            if (!r.ownedPermission().isEmpty() && p.hasPermission(r.ownedPermission())) continue;
            if (r.weight() > 0 || v.type() == Voucher.Type.FIXED) pool.add(r);
        }
        if (v.type() == Voucher.Type.FIXED) return pool;
        int n = v.type() == Voucher.Type.RANDOM ? 1 : v.picks();
        List<Voucher.Reward> out = new ArrayList<>();
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int i = 0; i < n && !pool.isEmpty(); i++) {
            int total = 0;
            for (Voucher.Reward r : pool) total += r.weight();
            if (total <= 0) break;
            int x = rnd.nextInt(total);
            for (Voucher.Reward r : pool) {
                x -= r.weight();
                if (x < 0) {
                    out.add(r);
                    if (v.unique()) pool.remove(r);
                    break;
                }
            }
        }
        return out;
    }

    /** Right click: checks, takes one voucher from the hand, gives the rewards. */
    public void open(Player p, Voucher v, org.bukkit.inventory.EquipmentSlot hand) {
        if (v.combatBlock() && GenMenuApi.inCombat(p)) {
            messages.send(p, "in-combat", "seconds", GenMenuApi.combatSecondsLeft(p));
            return;
        }
        String ck = p.getUniqueId() + ":" + v.id();
        long now = System.currentTimeMillis();
        Long until = cooldowns.get(ck);
        if (until != null && until > now) {
            messages.send(p, "cooldown", "seconds", (until - now + 999) / 1000);
            return;
        }
        if (v.rewards().isEmpty()) {
            messages.send(p, "empty");
            return;
        }
        ItemStack held = p.getInventory().getItem(hand);
        if (held == null || !v.id().equals(idOf(held))) return;
        List<Voucher.Reward> got = roll(v, p);
        // everything this voucher gives is owned already: the voucher stays
        if (got.isEmpty()) {
            if (v.ownedMessage().isEmpty()) {
                messages.send(p, "all-owned");
            } else {
                p.sendMessage(Text.color(messages.raw("prefix") + v.ownedMessage()));
            }
            return;
        }
        // amounts rolled before the space check: what is checked is what is given
        List<Integer> amounts = new ArrayList<>();
        for (Voucher.Reward r : got) {
            amounts.add(r.minAmount() == r.maxAmount() ? r.minAmount()
                    : ThreadLocalRandom.current().nextInt(r.minAmount(), r.maxAmount() + 1));
        }
        // owner 30/11/2026: a full bag cannot open a voucher (nothing drops on the ground), the voucher stays
        if (!fits(p, hand, got, amounts)) {
            messages.send(p, "inventory-full-open");
            p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }
        // the voucher goes first: no way to open it twice
        held.setAmount(held.getAmount() - 1);
        p.getInventory().setItem(hand, held.getAmount() <= 0 ? null : held);
        if (v.cooldownSeconds() > 0) cooldowns.put(ck, now + v.cooldownSeconds() * 1000L);
        cooldowns.values().removeIf(u -> u <= now);

        messages.send(p, "opened", "voucher", v.name());
        boolean dropped = false;
        for (int ri = 0; ri < got.size(); ri++) {
            Voucher.Reward r = got.get(ri);
            int amount = amounts.get(ri);
            String itemName;
            if (r.kind().equals("kit")) {
                // GenKits gives the kit (its look, its origin tag); once per voucher opened
                String kit = r.spec().toLowerCase(Locale.ROOT);
                for (int i = 0; i < Math.max(1, amount); i++) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "genkits give " + p.getName() + " " + kit);
                }
                itemName = name(display(r, amount));
            } else if (r.kind().equals("command")) {
                for (String c : r.commands()) {
                    if (c.isBlank()) continue;
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), Text.fill(c, "player", p.getName(), "amount", amount));
                }
                itemName = name(display(r, amount));
            } else {
                ItemStack it = build(r, amount, p.getUniqueId());
                if (it == null) {
                    getLogger().warning("Voucher " + v.id() + ": reward " + r.id() + " gives nothing (wrong id?)");
                    continue;
                }
                itemName = name(it);
                // unstackable GenCore items come one at a time: hand out as many copies
                int copies = it.getAmount() >= amount ? 1 : amount;
                for (int i = 0; i < copies; i++) dropped |= give(p, it.clone());
            }
            messages.send(p, "reward-line", "amount", amount, "item", itemName);
            if (r.rare()) messages.broadcast("rare-broadcast", "player", p.getName(), "item", itemName, "voucher", v.name());
        }
        if (dropped) messages.send(p, "inventory-full");
        p.playSound(p.getLocation(), cfg.str("open-sound", "entity.player.levelup").toLowerCase(Locale.ROOT), 1f, 1.2f);
    }

    /**
     * Whether every item of the rolled rewards fits into the bag once the voucher is gone: tried on a copy of the
     * bag. Commands (permissions) take no room; a kit counts with its items.
     */
    private boolean fits(Player p, org.bukkit.inventory.EquipmentSlot hand, List<Voucher.Reward> got, List<Integer> amounts) {
        ItemStack[] bag = p.getInventory().getStorageContents();
        org.bukkit.inventory.Inventory sim = Bukkit.createInventory(null, 36);
        for (int i = 0; i < bag.length && i < 36; i++) sim.setItem(i, bag[i] == null ? null : bag[i].clone());
        if (hand == org.bukkit.inventory.EquipmentSlot.HAND) {
            int slot = p.getInventory().getHeldItemSlot();
            ItemStack h = sim.getItem(slot);
            if (h != null) {
                if (h.getAmount() <= 1) sim.setItem(slot, null);
                else h.setAmount(h.getAmount() - 1);
            }
        }
        for (int i = 0; i < got.size(); i++) {
            Voucher.Reward r = got.get(i);
            int amount = amounts.get(i);
            List<ItemStack> items = new ArrayList<>();
            if (r.kind().equals("kit")) {
                for (int n = 0; n < Math.max(1, amount); n++) for (ItemStack it : kitItems(r)) if (it != null) items.add(it.clone());
            } else if (!r.kind().equals("command")) {
                // no owner: only the look / stacking matters here, nothing is stamped
                ItemStack it = build(r, amount, null);
                if (it == null) continue;
                int copies = it.getAmount() >= amount ? 1 : amount;
                for (int n = 0; n < copies; n++) items.add(it.clone());
            }
            for (ItemStack it : items) if (!sim.addItem(it).isEmpty()) return false;
        }
        return true;
    }

    /** Into the inventory; what does not fit drops at the player's feet. True when something dropped. */
    boolean give(Player p, ItemStack it) {
        boolean dropped = false;
        for (ItemStack left : p.getInventory().addItem(it).values()) {
            Item e = p.getWorld().dropItem(p.getLocation(), left);
            e.setPickupDelay(0);
            e.setOwner(p.getUniqueId());
            dropped = true;
        }
        return dropped;
    }
}
