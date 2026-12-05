package com.example.sculkvision;

import com.example.sculkvision.mixin.GameRendererAccessor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import org.lwjgl.glfw.GLFW;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

public class SculkVisionClient implements ClientModInitializer {
    public static final long GLOW_MS = 1500;
    public static final double RANGE = 40;

    public static final long ECHO_MS = 4000;
    public static final long COOLDOWN_MS = 10000;
    public static final double ECHO_RANGE = 32;

    private static final Identifier SHADER = new Identifier("shaders/post/sculkvision.json");

    public static boolean active = false;
    private static KeyBinding toggleKey;
    private static KeyBinding echoKey;
    private static long echoReadyAt = 0;
    private static Entity lastCamera = null;

    private static final Map<Integer, Long> LAST_SOUND = new HashMap<>();
    private static final Map<Integer, Long> ECHO = new HashMap<>();

    @Override
    public void onInitializeClient() {
        loadConfig();
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.sculkvision.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_V, "category.sculkvision"));
        echoKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.sculkvision.echo", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_R, "category.sculkvision"));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            Entity cam = mc.getCameraEntity();
            if (cam != lastCamera) {
                lastCamera = cam;
                if (active && cam != null) loadShader(mc);
            }
            while (toggleKey.wasPressed()) {
                active = !active;
                saveConfig();
                if (active) {
                    loadShader(mc);
                } else if (mc.gameRenderer != null) {
                    mc.gameRenderer.disablePostProcessor();
                }
                if (mc.player != null) {
                    mc.player.sendMessage(Text.literal("Скалк зрение: " + (active ? "ВКЛ" : "ВЫКЛ")), true);
                }
            }
            while (echoKey.wasPressed()) {
                doEcho(mc);
            }
        });
    }

    private static void loadShader(MinecraftClient mc) {
        if (mc.gameRenderer != null) {
            ((GameRendererAccessor) mc.gameRenderer).sculkvision$loadPostProcessor(SHADER);
        }
    }

    private static Path configPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("sculkvision.properties");
    }

    private static void loadConfig() {
        try {
            Path p = configPath();
            if (Files.exists(p)) {
                Properties pr = new Properties();
                try (InputStream in = Files.newInputStream(p)) {
                    pr.load(in);
                }
                active = Boolean.parseBoolean(pr.getProperty("shader", "false"));
            }
        } catch (Exception ignored) {
        }
    }

    private static void saveConfig() {
        try {
            Properties pr = new Properties();
            pr.setProperty("shader", String.valueOf(active));
            try (OutputStream out = Files.newOutputStream(configPath())) {
                pr.store(out, "Sculk Vision");
            }
        } catch (Exception ignored) {
        }
    }

    private static void doEcho(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) return;
        long now = System.currentTimeMillis();
        if (now < echoReadyAt) {
            long left = (echoReadyAt - now + 999) / 1000;
            mc.player.sendMessage(Text.literal("Эхолокация: перезарядка " + left + " с"), true);
            return;
        }
        echoReadyAt = now + COOLDOWN_MS;
        mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_SCULK_SENSOR_CLICKING, 0.8f, 1.0f));

        Box box = mc.player.getBoundingBox().expand(ECHO_RANGE);
        for (LivingEntity e : mc.world.getEntitiesByClass(LivingEntity.class, box, en -> en != mc.player)) {
            if (e.squaredDistanceTo(mc.player) <= ECHO_RANGE * ECHO_RANGE) {
                ECHO.put(e.getId(), now);
            }
        }
        mc.player.sendMessage(Text.literal("Эхолокация!"), true);
    } public static void onSound(ClientWorld world, double x, double y, double z, SoundCategory cat) {
        if (cat == SoundCategory.BLOCKS) {
            BlockActions.handle(world, x, y, z, LAST_SOUND);
            return;
        }
        if (cat != SoundCategory.PLAYERS && cat != SoundCategory.NEUTRAL && cat != SoundCategory.HOSTILE) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        if (mc.player.squaredDistanceTo(x, y, z) > RANGE * RANGE) return;

        Box box = new Box(x - 1.3, y - 1.0, z - 1.3, x + 1.3, y + 1.8, z + 1.3);
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, box, en -> en != mc.player)) {
            if (e.isSneaking()) continue;
            double d = e.squaredDistanceTo(x, y, z);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        if (best != null) LAST_SOUND.put(best.getId(), System.currentTimeMillis());
    }

    public static boolean shouldGlow(Entity e) {
        if (!e.isAlive()) return false;
        long now = System.currentTimeMillis();

        Long echo = ECHO.get(e.getId());
        if (echo != null) {
            if (now - echo <= ECHO_MS) return true;
            ECHO.remove(e.getId());
        }

        Long t = LAST_SOUND.get(e.getId());
        if (t == null) return false;
        if (now - t > GLOW_MS) {
            LAST_SOUND.remove(e.getId());
            return false;
        }
        return !e.isSneaking();
    }

    /** Показывать ли бирку: подсвеченные игроки и существа с именем. */
    public static boolean showLabel(Entity e) {
        return shouldGlow(e) && (e instanceof PlayerEntity || e.hasCustomName());
    }

    public static boolean hideEntity(Entity e) {
        if (!active || !(e instanceof LivingEntity)) return false;
        return e != MinecraftClient.getInstance().player;
    }

    public static int colorFor(Entity e) {
        if (e instanceof PlayerEntity) return 0x40D0FF;
        if (e instanceof Monster) return 0xFF4040;
        return 0x60FF80;
    }
} 
