package com.example.sculkvision;

import com.example.sculkvision.mixin.GameRendererAccessor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;

public class SculkVisionClient implements ClientModInitializer {
    public static final long GLOW_MS = 1500;
    public static final double RANGE = 40;
    private static final Identifier SHADER = new Identifier("shaders/post/sculkvision.json");

    public static boolean active = false;
    private static KeyBinding toggleKey;

    private static final Map<Integer, Long> LAST_SOUND = new HashMap<>();

    @Override
    public void onInitializeClient() {
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.sculkvision.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_V, "category.sculkvision"));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (toggleKey.wasPressed()) {
                active = !active;
                if (mc.gameRenderer != null) {
                    if (active) {
                        ((GameRendererAccessor) mc.gameRenderer).sculkvision$loadPostProcessor(SHADER);
                    } else {
                        mc.gameRenderer.disablePostProcessor();
                    }
                }
                if (mc.player != null) {
                    mc.player.sendMessage(Text.literal("Скалк зрение: " + (active ? "ВКЛ" : "ВЫКЛ")), true);
                }
            }
        });
    }

    public static void onSound(ClientWorld world, double x, double y, double z, SoundCategory cat) {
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
        Long t = LAST_SOUND.get(e.getId());
        if (t == null) return false;
        if (System.currentTimeMillis() - t > GLOW_MS) {
            LAST_SOUND.remove(e.getId());
            return false;
        }
        return !e.isSneaking() && e.isAlive();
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
