package com.dex.genvoucher;

import com.dex.gencore.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /genvoucher give | preview | list | reload (genvoucher.admin; the console always). */
public final class Commands implements TabExecutor {

    private final GenVoucherPlugin plugin;

    public Commands(GenVoucherPlugin plugin) {
        this.plugin = plugin;
    }

    private static void say(CommandSender s, String text) {
        s.sendMessage(Text.color(text));
    }

    @Override
    public boolean onCommand(CommandSender s, Command command, String label, String[] a) {
        if (!s.hasPermission("genvoucher.admin")) {
            plugin.messages().send(s, "no-permission");
            return true;
        }
        String sub = a.length == 0 ? "help" : a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "give" -> {
                if (a.length < 3) {
                    say(s, "&#FF6B6B✘ /genvoucher give <người> <id> [số]");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(a[1]);
                Voucher v = plugin.voucher(a[2]);
                if (t == null || v == null) {
                    say(s, "&#FF6B6B✘ Người chơi không online hoặc không có voucher &f" + a[2]);
                    return true;
                }
                int n = 1;
                try {
                    n = a.length > 3 ? Math.max(1, Integer.parseInt(a[3])) : 1;
                } catch (NumberFormatException ignored) {
                    // 1
                }
                boolean dropped = false;
                while (n > 0) {
                    int stack = Math.min(64, n);
                    dropped |= plugin.give(t, plugin.item(v, stack));
                    n -= stack;
                }
                plugin.messages().send(t, "received", "voucher", v.name());
                if (dropped) plugin.messages().send(t, "inventory-full");
                if (s != t) say(s, "&#7CFC9A✔ Đã đưa &f" + v.id() + " &#7CFC9Acho &f" + t.getName());
            }
            case "preview" -> {
                Voucher v = a.length > 1 ? plugin.voucher(a[1]) : null;
                Player t = a.length > 2 ? Bukkit.getPlayerExact(a[2]) : s instanceof Player p ? p : null;
                if (v == null || t == null) {
                    say(s, "&#FF6B6B✘ /genvoucher preview <id> [người]");
                    return true;
                }
                new PreviewMenu(plugin, t, v, 0).open();
            }
            case "list" -> {
                for (Voucher v : plugin.vouchers().values()) {
                    say(s, "&7- &f" + v.id() + " &7" + v.type() + " (" + v.rewards().size() + " phần thưởng) " + v.name());
                }
            }
            case "reload" -> {
                plugin.reload();
                say(s, "&#7CFC9A✔ Đã tải lại GenVoucher (" + plugin.vouchers().size() + " voucher)");
            }
            default -> {
                say(s, "&#FFD166GenVoucher");
                say(s, "&e/genvoucher give <người> <id> [số] &7- đưa voucher");
                say(s, "&e/genvoucher preview <id> [người] &7- xem phần thưởng");
                say(s, "&e/genvoucher list &7| &ereload");
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command command, String alias, String[] a) {
        List<String> out = new ArrayList<>();
        if (!s.hasPermission("genvoucher.admin")) return out;
        if (a.length == 1) {
            out.addAll(List.of("give", "preview", "list", "reload"));
        } else if (a.length == 2 && a[0].equalsIgnoreCase("give")) {
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        } else if ((a.length == 3 && a[0].equalsIgnoreCase("give")) || (a.length == 2 && a[0].equalsIgnoreCase("preview"))) {
            out.addAll(plugin.vouchers().keySet());
        }
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
}
