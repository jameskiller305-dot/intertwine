package me.intertwine;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

public final class IntertwinePlugin extends JavaPlugin {
    private NamespacedKey weaponKey;
    private Combat combat;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        weaponKey = new NamespacedKey(this, "weapon");
        combat = new Combat(this);
        Abilities abilities = new Abilities(this, combat);
        getServer().getPluginManager().registerEvents(new Listeners(this, combat, abilities), this);
        Bukkit.getScheduler().runTaskTimer(this, combat::tick, 1L, 5L);
    }

    @Override
    public void onDisable() {
        if (combat != null) combat.releaseAll();
    }

    public Weapon weaponOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        String id = item.getItemMeta().getPersistentDataContainer().get(weaponKey, PersistentDataType.STRING);
        if (id == null) return null;
        for (Weapon w : Weapon.values()) if (w.id().equals(id)) return w;
        return null;
    }

    public int cooldown(Weapon w, boolean ultimate) {
        return getConfig().getInt("cooldowns." + w.id() + (ultimate ? ".ultimate" : ".ability"));
    }

    private Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    public ItemStack create(Weapon w) {
        ItemStack item = new ItemStack(w.material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(w.title, TextColor.color(w.color), TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                line("Passive: " + w.passive, NamedTextColor.GRAY),
                line("[F] " + w.ability + " (" + cooldown(w, false) + "s)", NamedTextColor.AQUA),
                line("[Sneak + F] " + w.ultimate + " (" + cooldown(w, true) + "s)", NamedTextColor.GOLD)));
        meta.setUnbreakable(true);
        meta.setEnchantmentGlintOverride(true);
        if (w == Weapon.LEVIATHAN) meta.addEnchant(Enchantment.LOYALTY, 3, true);
        meta.getPersistentDataContainer().set(weaponKey, PersistentDataType.STRING, w.id());
        item.setItemMeta(meta);
        return item;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("list")) {
            sender.sendMessage(String.join(", ", Arrays.stream(Weapon.values()).map(Weapon::id).toList()));
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            sender.sendMessage("Intertwine config reloaded.");
            return true;
        }
        if (args.length != 3 || !args[0].equalsIgnoreCase("give")) return false;
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) { sender.sendMessage("Player not found."); return true; }
        List<Weapon> picked = Arrays.stream(Weapon.values())
                .filter(w -> args[2].equalsIgnoreCase("all") || w.id().equalsIgnoreCase(args[2])).toList();
        if (picked.isEmpty()) { sender.sendMessage("Unknown weapon. Try /it list"); return true; }
        for (Weapon w : picked) {
            target.getInventory().addItem(create(w)).values()
                    .forEach(left -> target.getWorld().dropItem(target.getLocation(), left));
        }
        sender.sendMessage("Gave " + picked.size() + " weapon(s) to " + target.getName() + ".");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        Stream<String> options = switch (args.length) {
            case 1 -> Stream.of("give", "list", "reload");
            case 2 -> Bukkit.getOnlinePlayers().stream().map(Player::getName);
            case 3 -> Stream.concat(Stream.of("all"), Arrays.stream(Weapon.values()).map(Weapon::id));
            default -> Stream.empty();
        };
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
