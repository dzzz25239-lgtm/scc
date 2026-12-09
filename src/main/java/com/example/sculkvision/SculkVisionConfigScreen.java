package com.example.sculkvision;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Меню настроек мода: поведение, время способностей и сила слепоты.
 * Открывается клавишей K или кнопкой в меню паузы.
 */
public class SculkVisionConfigScreen extends Screen {
    private final Screen parent;

    public SculkVisionConfigScreen(Screen parent) {
        super(Text.literal("Sculk Vision (тест)"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int columnWidth = Math.max(140, Math.min(200, this.width / 2 - 12));
        int left = this.width / 2 - columnWidth - 4;
        int right = this.width / 2 + 4;
        int y = 28;
        // Девять строк в колонке: подстраиваем высоту, чтобы влезть в экран.
        int row = Math.min(22, Math.max(14, (this.height - 64) / 9));

        // Левая колонка: зрение, слепота, эхо и выход из тела.
        this.addDrawableChild(toggle(left, y, columnWidth, "Скалк-зрение",
                SculkVisionClient.active, value -> SculkVisionClient.setActive(this.client, value)));
        this.addDrawableChild(toggle(left, y + row, columnWidth, "Слепота на солнце",
                SculkVisionSettings.blindnessEnabled, value -> {
                    SculkVisionSettings.blindnessEnabled = value;
                    SculkVisionClient.applyBlindnessSetting(this.client);
                }));
        this.addDrawableChild(new IntSlider(left, y + row * 2, columnWidth, 20, "Сила слепоты",
                SculkVisionSettings.MIN_BLINDNESS, SculkVisionSettings.MAX_BLINDNESS, 1, "",
                SculkVisionSettings.blindnessStrength,
                value -> SculkVisionSettings.blindnessStrength = value));
        this.addDrawableChild(new IntSlider(left, y + row * 3, columnWidth, 20, "Время до слепоты",
                2, 30, 1, " с", SculkVisionSettings.sunExposureSeconds,
                value -> SculkVisionSettings.sunExposureSeconds = value));
        this.addDrawableChild(new IntSlider(left, y + row * 4, columnWidth, 20, "Радиус эхолокации",
                8, 64, 1, "", SculkVisionSettings.echoRange,
                value -> SculkVisionSettings.echoRange = value));
        this.addDrawableChild(new IntSlider(left, y + row * 5, columnWidth, 20, "Подсветка эха",
                1, 10, 1, " с", SculkVisionSettings.echoGlowSeconds,
                value -> SculkVisionSettings.echoGlowSeconds = value));
        this.addDrawableChild(new IntSlider(left, y + row * 6, columnWidth, 20, "Эхо: перезарядка",
                1, 60, 1, " с", SculkVisionSettings.echoCooldownSeconds,
                value -> SculkVisionSettings.echoCooldownSeconds = value));
        this.addDrawableChild(new IntSlider(left, y + row * 7, columnWidth, 20, "Выход из тела",
                5, 60, 1, " с", SculkVisionSettings.outOfBodySeconds,
                value -> SculkVisionSettings.outOfBodySeconds = value));
        this.addDrawableChild(new IntSlider(left, y + row * 8, columnWidth, 20, "Выход: перезарядка",
                0, 120, 5, " с", SculkVisionSettings.outOfBodyCooldownSeconds,
                value -> SculkVisionSettings.outOfBodyCooldownSeconds = value));

        // Правая колонка: внешний вид, волны и способность «Сонар».
        this.addDrawableChild(new IntSlider(right, y, columnWidth, 20, "Свечение звука",
                500, 8000, 250, " мс", SculkVisionSettings.glowMs,
                value -> SculkVisionSettings.glowMs = value));
        this.addDrawableChild(new IntSlider(right, y + row, columnWidth, 20, "Прозрачность призрака",
                10, 100, 5, " %", SculkVisionSettings.ghostAlphaPercent,
                value -> SculkVisionSettings.ghostAlphaPercent = value));
        this.addDrawableChild(toggle(right, y + row * 2, columnWidth, "Волны звука",
                SculkVisionSettings.sonarEnabled, value -> SculkVisionSettings.sonarEnabled = value));
        this.addDrawableChild(new IntSlider(right, y + row * 3, columnWidth, 20, "Радиус волн",
                4, 24, 1, "", SculkVisionSettings.sonarRadius,
                value -> SculkVisionSettings.sonarRadius = value));
        this.addDrawableChild(new IntSlider(right, y + row * 4, columnWidth, 20, "Скорость волн",
                4, 40, 1, " бл/с", SculkVisionSettings.sonarSpeed,
                value -> SculkVisionSettings.sonarSpeed = value));
        this.addDrawableChild(new IntSlider(right, y + row * 5, columnWidth, 20, "Сонар: работает",
                5, 60, 1, " с", SculkVisionSettings.sonarDurationSeconds,
                value -> SculkVisionSettings.sonarDurationSeconds = value));
        this.addDrawableChild(new IntSlider(right, y + row * 6, columnWidth, 20, "Сонар: перезарядка",
                0, 180, 5, " с", SculkVisionSettings.sonarCooldownSeconds,
                value -> SculkVisionSettings.sonarCooldownSeconds = value));

        int footerY = this.height - 28;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Сбросить"), button -> {
            SculkVisionSettings.resetDefaults();
            SculkVisionClient.applySettings(this.client);
            this.client.setScreen(new SculkVisionConfigScreen(this.parent));
        }).position(left, footerY).width(columnWidth).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Готово"), button -> this.close())
                .position(right, footerY).width(columnWidth).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context);
        context.drawCenteredTextWithShadow(this.textRenderer, this.getTitle(), this.width / 2, 12, 0xFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("V — зрение, R — эхо, Shift+R — сонар, G — выход из тела"),
                this.width / 2, this.height - 44, 0xA0A0A0);
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public void close() {
        SculkVisionSettings.save();
        this.client.setScreen(this.parent);
    }

    private ButtonWidget toggle(int x, int y, int width, String label, boolean initial, Consumer<Boolean> onChange) {
        boolean[] state = {initial};
        return ButtonWidget.builder(Text.literal(toggleText(label, initial)), button -> {
            state[0] = !state[0];
            button.setMessage(Text.literal(toggleText(label, state[0])));
            onChange.accept(state[0]);
        }).position(x, y).width(width).build();
    }

    private static String toggleText(String label, boolean value) {
        return label + ": " + (value ? "ВКЛ" : "ВЫКЛ");
    }

    /** Слайдер с целыми значениями и необязательным шагом. */
    private static final class IntSlider extends SliderWidget {
        private final String label;
        private final int min;
        private final int max;
        private final int step;
        private final String suffix;
        private final IntConsumer onChange;

        private IntSlider(int x, int y, int width, int height, String label, int min, int max, int step,
                          String suffix, int initial, IntConsumer onChange) {
            super(x, y, width, height, Text.empty(), initialProgress(initial, min, max));
            this.label = label;
            this.min = min;
            this.max = max;
            this.step = step;
            this.suffix = suffix;
            this.onChange = onChange;
            this.updateMessage();
        }

        private static double initialProgress(int value, int min, int max) {
            return MathHelper.clamp((value - min) / (double) (max - min), 0.0, 1.0);
        }

        private int current() {
            int raw = (int) Math.round(this.min + this.value * (this.max - this.min));
            if (this.step > 1) {
                raw = Math.round(raw / (float) this.step) * this.step;
            }
            return MathHelper.clamp(raw, this.min, this.max);
        }

        @Override
        protected void updateMessage() {
            this.setMessage(Text.literal(this.label + ": " + this.current() + this.suffix));
        }

        @Override
        protected void applyValue() {
            this.onChange.accept(this.current());
        }
    }
}
