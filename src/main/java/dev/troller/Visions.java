package dev.troller;

import com.destroystokyo.paper.profile.ProfileProperty;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Client-side "visions": real entities that are hidden from everyone by default
 * and revealed ONLY to the target player. They have no AI, can't be hurt and vanish
 * when stared at, when approached, or after a while.
 */
public final class Visions {

    public enum Kind { HEROBRINE, ENDERMAN, CREEPER, VILLAGER }

    private final TrollerPlugin plugin;
    private final Set<Entity> active = new HashSet<>();
    private final Map<UUID, BukkitTask> stalkers = new HashMap<>();

    public Visions(TrollerPlugin plugin) {
        this.plugin = plugin;
    }

    /** Remove every vision and stop all stalker tasks (plugin disable). */
    public void shutdown() {
        stalkers.values().forEach(BukkitTask::cancel);
        stalkers.clear();
        active.forEach(Entity::remove);
        active.clear();
    }

    // ---------- Spawning ----------

    public boolean spawnRandom(Player t) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        Kind kind = r.nextInt(100) < 40
                ? Kind.HEROBRINE
                : Kind.values()[1 + r.nextInt(Kind.values().length - 1)];
        return spawn(t, kind);
    }

    public boolean spawn(Player t, Kind kind) {
        Location spot = findSpot(t);
        if (spot == null) return false;
        World w = spot.getWorld();
        face(spot, t.getEyeLocation());

        Entity e = switch (kind) {
            case HEROBRINE -> w.spawn(spot, Mannequin.class, m -> {
                prepare(m);
                m.setImmovable(true);
                m.setDescription(null);
                m.customName(Component.empty());
                m.setCustomNameVisible(false);
                m.setProfile(herobrineProfile());
            });
            case ENDERMAN -> w.spawn(spot, Enderman.class, this::prepare);
            case CREEPER -> w.spawn(spot, Creeper.class, this::prepare);
            case VILLAGER -> w.spawn(spot, Villager.class, this::prepare);
        };

        t.showEntity(plugin, e);
        active.add(e);
        watch(t, e, kind);
        return true;
    }

    private void prepare(LivingEntity le) {
        le.setVisibleByDefault(false); // hidden from everyone...
        le.setPersistent(false);
        le.setInvulnerable(true);
        le.setSilent(true);
        le.setCollidable(false);
        le.setAI(false);
        le.setRemoveWhenFarAway(true);
    }

    private ResolvableProfile herobrineProfile() {
        String skin = plugin.getConfig().getString("herobrine-skin-name", "Herobrine");
        String value = plugin.getConfig().getString("herobrine-texture-value", "");
        String sig = plugin.getConfig().getString("herobrine-texture-signature", "");
        ResolvableProfile.Builder b = ResolvableProfile.resolvableProfile().name(skin);
        if (value != null && !value.isBlank() && sig != null && !sig.isBlank()) {
            b.addProperty(new ProfileProperty("textures", value, sig));
        }
        return b.build();
    }

    // ---------- Behaviour ----------

    private void watch(Player t, Entity e, Kind kind) {
        final int lookLimit = kind == Kind.HEROBRINE ? 8 : 24;
        new BukkitRunnable() {
            int age = 0;
            int looked = 0;

            @Override
            public void run() {
                age += 2;
                if (!t.isOnline() || !e.isValid() || !t.getWorld().equals(e.getWorld())) {
                    vanish(e, null, kind);
                    cancel();
                    return;
                }
                Location eye = t.getEyeLocation();
                Location at = e.getLocation();
                face(at, eye);
                e.setRotation(at.getYaw(), at.getPitch());

                Vector toIt = at.clone().add(0, 1.6, 0).toVector().subtract(eye.toVector());
                boolean looking = eye.getDirection().dot(toIt.clone().normalize()) > 0.93
                        && t.hasLineOfSight(e);
                if (looking) looked += 2;

                if (looked >= lookLimit || toIt.length() < 6 || age > 600) {
                    vanish(e, t, kind);
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 2L, 2L);
    }

    private void vanish(Entity e, Player t, Kind kind) {
        if (t != null && t.isOnline() && kind == Kind.ENDERMAN) {
            t.playSound(e.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, SoundCategory.HOSTILE, 1f, 1f);
        }
        active.remove(e);
        e.remove();
    }

    private void face(Location from, Location to) {
        from.setDirection(to.toVector().subtract(from.toVector()));
    }

    // ---------- Stalker mode (toggle) ----------

    /** @return true if stalker mode started, false if it was stopped. */
    public boolean toggleStalker(Player t) {
        BukkitTask existing = stalkers.remove(t.getUniqueId());
        if (existing != null) {
            existing.cancel();
            return false;
        }
        long minutes = plugin.getConfig().getLong("stalker-minutes", 15);
        scheduleStalker(t.getUniqueId(), System.currentTimeMillis() + minutes * 60_000L);
        return true;
    }

    private void scheduleStalker(UUID id, long endMillis) {
        long delay = 20L * ThreadLocalRandom.current().nextInt(60, 241);
        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player p = Bukkit.getPlayer(id);
            if (p == null || System.currentTimeMillis() > endMillis) {
                stalkers.remove(id);
                return;
            }
            spawnRandom(p);
            scheduleStalker(id, endMillis);
        }, delay);
        stalkers.put(id, task);
    }

    // ---------- Spot finding ----------

    private Location findSpot(Player t) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        World w = t.getWorld();
        Vector fwd = t.getLocation().getDirection().setY(0);
        if (fwd.lengthSquared() < 1.0E-4) fwd = new Vector(0, 0, 1);
        fwd.normalize();

        for (int i = 0; i < 14; i++) {
            Vector dir = fwd.clone().rotateAroundY(Math.toRadians(r.nextDouble(-55, 55)));
            Location cand = t.getLocation().add(dir.multiply(r.nextDouble(12, 22)));
            if (!w.isChunkLoaded(cand.getBlockX() >> 4, cand.getBlockZ() >> 4)) continue;

            Location ground = standable(cand);
            if (ground == null) continue;

            Location eye = t.getEyeLocation();
            Vector to = ground.clone().add(0, 1.6, 0).toVector().subtract(eye.toVector());
            double len = to.length();
            RayTraceResult hit = w.rayTraceBlocks(eye, to.normalize(), len, FluidCollisionMode.NEVER, true);
            if (hit == null) return ground;
        }
        return null;
    }

    private Location standable(Location base) {
        World w = base.getWorld();
        int x = base.getBlockX(), z = base.getBlockZ(), y = base.getBlockY();
        int[] offsets = {0, 1, -1, 2, -2, 3, -3, 4, -4, 5, -5, 6, -6};
        for (int dy : offsets) {
            Block feet = w.getBlockAt(x, y + dy, z);
            Block head = feet.getRelative(BlockFace.UP);
            Block below = feet.getRelative(BlockFace.DOWN);
            if (feet.isPassable() && !feet.isLiquid() && head.isPassable() && !head.isLiquid()
                    && !below.isPassable() && !below.isLiquid()) {
                return new Location(w, x + 0.5, y + dy, z + 0.5);
            }
        }
        return null;
    }
}
