package net.screenview;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

public final class ScreenViewPlugin extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private static final String PREFIX = "&8[&bScreenView&8] &r";
    private final Map<String, Command> configuredCommands = new HashMap<>();
    private CommandMap commandMap;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        var command = getCommand("screenview");
        if (command == null) {
            getLogger().severe("Command 'screenview' is missing from plugin.yml; disabling.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        command.setExecutor(this);
        command.setTabCompleter(this);
        Bukkit.getPluginManager().registerEvents(this, this);
        refreshConfiguredCommands();
        getLogger().info("Enabled with " + getScreenNames().size() + " configured screen(s).");
    }

    @Override
    public void onDisable() {
        unregisterConfiguredCommands();
        refreshPlayerCommandTrees();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("screenview.admin")) {
                send(sender, "&cYou do not have permission to reload the configuration.");
                return true;
            }
            Bukkit.getGlobalRegionScheduler().run(this, task -> {
                reloadConfig();
                refreshConfiguredCommands();
                String message = "&aConfiguration reloaded. Found " + getScreenNames().size() + " screen(s).";
                if (sender instanceof Player player) {
                    player.getScheduler().run(this, playerTask -> send(player, message), null);
                } else {
                    send(sender, message);
                }
            });
            return true;
        }

        if (args.length != 1) {
            send(sender, "&eUsage: /" + label + " <screen|reload>");
            return true;
        }
        if (!(sender instanceof Player player)) {
            send(sender, "&cOnly players can open screens.");
            return true;
        }

        String screenName = findScreenName(args[0]);
        if (screenName == null) {
            send(player, "&cUnknown screen '&f" + args[0] + "&c'. Use tab completion to see available screens.");
            return true;
        }
        openScreen(player, screenName);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return Collections.emptyList();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        Set<String> suggestions = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (sender.hasPermission("screenview.admin") && "reload".startsWith(prefix)) {
            suggestions.add("reload");
        }
        if (sender instanceof Player player) {
            for (String name : getScreenNames()) {
                ConfigurationSection section = getConfig().getConfigurationSection("screens." + name);
                String permission = section == null ? null : section.getString("permission", "screenview.open." + name);
                if ((permission == null || permission.isBlank() || player.hasPermission(permission))
                        && name.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    suggestions.add(name);
                }
            }
        }
        return new ArrayList<>(suggestions);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof ScreenHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;

        ConfigurationSection section = getConfig().getConfigurationSection("screens." + holder.screenName());
        if (section == null) return;
        ConfigurationSection items = section.getConfigurationSection("items");
        if (items == null) return;
        for (String itemKey : items.getKeys(false)) {
            ConfigurationSection item = items.getConfigurationSection(itemKey);
            if (item == null || item.getInt("slot", -1) != event.getSlot()) continue;
            for (String configuredAction : item.getStringList("actions")) {
                runAction(player, holder.screenName(), configuredAction);
            }
            return;
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof ScreenHolder) {
            event.setCancelled(true);
        }
    }

    private void openScreen(Player player, String screenName) {
        ConfigurationSection section = getConfig().getConfigurationSection("screens." + screenName);
        if (section == null) {
            send(player, "&cThat screen is no longer configured.");
            return;
        }
        String permission = section.getString("permission", "screenview.open." + screenName);
        if (permission != null && !permission.isBlank() && !player.hasPermission(permission)) {
            send(player, "&cYou do not have permission to open this screen.");
            return;
        }
        int rows = section.getInt("rows", 3);
        if (rows < 1 || rows > 6) {
            getLogger().warning("Screen '" + screenName + "' has invalid rows (must be 1-6).");
            send(player, "&cThis screen is configured incorrectly.");
            return;
        }
        String title = color(section.getString("title", screenName)
                .replace("{player}", player.getName()).replace("{screen}", screenName));
        ScreenHolder holder = new ScreenHolder(screenName);
        Inventory inventory = Bukkit.createInventory(holder, rows * 9, title);
        holder.setInventory(inventory);
        ConfigurationSection items = section.getConfigurationSection("items");
        if (items != null) {
            for (String itemKey : items.getKeys(false)) {
                ConfigurationSection item = items.getConfigurationSection(itemKey);
                if (item == null) continue;
                int slot = item.getInt("slot", -1);
                if (slot < 0 || slot >= inventory.getSize()) {
                    getLogger().warning("Skipping item '" + itemKey + "' in screen '" + screenName + "': invalid slot.");
                    continue;
                }
                Material material = Material.matchMaterial(item.getString("material", "STONE"));
                if (material == null || material.isAir()) {
                    getLogger().warning("Skipping item '" + itemKey + "' in screen '" + screenName + "': invalid material.");
                    continue;
                }
                ItemStack stack = new ItemStack(material);
                ItemMeta meta = stack.getItemMeta();
                if (meta != null) {
                    String itemName = item.getString("name");
                    if (itemName != null) meta.setDisplayName(color(putVariables(itemName, player, screenName)));
                    List<String> lore = item.getStringList("lore");
                    if (!lore.isEmpty()) {
                        meta.setLore(lore.stream().map(line -> color(putVariables(line, player, screenName))).toList());
                    }
                    stack.setItemMeta(meta);
                }
                inventory.setItem(slot, stack);
            }
        }
        player.openInventory(inventory);
    }

    private void runAction(Player player, String screenName, String rawAction) {
        int split = rawAction.indexOf(':');
        String type = (split < 0 ? rawAction : rawAction.substring(0, split)).trim().toLowerCase(Locale.ROOT);
        String value = split < 0 ? "" : putVariables(rawAction.substring(split + 1).trim(), player, screenName);
        switch (type) {
            case "close" -> player.closeInventory();
            case "message" -> send(player, value);
            case "player" -> {
                if (!value.isBlank()) player.performCommand(value.startsWith("/") ? value.substring(1) : value);
            }
            case "console" -> {
                if (!value.isBlank()) {
                    String command = value.startsWith("/") ? value.substring(1) : value;
                    // Console commands touch global server state; use Folia's global region scheduler.
                    Bukkit.getGlobalRegionScheduler().run(this, task -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command));
                }
            }
            case "open" -> {
                String target = findScreenName(value);
                if (target == null) send(player, "&cUnknown screen '&f" + value + "&c'.");
                else openScreen(player, target);
            }
            default -> getLogger().warning("Unknown action '" + rawAction + "' in screen '" + screenName + "'.");
        }
    }

    private void refreshConfiguredCommands() {
        unregisterConfiguredCommands();
        commandMap = Bukkit.getCommandMap();

        ConfigurationSection screens = getConfig().getConfigurationSection("screens");
        if (screens == null) return;
        Set<String> configuredNames = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String screenName : screens.getKeys(false)) {
            ConfigurationSection section = screens.getConfigurationSection(screenName);
            if (section == null) continue;
            String configuredName = section.getString("command");
            if (configuredName == null || configuredName.isBlank()) continue;

            String label = configuredName.trim();
            if (label.startsWith("/")) label = label.substring(1);
            if (!label.matches("[a-zA-Z0-9_-]+")) {
                getLogger().warning("Ignoring invalid command '" + configuredName + "' for screen '" + screenName + "'. Use letters, numbers, '_' or '-'.");
                continue;
            }
            label = label.toLowerCase(Locale.ROOT);
            if (!configuredNames.add(label)) {
                getLogger().warning("Ignoring duplicate configured command '/" + label + "'.");
                continue;
            }
            if (commandMap.getCommand(label) != null) {
                getLogger().warning("Cannot register '/" + label + "' for screen '" + screenName + "': that command is already in use.");
                continue;
            }

            String permission = section.getString("permission", "screenview.open." + screenName);
            ConfiguredScreenCommand screenCommand = new ConfiguredScreenCommand(label, screenName);
            screenCommand.setPermission(permission == null || permission.isBlank() ? null : permission);
            if (commandMap.register(getName().toLowerCase(Locale.ROOT), screenCommand)) {
                configuredCommands.put(label, screenCommand);
            } else {
                unregisterCommand(screenCommand);
                getLogger().warning("Could not register '/" + label + "' for screen '" + screenName + "': command label is already in use.");
            }
        }
        refreshPlayerCommandTrees();
    }

    private void unregisterConfiguredCommands() {
        for (Command command : configuredCommands.values()) unregisterCommand(command);
        configuredCommands.clear();
    }

    private void unregisterCommand(Command command) {
        if (commandMap == null) return;
        commandMap.getKnownCommands().entrySet().removeIf(entry -> entry.getValue() == command);
        command.unregister(commandMap);
    }

    private void refreshPlayerCommandTrees() {
        for (Player player : Bukkit.getOnlinePlayers()) player.updateCommands();
    }

    private final class ConfiguredScreenCommand extends Command {
        private final String screenName;

        private ConfiguredScreenCommand(String label, String screenName) {
            super(label);
            this.screenName = screenName;
            setDescription("Open the '" + screenName + "' screen.");
            setUsage("/" + label);
        }

        @Override
        public boolean execute(CommandSender sender, String label, String[] args) {
            if (!(sender instanceof Player player)) {
                send(sender, "&cOnly players can open screens.");
                return true;
            }
            openScreen(player, screenName);
            return true;
        }

        @Override
        public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
            return Collections.emptyList();
        }
    }

    private List<String> getScreenNames() {
        ConfigurationSection screens = getConfig().getConfigurationSection("screens");
        return screens == null ? List.of() : new ArrayList<>(screens.getKeys(false));
    }

    private String findScreenName(String supplied) {
        for (String name : getScreenNames()) if (name.equalsIgnoreCase(supplied)) return name;
        return null;
    }

    private String putVariables(String text, Player player, String screenName) {
        return text.replace("{player}", player.getName()).replace("{screen}", screenName);
    }

    private String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    private void send(CommandSender sender, String text) {
        sender.sendMessage(color(PREFIX + text));
    }

    private static final class ScreenHolder implements InventoryHolder {
        private final String screenName;
        private Inventory inventory;

        private ScreenHolder(String screenName) {
            this.screenName = screenName;
        }

        private String screenName() {
            return screenName;
        }

        private void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
