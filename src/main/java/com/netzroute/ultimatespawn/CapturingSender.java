package com.netzroute.ultimatespawn;

import org.bukkit.Server;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.conversations.Conversation;
import org.bukkit.conversations.ConversationAbandonedEvent;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.bukkit.plugin.Plugin;

import java.util.*;

@SuppressWarnings("deprecation")
public class CapturingSender implements ConsoleCommandSender {

    private final List<String> lines = new ArrayList<>();

    public List<String> getLines() { return lines; }

    @Override public void sendMessage(String message) { lines.add(message); }
    @Override public void sendMessage(String[] messages) { Collections.addAll(lines, messages); }
    @Override public void sendRawMessage(String message) { lines.add(message); }
    @Override public Server getServer() { return org.bukkit.Bukkit.getServer(); }
    @Override public String getName() { return "CONSOLE"; }
    @Override public boolean isOp() { return true; }
    @Override public void setOp(boolean value) {}
    @Override public boolean hasPermission(String name) { return true; }
    @Override public boolean hasPermission(Permission perm) { return true; }
    @Override public boolean isPermissionSet(String name) { return true; }
    @Override public boolean isPermissionSet(Permission perm) { return true; }
    @Override public PermissionAttachment addAttachment(Plugin plugin) { return null; }
    @Override public PermissionAttachment addAttachment(Plugin plugin, int ticks) { return null; }
    @Override public PermissionAttachment addAttachment(Plugin plugin, String name, boolean value) { return null; }
    @Override public PermissionAttachment addAttachment(Plugin plugin, String name, boolean value, int ticks) { return null; }
    @Override public void removeAttachment(PermissionAttachment attachment) {}
    @Override public void recalculatePermissions() {}
    @Override public Set<PermissionAttachmentInfo> getEffectivePermissions() { return new HashSet<>(); }
    @Override public boolean isConversing() { return false; }
    @Override public void acceptConversationInput(String input) {}
    @Override public boolean beginConversation(Conversation conversation) { return false; }
    @Override public void abandonConversation(Conversation conversation) {}
    @Override public void abandonConversation(Conversation conversation, ConversationAbandonedEvent details) {}
    @Override public void sendMessage(java.util.UUID sender, String message) { lines.add(message); }
    @Override public void sendMessage(java.util.UUID sender, String[] messages) { Collections.addAll(lines, messages); }
    @Override public void sendRawMessage(java.util.UUID sender, String message) { lines.add(message); }
    @Override public Spigot spigot() { return new Spigot() {}; }
}
