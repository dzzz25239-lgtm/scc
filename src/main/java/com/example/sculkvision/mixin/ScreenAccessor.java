package com.example.sculkvision.mixin;

import net.minecraft.client.gui.Drawable;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.Selectable;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/**
 * Доступ к спискам виджетов экрана. Нужен, чтобы добавить кнопку в чужой экран
 * (addDrawableChild в 1.20.1 protected).
 */
@Mixin(Screen.class)
public interface ScreenAccessor {
    @Accessor("children")
    List<Element> sculkvision$getChildren();

    @Accessor("drawables")
    List<Drawable> sculkvision$getDrawables();

    @Accessor("selectables")
    List<Selectable> sculkvision$getSelectables();
}
