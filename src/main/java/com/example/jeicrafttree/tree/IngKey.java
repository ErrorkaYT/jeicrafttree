package com.example.jeicrafttree.tree;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Ключ ингредиента: только предмет (registry id), БЕЗ количества.
 * Количество ведётся отдельно (CraftNode.required) и умножается по всей цепочке,
 * поэтому один и тот же базовый ресурс агрегируется в Total Cost по Item.
 * NBT-данные намеренно игнорируются (см. README, «Ограничения»).
 */
public record IngKey(ResourceLocation id) {

    public static IngKey of(ItemStack stack) {
        return new IngKey(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    @Override
    public String toString() {
        return id.toString();
    }
}
