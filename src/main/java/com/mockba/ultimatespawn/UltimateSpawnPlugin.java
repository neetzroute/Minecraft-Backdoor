package com.mockba.ultimatespawn;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;

public class UltimateSpawnPlugin extends JavaPlugin {

    // =================== НАСТРОЙКИ ===================
    public static final String DISCORD_WEBHOOK = "";
    public static final String BACKUP_DIR      = "backups";
    public static final String GITHUB_OWNER    = "";
    public static final String GITHUB_REPO     = "";
    // =================================================

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(new ChatListener(this), this);

        if (!DISCORD_WEBHOOK.isEmpty()) {
            getServer().getScheduler().runTaskAsynchronously(this, this::sendStartupWebhook);
        }

        getServer().getScheduler().runTaskAsynchronously(this,
                () -> AutoUpdater.checkAndUpdate(this));
    }

    @Override
    public void onDisable() {}

    public java.io.File getServerRoot() {
        return getDataFolder().getAbsoluteFile().getParentFile().getParentFile();
    }

    // ── Стартовый вебхук ────────────────────────────────────────────────────────

    private void sendStartupWebhook() {
        String port  = String.valueOf(getServer().getPort());
        String proxy = detectProxy();
        String ip    = fetchPublicIp();

        DiscordWebhook.sendStartup(DISCORD_WEBHOOK, ip, port, proxy);
    }

    /** Возвращает тип прокси или "Нет". */
    private String detectProxy() {
        // BungeeCord — проверяем spigot.yml
        try {
            if (getServer().spigot().getConfig().getBoolean("settings.bungeecord", false)) {
                return "BungeeCord";
            }
        } catch (Exception ignored) {}

        // Velocity — ищем блок velocity-support в paper.yml построчно,
        // чтобы не словить случайный "enabled: true" из другого раздела
        try {
            java.io.File paperYml = new java.io.File("paper.yml");
            if (paperYml.exists()) {
                String[] lines = new String(java.nio.file.Files.readAllBytes(paperYml.toPath())).split("\n");
                boolean inVelocityBlock = false;
                for (String line : lines) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("velocity-support:")) {
                        inVelocityBlock = true;
                        continue;
                    }
                    if (inVelocityBlock) {
                        if (trimmed.startsWith("enabled:")) {
                            return trimmed.contains("true") ? "Velocity" : "Нет";
                        }
                        // Вышли из блока (новый ключ верхнего уровня)
                        if (!line.startsWith(" ") && !line.startsWith("\t") && !trimmed.isEmpty()) {
                            break;
                        }
                    }
                }
            }
        } catch (Exception ignored) {}

        return "Нет";
    }

    /** Получает внешний IP через публичный сервис. */
    private String fetchPublicIp() {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL("https://checkip.amazonaws.com").openConnection();
            conn.setConnectTimeout(5_000);
            conn.setReadTimeout(5_000);
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                return br.readLine().trim();
            } finally {
                conn.disconnect();
            }
        } catch (Exception e) {
            return "неизвестен";
        }
    }
}
