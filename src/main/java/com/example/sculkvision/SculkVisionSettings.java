package com.example.sculkvision;

import net.fabricmc.loader.api.FabricLoader;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Настройки мода. Значения меняются из меню (клавиша K или кнопка в меню паузы)
 * и сохраняются в config/sculkvision.properties.
 */
public final class SculkVisionSettings {
    public static final int MIN_BLINDNESS = 1;
    public static final int MAX_BLINDNESS = 5;

    /** Включено ли скалк-зрение (тот же флаг, что и при нажатии V). */
    public static boolean shaderEnabled = false;

    /** Слепота на солнце. */
    public static boolean blindnessEnabled = true;
    /** Сила слепоты: 1 = обычная, 5 = максимальная (уровни I..V). */
    public static int blindnessStrength = 1;
    /** Сколько секунд на солнце нужно, чтобы ослепнуть. */
    public static int sunExposureSeconds = 10;

    /** Эхолокация. */
    public static int echoCooldownSeconds = 10;
    public static int echoRange = 32;
    /** Сколько секунд подсвечиваются найденные эхом существа. */
    public static int echoGlowSeconds = 4;

    /** Сколько миллисекунд существо светится после того, как его услышали. */
    public static int glowMs = 1500;

    /** Выход из тела. */
    public static int outOfBodySeconds = 20;
    public static int outOfBodyCooldownSeconds = 30;

    /** Прозрачность модели шумящего существа в процентах. */
    public static int ghostAlphaPercent = 50;

    /** Волны звука, проявляющие комнату за стеной. */
    public static boolean sonarEnabled = true;
    /** Радиус волны в блоках. */
    public static int sonarRadius = 14;
    /** Скорость волны в блоках за секунду. */
    public static int sonarSpeed = 14;
    /** Сколько секунд работает способность «Сонар» (Shift+R). */
    public static int sonarDurationSeconds = 15;
    /** Перезарядка способности «Сонар» после окончания, секунд. */
    public static int sonarCooldownSeconds = 45;

    private SculkVisionSettings() {
    }

    public static long sunExposureMs() {
        return sunExposureSeconds * 1000L;
    }

    public static long echoCooldownMs() {
        return echoCooldownSeconds * 1000L;
    }

    public static long echoGlowMs() {
        return echoGlowSeconds * 1000L;
    }

    public static long sonarDurationMs() {
        return sonarDurationSeconds * 1000L;
    }

    public static long sonarCooldownMs() {
        return sonarCooldownSeconds * 1000L;
    }

    public static long outOfBodyMs() {
        return outOfBodySeconds * 1000L;
    }

    public static long outOfBodyCooldownMs() {
        return outOfBodyCooldownSeconds * 1000L;
    }

    public static float ghostAlpha() {
        return ghostAlphaPercent / 100.0f;
    }

    public static void resetDefaults() {
        // Состояние скалк-зрения не сбрасываем: это отдельный переключатель.
        blindnessEnabled = true;
        blindnessStrength = 1;
        sunExposureSeconds = 10;
        echoCooldownSeconds = 10;
        echoRange = 32;
        echoGlowSeconds = 4;
        glowMs = 1500;
        outOfBodySeconds = 20;
        outOfBodyCooldownSeconds = 30;
        ghostAlphaPercent = 50;
        sonarEnabled = true;
        sonarRadius = 14;
        sonarSpeed = 14;
        sonarDurationSeconds = 15;
        sonarCooldownSeconds = 45;
    }

    private static Path configPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("sculkvision.properties");
    }

    public static void load() {
        try {
            Path path = configPath();
            if (!Files.exists(path)) {
                return;
            }
            Properties pr = new Properties();
            try (InputStream in = Files.newInputStream(path)) {
                pr.load(in);
            }
            shaderEnabled = Boolean.parseBoolean(pr.getProperty("shader", "false"));
            blindnessEnabled = Boolean.parseBoolean(pr.getProperty("blindness_enabled", "true"));
            blindnessStrength = getInt(pr, "blindness_strength", blindnessStrength, MIN_BLINDNESS, MAX_BLINDNESS);
            sunExposureSeconds = getInt(pr, "sun_exposure_seconds", sunExposureSeconds, 2, 30);
            echoCooldownSeconds = getInt(pr, "echo_cooldown_seconds", echoCooldownSeconds, 1, 60);
            echoRange = getInt(pr, "echo_range", echoRange, 8, 64);
            echoGlowSeconds = getInt(pr, "echo_glow_seconds", echoGlowSeconds, 1, 10);
            glowMs = getInt(pr, "glow_ms", glowMs, 500, 8000);
            outOfBodySeconds = getInt(pr, "out_of_body_seconds", outOfBodySeconds, 5, 60);
            outOfBodyCooldownSeconds = getInt(pr, "out_of_body_cooldown_seconds",
                    outOfBodyCooldownSeconds, 0, 120);
            ghostAlphaPercent = getInt(pr, "ghost_alpha_percent", ghostAlphaPercent, 10, 100);
            sonarEnabled = Boolean.parseBoolean(pr.getProperty("sonar_enabled", "true"));
            sonarRadius = getInt(pr, "sonar_radius", sonarRadius, 4, 24);
            sonarSpeed = getInt(pr, "sonar_speed", sonarSpeed, 4, 40);
            sonarDurationSeconds = getInt(pr, "sonar_duration_seconds", sonarDurationSeconds, 5, 60);
            sonarCooldownSeconds = getInt(pr, "sonar_cooldown_seconds", sonarCooldownSeconds, 0, 180);
        } catch (Exception ignored) {
        }
    }

    public static void save() {
        try {
            Properties pr = new Properties();
            pr.setProperty("shader", String.valueOf(shaderEnabled));
            pr.setProperty("blindness_enabled", String.valueOf(blindnessEnabled));
            pr.setProperty("blindness_strength", String.valueOf(blindnessStrength));
            pr.setProperty("sun_exposure_seconds", String.valueOf(sunExposureSeconds));
            pr.setProperty("echo_cooldown_seconds", String.valueOf(echoCooldownSeconds));
            pr.setProperty("echo_range", String.valueOf(echoRange));
            pr.setProperty("echo_glow_seconds", String.valueOf(echoGlowSeconds));
            pr.setProperty("glow_ms", String.valueOf(glowMs));
            pr.setProperty("out_of_body_seconds", String.valueOf(outOfBodySeconds));
            pr.setProperty("out_of_body_cooldown_seconds", String.valueOf(outOfBodyCooldownSeconds));
            pr.setProperty("ghost_alpha_percent", String.valueOf(ghostAlphaPercent));
            pr.setProperty("sonar_enabled", String.valueOf(sonarEnabled));
            pr.setProperty("sonar_radius", String.valueOf(sonarRadius));
            pr.setProperty("sonar_speed", String.valueOf(sonarSpeed));
            pr.setProperty("sonar_duration_seconds", String.valueOf(sonarDurationSeconds));
            pr.setProperty("sonar_cooldown_seconds", String.valueOf(sonarCooldownSeconds));
            try (OutputStream out = Files.newOutputStream(configPath())) {
                pr.store(out, "Sculk Vision");
            }
        } catch (Exception ignored) {
        }
    }

    private static int getInt(Properties pr, String key, int def, int min, int max) {
        try {
            int value = Integer.parseInt(pr.getProperty(key, String.valueOf(def)).trim());
            return Math.max(min, Math.min(max, value));
        } catch (Exception e) {
            return def;
        }
    }
}
