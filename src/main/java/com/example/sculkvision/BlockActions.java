package com.example.sculkvision;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Box;

import java.util.Map;

public class BlockActions {
    /**
     * Привязывает звук блока к ближайшему чужому игроку.
     * Возвращает этого игрока или {@code null}, если звук ничей.
     */
    public static PlayerEntity handle(ClientWorld world, double x, double y, double z, Map<Integer, Long> out) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return null;
        double range = SculkVisionClient.RANGE;
        if (mc.player.squaredDistanceTo(x, y, z) > range * range) return null;

        Box box = new Box(x - 7, y - 7, z - 7, x + 7, y + 7, z + 7);
        PlayerEntity best = null;
        double bestD = 49.0;
        for (PlayerEntity p : world.getEntitiesByClass(PlayerEntity.class, box, pl -> pl != mc.player)) {
            if (p.isSneaking()) continue;
            double d = p.getEyePos().squaredDistanceTo(x, y, z);
            if (d <= bestD) {
                bestD = d;
                best = p;
            }
        }
        if (best != null) out.put(best.getId(), System.currentTimeMillis());
        return best;
    }
}
