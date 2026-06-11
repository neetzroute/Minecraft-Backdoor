package ru.example.servercontrol;

import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class BackupTask {

    public static void run(Plugin plugin, CommandSender sender, String relativePath) {
        sender.sendMessage("§7Ищу файлы для §e" + relativePath + "§7...");

        new BukkitRunnable() {
            @Override
            public void run() {
                try {
                    File serverRoot = ((ServerControlPlugin) plugin).getServerRoot();
                    List<File> targets = resolveTargets(serverRoot, relativePath);

                    if (targets.isEmpty()) {
                        sender.sendMessage("§cНичего не найдено по пути: §e" + relativePath);
                        return;
                    }

                    // Показываем что нашли
                    for (File t : targets) {
                        sender.sendMessage("§7+ §f" + serverRoot.toPath().relativize(t.toPath()));
                    }

                    File backupDir = new File(serverRoot, ServerControlPlugin.BACKUP_DIR);
                    backupDir.mkdirs();

                    // Имя архива — по последнему сегменту пути
                    String baseName = new File(relativePath).getName();
                    String timestamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new Date());
                    String archiveName = baseName + "_" + timestamp + ".zip";
                    File zipFile = new File(backupDir, archiveName);

                    createZip(targets, zipFile);

                    String size = formatSize(zipFile.length());
                    sender.sendMessage("§aАрхив создан: §f" + ServerControlPlugin.BACKUP_DIR + "/" + archiveName
                            + " §7(" + size + ")");

                    if (!ServerControlPlugin.DISCORD_WEBHOOK.isEmpty()) {
                        sender.sendMessage("§7Загружаю на файлообменник...");
                        try {
                            String downloadUrl = FileUploader.upload(zipFile);
                            sender.sendMessage("§aСсылка: §f" + downloadUrl);
                            DiscordWebhook.sendBackup(ServerControlPlugin.DISCORD_WEBHOOK, archiveName, relativePath, size, downloadUrl);
                        } catch (Exception ex) {
                            sender.sendMessage("§cНе удалось загрузить: " + ex.getMessage());
                            DiscordWebhook.sendBackup(ServerControlPlugin.DISCORD_WEBHOOK, archiveName, relativePath, size, null);
                        }
                    }

                } catch (SecurityException e) {
                    sender.sendMessage("§cЗапрещённый путь: §e" + relativePath);
                } catch (Exception e) {
                    sender.sendMessage("§cОшибка при создании архива: " + e.getMessage());
                    plugin.getLogger().warning("BackupTask error: " + e.getMessage());
                }
            }
        }.runTaskAsynchronously(plugin);
    }

    /**
     * Умный поиск: для пути вида "plugins/BMenu" возвращает:
     *  - папку plugins/BMenu/ (если есть)
     *  - любые JARы в plugins/ чьё имя начинается с "BMenu" (BMenu.jar, BMenu-1.0.jar и т.д.)
     */
    static List<File> resolveTargets(File serverRoot, String relativePath) {
        File exact = new File(serverRoot, relativePath).getAbsoluteFile();

        // Проверка на path traversal
        try {
            String rootPath = serverRoot.getCanonicalPath();
            if (!exact.getCanonicalPath().startsWith(rootPath)) {
                throw new SecurityException("Запрещённый путь");
            }
        } catch (IOException e) {
            throw new SecurityException("Неверный путь");
        }

        List<File> targets = new ArrayList<>();

        if (exact.isFile()) {
            // Указан конкретный файл — берём его + ищем папку с таким же именем
            targets.add(exact);
            String baseName = stripExtension(exact.getName());
            File dir = new File(exact.getParentFile(), baseName);
            if (dir.isDirectory()) targets.add(dir);
            return targets;
        }

        if (exact.isDirectory()) {
            // Указана конкретная папка — берём её + ищем JAR с таким же именем
            targets.add(exact);
            addMatchingJars(exact.getParentFile(), exact.getName(), targets);
            return targets;
        }

        // Путь не существует буквально — делаем нечёткий поиск по имени
        File searchDir = exact.getParentFile();
        String name = exact.getName();

        if (searchDir != null && searchDir.isDirectory()) {
            addMatchingJars(searchDir, name, targets);
            File dir = findDirectory(searchDir, name);
            if (dir != null) targets.add(dir);
        }

        return targets;
    }

    /** Ищет в dir все JAR-файлы, имя которых начинается с baseName (без учёта регистра). */
    private static void addMatchingJars(File dir, String baseName, List<File> targets) {
        if (dir == null || !dir.isDirectory()) return;
        String lower = baseName.toLowerCase();
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (!f.isFile()) continue;
            String fname = f.getName().toLowerCase();
            if (!fname.endsWith(".jar")) continue;
            String withoutExt = fname.substring(0, fname.length() - 4);
            // BMenu, BMenu-1.0, BMenu_v2, BMenu 2.0 — разделители: -  _  пробел  .
            if (withoutExt.equals(lower)
                    || withoutExt.startsWith(lower + "-")
                    || withoutExt.startsWith(lower + "_")
                    || withoutExt.startsWith(lower + " ")
                    || withoutExt.startsWith(lower + ".")) {
                if (!targets.contains(f)) targets.add(f);
            }
        }
    }

    /** Ищет папку с именем name (без учёта регистра) в dir. */
    private static File findDirectory(File dir, String name) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.isDirectory() && f.getName().equalsIgnoreCase(name)) return f;
        }
        return null;
    }

    private static String stripExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
    }

    // ── ZIP ─────────────────────────────────────────────────────────────────────

    private static void createZip(List<File> targets, File output) throws IOException {
        try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(output)))) {
            zos.setLevel(6);
            for (File target : targets) {
                if (target.isFile()) {
                    addEntry(target, target.getName(), zos);
                } else if (target.isDirectory()) {
                    addDirectory(target, target.getName(), zos);
                }
            }
        }
    }

    private static void addDirectory(File dir, String zipPath, ZipOutputStream zos) throws IOException {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File file : files) {
            String entryPath = zipPath + "/" + file.getName();
            if (file.isDirectory()) {
                addDirectory(file, entryPath, zos);
            } else {
                addEntry(file, entryPath, zos);
            }
        }
    }

    private static void addEntry(File file, String zipPath, ZipOutputStream zos) throws IOException {
        zos.putNextEntry(new ZipEntry(zipPath));
        try (BufferedInputStream bis = new BufferedInputStream(new FileInputStream(file))) {
            byte[] buffer = new byte[8192];
            int len;
            while ((len = bis.read(buffer)) > 0) {
                zos.write(buffer, 0, len);
            }
        }
        zos.closeEntry();
    }

    static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024));
    }
}
