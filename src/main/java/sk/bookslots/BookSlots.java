package sk.bookslots;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.List;

public class BookSlots extends JavaPlugin implements Listener {

    private static final String STRENGTH = "strength";
    private static final String REGEN = "regen";

    // raw sloty v inventari hraca (CRAFTING view): 1 = lavy horny, 2 = pravy horny
    private static final int[] BOOK_SLOTS = {1, 2};

    private NamespacedKey typeKey;
    private NamespacedKey[] storeKeys;

    @Override
    public void onEnable() {
        typeKey = new NamespacedKey(this, "book_type");
        storeKeys = new NamespacedKey[]{
                new NamespacedKey(this, "slot_1"),
                new NamespacedKey(this, "slot_2")
        };

        Bukkit.getPluginManager().registerEvents(this, this);

        // efekty sa obnovuju kazdu sekundu
        Bukkit.getScheduler().runTaskTimer(this, this::applyEffects, 20L, 20L);

        for (Player p : Bukkit.getOnlinePlayers()) {
            restore(p);
        }
    }

    @Override
    public void onDisable() {
        // aby sa knizky nevratili do inventara duplicitne
        for (Player p : Bukkit.getOnlinePlayers()) {
            clearBookSlots(p);
        }
    }

    // ---------- Knizky ----------

    private ItemStack createBook(String type) {
        ItemStack item = new ItemStack(Material.BOOK);
        ItemMeta meta = item.getItemMeta();

        if (type.equals(STRENGTH)) {
            meta.displayName(Component.text("Kniha sily II", NamedTextColor.RED)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("Daj do knizkoveho slotu pri craftingu", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("Efekt: Strength II", NamedTextColor.DARK_RED)
                            .decoration(TextDecoration.ITALIC, false)));
        } else {
            meta.displayName(Component.text("Kniha regeneracie II", NamedTextColor.LIGHT_PURPLE)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("Daj do knizkoveho slotu pri craftingu", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("Efekt: Regeneration II", NamedTextColor.DARK_PURPLE)
                            .decoration(TextDecoration.ITALIC, false)));
        }

        meta.setEnchantmentGlintOverride(true);
        // vlastna textura z resource packu (custom_model_data retazec); bez packu ostane normalna kniha
        CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
        cmd.setStrings(List.of(type + "_book"));
        meta.setCustomModelDataComponent(cmd);
        meta.getPersistentDataContainer().set(typeKey, PersistentDataType.STRING, type);
        item.setItemMeta(meta);
        return item;
    }

    private String bookType(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        String t = item.getItemMeta().getPersistentDataContainer().get(typeKey, PersistentDataType.STRING);
        if (STRENGTH.equals(t) || REGEN.equals(t)) return t;
        return null;
    }

    private boolean isBook(ItemStack item) {
        return bookType(item) != null;
    }

    // ---------- Ulozisko (PDC hraca) ----------

    private ItemStack getStored(Player p, int idx) {
        byte[] data = p.getPersistentDataContainer().get(storeKeys[idx], PersistentDataType.BYTE_ARRAY);
        if (data == null) return null;
        try {
            return ItemStack.deserializeBytes(data);
        } catch (Exception ex) {
            return null;
        }
    }

    private void setStored(Player p, int idx, ItemStack item) {
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        if (item == null || item.getType().isAir() || !isBook(item)) {
            pdc.remove(storeKeys[idx]);
        } else {
            ItemStack one = item.clone();
            one.setAmount(1);
            pdc.set(storeKeys[idx], PersistentDataType.BYTE_ARRAY, one.serializeAsBytes());
        }
    }

    /** Precita sloty z inventara a ulozi ich do PDC. */
    private void sync(Player p) {
        InventoryView view = p.getOpenInventory();
        if (view.getType() != InventoryType.CRAFTING) return;
        for (int i = 0; i < BOOK_SLOTS.length; i++) {
            setStored(p, i, view.getItem(BOOK_SLOTS[i]));
        }
    }

    /** Da knizky z PDC naspat do slotov v inventari. */
    private void restore(Player p) {
        InventoryView view = p.getOpenInventory();
        if (view.getType() != InventoryType.CRAFTING) return;
        for (int i = 0; i < BOOK_SLOTS.length; i++) {
            view.setItem(BOOK_SLOTS[i], getStored(p, i));
        }
    }

    /** Vymaze sloty, aby ich server pri zatvoreni nevratil do inventara. */
    private void clearBookSlots(Player p) {
        InventoryView view = p.getOpenInventory();
        if (view.getType() != InventoryType.CRAFTING) return;
        for (int slot : BOOK_SLOTS) {
            view.setItem(slot, null);
        }
    }

    private void restoreLater(Player p, long delay) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (p.isOnline()) restore(p);
        }, delay);
    }

    // ---------- Efekty ----------

    private void applyEffects(){
        for (Player p : Bukkit.getOnlinePlayers()) {
            for (int i = 0; i < BOOK_SLOTS.length; i++) {
                String type = bookType(getStored(p, i));
                if (type == null) continue;
                if (type.equals(STRENGTH)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 60, 1, true, false, true));
                } else if (type.equals(REGEN)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 60, 1, true, false, true));
                }
            }
        }
    }

    // ---------- Eventy ----------

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getView().getType() != InventoryType.CRAFTING) return;

        int raw = e.getRawSlot();

        if (raw >= 0 && raw <= 4) {
            // vysledok a spodne dva sloty mriezky su zablokovane
            if (raw == 0 || raw >= 3) {
                e.setCancelled(true);
                return;
            }

            // knizkovy slot: zisti, co sa tam chce vlozit
            ItemStack incoming = null;
            boolean placing = false;

            switch (e.getAction()) {
                case PLACE_ALL, PLACE_ONE, PLACE_SOME -> {
                    incoming = e.getCursor();
                    placing = true;
                    // nepovolime stackovanie do obsadeneho slotu
                    ItemStack current = e.getCurrentItem();
                    if (current != null && !current.getType().isAir()) {
                        e.setCancelled(true);
                        return;
                    }
                }
                case SWAP_WITH_CURSOR -> {
                    incoming = e.getCursor();
                    placing = true;
                }
                case HOTBAR_SWAP -> {
                    placing = true;
                    if (e.getClick() == org.bukkit.event.inventory.ClickType.SWAP_OFFHAND) {
                        incoming = p.getInventory().getItemInOffHand();
                    } else {
                        incoming = p.getInventory().getItem(e.getHotbarButton());
                    }
                }
                case PICKUP_ALL, PICKUP_HALF, PICKUP_ONE, PICKUP_SOME,
                     MOVE_TO_OTHER_INVENTORY, DROP_ALL_SLOT, DROP_ONE_SLOT, NOTHING -> {
                    // vyberanie je v poriadku
                }
                default -> {
                    e.setCancelled(true);
                    return;
                }
            }

            if (placing && incoming != null && !incoming.getType().isAir()) {
                if (!isBook(incoming) || incoming.getAmount() > 1) {
                    e.setCancelled(true);
                    p.sendActionBar(Component.text("Sem patria iba kuzelne knizky (po jednej)!", NamedTextColor.RED));
                    return;
                }
            }
        }

        // po kazdom povolenom kliknuti ulozime stav
        Bukkit.getScheduler().runTask(this, () -> sync(p));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getType() != InventoryType.CRAFTING) return;
        for (int s : e.getRawSlots()) {
            if (s >= 0 && s <= 4) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player p)) return;

        if (e.getView().getType() == InventoryType.CRAFTING) {
            sync(p);
            clearBookSlots(p); // aby sa knizky nevratili do inventara
        }
        // po zatvoreni ich hned vratime do slotov
        restoreLater(p, 1L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        restoreLater(e.getPlayer(), 5L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        clearBookSlots(e.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        clearBookSlots(e.getEntity());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        restoreLater(e.getPlayer(), 5L);
    }

    // ---------- Prikaz ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length < 1) {
            sender.sendMessage(Component.text("Pouzitie: /kniha <strength|regen> [hrac]", NamedTextColor.YELLOW));
            return true;
        }

        String type = args[0].equalsIgnoreCase("strength") ? STRENGTH
                : args[0].equalsIgnoreCase("regen") ? REGEN : null;
        if (type == null) {
            sender.sendMessage(Component.text("Typy: strength, regen", NamedTextColor.RED));
            return true;
        }

        Player target;
        if (args.length >= 2) {
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(Component.text("Hrac nie je online.", NamedTextColor.RED));
                return true;
            }
        } else if (sender instanceof Player self) {
            target = self;
        } else {
            sender.sendMessage(Component.text("Zadaj meno hraca.", NamedTextColor.RED));
            return true;
        }

        target.getInventory().addItem(createBook(type)).values()
                .forEach(left -> target.getWorld().dropItemNaturally(target.getLocation(), left));
        sender.sendMessage(Component.text("Kniha pridana pre " + target.getName() + ".", NamedTextColor.GREEN));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.add("strength");
            out.add("regen");
        } else if (args.length == 2) {
            Bukkit.getOnlinePlayers().forEach(pl -> out.add(pl.getName()));
        }
        return out;
    }
}
