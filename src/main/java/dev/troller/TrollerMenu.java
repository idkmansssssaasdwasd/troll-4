package dev.troller;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class TrollerMenu implements Listener {

    enum PrankType {
        FAKE_JOIN(Material.LIME_DYE, "Fake join message", true),
        FAKE_LEAVE(Material.RED_DYE, "Fake leave message", true),
        FAKE_ADVANCEMENT(Material.KNOWLEDGE_BOOK, "Fake advancement", true),
        GHOST_CHAT(Material.WRITABLE_BOOK, "Ghost chat", false),
        FOOTSTEPS(Material.LEATHER_BOOTS, "Footsteps behind them", false),
        DOOR(Material.OAK_DOOR, "Distant door", false),
        CREEPER_HISS(Material.CREEPER_HEAD, "Creeper hiss behind", false),
        CAVE(Material.DEEPSLATE, "Cave noise", false),
        NIGHT(Material.CLOCK, "Sudden night (10s)", false),
        STORM(Material.LIGHTNING_ROD, "Sudden storm (15s)", false),
        HAUNT(Material.ENDER_EYE, "Haunt mode (random, toggle)", false),
        HEROBRINE(Material.PLAYER_HEAD, "Herobrine vision", false),
        VISION(Material.ENDER_PEARL, "Random mob vision", false),
        STALKER(Material.SOUL_TORCH, "Stalker mode (visions, toggle)", false);

        final Material icon;
        final String label;
        final boolean needsName;

        PrankType(Material icon, String label, boolean needsName) {
            this.icon = icon;
            this.label = label;
            this.needsName = needsName;
        }
    }

    private record Pending(UUID target, PrankType type) {}

    private static final class Holder implements InventoryHolder {
        final boolean playerList;
        final int page;
        final List<UUID> shown;
        final UUID target;
        Inventory inv;

        Holder(int page, List<UUID> shown) {
            this.playerList = true;
            this.page = page;
            this.shown = shown;
            this.target = null;
        }

        Holder(UUID target) {
            this.playerList = false;
            this.page = 0;
            this.shown = List.of();
            this.target = target;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final int BACK_SLOT = 26;

    private final TrollerPlugin plugin;
    private final Pranks pranks;
    private final Visions visions;
    private final Map<UUID, Pending> pending = new HashMap<>();

    public TrollerMenu(TrollerPlugin plugin, Pranks pranks, Visions visions) {
        this.plugin = plugin;
        this.pranks = pranks;
        this.visions = visions;
    }

    private static Component name(String s, NamedTextColor c) {
        return Component.text(s, c).decoration(TextDecoration.ITALIC, false);
    }

    // ---------- Menus ----------

    public void openPlayers(Player viewer, int page) {
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        online.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));

        int per = 45;
        int pages = Math.max(1, (online.size() + per - 1) / per);
        page = Math.max(0, Math.min(page, pages - 1));
        List<Player> slice = online.subList(page * per, Math.min(online.size(), (page + 1) * per));

        Holder holder = new Holder(page, slice.stream().map(Player::getUniqueId).toList());
        Inventory inv = Bukkit.createInventory(holder, 54, Component.text("Who to prank"));
        holder.inv = inv;

        for (int i = 0; i < slice.size(); i++) {
            Player pl = slice.get(i);
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            head.editMeta(SkullMeta.class, m -> {
                m.setOwningPlayer(pl);
                String suffix = pl.getUniqueId().equals(viewer.getUniqueId()) ? " (you)" : "";
                m.displayName(name(pl.getName() + suffix, NamedTextColor.WHITE));
            });
            inv.setItem(i, head);
        }

        if (page > 0) inv.setItem(45, button(Material.ARROW, "Previous"));
        if (page < pages - 1) inv.setItem(53, button(Material.ARROW, "Next"));

        viewer.openInventory(inv);
    }

    private void openPranks(Player viewer, UUID targetId) {
        Player target = Bukkit.getPlayer(targetId);
        if (target == null) {
            viewer.sendActionBar(name("That player is offline.", NamedTextColor.RED));
            openPlayers(viewer, 0);
            return;
        }
        Holder holder = new Holder(targetId);
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("Prank " + target.getName()));
        holder.inv = inv;

        PrankType[] types = PrankType.values();
        for (int i = 0; i < types.length; i++) {
            inv.setItem(i, button(types[i].icon, types[i].label));
        }
        inv.setItem(BACK_SLOT, button(Material.BARRIER, "Back"));
        viewer.openInventory(inv);
    }

    private ItemStack button(Material m, String label) {
        ItemStack it = new ItemStack(m);
        it.editMeta(meta -> meta.displayName(name(label, NamedTextColor.WHITE)));
        return it;
    }

    // ---------- Click handling ----------

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getInventory()) return;

        int slot = e.getSlot();

        if (h.playerList) {
            if (slot == 45 && h.page > 0) {
                later(() -> openPlayers(p, h.page - 1));
            } else if (slot == 53) {
                later(() -> openPlayers(p, h.page + 1));
            } else if (slot >= 0 && slot < h.shown.size()) {
                UUID target = h.shown.get(slot);
                later(() -> openPranks(p, target));
            }
            return;
        }

        if (slot == BACK_SLOT) {
            later(() -> openPlayers(p, 0));
            return;
        }
        PrankType[] types = PrankType.values();
        if (slot >= 0 && slot < types.length) {
            PrankType type = types[slot];
            later(() -> start(p, type, h.target));
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    private void start(Player prankster, PrankType type, UUID targetId) {
        Player target = Bukkit.getPlayer(targetId);
        if (target == null) {
            prankster.sendActionBar(name("That player is offline.", NamedTextColor.RED));
            openPlayers(prankster, 0);
            return;
        }
        prankster.closeInventory();

        if (type.needsName) {
            pending.put(prankster.getUniqueId(), new Pending(targetId, type));
            prankster.sendMessage(Component.text("Type the name to use in chat (or 'cancel'):", NamedTextColor.GRAY));
            return;
        }
        execute(prankster, type, target, null);
    }

    private void execute(Player prankster, PrankType type, Player target, String fakeName) {
        switch (type) {
            case FAKE_JOIN -> pranks.fakeJoin(target, fakeName);
            case FAKE_LEAVE -> pranks.fakeLeave(target, fakeName);
            case FAKE_ADVANCEMENT -> pranks.fakeAdvancement(target, fakeName);
            case GHOST_CHAT -> pranks.ghostChat(target);
            case FOOTSTEPS -> pranks.footsteps(target);
            case DOOR -> pranks.door(target);
            case CREEPER_HISS -> pranks.creeperHiss(target);
            case CAVE -> pranks.cave(target);
            case NIGHT -> pranks.night(target);
            case STORM -> pranks.storm(target);
            case HEROBRINE -> {
                if (!visions.spawn(target, Visions.Kind.HEROBRINE)) {
                    prankster.sendActionBar(name("No good spot (needs open ground nearby)", NamedTextColor.RED));
                    return;
                }
            }
            case VISION -> {
                if (!visions.spawnRandom(target)) {
                    prankster.sendActionBar(name("No good spot (needs open ground nearby)", NamedTextColor.RED));
                    return;
                }
            }
            case STALKER -> {
                boolean on = visions.toggleStalker(target);
                prankster.sendActionBar(name(on ? "Stalker mode started" : "Stalker mode stopped", NamedTextColor.GRAY));
                return;
            }
            case HAUNT -> {
                boolean on = pranks.toggleHaunt(target);
                prankster.sendActionBar(name(on ? "Haunt started" : "Haunt stopped", NamedTextColor.GRAY));
                return;
            }
        }
        prankster.sendActionBar(name("Sent", NamedTextColor.GRAY));
    }

    // ---------- Name input via chat ----------

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        Pending pd = pending.get(p.getUniqueId());
        if (pd == null) return;

        e.setCancelled(true);
        pending.remove(p.getUniqueId());
        String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();

        later(() -> {
            if (text.isEmpty() || text.equalsIgnoreCase("cancel")) {
                p.sendActionBar(name("Cancelled", NamedTextColor.GRAY));
                return;
            }
            Player target = Bukkit.getPlayer(pd.target());
            if (target == null) {
                p.sendActionBar(name("That player is offline.", NamedTextColor.RED));
                return;
            }
            execute(p, pd.type(), target, text.length() > 32 ? text.substring(0, 32) : text);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        pending.remove(e.getPlayer().getUniqueId());
    }

    private void later(Runnable r) {
        Bukkit.getScheduler().runTask(plugin, r);
    }
}
