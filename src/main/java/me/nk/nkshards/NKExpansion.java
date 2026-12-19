package me.nk.nkshards;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

public class NKExpansion extends PlaceholderExpansion {

    private final NKShards plugin;

    public NKExpansion(NKShards plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() { return "shards"; }

    @Override
    public String getAuthor() { return "NK"; }

    @Override
    public String getVersion() { return "1.0"; }

    @Override
    public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        if (player == null) return "";
        int bal = plugin.getShards(player.getUniqueId());
        switch (params.toLowerCase()) {
            case "balance":
                return String.valueOf(bal);
            case "balance_formatted":
                return format(bal);
            case "timer": {
                int left = plugin.secondsLeft(player.getUniqueId());
                return left < 0 ? "-" : String.valueOf(left);
            }
            case "in_zone":
                return String.valueOf(plugin.secondsLeft(player.getUniqueId()) >= 0);
            default:
                return null;
        }
    }

    private String format(int n) {
        if (n >= 1_000_000) return trim(n / 1_000_000.0) + "M";
        if (n >= 1_000) return trim(n / 1_000.0) + "K";
        return String.valueOf(n);
    }

    private String trim(double d) {
        String t = String.format(java.util.Locale.US, "%.1f", d);
        return t.endsWith(".0") ? t.substring(0, t.length() - 2) : t;
    }
}
