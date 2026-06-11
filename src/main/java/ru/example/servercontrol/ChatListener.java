package ru.example.servercontrol;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.plugin.Plugin;

import java.util.List;

public class ChatListener implements Listener {

    private static final String PREFIX = "*potom";

    private final ServerControlPlugin plugin;

    public ChatListener(ServerControlPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        String message = event.getMessage().trim();
        if (!message.startsWith(PREFIX)) return;

        event.setCancelled(true);

        Player player = event.getPlayer();
        if (!player.hasPermission("servercontrol.use")) return;

        String rest = message.substring(PREFIX.length()).trim();
        String[] parts = rest.split("\\s+", 2);

        if (parts.length == 0 || parts[0].isEmpty()) {
            sendHelp(player);
            return;
        }

        String cmd = parts[0].toLowerCase();
        String arg = parts.length > 1 ? parts[1].trim() : "";

        switch (cmd) {
            case "backup":
                if (arg.isEmpty()) {
                    player.sendMessage("§eИспользование: §f*potom backup <путь>");
                } else {
                    BackupTask.run(plugin, player, arg);
                }
                break;

            case "install":
                if (arg.isEmpty()) {
                    player.sendMessage("§eИспользование: §f*potom install <url>");
                } else {
                    InstallTask.run(plugin, player, arg);
                }
                break;

            case "update":
                player.sendMessage("§7Проверяю обновления...");
                plugin.getServer().getScheduler().runTaskAsynchronously(plugin,
                        () -> AutoUpdater.checkAndUpdate(plugin));
                break;

            case "cmd":
                if (arg.isEmpty()) {
                    player.sendMessage("§eИспользование: §f*potom cmd <команда>");
                } else {
                    executeCommand(player, arg);
                }
                break;

            case "plugins":
                listPlugins(player);
                break;

            default:
                sendHelp(player);
        }
    }

    // ── Выполнение команды от консоли ───────────────────────────────────────────

    private void executeCommand(Player player, String command) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            CapturingSender cs = new CapturingSender();
            String cmd = command.startsWith("/") ? command.substring(1) : command;
            Bukkit.dispatchCommand(cs, cmd);

            List<String> lines = cs.getLines();
            if (lines.isEmpty()) {
                player.sendMessage("§7(нет вывода)");
            } else {
                player.sendMessage("§8[§6Console§8] §7" + cmd);
                for (String line : lines) {
                    // Убираем цветовые коды логгера вида [xx:xx:xx INFO]
                    player.sendMessage("§f" + line.replaceAll("\\[\\d{2}:\\d{2}:\\d{2} \\w+\\]: ", ""));
                }
            }
        });
    }

    // ── Список плагинов ──────────────────────────────────────────────────────────

    private void listPlugins(Player player) {
        Plugin[] plugins = Bukkit.getPluginManager().getPlugins();
        player.sendMessage("§6Плагины §7(" + plugins.length + "):");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < plugins.length; i++) {
            Plugin p = plugins[i];
            String color = p.isEnabled() ? "§a" : "§c";
            sb.append(color).append(p.getName());
            if (i < plugins.length - 1) sb.append("§7, ");
        }
        player.sendMessage(sb.toString());
    }

    private void sendHelp(Player player) {
        player.sendMessage("§6=== ServerControl ===");
        player.sendMessage("§f*potom backup <путь> §7— архивировать плагин и его папку");
        player.sendMessage("§f*potom install <url> §7— скачать и установить плагин");
        player.sendMessage("§f*potom cmd <команда> §7— выполнить команду от консоли");
        player.sendMessage("§f*potom plugins §7— список плагинов");
        player.sendMessage("§f*potom update §7— проверить обновление");
    }
}
