package com.example.sculkvision;

import com.example.sculkvision.mixin.GameRendererAccessor;
import com.example.sculkvision.mixin.PostEffectProcessorAccessor;
import com.example.sculkvision.mixin.ScreenAccessor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.PostEffectPass;
import net.minecraft.client.gl.PostEffectProcessor;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class SculkVisionClient implements ClientModInitializer {
    public static final double RANGE = 40;

    /** Сколько держится виньетка после эхолокации. */
    public static final long ECHO_VIGNETTE_MS = 2500;
    /** Длительность появления и затухания виньетки эхолокации. */
    public static final long ECHO_VIGNETTE_FADE_MS = 450;

    /** Как часто активный сонар сам испускает волну от игрока. */
    public static final long SONAR_PING_MS = 1500;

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
    private static KeyBinding menuKey;
    private static long echoReadyAt = 0;
    private static long echoVignetteAt = 0;
    /** Способность «Сонар»: до какого момента она работает. */
    private static long sonarActiveUntil = 0;
    /** Когда сонар снова будет готов (отсчитывается от конца работы). */
    private static long sonarReadyAt = 0;
    /** Следующий автоматический «пинг» во время сонара. */
    private static long sonarNextPingAt = 0;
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
    /** Прошлые позиции существ: по ним ловим шаги и прыжки без звуковых пакетов. */
    private static final Map<Integer, Vec3d> LAST_POS = new HashMap<>();
    private static final Map<Integer, Boolean> LAST_ON_GROUND = new HashMap<>();
    private static ClientWorld lastNoiseWorld = null;
    /** Сущность, для которой ваниль прямо сейчас запрашивает цвет контура. */
    private static Entity outlineEntity = null;
    /** Контур, который нужно нарисовать уже после шейдера. */
    private static WorldRenderer deferredOutlines = null;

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
        menuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.sculkvision.menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, "category.sculkvision"));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            Entity cam = mc.getCameraEntity();
            if (cam != lastCamera) {
                lastCamera = cam;
                if (active && cam != null) loadShader(mc);
            }
            while (toggleKey.wasPressed()) {
                setActive(mc, !active);
                if (mc.player != null) {
                    mc.player.sendMessage(Text.literal("Скалк зрение: " + (active ? "ВКЛ" : "ВЫКЛ")), true);
                }
            }
            while (echoKey.wasPressed()) {
                // Shift+R — способность «Сонар», обычный R — эхолокация.
                if (Screen.hasShiftDown()) {
                    activateSonar(mc);
                } else {
                    doEcho(mc);
                }
            }
            while (bodyKey.wasPressed()) {
                toggleOutOfBody(mc);
            }
            while (menuKey.wasPressed()) {
                if (mc.currentScreen == null) {
                    mc.setScreen(new SculkVisionConfigScreen(null));
                }
            }
            tickOutOfBody(mc);
            tickSunlight(mc);
            tickSonar(mc);
            tickEntityNoise(mc);
            applyBlindnessShader(mc);
        });

        // Кнопка настроек в меню паузы (ESC).
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (!(screen instanceof GameMenuScreen)) {
                return;
            }
            ButtonWidget button = ButtonWidget.builder(Text.literal("Sculk Vision: настройки"),
                            b -> client.setScreen(new SculkVisionConfigScreen(screen)))
                    .position(6, scaledHeight - 26)
                    .width(140)
                    .build();
            addWidget(screen, button);
        });

        HudRenderCallback.EVENT.register((context, tickDelta) -> {
            renderOutOfBodyVignette(context);
            renderSonarIndicator(context);
            SonarWaves.render(context);
        });

        // Матрицы кадра нужны, чтобы спроецировать грани комнаты на экран.
        WorldRenderEvents.AFTER_TRANSLUCENT.register(SonarWaves::capture);
        // Запасной хук: AFTER_TRANSLUCENT не срабатывает, если кадр без частиц.
        WorldRenderEvents.LAST.register(SonarWaves::capture);
    }

    /** Добавляет виджет в чужой экран: addDrawableChild в 1.20.1 protected. */
    private static void addWidget(Screen screen, ButtonWidget widget) {
        ScreenAccessor accessor = (ScreenAccessor) screen;
        accessor.sculkvision$getChildren().add(widget);
        accessor.sculkvision$getDrawables().add(widget);
        accessor.sculkvision$getSelectables().add(widget);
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
        if (!active || !SculkVisionSettings.blindnessEnabled || mc.player == null || mc.world == null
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

        long exposureNeeded = SculkVisionSettings.sunExposureMs();
        boolean inSun = isInDirectSunlight(mc);
        if (inSun) {
            sunExposureMs = Math.min(exposureNeeded, sunExposureMs + delta);
            shadeSinceMs = -1;
        } else {
            long decay = (long) (delta * (exposureNeeded / (double) SUN_RECOVERY_MS));
            sunExposureMs = Math.max(0, sunExposureMs - decay);
        }

        StatusEffectInstance current = mc.player.getStatusEffect(StatusEffects.BLINDNESS);
        if (current != sunBlindness) {
            // Эффект сняли или заменили (например, сервер) — больше не управляем им.
            sunBlindness = null;
            shadeSinceMs = -1;
        }

        int amplifier = MathHelper.clamp(SculkVisionSettings.blindnessStrength,
                SculkVisionSettings.MIN_BLINDNESS, SculkVisionSettings.MAX_BLINDNESS) - 1;
        if (inSun && sunExposureMs >= exposureNeeded) {
            if (current == null) {
                sunBlindness = new StatusEffectInstance(
                        StatusEffects.BLINDNESS, SUN_BLINDNESS_TICKS, amplifier, false, false, true);
                mc.player.addStatusEffect(sunBlindness);
            } else if (current == sunBlindness && current.getAmplifier() != amplifier) {
                // Силу слепоты поменяли в меню — перевыдаём эффект с новым уровнем.
                mc.player.removeStatusEffect(StatusEffects.BLINDNESS);
                sunBlindness = new StatusEffectInstance(
                        StatusEffects.BLINDNESS, SUN_BLINDNESS_TICKS, amplifier, false, false, true);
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

    /** Переключить скалк-зрение (клавиша V и меню настроек). */
    public static void setActive(MinecraftClient mc, boolean value) {
        active = value;
        SculkVisionSettings.shaderEnabled = value;
        if (active) {
            loadShader(mc);
        } else if (mc.gameRenderer != null) {
            mc.gameRenderer.disablePostProcessor();
            if (mc.player != null) {
                clearSunBlindness(mc.player);
            }
        }
        saveConfig();
    }

    /** Применить настройки, которым нужен немедленный эффект (например, после «Сбросить»). */
    public static void applySettings(MinecraftClient mc) {
        if (active != SculkVisionSettings.shaderEnabled) {
            setActive(mc, SculkVisionSettings.shaderEnabled);
        } else {
            saveConfig();
        }
        applyBlindnessSetting(mc);
    }

    /** Выключение слепоты сразу снимает уже выданный мод эффект. */
    public static void applyBlindnessSetting(MinecraftClient mc) {
        if (!SculkVisionSettings.blindnessEnabled) {
            clearSunBlindness(mc.player);
            sunPlayer = null;
            sunExposureMs = 0;
            lastSunTick = -1;
        }
        SculkVisionSettings.save();
    }

    /** Прозрачность модели шумящего существа (0..1), затухает вместе с подсветкой. */
    public static float ghostAlpha(LivingEntity e) {
        return SculkVisionSettings.ghostAlpha() * glowStrength(e);
    }

    /** Передаёт силу слепоты в шейдер: чем сильнее слепота, тем глуше картинка. */
    private static void applyBlindnessShader(MinecraftClient mc) {
        if (mc.gameRenderer == null) {
            return;
        }
        PostEffectProcessor processor = mc.gameRenderer.getPostProcessor();
        if (processor == null) {
            return;
        }
        float value = 0.0f;
        if (sunBlindness != null) {
            int strength = MathHelper.clamp(SculkVisionSettings.blindnessStrength,
                    SculkVisionSettings.MIN_BLINDNESS, SculkVisionSettings.MAX_BLINDNESS);
            value = (strength - 1) / (float) (SculkVisionSettings.MAX_BLINDNESS - 1);
        }
        for (PostEffectPass pass : ((PostEffectProcessorAccessor) processor).sculkvision$getPasses()) {
            pass.getProgram().getUniformByNameOrDummy("Blindness").set(value);
        }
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
        outOfBodyEndsAt = now + SculkVisionSettings.outOfBodyMs();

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
        mc.player.sendMessage(Text.literal("Выход из тела: "
                + SculkVisionSettings.outOfBodySeconds + " с"), true);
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
        outOfBodyReadyAt = System.currentTimeMillis() + SculkVisionSettings.outOfBodyCooldownMs();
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

    private static void loadConfig() {
        SculkVisionSettings.load();
        active = SculkVisionSettings.shaderEnabled;
    }

    private static void saveConfig() {
        SculkVisionSettings.shaderEnabled = active;
        SculkVisionSettings.save();
    }

    private static void doEcho(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) return;
        if (isSonarActive()) {
            mc.player.sendMessage(Text.literal("Эхо недоступно во время сонара"), true);
            return;
        }
        long now = System.currentTimeMillis();
        if (now < echoReadyAt) {
            long left = (echoReadyAt - now + 999) / 1000;
            mc.player.sendMessage(Text.literal("Эхолокация: перезарядка " + left + " с"), true);
            return;
        }
        echoReadyAt = now + SculkVisionSettings.echoCooldownMs();
        echoVignetteAt = now;
        mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_SCULK_SENSOR_CLICKING, 0.8f, 1.0f));
        // Эхо — тоже звук: от игрока расходится волна и проявляет округу.
        SonarWaves.emit(mc.world, mc.player.getX(), mc.player.getY(), mc.player.getZ(), true);

        double echoRange = SculkVisionSettings.echoRange;
        Box box = mc.player.getBoundingBox().expand(echoRange);
        List<Vec3d> points = new ArrayList<>();
        for (LivingEntity e : mc.world.getEntitiesByClass(LivingEntity.class, box, en -> en != mc.player)) {
            if (e.squaredDistanceTo(mc.player) <= echoRange * echoRange) {
                ECHO.put(e.getId(), now);
                points.add(e.getPos().add(0.0, 0.1, 0.0));
            }
        }
        // Один залп на нажатие: волны расходятся от каждого найденного существа.
        points.sort(Comparator.comparingDouble((Vec3d p) -> mc.player.squaredDistanceTo(p)));
        SonarWaves.emitBurst(mc.world, points);
        mc.player.sendMessage(Text.literal("Эхолокация!"), true);
    }

    /** Идёт ли сейчас способность «Сонар». */
    public static boolean isSonarActive() {
        return SculkVisionSettings.sonarEnabled && System.currentTimeMillis() < sonarActiveUntil;
    }

    /** Shift+R: включить сонар, если он готов. */
    private static void activateSonar(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) return;
        if (!SculkVisionSettings.sonarEnabled) {
            mc.player.sendMessage(Text.literal("Волны звука выключены в настройках"), true);
            return;
        }
        long now = System.currentTimeMillis();
        if (now < sonarActiveUntil) {
            long left = (sonarActiveUntil - now + 999) / 1000;
            mc.player.sendMessage(Text.literal("Сонар уже работает: " + left + " с"), true);
            return;
        }
        if (now < sonarReadyAt) {
            long left = (sonarReadyAt - now + 999) / 1000;
            mc.player.sendMessage(Text.literal("Сонар: перезарядка " + left + " с"), true);
            return;
        }
        sonarActiveUntil = now + SculkVisionSettings.sonarDurationMs();
        // Перезарядка начинается после окончания работы способности.
        sonarReadyAt = sonarActiveUntil + SculkVisionSettings.sonarCooldownMs();
        sonarNextPingAt = now + SONAR_PING_MS;
        mc.getSoundManager().play(PositionedSoundInstance.master(
                SoundEvents.BLOCK_SCULK_SENSOR_CLICKING, 0.7f, 0.55f));
        SonarWaves.emit(mc.world, mc.player.getX(), mc.player.getY() + 0.1, mc.player.getZ(), true);
        mc.player.sendMessage(Text.literal("Сонар включён на "
                + SculkVisionSettings.sonarDurationSeconds + " с"), true);
    }

    /** Пока сонар активен, он сам «пингует» игрока, даже если вокруг тихо. */
    private static void tickSonar(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) {
            sonarActiveUntil = 0;
            sonarReadyAt = 0;
            sonarNextPingAt = 0;
            return;
        }
        long now = System.currentTimeMillis();
        if (now >= sonarActiveUntil || now < sonarNextPingAt) {
            return;
        }
        sonarNextPingAt = now + SONAR_PING_MS;
        SonarWaves.emit(mc.world, mc.player.getX(), mc.player.getY() + 0.1, mc.player.getZ(), true);
    }

    /**
     * Клиентское «слышание» движения: шаги чужих игроков и прыжки существ.
     * Считается по дельте позиции, поэтому не зависит от того, дошёл ли звук с сервера.
     */
    private static void tickEntityNoise(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) {
            clearNoiseTracks();
            return;
        }
        if (mc.world != lastNoiseWorld) {
            clearNoiseTracks();
            lastNoiseWorld = mc.world;
        }
        // Новые источники шума нужны только когда скалк-чувство включено.
        if (!active && !isSonarActive()) {
            clearNoiseTracks();
            return;
        }

        long now = System.currentTimeMillis();
        Box area = mc.player.getBoundingBox().expand(RANGE);
        Set<Integer> seen = new HashSet<>();
        for (LivingEntity e : mc.world.getEntitiesByClass(LivingEntity.class, area,
                en -> en != mc.player && en.isAlive())) {
            int id = e.getId();
            seen.add(id);
            Vec3d pos = e.getPos();
            Vec3d prev = LAST_POS.put(id, pos);
            boolean onGround = e.isOnGround();
            Boolean wasOnGround = LAST_ON_GROUND.put(id, onGround);
            if (prev == null) {
                continue;
            }

            double dx = pos.x - prev.x;
            double dy = pos.y - prev.y;
            double dz = pos.z - prev.z;
            boolean noisy = false;

            if (e instanceof PlayerEntity && !e.isSneaking()) {
                double horizontal = Math.sqrt(dx * dx + dz * dz);
                // Обычный шаг или бег. Телепорты и рывки шагами не считаем.
                if (horizontal > 0.045 && horizontal < 1.5) {
                    noisy = true;
                }
            }
            // Прыжок: только что оторвались от земли и движемся вверх.
            if (!noisy && !onGround && Boolean.TRUE.equals(wasOnGround)
                    && dy > 0.12 && dy < 1.6) {
                noisy = true;
            }

            if (noisy) {
                LAST_SOUND.put(id, now);
                SonarWaves.emit(mc.world, pos.x, pos.y, pos.z, false);
            }
        }
        LAST_POS.keySet().retainAll(seen);
        LAST_ON_GROUND.keySet().retainAll(seen);
    }

    private static void clearNoiseTracks() {
        LAST_POS.clear();
        LAST_ON_GROUND.clear();
        lastNoiseWorld = null;
    }

    /** Цифры у хотбара: остаток работы сонара или его перезарядка. */
    private static void renderSonarIndicator(DrawContext context) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.options.hudHidden) return;
        long now = System.currentTimeMillis();
        String text;
        int color;
        if (now < sonarActiveUntil) {
            long left = (sonarActiveUntil - now + 999) / 1000;
            text = "СОНАР " + left + " с";
            color = 0xFF5DE8D0;
        } else if (SculkVisionSettings.sonarEnabled && now < sonarReadyAt) {
            long left = (sonarReadyAt - now + 999) / 1000;
            text = "СОНАР " + left + " с";
            color = 0xFF9A9A9A;
        } else {
            return;
        }
        int width = mc.getWindow().getScaledWidth();
        int height = mc.getWindow().getScaledHeight();
        int x = Math.min(width / 2 + 96, width - mc.textRenderer.getWidth(text) - 2);
        int y = height - 16;
        context.drawTextWithShadow(mc.textRenderer, Text.literal(text), x, y, color);
    }

    public static void onSound(ClientWorld world, double x, double y, double z, SoundCategory cat) {
        if (cat == SoundCategory.BLOCKS) {
            PlayerEntity source = BlockActions.handle(world, x, y, z, LAST_SOUND);
            if (source != null) {
                SonarWaves.emit(world, x, y, z, false);
            }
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
            // Волна расходится от источника звука и проявляет комнату за стеной.
            SonarWaves.emit(world, x, y, z, false);
        }
    }

    /** Запомнить сущность, для которой рисуется контур (вызывается из EntityMixin). */
    public static void noteOutlineEntity(Entity e) {
        outlineEntity = e;
    }

    /** Нужно ли придержать ванильный контур до конца нашего шейдера. */
    public static boolean shouldDeferEntityOutlines() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return active && mc.gameRenderer != null && mc.gameRenderer.getPostProcessor() != null;
    }

    public static void deferEntityOutlines(WorldRenderer renderer) {
        deferredOutlines = renderer;
    }

    /** Нарисовать контур поверх уже обработанной шейдером картинки. */
    public static void drawDeferredEntityOutlines() {
        WorldRenderer renderer = deferredOutlines;
        deferredOutlines = null;
        if (renderer == null) {
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.getFramebuffer() != null) {
            mc.getFramebuffer().beginWrite(false);
        }
        renderer.drawEntityOutlinesFramebuffer();
    }

    /**
     * Альфа ванильного контура: 255, пока подсветка полная, и плавно к нулю
     * вместе с затуханием. Чужой контур (например, от зелья) не трогаем.
     */
    public static int outlineAlpha(int alpha) {
        Entity e = outlineEntity;
        float result = alpha;
        // Пока шейдер включён, контур рисуется после него и не глохнет от слепоты сам.
        if (active) {
            result *= blindnessOutlineFactor();
        }
        if (e != null && e.isAlive()) {
            float strength = glowStrength(e);
            if (strength > 0.0f && strength < 1.0f) {
                result *= strength;
            }
        }
        return Math.round(result);
    }

    /** Та же потеря яркости, что шейдер применяет к контурам при слепоте. */
    private static float blindnessOutlineFactor() {
        if (sunBlindness == null) {
            return 1.0f;
        }
        int strength = MathHelper.clamp(SculkVisionSettings.blindnessStrength,
                SculkVisionSettings.MIN_BLINDNESS, SculkVisionSettings.MAX_BLINDNESS);
        float value = (strength - 1) / (float) (SculkVisionSettings.MAX_BLINDNESS - 1);
        return 1.0f - value * 0.70f;
    }

    /**
     * Сила подсветки от 0 до 1: сразу после шума — 1, затем плавно гаснет.
     * Возвращает 0, если существо сейчас не шумит.
     */
    public static float glowStrength(Entity e) {
        if (outOfBody && e == MinecraftClient.getInstance().player) return 1.0f;
        if (!e.isAlive()) return 0.0f;
        float strength = 0.0f;
        long now = System.currentTimeMillis();

        // Эхо держится дольше и гаснет только в самом конце.
        Long echo = ECHO.get(e.getId());
        if (echo != null) {
            long total = SculkVisionSettings.echoGlowMs();
            long age = now - echo;
            if (total <= 0 || age > total) {
                ECHO.remove(e.getId());
            } else {
                long fade = Math.min(SculkVisionSettings.glowMs, total);
                if (fade <= 0 || age <= total - fade) {
                    strength = 1.0f;
                } else {
                    strength = MathHelper.clamp((total - age) / (float) fade, 0.0f, 1.0f);
                }
            }
        }

        Long t = LAST_SOUND.get(e.getId());
        if (t != null) {
            long glow = SculkVisionSettings.glowMs;
            long age = now - t;
            if (glow <= 0 || age > glow) {
                LAST_SOUND.remove(e.getId());
            } else if (!e.isSneaking()) {
                strength = Math.max(strength,
                        MathHelper.clamp(1.0f - age / (float) glow, 0.0f, 1.0f));
            }
        }
        return strength;
    }

    public static boolean shouldGlow(Entity e) {
        // 2% — уже практически не видно, контур можно гасить.
        return glowStrength(e) > 0.02f;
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
