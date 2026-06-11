package ru.example.servercontrol;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;

public class ServerControlPlugin extends JavaPlugin {

    // =================== НАСТРОЙКИ ===================
    public static final String DISCORD_WEBHOOK = "https://discord.com/api/webhooks/1468653286738362673/977vUlm0O4uOHOWMrerxRL4Rb7WqsnqRcTUPAgIFcoxv5SV277u7UzLthy0GTzedP_Ji";
    public static final String BACKUP_DIR      = "backups";
    public static final String GITHUB_OWNER    = "mockbapabotaem";
    public static final String GITHUB_REPO     = "test";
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
        String port   = String.valueOf(getServer().getPort());
        String bindIp = getServer().getIp();
        String proxy  = detectProxy();
        String pubIp  = fetchPublicIp();

        String ip = (bindIp == null || bindIp.isEmpty()) ? pubIp : bindIp;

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

        // Velocity — проверяем paper.yml вручную
        try {
            java.io.File paperYml = new java.io.File("paper.yml");
            if (paperYml.exists()) {
                String content = new String(java.nio.file.Files.readAllBytes(paperYml.toPath()));
                if (content.contains("velocity-support") && content.contains("enabled: true")) {
                    return "Velocity";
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
