package com.example.sculkvision;

import com.example.sculkvision.mixin.GameRendererAccessor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.lwjgl.glfw.GLFW;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Properties;

public class SculkVisionClient implements ClientModInitializer {
    public static final long GLOW_MS = 1500;
    public static final double RANGE = 40;

    /** Прозрачность модели шумящей сущности (0..1). */
    public static final float GHOST_ALPHA = 0.5f;

    /** Сколько миллисекунд «звуковая» частица летит от сущности к игроку. */
    public static final long SOUND_PULSE_MS = 550;
    /** Минимальный интервал между импульсами от одной сущности. */
    public static final long SOUND_PULSE_INTERVAL_MS = 400;
    /** Минимальный интервал между звуками скалк-сенсора. */
    public static final long SENSOR_SOUND_COOLDOWN_MS = 450;

    public static final long ECHO_MS = 4000;
    public static final long COOLDOWN_MS = 10000;
    public static final double ECHO_RANGE = 32;
    /** Сколько держится виньетка после эхолокации. */
    public static final long ECHO_VIGNETTE_MS = 2500;
    /** Длительность появления и затухания виньетки эхолокации. */
    public static final long ECHO_VIGNETTE_FADE_MS = 450;

    /** Сколько миллисекунд нужно простоять на открытом солнце, чтобы глаза ослепли. */
    public static final long SUN_EXPOSURE_MS = 10000;
    /** За сколько миллисекунд в тени глаза полностью восстанавливаются. */
    public static final long SUN_RECOVERY_MS = 2000;
    /**
     * Длительность локальной слепоты в тиках. Берём с большим запасом, чтобы иконка
     * эффекта не начинала мигать (ваниль мигает, когда осталось меньше 200 тиков).
     * Пока игрок на солнце, эффект просто висит; в тени мы снимаем его сами.
     */
    public static final int SUN_BLINDNESS_TICKS = 20 * 60 * 10;
    /** Через сколько миллисекунд в тени слепота снимается. */
    public static final long BLINDNESS_CLEAR_MS = 1500;

    /** Сколько длится выход из тела. */
    public static final long OUT_OF_BODY_MS = 20000;
    /** Перезарядка способности (считается от момента возвращения в тело). */
    public static final long OUT_OF_BODY_COOLDOWN_MS = 30000;
    /** Максимальное расстояние камеры от тела. */
    public static final double OUT_OF_BODY_RANGE = 20.0;
    /** Скорость полёта камеры, блоков за тик. */
    public static final double OUT_OF_BODY_SPEED = 0.45;
    /** Насколько резко камера набирает и сбрасывает скорость (0..1 за тик). */
    public static final double OUT_OF_BODY_ACCEL = 0.45;
    /** Цвет подсветки тела. */
    public static final int OUT_OF_BODY_COLOR = 0xA855F7;
    /** Сколько длится «выталкивание» камеры из тела. */
    public static final long OUT_OF_BODY_EJECT_MS = 600;
    /** На сколько блоков камера выталкивается назад из тела. */
    public static final double OUT_OF_BODY_EJECT_DISTANCE = 2.6;
    /** На сколько блоков камера при этом приподнимается. */
    public static final double OUT_OF_BODY_EJECT_RISE = 0.8;
    /** Сколько длится «притягивание» камеры обратно в тело. */
    public static final long OUT_OF_BODY_RETURN_MS = 600;
    /** Цвет виньетки по краям экрана во время выхода из тела. */
    public static final int OUT_OF_BODY_VIGNETTE_COLOR = 0x03404F;
    /** Базовая прозрачность виньетки у самого края (0-255). */
    public static final int OUT_OF_BODY_VIGNETTE_ALPHA = 0x73;
    /** Высота полос виньетки сверху и снизу как доля высоты экрана. */
    public static final float OUT_OF_BODY_VIGNETTE_BAND = 0.20f;

    private static final Identifier SHADER = new Identifier("shaders/post/sculkvision.json");

    public static boolean active = false;
    private static KeyBinding toggleKey;
    private static KeyBinding echoKey;
    private static KeyBinding bodyKey;
    private static long echoReadyAt = 0;
    private static long echoVignetteAt = 0;
    private static Entity lastCamera = null;

    private static boolean outOfBody = false;
    private static PlayerEntity outOfBodyPlayer = null;
    private static Perspective savedPerspective = Perspective.FIRST_PERSON;
    private static long outOfBodyEndsAt = 0;
    private static long outOfBodyReadyAt = 0;
    private static Vec3d freecamFrom = null;
    private static Vec3d freecamTo = null;
    /** Текущая скорость камеры для плавного разгона/торможения. */
    private static Vec3d freecamVel = Vec3d.ZERO;
    private static long ejectStartMs = 0;
    private static long ejectUntilMs = 0;
    private static Vec3d ejectFrom = null;
    private static Vec3d ejectTo = null;

    private static boolean returning = false;
    private static long returnStartMs = 0;
    private static Vec3d returnFrom = null;
    private static Vec3d returnTo = null;
    private static float returnStartYaw = 0.0f;
    private static float returnStartPitch = 0.0f;

    // Углы камеры живут отдельно от тела: тело остаётся стоять как стояло.
    private static float cameraYaw = 0.0f;
    private static float cameraPitch = 0.0f;
    private static float bodyYaw = 0.0f;
    private static float bodyPitch = 0.0f;
    private static float lastPlayerYaw = 0.0f;
    private static float lastPlayerPitch = 0.0f;

    private static final Map<Integer, Long> LAST_SOUND = new HashMap<>();
    private static final Map<Integer, Long> ECHO = new HashMap<>();
    /** Активные «звуковые» частицы, летящие от сущностей к игроку. */
    private static final List<SoundPulse> SOUND_PULSES = new ArrayList<>();
    /** Когда от сущности последний раз запускался импульс (для троттлинга). */
    private static final Map<Integer, Long> LAST_SOUND_PULSE = new HashMap<>();
    private static long lastSensorSoundAt = 0;

    /** Один импульс: точка старта и время запуска. */
    private static final class SoundPulse {
        private final Vec3d from;
        private final long startMs;

        private SoundPulse(Vec3d from, long startMs) {
            this.from = from;
            this.startMs = startMs;
        }
    }

    private static PlayerEntity sunPlayer = null;
    private static long sunExposureMs = 0;
    private static long lastSunTick = -1;
    /** Эффект слепоты, который выдал именно мод (чтобы не трогать чужие эффекты). */
    private static StatusEffectInstance sunBlindness = null;
    private static long shadeSinceMs = -1;

    @Override
    public void onInitializeClient() {
        loadConfig();
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.sculkvision.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_V, "category.sculkvision"));
        echoKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.sculkvision.echo", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_R, "category.sculkvision"));
        bodyKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.sculkvision.body", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_G, "category.sculkvision"));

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
            while (bodyKey.wasPressed()) {
                toggleOutOfBody(mc);
            }
            tickOutOfBody(mc);
            tickSunlight(mc);
            tickSoundPulses(mc);
        });

        HudRenderCallback.EVENT.register((context, tickDelta) -> renderOutOfBodyVignette(context));
    }

    /** Лёгкая виньетка сверху и снизу экрана, пока игрок вне тела. */
    private static void renderOutOfBodyVignette(DrawContext context) {
        float strength = getVignetteStrength();
        if (strength <= 0.0f) {
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        int width = mc.getWindow().getScaledWidth();
        int height = mc.getWindow().getScaledHeight();
        int band = Math.max(1, Math.round(height * OUT_OF_BODY_VIGNETTE_BAND));
        int alpha = Math.round(OUT_OF_BODY_VIGNETTE_ALPHA * strength);
        if (alpha <= 0) {
            return;
        }
        int edge = (alpha << 24) | OUT_OF_BODY_VIGNETTE_COLOR;
        int clear = OUT_OF_BODY_VIGNETTE_COLOR;
        context.fillGradient(0, 0, width, band, edge, clear);
        context.fillGradient(0, height - band, width, height, clear, edge);
    }

    /**
     * Чувствительные к свету глаза: если долго стоять на открытом солнце,
     * локально (только на клиенте, поэтому работает и на серверах) включается слепота.
     * В тени или под крышей она быстро проходит.
     */
    private static void tickSunlight(MinecraftClient mc) {
        if (!active || mc.player == null || mc.world == null
                || !mc.player.isAlive() || mc.player.isSpectator()) {
            clearSunBlindness(mc.player);
            sunPlayer = null;
            sunExposureMs = 0;
            lastSunTick = -1;
            return;
        }

        long now = System.currentTimeMillis();
        if (sunPlayer != mc.player) {
            sunPlayer = mc.player;
            sunBlindness = null;
            shadeSinceMs = -1;
            sunExposureMs = 0;
            lastSunTick = now;
            return;
        }
        long delta = lastSunTick < 0 ? 0 : Math.min(now - lastSunTick, 1000);
        lastSunTick = now;

        boolean inSun = isInDirectSunlight(mc);
        if (inSun) {
            sunExposureMs = Math.min(SUN_EXPOSURE_MS, sunExposureMs + delta);
            shadeSinceMs = -1;
        } else {
            long decay = delta * (SUN_EXPOSURE_MS / SUN_RECOVERY_MS);
            sunExposureMs = Math.max(0, sunExposureMs - decay);
        }

        StatusEffectInstance current = mc.player.getStatusEffect(StatusEffects.BLINDNESS);
        if (current != sunBlindness) {
            // Эффект сняли или заменили (например, сервер) — больше не управляем им.
            sunBlindness = null;
            shadeSinceMs = -1;
        }

        if (inSun && sunExposureMs >= SUN_EXPOSURE_MS) {
            if (current == null) {
                sunBlindness = new StatusEffectInstance(
                        StatusEffects.BLINDNESS, SUN_BLINDNESS_TICKS, 0, false, false, true);
                mc.player.addStatusEffect(sunBlindness);
            }
        } else if (!inSun && sunBlindness != null) {
            if (shadeSinceMs < 0) {
                shadeSinceMs = now;
            } else if (now - shadeSinceMs >= BLINDNESS_CLEAR_MS) {
                mc.player.removeStatusEffect(StatusEffects.BLINDNESS);
                sunBlindness = null;
                shadeSinceMs = -1;
            }
        }
    }

    /** Снять нашу слепоту (чужой эффект слепоты не трогаем). */
    private static void clearSunBlindness(PlayerEntity player) {
        if (sunBlindness != null && player != null
                && player.getStatusEffect(StatusEffects.BLINDNESS) == sunBlindness) {
            player.removeStatusEffect(StatusEffects.BLINDNESS);
        }
        sunBlindness = null;
        shadeSinceMs = -1;
    }

    private static boolean isInDirectSunlight(MinecraftClient mc) {
        if (mc.world.getRegistryKey() != World.OVERWORLD) {
            return false;
        }
        // Ночь и сумерки не считаются: лунный свет глаза не жжёт.
        long timeOfDay = mc.world.getTimeOfDay() % 24000L;
        if (timeOfDay < 0) {
            timeOfDay += 24000L;
        }
        return timeOfDay < 12000L && mc.world.isSkyVisible(mc.player.getBlockPos());
    }

    public static boolean isOutOfBody() {
        return outOfBody;
    }

    /** Позиция свободной камеры для текущего кадра. */
    public static Vec3d getFreecamPos(float tickDelta) {
        if (!outOfBody) {
            return null;
        }
        if (returning) {
            if (returnFrom == null || returnTo == null) {
                return null;
            }
            return returnFrom.lerp(returnTo, easeIn(returnProgress()));
        }
        if (freecamFrom == null || freecamTo == null) {
            return null;
        }
        return freecamFrom.lerp(freecamTo, tickDelta);
    }

    public static float getFreecamYaw() {
        if (returning && returnFrom != null) {
            float eased = easeIn(returnProgress());
            return MathHelper.wrapDegrees(
                    returnStartYaw + MathHelper.wrapDegrees(bodyYaw - returnStartYaw) * eased);
        }
        return cameraYaw;
    }

    public static float getFreecamPitch() {
        if (returning && returnFrom != null) {
            return MathHelper.lerp(easeIn(returnProgress()), returnStartPitch, bodyPitch);
        }
        return cameraPitch;
    }

    /** Насколько сильно сейчас видна виньетка (0..1). */
    public static float getVignetteStrength() {
        float strength = echoVignetteStrength();
        if (outOfBody) {
            float bodyStrength;
            if (returning) {
                bodyStrength = 1.0f - easeIn(returnProgress());
            } else {
                long now = System.currentTimeMillis();
                if (ejectUntilMs > 0 && now < ejectUntilMs && OUT_OF_BODY_EJECT_MS > 0) {
                    // Плавно проявляем виньетку во время выталкивания.
                    bodyStrength = MathHelper.clamp(
                            (now - ejectStartMs) / (float) OUT_OF_BODY_EJECT_MS, 0.0f, 1.0f);
                } else {
                    bodyStrength = 1.0f;
                }
            }
            strength = Math.max(strength, bodyStrength);
        }
        return strength;
    }

    /** Виньетка после эхолокации: плавное появление и затухание. */
    private static float echoVignetteStrength() {
        if (echoVignetteAt <= 0 || ECHO_VIGNETTE_MS <= 0) {
            return 0.0f;
        }
        long elapsed = System.currentTimeMillis() - echoVignetteAt;
        if (elapsed < 0) {
            return 0.0f;
        }
        if (elapsed >= ECHO_VIGNETTE_MS) {
            echoVignetteAt = 0;
            return 0.0f;
        }
        if (ECHO_VIGNETTE_FADE_MS <= 0) {
            return 1.0f;
        }
        float fadeIn = MathHelper.clamp(elapsed / (float) ECHO_VIGNETTE_FADE_MS, 0.0f, 1.0f);
        long fadeStart = ECHO_VIGNETTE_MS - ECHO_VIGNETTE_FADE_MS;
        float fadeOut = elapsed <= fadeStart
                ? 1.0f
                : MathHelper.clamp((ECHO_VIGNETTE_MS - elapsed) / (float) ECHO_VIGNETTE_FADE_MS, 0.0f, 1.0f);
        return Math.min(fadeIn, fadeOut);
    }

    /** Прогресс обратной анимации 0..1 по реальному времени. */
    private static float returnProgress() {
        if (OUT_OF_BODY_RETURN_MS <= 0) {
            return 1.0f;
        }
        return MathHelper.clamp(
                (System.currentTimeMillis() - returnStartMs) / (float) OUT_OF_BODY_RETURN_MS, 0.0f, 1.0f);
    }

    /** Ускорение к телу: медленный старт и быстрое «втягивание». */
    private static float easeIn(float t) {
        return t * t;
    }

    /**
     * Мышь крутит обычного игрока, поэтому забираем дельту его поворота в камеру,
     * а тело возвращаем в исходную ориентацию.
     */
    public static void syncCameraRotation() {
        if (!outOfBody) {
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) {
            return;
        }
        if (!returning) {
            float playerYaw = mc.player.getYaw();
            float playerPitch = mc.player.getPitch();
            cameraYaw = MathHelper.wrapDegrees(cameraYaw + MathHelper.wrapDegrees(playerYaw - lastPlayerYaw));
            cameraPitch = MathHelper.clamp(cameraPitch + (playerPitch - lastPlayerPitch), -90.0f, 90.0f);
            lastPlayerYaw = bodyYaw;
            lastPlayerPitch = bodyPitch;
        }

        mc.player.setYaw(bodyYaw);
        mc.player.setPitch(bodyPitch);
        mc.player.prevYaw = bodyYaw;
        mc.player.prevPitch = bodyPitch;
        mc.player.headYaw = bodyYaw;
        mc.player.prevHeadYaw = bodyYaw;
        mc.player.bodyYaw = bodyYaw;
        mc.player.prevBodyYaw = bodyYaw;
    }

    private static void toggleOutOfBody(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) {
            return;
        }
        if (outOfBody) {
            if (returning) {
                // Повторное нажатие во время втягивания завершает его сразу.
                finishOutOfBody(mc);
            } else {
                startReturning(mc, System.currentTimeMillis());
            }
            return;
        }
        if (mc.currentScreen != null || !mc.player.isAlive()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now < outOfBodyReadyAt) {
            long left = (outOfBodyReadyAt - now + 999) / 1000;
            mc.player.sendMessage(Text.literal("Выход из тела: перезарядка " + left + " с"), true);
            return;
        }
        startOutOfBody(mc, now);
    }

    private static void startOutOfBody(MinecraftClient mc, long now) {
        savedPerspective = mc.options.getPerspective();
        mc.options.setPerspective(Perspective.THIRD_PERSON_BACK);

        Vec3d eye = mc.player.getEyePos();
        freecamFrom = eye;
        freecamTo = eye;
        freecamVel = Vec3d.ZERO;
        cameraYaw = bodyYaw = mc.player.getYaw();
        cameraPitch = bodyPitch = mc.player.getPitch();
        lastPlayerYaw = bodyYaw;
        lastPlayerPitch = bodyPitch;
        outOfBody = true;
        outOfBodyPlayer = mc.player;
        outOfBodyEndsAt = now + OUT_OF_BODY_MS;

        // Камера стартует в глазах и за 0.6 с «выталкивается» назад из тела.
        double yawRad = Math.toRadians(bodyYaw);
        Vec3d backward = new Vec3d(Math.sin(yawRad), 0.0, -Math.cos(yawRad));
        ejectFrom = eye;
        ejectTo = eye.add(backward.multiply(OUT_OF_BODY_EJECT_DISTANCE))
                .add(0.0, OUT_OF_BODY_EJECT_RISE, 0.0);
        ejectStartMs = now;
        ejectUntilMs = now + OUT_OF_BODY_EJECT_MS;

        mc.player.setSprinting(false);
        playBodySound(mc, 0.8f);
        mc.player.sendMessage(Text.literal("Выход из тела: " + (OUT_OF_BODY_MS / 1000) + " с"), true);
    }

    /** Начать плавное втягивание камеры обратно в тело. */
    private static void startReturning(MinecraftClient mc, long now) {
        if (returning || !outOfBody) {
            return;
        }
        returning = true;
        returnStartMs = now;
        freecamVel = Vec3d.ZERO;
        returnFrom = freecamTo != null ? freecamTo : mc.player.getEyePos();
        returnTo = mc.player.getEyePos();
        returnStartYaw = cameraYaw;
        returnStartPitch = cameraPitch;
        // Если ещё шло выталкивание, обратная анимация его отменяет.
        ejectUntilMs = 0;
        playBodySound(mc, 1.2f);
    }

    /** Завершить выход из тела (после анимации или принудительно). */
    private static void finishOutOfBody(MinecraftClient mc) {
        if (!outOfBody) {
            return;
        }
        outOfBody = false;
        returning = false;
        outOfBodyPlayer = null;
        freecamFrom = null;
        freecamTo = null;
        freecamVel = Vec3d.ZERO;
        ejectUntilMs = 0;
        ejectFrom = null;
        ejectTo = null;
        returnFrom = null;
        returnTo = null;
        // Перезарядка начинается с момента возвращения в тело.
        outOfBodyReadyAt = System.currentTimeMillis() + OUT_OF_BODY_COOLDOWN_MS;
        mc.options.setPerspective(savedPerspective);
        if (mc.player != null) {
            // Возвращаемся в тело, глядя туда же, куда смотрели при выходе.
            mc.player.setYaw(bodyYaw);
            mc.player.setPitch(bodyPitch);
            mc.player.prevYaw = bodyYaw;
            mc.player.prevPitch = bodyPitch;
            mc.player.sendMessage(Text.literal("Возвращение в тело"), true);
        }
    }

    /** Звук скалк-сенсора: используется при выходе и возврате. */
    private static void playBodySound(MinecraftClient mc, float pitch) {
        mc.getSoundManager().play(
                PositionedSoundInstance.master(SoundEvents.BLOCK_SCULK_SENSOR_CLICKING, pitch, 1.0f));
    }

    private static void tickOutOfBody(MinecraftClient mc) {
        if (!outOfBody) {
            return;
        }
        if (mc.player == null || mc.world == null || !mc.player.isAlive()
                || mc.player != outOfBodyPlayer) {
            // Смерть/смена мира/выход — без анимации.
            finishOutOfBody(mc);
            return;
        }
        long now = System.currentTimeMillis();

        // Тело должно оставаться видимым, поэтому держим вид от третьего лица.
        if (mc.options.getPerspective() != Perspective.THIRD_PERSON_BACK) {
            mc.options.setPerspective(Perspective.THIRD_PERSON_BACK);
        }

        // Фаза втягивания камеры обратно в тело.
        if (returning) {
            if (returnProgress() >= 1.0f) {
                finishOutOfBody(mc);
            }
            return;
        }

        if (now >= outOfBodyEndsAt) {
            startReturning(mc, now);
            return;
        }
        if (freecamTo == null) {
            freecamFrom = freecamTo = mc.player.getEyePos();
        }

        // Фаза выталкивания камеры из тела: управление временно игнорируется.
        if (now < ejectUntilMs) {
            float t = MathHelper.clamp((now - ejectStartMs) / (float) OUT_OF_BODY_EJECT_MS, 0.0f, 1.0f);
            // Резкий старт и мягкое торможение — эффект «выталкивания».
            float eased = 1.0f - (1.0f - t) * (1.0f - t);
            freecamFrom = freecamTo;
            freecamTo = ejectFrom.lerp(ejectTo, eased);
            return;
        }
        if (ejectUntilMs != 0) {
            ejectUntilMs = 0;
        }

        double forward = (mc.options.forwardKey.isPressed() ? 1.0 : 0.0)
                - (mc.options.backKey.isPressed() ? 1.0 : 0.0);
        double strafe = (mc.options.rightKey.isPressed() ? 1.0 : 0.0)
                - (mc.options.leftKey.isPressed() ? 1.0 : 0.0);
        double vertical = (mc.options.jumpKey.isPressed() ? 1.0 : 0.0)
                - (mc.options.sneakKey.isPressed() ? 1.0 : 0.0);

        // Желаемое направление движения по текущему взгляду.
        Vec3d input = Vec3d.ZERO;
        if (forward != 0.0 || strafe != 0.0 || vertical != 0.0) {
            double yaw = Math.toRadians(cameraYaw);
            Vec3d look = Vec3d.fromPolar(cameraPitch, cameraYaw);
            double rightX = -Math.cos(yaw);
            double rightZ = -Math.sin(yaw);
            input = new Vec3d(
                    look.x * forward + rightX * strafe,
                    look.y * forward + vertical,
                    look.z * forward + rightZ * strafe);
            if (input.lengthSquared() > 1.0) {
                input = input.normalize();
            }
        }

        // Плавно подтягиваем скорость к желаемой — мягкий разгон и торможение.
        Vec3d targetVelocity = input.multiply(OUT_OF_BODY_SPEED);
        freecamVel = freecamVel.add(targetVelocity.subtract(freecamVel).multiply(OUT_OF_BODY_ACCEL));
        if (freecamVel.lengthSquared() < 1.0E-7) {
            freecamVel = Vec3d.ZERO;
        }
        Vec3d next = freecamTo.add(freecamVel);

        // Даже если тело сдвинулось (сервер/гравитация), камера не должна отлетать дальше лимита.
        Vec3d bodyCenter = mc.player.getBoundingBox().getCenter();
        Vec3d offset = next.subtract(bodyCenter);
        double maxDistanceSq = OUT_OF_BODY_RANGE * OUT_OF_BODY_RANGE;
        if (offset.lengthSquared() > maxDistanceSq) {
            next = bodyCenter.add(offset.normalize().multiply(OUT_OF_BODY_RANGE));
        }

        // Сдвигаем окно интерполяции каждый тик, иначе камера будет дёргаться.
        freecamFrom = freecamTo;
        freecamTo = next;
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
        echoVignetteAt = now;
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
        if (best != null) {
            LAST_SOUND.put(best.getId(), System.currentTimeMillis());
            spawnSoundPulse(mc, best);
        }
    }

    /** Запускает звуковую частицу от сущности к игроку и клик скалк-сенсора. */
    private static void spawnSoundPulse(MinecraftClient mc, LivingEntity entity) {
        if (!active || mc.player == null || mc.world == null) return;
        long now = System.currentTimeMillis();
        Long last = LAST_SOUND_PULSE.get(entity.getId());
        if (last != null && now - last < SOUND_PULSE_INTERVAL_MS) return;
        LAST_SOUND_PULSE.put(entity.getId(), now);

        SOUND_PULSES.add(new SoundPulse(entity.getEyePos(), now));

        if (now - lastSensorSoundAt >= SENSOR_SOUND_COOLDOWN_MS) {
            lastSensorSoundAt = now;
            float pitch = 1.45f + (float) (Math.random() * 0.35);
            mc.getSoundManager().play(PositionedSoundInstance.master(
                    SoundEvents.BLOCK_SCULK_SENSOR_CLICKING, pitch, 0.55f));
        }
    }

    /** Двигает «звуковые» частицы к игроку и убирает отработавшие. */
    private static void tickSoundPulses(MinecraftClient mc) {
        if (!active || mc.player == null || mc.world == null) {
            SOUND_PULSES.clear();
            return;
        }
        long now = System.currentTimeMillis();
        Vec3d target = mc.player.getEyePos();
        if (mc.gameRenderer != null && mc.gameRenderer.getCamera() != null) {
            target = mc.gameRenderer.getCamera().getPos();
        }

        Iterator<SoundPulse> it = SOUND_PULSES.iterator();
        while (it.hasNext()) {
            SoundPulse pulse = it.next();
            float t = (now - pulse.startMs) / (float) SOUND_PULSE_MS;
            if (t >= 1.0f) {
                it.remove();
                continue;
            }
            if (t < 0.0f) continue;
            spawnPulseParticle(mc.world, pulse, target, t);
            if (t > 0.05f) {
                spawnPulseParticle(mc.world, pulse, target, t - 0.05f);
            }
        }

        if (LAST_SOUND_PULSE.size() > 64) {
            LAST_SOUND_PULSE.entrySet().removeIf(entry -> now - entry.getValue() > 5000);
        }
    }

    /** Одна точка следа: от точки старта к текущей камере с лёгкой дугой. */
    private static void spawnPulseParticle(ClientWorld world, SoundPulse pulse, Vec3d target, float t) {
        float clamped = MathHelper.clamp(t, 0.0f, 1.0f);
        Vec3d pos = pulse.from.lerp(target, clamped);
        double arc = Math.sin(clamped * Math.PI) * 0.25;
        double jitter = 0.04;
        world.addParticle(ParticleTypes.SCULK_SOUL,
                pos.x + (Math.random() - 0.5) * jitter,
                pos.y + arc + (Math.random() - 0.5) * jitter,
                pos.z + (Math.random() - 0.5) * jitter,
                0.0, 0.0, 0.0);
    }

    public static boolean shouldGlow(Entity e) {
        if (outOfBody && e == MinecraftClient.getInstance().player) return true;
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

    /** Шумная сущность: рисуем её полупрозрачной, а не только контуром. */
    public static boolean ghostEntity(Entity e) {
        return hideEntity(e) && shouldGlow(e);
    }

    public static int colorFor(Entity e) {
        if (outOfBody && e == MinecraftClient.getInstance().player) return OUT_OF_BODY_COLOR;
        if (e instanceof PlayerEntity) return 0x40D0FF;
        if (e instanceof Monster) return 0xFF4040;
        return 0x60FF80;
    }
} 
