package me.intertwine;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;

final class Listeners implements Listener {
    private final IntertwinePlugin plugin;
    private final Combat c;
    private final Abilities abilities;

    Listeners(IntertwinePlugin plugin, Combat combat, Abilities abilities) {
        this.plugin = plugin; this.c = combat; this.abilities = abilities;
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        Weapon w = plugin.weaponOf(p.getInventory().getItemInMainHand());
        if (w == null || p.getGameMode() == GameMode.SPECTATOR) return;
        e.setCancelled(true);
        abilities.use(p, w, p.isSneaking());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (c.isTimeStopped(e.getDamager())) { e.setCancelled(true); return; }
        if (!(e.getEntity() instanceof LivingEntity victim)) return;
        if (victim instanceof Player v) c.lastCombat.put(v.getUniqueId(), Combat.now());

        Player p = null;
        Weapon w = null;
        boolean melee = false;
        if (e.getDamager() instanceof Player direct) {
            p = direct;
            w = plugin.weaponOf(p.getInventory().getItemInMainHand());
            melee = e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK;
        } else if (e.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player shooter) {
            p = shooter;
            if (proj instanceof Trident t) w = plugin.weaponOf(t.getItemStack());
        }
        if (p == null || p.equals(victim)) return;
        c.lastCombat.put(p.getUniqueId(), Combat.now());
        if (c.abilityDamage) return; // abilities don't trigger melee passives

        Combat.Stand stand = c.lastStand.get(p.getUniqueId());
        if (stand != null && stand.until() > Combat.now()) e.setDamage(e.getDamage() * (1 + stand.rage() / 200));
        if (w == Weapon.LEVIATHAN && victim.isUnderWater()) e.setDamage(e.getDamage() * 1.4);
        if (w == null || !melee) return;

        switch (w) {
            case FROZENDEATH -> {
                int n = c.addStack(p, victim, w);
                victim.setFreezeTicks(Math.min(victim.getMaxFreezeTicks(), n * 30));
                if (n >= 5) {
                    c.clearStack(p, victim, w);
                    c.effect(victim, PotionEffectType.SLOWNESS, 60, 2);
                    e.setDamage(e.getDamage() + 3);
                }
            }
            case BLOODREAVER -> c.healBy(p, Math.min(2, e.getFinalDamage() * 0.15));
            case TEMPEST -> {
                if (c.addStack(p, victim, w) >= 4) {
                    c.clearStack(p, victim, w);
                    victim.getWorld().strikeLightningEffect(victim.getLocation());
                    e.setDamage(e.getDamage() + 4);
                }
            }
            case PHANTOMS_GRASP -> {
                c.marks.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).put(victim.getUniqueId(), Combat.now() + 8000);
                c.effect(victim, PotionEffectType.GLOWING, 160, 0);
            }
            case SUNBREAKER -> victim.setFireTicks(Math.max(victim.getFireTicks(), 60));
            case GRAVEKEEPER -> {
                double max = victim.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue();
                if (victim.getHealth() / max <= 0.4) e.setDamage(e.getDamage() * 1.3);
            }
            case WORLDSPLITTER -> {
                int n = c.addStack(p, victim, w);
                e.setDamage(e.getDamage() * (1 + n * 0.08));
                c.dust(victim.getLocation().add(0, 1, 0), w.color, n * 5, 0.4);
                if (n >= 5) {
                    c.clearStack(p, victim, w);
                    e.setDamage(e.getDamage() + 5);
                    c.sound(victim.getLocation(), Sound.BLOCK_GLASS_BREAK, 0.5f);
                }
            }
            default -> {}
        }
    }

    /** Last Stand resistance, Rage gain and Second Chance. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamaged(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Combat.Stand stand = c.lastStand.get(p.getUniqueId());
        boolean standing = stand != null && stand.until() > Combat.now();
        if (standing) e.setDamage(e.getDamage() * (1 - Math.min(0.4, stand.rage() / 250)));

        if (!standing && plugin.weaponOf(p.getInventory().getItemInMainHand()) == Weapon.DOOMBRINGER) {
            c.rage.merge(p.getUniqueId(), e.getFinalDamage() * 4, (a, b) -> Math.min(100, a + b));
        }

        if (e.getCause() == EntityDamageEvent.DamageCause.VOID || e.getCause() == EntityDamageEvent.DamageCause.KILL) return;
        boolean holds = plugin.weaponOf(p.getInventory().getItemInMainHand()) == Weapon.FATEWEAVER
                || plugin.weaponOf(p.getInventory().getItemInOffHand()) == Weapon.FATEWEAVER;
        if (holds && e.getFinalDamage() >= p.getHealth() && c.remaining(p, "fatepassive") == 0) {
            e.setCancelled(true);
            p.setHealth(1);
            p.setNoDamageTicks(20);
            c.startCooldown(p, "fatepassive", plugin.getConfig().getInt("fate-passive-cooldown", 180));
            c.dust(p.getLocation().add(0, 1, 0), Weapon.FATEWEAVER.color, 80, 0.6);
            c.sound(p.getLocation(), Sound.ITEM_TOTEM_USE, 1.4f);
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        c.release(dead);
        c.trapped.remove(dead.getUniqueId());
        if (dead instanceof Player d) {
            c.rage.remove(d.getUniqueId());
            c.lastStand.remove(d.getUniqueId());
            c.history.remove(d.getUniqueId());
        }
        Player killer = dead.getKiller();
        if (killer == null || killer.equals(dead) || dead instanceof ArmorStand) return;
        if (plugin.getConfig().getBoolean("soul-charges-players-only") && !(dead instanceof Player)) return;
        if (plugin.weaponOf(killer.getInventory().getItemInMainHand()) == Weapon.SOULRENDER) {
            c.setSouls(killer, c.souls(killer) + 1);
        }
    }

    @EventHandler
    public void onSneak(PlayerToggleSneakEvent e) {
        Player p = e.getPlayer();
        if (e.isSneaking() && plugin.weaponOf(p.getInventory().getItemInMainHand()) == Weapon.BLACKOUT
                && c.remaining(p, "blindspot") == 0) {
            c.effect(p, PotionEffectType.INVISIBILITY, 60, 0);
            c.startCooldown(p, "blindspot", 10);
        }
    }

    // ---- freeze and trap enforcement ----
    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!c.isFrozen(e.getPlayer())) return;
        Location from = e.getFrom(), to = e.getTo();
        if (from.getX() == to.getX() && from.getZ() == to.getZ() && to.getY() <= from.getY()) return; // may look and fall
        Location held = from.clone();
        held.setYaw(to.getYaw());
        held.setPitch(to.getPitch());
        e.setTo(held);
    }

    @EventHandler(ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        String cause = e.getCause().name();
        boolean escape = cause.equals("ENDER_PEARL") || cause.equals("CHORUS_FRUIT") || cause.equals("CONSUMABLE_EFFECT");
        Player p = e.getPlayer();
        if (escape && (c.isFrozen(p) || c.trapped.getOrDefault(p.getUniqueId(), 0L) > Combat.now())) e.setCancelled(true);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (c.isTimeStopped(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        c.release(e.getPlayer());
        c.trapped.remove(e.getPlayer().getUniqueId());
        c.history.remove(e.getPlayer().getUniqueId());
    }

    /** Restores AI on mobs that were unloaded or saved while frozen. */
    @EventHandler
    public void onLoad(EntityAddToWorldEvent e) {
        if (!c.isFrozen(e.getEntity())) c.release(e.getEntity());
    }
}
