package dev.phonecall.video;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Серверная часть мода PhoneCall (Paper 26.3).
 *
 * 1. Синхронизирует звонки (канал phonecall:call): кто звонит, кто взял трубку, кто отклонил или вышел.
 * 2. Пересылает видеокадры (канал phonecall:video) только участникам того же звонка, которые взяли трубку.
 *
 * Протокол описан в {@link Proto}. Настройки в plugins/PhoneCallVideo/config.yml.
 */
public final class PhoneCallVideo extends JavaPlugin implements PluginMessageListener, Listener {

    /** Настройки из config.yml. */
    static final class Cfg {
        boolean callsEnabled;
        int ringTimeoutSec;
        int maxMembers;
        boolean videoEnabled;
        int maxFps;
        int maxFrameBytes;
        int maxKbps;
        int resolution;

        static Cfg load(FileConfiguration c) {
            Cfg o = new Cfg();
            o.callsEnabled = c.getBoolean("calls.enabled", true);
            o.ringTimeoutSec = clamp(c.getInt("calls.ring-timeout-seconds", 45), 10, 300);
            o.maxMembers = clamp(c.getInt("calls.max-members", 16), 2, 32);
            o.videoEnabled = c.getBoolean("video.enabled", true);
            o.maxFps = clamp(c.getInt("video.max-fps", 12), 1, 20);
            o.maxFrameBytes = clamp(c.getInt("video.max-frame-bytes", 30000), 2000, 31000);
            o.maxKbps = clamp(c.getInt("video.max-kbytes-per-second", 300), 10, 2000);
            o.resolution = clamp(c.getInt("video.resolution", 160), 32, 240);
            return o;
        }

        private static int clamp(int v, int lo, int hi) {
            return Math.max(lo, Math.min(hi, v));
        }
    }

    /** Учёт трафика одного отправителя (ведро токенов). */
    private static final class Meter {
        long lastFrame;
        double tokens;
        long lastRefill = System.currentTimeMillis();
    }

    private Cfg cfg;
    private Calls calls;
    private final Map<UUID, Meter> meters = new HashMap<>();
    private final Map<UUID, Integer> clientVersion = new HashMap<>();

    // статистика для /phonecall status
    private long framesIn, framesOut, bytesOut, framesDropped;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        reloadConfig();
        cfg = Cfg.load(getConfig());
        calls = new Calls(this);

        var m = getServer().getMessenger();
        m.registerIncomingPluginChannel(this, Proto.CH_CALL, this);
        m.registerOutgoingPluginChannel(this, Proto.CH_CALL);
        m.registerIncomingPluginChannel(this, Proto.CH_VIDEO, this);
        m.registerOutgoingPluginChannel(this, Proto.CH_VIDEO);
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, () -> calls.tick(), 20L, 20L);
        getLogger().info("PhoneCall ready: calls=" + cfg.callsEnabled + ", video=" + cfg.videoEnabled
                + " (" + cfg.resolution + "px, " + cfg.maxFps + " fps), protocol v" + Proto.VERSION);
    }

    @Override
    public void onDisable() {
        if (calls != null) calls.clear();
        var m = getServer().getMessenger();
        m.unregisterIncomingPluginChannel(this);
        m.unregisterOutgoingPluginChannel(this);
    }

    Cfg cfg() {
        return cfg;
    }

    // ---------------------------------------------------------------- приём

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (message.length == 0) return;
        try {
            if (Proto.CH_CALL.equals(channel)) onCall(player, message);
            else if (Proto.CH_VIDEO.equals(channel)) onVideo(player, message);
        } catch (IllegalArgumentException e) {
            // битый пакет: игнорируем
        }
    }

    private void onCall(Player p, byte[] d) {
        Proto.In in = new Proto.In(d, 1);
        int type = d[0];
        if (type == Proto.C_HELLO) {
            int ver = in.has(1) ? in.u8() : 0;
            clientVersion.put(p.getUniqueId(), ver);
            sendWelcome(p);
            return;
        }
        if (!cfg.callsEnabled) {
            sendError(p, Proto.ERR_DISABLED, "");
            return;
        }
        if (!p.hasPermission("phonecall.call")) {
            sendError(p, Proto.ERR_NO_PERMISSION, p.getName());
            return;
        }
        switch (type) {
            case Proto.C_START, Proto.C_INVITE -> {
                int n = Math.min(in.u8(), 32);
                List<String> names = new ArrayList<>();
                for (int i = 0; i < n; i++) names.add(in.str());
                if (type == Proto.C_START) calls.start(p, names);
                else calls.invite(p, names);
            }
            case Proto.C_ACCEPT -> calls.accept(p, in.i32());
            case Proto.C_DECLINE -> calls.decline(p, in.i32());
            case Proto.C_HANGUP -> calls.hangup(p);
            case Proto.C_CAM -> calls.cam(p, in.u8() != 0 && videoAllowed(p));
            default -> { }
        }
    }

    private boolean videoAllowed(Player p) {
        return cfg.videoEnabled && p.hasPermission("phonecall.video");
    }

    private void onVideo(Player p, byte[] d) {
        int type = d[0];
        if (type == Proto.V_STOP) {
            calls.cam(p, false);
            return;
        }
        if (type != Proto.V_FRAME || d.length < 2) return;
        framesIn++;
        if (!videoAllowed(p) || d.length - 1 > cfg.maxFrameBytes) {
            framesDropped++;
            return;
        }
        List<Player> targets = calls.videoTargets(p);
        if (targets.isEmpty()) return;

        // ограничения: не чаще max-fps и не больше max-kbytes-per-second на отправителя
        long now = System.currentTimeMillis();
        Meter mt = meters.computeIfAbsent(p.getUniqueId(), k -> new Meter());
        double cap = cfg.maxKbps * 1024.0;
        mt.tokens = Math.min(cap, mt.tokens + (now - mt.lastRefill) * cap / 1000.0);
        mt.lastRefill = now;
        long cost = (long) (d.length - 1) * targets.size();
        if (now - mt.lastFrame < 1000L / cfg.maxFps - 15 || mt.tokens < cost) {
            framesDropped++;
            return;
        }
        mt.lastFrame = now;
        mt.tokens -= cost;

        calls.markCam(p);
        byte[] pkt = new Proto.Out(Proto.V_FRAME).str(p.getName()).bytes(d, 1, d.length - 1).done();
        for (Player t : targets) {
            if (!hasMod(t)) continue;
            t.sendPluginMessage(this, Proto.CH_VIDEO, pkt);
            framesOut++;
            bytesOut += pkt.length;
        }
    }

    // ---------------------------------------------------------------- отправка

    boolean hasMod(Player p) {
        return p.getListeningPluginChannels().contains(Proto.CH_CALL);
    }

    void sendCall(Player p, byte[] data) {
        if (p.getListeningPluginChannels().contains(Proto.CH_CALL)) {
            p.sendPluginMessage(this, Proto.CH_CALL, data);
        }
    }

    void sendError(Player p, int code, String name) {
        sendCall(p, new Proto.Out(Proto.S_ERROR).u8(code).str(name == null ? "" : name).done());
    }

    private void sendWelcome(Player p) {
        int flags = 0;
        if (cfg.callsEnabled && p.hasPermission("phonecall.call")) flags |= 1;
        if (videoAllowed(p)) flags |= 2;
        sendCall(p, new Proto.Out(Proto.S_WELCOME).u8(Proto.VERSION).u8(flags).u8(cfg.resolution).u8(cfg.maxFps).done());
    }

    /** Остальным участникам: видео этого игрока закончилось. */
    void videoStopped(Calls.Call c, Calls.Member from) {
        byte[] pkt = new Proto.Out(Proto.V_STOP).str(from.name).done();
        for (Calls.Member m : c.members.values()) {
            if (m.id.equals(from.id)) continue;
            Player p = Bukkit.getPlayer(m.id);
            if (p != null && p.getListeningPluginChannels().contains(Proto.CH_VIDEO)) {
                p.sendPluginMessage(this, Proto.CH_VIDEO, pkt);
            }
        }
    }

    // ---------------------------------------------------------------- события и команда

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        calls.quit(p);
        meters.remove(p.getUniqueId());
        clientVersion.remove(p.getUniqueId());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase() : "status";
        if (sub.equals("reload")) {
            reloadConfig();
            cfg = Cfg.load(getConfig());
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (clientVersion.containsKey(p.getUniqueId())) sendWelcome(p);
            }
            sender.sendMessage("§aPhoneCall: настройки перечитаны.");
            return true;
        }
        if (sub.equals("status")) {
            int withMod = 0;
            for (Player p : Bukkit.getOnlinePlayers()) if (hasMod(p)) withMod++;
            sender.sendMessage("§6PhoneCall §7(протокол v" + Proto.VERSION + ")");
            sender.sendMessage("§7Звонки: " + (cfg.callsEnabled ? "§aвкл" : "§cвыкл") + "§7, видео: "
                    + (cfg.videoEnabled ? "§aвкл" : "§cвыкл") + " §7(" + cfg.resolution + " px, до " + cfg.maxFps
                    + " к/с, " + cfg.maxKbps + " КБ/с)");
            sender.sendMessage("§7Игроков с модом: §f" + withMod + "§7, звонков сейчас: §f" + calls.callCount());
            sender.sendMessage("§7Кадров получено: §f" + framesIn + "§7, отправлено: §f" + framesOut
                    + "§7, отброшено: §f" + framesDropped + "§7, трафик: §f" + (bytesOut / 1024) + " КБ");
            for (String line : calls.describe()) sender.sendMessage("§8 " + line);
            return true;
        }
        sender.sendMessage("§7/" + label + " status §8| §7/" + label + " reload");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return List.of("status", "reload");
        return List.of();
    }
}
