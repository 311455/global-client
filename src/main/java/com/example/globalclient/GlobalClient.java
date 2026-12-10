package com.example.globalclient;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import com.google.gson.JsonParser;
import com.google.gson.JsonObject;
import com.google.gson.JsonArray;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.URI;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.Base64;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.*;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.glfw.GLFW;

import java.util.*;
import java.util.function.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

public class GlobalClient implements ClientModInitializer {

    // =====================================================================
    //  KONFIGURACJA
    // =====================================================================
    public static class Cfg {
        // combat
        public static boolean enabled = false;
        public static double range = 4.0;
        public static boolean hostile = true, passive = false, armorStands = false;
        public static boolean autoTap = false;
        public static boolean fakeLag = false;
        public static double fakeLagMs = 150;
        // visuals
        public static boolean glow = true;
        public static boolean chinaHat = true, hatRainbow = true;
        public static double hatSize = 0.7;
        public static boolean rangeCircle = false, mobEsp = false, fullBox = false;
        public static boolean snake = false, snakeRainbow = true;
        public static double snakeLength = 14, snakeSize = 0.3;
        public static boolean targetRender = true, targetRainbow = false, healthEsp = true;
        public static boolean auraRunes = false, auraRainbow = true;
        public static boolean baseFinder = false;
        public static double baseFinderRadius = 40;
        public static int baseFinderLabel = 0;
        public static boolean spotifyEnabled = false, spotifyRainbow = true;
        public static boolean sky = false, skyRainbow = false;
        public static double skyR = 225, skyG = 230, skyB = 255;
        public static double skyStrands = 5, skyRadius = 220;
        public static boolean jumpCircles = false, jumpCircleRainbow = false;
        public static double jumpCircleR = 60, jumpCircleG = 140, jumpCircleB = 255;
        public static boolean glass = false, glassRainbow = false;
        public static double glassR = 255, glassG = 255, glassB = 255;
        public static boolean rainPuddles = false;
        public static int rainMode = 0;
        public static double puddleR = 70, puddleG = 150, puddleB = 230;
        public static double spotifyR = 160, spotifyG = 80, spotifyB = 255;
        public static double auraR = 110, auraG = 90, auraB = 255;
        public static double auraCount = 6, auraRadius = 1.4;
        public static int targetMode = 0; // 0 Legacy, 1 Ghost
        public static double targetR = 255, targetG = 126, targetB = 182;
        // hud
        public static boolean hud = true, hudWatermark = true, hudArray = true,
                hudTarget = true, hudInfo = true, hudPills = false;
        public static int hudMode = 0; // 0 = 2D, 1 = 3D
    }

    // =====================================================================
    //  MODUŁY I USTAWIENIA
    // =====================================================================
    public enum Category {
        COMBAT("Combat"), VISUAL("Visuals"), RENDER("Render");
        public final String label;
        Category(String l) { label = l; }
    }

    public static abstract class Setting {
        public final String name;
        protected Setting(String n) { name = n; }
    }
    public static class BoolSetting extends Setting {
        public final BooleanSupplier get; public final Consumer<Boolean> set;
        public BoolSetting(String n, BooleanSupplier g, Consumer<Boolean> s) { super(n); get = g; set = s; }
    }
    public static class NumSetting extends Setting {
        public final double min, max, step; public final DoubleSupplier get; public final DoubleConsumer set;
        public NumSetting(String n, double mi, double ma, double st, DoubleSupplier g, DoubleConsumer s) {
            super(n); min = mi; max = ma; step = st; get = g; set = s;
        }
    }
    public static class ModeSetting extends Setting {
        public final String[] modes; public final IntSupplier get; public final IntConsumer set;
        public ModeSetting(String n, String[] m, IntSupplier g, IntConsumer s) { super(n); modes = m; get = g; set = s; }
    }

    public static class Mod {
        public final String name; public final Category category;
        public final BooleanSupplier enabled; public final Consumer<Boolean> setEnabled;
        public final List<Setting> settings = new ArrayList<>();
        public boolean expanded = false, keyDown = false;
        public int key = -1;
        public float anim = 0f, hudAnim = 0f;
        public String desc = "";

        public Mod(String n, Category c, BooleanSupplier e, Consumer<Boolean> s) {
            name = n; category = c; enabled = e; setEnabled = s;
        }
        public Mod add(Setting s) { settings.add(s); return this; }
        public Mod desc(String d) { desc = d; return this; }
    }

    public static final List<Mod> ALL = new ArrayList<>();

    static {
        ALL.add(new Mod("KillAura", Category.COMBAT, () -> Cfg.enabled, v -> Cfg.enabled = v)
                .add(new NumSetting("Zasięg", 2.0, 6.0, 0.5, () -> Cfg.range, v -> Cfg.range = v))
                .add(new BoolSetting("Wrogie moby", () -> Cfg.hostile, v -> Cfg.hostile = v))
                .add(new BoolSetting("Pasywne moby", () -> Cfg.passive, v -> Cfg.passive = v))
                .add(new BoolSetting("Armor Standy", () -> Cfg.armorStands, v -> Cfg.armorStands = v))
                .add(new BoolSetting("Health ESP", () -> Cfg.healthEsp, v -> Cfg.healthEsp = v))
                .add(new BoolSetting("Target Render", () -> Cfg.targetRender, v -> Cfg.targetRender = v))
                .add(new ModeSetting("Tryb", new String[]{"Legacy", "Ghost"}, () -> Cfg.targetMode, v -> Cfg.targetMode = v))
                .add(new NumSetting("Kolor R", 0, 255, 5, () -> Cfg.targetR, v -> Cfg.targetR = v))
                .add(new NumSetting("Kolor G", 0, 255, 5, () -> Cfg.targetG, v -> Cfg.targetG = v))
                .add(new NumSetting("Kolor B", 0, 255, 5, () -> Cfg.targetB, v -> Cfg.targetB = v))
                .add(new BoolSetting("Rainbow", () -> Cfg.targetRainbow, v -> Cfg.targetRainbow = v))
                .desc("Automatycznie atakuje najbliższego moba w zasięgu."));

        ALL.add(new Mod("Auto Tap", Category.COMBAT, () -> Cfg.autoTap, v -> Cfg.autoTap = v)
                .desc("Resetuje sprint po trafieniu dla większego odrzutu."));

        ALL.add(new Mod("Fake Lag", Category.COMBAT, () -> Cfg.fakeLag, v -> Cfg.fakeLag = v)
                .add(new NumSetting("Opóźnienie (ms)", 50, 500, 50, () -> Cfg.fakeLagMs, v -> Cfg.fakeLagMs = v))
                .desc("Opóźnia pakiety ruchu do testów sieciowych."));

        ALL.add(new Mod("China Hat", Category.VISUAL, () -> Cfg.chinaHat, v -> Cfg.chinaHat = v)
                .add(new NumSetting("Rozmiar", 0.4, 1.2, 0.1, () -> Cfg.hatSize, v -> Cfg.hatSize = v))
                .add(new BoolSetting("Rainbow", () -> Cfg.hatRainbow, v -> Cfg.hatRainbow = v))
                .desc("Stożkowy kapelusz unoszący się nad głową."));

        ALL.add(new Mod("Snake", Category.VISUAL, () -> Cfg.snake, v -> Cfg.snake = v)
                .add(new NumSetting("Długość", 6, 40, 2, () -> Cfg.snakeLength, v -> Cfg.snakeLength = v))
                .add(new NumSetting("Rozmiar", 0.2, 0.6, 0.1, () -> Cfg.snakeSize, v -> Cfg.snakeSize = v))
                .add(new BoolSetting("Rainbow", () -> Cfg.snakeRainbow, v -> Cfg.snakeRainbow = v))
                .desc("Wąż z kostek pełzający Twoim śladem."));

        ALL.add(new Mod("Range Circle", Category.VISUAL, () -> Cfg.rangeCircle, v -> Cfg.rangeCircle = v)
                .desc("Rysuje okrąg zasięgu KillAury na ziemi."));
        ALL.add(new Mod("Mob ESP", Category.VISUAL, () -> Cfg.mobEsp, v -> Cfg.mobEsp = v)
                .desc("Obrys mobów widoczny przez ściany."));
        ALL.add(new Mod("Full Box", Category.VISUAL, () -> Cfg.fullBox, v -> Cfg.fullBox = v)
                .desc("Wypełnione boxy wokół mobów."));
        ALL.add(new Mod("Target Glow", Category.VISUAL, () -> Cfg.glow, v -> Cfg.glow = v)
                .desc("Podświetla aktualny cel KillAury."));

        ALL.add(new Mod("Aura Runes", Category.VISUAL, () -> Cfg.auraRunes, v -> Cfg.auraRunes = v)
                .add(new NumSetting("Ilość", 2, 12, 1, () -> Cfg.auraCount, v -> Cfg.auraCount = v))
                .add(new NumSetting("Promień", 0.8, 3.0, 0.1, () -> Cfg.auraRadius, v -> Cfg.auraRadius = v))
                .add(new NumSetting("Kolor R", 0, 255, 5, () -> Cfg.auraR, v -> Cfg.auraR = v))
                .add(new NumSetting("Kolor G", 0, 255, 5, () -> Cfg.auraG, v -> Cfg.auraG = v))
                .add(new NumSetting("Kolor B", 0, 255, 5, () -> Cfg.auraB, v -> Cfg.auraB = v))
                .add(new BoolSetting("Rainbow", () -> Cfg.auraRainbow, v -> Cfg.auraRainbow = v))
                .desc("Świecące runy krążące wokół gracza."));

        ALL.add(new Mod("Base Finder", Category.RENDER, () -> Cfg.baseFinder, v -> {
            Cfg.baseFinder = v;
            if (v) BaseFinder.startScan(MinecraftClient.getInstance()); else BaseFinder.stop();
        })
                .add(new NumSetting("Promień skanu", 16, 64, 8, () -> Cfg.baseFinderRadius, v -> Cfg.baseFinderRadius = v))
                .add(new ModeSetting("Etykieta", new String[]{"Baza", "Dom", "Skarbiec", "Sus Arena"},
                        () -> Cfg.baseFinderLabel, v -> Cfg.baseFinderLabel = v))
                .desc("Szuka zgubionych budowli po skupiskach bloków gracza."));

        ALL.add(new Mod("Spotify Now Playing", Category.RENDER, () -> Cfg.spotifyEnabled, v -> Cfg.spotifyEnabled = v)
                .add(new BoolSetting("Rainbow", () -> Cfg.spotifyRainbow, v -> Cfg.spotifyRainbow = v))
                .add(new NumSetting("Kolor R", 0, 255, 5, () -> Cfg.spotifyR, v -> Cfg.spotifyR = v))
                .add(new NumSetting("Kolor G", 0, 255, 5, () -> Cfg.spotifyG, v -> Cfg.spotifyG = v))
                .add(new NumSetting("Kolor B", 0, 255, 5, () -> Cfg.spotifyB, v -> Cfg.spotifyB = v))
                .desc("Fruwający tytuł i wykonawca z aktualnie granego utworu na Spotify."));

        ALL.add(new Mod("Sky", Category.RENDER, () -> Cfg.sky, v -> Cfg.sky = v)
                .add(new NumSetting("Ilość smug", 2, 10, 1, () -> Cfg.skyStrands, v -> Cfg.skyStrands = v))
                .add(new NumSetting("Promień", 100, 400, 20, () -> Cfg.skyRadius, v -> Cfg.skyRadius = v))
                .add(new NumSetting("Kolor R", 0, 255, 5, () -> Cfg.skyR, v -> Cfg.skyR = v))
                .add(new NumSetting("Kolor G", 0, 255, 5, () -> Cfg.skyG, v -> Cfg.skyG = v))
                .add(new NumSetting("Kolor B", 0, 255, 5, () -> Cfg.skyB, v -> Cfg.skyB = v))
                .add(new BoolSetting("Rainbow", () -> Cfg.skyRainbow, v -> Cfg.skyRainbow = v))
                .desc("Wijące się smugi świateł wysoko na niebie."));

        ALL.add(new Mod("Rain Puddles", Category.RENDER, () -> Cfg.rainPuddles, v -> Cfg.rainPuddles = v)
                .add(new ModeSetting("Tryb", new String[]{"Zawsze", "Podczas deszczu"},
                        () -> Cfg.rainMode, v -> Cfg.rainMode = v))
                .add(new NumSetting("Kolor R", 0, 255, 5, () -> Cfg.puddleR, v -> Cfg.puddleR = v))
                .add(new NumSetting("Kolor G", 0, 255, 5, () -> Cfg.puddleG, v -> Cfg.puddleG = v))
                .add(new NumSetting("Kolor B", 0, 255, 5, () -> Cfg.puddleB, v -> Cfg.puddleB = v))
                .desc("Pulsujące kałuże na ziemi wokół gracza (bez prawdziwych odbić)."));

        ALL.add(new Mod("Glass", Category.VISUAL, () -> Cfg.glass, v -> Cfg.glass = v)
                .add(new NumSetting("Kolor R", 0, 255, 5, () -> Cfg.glassR, v -> Cfg.glassR = v))
                .add(new NumSetting("Kolor G", 0, 255, 5, () -> Cfg.glassG, v -> Cfg.glassG = v))
                .add(new NumSetting("Kolor B", 0, 255, 5, () -> Cfg.glassB, v -> Cfg.glassB = v))
                .add(new BoolSetting("Rainbow", () -> Cfg.glassRainbow, v -> Cfg.glassRainbow = v))
                .desc("Świecąca, szklana sylwetka Twojej postaci (trzecia osoba)."));

        ALL.add(new Mod("Jump Circles", Category.VISUAL, () -> Cfg.jumpCircles, v -> Cfg.jumpCircles = v)
                .add(new NumSetting("Kolor R", 0, 255, 5, () -> Cfg.jumpCircleR, v -> Cfg.jumpCircleR = v))
                .add(new NumSetting("Kolor G", 0, 255, 5, () -> Cfg.jumpCircleG, v -> Cfg.jumpCircleG = v))
                .add(new NumSetting("Kolor B", 0, 255, 5, () -> Cfg.jumpCircleB, v -> Cfg.jumpCircleB = v))
                .add(new BoolSetting("Rainbow", () -> Cfg.jumpCircleRainbow, v -> Cfg.jumpCircleRainbow = v))
                .desc("Rozszerzające się okręgi pojawiające się przy każdym skoku."));

        ALL.add(new Mod("HUD", Category.VISUAL, () -> Cfg.hud, v -> Cfg.hud = v)
                .add(new BoolSetting("Watermark", () -> Cfg.hudWatermark, v -> Cfg.hudWatermark = v))
                .add(new BoolSetting("Lista modułów", () -> Cfg.hudArray, v -> Cfg.hudArray = v))
                .add(new BoolSetting("Target HUD", () -> Cfg.hudTarget, v -> Cfg.hudTarget = v))
                .add(new BoolSetting("Info (XYZ/BPS)", () -> Cfg.hudInfo, v -> Cfg.hudInfo = v))
                .add(new ModeSetting("Tryb HUD", new String[]{"2D", "3D"}, () -> Cfg.hudMode, v -> Cfg.hudMode = v))
                .add(new BoolSetting("Info Pills", () -> Cfg.hudPills, v -> Cfg.hudPills = v))
                .desc("Watermark, lista modułów, target HUD i info."));

    }

    // =====================================================================
    //  FAKE LAG (mixin wywołuje shouldHold)
    // =====================================================================
    public static class FakeLag {
        private static final Queue<Packet<?>> queue = new ArrayDeque<>();
        private static long firstHeld = 0;
        private static boolean flushing = false;

        /** Wywoływane z mixina dla każdego wysyłanego pakietu. true = pakiet zatrzymany. */
        public static boolean shouldHold(Packet<?> p, ClientConnection conn) {
            if (flushing) return false;
            if (Cfg.fakeLag && p instanceof PlayerMoveC2SPacket) {
                if (queue.isEmpty()) firstHeld = System.currentTimeMillis();
                queue.add(p);
                return true;
            }
            if (!queue.isEmpty()) flush(conn); // zachowaj kolejność pakietów
            return false;
        }

        static void tick(ClientConnection c) {
            if (queue.isEmpty()) return;
            long max = (long) Math.min(Cfg.fakeLagMs, 500);
            if (!Cfg.fakeLag || System.currentTimeMillis() - firstHeld >= max) flush(c);
        }

        static void flush(ClientConnection c) {
            flushing = true;
            try { Packet<?> p; while ((p = queue.poll()) != null) c.send(p); }
            finally { flushing = false; }
        }

        static void clear() { queue.clear(); }
    }

    // =====================================================================
    //  BASE FINDER (skanuje okolicę w poszukiwaniu zgubionych budowli gracza)
    // =====================================================================
    public static class BaseFinder {
        private static final Set<Block> TARGETS = Set.of(
                Blocks.TORCH, Blocks.WALL_TORCH, Blocks.SOUL_TORCH, Blocks.SOUL_WALL_TORCH,
                Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.FURNACE, Blocks.BLAST_FURNACE,
                Blocks.CRAFTING_TABLE, Blocks.ENCHANTING_TABLE, Blocks.BREWING_STAND,
                Blocks.BEACON, Blocks.ANVIL, Blocks.HOPPER);

        public static class Found {
            public final Vec3d pos; public final int weight;
            Found(Vec3d p, int w) { pos = p; weight = w; }
        }

        private static final Deque<int[]> queue = new ArrayDeque<>();
        private static final List<BlockPos> hits = new ArrayList<>();
        public static final List<Found> results = new ArrayList<>();
        private static boolean scanning = false;
        private static int originX, originZ, minY, maxY;

        public static void startScan(MinecraftClient mc) {
            if (mc.player == null || mc.world == null) return;
            queue.clear(); hits.clear(); results.clear();
            scanning = true;
            BlockPos p = mc.player.getBlockPos();
            originX = p.getX(); originZ = p.getZ();
            minY = Math.max(mc.world.getBottomY(), p.getY() - 48);
            maxY = Math.min(mc.world.getTopY() - 1, p.getY() + 48);
            int r = (int) Cfg.baseFinderRadius;
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++)
                    if (dx * dx + dz * dz <= r * r) queue.add(new int[]{originX + dx, originZ + dz});
        }

        public static void stop() { scanning = false; queue.clear(); hits.clear(); results.clear(); }

        static void tick(MinecraftClient mc) {
            if (!scanning || mc.world == null) return;
            int budget = 25; // kolumn na tick, żeby nie zamrozić gry
            while (budget-- > 0 && !queue.isEmpty()) {
                int[] col = queue.poll();
                if (!mc.world.isChunkLoaded(col[0] >> 4, col[1] >> 4)) continue;
                BlockPos.Mutable mpos = new BlockPos.Mutable();
                for (int y = minY; y <= maxY; y++) {
                    mpos.set(col[0], y, col[1]);
                    Block found = mc.world.getBlockState(mpos).getBlock();
                    if (TARGETS.contains(found) || found instanceof net.minecraft.block.BedBlock) {
                        hits.add(mpos.toImmutable());
                    }
                }
            }
            if (queue.isEmpty()) {
                cluster();
                scanning = false;
            }
        }

        private static void cluster() {
            List<BlockPos> remaining = new ArrayList<>(hits);
            double clusterDist = 10.0;
            while (!remaining.isEmpty()) {
                BlockPos seed = remaining.remove(0);
                List<BlockPos> group = new ArrayList<>();
                group.add(seed);
                boolean grew = true;
                while (grew) {
                    grew = false;
                    Iterator<BlockPos> it = remaining.iterator();
                    while (it.hasNext()) {
                        BlockPos p = it.next();
                        for (BlockPos g : group) {
                            if (p.getSquaredDistance(g) <= clusterDist * clusterDist) {
                                group.add(p); it.remove(); grew = true; break;
                            }
                        }
                    }
                }
                if (group.size() >= 4) {
                    double sx = 0, sy = 0, sz = 0;
                    for (BlockPos p : group) { sx += p.getX(); sy += p.getY(); sz += p.getZ(); }
                    int n = group.size();
                    results.add(new Found(new Vec3d(sx / n + 0.5, sy / n, sz / n + 0.5), n));
                }
            }
            results.sort((a, b) -> b.weight - a.weight);
        }

        public static boolean isScanning() { return scanning; }
    }

    // =====================================================================
    //  SPOTIFY NOW PLAYING (oficjalne Web API: tylko tytuł + wykonawca, bez tekstów)
    // =====================================================================
    public static class Spotify {
        private static final HttpClient HTTP = HttpClient.newHttpClient();
        private static final java.util.concurrent.ExecutorService EXEC =
                java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                    Thread t = new Thread(r, "globalclient-spotify");
                    t.setDaemon(true);
                    return t;
                });

        private static String clientId = "", clientSecret = "";
        private static int redirectPort = 51823;
        private static volatile String accessToken = null, refreshToken = null;
        private static volatile long tokenExpiresAt = 0;
        private static volatile boolean authInProgress = false;
        private static long lastPoll = 0;
        private static boolean configLoaded = false;

        public static volatile String trackLine = "";
        public static volatile String status = "Nieskonfigurowane";

        private static Path configDir() {
            return FabricLoader.getInstance().getConfigDir().resolve("globalclient");
        }

        public static void loadConfig() {
            if (configLoaded) return;
            configLoaded = true;
            try {
                Path dir = configDir();
                Files.createDirectories(dir);
                Path cfg = dir.resolve("spotify.properties");
                java.util.Properties p = new java.util.Properties();
                boolean existed = Files.exists(cfg);
                if (existed) { try (var in = Files.newInputStream(cfg)) { p.load(in); } }
                clientId = p.getProperty("client_id", "");
                clientSecret = p.getProperty("client_secret", "");
                redirectPort = Integer.parseInt(p.getProperty("redirect_port", "51823"));
                if (!existed || clientId.isEmpty()) {
                    p.setProperty("client_id", clientId.isEmpty() ? "WKLEJ_TU_CLIENT_ID" : clientId);
                    p.setProperty("client_secret", clientSecret.isEmpty() ? "WKLEJ_TU_CLIENT_SECRET" : clientSecret);
                    p.setProperty("redirect_port", String.valueOf(redirectPort));
                    try (var out = Files.newOutputStream(cfg)) {
                        p.store(out, "Global Client - dane aplikacji Spotify z developer.spotify.com/dashboard. "
                                + "Redirect URI w aplikacji Spotify musi byc: http://127.0.0.1:" + redirectPort + "/callback");
                    }
                }
                Path tok = dir.resolve("spotify_token.properties");
                if (Files.exists(tok)) {
                    java.util.Properties tp = new java.util.Properties();
                    try (var in = Files.newInputStream(tok)) { tp.load(in); }
                    refreshToken = tp.getProperty("refresh_token", null);
                }
            } catch (Exception e) { status = "Błąd konfiguracji"; }
        }

        private static void saveTokens() {
            try {
                Path dir = configDir();
                Files.createDirectories(dir);
                java.util.Properties tp = new java.util.Properties();
                if (refreshToken != null) tp.setProperty("refresh_token", refreshToken);
                try (var out = Files.newOutputStream(dir.resolve("spotify_token.properties"))) {
                    tp.store(out, "Global Client - token Spotify. Nie udostępniaj tego pliku nikomu.");
                }
            } catch (Exception ignored) {}
        }

        private static boolean configured() {
            return !clientId.isEmpty() && !clientId.startsWith("WKLEJ")
                    && !clientSecret.isEmpty() && !clientSecret.startsWith("WKLEJ");
        }

        public static void tick(MinecraftClient mc) {
            if (!Cfg.spotifyEnabled) return;
            loadConfig();
            if (!configured()) { status = "Uzupełnij config/globalclient/spotify.properties"; return; }

            long now = System.currentTimeMillis();
            if (refreshToken == null && !authInProgress) {
                authInProgress = true;
                status = "Logowanie w przeglądarce...";
                EXEC.submit(Spotify::runAuthFlow);
            }
            if (refreshToken != null && (accessToken == null || now >= tokenExpiresAt)) {
                EXEC.submit(Spotify::refreshAccessToken);
            }
            if (accessToken != null && now - lastPoll > 4000) {
                lastPoll = now;
                EXEC.submit(Spotify::pollNowPlaying);
            }
        }

        private static void runAuthFlow() {
            try {
                String redirectUri = "http://127.0.0.1:" + redirectPort + "/callback";
                String authUrl = "https://accounts.spotify.com/authorize?response_type=code"
                        + "&client_id=" + clientId
                        + "&scope=user-read-currently-playing"
                        + "&redirect_uri=" + java.net.URLEncoder.encode(redirectUri, "UTF-8");
                try { java.awt.Desktop.getDesktop().browse(new URI(authUrl)); } catch (Exception ignored) {}

                try (ServerSocket server = new ServerSocket(redirectPort)) {
                    server.setSoTimeout(120000);
                    try (Socket client = server.accept()) {
                        var in = new java.io.BufferedReader(new java.io.InputStreamReader(client.getInputStream()));
                        String line = in.readLine();
                        var out = client.getOutputStream();
                        out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\n\r\n"
                                + "<html><body>Zalogowano, mozesz zamknac te karte.</body></html>").getBytes());
                        out.flush();
                        String code = null;
                        if (line != null) {
                            int qi = line.indexOf("code=");
                            if (qi >= 0) {
                                int amp = line.indexOf('&', qi);
                                int spc = line.indexOf(' ', qi);
                                int stop = (amp >= 0 && amp < spc) ? amp : spc;
                                code = line.substring(qi + 5, stop);
                            }
                        }
                        if (code != null) exchangeCode(code, redirectUri);
                    }
                }
            } catch (Exception e) {
                status = "Logowanie nie powiodło się";
            } finally {
                authInProgress = false;
            }
        }

        private static void exchangeCode(String code, String redirectUri) {
            try {
                String body = "grant_type=authorization_code&code=" + java.net.URLEncoder.encode(code, "UTF-8")
                        + "&redirect_uri=" + java.net.URLEncoder.encode(redirectUri, "UTF-8");
                String basic = Base64.getEncoder().encodeToString((clientId + ":" + clientSecret).getBytes());
                HttpRequest req = HttpRequest.newBuilder(URI.create("https://accounts.spotify.com/api/token"))
                        .header("Authorization", "Basic " + basic)
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build();
                HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
                JsonObject json = JsonParser.parseString(resp.body()).getAsJsonObject();
                accessToken = json.get("access_token").getAsString();
                tokenExpiresAt = System.currentTimeMillis() + json.get("expires_in").getAsLong() * 1000 - 5000;
                if (json.has("refresh_token")) refreshToken = json.get("refresh_token").getAsString();
                saveTokens();
                status = "Połączono";
            } catch (Exception e) { status = "Błąd wymiany kodu"; }
        }

        private static void refreshAccessToken() {
            try {
                String body = "grant_type=refresh_token&refresh_token="
                        + java.net.URLEncoder.encode(refreshToken, "UTF-8");
                String basic = Base64.getEncoder().encodeToString((clientId + ":" + clientSecret).getBytes());
                HttpRequest req = HttpRequest.newBuilder(URI.create("https://accounts.spotify.com/api/token"))
                        .header("Authorization", "Basic " + basic)
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build();
                HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
                JsonObject json = JsonParser.parseString(resp.body()).getAsJsonObject();
                if (json.has("access_token")) {
                    accessToken = json.get("access_token").getAsString();
                    tokenExpiresAt = System.currentTimeMillis() + json.get("expires_in").getAsLong() * 1000 - 5000;
                }
                if (json.has("refresh_token")) { refreshToken = json.get("refresh_token").getAsString(); saveTokens(); }
            } catch (Exception e) { refreshToken = null; status = "Sesja wygasła, zaloguj ponownie"; }
        }

        private static void pollNowPlaying() {
            try {
                HttpRequest req = HttpRequest.newBuilder(
                                URI.create("https://api.spotify.com/v1/me/player/currently-playing"))
                        .header("Authorization", "Bearer " + accessToken)
                        .GET().build();
                HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() == 204 || resp.body() == null || resp.body().isBlank()) {
                    trackLine = ""; status = "Nic nie gra";
                    return;
                }
                JsonObject json = JsonParser.parseString(resp.body()).getAsJsonObject();
                if (!json.has("item") || json.get("item").isJsonNull()) { trackLine = ""; return; }
                JsonObject item = json.getAsJsonObject("item");
                String title = item.get("name").getAsString();
                JsonArray artists = item.getAsJsonArray("artists");
                String artist = artists.size() > 0
                        ? artists.get(0).getAsJsonObject().get("name").getAsString() : "";
                trackLine = artist.isEmpty() ? title : (artist + " - " + title);
                status = "Gra";
            } catch (Exception e) { status = "Błąd pobierania"; }
        }
    }

    // =====================================================================
    //  LOGIKA: KILLAURA, HOTKEYS, AUTO TAP
    // =====================================================================
    private static KeyBinding menuKey;
    private static LivingEntity target = null;
    private static boolean restoreSprint = false, glowSet = false;
    private static Vec3d lastPos = Vec3d.ZERO;

    private static double bps = 0;

    public static LivingEntity getTarget() { return target; }

    @Override
    public void onInitializeClient() {
        ALL.get(0).key = GLFW.GLFW_KEY_R; // domyślny bind KillAury, zmienisz go w menu
        menuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.globalclient.menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_P, "category.globalclient"));

        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        HudRenderCallback.EVENT.register(Hud::render);
        initWorldRender();
        Spotify.loadConfig();
    }

    private static boolean isEspTarget(LivingEntity e) {
        return e.isAlive() && !e.isSpectator()
                && !(e instanceof PlayerEntity) && !(e instanceof ArmorStandEntity);
    }

    private static boolean validTarget(LivingEntity e, PlayerEntity p) {
        if (e == p || !e.isAlive() || e.isSpectator() || e instanceof PlayerEntity || e.isInvulnerable()) return false;
        if (e instanceof ArmorStandEntity) return Cfg.armorStands;
        if (e instanceof MerchantEntity) return false;                          // wieśniacy, wędrowny handlarz
        if (e instanceof TameableEntity t && t.isTamed()) return false;         // oswojone zwierzaki
        return (e instanceof Monster) ? Cfg.hostile : Cfg.passive;
    }

    private void onTick(MinecraftClient mc) {
        if (mc.getNetworkHandler() != null) FakeLag.tick(mc.getNetworkHandler().getConnection());
        else FakeLag.clear(); // po rozłączeniu nie wysyłaj starych pakietów na nowe połączenie
        BaseFinder.tick(mc);
        Spotify.tick(mc);

        if (mc.getWindow() != null) {
            long w = mc.getWindow().getHandle();
            for (Mod m : ALL) {
                if (m.key < 0) { m.keyDown = false; continue; }
                boolean down = GLFW.glfwGetKey(w, m.key) == GLFW.GLFW_PRESS;
                if (mc.currentScreen == null && down && !m.keyDown) m.setEnabled.accept(!m.enabled.getAsBoolean());
                m.keyDown = down;
            }
        }
        while (menuKey.wasPressed()) mc.setScreen(new Gui());

        if (mc.player != null) {
            Vec3d pos = mc.player.getPos();
            double dx = pos.x - lastPos.x, dz = pos.z - lastPos.z;
            bps += (Math.sqrt(dx * dx + dz * dz) * 20 - bps) * 0.3;
            lastPos = pos;
        }

        if (!Cfg.enabled || mc.player == null || mc.world == null || mc.interactionManager == null) {
            clearTarget();
            return;
        }

        PlayerEntity player = mc.player;
        if (restoreSprint) {
            if (mc.options.forwardKey.isPressed()) player.setSprinting(true);
            restoreSprint = false;
        }

        double range = Cfg.range;
        LivingEntity nt = mc.world.getEntitiesByClass(LivingEntity.class,
                        player.getBoundingBox().expand(range),
                        e -> validTarget(e, player) && player.squaredDistanceTo(e) <= range * range)
                .stream().min(Comparator.comparingDouble(player::squaredDistanceTo)).orElse(null);

        if (nt != target) { clearTarget(); target = nt; }
        if (target != null && Cfg.glow != glowSet) { target.setGlowing(Cfg.glow); glowSet = Cfg.glow; }

        if (target != null && mc.currentScreen == null && player.getAttackCooldownProgress(0.5f) >= 1.0f) {
            mc.interactionManager.attackEntity(player, target);
            player.swingHand(Hand.MAIN_HAND);
            if (Cfg.autoTap && player.isSprinting()) {
                player.setSprinting(false);
                restoreSprint = true;
            }
        }
    }

    private static void clearTarget() {
        if (target != null) {
            if (glowSet) target.setGlowing(false);
            glowSet = false;
            target = null;
        }
    }

    // =====================================================================
    //  HUD
    // =====================================================================
    public static class Hud {
        static final int PINK = 0xFFFF7EB6, PINK_DARK = 0xFFC2457F, PURPLE = 0xFF9C6BFF;
        static float targetAnim = 0f, shownHp = 0f;

        static class SpotifyToken { String text; long spawn; float xJitter; int seed; }
        static final List<SpotifyToken> spotifyTokens = new ArrayList<>();
        static int spotifySeed = 0;
        static String[] spotifyWords = new String[0];
        static int spotifyWordIndex = 0;
        static long spotifyLastSpawn = 0;
        static String spotifyLastLine = "";

        static void spawnSpotifyWord(String text) {
            if (spotifyTokens.size() > 8) spotifyTokens.remove(0);
            SpotifyToken tkn = new SpotifyToken();
            tkn.text = text; tkn.spawn = System.currentTimeMillis();
            tkn.xJitter = (float) ((Math.random() - 0.5) * 90);
            tkn.seed = spotifySeed++;
            spotifyTokens.add(tkn);
        }

        static void rect(DrawContext c, int x1, int y1, int x2, int y2, int col) {
            c.fill(x1 + 1, y1, x2 - 1, y2, col);
            c.fill(x1, y1 + 1, x2, y2 - 1, col);
        }

        static int mix(int a, int b, float t) {
            int r = (int) MathHelper.lerp(t, (a >> 16) & 255, (b >> 16) & 255);
            int g = (int) MathHelper.lerp(t, (a >> 8) & 255, (b >> 8) & 255);
            int bl = (int) MathHelper.lerp(t, a & 255, b & 255);
            return 0xFF000000 | (r << 16) | (g << 8) | bl;
        }

        static int wave(float offset) {
            float t = (float) ((Math.sin(System.currentTimeMillis() / 600.0 + offset) + 1) / 2);
            return mix(PINK, PURPLE, t);
        }

        static float tiltX = 0f, tiltY = 0f, lastYaw = 0f, lastPitch = 0f;

        static void render(DrawContext c, RenderTickCounter tc) {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (Cfg.hudMode == 0 || mc.player == null) { renderInner(c); return; }

            // 3D: HUD przechyla się w stronę ruchu kamery (z bezwładnością)
            float yaw = mc.player.getYaw(), pitch = mc.player.getPitch();
            float dYaw = MathHelper.wrapDegrees(yaw - lastYaw), dPitch = pitch - lastPitch;
            lastYaw = yaw; lastPitch = pitch;
            tiltY += (MathHelper.clamp(dYaw * 0.03f, -0.25f, 0.25f) - tiltY) * 0.12f;
            tiltX += (MathHelper.clamp(-dPitch * 0.03f, -0.25f, 0.25f) - tiltX) * 0.12f;

            int sw = c.getScaledWindowWidth(), sh = c.getScaledWindowHeight();
            MatrixStack ms = c.getMatrices();
            ms.push();
            ms.translate(sw / 2f, sh / 2f, 0);
            ms.multiply(new Quaternionf().rotationXYZ(tiltX, tiltY, 0f));
            ms.translate(-sw / 2f, -sh / 2f, 0);
            renderInner(c);
            ms.pop();
        }

        static void renderInner(DrawContext c) {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (!Cfg.hud || mc.player == null || mc.options.hudHidden || mc.currentScreen instanceof Gui) return;
            var tr = mc.textRenderer;
            int sw = c.getScaledWindowWidth(), sh = c.getScaledWindowHeight();

            // ---- WATERMARK ----
            if (Cfg.hudWatermark) {
                int ping = 0;
                if (mc.getNetworkHandler() != null) {
                    var e = mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
                    if (e != null) ping = e.getLatency();
                }
                String a = "Global", b = " | " + mc.getCurrentFps() + " fps | " + ping + " ms";
                int w = tr.getWidth(a) + tr.getWidth(b) + 14;
                rect(c, 5, 5, 5 + w, 20, 0xB0120E16);
                c.fill(6, 5, 5 + w - 1, 6, PINK);
                c.drawTextWithShadow(tr, a, 10, 9, PINK);
                c.drawTextWithShadow(tr, b, 10 + tr.getWidth(a), 9, 0xFFBBB4C6);
            }

            // ---- LISTA MODUŁÓW ----
            if (Cfg.hudArray) {
                List<Mod> on = new ArrayList<>();
                for (Mod m : ALL) {
                    m.hudAnim += ((m.enabled.getAsBoolean() ? 1f : 0f) - m.hudAnim) * 0.18f;
                    if (m.hudAnim > 0.02f && !m.name.equals("HUD")) on.add(m);
                }
                on.sort((x, y) -> tr.getWidth(y.name) - tr.getWidth(x.name));
                int y = 5, i = 0;
                for (Mod m : on) {
                    int w = tr.getWidth(m.name) + 10;
                    int slide = (int) ((1f - m.hudAnim) * (w + 8));
                    int x2 = sw - 4 + slide;
                    int col = wave(i * 0.5f);
                    rect(c, x2 - w, y, x2, y + 12, 0xB0120E16);
                    c.fill(x2 - 2, y, x2, y + 12, col);
                    c.drawTextWithShadow(tr, m.name, x2 - w + 4, y + 2, col);
                    y += 13; i++;
                }
            }

            // ---- TARGET HUD ----
            LivingEntity t = getTarget();
            targetAnim += ((t != null && Cfg.hudTarget ? 1f : 0f) - targetAnim) * 0.2f;
            if (targetAnim > 0.02f && t != null) {
                float hp = Math.max(0, t.getHealth()), max = Math.max(1, t.getMaxHealth());
                shownHp += (hp - shownHp) * 0.15f;
                int w = 140, h = 42;
                int x = sw / 2 + 24, y = sh / 2 + 10 + (int) ((1f - targetAnim) * 12);
                int al = (int) (targetAnim * 255);
                int a = al << 24;

                rect(c, x, y, x + w, y + h, ((int) (targetAnim * 0xB0) << 24) | 0x120E16);
                c.fill(x + 1, y, x + w - 1, y + 1, a | 0xFF7EB6);

                String name = t.getName().getString();
                c.fill(x + 6, y + 7, x + 34, y + 35, a | 0x2A2234);
                c.drawCenteredTextWithShadow(tr, (name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase()), x + 20, y + 17,
                        a | 0xFF7EB6);

                if (al > 40) {
                    c.drawTextWithShadow(tr, name, x + 40, y + 8, 0xFFFFFFFF);
                    c.drawTextWithShadow(tr, String.format("%.1f HP", hp), x + 40, y + 19, 0xFFBBB4C6);
                }

                int bx1 = x + 40, bx2 = x + w - 8, by = y + 31;
                c.fill(bx1, by, bx2, by + 5, ((int) (targetAnim * 255) << 24) | 0x2A2234);
                int fx = bx1 + (int) ((bx2 - bx1) * Math.min(1f, shownHp / max));
                int hx = bx1 + (int) ((bx2 - bx1) * Math.min(1f, hp / max));
                c.fill(bx1, by, Math.max(fx, hx), by + 5, ((int) (targetAnim * 120) << 24) | 0xFFFFFF);
                c.fillGradient(bx1, by, hx, by + 5, PINK, PURPLE);
            }
            if (t == null && targetAnim < 0.02f) shownHp = 0;

            // ---- BASE FINDER ----
            if (Cfg.baseFinder) {
                String[] labels = {"Baza", "Dom", "Skarbiec", "Sus Arena"};
                String label = labels[Cfg.baseFinderLabel];
                int y = sh / 2 - 60;
                if (BaseFinder.isScanning()) {
                    String s1 = "Base Finder: skanowanie...";
                    int w = tr.getWidth(s1) + 10;
                    rect(c, sw / 2 - w / 2, y, sw / 2 + w / 2, y + 14, 0xB0120E16);
                    c.drawCenteredTextWithShadow(tr, s1, sw / 2, y + 3, 0xFFFFD24A);
                } else if (BaseFinder.results.isEmpty()) {
                    String s1 = "Base Finder: nic nie znaleziono w zasięgu";
                    int w = tr.getWidth(s1) + 10;
                    rect(c, sw / 2 - w / 2, y, sw / 2 + w / 2, y + 14, 0xB0120E16);
                    c.drawCenteredTextWithShadow(tr, s1, sw / 2, y + 3, 0xFFBBB4C6);
                } else if (mc.player != null) {
                    Vec3d pp = mc.player.getPos();
                    int shown = Math.min(5, BaseFinder.results.size());
                    int w = 170;
                    rect(c, sw / 2 - w / 2, y, sw / 2 + w / 2, y + 4 + shown * 11, 0xB0120E16);
                    for (int i = 0; i < shown; i++) {
                        BaseFinder.Found f = BaseFinder.results.get(i);
                        double dist = f.pos.distanceTo(pp);
                        String line = String.format("%s #%d  %.0fm", label, i + 1, dist);
                        c.drawCenteredTextWithShadow(tr, line, sw / 2, y + 3 + i * 11, 0xFFFFD24A);
                    }
                }
            }

            // ---- SPOTIFY NOW PLAYING ----
            if (Cfg.spotifyEnabled) {
                String line = Spotify.trackLine;
                long now = System.currentTimeMillis();
                if (!line.isEmpty() && now - spotifyLastSpawn > 450) {
                    spotifyLastSpawn = now;
                    if (spotifyWords.length == 0 || !line.equals(spotifyLastLine)) {
                        spotifyWords = line.split(" ");
                        spotifyLastLine = line;
                        spotifyWordIndex = 0;
                    }
                    if (spotifyWords.length > 0) {
                        spawnSpotifyWord(spotifyWords[spotifyWordIndex % spotifyWords.length]);
                        spotifyWordIndex++;
                    }
                }
                Iterator<SpotifyToken> it = spotifyTokens.iterator();
                while (it.hasNext()) {
                    SpotifyToken tkn = it.next();
                    float prog = (now - tkn.spawn) / 2600f;
                    if (prog >= 1f) { it.remove(); continue; }
                    int alpha = (int) (255 * (1f - prog));
                    int yPos = (int) (sh * 0.62 - prog * 90);
                    int xPos = (int) (sw / 2 + tkn.xJitter);
                    int col = Cfg.spotifyRainbow
                            ? rainbow(tkn.seed * 0.17f, alpha)
                            : ((alpha << 24) | ((int) Cfg.spotifyR << 16) | ((int) Cfg.spotifyG << 8) | (int) Cfg.spotifyB);
                    c.drawCenteredTextWithShadow(tr, tkn.text, xPos, yPos, col);
                }
                if (spotifyTokens.isEmpty()) {
                    String st = "Spotify: " + Spotify.status;
                    c.drawCenteredTextWithShadow(tr, st, sw / 2, (int) (sh * 0.62), 0xFF8FA6A3);
                }
            }

            // ---- INFO PILLS ----
            if (Cfg.hudPills) {
                int green = 0xD02ECC71;
                int ph = 16, gap = 4;

                String s1 = String.format("x %.0f   y %.0f   z %.0f",
                        mc.player.getX(), mc.player.getY(), mc.player.getZ());
                int w1 = tr.getWidth(s1) + 20;
                int x1 = sw / 2 - w1 / 2, y1 = 6;
                rect(c, x1, y1, x1 + w1, y1 + ph, green);
                c.drawCenteredTextWithShadow(tr, s1, sw / 2, y1 + 4, 0xFFFFFFFF);

                String serverName;
                if (mc.isInSingleplayer()) serverName = "Singleplayer";
                else if (mc.getCurrentServerEntry() != null) serverName = mc.getCurrentServerEntry().address;
                else serverName = "Server";
                String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
                String name = mc.player.getGameProfile().getName();
                String s2 = name + "   " + mc.getCurrentFps() + " FPS   " + serverName + "   " + time;
                int w2 = tr.getWidth(s2) + 20;
                int x2 = sw / 2 - w2 / 2, y2 = y1 + ph + gap;
                rect(c, x2, y2, x2 + w2, y2 + ph, green);
                c.drawCenteredTextWithShadow(tr, s2, sw / 2, y2 + 4, 0xFFFFFFFF);
            }

            // ---- INFO ----
            if (Cfg.hudInfo) {
                String s1 = String.format("XYZ: %.0f / %.0f / %.0f", mc.player.getX(), mc.player.getY(), mc.player.getZ());
                String s2 = String.format("BPS: %.1f", bps);
                int w = Math.max(tr.getWidth(s1), tr.getWidth(s2)) + 10;
                int y = sh - 30;
                rect(c, 5, y, 5 + w, y + 25, 0xB0120E16);
                c.fill(5, y + 1, 6, y + 24, PINK);
                c.drawTextWithShadow(tr, s1, 10, y + 3, 0xFFFFFFFF);
                c.drawTextWithShadow(tr, s2, 10, y + 14, PINK);
            }
        }
    }

    // =====================================================================
    //  MENU (zakładki Combat / Visuals)
    // =====================================================================
    public static class Gui extends Screen {
        // Panel boczny + siatka kart (styl "Yart"): ciemne szkło, turkusowy akcent.
        static final int SIDE_W = 150;
        static final int CARD_W = 210, CARD_H = 56, CARD_GAP = 10;
        static final int COLS = 2;
        static final int PAD = 16;

        static final int ACCENT = 0xFF3FD9C7;
        static final int ACCENT_DIM = 0xFF1F7A70;
        static final int BG_PANEL = 0xD0141A1C;
        static final int BG_SIDE = 0xD80E1517;
        static final int BG_CARD = 0xB01E2A2C;
        static final int BG_CARD_ON = 0xC01F3A38;
        static final int BG_SETTING = 0xF0101718;
        static final int PINK_LIGHT = 0xFFBDEDE6;

        static class Hit {
            int x, y, w, h;
            Category tab; Runnable left, right;
            NumSetting slider;
        }

        static int wx = -1, wy = -1, winW = 560, winH = 400;
        static Category current = Category.COMBAT;
        static float scroll = 0;
        static Mod settingsOpen = null;

        final List<Hit> hits = new ArrayList<>();
        boolean draggingWindow; int dragOffX, dragOffY;
        NumSetting activeSlider; int sliderX, sliderW;
        Mod binding = null;
        int gridTop, gridBottom, maxScroll;

        public Gui() { super(Text.literal("Global Client")); }

        Hit addHit(int x, int y, int w, int h) {
            Hit hit = new Hit(); hit.x = x; hit.y = y; hit.w = w; hit.h = h;
            hits.add(hit); return hit;
        }

        static int lerpColor(int a, int b, float t) { return Hud.mix(a, b, t); }

        static String keyName(int key) {
            String n = GLFW.glfwGetKeyName(key, 0);
            if (n != null) return n.toUpperCase();
            return switch (key) {
                case GLFW.GLFW_KEY_RIGHT_SHIFT -> "RSHIFT";
                case GLFW.GLFW_KEY_LEFT_SHIFT -> "LSHIFT";
                case GLFW.GLFW_KEY_LEFT_CONTROL -> "LCTRL";
                case GLFW.GLFW_KEY_LEFT_ALT -> "LALT";
                case GLFW.GLFW_KEY_SPACE -> "SPACE";
                default -> "K" + key;
            };
        }

        @Override
        public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
            hits.clear();
            if (wx < 0) { wx = (width - winW) / 2; wy = (height - winH) / 2; }

            ctx.fillGradient(0, 0, width, height, 0x77000000, 0x99000000);

            // panel głowny
            ctx.fill(wx - 1, wy - 1, wx + winW + 1, wy + winH + 1, ACCENT_DIM);
            ctx.fill(wx, wy, wx + winW, wy + winH, BG_PANEL);
            addHit(wx, wy, winW, 24).left = () -> {}; // pasek do przeciągania (patrz niżej)

            // pasek tytułowy (przeciąganie)
            ctx.fillGradient(wx, wy, wx + winW, wy + 24, 0xFF14201F, BG_PANEL);
            ctx.drawTextWithShadow(textRenderer, "§lGLOBAL CLIENT", wx + 10, wy + 8, 0xFFFFFFFF);
            hits.get(hits.size() - 1).left = null; // drag obsłużony osobno w mouseClicked przez flagę obszaru

            // panel boczny
            int sx = wx, sy = wy + 24, sh = winH - 24;
            ctx.fill(sx, sy, sx + SIDE_W, sy + sh, BG_SIDE);

            Category[] cats = Category.values();
            int cy = sy + 10;
            for (Category c : cats) {
                boolean sel = c == current;
                boolean hover = mouseX >= sx && mouseX < sx + SIDE_W && mouseY >= cy && mouseY < cy + 22;
                if (sel) {
                    ctx.fill(sx, cy, sx + 3, cy + 22, ACCENT);
                    ctx.fill(sx + 3, cy, sx + SIDE_W, cy + 22, 0x33116F66);
                } else if (hover) {
                    ctx.fill(sx, cy, sx + SIDE_W, cy + 22, 0x18FFFFFF);
                }
                long count = ALL.stream().filter(m -> m.category == c).count();
                ctx.drawTextWithShadow(textRenderer, c.label, sx + 14, cy + 7, sel ? 0xFFFFFFFF : 0xFFA9BDBB);
                String cnt = String.valueOf(count);
                ctx.drawTextWithShadow(textRenderer, cnt, sx + SIDE_W - 10 - textRenderer.getWidth(cnt), cy + 7, 0xFF6FA39A);
                Hit th = addHit(sx, cy, SIDE_W, 22);
                th.tab = c;
                cy += 24;
            }
            long onCount = ALL.stream().filter(m -> m.enabled.getAsBoolean()).count();
            String onTxt = onCount + " modułów wł.";
            ctx.drawTextWithShadow(textRenderer, onTxt, sx + 14, sy + sh - 16, 0xFF6FA39A);

            // obszar siatki kart
            gridTop = sy + 10;
            gridBottom = wy + winH - 10;
            int gx = wx + SIDE_W + PAD;
            int viewH = gridBottom - gridTop;
            int y0 = gridTop - (int) scroll;
            ctx.enableScissor(wx + SIDE_W, sy, wx + winW, wy + winH);

            List<Mod> mods = new ArrayList<>();
            for (Mod m : ALL) if (m.category == current) mods.add(m);

            int col = 0;
            int y = y0;
            for (Mod m : mods) {
                int cx = gx + col * (CARD_W + CARD_GAP);
                boolean on = m.enabled.getAsBoolean();
                m.anim += ((on ? 1f : 0f) - m.anim) * 0.2f;

                boolean hoverCard = mouseX >= cx && mouseX < cx + CARD_W && mouseY >= y && mouseY < y + CARD_H
                        && mouseY >= sy && mouseY < wy + winH;
                int base = lerpColor(hoverCard ? 0xB0243234 : BG_CARD, BG_CARD_ON, m.anim);
                ctx.fill(cx, y, cx + CARD_W, y + CARD_H, base);
                ctx.fill(cx, y, cx + 3, y + CARD_H, lerpColor(0x00000000, ACCENT, m.anim) | 0xFF000000);

                ctx.drawTextWithShadow(textRenderer, m.name, cx + 12, y + 8, 0xFFEFFFFD);
                String desc = m.desc == null ? "" : m.desc;
                if (!desc.isEmpty()) {
                    String trimmed = textRenderer.getWidth(desc) > CARD_W - 50
                            ? textRenderer.trimToWidth(desc, CARD_W - 50) + "…" : desc;
                    ctx.drawTextWithShadow(textRenderer, trimmed, cx + 12, y + 20, 0xFF8FA6A3);
                }
                if (binding == m) {
                    ctx.drawTextWithShadow(textRenderer, "§e[naciśnij klawisz]", cx + 12, y + 32, 0xFFFFE066);
                } else if (m.key >= 0) {
                    ctx.drawTextWithShadow(textRenderer, "§7bind: " + keyName(m.key), cx + 12, y + 32, 0xFF6FA39A);
                }

                // toggle (prawy górny róg karty)
                int tgx = cx + CARD_W - 34, tgy = y + 8;
                int track = lerpColor(0xFF32403F, ACCENT, m.anim);
                ctx.fill(tgx, tgy, tgx + 26, tgy + 12, track);
                int kx = tgx + 2 + Math.round(m.anim * 12);
                ctx.fill(kx, tgy + 2, kx + 8, tgy + 10, 0xFFFFFFFF);
                Hit toggleHit = addHit(tgx - 4, tgy - 4, 34, 20);
                toggleHit.left = () -> m.setEnabled.accept(!m.enabled.getAsBoolean());

                // zębatka ustawień (prawy dolny róg karty)
                int gxp = cx + CARD_W - 20, gyp = y + CARD_H - 18;
                boolean hasSettings = !m.settings.isEmpty();
                int gearCol = hasSettings ? (hoverCard ? 0xFFEFFFFD : 0xFF8FA6A3) : 0xFF3A4848;
                ctx.drawTextWithShadow(textRenderer, "\u2699", gxp, gyp, gearCol);
                if (hasSettings) {
                    Hit gearHit = addHit(gxp - 6, gyp - 4, 20, 16);
                    gearHit.left = () -> settingsOpen = m;
                }
                // kółko myszy = bind (obsłużone w całej karcie)
                Hit cardHit = addHit(cx, y, CARD_W, CARD_H);
                cardHit.right = () -> binding = m;

                col++;
                if (col >= COLS) { col = 0; y += CARD_H + CARD_GAP; }
            }
            if (col != 0) y += CARD_H + CARD_GAP;
            ctx.disableScissor();

            int contentH = y + (int) scroll - gridTop;
            maxScroll = Math.max(0, contentH - viewH);
            scroll = MathHelper.clamp(scroll, 0, maxScroll);
            if (maxScroll > 0) {
                int barH = Math.max(14, viewH * viewH / Math.max(contentH, 1));
                int barY = gridTop + (int) ((viewH - barH) * (scroll / maxScroll));
                ctx.fill(wx + winW - 4, barY, wx + winW - 2, barY + barH, ACCENT_DIM);
            }

            // stopka
            ctx.drawTextWithShadow(textRenderer,
                    "§7LPM wł./wył. §8|§7 zębatka: ustawienia §8|§7 PPM: bind §8|§7 P: zamknij",
                    wx + SIDE_W + PAD, wy + winH - 12, 0xFF6FA39A);

            // okienko ustawień (overlay na środku)
            if (settingsOpen != null) renderSettingsPopup(ctx, mouseX, mouseY, settingsOpen);
        }

        void renderSettingsPopup(DrawContext ctx, int mouseX, int mouseY, Mod m) {
            int pw = 240;
            int ph = 36 + m.settings.size() * 26 + 36;
            int px = wx + (winW - pw) / 2, py = wy + (winH - ph) / 2;

            ctx.fill(0, 0, width, height, 0x90000000);
            ctx.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, ACCENT);
            ctx.fill(px, py, px + pw, py + ph, BG_PANEL);
            ctx.drawTextWithShadow(textRenderer, m.name, px + 10, py + 10, 0xFFEFFFFD);

            int closeX = px + pw - 18, closeY = py + 8;
            ctx.drawTextWithShadow(textRenderer, "X", closeX, closeY, 0xFFFF8080);
            addHit(closeX - 4, closeY - 4, 18, 16).left = () -> settingsOpen = null;

            int y = py + 30;
            for (Setting s : m.settings) {
                if (s instanceof BoolSetting b) {
                    boolean v = b.get.getAsBoolean();
                    ctx.fill(px + 8, y, px + pw - 8, y + 20, BG_SETTING);
                    ctx.drawTextWithShadow(textRenderer, b.name, px + 14, y + 6, v ? 0xFFFFFFFF : 0xFF8FA6A3);
                    int cx = px + pw - 24, ccy = y + 5;
                    ctx.fill(cx, ccy, cx + 10, ccy + 10, 0xFF32403F);
                    if (v) ctx.fill(cx + 1, ccy + 1, cx + 9, ccy + 9, ACCENT);
                    addHit(px + 8, y, pw - 16, 20).left = () -> b.set.accept(!b.get.getAsBoolean());
                    y += 26;
                } else if (s instanceof ModeSetting ms) {
                    ctx.fill(px + 8, y, px + pw - 8, y + 20, BG_SETTING);
                    ctx.drawTextWithShadow(textRenderer, ms.name, px + 14, y + 6, 0xFFFFFFFF);
                    String cur = "< " + ms.modes[ms.get.getAsInt()] + " >";
                    ctx.drawTextWithShadow(textRenderer, cur, px + pw - 14 - textRenderer.getWidth(cur), y + 6, PINK_LIGHT);
                    addHit(px + 8, y, pw - 16, 20).left = () -> ms.set.accept((ms.get.getAsInt() + 1) % ms.modes.length);
                    y += 26;
                } else if (s instanceof NumSetting n) {
                    ctx.fill(px + 8, y, px + pw - 8, y + 20, BG_SETTING);
                    ctx.drawTextWithShadow(textRenderer, n.name, px + 14, y + 4, 0xFFFFFFFF);
                    String val = String.format("%.1f", n.get.getAsDouble());
                    ctx.drawTextWithShadow(textRenderer, val, px + pw - 14 - textRenderer.getWidth(val), y + 4, PINK_LIGHT);
                    int tx1 = px + 14, tx2 = px + pw - 14, ty = y + 15;
                    double t = (n.get.getAsDouble() - n.min) / (n.max - n.min);
                    int fx = tx1 + (int) (t * (tx2 - tx1));
                    ctx.fill(tx1, ty, tx2, ty + 3, 0xFF32403F);
                    ctx.fillGradient(tx1, ty, fx, ty + 3, ACCENT_DIM, ACCENT);
                    ctx.fill(fx - 2, ty - 2, fx + 2, ty + 5, 0xFFFFFFFF);
                    Hit sh = addHit(px + 8, y, pw - 16, 20);
                    sh.slider = n;
                    y += 26;
                }
            }
        }

        void applySlider(double mouseX) {
            if (activeSlider == null) return;
            double t = MathHelper.clamp((mouseX - sliderX) / sliderW, 0, 1);
            double v = activeSlider.min + t * (activeSlider.max - activeSlider.min);
            v = Math.round(v / activeSlider.step) * activeSlider.step;
            activeSlider.set.accept(MathHelper.clamp(v, activeSlider.min, activeSlider.max));
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            // okienko ustawień ma pierwszeństwo: klik poza nim je zamyka
            if (settingsOpen != null) {
                for (int i = hits.size() - 1; i >= 0; i--) {
                    Hit h = hits.get(i);
                    if (mx >= h.x && mx < h.x + h.w && my >= h.y && my < h.y + h.h) {
                        if (button == 0) {
                            if (h.slider != null) {
                                activeSlider = h.slider; sliderX = h.x + 6; sliderW = h.w - 12; applySlider(mx);
                            } else if (h.left != null) h.left.run();
                            return true;
                        }
                    }
                }
                settingsOpen = null;
                return true;
            }

            // pasek tytułowy: przeciąganie okna
            if (my >= wy && my < wy + 24 && mx >= wx && mx < wx + winW) {
                draggingWindow = true; dragOffX = (int) mx - wx; dragOffY = (int) my - wy;
                return true;
            }

            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit h = hits.get(i);
                if (mx < h.x || mx >= h.x + h.w || my < h.y || my >= h.y + h.h) continue;

                if (button == 0) {
                    if (h.tab != null) { if (current != h.tab) { current = h.tab; scroll = 0; } return true; }
                    if (h.slider != null) {
                        activeSlider = h.slider; sliderX = h.x + 6; sliderW = h.w - 12; applySlider(mx);
                        return true;
                    }
                    if (h.left != null) { h.left.run(); return true; }
                } else if (button == 1 && h.right != null) { h.right.run(); return true; }
            }
            return super.mouseClicked(mx, my, button);
        }

        @Override
        public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
            if (draggingWindow) { wx = (int) mx - dragOffX; wy = (int) my - dragOffY; return true; }
            if (activeSlider != null) { applySlider(mx); return true; }
            return super.mouseDragged(mx, my, button, dx, dy);
        }

        @Override
        public boolean mouseReleased(double mx, double my, int button) {
            draggingWindow = false; activeSlider = null;
            return super.mouseReleased(mx, my, button);
        }

        @Override
        public boolean mouseScrolled(double mx, double my, double hor, double ver) {
            if (settingsOpen == null && mx >= wx + SIDE_W && mx < wx + winW && my >= gridTop && my < gridBottom) {
                scroll = MathHelper.clamp(scroll - (float) ver * 20f, 0, maxScroll);
                return true;
            }
            return super.mouseScrolled(mx, my, hor, ver);
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (binding != null) {
                binding.key = (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_BACKSPACE) ? -1 : keyCode;
                binding = null;
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_P) { close(); return true; }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE && settingsOpen != null) { settingsOpen = null; return true; }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }

        @Override
        public boolean shouldPause() { return false; }
    }

    // =====================================================================
    //  VISUALSY (rendering w świecie)
    // =====================================================================
    private static final int SEG = 48;
    private static final List<Vec3d> trail = new ArrayList<>();

    private static class JumpCircle { double x, y, z; long spawn; }
    private static final List<JumpCircle> jumpCircles = new ArrayList<>();
    private static boolean wasOnGround = true;
    private static final long JUMP_CIRCLE_DURATION = 900;

    private static void updateJumpCircles(PlayerEntity player, Vec3d pos) {
        boolean onGround = player.isOnGround();
        if (wasOnGround && !onGround && player.getVelocity().y > 0.05) {
            JumpCircle jc = new JumpCircle();
            jc.x = pos.x; jc.y = pos.y; jc.z = pos.z;
            jc.spawn = System.currentTimeMillis();
            jumpCircles.add(jc);
            if (jumpCircles.size() > 20) jumpCircles.remove(0);
        }
        wasOnGround = onGround;
        long now = System.currentTimeMillis();
        jumpCircles.removeIf(c -> now - c.spawn > JUMP_CIRCLE_DURATION);
    }

    private static void initWorldRender() {
        WorldRenderEvents.LAST.register(ctx -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.player == null || mc.world == null) return;
            MatrixStack ms = ctx.matrixStack();
            if (ms == null) return;

            float td = ctx.tickCounter().getTickDelta(true);
            Vec3d cam = ctx.camera().getPos();
            PlayerEntity player = mc.player;
            Vec3d pos = player.getLerpedPos(td);

            ms.push();
            ms.translate(-cam.x, -cam.y, -cam.z);
            Matrix4f mat = ms.peek().getPositionMatrix();

            RenderSystem.setShader(GameRenderer::getPositionColorProgram);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();

            if (Cfg.chinaHat && !mc.options.getPerspective().isFirstPerson()) drawChinaHat(mat, player, pos);
            if (Cfg.glass && !mc.options.getPerspective().isFirstPerson()) drawGlassSelf(mat, player, pos, td);
            if (Cfg.jumpCircles) { updateJumpCircles(player, pos); drawJumpCircles(mat); } else jumpCircles.clear();
            if (Cfg.jumpCircles) drawJumpCircles(mat);
            if (Cfg.rangeCircle) drawRangeCircle(mat, pos);
            if (Cfg.mobEsp) drawMobEsp(mc, mat, player, td);
            if (Cfg.fullBox) drawFullBox(mc, mat, player, td);
            if (Cfg.snake) drawSnake(mat, pos); else trail.clear();
            if (Cfg.auraRunes) drawAuraRunes(mat, player, pos, ctx.camera().getYaw());
            if (Cfg.baseFinder) drawBaseMarkers(mat, pos);
            if (Cfg.sky) drawSky(mat, pos);
            if (Cfg.rainPuddles) drawRainPuddles(mc, mat, pos);

            LivingEntity tgt = getTarget();
            if (tgt != null) {
                float camYaw = ctx.camera().getYaw();
                if (Cfg.targetRender) drawTargetRender(mat, tgt, td, camYaw);
                if (Cfg.healthEsp) drawHealthEsp(mat, tgt, td, camYaw);
            }

            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
            ms.pop();
        });
    }

    private static int rainbow(float offset, int alpha) {
        float hue = ((System.currentTimeMillis() % 4000L) / 4000f + offset) % 1f;
        return (alpha << 24) | (MathHelper.hsvToRgb(hue, 0.55f, 1f) & 0xFFFFFF);
    }

    private static int pinkOrRainbow(float o, int a) {
        return Cfg.hatRainbow ? rainbow(o, a) : ((a << 24) | 0xFF7EB6);
    }

    private static int targetColor(float o, int a) {
        if (Cfg.targetRainbow) return rainbow(o, a);
        return (a << 24) | ((int) Cfg.targetR << 16) | ((int) Cfg.targetG << 8) | (int) Cfg.targetB;
    }

    private static void quad(BufferBuilder b, Matrix4f m, int c,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz) {
        b.vertex(m, ax, ay, az).color(c);
        b.vertex(m, bx, by, bz).color(c);
        b.vertex(m, cx, cy, cz).color(c);
        b.vertex(m, dx, dy, dz).color(c);
    }

    private static void line(BufferBuilder b, Matrix4f m, float x1, float y1, float z1,
                             float x2, float y2, float z2, int c) {
        b.vertex(m, x1, y1, z1).color(c);
        b.vertex(m, x2, y2, z2).color(c);
    }

    // ---- China Hat ----
    private static void drawChinaHat(Matrix4f mat, PlayerEntity p, Vec3d pos) {
        double baseY = pos.y + p.getHeight() + 0.02, tipY = baseY + 0.3, r = Cfg.hatSize;
        RenderSystem.enableDepthTest();

        BufferBuilder fan = Tessellator.getInstance().begin(VertexFormat.DrawMode.TRIANGLE_FAN, VertexFormats.POSITION_COLOR);
        fan.vertex(mat, (float) pos.x, (float) tipY, (float) pos.z).color(0xDDFFFFFF);
        for (int i = 0; i <= SEG; i++) {
            double a = i * 2 * Math.PI / SEG;
            fan.vertex(mat, (float) (pos.x + Math.cos(a) * r), (float) baseY, (float) (pos.z + Math.sin(a) * r))
                    .color(pinkOrRainbow(i / (float) SEG, 0x90));
        }
        BufferRenderer.drawWithGlobalProgram(fan.end());

        RenderSystem.lineWidth(2.5f);
        BufferBuilder ring = Tessellator.getInstance().begin(VertexFormat.DrawMode.DEBUG_LINE_STRIP, VertexFormats.POSITION_COLOR);
        for (int i = 0; i <= SEG; i++) {
            double a = i * 2 * Math.PI / SEG;
            ring.vertex(mat, (float) (pos.x + Math.cos(a) * r), (float) baseY, (float) (pos.z + Math.sin(a) * r))
                    .color(pinkOrRainbow(i / (float) SEG, 0xFF));
        }
        BufferRenderer.drawWithGlobalProgram(ring.end());
    }

    // ---- Glass (świecąca, szklana sylwetka własnej postaci) ----
    private static int glassColor(float offset, int alpha) {
        if (Cfg.glassRainbow) return rainbow(offset, alpha);
        return (alpha << 24) | ((int) Cfg.glassR << 16) | ((int) Cfg.glassG << 8) | (int) Cfg.glassB;
    }

    private static void drawGlassSelf(Matrix4f mat, PlayerEntity player, Vec3d pos, float td) {
        RenderSystem.disableDepthTest();
        double w = player.getWidth() / 2.0, h = player.getHeight();
        float x1 = (float) (pos.x - w), x2 = (float) (pos.x + w);
        float y1 = (float) pos.y, y2 = (float) (pos.y + h);
        float z1 = (float) (pos.z - w), z2 = (float) (pos.z + w);
        long t = System.currentTimeMillis();
        float pulse = (float) (0.75 + 0.25 * Math.sin(t * 0.003));

        // zewnętrzna, większa poświata (bardzo przezroczysta)
        double pad = 0.12;
        float gx1 = (float) (pos.x - w - pad), gx2 = (float) (pos.x + w + pad);
        float gy1 = (float) (pos.y - pad), gy2 = (float) (pos.y + h + pad);
        float gz1 = (float) (pos.z - w - pad), gz2 = (float) (pos.z + w + pad);
        int glow = glassColor(0.15f, (int) (35 * pulse));
        BufferBuilder gb = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        quad(gb, mat, glow, gx1,gy1,gz1, gx2,gy1,gz1, gx2,gy1,gz2, gx1,gy1,gz2);
        quad(gb, mat, glow, gx1,gy2,gz1, gx1,gy2,gz2, gx2,gy2,gz2, gx2,gy2,gz1);
        quad(gb, mat, glow, gx1,gy1,gz1, gx1,gy2,gz1, gx2,gy2,gz1, gx2,gy1,gz1);
        quad(gb, mat, glow, gx1,gy1,gz2, gx2,gy1,gz2, gx2,gy2,gz2, gx1,gy2,gz2);
        quad(gb, mat, glow, gx1,gy1,gz1, gx1,gy1,gz2, gx1,gy2,gz2, gx1,gy2,gz1);
        quad(gb, mat, glow, gx2,gy1,gz1, gx2,gy2,gz1, gx2,gy2,gz2, gx2,gy1,gz2);
        BufferRenderer.drawWithGlobalProgram(gb.end());

        // właściwa, "szklana" sylwetka (bardziej widoczna)
        int fill = glassColor(0.5f, (int) (60 * pulse));
        BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        quad(b, mat, fill, x1,y1,z1, x2,y1,z1, x2,y1,z2, x1,y1,z2);
        quad(b, mat, fill, x1,y2,z1, x1,y2,z2, x2,y2,z2, x2,y2,z1);
        quad(b, mat, fill, x1,y1,z1, x1,y2,z1, x2,y2,z1, x2,y1,z1);
        quad(b, mat, fill, x1,y1,z2, x2,y1,z2, x2,y2,z2, x1,y2,z2);
        quad(b, mat, fill, x1,y1,z1, x1,y1,z2, x1,y2,z2, x1,y2,z1);
        quad(b, mat, fill, x2,y1,z1, x2,y2,z1, x2,y2,z2, x2,y1,z2);
        BufferRenderer.drawWithGlobalProgram(b.end());

        // świecące krawędzie (obrys)
        RenderSystem.lineWidth(2f);
        int edge = glassColor(0f, (int) (220 * pulse));
        BufferBuilder eb = Tessellator.getInstance().begin(VertexFormat.DrawMode.DEBUG_LINES, VertexFormats.POSITION_COLOR);
        line(eb, mat, x1,y1,z1, x2,y1,z1, edge); line(eb, mat, x2,y1,z1, x2,y1,z2, edge);
        line(eb, mat, x2,y1,z2, x1,y1,z2, edge); line(eb, mat, x1,y1,z2, x1,y1,z1, edge);
        line(eb, mat, x1,y2,z1, x2,y2,z1, edge); line(eb, mat, x2,y2,z1, x2,y2,z2, edge);
        line(eb, mat, x2,y2,z2, x1,y2,z2, edge); line(eb, mat, x1,y2,z2, x1,y2,z1, edge);
        line(eb, mat, x1,y1,z1, x1,y2,z1, edge); line(eb, mat, x2,y1,z1, x2,y2,z1, edge);
        line(eb, mat, x2,y1,z2, x2,y2,z2, edge); line(eb, mat, x1,y1,z2, x1,y2,z2, edge);
        BufferRenderer.drawWithGlobalProgram(eb.end());
    }

    // ---- Jump Circles (kręgi tworzące "tunel" wzdłuż trasy skoku) ----
    private static int jumpColor(float offset, int alpha) {
        if (Cfg.jumpCirclesRainbow) return rainbow(offset, alpha);
        return (alpha << 24) | ((int) Cfg.jumpR << 16) | ((int) Cfg.jumpG << 8) | (int) Cfg.jumpB;
    }

    private static void drawJumpCircles(Matrix4f mat) {
        if (jumpRings.isEmpty()) return;
        RenderSystem.disableDepthTest();
        long now = System.currentTimeMillis();
        int i = 0, n = jumpRings.size();
        for (JumpRing r : jumpRings) {
            float age = (now - r.spawn) / 1500f;
            if (age >= 1f) continue;
            double radius = 0.6 + age * 0.5;
            int alpha = (int) (160 * (1f - age));
            int col = jumpColor(i / (float) Math.max(n, 1), alpha);

            // pierścień stojący pionowo, "na wprost" kierunku ruchu, jak obręcz tunelu
            double sideX = -r.dirZ, sideZ = r.dirX; // wektor poziomy prostopadły do kierunku
            double cy = r.pos.y + 1.0;

            RenderSystem.lineWidth(2.5f);
            BufferBuilder ring = Tessellator.getInstance()
                    .begin(VertexFormat.DrawMode.DEBUG_LINE_STRIP, VertexFormats.POSITION_COLOR);
            for (int k = 0; k <= SEG; k++) {
                double a = k * 2 * Math.PI / SEG;
                double ox = Math.cos(a) * radius, oy = Math.sin(a) * radius;
                ring.vertex(mat,
                        (float) (r.pos.x + sideX * ox),
                        (float) (cy + oy),
                        (float) (r.pos.z + sideZ * ox)).color(col);
            }
            BufferRenderer.drawWithGlobalProgram(ring.end());
            i++;
        }
    }

    // ---- Jump Circles (rozszerzające się okręgi po każdym skoku) ----
    private static int jumpCircleColor(float offset, int alpha) {
        if (Cfg.jumpCircleRainbow) return rainbow(offset, alpha);
        return (alpha << 24) | ((int) Cfg.jumpCircleR << 16) | ((int) Cfg.jumpCircleG << 8) | (int) Cfg.jumpCircleB;
    }

    private static void drawJumpCircles(Matrix4f mat) {
        if (jumpCircles.isEmpty()) return;
        RenderSystem.disableDepthTest();
        RenderSystem.lineWidth(2f);
        long now = System.currentTimeMillis();
        double maxRadius = 1.6;

        for (JumpCircle jc : jumpCircles) {
            float t = (now - jc.spawn) / (float) JUMP_CIRCLE_DURATION;
            if (t >= 1f) continue;
            double r = maxRadius * t;
            int alpha = (int) (220 * (1f - t));
            int col = jumpCircleColor(t * 0.3f, alpha);

            BufferBuilder b = Tessellator.getInstance()
                    .begin(VertexFormat.DrawMode.DEBUG_LINE_STRIP, VertexFormats.POSITION_COLOR);
            for (int i = 0; i <= SEG; i++) {
                double a = i * 2 * Math.PI / SEG;
                b.vertex(mat, (float) (jc.x + Math.cos(a) * r), (float) (jc.y + 0.03),
                        (float) (jc.z + Math.sin(a) * r)).color(col);
            }
            BufferRenderer.drawWithGlobalProgram(b.end());
        }
    }

    // ---- Range Circle ----
    private static void drawRangeCircle(Matrix4f mat, Vec3d pos) {
        double r = Cfg.range, y = pos.y + 0.03;
        RenderSystem.enableDepthTest();
        RenderSystem.lineWidth(2f);
        BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.DEBUG_LINE_STRIP, VertexFormats.POSITION_COLOR);
        for (int i = 0; i <= SEG * 2; i++) {
            double a = i * 2 * Math.PI / (SEG * 2);
            b.vertex(mat, (float) (pos.x + Math.cos(a) * r), (float) y, (float) (pos.z + Math.sin(a) * r))
                    .color(rainbow(i / (float) (SEG * 2), 0xFF));
        }
        BufferRenderer.drawWithGlobalProgram(b.end());
    }

    // ---- Mob ESP ----
    private static void drawMobEsp(MinecraftClient mc, Matrix4f mat, PlayerEntity player, float td) {
        RenderSystem.disableDepthTest();
        RenderSystem.lineWidth(2f);
        List<LivingEntity> list = mc.world.getEntitiesByClass(LivingEntity.class,
                player.getBoundingBox().expand(48), en -> en != player && isEspTarget(en));
        if (list.isEmpty()) return;
        BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.DEBUG_LINES, VertexFormats.POSITION_COLOR);
        int count = 0;
        for (LivingEntity e : list) {
            int c = (e instanceof Monster) ? 0xFFFF5555 : 0xFF55FF88;
            Vec3d p = e.getLerpedPos(td);
            double w = e.getWidth() / 2.0;
            float x1 = (float) (p.x - w), x2 = (float) (p.x + w), y1 = (float) p.y, y2 = (float) (p.y + e.getHeight());
            float z1 = (float) (p.z - w), z2 = (float) (p.z + w);
            line(b, mat, x1, y1, z1, x2, y1, z1, c); line(b, mat, x2, y1, z1, x2, y1, z2, c);
            line(b, mat, x2, y1, z2, x1, y1, z2, c); line(b, mat, x1, y1, z2, x1, y1, z1, c);
            line(b, mat, x1, y2, z1, x2, y2, z1, c); line(b, mat, x2, y2, z1, x2, y2, z2, c);
            line(b, mat, x2, y2, z2, x1, y2, z2, c); line(b, mat, x1, y2, z2, x1, y2, z1, c);
            line(b, mat, x1, y1, z1, x1, y2, z1, c); line(b, mat, x2, y1, z1, x2, y2, z1, c);
            line(b, mat, x2, y1, z2, x2, y2, z2, c); line(b, mat, x1, y1, z2, x1, y2, z2, c);
            count++;
        }
        if (count > 0) BufferRenderer.drawWithGlobalProgram(b.end());
    }

    // ---- Full Box ----
    private static void drawFullBox(MinecraftClient mc, Matrix4f mat, PlayerEntity player, float td) {
        RenderSystem.disableDepthTest();
        List<LivingEntity> list = mc.world.getEntitiesByClass(LivingEntity.class,
                player.getBoundingBox().expand(48), en -> en != player && isEspTarget(en));
        if (list.isEmpty()) return;
        BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        int count = 0;
        for (LivingEntity e : list) {
            int f = (0x55 << 24) | ((e instanceof Monster) ? 0xFF5555 : 0x55FF88);
            Vec3d p = e.getLerpedPos(td);
            double w = e.getWidth() / 2.0;
            float x1 = (float) (p.x - w), x2 = (float) (p.x + w), y1 = (float) p.y, y2 = (float) (p.y + e.getHeight());
            float z1 = (float) (p.z - w), z2 = (float) (p.z + w);
            quad(b, mat, f, x1,y1,z1, x2,y1,z1, x2,y1,z2, x1,y1,z2);
            quad(b, mat, f, x1,y2,z1, x1,y2,z2, x2,y2,z2, x2,y2,z1);
            quad(b, mat, f, x1,y1,z1, x1,y2,z1, x2,y2,z1, x2,y1,z1);
            quad(b, mat, f, x1,y1,z2, x2,y1,z2, x2,y2,z2, x1,y2,z2);
            quad(b, mat, f, x1,y1,z1, x1,y1,z2, x1,y2,z2, x1,y2,z1);
            quad(b, mat, f, x2,y1,z1, x2,y2,z1, x2,y2,z2, x2,y1,z2);
            count++;
        }
        if (count > 0) BufferRenderer.drawWithGlobalProgram(b.end());
    }

    // ---- Snake ----
    private static void snakeUpdate(Vec3d pos, double maxLen) {
        if (!trail.isEmpty()) {
            double d = trail.get(trail.size() - 1).distanceTo(pos);
            if (d > 6) trail.clear();
            else if (d < 0.08) return;
        }
        trail.add(pos);
        double len = 0;
        for (int i = trail.size() - 1; i >= 1; i--) {
            len += trail.get(i).distanceTo(trail.get(i - 1));
            if (len > maxLen) { trail.subList(0, i - 1).clear(); break; }
        }
    }

    private static List<Vec3d> snakeSegments(Vec3d player, double offset, double spacing, int count) {
        List<Vec3d> res = new ArrayList<>();
        Vec3d cur = player;
        double acc = 0, next = offset;
        for (int i = trail.size() - 1; i >= 0 && res.size() < count; i--) {
            Vec3d to = trail.get(i);
            double seg = cur.distanceTo(to);
            if (seg < 1e-6) continue;
            while (acc + seg >= next && res.size() < count) {
                double t = (next - acc) / seg;
                res.add(new Vec3d(cur.x + (to.x - cur.x) * t, cur.y + (to.y - cur.y) * t, cur.z + (to.z - cur.z) * t));
                next += spacing;
            }
            acc += seg;
            cur = to;
        }
        return res;
    }

    private static int shade(int rgb, float f) {
        return 0xFF000000 | ((int) (((rgb >> 16) & 255) * f) << 16)
                | ((int) (((rgb >> 8) & 255) * f) << 8) | (int) ((rgb & 255) * f);
    }

    // Niska-poli kula (UV-sphere), dla gładkiego, organicznego, "pływającego" wyglądu węża
    private static void sphere(BufferBuilder b, Matrix4f m, double cx, double cy, double cz, double r, int rgb) {
        int lonSegs = 8, latSegs = 6;
        for (int lat = 0; lat < latSegs; lat++) {
            double theta1 = Math.PI * lat / latSegs;
            double theta2 = Math.PI * (lat + 1) / latSegs;
            for (int lon = 0; lon < lonSegs; lon++) {
                double phi1 = 2 * Math.PI * lon / lonSegs;
                double phi2 = 2 * Math.PI * (lon + 1) / lonSegs;

                float ax = (float) (cx + r * Math.sin(theta1) * Math.cos(phi1));
                float ay = (float) (cy + r * Math.cos(theta1));
                float az = (float) (cz + r * Math.sin(theta1) * Math.sin(phi1));
                float bx = (float) (cx + r * Math.sin(theta1) * Math.cos(phi2));
                float bz = (float) (cz + r * Math.sin(theta1) * Math.sin(phi2));
                float cx2 = (float) (cx + r * Math.sin(theta2) * Math.cos(phi2));
                float cy2 = (float) (cy + r * Math.cos(theta2));
                float cz2 = (float) (cz + r * Math.sin(theta2) * Math.sin(phi2));
                float dx2 = (float) (cx + r * Math.sin(theta2) * Math.cos(phi1));
                float dz2 = (float) (cz + r * Math.sin(theta2) * Math.sin(phi1));

                float shade1 = (float) (0.55 + 0.45 * ((Math.cos(theta1) + 1) / 2));
                float shade2 = (float) (0.55 + 0.45 * ((Math.cos(theta2) + 1) / 2));
                int colA = shade(rgb, shade1), colD = shade(rgb, shade2);
                b.vertex(m, ax, ay, az).color(colA);
                b.vertex(m, bx, ay, bz).color(colA);
                b.vertex(m, cx2, cy2, cz2).color(colD);
                b.vertex(m, dx2, cy2, dz2).color(colD);
            }
        }
    }

    private static void drawSnake(Matrix4f mat, Vec3d pos) {
        int count = (int) Cfg.snakeLength;
        double size = Cfg.snakeSize;
        double spacing = size * 0.45, offset = 0.4; // gęsto = gładki, lity "tunel"
        snakeUpdate(pos, offset + spacing * count + 1.0);
        List<Vec3d> pts = snakeSegments(pos, offset, spacing, count);
        if (pts.size() < 2) return;

        RenderSystem.enableDepthTest();
        BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        long time = System.currentTimeMillis();
        int n = pts.size();

        for (int i = n - 1; i >= 0; i--) {
            Vec3d p = pts.get(i);
            float t = i / (float) Math.max(n - 1, 1);

            double hover = 0.8 + 0.15 * Math.sin(time * 0.0015 - i * 0.3); // unosi się nad ziemią
            double r = size * 0.5 * (1f - 0.55f * t) * (i == 0 ? 1.2 : 1.0);
            double cx = p.x, cy = p.y + hover, cz = p.z;

            int rgb = Cfg.snakeRainbow ? (rainbow(t * 0.6f, 0xFF) & 0xFFFFFF)
                    : (Hud.mix(0xFF9B30FF, 0xFF2F7FFF, t) & 0xFFFFFF);
            sphere(b, mat, cx, cy, cz, r, rgb);
        }
        BufferRenderer.drawWithGlobalProgram(b.end());
    }

    // ---- Sky (wijące się smugi świateł wysoko nad graczem) ----
    private static int auraColor(float offset, int alpha) {
        if (Cfg.auraRainbow) return rainbow(offset, alpha);
        return (alpha << 24) | ((int) Cfg.auraR << 16) | ((int) Cfg.auraG << 8) | (int) Cfg.auraB;
    }

    // ---- Aura Runes (świecące kule krążące wokół gracza) ----
    private static void drawAuraRunes(Matrix4f mat, PlayerEntity player, Vec3d pos, float camYaw) {
        RenderSystem.disableDepthTest();
        int count = (int) Cfg.auraCount;
        double r = Cfg.auraRadius;
        double t = System.currentTimeMillis() * 0.0012;
        double rad = Math.toRadians(camYaw);
        float rx = (float) -Math.cos(rad), rz = (float) -Math.sin(rad);

        BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        for (int i = 0; i < count; i++) {
            double a = t + i * (2 * Math.PI / count);
            double bob = Math.sin(t * 1.7 + i) * 0.15;
            float cx = (float) (pos.x + Math.cos(a) * r);
            float cz = (float) (pos.z + Math.sin(a) * r);
            float cy = (float) (pos.y + player.getHeight() * 0.6 + bob);
            int col = auraColor((float) (i / (double) count), 0xC0);
            int glow = auraColor((float) (i / (double) count), 0x35);
            billboard(b, mat, cx, cy, cz, rx, rz, 0.09f, col);
            billboard(b, mat, cx, cy, cz, rx, rz, 0.22f, glow);
        }
        BufferRenderer.drawWithGlobalProgram(b.end());
    }

    // ---- Base Finder markers (pulsujący okrąg nad znalezionym skupiskiem) ----
    private static void drawBaseMarkers(Matrix4f mat, Vec3d playerPos) {
        RenderSystem.enableDepthTest();
        RenderSystem.lineWidth(2.5f);
        long t = System.currentTimeMillis();
        for (BaseFinder.Found f : BaseFinder.results) {
            if (f.pos.distanceTo(playerPos) > 80) continue;
            double pulse = 0.9 + 0.1 * Math.sin(t * 0.004);
            double r = Math.min(3.5, 1.2 + f.weight * 0.08) * pulse;
            double y = f.pos.y + 0.1;
            BufferBuilder b = Tessellator.getInstance()
                    .begin(VertexFormat.DrawMode.DEBUG_LINE_STRIP, VertexFormats.POSITION_COLOR);
            for (int i = 0; i <= SEG; i++) {
                double a = i * 2 * Math.PI / SEG;
                b.vertex(mat, (float) (f.pos.x + Math.cos(a) * r), (float) y, (float) (f.pos.z + Math.sin(a) * r))
                        .color(0xFFFFD24A);
            }
            BufferRenderer.drawWithGlobalProgram(b.end());
        }
    }

    private static void drawSky(Matrix4f mat, Vec3d pos) {
        RenderSystem.disableDepthTest();
        RenderSystem.lineWidth(1.6f);
        int strands = (int) Cfg.skyStrands;
        double r = Cfg.skyRadius;
        double t = System.currentTimeMillis() * 0.00007;
        int segs = 90;

        for (int s = 0; s < strands; s++) {
            double phase = s * (Math.PI * 2 / Math.max(strands, 1));
            double freqA = 2 + s % 3;
            double freqB = 3 + (s + 1) % 4;

            BufferBuilder b = Tessellator.getInstance()
                    .begin(VertexFormat.DrawMode.DEBUG_LINE_STRIP, VertexFormats.POSITION_COLOR);
            for (int i = 0; i <= segs; i++) {
                double u = t + i * (Math.PI * 2 / segs);
                double x = pos.x + Math.sin(u * freqA + phase) * r;
                double z = pos.z + Math.sin(u * freqB + phase * 1.7) * r;
                double y = pos.y + 140 + Math.cos(u * 1.3 + phase) * 40;

                int col = Cfg.skyRainbow ? rainbow((float) ((i / (float) segs + s * 0.3) % 1.0), 0xB0)
                        : ((0xB0 << 24) | ((int) Cfg.skyR << 16) | ((int) Cfg.skyG << 8) | (int) Cfg.skyB);
                b.vertex(mat, (float) x, (float) y, (float) z).color(col);
            }
            BufferRenderer.drawWithGlobalProgram(b.end());
        }
    }

    // ---- Rain Puddles (pulsujące, półprzezroczyste "mokre" plamy na ziemi) ----
    private static void drawRainPuddles(MinecraftClient mc, Matrix4f mat, Vec3d playerPos) {
        if (mc.world == null) return;
        if (Cfg.rainMode == 1 && !mc.world.isRaining()) return;

        RenderSystem.disableDepthTest();
        int radius = 14;
        int baseY = (int) Math.floor(playerPos.y) - 1;
        long time = System.currentTimeMillis();

        BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        int count = 0;
        BlockPos.Mutable mpos = new BlockPos.Mutable();
        int px = (int) Math.floor(playerPos.x), pz = (int) Math.floor(playerPos.z);

        for (int dx = -radius; dx <= radius; dx += 2) {
            for (int dz = -radius; dz <= radius; dz += 2) {
                if (dx * dx + dz * dz > radius * radius) continue;
                int wx = px + dx, wz = pz + dz;
                mpos.set(wx, baseY, wz);
                if (mc.world.getBlockState(mpos).isAir()) continue;

                long seed = wx * 341873128712L + wz * 132897987541L;
                double phase = ((seed % 2000 + 2000) % 2000) / 2000.0 * Math.PI * 2;
                double ripple = (Math.sin(time * 0.0015 + phase) + 1) / 2;

                float y = baseY + 1.015f;
                float half = 0.44f;
                int alpha = (int) (55 + ripple * 65);
                int col = (alpha << 24) | ((int) Cfg.puddleR << 16) | ((int) Cfg.puddleG << 8) | (int) Cfg.puddleB;
                float cx = wx + 0.5f, cz = wz + 0.5f;
                quad(b, mat, col, cx - half, y, cz - half, cx + half, y, cz - half,
                        cx + half, y, cz + half, cx - half, y, cz + half);
                count++;
            }
        }
        if (count > 0) BufferRenderer.drawWithGlobalProgram(b.end());
    }

    // ---- Target Render ----
    private static void drawTargetRender(Matrix4f mat, LivingEntity t, float td, float camYaw) {
        RenderSystem.disableDepthTest();
        if (Cfg.targetMode == 0) drawLegacy(mat, t, td); else drawGhost(mat, t, td, camYaw);
    }

    private static void drawLegacy(Matrix4f mat, LivingEntity t, float td) {
        Vec3d p = t.getLerpedPos(td);
        float cy = (float) (p.y + t.getHeight() / 2.0);
        double r = Math.max(t.getWidth(), 0.6) * 0.75 * 1.4142;
        double rot = (System.currentTimeMillis() % 2500L) / 2500.0 * Math.PI * 2;
        float[] x = new float[4], z = new float[4];
        for (int k = 0; k < 4; k++) {
            double a = rot + k * Math.PI / 2 + Math.PI / 4;
            x[k] = (float) (p.x + Math.cos(a) * r);
            z[k] = (float) (p.z + Math.sin(a) * r);
        }
        BufferBuilder fill = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        int fc = targetColor(0f, 0x55);
        for (int k = 0; k < 4; k++) fill.vertex(mat, x[k], cy, z[k]).color(fc);
        BufferRenderer.drawWithGlobalProgram(fill.end());

        RenderSystem.lineWidth(2.5f);
        BufferBuilder ln = Tessellator.getInstance().begin(VertexFormat.DrawMode.DEBUG_LINE_STRIP, VertexFormats.POSITION_COLOR);
        for (int k = 0; k <= 4; k++) ln.vertex(mat, x[k % 4], cy, z[k % 4]).color(targetColor(k / 4f, 0xFF));
        BufferRenderer.drawWithGlobalProgram(ln.end());
    }

    private static void billboard(BufferBuilder b, Matrix4f m, float cx, float cy, float cz,
                                  float rx, float rz, float s, int color) {
        b.vertex(m, cx - rx * s, cy - s, cz - rz * s).color(color);
        b.vertex(m, cx + rx * s, cy - s, cz + rz * s).color(color);
        b.vertex(m, cx + rx * s, cy + s, cz + rz * s).color(color);
        b.vertex(m, cx - rx * s, cy + s, cz - rz * s).color(color);
    }

    private static void drawGhost(Matrix4f mat, LivingEntity t, float td, float camYaw) {
        Vec3d p = t.getLerpedPos(td);
        double h = t.getHeight(), w = t.getWidth();
        double rad = Math.toRadians(camYaw);
        float rx = (float) -Math.cos(rad), rz = (float) -Math.sin(rad);
        long time = System.currentTimeMillis();

        RenderSystem.disableDepthTest();

        // 1) przezroczysty kolorowy "duch" nałożony na ciało celu
        float x1 = (float) (p.x - w / 2), x2 = (float) (p.x + w / 2);
        float y1 = (float) p.y, y2 = (float) (p.y + h);
        float z1 = (float) (p.z - w / 2), z2 = (float) (p.z + w / 2);
        int tint = targetColor(0.75f, 0x6E);
        BufferBuilder box = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        quad(box, mat, tint, x1,y1,z1, x2,y1,z1, x2,y1,z2, x1,y1,z2);
        quad(box, mat, tint, x1,y2,z1, x1,y2,z2, x2,y2,z2, x2,y2,z1);
        quad(box, mat, tint, x1,y1,z1, x1,y2,z1, x2,y2,z1, x2,y1,z1);
        quad(box, mat, tint, x1,y1,z2, x2,y1,z2, x2,y2,z2, x1,y2,z2);
        quad(box, mat, tint, x1,y1,z1, x1,y1,z2, x1,y2,z2, x1,y2,z1);
        quad(box, mat, tint, x2,y1,z1, x2,y2,z1, x2,y2,z2, x2,y1,z2);
        BufferRenderer.drawWithGlobalProgram(box.end());

        // 2) dwie białe, zakrzywione smugi (jak ślad po cięciu) po obu stronach celu
        BufferBuilder sb = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        double baseY = p.y + h * 0.55;
        int segs = 14;
        for (int side = -1; side <= 1; side += 2) {
            double sway = Math.sin(time * 0.0025 + (side > 0 ? 1.6 : 0)) * 0.25;
            double startA = Math.toRadians(-55) + sway;
            double endA = Math.toRadians(55) + sway;
            double radius = w * 1.1 + 0.25;
            double thickness = 0.10;

            double prevInX = 0, prevInY = 0, prevInZ = 0;
            double prevOutX = 0, prevOutY = 0, prevOutZ = 0;
            boolean hasPrev = false;

            for (int i = 0; i <= segs; i++) {
                double a = startA + (endA - startA) * i / segs;
                double taper = Math.sin(Math.PI * i / segs); // 0 na końcach, 1 w środku
                double innerR = radius - thickness * taper;
                double outerR = radius + thickness * 0.4 * taper;

                double uIn = Math.sin(a) * innerR * side, vIn = Math.cos(a) * innerR * 0.9;
                double uOut = Math.sin(a) * outerR * side, vOut = Math.cos(a) * outerR * 0.9;

                double inX = p.x + rx * uIn, inZ = p.z + rz * uIn, inY = baseY + vIn - radius * 0.45;
                double outX = p.x + rx * uOut, outZ = p.z + rz * uOut, outY = baseY + vOut - radius * 0.45;

                int alpha = (int) (taper * 230);
                int col = (alpha << 24) | 0xFFFFFF;

                if (hasPrev) {
                    quad(sb, mat, col,
                            (float) prevInX, (float) prevInY, (float) prevInZ,
                            (float) prevOutX, (float) prevOutY, (float) prevOutZ,
                            (float) outX, (float) outY, (float) outZ,
                            (float) inX, (float) inY, (float) inZ);
                }
                prevInX = inX; prevInY = inY; prevInZ = inZ;
                prevOutX = outX; prevOutY = outY; prevOutZ = outZ;
                hasPrev = true;
            }
        }
        BufferRenderer.drawWithGlobalProgram(sb.end());
    }

    // ---- Health ESP ----
    private static void bar(BufferBuilder b, Matrix4f m, int color, float cx, float cz,
                            float rx, float rz, float half, float ya, float yb) {
        b.vertex(m, cx - rx * half, ya, cz - rz * half).color(color);
        b.vertex(m, cx + rx * half, ya, cz + rz * half).color(color);
        b.vertex(m, cx + rx * half, yb, cz + rz * half).color(color);
        b.vertex(m, cx - rx * half, yb, cz - rz * half).color(color);
    }

    private static void drawHealthEsp(Matrix4f mat, LivingEntity t, float td, float camYaw) {
        RenderSystem.disableDepthTest();
        Vec3d p = t.getLerpedPos(td);
        double rad = Math.toRadians(camYaw);
        float rx = (float) -Math.cos(rad), rz = (float) -Math.sin(rad);
        double off = t.getWidth() / 2.0 + 0.2;
        float bx = (float) (p.x + rx * off), bz = (float) (p.z + rz * off);

        float ratio = Math.max(0f, Math.min(1f, t.getHealth() / t.getMaxHealth()));
        float y1 = (float) p.y, y2 = (float) (p.y + t.getHeight()), yf = y1 + (y2 - y1) * ratio;
        int r = (int) (255 * Math.min(1f, 2f * (1f - ratio))), g = (int) (255 * Math.min(1f, 2f * ratio));
        int col = 0xFF000000 | (r << 16) | (g << 8);

        BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        bar(b, mat, 0xB0000000, bx, bz, rx, rz, 0.07f, y1 - 0.02f, y2 + 0.02f);
        bar(b, mat, col, bx, bz, rx, rz, 0.05f, y1, yf);
        BufferRenderer.drawWithGlobalProgram(b.end());
    }
}
