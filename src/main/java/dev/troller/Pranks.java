package dev.troller;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.WeatherType;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Every prank only sends packets/sounds to the target. Nothing changes in the real world. */
public final class Pranks {

    private final TrollerPlugin plugin;
    private final Visions visions;
    private final Map<UUID, BukkitTask> haunts = new HashMap<>();

    public Pranks(TrollerPlugin plugin, Visions visions) {
        this.plugin = plugin;
        this.visions = visions;
    }

    // ---------- Chat pranks ----------

    public void fakeJoin(Player t, String name) {
        t.sendMessage(Component.translatable("multiplayer.player.joined", Component.text(name))
                .color(NamedTextColor.YELLOW));
    }

    public void fakeLeave(Player t, String name) {
        t.sendMessage(Component.translatable("multiplayer.player.left", Component.text(name))
                .color(NamedTextColor.YELLOW));
    }

    public void fakeAdvancement(Player t, String name) {
        String title = pick("fake-advancements", "I See You");
        Component adv = Component.text("[" + title + "]").color(NamedTextColor.GREEN);
        t.sendMessage(Component.translatable("chat.type.advancement.task", Component.text(name), adv));
    }

    public void ghostChat(Player t) {
        String name = pick("fake-names", "Entity303");
        String msg = pick("creepy-messages", "behind you");
        t.sendMessage(Component.translatable("chat.type.text", Component.text(name), Component.text(msg)));
    }

    // ---------- Sound pranks ----------

    public void footsteps(Player t) {
        Location origin = t.getLocation().clone();
        Vector back = backwards(t);
        for (int i = 0; i < 8; i++) {
            double dist = 9.0 - i * 0.9;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!t.isOnline()) return;
                Location at = origin.clone().add(back.clone().multiply(dist));
                float pitch = 0.85f + ThreadLocalRandom.current().nextFloat() * 0.2f;
                t.playSound(at, stepSound(t), SoundCategory.PLAYERS, 0.8f, pitch);
            }, i * 9L);
        }
    }

    public void door(Player t) {
        Location at = t.getLocation().clone().add(backwards(t).multiply(6));
        t.playSound(at, Sound.BLOCK_WOODEN_DOOR_OPEN, SoundCategory.BLOCKS, 1f, 0.9f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (t.isOnline()) t.playSound(at, Sound.BLOCK_WOODEN_DOOR_CLOSE, SoundCategory.BLOCKS, 1f, 0.9f);
        }, 25L);
    }

    public void creeperHiss(Player t) {
        Location at = t.getLocation().clone().add(backwards(t).multiply(3));
        t.playSound(at, Sound.ENTITY_CREEPER_PRIMED, SoundCategory.HOSTILE, 1f, 1f);
    }

    public void cave(Player t) {
        t.playSound(t.getLocation(), Sound.AMBIENT_CAVE, SoundCategory.AMBIENT, 1f, 1f);
    }

    // ---------- Client-side environment pranks ----------

    public void night(Player t) {
        t.setPlayerTime(18000, false);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (t.isOnline()) t.resetPlayerTime();
        }, 200L);
    }

    public void storm(Player t) {
        t.setPlayerWeather(WeatherType.DOWNFALL);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (t.isOnline()) {
                t.playSound(t.getLocation().add(backwards(t).multiply(40)),
                        Sound.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.WEATHER, 4f, 0.8f);
            }
        }, 60L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (t.isOnline()) t.resetPlayerWeather();
        }, 300L);
    }

    // ---------- Haunt mode: random subtle events so it feels like they're imagining it ----------

    /** @return true if haunt was started, false if it was stopped. */
    public boolean toggleHaunt(Player t) {
        BukkitTask existing = haunts.remove(t.getUniqueId());
        if (existing != null) {
            existing.cancel();
            return false;
        }
        long minutes = plugin.getConfig().getLong("haunt-minutes", 10);
        long end = System.currentTimeMillis() + minutes * 60_000L;
        scheduleHaunt(t.getUniqueId(), end);
        return true;
    }

    private void scheduleHaunt(UUID id, long endMillis) {
        long delay = 20L * ThreadLocalRandom.current().nextInt(45, 181);
        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player p = Bukkit.getPlayer(id);
            if (p == null || System.currentTimeMillis() > endMillis) {
                haunts.remove(id);
                return;
            }
            randomSubtle(p);
            scheduleHaunt(id, endMillis);
        }, delay);
        haunts.put(id, task);
    }

    private void randomSubtle(Player p) {
        switch (ThreadLocalRandom.current().nextInt(7)) {
            case 0 -> footsteps(p);
            case 1 -> door(p);
            case 2 -> cave(p);
            case 3 -> creeperHiss(p);
            case 4 -> ghostChat(p);
            case 5 -> visions.spawnRandom(p);
            default -> fakeLeave(p, pick("fake-names", "Entity303"));
        }
    }

    // ---------- Helpers ----------

    private Vector backwards(Player t) {
        Vector dir = t.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1.0E-4) dir = new Vector(0, 0, 1);
        return dir.normalize().multiply(-1);
    }

    private Sound stepSound(Player t) {
        Block b = t.getLocation().clone().subtract(0, 0.2, 0).getBlock();
        if (b.getType().isAir()) return Sound.BLOCK_STONE_STEP;
        return b.getBlockData().getSoundGroup().getStepSound();
    }

    private String pick(String path, String fallback) {
        List<String> list = plugin.getConfig().getStringList(path);
        if (list.isEmpty()) return fallback;
        return list.get(ThreadLocalRandom.current().nextInt(list.size()));
    }
}
