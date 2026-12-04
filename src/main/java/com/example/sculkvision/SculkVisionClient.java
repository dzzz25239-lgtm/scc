package com.example.sculkvision;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.math.Box;

import java.util.HashMap;
import java.util.Map;

public class SculkVisionClient implements ClientModInitializer {
    /** Сколько мс существо остается подсвеченным после последнего звука. */
    public static final long GLOW_MS = 1500;
    /** Максимальная дистанция до игрока (в блоках). */
    public static final double RANGE = 40;

    private static final Map<Integer, Long> LAST_SOUND = new HashMap<>();

    @Override
    public void onInitializeClient() {}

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
} 
