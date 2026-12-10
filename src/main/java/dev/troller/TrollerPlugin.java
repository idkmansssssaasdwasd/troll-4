package dev.troller;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRecipeDiscoverEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.recipe.CraftingBookCategory;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class TrollerPlugin extends JavaPlugin implements Listener {

    private NamespacedKey itemKey;
    private NamespacedKey recipeKey;
    private TrollerMenu menu;
    private Visions visions;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        itemKey = new NamespacedKey(this, "troller");
        recipeKey = new NamespacedKey(this, "troller_recipe");

        visions = new Visions(this);
        Pranks pranks = new Pranks(this, visions);
        menu = new TrollerMenu(this, pranks, visions);

        registerRecipe();

        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(menu, this);
    }

    @Override
    public void onDisable() {
        if (visions != null) visions.shutdown();
        Bukkit.removeRecipe(recipeKey);
    }

    private ItemStack createItem() {
        ItemStack item = new ItemStack(Material.RECOVERY_COMPASS);
        item.editMeta(meta -> {
            meta.displayName(Component.text("the troller", NamedTextColor.DARK_RED)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(Component.text("Right click", NamedTextColor.DARK_GRAY)
                    .decoration(TextDecoration.ITALIC, false)));
            meta.getPersistentDataContainer().set(itemKey, PersistentDataType.BYTE, (byte) 1);
        });
        return item;
    }

    private boolean isTroller(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(itemKey, PersistentDataType.BYTE);
    }

    private void registerRecipe() {
        ShapedRecipe recipe = new ShapedRecipe(recipeKey, createItem());
        recipe.shape(" E ", "ICI", " R ");
        recipe.setIngredient('E', Material.ENDER_PEARL);
        recipe.setIngredient('I', Material.IRON_INGOT);
        recipe.setIngredient('C', Material.COMPARATOR);
        recipe.setIngredient('R', Material.REDSTONE);
        recipe.setCategory(CraftingBookCategory.MISC);
        Bukkit.addRecipe(recipe);
    }

    // --- Keep the recipe out of the recipe book ---

    @EventHandler
    public void onDiscover(PlayerRecipeDiscoverEvent e) {
        if (e.getRecipe().equals(recipeKey)) e.setCancelled(true);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        e.getPlayer().undiscoverRecipe(recipeKey);
    }

    // --- Using the remote ---

    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!isTroller(e.getItem())) return;

        e.setCancelled(true);
        Player p = e.getPlayer();
        menu.openPlayers(p, 0);
    }
}
