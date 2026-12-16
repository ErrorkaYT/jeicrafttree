# JEI Craft Tree

Клиентский аддон для NeoForge 21: интерактивное дерево крафта от предмета под курсором
на экране рецепта JEI. Воспроизводит идею EMI craft tree, **но без EMI в classpath и в build.gradle** —
EMI использован только как источник идей.

## Управление
- Наведите курсор на ингредиент в JEI (или в списке ингредиентов слева) и нажмите клавишу
  «Открыть дерево крафта» (по умолчанию — настраивается вmanage: Options → Controls → JEI Craft Tree → Открыть дерево крафта).
- ЛКМ — свернуть/развернуть узел; ПКМ — следующий вариант рецепта (альтернативы).
- Внизу экрана: итог к добыче базовых материалов и излишки (остатки промежуточных крафтов).

## Сборка
```
cd jei-craft-tree
gradle build   # либо: gradlew build (если сгенерирован wrapper)
```
Результат: `build/libs/jeicrafttree-1.0.0.jar`.
Зависимости в `build.gradle`: только NeoForge + JEI (`mezz.jei:jei-1.21.1-neoforge:...`). EMI отсутствует.

## Трассировка вызовов JEI (правило №2)
Каждый вызов JEI в коде прослеживается до класса/метода в **приложенном JEI JAR**.
Сигнатуры подтверждены прямым разбором `.class`-файлов (classfile v65, Java 21); полный отчёт —
`signatures_verified.txt` (заголовки классов с пометкой `[skip=2]`: во всех классах API после
`this_class` лежит лишний u2 `00 04`, парсер учитывает это автоматически).

| Код (файл:строка) | Класс/метод в JEI JAR | Подтверждённая сигнатура |
|---|---|---|
| CraftTreeJeiPlugin.java:3-5,8 | `mezz.jei.api.JeiPlugin` (аннотация), `mezz.jei.api.IModPlugin` | `JeiPlugin` — аннотация; `IModPlugin`: `getPluginUid()`, `onRuntimeAvailable(Lmezz/jei/api/runtime/IJeiRuntime;)V` |
| CraftTreeBuilder.java:65 | `IJeiRuntime.getRecipeManager()` | `()Lmezz/jei/api/recipe/IRecipeManager;` |
| CraftTreeBuilder.java:104 | `IRecipeManager.createRecipeLookup(RecipeType)` | `<TR>(Lmezz/jei/api/recipe/RecipeType<TR>;)Lmezz/jei/api/recipe/IRecipeLookup<TR>;` |
| CraftTreeBuilder.java:109 | `IRecipeManager.getRecipeIngredients(IRecipeCategory,T)` | `<<T>(Lmezz/jei/api/recipe/category/IRecipeCategory<TT;>;TT;)Lmezz/jei/api/ingredients/IIngredientSupplier;` |
| CraftTreeBuilder.java:114-115 | `IIngredientSupplier.getIngredients(RecipeIngredientRole)` | `<(Lmezz/jei/api/recipe/RecipeIngredientRole;)Ljava/util/List<Lmezz/jei/api/ingredients/ITypedIngredient<*>;>;` |
| CraftTreeBuilder (роль входа/выхода) | `mezz.jei.api.recipe.RecipeIngredientRole` | enum-поля: `INPUT`, `OUTPUT`, `CATALYST`, `RENDER_ONLY` |
| CraftTreeBuilder (поиск категорий/рецептов) | `IRecipeManager.createRecipeCategoryLookup()`, `IRecipeCategoriesLookup.get()/limitFocus()/includeHidden()`, `IRecipeLookup.get()/limitFocus()/includeHidden()` | `get()Stream<IRecipeCategory<*>>` / `get()Stream<TR>` — все подтверждены |
| CraftTreeBuilder.java:120 | `IRecipeCategory.getTitle()`, `.getRecipeType()` | `()Lnet/minecraft/network/chat/Component;` / `()Lmezz/jei/api/recipe/RecipeType<TT;>;` |
| ClientEvents.java:83 | `IJeiRuntime.getIngredientManager()` | `()Lmezz/jei/api/runtime/IIngredientManager;` |
| ClientEvents.java:89 | `IRecipesGui.getIngredientUnderMouse(IIngredientType)` | `<<T>(Lmezz/jei/api/ingredients/IIngredientType<TT;>;)Ljava/util/Optional<TT;>;` |
| CraftTreeScreen.java:252,256 | `IIngredientManager.getIngredientTypeChecked(Object)` | `<<V>(TV;)Ljava/util/Optional<Lmezz/jei/api/ingredients/IIngredientType<TV;>;>;` |
| CraftTreeScreen.java:261 | `IIngredientManager.getIngredientRenderer(IIngredientType)` | `<<V>(Lmezz/jei/api/ingredients/IIngredientType<TV;>;)Lmezz/jei/api/ingredients/IIngredientRenderer<TV;>;` |
| CraftTreeScreen (fallback) | `IIngredientListOverlay.getIngredientUnderMouse(IIngredientType)` | `<<T>(Lmezz/jei/api/ingredients/IIngredientType<TT;>;)TT;` |
| CraftTreeBuilder.java:231, узлы | `ITypedIngredient.getType()`, `.getIngredient()` | `<()Lmezz/jei/api/ingredients/IIngredientType<TT;>;` / `<()TT;` |

Обобщённые типы взяты из атрибута `Signature` тех же .class-файлов — это реальные данные, не догадки.

## Правило №4 (честность)
Всё, что не удалось подтвердить по JAR, помечено «не подтверждено в JAR, требуется проверка» в коде
и в этом README. На момент сборки: неподтверждённых вызовов JEI в коде **нет**; API Minecraft
(`ItemStack`, `Component`, GUI-классы) — стандартный NeoForge API вне приложенного JEI JAR.

## Локализация
`src/main/resources/assets/jeicrafttree/lang/ru_ru.json` и `en_us.json` — все ключи UI и name бинда.

---

## Handoff: контекст для нового чата (читать первым)

Раздел написан, чтобы любая новая сессия модели продолжила работу без чтения переписки.

### ТЗ
Полный дословный текст исходного ТЗ — в файле **`TASK.md`** рядом с этим README (43 строки: правила работы с JAR, ограничения, требования к реализации, формат ответа). Начинать с него.

### Суть задачи (из ТЗ)
Интерактивное дерево крафта: от целевого предмета (выхода рецепта) рекурсивно раскрываются промежуточные компоненты до базовых материалов. Узел: входные ингредиенты, выход, количество, развернуть/свернуть, выбор альтернативного рецепта ( JEI предлагает несколько вариантов). Подсчёт итогового количества базовых материалов и «остатков» (излишков), если промежуточный крафт даёт больше, чем нужно. Визуально: узлы, соединительные линии, панорамирование/масштабирование, кнопка «Открыть дерево крафта» на экране рецепта JEI.

### Ключевые пути
- Корень: `D:\AI\Unsloth\Project\minecraft-addon-aeca1ab0`; аддон в `sandbox\jei-craft-tree`.
- Приложенный JEI JAR — источник истины по API: `mezz.jei:jei-1.21.1-neoforge:19.64.0.455` (MC 1.21.1, NeoForge 21.1.238, Java 21, classfile v65). Его версия/координаты подтверждены разбором JAR.
- EMI JAR — только референс поведения/идей, в classpath и в коде НЕ используется (правило №3): `C:\Users\solnc\OneDrive\Рабочий стол\emi-1.1.23+1.21.1+neoforge.jar`. Внутренности разбирались по классам `dev/emi/emi/bom/*` (MaterialTree, MaterialNode, TreeCost, BoM) и `dev/emi/emi/screen/BoMScreen` — это источник идей, не код для копирования.
- `signatures_verified.txt` — сигнатуры JEI, распарсенные прямо из .class приложенного JAR (собственный парсер constant pool, пометка `[skip=2]` = лишний u2 `00 04` после `this_class`). Перед любым вызовом JEI-API сверяться с ним.
- Рядом в `sandbox\`: `jar_facts.txt`, `jei-api-verification.txt` — факты о JAR и отчёт проверки API.

### Структура кода (8 файлов, 922 строки, пакет `com.example.jeicrafttree`)
- `CraftTreeJeiPlugin` — `@JeiPlugin`, получает `IJeiRuntime`.
- `CraftTreeBuilder` — рекурсивный построитель дерева от рецепта: альтернативы, детект циклов, расчёт базовых материалов и излишков.
- `Totals` — суммарные базовые материалы + остатки.
- `CraftTreeScreen` — экран дерева: узлы/линии, панорамирование (СКМ/ПКМ), зум колесом, сворачивание (ЛКМ), альтернативы (ПКМ).
- `ClientEvents` — бинд «Открыть дерево крафта» + режим «предмет под курсором».
- Ресурсы: `neoforge.mods.toml`, lang `ru_ru`/`en_us`.

### Правила (суть; точные формулировки — в ТЗ задачи)
- №2 — прослеживаемость: каждый вызов JEI снабжён комментарием с классом/методом из приложенного JAR (таблица выше).
- №3 — никакого EMI: не в build.gradle, не в classpath, не в коде.
- №4 — честность: всё неподтверждённое помечается явно (см. ВНИМАНИЕ в `build.gradle`).

### Что осталось сделать (обновлено после успешной сборки)
1. ✅ `gradle build` — **BUILD SUCCESSFUL** (JDK 21, Gradle 8.14.3, moddev-плагин 2.0.78, репозиторий Modrinth-плагина). Артефакт: `build/libs/jeicrafttree-1.0.0.jar` (24 КБ).
2. ✅ Gradle wrapper сгенерирован (`gradlew`, `gradlew.bat`, `gradle/wrapper/`).
3. ⬜ Игровой тест (вручную): запустить `gradlew runClient`, поставить JEI, навести курсор на ингредиент в рецепте, нажать бинд «Открыть дерево крафта»; проверить: верный/2×2/цепной рецепты, альтернативы (ПКМ), остатки, сворачивание (ЛКМ), панорамирование/зум.