package net.screenview;

import net.exylia.lib.screen.ScreenMarkup;
import net.exylia.lib.screen.Screens;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

public final class ScreenViewPlugin extends JavaPlugin implements CommandExecutor, TabCompleter {
    private static final String PREFIX = "&8[&bScreenView&8] &r";

    private final Map<String, Command> configuredCommands = new HashMap<>();
    private CommandMap commandMap;
    private Screens exyliaScreens;
    private volatile Map<String, ScreenMarkup> screenMarkups = Map.of();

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

        exyliaScreens = Screens.of(this);
        reloadScreenDefinitions();
        refreshConfiguredCommands();
        getLogger().info("Enabled with " + getScreenNames().size() + " configured ExyliaLib screen(s).");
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
                boolean screensLoaded = reloadScreenDefinitions();
                refreshConfiguredCommands();
                final String message = "&aConfiguration reloaded. Found " + screenMarkups.size() + " screen(s)."
                        + (screensLoaded ? "" : " &eSome screen markup could not be parsed; check the server log.");
                if (sender instanceof Player player) {
                    player.getScheduler().run(this, playerTask -> send(player, message), null);
                } else {
                    send(sender, message);
                }
            });
            return true;
        }

        if (args.length < 1 || args.length > 2) {
            send(sender, "&eUsage: /" + label + " <screen|reload> [player]");
            return true;
        }

        String screenName = findScreenName(args[0]);
        if (screenName == null) {
            send(sender, "&cUnknown screen '&f" + args[0] + "&c'. Use tab completion to see available screens.");
            return true;
        }
        if (args.length == 1) {
            if (!(sender instanceof Player player)) {
                send(sender, "&eConsole usage: /" + label + " <screen> <player>");
                return true;
            }
            openScreen(player, screenName, false);
            return true;
        }
        if (sender instanceof Player && !sender.hasPermission("screenview.admin")) {
            send(sender, "&cOnly console or an administrator can open a screen for another player.");
            return true;
        }
        openForTarget(sender, screenName, args[1], true);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 2 && (sender instanceof Player && sender.hasPermission("screenview.admin")
                || !(sender instanceof Player))) {
            return onlinePlayerNames(args[1]);
        }
        if (args.length != 1) return Collections.emptyList();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        Set<String> suggestions = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (sender.hasPermission("screenview.admin") && "reload".startsWith(prefix)) {
            suggestions.add("reload");
        }
        for (String name : getScreenNames()) {
            ConfigurationSection section = getConfig().getConfigurationSection("screens." + name);
            String permission = permissionFor(section, name);
            boolean canOpen = !(sender instanceof Player player)
                    || permission == null || permission.isBlank() || player.hasPermission(permission);
            if (screenMarkups.containsKey(name) && canOpen
                    && name.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                suggestions.add(name);
            }
        }
        return new ArrayList<>(suggestions);
    }

    private boolean openScreen(Player player, String screenName, boolean bypassPermission) {
        ConfigurationSection section = getConfig().getConfigurationSection("screens." + screenName);
        if (section == null) {
            send(player, "&cThat screen is no longer configured.");
            return false;
        }
        String permission = permissionFor(section, screenName);
        if (!bypassPermission && permission != null && !permission.isBlank() && !player.hasPermission(permission)) {
            send(player, "&cYou do not have permission to open this screen.");
            return false;
        }
        ScreenMarkup markup = screenMarkups.get(screenName);
        if (markup == null) {
            send(player, "&cThis screen has no valid ExyliaLib markup in config.yml.");
            return false;
        }
        if (exyliaScreens.open(player, markup.screen()) == null) {
            send(player, "&cCould not open this screen. Make sure PacketEvents is enabled and check the server log.");
            return false;
        }
        return true;
    }

    private void openForTarget(CommandSender sender, String screenName, String targetName, boolean bypassPermission) {
        send(sender, "&7Requesting screen '&f" + screenName + "&7' for '&f" + targetName + "&7'.");
        Bukkit.getGlobalRegionScheduler().run(this, task -> {
            Player target = Bukkit.getPlayerExact(targetName);
            if (target == null) {
                sendToSender(sender, "&cPlayer '&f" + targetName + "&c' is not online.");
                return;
            }
            target.getScheduler().run(this, playerTask -> openScreen(target, screenName, bypassPermission),
                    () -> sendToSender(sender, "&cPlayer '&f" + targetName + "&c' left before the screen could open."));
        });
    }

    private void sendToSender(CommandSender sender, String message) {
        if (sender instanceof Player player) {
            player.getScheduler().run(this, task -> send(player, message), null);
        } else {
            Bukkit.getGlobalRegionScheduler().run(this, task -> send(sender, message));
        }
    }

    private List<String> onlinePlayerNames(String prefix) {
        String lowerPrefix = prefix.toLowerCase(Locale.ROOT);
        return Bukkit.getOnlinePlayers().stream()
                .map(Player::getName)
                .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(lowerPrefix))
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    private void refreshConfiguredCommands() {
        unregisterConfiguredCommands();
        commandMap = Bukkit.getCommandMap();

        ConfigurationSection screens = getConfig().getConfigurationSection("screens");
        if (screens == null) {
            refreshPlayerCommandTrees();
            return;
        }
        Set<String> configuredNames = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String screenName : screens.getKeys(false)) {
            ConfigurationSection section = screens.getConfigurationSection(screenName);
            if (section == null) continue;

            if (!screenMarkups.containsKey(screenName)) {
                getLogger().warning("Skipping command for screen '" + screenName + "': no valid markup is configured.");
                continue;
            }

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

            String permission = permissionFor(section, screenName);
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

    private boolean reloadScreenDefinitions() {
        Map<String, ScreenMarkup> previous = screenMarkups;
        Map<String, ScreenMarkup> loaded = new HashMap<>();
        boolean allLoaded = true;
        ConfigurationSection screens = getConfig().getConfigurationSection("screens");
        if (screens == null) {
            screenMarkups = Map.of();
            return true;
        }

        for (String name : screens.getKeys(false)) {
            ConfigurationSection section = screens.getConfigurationSection(name);
            String markupText = section == null ? null : section.getString("markup");
            if (markupText == null || markupText.isBlank()) {
                getLogger().warning("Configured screen '" + name + "' has no markup.");
                allLoaded = false;
                if (previous.containsKey(name)) loaded.put(name, previous.get(name));
                continue;
            }
            String sharedCss = getConfig().getString("screen-theme", "");
            String css = section.getString("css", "");
            try {
                ScreenMarkup markup = ScreenMarkup.parse(name, markupText, sharedCss, css);
                bindScreenActions(markup);
                markup.problems().forEach(problem -> getLogger().warning(problem));
                loaded.put(name, markup);
            } catch (IllegalArgumentException exception) {
                getLogger().warning("Configured screen '" + name + "' has invalid ExyliaLib markup: " + exception.getMessage());
                allLoaded = false;
                if (previous.containsKey(name)) loaded.put(name, previous.get(name));
            }
        }
        screenMarkups = Map.copyOf(loaded);
        return allLoaded;
    }

    private void bindScreenActions(ScreenMarkup markup) {
        markup.action("open_screen", (event, args) -> {
            if (args.isEmpty()) {
                send(event.viewer(), "&cThis menu button has no target screen configured.");
                return;
            }
            String target = findScreenName(args.get(0));
            if (target == null || !screenMarkups.containsKey(target)) {
                send(event.viewer(), "&cLeaderboard screen '&f" + args.get(0) + "&c' has not been configured yet.");
                return;
            }
            // Defer replacing the active screen until ExyliaLib finishes this click's input/render pass.
            // Access to the parent menu is already checked; keep its access when navigating within it.
            Player viewer = event.viewer();
            viewer.getScheduler().run(this, task -> openScreen(viewer, target, true), null);
        });
        markup.action("back_to_leaderboard", (event, args) -> {
            Player viewer = event.viewer();
            viewer.getScheduler().run(this, task -> openScreen(viewer, "leaderboard", true), null);
        });
    }

    private List<String> getScreenNames() {
        ConfigurationSection screens = getConfig().getConfigurationSection("screens");
        return screens == null ? List.of() : new ArrayList<>(screens.getKeys(false));
    }

    private String findScreenName(String supplied) {
        for (String name : getScreenNames()) if (name.equalsIgnoreCase(supplied)) return name;
        return null;
    }

    private String permissionFor(ConfigurationSection section, String screenName) {
        return section == null ? "screenview.open." + screenName
                : section.getString("permission", "screenview.open." + screenName);
    }

    private String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    private void send(CommandSender sender, String text) {
        sender.sendMessage(color(PREFIX + text));
    }

    private final class ConfiguredScreenCommand extends Command {
        private final String screenName;

        private ConfiguredScreenCommand(String label, String screenName) {
            super(label);
            this.screenName = screenName;
            setDescription("Open the '" + screenName + "' ExyliaLib screen.");
            setUsage("/" + label);
        }

        @Override
        public boolean execute(CommandSender sender, String label, String[] args) {
            if (args.length == 0) {
                if (sender instanceof Player player) {
                    openScreen(player, screenName, false);
                } else {
                    send(sender, "&eConsole usage: /" + label + " <player>");
                }
                return true;
            }
            if (args.length != 1) {
                send(sender, "&eUsage: /" + label + " [player]");
                return true;
            }
            if (sender instanceof Player && !sender.hasPermission("screenview.admin")) {
                send(sender, "&cOnly console or an administrator can open a screen for another player.");
                return true;
            }
            openForTarget(sender, screenName, args[0], true);
            return true;
        }

        @Override
        public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
            if (args.length == 1 && (!(sender instanceof Player) || sender.hasPermission("screenview.admin"))) {
                return onlinePlayerNames(args[0]);
            }
            return Collections.emptyList();
        }
    }
}
