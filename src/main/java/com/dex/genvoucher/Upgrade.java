package com.dex.genvoucher;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.Set;

/**
 * Jar-only updates of the default voucher files (owner 06/12/2026, Túi Đồ Boss with more kinds of rewards): a
 * {@code vouchers/<id>.yml} still identical to a default an older jar wrote (listed by hash in
 * {@code old-defaults.txt}, made by tools/old_defaults.py) is replaced by the jar's new file; the old one is kept in
 * {@code vouchers-backup/}. A file edited by hand is never touched.
 */
final class Upgrade {

    private Upgrade() {
    }

    static void vouchers(GenVoucherPlugin plugin, File dir) {
        Set<String> old = new HashSet<>();
        try (InputStream in = plugin.getResource("old-defaults.txt")) {
            if (in == null) return;
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                line = line.trim();
                if (!line.isEmpty() && !line.startsWith("#")) old.add(line);
            }
        } catch (IOException ex) {
            plugin.getLogger().warning("old-defaults.txt: " + ex.getMessage());
            return;
        }
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        for (String id : GenVoucherPlugin.DEFAULTS) {
            String name = "vouchers/" + id + ".yml";
            File f = new File(dir, id + ".yml");
            if (!f.isFile()) continue;
            try (InputStream in = plugin.getResource(name)) {
                if (in == null) continue;
                String now = hash(Files.readString(f.toPath(), StandardCharsets.UTF_8));
                String jar = hash(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                if (now.equals(jar) || !old.contains(name + " " + now)) continue;
                File bakDir = new File(plugin.getDataFolder(), "vouchers-backup");
                bakDir.mkdirs();
                File bak = new File(bakDir, id + "-" + stamp + ".yml");
                Files.copy(f.toPath(), bak.toPath(), StandardCopyOption.REPLACE_EXISTING);
                plugin.saveResource(name, true);
                plugin.getLogger().info(name + " was an old default: replaced by the new one (old copy: vouchers-backup/"
                        + bak.getName() + ")");
            } catch (IOException ex) {
                plugin.getLogger().warning("Could not update " + name + ": " + ex.getMessage());
            }
        }
    }

    /** Text without \r and trailing spaces / blank lines, SHA-256 hex (the same as tools/old_defaults.py). */
    static String hash(String text) {
        StringBuilder sb = new StringBuilder();
        for (String line : text.replace("\r", "").split("\n", -1)) sb.append(line.stripTrailing()).append('\n');
        String norm = sb.toString().replaceAll("\n+$", "");
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(norm.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : d) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
