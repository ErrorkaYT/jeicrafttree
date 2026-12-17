package com.example.jeicrafttree.tree;

import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Снимок рецепта (ТЗ, пункт 1; образец — RecipeSnapshot из JEI Plus Plus
 * RecipeTreeData.java): unified-ссылка на рецепт + его входы/выходы, разведённые
 * по СТРОГИМ ролям JEI (RecipeIngredientRole.INPUT / OUTPUT).
 *
 * Разделение ролей — защита от саморекурсии (ТЗ, пункт 3): в inputs попадают
 * ТОЛЬКО слоты роли INPUT; в outputs/outputSlots — ТОЛЬКО роли OUTPUT.
 * CATALYST-слоты, топливо (fuel-категории) и getAllIngredients() без роли
 * здесь не используются — иначе выход рецепта попал бы во входы и дал ложный
 * цикл. Пустые/непредставимые предметы (жидкости и т.п.) пропускаются, но
 * помечаются флагом unsupportedInputs — это НЕ цикл.
 *
 * @param ref               категория + объект рецепта + стабильный ключ + id
 * @param inputs            входы (роль INPUT), сгруппированные по слотам
 * @param inputSlotCount    полное число INPUT-слотов рецепта (включая пустые/
 *                          неподдерживаемые) — для диагностики и layout-совместимости
 * @param unsupportedInputs true, если хотя бы один INPUT-ингредиент не удалось
 *                          представить как ItemStack (жидкость/пустой слот)
 * @param outputs           ВСЕ выходы (роль OUTPUT), плоско — для multi-output
 *                          рецептов (Create Mechanical Crafting, машины HBM)
 * @param outputSlots       выходы по слотам OUTPUT (для сопоставления выхода
 *                          с целью и учёта количества именно этого выхода)
 */
public record RecipeSnapshot(
        RecipeRef ref,
        List<CraftTreeBuilder.Slot> inputs,
        int inputSlotCount,
        boolean unsupportedInputs,
        List<ItemStack> outputs,
        List<List<ItemStack>> outputSlots) {

    /** True, если рецепт даёт предмет с данным ключом (сверка по ItemStack). */
    public boolean produces(IngKey key) {
        for (ItemStack out : outputs) {
            if (out != null && !out.isEmpty() && IngKey.of(out).equals(key)) {
                return true;
            }
        }
        return false;
    }

    /** True, если рецепт можно раскрывать (есть хотя бы один поддерживаемый вход). */
    public boolean canExpand() {
        return !inputs.isEmpty();
    }

    /**
     * Количество именно того выхода, который совпадает с ключом (multi-output:
     * для каждого слота OUTPUT ищется совпадение по предмету и берётся его count).
     */
    public long outputAmount(IngKey key) {
        for (List<ItemStack> slot : outputSlots) {
            for (ItemStack s : slot) {
                if (s != null && !s.isEmpty() && IngKey.of(s).equals(key)) {
                    return Math.max(1, s.getCount());
                }
            }
        }
        return 1;
    }
}
