Сигнатуры API JEI, ПРЯМО подтверждённые разбором .class-файлов из приложенного JEI JAR.
Метод: собственный парсер constant pool + members (classfile v65, Java 21).
Нюанс формата: во всех разобранных классах API после this_class стоит лишний u2 (00 04);
парсер детектит это автоматически (пометка [skip=2]). access_flags 0x0601 = PUBLIC|INTERFACE|ABSTRACT,
0x4031 у enum RecipeIngredientRole = PUBLIC|ENUM|FINAL.
Дескрипторы обобщений взяты из атрибута Signature — это реальные сигнатуры, не догадки.
Полный отчёт: jei-api-verification.txt. EMI-плагин не используется в коде аддона.

### mezz/jei/api/runtime/IJeiRuntime  [skip=2] access=0x0601
  method 0x0401 getRecipeManager()Lmezz/jei/api/recipe/IRecipeManager;
  method 0x0401 getRecipesGui()Lmezz/jei/api/runtime/IRecipesGui;
  method 0x0401 getIngredientFilter()Lmezz/jei/api/runtime/IIngredientFilter;
  method 0x0401 getIngredientListOverlay()Lmezz/jei/api/runtime/IIngredientListOverlay;
  method 0x0401 getBookmarkOverlay()Lmezz/jei/api/runtime/IBookmarkOverlay;
  method 0x0401 getBookmarkManager()Lmezz/jei/api/runtime/IBookmarkManager;
  method 0x0401 getJeiHelpers()Lmezz/jei/api/helpers/IJeiHelpers;
  method 0x0401 getIngredientManager()Lmezz/jei/api/runtime/IIngredientManager;
  method 0x0001 getIngredientVisibility()Lmezz/jei/api/runtime/IIngredientVisibility;
  method 0x0401 getKeyMappings()Lmezz/jei/api/runtime/IJeiKeyMappings;
  method 0x0401 getScreenHelper()Lmezz/jei/api/runtime/IScreenHelper;
  method 0x0401 getRecipeTransferManager()Lmezz/jei/api/recipe/transfer/IRecipeTransferManager;
  method 0x0401 getEditModeConfig()Lmezz/jei/api/runtime/IEditModeConfig;
  method 0x0401 getConfigManager()Lmezz/jei/api/runtime/config/IJeiConfigManager;

### mezz/jei/api/runtime/IIngredientManager  [skip=2] access=0x0601
  method 0x0001 getAllItemStacks()Ljava/util/Collection;  <()Ljava/util/Collection<Lnet/minecraft/world/item/ItemStack;>;>
  method 0x0401 getAllIngredients(Lmezz/jei/api/ingredients/IIngredientType;)Ljava/util/Collection;  <<V:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TV;>;)Ljava/util/Collection<TV;>;>
  method 0x0401 getAllTypedIngredients(Lmezz/jei/api/ingredients/IIngredientType;)Ljava/util/Collection;  <<V:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TV;>;)Ljava/util/Collection<Lmezz/jei/api/ingredients/ITypedIngredient<TV;>;>;>
  method 0x0401 getIngredientHelper(Ljava/lang/Object;)Lmezz/jei/api/ingredients/IIngredientHelper;  <<V:Ljava/lang/Object;>(TV;)Lmezz/jei/api/ingredients/IIngredientHelper<TV;>;>
  method 0x0401 getIngredientHelper(Lmezz/jei/api/ingredients/IIngredientType;)Lmezz/jei/api/ingredients/IIngredientHelper;  <<V:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TV;>;)Lmezz/jei/api/ingredients/IIngredientHelper<TV;>;>
  method 0x0401 getIngredientRenderer(Ljava/lang/Object;)Lmezz/jei/api/ingredients/IIngredientRenderer;  <<V:Ljava/lang/Object;>(TV;)Lmezz/jei/api/ingredients/IIngredientRenderer<TV;>;>
  method 0x0401 getIngredientRenderer(Lmezz/jei/api/ingredients/IIngredientType;)Lmezz/jei/api/ingredients/IIngredientRenderer;  <<V:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TV;>;)Lmezz/jei/api/ingredients/IIngredientRenderer<TV;>;>
  method 0x0401 getIngredientCodec(Lmezz/jei/api/ingredients/IIngredientType;)Lcom/mojang/serialization/Codec;  <<V:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TV;>;)Lcom/mojang/serialization/Codec<TV;>;>
  method 0x0401 getRegisteredIngredientTypes()Ljava/util/Collection;  <()Ljava/util/Collection<Lmezz/jei/api/ingredients/IIngredientType<*>;>;>
  method 0x0001 getRegisteringPluginUid(Lmezz/jei/api/ingredients/IIngredientType;)Ljava/util/Optional;  <(Lmezz/jei/api/ingredients/IIngredientType<*>;)Ljava/util/Optional<Lnet/minecraft/resources/ResourceLocation;>;>
  method 0x0401 getIngredientTypeForUid(Ljava/lang/String;)Ljava/util/Optional;  <(Ljava/lang/String;)Ljava/util/Optional<Lmezz/jei/api/ingredients/IIngredientType<*>;>;>
  method 0x0401 addIngredientsAtRuntime(Lmezz/jei/api/ingredients/IIngredientType;Ljava/util/Collection;)V  <<V:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TV;>;Ljava/util/Collection<TV;>;)V>
  method 0x0401 removeIngredientsAtRuntime(Lmezz/jei/api/ingredients/IIngredientType;Ljava/util/Collection;)V  <<V:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TV;>;Ljava/util/Collection<TV;>;)V>
  method 0x0401 getIngredientType(Ljava/lang/Object;)Lmezz/jei/api/ingredients/IIngredientType;  <<V:Ljava/lang/Object;>(TV;)Lmezz/jei/api/ingredients/IIngredientType<TV;>;>
  method 0x0401 getIngredientTypeChecked(Ljava/lang/Object;)Ljava/util/Optional;  <<V:Ljava/lang/Object;>(TV;)Ljava/util/Optional<Lmezz/jei/api/ingredients/IIngredientType<TV;>;>;>
  method 0x0401 getIngredientTypeWithSubtypesFromBase(Ljava/lang/Object;)Ljava/util/Optional;  <<B:Ljava/lang/Object;I:Ljava/lang/Object;>(TB;)Ljava/util/Optional<Lmezz/jei/api/ingredients/IIngredientTypeWithSubtypes<TB;TI;>;>;>
  method 0x0401 getIngredientTypeChecked(Ljava/lang/Class;)Ljava/util/Optional;  <<V:Ljava/lang/Object;>(Ljava/lang/Class<+TV;>;)Ljava/util/Optional<Lmezz/jei/api/ingredients/IIngredientType<TV;>;>;>
  method 0x0401 createTypedIngredient(Lmezz/jei/api/ingredients/IIngredientType;Ljava/lang/Object;Z)Ljava/util/Optional;  <<V:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TV;>;TV;Z)Ljava/util/Optional<Lmezz/jei/api/ingredients/ITypedIngredient<TV;>;>;>
  method 0x0001 createTypedIngredient(Ljava/lang/Object;Z)Ljava/util/Optional;  <<T:Ljava/lang/Object;>(TT;Z)Ljava/util/Optional<Lmezz/jei/api/ingredients/ITypedIngredient<TT;>;>;>
  method 0x0001 createTypedIngredient(Lmezz/jei/api/ingredients/IIngredientType;Ljava/lang/Object;)Ljava/util/Optional;  <<V:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TV;>;TV;)Ljava/util/Optional<Lmezz/jei/api/ingredients/ITypedIngredient<TV;>;>;>
  method 0x0001 createTypedIngredient(Ljava/lang/Object;)Ljava/util/Optional;  <<V:Ljava/lang/Object;>(TV;)Ljava/util/Optional<Lmezz/jei/api/ingredients/ITypedIngredient<TV;>;>;>
  method 0x0401 normalizeTypedIngredient(Lmezz/jei/api/ingredients/ITypedIngredient;)Lmezz/jei/api/ingredients/ITypedIngredient;  <<V:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/ITypedIngredient<TV;>;)Lmezz/jei/api/ingredients/ITypedIngredient<TV;>;>
  method 0x0401 getClickableIngredientFactory()Lmezz/jei/api/gui/builder/IClickableIngredientFactory;
  method 0x0401 createClickableIngredient(Lmezz/jei/api/ingredients/IIngredientType;Ljava/lang/Object;Lnet/minecraft/client/renderer/Rect2i;Z)Ljava/util/Optional;  <<V:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TV;>;TV;Lnet/minecraft/client/renderer/Rect2i;Z)Ljava/util/Optional<Lmezz/jei/api/runtime/IClickableIngredient<TV;>;>;>
  method 0x0001 createClickableIngredient(Ljava/lang/Object;Lnet/minecraft/client/renderer/Rect2i;Z)Ljava/util/Optional;  <<V:Ljava/lang/Object;>(TV;Lnet/minecraft/client/renderer/Rect2i;Z)Ljava/util/Optional<Lmezz/jei/api/runtime/IClickableIngredient<TV;>;>;>
  method 0x0401 getIngredientByUid(Lmezz/jei/api/ingredients/IIngredientType;Ljava/lang/String;)Ljava/util/Optional;  <<V:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TV;>;Ljava/lang/String;)Ljava/util/Optional<TV;>;>
  method 0x0401 getTypedIngredientByUid(Lmezz/jei/api/ingredients/IIngredientType;Ljava/lang/String;)Ljava/util/Optional;  <<V:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TV;>;Ljava/lang/String;)Ljava/util/Optional<Lmezz/jei/api/ingredients/ITypedIngredient<TV;>;>;>
  method 0x0401 getIngredientAliases(Lmezz/jei/api/ingredients/ITypedIngredient;)Ljava/util/Collection;  <(Lmezz/jei/api/ingredients/ITypedIngredient<*>;)Ljava/util/Collection<Ljava/lang/String;>;>
  method 0x0401 registerIngredientListener(Lmezz/jei/api/runtime/IIngredientManager$IIngredientListener;)V
  method 0x1002 lambda$createClickableIngredient$1(Ljava/lang/Object;Lnet/minecraft/client/renderer/Rect2i;ZLmezz/jei/api/ingredients/IIngredientType;)Ljava/util/Optional;
  method 0x1002 lambda$createTypedIngredient$0(Ljava/lang/Object;ZLmezz/jei/api/ingredients/IIngredientType;)Ljava/util/Optional;

### mezz/jei/api/runtime/IIngredientListOverlay  [skip=2] access=0x0601
  method 0x0401 getIngredientUnderMouse()Ljava/util/Optional;  <()Ljava/util/Optional<Lmezz/jei/api/ingredients/ITypedIngredient<*>;>;>
  method 0x0401 getIngredientUnderMouse(Lmezz/jei/api/ingredients/IIngredientType;)Ljava/lang/Object;  <<T:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TT;>;)TT;>
  method 0x0401 isListDisplayed()Z
  method 0x0401 hasKeyboardFocus()Z
  method 0x0401 getVisibleIngredients(Lmezz/jei/api/ingredients/IIngredientType;)Ljava/util/List;  <<T:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TT;>;)Ljava/util/List<TT;>;>

### mezz/jei/api/runtime/IRecipesGui  [skip=2] access=0x0601
  method 0x0001 show(Lmezz/jei/api/recipe/IFocus;)V  <<V:Ljava/lang/Object;>(Lmezz/jei/api/recipe/IFocus<TV;>;)V>
  method 0x0401 show(Ljava/util/List;)V  <(Ljava/util/List<Lmezz/jei/api/recipe/IFocus<*>;>;)V>
  method 0x0401 showTypes(Ljava/util/List;)V  <(Ljava/util/List<Lmezz/jei/api/recipe/RecipeType<*>;>;)V>
  method 0x0401 showRecipes(Lmezz/jei/api/recipe/category/IRecipeCategory;Ljava/util/List;Ljava/util/List;)V  <<T:Ljava/lang/Object;>(Lmezz/jei/api/recipe/category/IRecipeCategory<TT;>;Ljava/util/List<TT;>;Ljava/util/List<Lmezz/jei/api/recipe/IFocus<*>;>;)V>
  method 0x0401 getIngredientUnderMouse(Lmezz/jei/api/ingredients/IIngredientType;)Ljava/util/Optional;  <<T:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TT;>;)Ljava/util/Optional<TT;>;>
  method 0x0401 getParentScreen()Ljava/util/Optional;  <()Ljava/util/Optional<Lnet/minecraft/client/gui/screens/Screen;>;>

### mezz/jei/api/ingredients/IIngredientSupplier  [skip=2] access=0x0601
  method 0x0401 getIngredients(Lmezz/jei/api/recipe/RecipeIngredientRole;)Ljava/util/List;  <(Lmezz/jei/api/recipe/RecipeIngredientRole;)Ljava/util/List<Lmezz/jei/api/ingredients/ITypedIngredient<*>;>;>

### mezz/jei/api/ingredients/ITypedIngredient  [skip=2] access=0x0601
  method 0x0401 getType()Lmezz/jei/api/ingredients/IIngredientType;  <()Lmezz/jei/api/ingredients/IIngredientType<TT;>;>
  method 0x0401 getIngredient()Ljava/lang/Object;  <()TT;>
  method 0x0401 normalize(Lmezz/jei/api/ingredients/IIngredientHelper;)Lmezz/jei/api/ingredients/ITypedIngredient;  <(Lmezz/jei/api/ingredients/IIngredientHelper<TT;>;)Lmezz/jei/api/ingredients/ITypedIngredient<TT;>;>
  method 0x0001 getIngredient(Lmezz/jei/api/ingredients/IIngredientType;)Ljava/util/Optional;  <<V:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TV;>;)Ljava/util/Optional<TV;>;>
  method 0x0001 getCastIngredient(Lmezz/jei/api/ingredients/IIngredientType;)Ljava/lang/Object;  <<V:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TV;>;)TV;>
  method 0x0001 cast(Lmezz/jei/api/ingredients/IIngredientType;)Lmezz/jei/api/ingredients/ITypedIngredient;  <<V:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientType<TV;>;)Lmezz/jei/api/ingredients/ITypedIngredient<TV;>;>
  method 0x0001 castToItemStackType()Lmezz/jei/api/ingredients/ITypedIngredient;  <()Lmezz/jei/api/ingredients/ITypedIngredient<Lnet/minecraft/world/item/ItemStack;>;>
  method 0x0001 getBaseIngredient(Lmezz/jei/api/ingredients/IIngredientTypeWithSubtypes;)Ljava/lang/Object;  <<B:Ljava/lang/Object;>(Lmezz/jei/api/ingredients/IIngredientTypeWithSubtypes<TB;TT;>;)TB;>
  method 0x0001 getItemStack()Ljava/util/Optional;  <()Ljava/util/Optional<Lnet/minecraft/world/item/ItemStack;>;>

### mezz/jei/api/ingredients/IIngredientRenderer  [skip=2] access=0x0601
  method 0x0401 render(Lnet/minecraft/client/gui/GuiGraphics;Ljava/lang/Object;)V  <(Lnet/minecraft/client/gui/GuiGraphics;TT;)V>
  method 0x0001 render(Lnet/minecraft/client/gui/GuiGraphics;Ljava/lang/Object;II)V  <(Lnet/minecraft/client/gui/GuiGraphics;TT;II)V>
  method 0x0001 renderBatch(Lnet/minecraft/client/gui/GuiGraphics;Ljava/util/List;)V  <(Lnet/minecraft/client/gui/GuiGraphics;Ljava/util/List<Lmezz/jei/api/ingredients/rendering/BatchRenderElement<TT;>;>;)V>
  method 0x0401 getTooltip(Ljava/lang/Object;Lnet/minecraft/world/item/TooltipFlag;)Ljava/util/List;  <(TT;Lnet/minecraft/world/item/TooltipFlag;)Ljava/util/List<Lnet/minecraft/network/chat/Component;>;>
  method 0x0001 getTooltip(Ljava/lang/Object;Lnet/minecraft/world/item/Item$TooltipContext;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/TooltipFlag;)Ljava/util/List;  <(TT;Lnet/minecraft/world/item/Item$TooltipContext;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/TooltipFlag;)Ljava/util/List<Lnet/minecraft/network/chat/Component;>;>
  method 0x0001 getTooltip(Lmezz/jei/api/gui/builder/ITooltipBuilder;Ljava/lang/Object;Lnet/minecraft/world/item/TooltipFlag;)V  <(Lmezz/jei/api/gui/builder/ITooltipBuilder;TT;Lnet/minecraft/world/item/TooltipFlag;)V>
  method 0x0001 getTooltip(Lmezz/jei/api/gui/builder/ITooltipBuilder;Ljava/lang/Object;Lnet/minecraft/world/item/Item$TooltipContext;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/TooltipFlag;)V  <(Lmezz/jei/api/gui/builder/ITooltipBuilder;TT;Lnet/minecraft/world/item/Item$TooltipContext;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/TooltipFlag;)V>
  method 0x0001 getFontRenderer(Lnet/minecraft/client/Minecraft;Ljava/lang/Object;)Lnet/minecraft/client/gui/Font;  <(Lnet/minecraft/client/Minecraft;TT;)Lnet/minecraft/client/gui/Font;>
  method 0x0001 getWidth()I
  method 0x0001 getHeight()I

### mezz/jei/api/ingredients/IIngredientHelper  [skip=2] access=0x0601
  method 0x0401 getIngredientType()Lmezz/jei/api/ingredients/IIngredientType;  <()Lmezz/jei/api/ingredients/IIngredientType<TV;>;>
  method 0x0401 getDisplayName(Ljava/lang/Object;)Ljava/lang/String;  <(TV;)Ljava/lang/String;>
  method 0x0401 getUniqueId(Ljava/lang/Object;Lmezz/jei/api/ingredients/subtypes/UidContext;)Ljava/lang/String;  <(TV;Lmezz/jei/api/ingredients/subtypes/UidContext;)Ljava/lang/String;>
  method 0x0001 getUid(Ljava/lang/Object;Lmezz/jei/api/ingredients/subtypes/UidContext;)Ljava/lang/Object;  <(TV;Lmezz/jei/api/ingredients/subtypes/UidContext;)Ljava/lang/Object;>
  method 0x0001 getUid(Lmezz/jei/api/ingredients/ITypedIngredient;Lmezz/jei/api/ingredients/subtypes/UidContext;)Ljava/lang/Object;  <(Lmezz/jei/api/ingredients/ITypedIngredient<TV;>;Lmezz/jei/api/ingredients/subtypes/UidContext;)Ljava/lang/Object;>
  method 0x0001 getGroupingUid(Ljava/lang/Object;)Ljava/lang/Object;  <(TV;)Ljava/lang/Object;>
  method 0x0001 getGroupingUid(Lmezz/jei/api/ingredients/ITypedIngredient;)Ljava/lang/Object;  <(Lmezz/jei/api/ingredients/ITypedIngredient<TV;>;)Ljava/lang/Object;>
  method 0x0001 hasSubtypes(Ljava/lang/Object;)Z  <(TV;)Z>
  method 0x0001 getWildcardId(Ljava/lang/Object;)Ljava/lang/String;  <(TV;)Ljava/lang/String;>
  method 0x0001 getDisplayModId(Ljava/lang/Object;)Ljava/lang/String;  <(TV;)Ljava/lang/String;>
  method 0x0001 getAmount(Ljava/lang/Object;)J  <(TV;)J>
  method 0x0001 copyWithAmount(Ljava/lang/Object;J)Ljava/lang/Object;  <(TV;J)TV;>
  method 0x0001 getColors(Ljava/lang/Object;)Ljava/lang/Iterable;  <(TV;)Ljava/lang/Iterable<Ljava/lang/Integer;>;>
  method 0x0401 getResourceLocation(Ljava/lang/Object;)Lnet/minecraft/resources/ResourceLocation;  <(TV;)Lnet/minecraft/resources/ResourceLocation;>
  method 0x0001 getCheatItemStack(Ljava/lang/Object;)Lnet/minecraft/world/item/ItemStack;  <(TV;)Lnet/minecraft/world/item/ItemStack;>
  method 0x0401 copyIngredient(Ljava/lang/Object;)Ljava/lang/Object;  <(TV;)TV;>
  method 0x0001 normalizeIngredient(Ljava/lang/Object;)Ljava/lang/Object;  <(TV;)TV;>
  method 0x0001 isValidIngredient(Ljava/lang/Object;)Z  <(TV;)Z>
  method 0x0001 isIngredientOnServer(Ljava/lang/Object;)Z  <(TV;)Z>
  method 0x0001 getTagStream(Ljava/lang/Object;)Ljava/util/stream/Stream;  <(TV;)Ljava/util/stream/Stream<Lnet/minecraft/resources/ResourceLocation;>;>
  method 0x0001 isHiddenFromRecipeViewersByTags(Ljava/lang/Object;)Z  <(TV;)Z>
  method 0x0001 isHiddenFromRecipeViewersByTags(Lmezz/jei/api/ingredients/ITypedIngredient;)Z  <(Lmezz/jei/api/ingredients/ITypedIngredient<TV;>;)Z>
  method 0x0401 getErrorInfo(Ljava/lang/Object;)Ljava/lang/String;  <(TV;)Ljava/lang/String;>
  method 0x0001 getTagKeyEquivalent(Ljava/util/Collection;)Ljava/util/Optional;  <(Ljava/util/Collection<TV;>;)Ljava/util/Optional<Lnet/minecraft/tags/TagKey<*>;>;>
  method 0x0001 getTagEquivalent(Ljava/util/Collection;)Ljava/util/Optional;  <(Ljava/util/Collection<TV;>;)Ljava/util/Optional<Lnet/minecraft/resources/ResourceLocation;>;>

### mezz/jei/api/recipe/IRecipeManager  [skip=2] access=0x0601
  method 0x0401 createRecipeLookup(Lmezz/jei/api/recipe/RecipeType;)Lmezz/jei/api/recipe/IRecipeLookup;  <<R:Ljava/lang/Object;>(Lmezz/jei/api/recipe/RecipeType<TR;>;)Lmezz/jei/api/recipe/IRecipeLookup<TR;>;>
  method 0x0401 createRecipeCategoryLookup()Lmezz/jei/api/recipe/IRecipeCategoriesLookup;
  method 0x0401 getRecipeCategory(Lmezz/jei/api/recipe/RecipeType;)Lmezz/jei/api/recipe/category/IRecipeCategory;  <<T:Ljava/lang/Object;>(Lmezz/jei/api/recipe/RecipeType<TT;>;)Lmezz/jei/api/recipe/category/IRecipeCategory<TT;>;>
  method 0x0401 createRecipeCatalystLookup(Lmezz/jei/api/recipe/RecipeType;)Lmezz/jei/api/recipe/IRecipeCatalystLookup;  <(Lmezz/jei/api/recipe/RecipeType<*>;)Lmezz/jei/api/recipe/IRecipeCatalystLookup;>
  method 0x0401 hideRecipes(Lmezz/jei/api/recipe/RecipeType;Ljava/util/Collection;)V  <<T:Ljava/lang/Object;>(Lmezz/jei/api/recipe/RecipeType<TT;>;Ljava/util/Collection<TT;>;)V>
  method 0x0401 unhideRecipes(Lmezz/jei/api/recipe/RecipeType;Ljava/util/Collection;)V  <<T:Ljava/lang/Object;>(Lmezz/jei/api/recipe/RecipeType<TT;>;Ljava/util/Collection<TT;>;)V>
  method 0x0401 addRecipes(Lmezz/jei/api/recipe/RecipeType;Ljava/util/List;)V  <<T:Ljava/lang/Object;>(Lmezz/jei/api/recipe/RecipeType<TT;>;Ljava/util/List<TT;>;)V>
  method 0x0401 hideRecipeCategory(Lmezz/jei/api/recipe/RecipeType;)V  <(Lmezz/jei/api/recipe/RecipeType<*>;)V>
  method 0x0401 unhideRecipeCategory(Lmezz/jei/api/recipe/RecipeType;)V  <(Lmezz/jei/api/recipe/RecipeType<*>;)V>
  method 0x0401 createRecipeLayoutDrawableOrShowError(Lmezz/jei/api/recipe/category/IRecipeCategory;Ljava/lang/Object;Lmezz/jei/api/recipe/IFocusGroup;)Lmezz/jei/api/gui/IRecipeLayoutDrawable;  <<T:Ljava/lang/Object;>(Lmezz/jei/api/recipe/category/IRecipeCategory<TT;>;TT;Lmezz/jei/api/recipe/IFocusGroup;)Lmezz/jei/api/gui/IRecipeLayoutDrawable<TT;>;>
  method 0x0401 createRecipeLayoutDrawable(Lmezz/jei/api/recipe/category/IRecipeCategory;Ljava/lang/Object;Lmezz/jei/api/recipe/IFocusGroup;)Ljava/util/Optional;  <<T:Ljava/lang/Object;>(Lmezz/jei/api/recipe/category/IRecipeCategory<TT;>;TT;Lmezz/jei/api/recipe/IFocusGroup;)Ljava/util/Optional<Lmezz/jei/api/gui/IRecipeLayoutDrawable<TT;>;>;>
  method 0x0401 createRecipeLayoutDrawable(Lmezz/jei/api/recipe/category/IRecipeCategory;Ljava/lang/Object;Lmezz/jei/api/recipe/IFocusGroup;Lmezz/jei/api/gui/drawable/IScalableDrawable;I)Ljava/util/Optional;  <<T:Ljava/lang/Object;>(Lmezz/jei/api/recipe/category/IRecipeCategory<TT;>;TT;Lmezz/jei/api/recipe/IFocusGroup;Lmezz/jei/api/gui/drawable/IScalableDrawable;I)Ljava/util/Optional<Lmezz/jei/api/gui/IRecipeLayoutDrawable<TT;>;>;>
  method 0x0401 createRecipeSlotDrawable(Lmezz/jei/api/recipe/RecipeIngredientRole;Ljava/util/List;Ljava/util/Set;I)Lmezz/jei/api/gui/ingredient/IRecipeSlotDrawable;  <(Lmezz/jei/api/recipe/RecipeIngredientRole;Ljava/util/List<Ljava/util/Optional<Lmezz/jei/api/ingredients/ITypedIngredient<*>;>;>;Ljava/util/Set<Ljava/lang/Integer;>;I)Lmezz/jei/api/gui/ingredient/IRecipeSlotDrawable;>
  method 0x0001 createRecipeSlotDrawable(Lmezz/jei/api/recipe/RecipeIngredientRole;Ljava/util/List;Ljava/util/Set;III)Lmezz/jei/api/gui/ingredient/IRecipeSlotDrawable;  <(Lmezz/jei/api/recipe/RecipeIngredientRole;Ljava/util/List<Ljava/util/Optional<Lmezz/jei/api/ingredients/ITypedIngredient<*>;>;>;Ljava/util/Set<Ljava/lang/Integer;>;III)Lmezz/jei/api/gui/ingredient/IRecipeSlotDrawable;>
  method 0x0401 getRecipeIngredients(Lmezz/jei/api/recipe/category/IRecipeCategory;Ljava/lang/Object;)Lmezz/jei/api/ingredients/IIngredientSupplier;  <<T:Ljava/lang/Object;>(Lmezz/jei/api/recipe/category/IRecipeCategory<TT;>;TT;)Lmezz/jei/api/ingredients/IIngredientSupplier;>
  method 0x0401 getRecipeType(Lnet/minecraft/resources/ResourceLocation;Ljava/lang/Class;)Ljava/util/Optional;  <<T:Ljava/lang/Object;>(Lnet/minecraft/resources/ResourceLocation;Ljava/lang/Class<+TT;>;)Ljava/util/Optional<Lmezz/jei/api/recipe/RecipeType<TT;>;>;>
  method 0x0401 getRecipeType(Lnet/minecraft/resources/ResourceLocation;)Ljava/util/Optional;  <(Lnet/minecraft/resources/ResourceLocation;)Ljava/util/Optional<Lmezz/jei/api/recipe/RecipeType<*>;>;>
  method 0x0401 getRecipeButtonControllerFactories()Ljava/util/List;  <()Ljava/util/List<Lmezz/jei/api/recipe/advanced/IRecipeButtonControllerFactory;>;>

### mezz/jei/api/recipe/IRecipeCategoriesLookup  [skip=2] access=0x0601
  method 0x0401 limitTypes(Ljava/util/Collection;)Lmezz/jei/api/recipe/IRecipeCategoriesLookup;  <(Ljava/util/Collection<Lmezz/jei/api/recipe/RecipeType<*>;>;)Lmezz/jei/api/recipe/IRecipeCategoriesLookup;>
  method 0x0401 limitFocus(Ljava/util/Collection;)Lmezz/jei/api/recipe/IRecipeCategoriesLookup;  <(Ljava/util/Collection<+Lmezz/jei/api/recipe/IFocus<*>;>;)Lmezz/jei/api/recipe/IRecipeCategoriesLookup;>
  method 0x0401 includeHidden()Lmezz/jei/api/recipe/IRecipeCategoriesLookup;
  method 0x0401 get()Ljava/util/stream/Stream;  <()Ljava/util/stream/Stream<Lmezz/jei/api/recipe/category/IRecipeCategory<*>;>;>

### mezz/jei/api/recipe/IRecipeLookup  [skip=2] access=0x0601
  method 0x0401 limitFocus(Ljava/util/Collection;)Lmezz/jei/api/recipe/IRecipeLookup;  <(Ljava/util/Collection<+Lmezz/jei/api/recipe/IFocus<*>;>;)Lmezz/jei/api/recipe/IRecipeLookup<TR;>;>
  method 0x0401 includeHidden()Lmezz/jei/api/recipe/IRecipeLookup;  <()Lmezz/jei/api/recipe/IRecipeLookup<TR;>;>
  method 0x0401 get()Ljava/util/stream/Stream;  <()Ljava/util/stream/Stream<TR;>;>

### mezz/jei/api/recipe/RecipeIngredientRole  [skip=2] access=0x4031
  field 0x4019 INPUT: Lmezz/jei/api/recipe/RecipeIngredientRole;
  field 0x4019 OUTPUT: Lmezz/jei/api/recipe/RecipeIngredientRole;
  field 0x4019 CATALYST: Lmezz/jei/api/recipe/RecipeIngredientRole;
  field 0x4019 RENDER_ONLY: Lmezz/jei/api/recipe/RecipeIngredientRole;
  field 0x101a $VALUES: [Lmezz/jei/api/recipe/RecipeIngredientRole;
  method 0x0009 values()[Lmezz/jei/api/recipe/RecipeIngredientRole;
  method 0x0009 valueOf(Ljava/lang/String;)Lmezz/jei/api/recipe/RecipeIngredientRole;
  method 0x0002 <init>(Ljava/lang/String;I)V  <()V>
  method 0x100a $values()[Lmezz/jei/api/recipe/RecipeIngredientRole;
  method 0x0008 <clinit>()V

### mezz/jei/api/recipe/category/IRecipeCategory  [skip=2] access=0x0601
  method 0x0401 getRecipeType()Lmezz/jei/api/recipe/RecipeType;  <()Lmezz/jei/api/recipe/RecipeType<TT;>;>
  method 0x0401 getTitle()Lnet/minecraft/network/chat/Component;
  method 0x0001 getBackground()Lmezz/jei/api/gui/drawable/IDrawable;
  method 0x0001 getWidth()I
  method 0x0001 getHeight()I
  method 0x0401 getIcon()Lmezz/jei/api/gui/drawable/IDrawable;
  method 0x0401 setRecipe(Lmezz/jei/api/gui/builder/IRecipeLayoutBuilder;Ljava/lang/Object;Lmezz/jei/api/recipe/IFocusGroup;)V  <(Lmezz/jei/api/gui/builder/IRecipeLayoutBuilder;TT;Lmezz/jei/api/recipe/IFocusGroup;)V>
  method 0x0001 createRecipeExtras(Lmezz/jei/api/gui/widgets/IRecipeExtrasBuilder;Ljava/lang/Object;Lmezz/jei/api/gui/ingredient/IRecipeSlotsView;Lmezz/jei/api/recipe/IFocusGroup;)V  <(Lmezz/jei/api/gui/widgets/IRecipeExtrasBuilder;TT;Lmezz/jei/api/gui/ingredient/IRecipeSlotsView;Lmezz/jei/api/recipe/IFocusGroup;)V>
  method 0x0001 createRecipeExtras(Lmezz/jei/api/gui/widgets/IRecipeExtrasBuilder;Ljava/lang/Object;Lmezz/jei/api/recipe/IFocusGroup;)V  <(Lmezz/jei/api/gui/widgets/IRecipeExtrasBuilder;TT;Lmezz/jei/api/recipe/IFocusGroup;)V>
  method 0x0001 draw(Ljava/lang/Object;Lmezz/jei/api/gui/ingredient/IRecipeSlotsView;Lnet/minecraft/client/gui/GuiGraphics;DD)V  <(TT;Lmezz/jei/api/gui/ingredient/IRecipeSlotsView;Lnet/minecraft/client/gui/GuiGraphics;DD)V>
  method 0x0001 onDisplayedIngredientsUpdate(Ljava/lang/Object;Ljava/util/List;Lmezz/jei/api/recipe/IFocusGroup;)V  <(TT;Ljava/util/List<Lmezz/jei/api/gui/ingredient/IRecipeSlotDrawable;>;Lmezz/jei/api/recipe/IFocusGroup;)V>
  method 0x0001 getTooltipStrings(Ljava/lang/Object;Lmezz/jei/api/gui/ingredient/IRecipeSlotsView;DD)Ljava/util/List;  <(TT;Lmezz/jei/api/gui/ingredient/IRecipeSlotsView;DD)Ljava/util/List<Lnet/minecraft/network/chat/Component;>;>
  method 0x0001 getTooltip(Lmezz/jei/api/gui/builder/ITooltipBuilder;Ljava/lang/Object;Lmezz/jei/api/gui/ingredient/IRecipeSlotsView;DD)V  <(Lmezz/jei/api/gui/builder/ITooltipBuilder;TT;Lmezz/jei/api/gui/ingredient/IRecipeSlotsView;DD)V>
  method 0x0001 handleInput(Ljava/lang/Object;DDLcom/mojang/blaze3d/platform/InputConstants$Key;)Z  <(TT;DDLcom/mojang/blaze3d/platform/InputConstants$Key;)Z>
  method 0x0001 isHandled(Ljava/lang/Object;)Z  <(TT;)Z>
  method 0x0001 getRegistryName(Ljava/lang/Object;)Lnet/minecraft/resources/ResourceLocation;  <(TT;)Lnet/minecraft/resources/ResourceLocation;>
  method 0x0001 getSourceRecipeIds(Ljava/lang/Object;)Ljava/util/List;  <(TT;)Ljava/util/List<Lnet/minecraft/resources/ResourceLocation;>;>
  method 0x0001 getCodec(Lmezz/jei/api/helpers/ICodecHelper;Lmezz/jei/api/recipe/IRecipeManager;)Lcom/mojang/serialization/Codec;  <(Lmezz/jei/api/helpers/ICodecHelper;Lmezz/jei/api/recipe/IRecipeManager;)Lcom/mojang/serialization/Codec<TT;>;>
  method 0x0001 needsRecipeBorder()Z
  method 0x100a lambda$createRecipeExtras$0(Lmezz/jei/api/gui/widgets/IRecipeExtrasBuilder;)Ljava/util/List;

### mezz/jei/api/IModPlugin  [skip=2] access=0x0601
  method 0x0401 getPluginUid()Lnet/minecraft/resources/ResourceLocation;
  method 0x0001 configureJei(Lmezz/jei/api/runtime/IJeiFeatures;)V
  method 0x0001 registerItemSubtypes(Lmezz/jei/api/registration/ISubtypeRegistration;)V
  method 0x0001 registerFluidSubtypes(Lmezz/jei/api/registration/ISubtypeRegistration;Lmezz/jei/api/helpers/IPlatformFluidHelper;)V  <<T:Ljava/lang/Object;>(Lmezz/jei/api/registration/ISubtypeRegistration;Lmezz/jei/api/helpers/IPlatformFluidHelper<TT;>;)V>
  method 0x0001 registerIngredients(Lmezz/jei/api/registration/IModIngredientRegistration;)V
  method 0x0001 registerExtraIngredients(Lmezz/jei/api/registration/IExtraIngredientRegistration;)V
  method 0x0001 registerIngredientAliases(Lmezz/jei/api/registration/IIngredientAliasRegistration;)V
  method 0x0001 registerAdvancedSearch(Lmezz/jei/api/registration/IAdvancedSearchRegistration;)V
  method 0x0001 registerModInfo(Lmezz/jei/api/registration/IModInfoRegistration;)V
  method 0x0001 registerCategories(Lmezz/jei/api/registration/IRecipeCategoryRegistration;)V
  method 0x0001 registerVanillaCategoryExtensions(Lmezz/jei/api/registration/IVanillaCategoryExtensionRegistration;)V
  method 0x0001 registerRecipes(Lmezz/jei/api/registration/IRecipeRegistration;)V
  method 0x0001 registerRecipeTransferHandlers(Lmezz/jei/api/registration/IRecipeTransferRegistration;)V
  method 0x0001 registerRecipeCatalysts(Lmezz/jei/api/registration/IRecipeCatalystRegistration;)V
  method 0x0001 registerGuiHandlers(Lmezz/jei/api/registration/IGuiHandlerRegistration;)V
  method 0x0001 registerAdvanced(Lmezz/jei/api/registration/IAdvancedRegistration;)V
  method 0x0001 registerRuntime(Lmezz/jei/api/registration/IRuntimeRegistration;)V
  method 0x0001 onRuntimeAvailable(Lmezz/jei/api/runtime/IJeiRuntime;)V
  method 0x0001 onRuntimeUnavailable()V
  method 0x0001 onConfigManagerAvailable(Lmezz/jei/api/runtime/config/IJeiConfigManager;)V

### mezz/jei/api/JeiPlugin  [skip=2] access=0x2601 impl: java/lang/annotation/Annotation
