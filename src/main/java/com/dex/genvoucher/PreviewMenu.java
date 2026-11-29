package com.dex.genvoucher;

import com.dex.gencore.gui.Gui;
import com.dex.gencore.gui.Icons;
import com.dex.gencore.gui.Layout;
import com.dex.gencore.util.Text;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** The rewards of a voucher with their chance, page by page (layout of gui.yml preview). */
public final class PreviewMenu extends Gui {

    private final GenVoucherPlugin plugin;
    private final Voucher voucher;
    private final Layout layout;
    private int page;

    public PreviewMenu(GenVoucherPlugin plugin, Player viewer, Voucher voucher, int page) {
        super(viewer);
        this.plugin = plugin;
        this.voucher = voucher;
        this.layout = Layout.menu(plugin.gui(), "preview");
        this.page = page;
    }

    private int perPage() {
        return Math.max(1, layout.count('O'));
    }

    private int pages() {
        return Math.max(1, (entries().size() + perPage() - 1) / perPage());
    }

    /** What the menu shows: every reward, a kit reward as each of its items (owner 29/11/2026). */
    private List<ItemStack> entries() {
        List<ItemStack> out = new ArrayList<>();
        int total = voucher.totalWeight();
        for (Voucher.Reward r : voucher.rewards()) {
            List<ItemStack> kit = plugin.kitItems(r);
            if (kit != null) out.addAll(kit);
            else out.add(icon(r, total));
        }
        return out;
    }

    @Override
    protected int rows() {
        return layout.rows(1);
    }

    @Override
    protected String title() {
        return Text.fill(plugin.gui().str("preview.title", "%name% &8(%page%/%pages%)"),
                "name", Text.plain(voucher.name()), "page", page + 1, "pages", pages());
    }

    @Override
    protected void draw() {
        int[] slots = layout.all('O');
        List<ItemStack> all = entries();
        int from = page * perPage();
        for (int i = 0; i < slots.length; i++) {
            int idx = from + i;
            if (idx >= all.size()) break;
            set(slots[i], all.get(idx), null);
        }
        ItemStack fill = Icons.filler(Icons.material(plugin.gui().str("preview.filler", "GRAY_STAINED_GLASS_PANE"),
                Material.GRAY_STAINED_GLASS_PANE));
        for (int s : layout.all('#')) set(s, fill, null);
        if (page > 0) {
            set(layout.slot('<'), Icons.of(plugin.gui(), "preview.previous", Material.ARROW), c -> {
                page--;
                refresh();
            });
        }
        if (page < pages() - 1) {
            set(layout.slot('>'), Icons.of(plugin.gui(), "preview.next", Material.ARROW), c -> {
                page++;
                refresh();
            });
        }
        set(layout.slot('B'), Icons.of(plugin.gui(), "preview.close", Material.BARRIER), c -> viewer.closeInventory());
    }

    private ItemStack icon(Voucher.Reward r, int total) {
        ItemStack it = plugin.display(r, r.minAmount()).clone();
        it.setAmount(Math.max(1, Math.min(64, r.minAmount())));
        ItemMeta meta = it.getItemMeta();
        List<net.kyori.adventure.text.Component> lore = meta.hasLore() && meta.lore() != null
                ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        List<String> add = new ArrayList<>();
        add.add("");
        if (voucher.type() != Voucher.Type.FIXED) {
            double chance = total <= 0 ? 0 : r.weight() * 100.0 / total;
            add.add(Text.fill(plugin.gui().str(voucher.type() == Voucher.Type.LOOTBOX ? "preview.chance-lootbox"
                    : "preview.chance", "&7Tỉ lệ: &f%chance%%"), "chance", percent(chance)));
        }
        if (r.minAmount() != r.maxAmount() || r.minAmount() > 1) {
            add.add(Text.fill(plugin.gui().str("preview.amount", "&7Số lượng: &fx%amount%"), "amount", r.amountText()));
        }
        lore.addAll(Text.color(add));
        meta.lore(lore);
        it.setItemMeta(meta);
        return it;
    }

    /** 12,5 / 0,35 / 30 */
    static String percent(double v) {
        String s = v >= 10 ? String.format(java.util.Locale.ROOT, "%.1f", v) : String.format(java.util.Locale.ROOT, "%.2f", v);
        s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s.replace('.', ',');
    }
}
