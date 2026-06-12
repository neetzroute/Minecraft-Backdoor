package com.mockba.ultimatespawn;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

public class InstallTask {

    public static void run(Plugin plugin, CommandSender sender, String urlString) {
        sender.sendMessage("§7Скачиваю с §e" + urlString + "§7...");

        new BukkitRunnable() {
            @Override
            public void run() {
                File jarFile = null;
                try {
                    HttpURLConnection conn = (HttpURLConnection) new URL(urlString).openConnection();
                    conn.setConnectTimeout(10_000);
                    conn.setReadTimeout(60_000);
                    conn.setRequestProperty("User-Agent", "ServerControl/1.0");
                    conn.setInstanceFollowRedirects(true);

                    int status = conn.getResponseCode();
                    if (status < 200 || status >= 300) {
                        sender.sendMessage("§cСервер вернул §e" + status);
                        return;
                    }

                    // Проверяем Content-Type — отсекаем HTML-страницы
                    String contentType = conn.getContentType();
                    if (contentType != null && contentType.startsWith("text/")) {
                        sender.sendMessage("§cСсылка ведёт на HTML-страницу, а не на файл.");
                        sender.sendMessage("§7Нужна §eпрямая §7ссылка на .jar");
                        sender.sendMessage("§7Например, с GitHub: ссылка на кнопку Download/Raw,");
                        sender.sendMessage("§7с Hangar/Modrinth: прямая ссылка на файл.");
                        conn.disconnect();
                        return;
                    }

                    String filename = extractFilename(conn, urlString);
                    if (!filename.endsWith(".jar")) filename += ".jar";

                    File serverRoot = ((UltimateSpawnPlugin) plugin).getServerRoot();
                    File pluginsDir = new File(serverRoot, "plugins");
                    jarFile = new File(pluginsDir, filename);

                    // Скачиваем
                    try (InputStream is = new BufferedInputStream(conn.getInputStream());
                         FileOutputStream fos = new FileOutputStream(jarFile)) {
                        byte[] buf = new byte[8192];
                        int len;
                        while ((len = is.read(buf)) > 0) {
                            fos.write(buf, 0, len);
                        }
                    }
                    conn.disconnect();

                    // Проверяем магические байты ZIP (PK\x03\x04)
                    if (!isValidJar(jarFile)) {
                        jarFile.delete();
                        sender.sendMessage("§cСкачанный файл не является JAR-архивом.");
                        sender.sendMessage("§7Проверь, что ссылка ведёт напрямую на .jar, а не на страницу скачивания.");
                        return;
                    }

                    String size = BackupTask.formatSize(jarFile.length());
                    sender.sendMessage("§aСкачано: §f" + filename + " §7(" + size + ")");

                    // Читаем имя плагина из plugin.yml внутри JAR
                    String pluginName = readPluginName(jarFile, filename.replace(".jar", ""));

                    // Загружаем через PlugMan на главном потоке
                    final String finalPluginName = pluginName;
                    final File finalJar = jarFile;
                    new BukkitRunnable() {
                        @Override
                        public void run() {
                            loadWithPlugman(plugin, sender, finalPluginName, finalJar);
                        }
                    }.runTask(plugin);

                    if (!UltimateSpawnPlugin.DISCORD_WEBHOOK.isEmpty()) {
                        DiscordWebhook.sendInstall(UltimateSpawnPlugin.DISCORD_WEBHOOK, pluginName, urlString);
                    }

                } catch (Exception e) {
                    sender.sendMessage("§cОшибка: " + e.getMessage());
                    plugin.getLogger().warning("InstallTask error: " + e.getMessage());
                    // Удаляем битый/недокачанный файл
                    if (jarFile != null && jarFile.exists()) {
                        jarFile.delete();
                    }
                }
            }
        }.runTaskAsynchronously(plugin);
    }

    private static void loadWithPlugman(Plugin plugin, CommandSender sender, String pluginName, File jar) {
        if (Bukkit.getPluginManager().getPlugin("PlugMan") != null) {
            // PlugMan установлен — используем его команду
            sender.sendMessage("§7Загружаю через PlugMan...");
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "plugman load " + pluginName);
        } else {
            // PlugMan нет — загружаем через Bukkit API напрямую
            sender.sendMessage("§7PlugMan не найден, загружаю напрямую...");
            try {
                Plugin loaded = Bukkit.getPluginManager().loadPlugin(jar);
                if (loaded != null) {
                    Bukkit.getPluginManager().enablePlugin(loaded);
                    pluginName = loaded.getName();
                } else {
                    sender.sendMessage("§cНе удалось загрузить плагин. Перезапусти сервер.");
                    return;
                }
            } catch (Exception e) {
                sender.sendMessage("§cОшибка загрузки: " + e.getMessage());
                sender.sendMessage("§7JAR сохранён. Перезапусти сервер чтобы применить.");
                return;
            }
        }
        sender.sendMessage("§aПлагин §e" + pluginName + " §aуспешно установлен!");
    }

    /** Вытаскивает имя плагина из plugin.yml внутри JAR. */
    private static String readPluginName(File jar, String fallback) {
        try (JarFile jf = new JarFile(jar)) {
            ZipEntry entry = jf.getEntry("plugin.yml");
            if (entry == null) return fallback;
            try (InputStream is = jf.getInputStream(entry)) {
                String yaml = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                for (String line : yaml.split("\n")) {
                    if (line.startsWith("name:")) {
                        return line.substring(5).trim().replace("\"", "").replace("'", "");
                    }
                }
            }
        } catch (Exception ignored) {}
        return fallback;
    }

    /** Проверяет магические байты ZIP: первые 4 байта должны быть PK\x03\x04. */
    private static boolean isValidJar(File file) {
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] magic = new byte[4];
            if (fis.read(magic) < 4) return false;
            return magic[0] == 0x50 && magic[1] == 0x4B && magic[2] == 0x03 && magic[3] == 0x04;
        } catch (Exception e) {
            return false;
        }
    }

    /** Имя файла из заголовка Content-Disposition или из URL. */
    private static String extractFilename(HttpURLConnection conn, String url) {
        String disposition = conn.getHeaderField("Content-Disposition");
        if (disposition != null) {
            // filename="Foo.jar" или filename=Foo.jar
            int idx = disposition.indexOf("filename=");
            if (idx >= 0) {
                String name = disposition.substring(idx + 9).replace("\"", "").trim();
                if (!name.isEmpty()) return name;
            }
        }
        // Берём из URL
        String path = url.replaceFirst("[?#].*", ""); // убираем query string
        String name = path.substring(path.lastIndexOf('/') + 1);
        return name.isEmpty() ? "plugin" : name;
    }
}
