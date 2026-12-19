package me.nk.nkshards;

import org.bukkit.*;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.EntityType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class NKShards extends JavaPlugin implements Listener, TabCompleter {

    private static final String PREFIX = "§d§lNKShards §8» §f";
    private static final String[] RAINBOW = {"§c", "§6", "§e", "§a", "§b", "§9", "§d"};
    private static final BarColor[] BAR_COLORS = {BarColor.RED, BarColor.YELLOW,
            BarColor.GREEN, BarColor.BLUE, BarColor.PURPLE, BarColor.PINK};
    private static final int STEP = 4; // ticks between animation frames

    private final Map<UUID, Location> pos1 = new HashMap<>();
    private final Map<UUID, Location> pos2 = new HashMap<>();
    private final Map<UUID, Integer> progress = new HashMap<>();
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private File dataFile;
    private YamlConfiguration data;
    private NamespacedKey wandKey;
    private int frame = 0;

    // ---------- Shop settings (prices can be changed in config.yml, minimum 100) ----------
    private static final EntityType[] SHOP_TYPES = {EntityType.PIG, EntityType.SKELETON,
            EntityType.CREEPER, EntityType.IRON_GOLEM, EntityType.ENDERMAN, EntityType.BLAZE};
    private static final String[] SHOP_NAMES = {"Pig", "Skeleton", "Creeper", "Iron Golem", "Enderman", "Blaze"};
    private static final int[] SHOP_DEFAULT = {100, 150, 250, 350, 450, 500};
    private static final int[] SHOP_SLOTS = {10, 11, 12, 14, 15, 16};

    private static class ShopHolder implements InventoryHolder {
        Inventory inv;
        @Override
        public Inventory getInventory() { return inv; }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        wandKey = new NamespacedKey(this, "wand");
        getServer().getPluginManager().registerEvents(this, this);
        getCommand("nk").setTabCompleter(this);
        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new NKExpansion(this).register();
            getLogger().info("PlaceholderAPI found: %shards_balance% is ready.");
        }
        getServer().getScheduler().runTaskTimer(this, this::tick, STEP, STEP);
        getServer().getScheduler().runTaskTimer(this, this::saveData, 1200, 1200);
    }

    @Override
    public void onDisable() {
        bars.values().forEach(BossBar::removeAll);
        saveData();
    }

    private void saveData() {
        try {
            data.save(dataFile);
        } catch (IOException e) {
            getLogger().severe("Could not save data.yml: " + e.getMessage());
        }
    }

    // ---------- AFK countdown ----------

    private void tick() {
        frame++;
        int needed = Math.max(1, getConfig().getInt("interval-seconds", 30)) * 20;
        for (Player p : getServer().getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            if (!inZone(p.getLocation())) {
                stop(id);
                continue;
            }
            int time = progress.getOrDefault(id, 0) + STEP;
            if (time >= needed) {
                int amount = getConfig().getInt("shards-per-reward", 1);
                addShards(id, amount);
                p.sendMessage(PREFIX + "§a§l+" + amount + " Shard! §7Total: §e" + getShards(id));
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
                p.getWorld().spawnParticle(Particle.HEART, p.getLocation().add(0, 2, 0), 8, 0.4, 0.3, 0.4);
                time = 0;
            }
            progress.put(id, time);
            animate(p, time, needed);
        }
    }

    private void animate(Player p, int time, int needed) {
        BossBar bar = bars.computeIfAbsent(p.getUniqueId(), k -> {
            BossBar b = Bukkit.createBossBar("", BarColor.PURPLE, BarStyle.SEGMENTED_10);
            b.addPlayer(p);
            return b;
        });
        int left = (needed - time + 19) / 20;
        double done = (double) time / needed;
        bar.setTitle(RAINBOW[frame % RAINBOW.length] + "§lNKShards §f§l" + left + "s §7| §e§l"
                + getShards(p.getUniqueId()) + " Shards");
        bar.setProgress(Math.min(1.0, done));
        bar.setColor(BAR_COLORS[(frame / 2) % BAR_COLORS.length]);

        // Rainbow hearts that fill up and wave, like a colorful Wither health bar
        int filled = (int) (done * 10);
        StringBuilder hearts = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            if (i < filled) hearts.append(RAINBOW[(i + frame) % RAINBOW.length]).append("❤");
            else if (i == filled) hearts.append(frame % 2 == 0 ? "§f§l❤§r" : "§7❤");
            else hearts.append("§8❤");
        }
        p.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(hearts.toString()));
    }

    private void stop(UUID id) {
        progress.remove(id);
        BossBar bar = bars.remove(id);
        if (bar != null) bar.removeAll();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        stop(e.getPlayer().getUniqueId());
    }

    private boolean inZone(Location l) {
        ConfigurationSection zones = data.getConfigurationSection("zones");
        if (zones == null) return false;
        int x = l.getBlockX(), y = l.getBlockY(), z = l.getBlockZ();
        for (String name : zones.getKeys(false)) {
            ConfigurationSection s = zones.getConfigurationSection(name);
            if (s == null || !l.getWorld().getName().equals(s.getString("world"))) continue;
            // +3 on top so standing on the selected floor still counts
            if (x >= s.getInt("minX") && x <= s.getInt("maxX")
                    && y >= s.getInt("minY") && y <= s.getInt("maxY") + 3
                    && z >= s.getInt("minZ") && z <= s.getInt("maxZ")) return true;
        }
        return false;
    }

    public int secondsLeft(UUID id) {
        if (!progress.containsKey(id)) return -1;
        int needed = Math.max(1, getConfig().getInt("interval-seconds", 30)) * 20;
        return (needed - progress.get(id) + 19) / 20;
    }

    public int getShards(UUID id) {
        return data.getInt("shards." + id);
    }

    private void addShards(UUID id, int amount) {
        data.set("shards." + id, Math.max(0, getShards(id) + amount));
    }

    // ---------- Wand ----------

    @EventHandler
    public void onWand(PlayerInteractEvent e) {
        ItemStack item = e.getItem();
        if (e.getHand() != EquipmentSlot.HAND || item == null || !item.hasItemMeta()) return;
        if (!item.getItemMeta().getPersistentDataContainer().has(wandKey, PersistentDataType.BYTE)) return;
        Player p = e.getPlayer();
        if (!p.hasPermission("nkshards.admin") || e.getClickedBlock() == null) return;
        if (e.getAction() == Action.LEFT_CLICK_BLOCK) {
            setPos(p, pos1, 1, e.getClickedBlock().getLocation());
            e.setCancelled(true);
        } else if (e.getAction() == Action.RIGHT_CLICK_BLOCK) {
            setPos(p, pos2, 2, e.getClickedBlock().getLocation());
            e.setCancelled(true);
        }
    }

    private void setPos(Player p, Map<UUID, Location> map, int n, Location l) {
        map.put(p.getUniqueId(), l);
        p.sendMessage(PREFIX + "Position " + n + " set: §e" + l.getBlockX() + ", " + l.getBlockY() + ", " + l.getBlockZ());
    }

    // ---------- Commands ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String cn = cmd.getName().toLowerCase();
        if (cn.equals("nkbalance")) {
            showBalance(sender);
            return true;
        }
        if (cn.equals("afkshop")) {
            if (sender instanceof Player sp) openShop(sp);
            else sender.sendMessage("Run this command in-game.");
            return true;
        }
        List<String> a = new ArrayList<>(Arrays.asList(args));
        // "shards" is optional: /nk shards wand = /nk wand
        if (!a.isEmpty() && a.get(0).equalsIgnoreCase("shards")) a.remove(0);
        String sub = a.isEmpty() ? "help" : a.get(0).toLowerCase();

        if (sub.equals("bal") || sub.equals("ball") || sub.equals("balance")) {
            showBalance(sender);
            return true;
        }
        if (sub.equals("shop")) {
            if (sender instanceof Player sp) openShop(sp);
            return true;
        }
        if (!sender.hasPermission("nkshards.admin")) {
            sender.sendMessage(PREFIX + "Use §e/nk bal §fto see your shards.");
            return true;
        }
        if ((sub.equals("give") || sub.equals("take")) && a.size() > 2) {
            Player target = Bukkit.getPlayerExact(a.get(1));
            if (target == null) {
                sender.sendMessage(PREFIX + "§cPlayer must be online.");
                return true;
            }
            try {
                int n = Integer.parseInt(a.get(2));
                if (n < 1) throw new NumberFormatException();
                addShards(target.getUniqueId(), sub.equals("give") ? n : -n);
                saveData();
                sender.sendMessage(PREFIX + target.getName() + " now has §e" + getShards(target.getUniqueId()) + " §fshards.");
            } catch (NumberFormatException ex) {
                sender.sendMessage(PREFIX + "§cEnter a number above 0.");
            }
            return true;
        }
        if (sub.equals("reload")) {
            reloadConfig();
            sender.sendMessage(PREFIX + "§aConfig reloaded.");
            return true;
        }
        if (sub.equals("time") && a.size() > 1) {
            try {
                int seconds = Integer.parseInt(a.get(1));
                if (seconds < 1) throw new NumberFormatException();
                getConfig().set("interval-seconds", seconds);
                saveConfig();
                progress.clear();
                sender.sendMessage(PREFIX + "Reward time is now §e" + seconds + "s§f.");
            } catch (NumberFormatException ex) {
                sender.sendMessage(PREFIX + "§cEnter a number above 0.");
            }
            return true;
        }
        if (sub.equals("list")) {
            ConfigurationSection zones = data.getConfigurationSection("zones");
            sender.sendMessage(PREFIX + "AFK zones: §e"
                    + (zones == null ? "none" : String.join(", ", zones.getKeys(false))));
            return true;
        }
        if (sub.equals("delete") && a.size() > 1) {
            String path = "zones." + a.get(1).toLowerCase();
            boolean found = data.contains(path);
            data.set(path, null);
            saveData();
            sender.sendMessage(PREFIX + (found ? "§aZone deleted." : "§cZone not found."));
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Run this command in-game.");
            return true;
        }
        switch (sub) {
            case "wand" -> {
                ItemStack wand = new ItemStack(Material.GOLDEN_AXE);
                ItemMeta meta = wand.getItemMeta();
                meta.setDisplayName("§d§lNKShards Wand");
                meta.getPersistentDataContainer().set(wandKey, PersistentDataType.BYTE, (byte) 1);
                wand.setItemMeta(meta);
                p.getInventory().addItem(wand);
                p.sendMessage(PREFIX + "Left-click = pos1, Right-click = pos2.");
            }
            case "pos1" -> setPos(p, pos1, 1, p.getLocation());
            case "pos2" -> setPos(p, pos2, 2, p.getLocation());
            case "set" -> createZone(p, a.size() > 1 ? a.get(1).toLowerCase() : "afk");
            default -> {
                p.sendMessage(PREFIX + "§lCommands");
                p.sendMessage("§e/nk wand §7- get the selection wand");
                p.sendMessage("§e/nk pos1 §7/ §e/nk pos2 §7- use where you stand");
                p.sendMessage("§e/nk set afk §7- create the AFK zone");
                p.sendMessage("§e/nk list §7/ §e/nk delete <name>");
                p.sendMessage("§e/nk time <seconds> §7/ §e/nk reload");
                p.sendMessage("§e/nk give <player> <amount> §7/ §e/nk take <player> <amount>");
                p.sendMessage("§e/balance §7- your shards   §e/afkshop §7- open the shop");
            }
        }
        return true;
    }

    private void createZone(Player p, String name) {
        Location a = pos1.get(p.getUniqueId());
        Location b = pos2.get(p.getUniqueId());
        if (a == null || b == null || !a.getWorld().equals(b.getWorld())) {
            p.sendMessage(PREFIX + "§cSet pos1 and pos2 in the same world first.");
            return;
        }
        if (!name.matches("[a-z0-9_-]+")) {
            p.sendMessage(PREFIX + "§cUse letters and numbers only.");
            return;
        }
        String path = "zones." + name + ".";
        data.set(path + "world", a.getWorld().getName());
        data.set(path + "minX", Math.min(a.getBlockX(), b.getBlockX()));
        data.set(path + "minY", Math.min(a.getBlockY(), b.getBlockY()));
        data.set(path + "minZ", Math.min(a.getBlockZ(), b.getBlockZ()));
        data.set(path + "maxX", Math.max(a.getBlockX(), b.getBlockX()));
        data.set(path + "maxY", Math.max(a.getBlockY(), b.getBlockY()));
        data.set(path + "maxZ", Math.max(a.getBlockZ(), b.getBlockZ()));
        saveData();
        p.sendMessage(PREFIX + "§a§lAFK zone '" + name + "' created!");
    }

    // ---------- Balance, tab complete ----------

    private void showBalance(CommandSender sender) {
        if (sender instanceof Player p)
            p.sendMessage(PREFIX + "You have §e§l" + getShards(p.getUniqueId()) + " §fshards.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (!cmd.getName().equalsIgnoreCase("nk") || args.length != 1) return Collections.emptyList();
        List<String> subs = sender.hasPermission("nkshards.admin")
                ? List.of("wand", "pos1", "pos2", "set", "list", "delete", "time", "give", "take", "bal", "shop", "reload")
                : List.of("bal", "shop");
        List<String> out = new ArrayList<>();
        for (String s : subs) if (s.startsWith(args[0].toLowerCase())) out.add(s);
        return out;
    }

    // ---------- AFK Shop ----------

    private int price(int i) {
        String key = "shop-prices." + SHOP_TYPES[i].name().toLowerCase();
        return Math.max(100, getConfig().getInt(key, SHOP_DEFAULT[i]));
    }

    private ItemStack spawnerItem(int i) {
        ItemStack item = new ItemStack(Material.SPAWNER);
        BlockStateMeta meta = (BlockStateMeta) item.getItemMeta();
        CreatureSpawner cs = (CreatureSpawner) meta.getBlockState();
        cs.setSpawnedType(SHOP_TYPES[i]);
        meta.setBlockState(cs);
        meta.setDisplayName("§a§l" + SHOP_NAMES[i] + " Spawner");
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack named(Material m, String name, String... lore) {
        ItemStack item = new ItemStack(m);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        if (lore.length > 0) meta.setLore(Arrays.asList(lore));
        item.setItemMeta(meta);
        return item;
    }

    private void openShop(Player p) {
        ShopHolder holder = new ShopHolder();
        Inventory inv = Bukkit.createInventory(holder, 27, "§d§lAFK Shop");
        holder.inv = inv;
        ItemStack pane = named(Material.PURPLE_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 27; i++) inv.setItem(i, pane);
        for (int i = 0; i < SHOP_TYPES.length; i++) {
            ItemStack display = spawnerItem(i);
            ItemMeta meta = display.getItemMeta();
            meta.setLore(Arrays.asList("§7Price: §e§l" + price(i) + " Shards", "", "§aClick to buy!"));
            display.setItemMeta(meta);
            inv.setItem(SHOP_SLOTS[i], display);
        }
        updateBalanceItem(inv, p);
        p.openInventory(inv);
    }

    private void updateBalanceItem(Inventory inv, Player p) {
        inv.setItem(22, named(Material.NETHER_STAR, "§e§lYour Shards: §f" + getShards(p.getUniqueId())));
    }

    @EventHandler
    public void onShopClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof ShopHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() == null || e.getClickedInventory() != e.getInventory()) return;
        for (int i = 0; i < SHOP_SLOTS.length; i++) {
            if (e.getRawSlot() == SHOP_SLOTS[i]) {
                buy(p, i, e.getInventory());
                return;
            }
        }
    }

    @EventHandler
    public void onShopDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof ShopHolder) e.setCancelled(true);
    }

    private void buy(Player p, int i, Inventory inv) {
        UUID id = p.getUniqueId();
        int cost = price(i);
        int have = getShards(id);
        if (have < cost) {
            p.sendMessage(PREFIX + "§cNot enough shards! You need §e" + (cost - have) + " §cmore.");
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }
        if (p.getInventory().firstEmpty() == -1) {
            p.sendMessage(PREFIX + "§cYour inventory is full!");
            return;
        }
        addShards(id, -cost);
        p.getInventory().addItem(spawnerItem(i));
        saveData();
        updateBalanceItem(inv, p);
        p.sendMessage(PREFIX + "§aBought §l" + SHOP_NAMES[i] + " Spawner §afor §e" + cost
                + " §ashards. §7Left: §e" + getShards(id));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
    }
}
