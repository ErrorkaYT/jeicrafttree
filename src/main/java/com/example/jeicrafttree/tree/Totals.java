package com.example.jeicrafttree.tree;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Накопители для панели «Общая стоимость»: итоговые базовые материалы (только
 * листья дерева) и излишки промежуточных крафтов.
 *
 * Ключом базовой строки может быть:
 *  - registry id КОНКРЕТНОГО предмета (обычный лист); либо
 *  - location ТЕГА (TagKey.location(), например c:ores/iron) — тогда строка
 *    агрегируется по тегу ЦЕЛИКОМ («руда железа»), а не привязана к конкретному
 *    предмету (deepslate iron ore и т.п.). Метаданные строки (иконка-представитель
 *    и имя) хранятся в {@link #meta}.
 */
public final class Totals {

    /** Метаданные строки итогов: иконка-представитель и отображаемое имя. */
    public record Meta(ItemStack icon, Component name) {}

    /** Итоговое количество базовых материалов — key (item id ИЛИ tag key location) -> count. */
    public final Map<ResourceLocation, Long> base = new LinkedHashMap<>();
    /** Метаданные по ключу base (иконка + имя; для тегов — представитель тега). */
    public final Map<ResourceLocation, Meta> meta = new LinkedHashMap<>();
    /** Излишки: crafts*output - required. */
    public final Map<ResourceLocation, Long> surplus = new LinkedHashMap<>();

    public void addBase(ResourceLocation id, long count) {
        addBase(id, count, null, null);
    }

    /**
     * @param icon представитель для строки (может быть null — рендер возьмёт item по id)
     * @param name отображаемое имя (для тегов — например, локализованное имя
     *             выбранного варианта; для предметов null — рендер возьмёт getHoverName)
     */
    public void addBase(ResourceLocation id, long count, @Nullable ItemStack icon, @Nullable Component name) {
        base.merge(id, count, Long::sum);
        if (icon != null || name != null) {
            meta.putIfAbsent(id, new Meta(icon, name));
        }
    }

    public void addSurplus(ResourceLocation id, long count) {
        surplus.merge(id, count, Long::sum);
    }

    public void clear() {
        base.clear();
        meta.clear();
        surplus.clear();
    }
}
