package me.intertwine;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.function.BiConsumer;

final class Abilities {
    private final IntertwinePlugin plugin;
    private final Combat c;

    Abilities(IntertwinePlugin plugin, Combat combat) { this.plugin = plugin; this.c = combat; }

    void use(Player p, Weapon w, boolean ultimate) {
        String key = w.id() + (ultimate ? "u" : "a");
        if (c.remaining(p, key) > 0 || c.isTimeStopped(p)) return;
        // false means nothing happened (no target or resource), so no cooldown is used
        if (ultimate ? ultimate(p, w) : ability(p, w)) c.startCooldown(p, key, plugin.cooldown(w, ultimate));
    }

    private boolean ability(Player p, Weapon w) {
        Location feet = p.getLocation();
        Vector dir = p.getEyeLocation().getDirection();
        switch (w) {
            case FROZENDEATH -> {
                Location at = aim(p, 15);
                c.sound(at, Sound.BLOCK_GLASS_BREAK, 0.6f);
                c.repeat(10, 12, i -> {
                    c.ring(at, 5, w.color);
                    at.getWorld().spawnParticle(Particle.SNOWFLAKE, at, 40, 2.5, 0.2, 2.5, 0);
                    c.enemies(p, at, 5).forEach(e -> c.effect(e, PotionEffectType.SLOWNESS, 20, 2));
                    return true;
                });
            }
            case BLOODREAVER -> {
                LivingEntity t = target(p, 12);
                if (t == null) return false;
                c.repeat(10, 10, i -> {
                    if (!p.isOnline() || p.isDead() || t.isDead() || !t.getWorld().equals(p.getWorld())
                            || t.getLocation().distance(p.getLocation()) > 15) return false;
                    beam(p.getLocation().add(0, 1, 0), t.getLocation().add(0, 1, 0), w.color);
                    c.hurt(p, t, 1.5);
                    c.healBy(p, 1);
                    return true;
                });
            }
            case STARFALL -> {
                c.sound(feet, Sound.ENTITY_BLAZE_SHOOT, 1.5f);
                bolt(p, p.getEyeLocation(), dir, null, w.color, (hit, e) -> explode(p, hit, 3, 9));
            }
            case SOULRENDER -> {
                int souls = c.souls(p);
                List<LivingEntity> near = c.enemies(p, feet, 20);
                if (souls == 0 || near.isEmpty()) return false;
                near.sort(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(feet)));
                for (int i = 0; i < souls; i++) {
                    LivingEntity t = near.get(i % near.size());
                    Vector spread = dir.clone().rotateAroundY((i - (souls - 1) / 2.0) * 0.5);
                    bolt(p, p.getEyeLocation(), spread, t, w.color, (hit, e) -> { if (e != null) c.hurt(p, e, 5); });
                }
                c.setSouls(p, 0);
                c.sound(feet, Sound.ENTITY_EVOKER_CAST_SPELL, 1.4f);
            }
            case TEMPEST -> {
                c.sound(feet, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1.4f);
                wave(p, 12, 2.0, w.color, e -> {
                    c.hurt(p, e, 7);
                    e.getWorld().strikeLightningEffect(e.getLocation());
                });
            }
            case PHANTOMS_GRASP -> {
                LivingEntity t = target(p, 18);
                if (t == null) return false;
                beam(p.getEyeLocation(), t.getLocation().add(0, 1, 0), w.color);
                c.hurt(p, t, 3);
                Vector pull = p.getLocation().toVector().subtract(t.getLocation().toVector());
                double dist = pull.length();
                if (dist > 0.5) t.setVelocity(pull.normalize().multiply(Math.min(2.2, dist * 0.18)).setY(0.45));
                c.sound(feet, Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f);
            }
            case SUNBREAKER -> {
                Vector forward = dir.clone().normalize();
                for (LivingEntity e : c.enemies(p, feet, 8)) {
                    Vector to = e.getLocation().toVector().subtract(feet.toVector());
                    if (to.lengthSquared() > 0.01 && to.normalize().angle(forward) < Math.toRadians(40)) {
                        c.hurt(p, e, 7);
                        e.setFireTicks(100);
                    }
                }
                for (int i = 0; i < 60; i++) {
                    Vector v = forward.clone().add(Vector.getRandom().subtract(new Vector(.5, .5, .5)).multiply(0.8)).normalize();
                    p.getWorld().spawnParticle(Particle.FLAME, p.getEyeLocation(), 0, v.getX(), v.getY(), v.getZ(), 0.6);
                }
                c.sound(feet, Sound.ENTITY_BLAZE_SHOOT, 0.7f);
            }
            case GRAVEKEEPER -> {
                Location at = aim(p, 15);
                c.sound(at, Sound.ENTITY_EVOKER_CAST_SPELL, 0.5f);
                c.repeat(10, 10, i -> {
                    c.ring(at, 4, w.color);
                    for (LivingEntity e : c.enemies(p, at, 4)) {
                        c.effect(e, PotionEffectType.SLOWNESS, 30, 2);
                        c.dust(e.getLocation().add(0, 0.3, 0), 0xDDDDCC, 12, 0.3);
                        if (i % 2 == 0) c.hurt(p, e, 1);
                    }
                    return true;
                });
            }
            case LEVIATHAN -> {
                c.sound(feet, Sound.ITEM_TRIDENT_RIPTIDE_3, 0.8f);
                Vector push = flat(p).multiply(1.4).setY(0.5);
                wave(p, 14, 3.0, w.color, e -> { c.hurt(p, e, 7); e.setVelocity(push); });
            }
            case BLACKOUT -> {
                c.sound(feet, Sound.ENTITY_ARROW_SHOOT, 0.5f);
                bolt(p, p.getEyeLocation(), dir, null, w.color, (hit, e) -> {
                    if (e != null) c.hurt(p, e, 5);
                    c.repeat(10, 10, i -> {
                        hit.getWorld().spawnParticle(Particle.SQUID_INK, hit, 30, 2, 1, 2, 0);
                        c.enemies(p, hit, 4).forEach(x -> c.effect(x, PotionEffectType.DARKNESS, 50, 0));
                        return true;
                    });
                });
            }
            case WORLDSPLITTER -> {
                c.sound(feet, Sound.ENTITY_GENERIC_EXPLODE, 0.6f);
                Set<UUID> hitOnce = new HashSet<>();
                for (double angle : new double[]{-0.35, 0, 0.35}) {
                    Vector v = flat(p).rotateAroundY(angle);
                    c.repeat(1, 14, i -> {
                        Location at = feet.clone().add(v.clone().multiply(i + 1));
                        at.getWorld().spawnParticle(Particle.BLOCK, at.clone().add(0, 0.2, 0), 20, 0.3, 0.1, 0.3,
                                Material.DEEPSLATE.createBlockData());
                        c.dust(at, w.color, 4, 0.2);
                        for (LivingEntity e : c.enemies(p, at, 1.8)) {
                            if (hitOnce.add(e.getUniqueId())) {
                                c.hurt(p, e, 8);
                                e.setVelocity(new Vector(0, 0.6, 0));
                            }
                        }
                        return true;
                    });
                }
            }
            case SERAPHIM -> {
                Location start = p.getEyeLocation();
                RayTraceResult wall = p.getWorld().rayTraceBlocks(start, dir, 30, FluidCollisionMode.NEVER, true);
                double length = wall == null ? 30 : wall.getHitPosition().distance(start.toVector());
                Set<LivingEntity> hits = new HashSet<>();
                for (double d = 1; d <= length; d += 0.5) {
                    Location at = start.clone().add(dir.clone().multiply(d));
                    at.getWorld().spawnParticle(Particle.END_ROD, at, 1, 0, 0, 0, 0);
                    for (var e : at.getWorld().getNearbyEntities(at, 0.6, 0.6, 0.6)) {
                        if (c.isEnemy(p, e)) hits.add((LivingEntity) e);
                    }
                }
                hits.forEach(e -> c.hurt(p, e, 8));
                c.sound(feet, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.5f);
            }
            case DOOMBRINGER -> {
                Vector forward = flat(p);
                for (LivingEntity e : c.enemies(p, feet, 5)) {
                    Vector to = e.getLocation().toVector().subtract(feet.toVector()).setY(0);
                    if (to.lengthSquared() < 0.01 || to.angle(forward) < Math.toRadians(70)) {
                        c.hurt(p, e, 10);
                        e.setVelocity(forward.clone().multiply(0.9).setY(0.35));
                    }
                }
                p.getWorld().spawnParticle(Particle.SWEEP_ATTACK, feet.clone().add(forward.multiply(2)).add(0, 1, 0), 8, 1, 0.3, 1);
                c.sound(feet, Sound.ENTITY_GENERIC_EXPLODE, 1.6f);
            }
            case FATEWEAVER -> {
                Deque<Location> h = c.history.get(p.getUniqueId());
                if (h == null || h.size() < 4 || !h.peekFirst().getWorld().equals(p.getWorld())) return false;
                c.dust(feet.clone().add(0, 1, 0), w.color, 40, 0.5);
                p.teleport(h.peekFirst());
                p.setFallDistance(0);
                h.clear();
                c.sound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.4f);
            }
        }
        return true;
    }

    private boolean ultimate(Player p, Weapon w) {
        Location feet = p.getLocation();
        switch (w) {
            case FROZENDEATH -> {
                c.sound(feet, Sound.ENTITY_PLAYER_HURT_FREEZE, 0.5f);
                c.ring(feet, 8, w.color);
                for (LivingEntity e : c.enemies(p, feet, 8)) {
                    c.hurt(p, e, 4);
                    c.freeze(e, 80, false);
                    e.setFreezeTicks(e.getMaxFreezeTicks() + 80);
                    e.getWorld().spawnParticle(Particle.SNOWFLAKE, e.getLocation().add(0, 1, 0), 60, 0.4, 0.8, 0.4, 0);
                }
            }
            case BLOODREAVER -> {
                c.dust(feet.clone().add(0, 1, 0), w.color, 500, 3);
                explode(p, feet, 7, 14);
            }
            case STARFALL -> {
                Location at = aim(p, 30);
                c.ring(at, 6, w.color);
                c.repeat(8, 8, i -> {
                    double r = i == 0 ? 0 : 4;
                    Location hit = at.clone().add(Math.cos(i * 2.4) * r, 0, Math.sin(i * 2.4) * r);
                    beam(hit.clone().add(3, 12, 3), hit, w.color);
                    explode(p, hit, 3, 6);
                    return true;
                });
            }
            case SOULRENDER -> {
                int souls = c.souls(p);
                if (souls == 0) return false;
                c.setSouls(p, 0);
                c.dust(feet.clone().add(0, 1, 0), w.color, 400, 3);
                explode(p, feet, 7, 6 + souls * 3);
            }
            case TEMPEST -> c.repeat(15, 10, i -> {
                if (!p.isOnline() || p.isDead()) return false;
                c.ring(p.getLocation(), 9, w.color);
                List<LivingEntity> near = c.enemies(p, p.getLocation(), 9);
                Collections.shuffle(near);
                near.stream().limit(3).forEach(e -> {
                    e.getWorld().strikeLightningEffect(e.getLocation());
                    c.hurt(p, e, 4);
                });
                return true;
            });
            case PHANTOMS_GRASP -> {
                Map<UUID, Long> mine = c.marks.getOrDefault(p.getUniqueId(), Map.of());
                List<LivingEntity> marked = c.enemies(p, feet, 30).stream()
                        .filter(e -> mine.getOrDefault(e.getUniqueId(), 0L) > Combat.now()).toList();
                if (marked.isEmpty()) return false;
                marked.forEach(e -> trap(List.of(e), e.getLocation(), 1.5, 100, w.color));
                c.sound(feet, Sound.ENTITY_EVOKER_CAST_SPELL, 0.6f);
            }
            case SUNBREAKER -> {
                c.sound(feet, Sound.ENTITY_BLAZE_SHOOT, 0.4f);
                c.repeat(5, 5, i -> {
                    if (!p.isOnline() || p.isDead()) return false;
                    c.ring(p.getLocation(), 8 - i * 1.5, w.color);
                    if (i == 4) {
                        c.enemies(p, p.getLocation(), 8).forEach(e -> e.setFireTicks(140));
                        explode(p, p.getLocation(), 8, 14);
                    }
                    return true;
                });
            }
            case GRAVEKEEPER -> {
                Location at = aim(p, 15);
                List<LivingEntity> caught = c.enemies(p, at, 5);
                trap(caught, at, 5, 120, w.color);
                c.repeat(20, 6, i -> {
                    c.enemies(p, at, 5).forEach(e -> c.hurt(p, e, 2));
                    return true;
                });
                c.sound(at, Sound.BLOCK_BELL_USE, 0.5f);
            }
            case LEVIATHAN -> {
                Location at = aim(p, 20);
                c.sound(at, Sound.ITEM_TRIDENT_RIPTIDE_3, 0.5f);
                c.repeat(4, 30, i -> {
                    for (int arm = 0; arm < 4; arm++) {
                        double a = i * 0.4 + arm * Math.PI / 2;
                        for (double r = 1; r <= 7; r += 1.5) {
                            c.dust(at.clone().add(Math.cos(a + r * .4) * r, 0.3, Math.sin(a + r * .4) * r), w.color, 1, 0.1);
                        }
                    }
                    for (LivingEntity e : c.enemies(p, at, 8)) {
                        Vector pull = at.toVector().subtract(e.getLocation().toVector()).setY(0);
                        if (pull.lengthSquared() > 1) e.setVelocity(pull.normalize().multiply(0.4).setY(0.05));
                        if (i % 5 == 0) c.hurt(p, e, 2);
                    }
                    return true;
                });
            }
            case BLACKOUT -> {
                c.sound(feet, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.6f);
                c.repeat(20, 8, i -> {
                    feet.getWorld().spawnParticle(Particle.LARGE_SMOKE, feet, 300, 5, 2, 5, 0);
                    for (LivingEntity e : c.enemies(p, feet, 10)) {
                        c.effect(e, PotionEffectType.DARKNESS, 60, 0);
                        c.effect(e, PotionEffectType.WEAKNESS, 40, 0);
                    }
                    return true;
                });
            }
            case WORLDSPLITTER -> {
                c.sound(feet, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.5f);
                Set<UUID> hitOnce = new HashSet<>();
                c.repeat(2, 12, i -> {
                    double radius = i + 1;
                    c.ring(feet, radius, w.color);
                    for (LivingEntity e : c.enemies(p, feet, radius)) {
                        if (hitOnce.add(e.getUniqueId())) {
                            c.hurt(p, e, 16);
                            Vector away = e.getLocation().toVector().subtract(feet.toVector()).setY(0);
                            if (away.lengthSquared() > 0.01) e.setVelocity(away.normalize().multiply(1.6).setY(0.8));
                        }
                    }
                    return true;
                });
            }
            case SERAPHIM -> {
                Location at = aim(p, 30);
                c.sound(at, Sound.BLOCK_BELL_USE, 1.6f);
                c.repeat(5, 7, i -> {
                    c.ring(at, 4, w.color);
                    if (i == 6) { // strikes after 1.5 seconds
                        for (double y = 0; y < 20; y += 0.5) {
                            at.getWorld().spawnParticle(Particle.END_ROD, at.clone().add(0, y, 0), 4, 0.5, 0, 0.5, 0);
                        }
                        at.getWorld().strikeLightningEffect(at);
                        c.enemies(p, at, 4).forEach(e -> c.hurt(p, e, 18));
                    }
                    return true;
                });
            }
            case DOOMBRINGER -> {
                double rage = c.rage.getOrDefault(p.getUniqueId(), 0.0);
                if (rage < 20) return false;
                c.rage.put(p.getUniqueId(), 0.0);
                c.lastStand.put(p.getUniqueId(), new Combat.Stand(Combat.now() + 10_000, rage));
                c.dust(feet.clone().add(0, 1, 0), w.color, 150, 0.8);
                c.sound(feet, Sound.ITEM_TOTEM_USE, 0.6f);
            }
            case FATEWEAVER -> {
                List<LivingEntity> players = c.enemies(p, feet, 10).stream().filter(e -> e instanceof Player).toList();
                if (players.isEmpty()) return false;
                players.forEach(e -> c.freeze(e, 60, true));
                c.ring(feet, 10, w.color);
                c.sound(feet, Sound.BLOCK_BELL_USE, 0.5f);
            }
        }
        return true;
    }

    // ---- helpers ----
    private Vector flat(Player p) {
        double yaw = Math.toRadians(p.getLocation().getYaw());
        return new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    private LivingEntity target(Player p, double range) {
        RayTraceResult r = p.getWorld().rayTrace(p.getEyeLocation(), p.getEyeLocation().getDirection(), range,
                FluidCollisionMode.NEVER, true, 0.5, e -> c.isEnemy(p, e));
        return r != null && r.getHitEntity() instanceof LivingEntity le ? le : null;
    }

    private Location aim(Player p, int range) {
        LivingEntity t = target(p, range);
        if (t != null) return t.getLocation();
        Block b = p.getTargetBlockExact(range);
        return b == null ? p.getLocation() : b.getLocation().add(0.5, 1, 0.5);
    }

    private void beam(Location from, Location to, int color) {
        Vector step = to.toVector().subtract(from.toVector());
        int n = (int) (step.length() * 2) + 1;
        step.multiply(1.0 / n);
        Location at = from.clone();
        for (int i = 0; i < n; i++) c.dust(at.add(step), color, 1, 0);
    }

    private void explode(Player p, Location at, double radius, double damage) {
        at.getWorld().spawnParticle(Particle.EXPLOSION, at, (int) radius * 2, radius / 3, 0.5, radius / 3);
        c.sound(at, Sound.ENTITY_GENERIC_EXPLODE, 1f);
        c.enemies(p, at, radius).forEach(e -> c.hurt(p, e, damage));
    }

    /** Particle projectile. Homes if a target is given; never changes blocks. */
    private void bolt(Player p, Location start, Vector direction, LivingEntity homing, int color,
                      BiConsumer<Location, LivingEntity> onHit) {
        Location at = start.clone();
        Vector v = direction.clone().normalize().multiply(1.2);
        c.repeat(1, 40, i -> {
            if (homing != null && !homing.isDead() && homing.getWorld().equals(at.getWorld())) {
                Vector to = homing.getLocation().add(0, 1, 0).toVector().subtract(at.toVector());
                if (to.lengthSquared() > 0.01) v.add(to.normalize().multiply(0.45)).normalize().multiply(1.2);
            }
            // two half steps so fast bolts don't skip through targets
            for (int s = 0; s < 2; s++) {
                Location next = at.clone().add(v.clone().multiply(0.5));
                if (next.getBlock().getType().isSolid()) { onHit.accept(at.clone(), null); return false; }
                at.add(v.clone().multiply(0.5));
                c.dust(at, color, 3, 0.05);
                for (var e : at.getWorld().getNearbyEntities(at, 0.6, 0.6, 0.6)) {
                    if (c.isEnemy(p, e)) { onHit.accept(at.clone(), (LivingEntity) e); return false; }
                }
            }
            if (i == 39) onHit.accept(at.clone(), null);
            return true;
        });
    }

    private void wave(Player p, int length, double width, int color, java.util.function.Consumer<LivingEntity> hit) {
        Location start = p.getLocation();
        Vector forward = flat(p), side = new Vector(-forward.getZ(), 0, forward.getX());
        Set<UUID> done = new HashSet<>();
        c.repeat(1, length, i -> {
            Location front = start.clone().add(forward.clone().multiply(i + 1));
            for (double s = -width; s <= width; s += 0.5) {
                c.dust(front.clone().add(side.clone().multiply(s)).add(0, 0.3, 0), color, 3, 0.15);
            }
            for (LivingEntity e : c.enemies(p, front, width + 0.5)) {
                if (done.add(e.getUniqueId())) hit.accept(e);
            }
            return true;
        });
    }

    private void trap(List<LivingEntity> targets, Location center, double radius, int duration, int color) {
        targets.forEach(e -> c.trapped.put(e.getUniqueId(), Combat.now() + duration * 50L));
        c.repeat(2, duration / 2, i -> {
            if (i % 3 == 0) for (double y = 0; y <= 2.5; y += 1.25) c.ring(center.clone().add(0, y, 0), radius, color);
            for (LivingEntity e : targets) {
                if (e.isDead() || !e.getWorld().equals(center.getWorld()) || !c.trapped.containsKey(e.getUniqueId())) continue;
                Vector back = center.toVector().subtract(e.getLocation().toVector()).setY(0);
                if (back.length() > radius + 1.5) e.teleport(center);
                else if (back.length() > radius - 0.3) e.setVelocity(back.normalize().multiply(0.45));
            }
            return true;
        });
    }
}
