package com.dex.genvoucher;

import com.dex.gencore.config.Cfg;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/**
 * One voucher of {@code vouchers/<id>.yml}: LOOTBOX (N rewards by weight, duplicates allowed unless unique-picks),
 * RANDOM (one reward by weight) or FIXED (every reward).
 */
public record Voucher(String id, Type type, int picks, boolean unique, String material, String itemModel, String name,
                      List<String> loreTop, List<String> loreBottom, boolean glint, boolean combatBlock,
                      int cooldownSeconds, List<Reward> rewards, String contentsHead, String rewardLine,
                      boolean showRewards, String ownedMessage) {

    public enum Type { LOOTBOX, RANDOM, FIXED }

    /** Same voucher with the rewards of another one ({@code rewards-from}, owner 09/12/2026: boss bags per rank). */
    public Voucher withRewards(List<Reward> other) {
        return new Voucher(id, type, picks, unique, material, itemModel, name, loreTop, loreBottom, glint, combatBlock,
                cooldownSeconds, List.copyOf(other), contentsHead, rewardLine, showRewards, ownedMessage);
    }

    public int totalWeight() {
        int t = 0;
        for (Reward r : rewards) t += r.weight();
        return t;
    }

    static Voucher read(String id, Cfg c, Logger log) {
        Type type;
        try {
            type = Type.valueOf(c.str("type", "RANDOM").trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            log.warning("[vouchers/" + id + ".yml] unknown type '" + c.str("type", "") + "', using RANDOM");
            type = Type.RANDOM;
        }
        List<Reward> rewards = new ArrayList<>();
        for (String rid : c.keys("rewards")) {
            Cfg r = c.section("rewards." + rid);
            if (r == null) continue;
            Reward rw = Reward.read(id, rid, r, log);
            if (rw != null) rewards.add(rw);
        }
        return new Voucher(id, type, Math.max(1, c.integer("picks", 5)), c.bool("unique-picks", false),
                c.str("material", "PAPER"), c.str("item-model", "").trim(), c.str("name", id), c.list("lore-top"),
                c.list("lore-bottom"), c.bool("glint", false), c.bool("combat-block", true), Math.max(0, c.integer("cooldown-seconds", 0)),
                List.copyOf(rewards),
                // owner 30/11/2026 (Pika look): own head / reward line per voucher, show-rewards: false = only lore-top / -bottom
                c.has("contents-head") ? c.str("contents-head", "") : null,
                c.has("reward-line") ? c.str("reward-line", "") : null, c.bool("show-rewards", true),
                // sent instead of messages.yml all-owned when every reward is owned (owned-permission)
                c.str("owned-message", ""));
    }

    /** One reward line. {@code kind}: gear, gear-template, gencore, voucher, command, item, kit (GenKits kit id). */
    public record Reward(String id, int weight, String kind, String spec, int minAmount, int maxAmount, boolean rare,
                         String material, Map<String, Integer> enchants, String displayMaterial, String displayName,
                         List<String> commands, String ownedPermission, String loreName, List<String> displayLore,
                         boolean displayGlint) {

        static Reward read(String voucher, String id, Cfg r, Logger log) {
            String kind = null;
            String spec = "";
            for (String k : List.of("gear-template", "gencore", "voucher", "command", "kit", "gear", "item")) {
                if (r.has(k)) {
                    kind = k;
                    spec = k.equals("gear") || k.equals("item") ? r.str(k + ".material", r.str(k, "")) : r.str(k, "");
                    break;
                }
            }
            if (kind == null) {
                log.warning("[vouchers/" + voucher + ".yml] reward " + id + ": no gear / gear-template / gencore / voucher"
                        + " / command / kit / item, left out");
                return null;
            }
            String amount = r.str("amount", "1").trim();
            int min = 1;
            int max = 1;
            try {
                if (amount.contains("-")) {
                    String[] p = amount.split("-", 2);
                    min = Integer.parseInt(p[0].trim());
                    max = Integer.parseInt(p[1].trim());
                } else {
                    min = max = Integer.parseInt(amount);
                }
            } catch (NumberFormatException ex) {
                log.warning("[vouchers/" + voucher + ".yml] reward " + id + ": bad amount '" + amount + "', using 1");
            }
            min = Math.max(1, min);
            max = Math.max(min, max);
            Map<String, Integer> ench = new java.util.LinkedHashMap<>();
            String base = kind.equals("gear") || kind.equals("item") ? kind + ".enchants" : "enchants";
            for (String e : r.keys(base)) ench.put(e.toLowerCase(Locale.ROOT), r.integer(base + "." + e, 1));
            List<String> commands = kind.equals("command") ? (r.list("command").isEmpty()
                    ? List.of(r.str("command", "")) : r.list("command")) : List.of();
            return new Reward(id, Math.max(0, r.integer("weight", 1)), kind, spec.trim(), min, max, r.bool("rare", false),
                    kind.equals("gear") || kind.equals("item") ? r.str(kind + ".material", spec) : "",
                    Map.copyOf(ench), r.str("display.material", "PAPER"), r.str("display.name", ""), commands,
                    // owner 30/11/2026: owned-permission = left out for a player who has it (random Gói quà, Premium Pass);
                    // lore-name = the line in the voucher lore ("Money Buff (30 phút)")
                    r.str("owned-permission", "").trim(), r.str("lore-name", ""),
                    // display.lore / display.glint (owner 30/11/2026: the crate keys look like the real keys)
                    r.list("display.lore"), r.bool("display.glint", false));
        }

        public String amountText() {
            return minAmount == maxAmount ? String.valueOf(minAmount) : minAmount + "-" + maxAmount;
        }
    }
}
