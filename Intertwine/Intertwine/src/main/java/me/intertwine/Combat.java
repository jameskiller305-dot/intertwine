package me.intertwine;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.Team;

import java.util.*;
import java.util.function.IntPredicate;

/** Shared state, targeting, damage, crowd control and the HUD. */
final class Combat {
    record Stack(int count, long expires) {}
    record Freeze(long until, boolean timeStop) {}
    record Stand(long until, double rage) {}

    final IntertwinePlugin plugin;
    final Map<String, Long> cooldowns = new HashMap<>();
    final Map<String, Stack> stacks = new HashMap<>();
    final Map<UUID, Freeze> frozen = new HashMap<>();
    final Map<UUID, Long> trapped = new HashMap<>();
    final Map<UUID, Map<UUID, Long>> marks = new HashMap<>();
    final Map<UUID, Double> rage = new HashMap<>();
    final Map<UUID, Stand> lastStand = new HashMap<>();
    final Map<UUID, Long> lastCombat = new HashMap<>();
    final Map<UUID, Deque<Location>> history = new HashMap<>();
    private final NamespacedKey noAiKey, soulKey;
    private int ticks;
    boolean abilityDamage;

    Combat(IntertwinePlugin plugin) {
        this.plugin = plugin;
        noAiKey = new NamespacedKey(plugin, "frozen_ai");
        soulKey = new NamespacedKey(plugin, "souls");
    }

    static long now() { return System.currentTimeMillis(); }

    // ---- cooldowns, stacks, souls ----
    long remaining(Player p, String key) {
        return Math.max(0, cooldowns.getOrDefault(p.getUniqueId() + key, 0L) - now());
    }

    void startCooldown(Player p, String key, int seconds) {
        cooldowns.put(p.getUniqueId() + key, now() + seconds * 1000L);
    }

    /** Adds a stack and returns the new total. Stacks fade after 8 seconds. */
    int addStack(Player p, LivingEntity target, Weapon w) {
        String key = p.getUniqueId() + ":" + target.getUniqueId() + ":" + w.id();
        Stack old = stacks.get(key);
        int count = old == null || old.expires < now() ? 1 : old.count + 1;
        stacks.put(key, new Stack(count, now() + 8000));
        return count;
    }

    void clearStack(Player p, LivingEntity target, Weapon w) {
        stacks.remove(p.getUniqueId() + ":" + target.getUniqueId() + ":" + w.id());
    }

    int souls(Player p) { return p.getPersistentDataContainer().getOrDefault(soulKey, PersistentDataType.INTEGER, 0); }

    void setSouls(Player p, int n) {
        p.getPersistentDataContainer().set(soulKey, PersistentDataType.INTEGER, Math.max(0, Math.min(5, n)));
    }

    // ---- targeting and damage ----
    boolean isEnemy(Player caster, Entity e) {
        if (!(e instanceof LivingEntity le) || e.equals(caster) || e instanceof ArmorStand || le.isDead() || le.isInvulnerable()) return false;
        if (e instanceof Tameable t && caster.getUniqueId().equals(t.getOwnerUniqueId())) return false;
        if (e instanceof Player other) {
            if (other.getGameMode() == GameMode.CREATIVE || other.getGameMode() == GameMode.SPECTATOR) return false;
            if (!caster.getWorld().getPVP()) return false;
            Team team = caster.getScoreboard().getEntryTeam(caster.getName());
            if (team != null && team.hasEntry(other.getName()) && !team.allowFriendlyFire()) return false;
        }
        return true;
    }

    List<LivingEntity> enemies(Player caster, Location at, double radius) {
        List<LivingEntity> out = new ArrayList<>();
        for (Entity e : at.getWorld().getNearbyEntities(at, radius, radius, radius)) {
            if (isEnemy(caster, e) && e.getLocation().distanceSquared(at) <= radius * radius) out.add((LivingEntity) e);
        }
        return out;
    }

    void hurt(Player caster, LivingEntity target, double amount) {
        if (!isEnemy(caster, target)) return;
        abilityDamage = true;
        try {
            target.setNoDamageTicks(0);
            target.damage(amount * plugin.getConfig().getDouble("damage-multiplier", 1.0), caster);
        } finally {
            abilityDamage = false;
        }
    }

    void effect(LivingEntity e, PotionEffectType type, int ticks, int amplifier) {
        e.addPotionEffect(new PotionEffect(type, ticks, amplifier, false, true, true));
    }

    void healBy(Player p, double amount) {
        double max = p.getAttribute(Attribute.MAX_HEALTH).getValue();
        if (!p.isDead() && p.getHealth() < max) p.setHealth(Math.min(max, p.getHealth() + amount));
    }

    // ---- crowd control ----
    void freeze(LivingEntity e, int durationTicks, boolean timeStop) {
        frozen.put(e.getUniqueId(), new Freeze(now() + durationTicks * 50L, timeStop));
        e.setVelocity(new org.bukkit.util.Vector());
        if (e instanceof Mob mob && mob.hasAI()) {
            mob.getPersistentDataContainer().set(noAiKey, PersistentDataType.BYTE, (byte) 1);
            mob.setAI(false);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Freeze f = frozen.get(e.getUniqueId());
            if (f != null && f.until <= now() + 60) release(e);
        }, durationTicks);
    }

    void release(Entity e) {
        frozen.remove(e.getUniqueId());
        if (e instanceof Mob mob && mob.getPersistentDataContainer().has(noAiKey)) {
            mob.setAI(true);
            mob.getPersistentDataContainer().remove(noAiKey);
        }
    }

    void releaseAll() {
        for (World w : Bukkit.getWorlds()) w.getLivingEntities().forEach(this::release);
    }

    boolean isFrozen(Entity e) {
        Freeze f = frozen.get(e.getUniqueId());
        return f != null && f.until > now();
    }

    boolean isTimeStopped(Entity e) { return isFrozen(e) && frozen.get(e.getUniqueId()).timeStop; }

    // ---- visuals and timing ----
    void dust(Location at, int color, int count, double spread) {
        at.getWorld().spawnParticle(Particle.DUST, at, count, spread, spread, spread, 0,
                new Particle.DustOptions(Color.fromRGB(color), 1.4f));
    }

    void ring(Location center, double radius, int color) {
        for (int i = 0; i < 40; i++) {
            double a = Math.PI * 2 * i / 40;
            dust(center.clone().add(Math.cos(a) * radius, 0.15, Math.sin(a) * radius), color, 1, 0);
        }
    }

    void sound(Location at, Sound sound, float pitch) { at.getWorld().playSound(at, sound, 1f, pitch); }

    /** Runs step every period ticks, up to times; return false from step to stop early. */
    void repeat(int period, int times, IntPredicate step) {
        int[] i = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (i[0] >= times || !step.test(i[0]++)) task.cancel();
        }, 0L, period);
    }

    // ---- every 5 ticks: history, passives, HUD ----
    void tick() {
        ticks += 5;
        for (Player p : Bukkit.getOnlinePlayers()) {
            Weapon w = plugin.weaponOf(p.getInventory().getItemInMainHand());
            if (w == null) w = plugin.weaponOf(p.getInventory().getItemInOffHand()) == Weapon.FATEWEAVER ? Weapon.FATEWEAVER : null;
            if (w == null || p.isDead()) { history.remove(p.getUniqueId()); continue; }
            if (w == Weapon.FATEWEAVER) {
                Deque<Location> h = history.computeIfAbsent(p.getUniqueId(), k -> new ArrayDeque<>());
                if (!h.isEmpty() && !h.peekLast().getWorld().equals(p.getWorld())) h.clear();
                h.addLast(p.getLocation());
                while (h.size() > 20) h.removeFirst(); // about 5 seconds
            }
            long time = p.getWorld().getTime();
            if (w == Weapon.STARFALL && p.getWorld().getEnvironment() == World.Environment.NORMAL && time > 13000 && time < 23000) {
                effect(p, PotionEffectType.SPEED, 30, 0);
            }
            if (w == Weapon.SERAPHIM && ticks % 40 == 0 && now() - lastCombat.getOrDefault(p.getUniqueId(), 0L) > 8000) {
                healBy(p, 1);
            }
            String text = w.ability + ": " + status(p, w.id() + "a") + "  |  " + w.ultimate + ": " + status(p, w.id() + "u");
            if (w == Weapon.SOULRENDER) text += "  |  Souls " + souls(p) + "/5";
            if (w == Weapon.DOOMBRINGER) text += "  |  Rage " + rage.getOrDefault(p.getUniqueId(), 0.0).intValue();
            if (w == Weapon.FATEWEAVER) text += "  |  Second Chance: " + status(p, "fatepassive");
            p.sendActionBar(Component.text(text, TextColor.color(w.color)));
        }
    }

    private String status(Player p, String key) {
        long left = remaining(p, key);
        return left == 0 ? "READY" : ((left + 999) / 1000) + "s";
    }
}
