package com.example.jeicrafttree.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Клиентское сохранение избранных деревьев крафта и отметок «Сделано».
 * Файл: config/jeicrafttree/favorites.json (Gson):
 * {
 *   "favorites": [ {"id":"...", "name":"...", "item":"minecraft:barrel", "count":1, "date":1234567} ],
 *   "completed": { "<treeId>": ["<nodeId>", ...] }
 * }
 * nodeId = recipeId + "|" + outputItemId + "|" + pathHash (см. CraftTreeScreen).
 * treeId = хэш строки «rootItemId x count» (стабильный между перезапусками).
 */
public final class FavoriteTreeStorage {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static FavoriteTreeStorage instance;

    /** Одна сохранённая вершина дерева. */
    public static final class FavoriteEntry {
        public String id;
        public String name;
        public String item;   // registry id предмета
        public int count;
        public long date;     // epoch millis

        public FavoriteEntry() {}

        public FavoriteEntry(String id, String name, String item, int count, long date) {
            this.id = id; this.name = name; this.item = item; this.count = count; this.date = date;
        }

        /** Стек корня; при неизвестном предмете — пустой. */
        public ItemStack rootStack() {
            if (item == null || item.isEmpty()) {
                return ItemStack.EMPTY;
            }
            Item it = BuiltInRegistries.ITEM.get(ResourceLocation.parse(item));
            if (it == Items.AIR) {
                return ItemStack.EMPTY;
            }
            return new ItemStack(it, Math.max(1, count));
        }
    }

    private final List<FavoriteEntry> favorites = new ArrayList<>();
    /** treeId -> ids выполненных узлов. */
    private final Map<String, Set<String>> completed = new LinkedHashMap<>();
    /** treeId -> registry id предметов, помеченных «основными» (сырьевыми, Shift+ПКМ).
     *  Сохраняются только для деревьев в избранном; при открытии избранного дерева
     *  отметки восстанавливаются (CraftTreeScreen.loadRawMarks). */
    private final Map<String, Set<String>> rawNodes = new LinkedHashMap<>();

    private FavoriteTreeStorage() {}

    public static synchronized FavoriteTreeStorage get() {
        if (instance == null) {
            instance = new FavoriteTreeStorage();
            instance.load();
        }
        return instance;
    }

    /** config/jeicrafttree/favorites.json (FMLPaths.CONFIGDIR — стандарт NeoForge). */
    private Path path() {
        return net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get()
                .resolve("jeicrafttree").resolve("favorites.json");
    }

    public void load() {
        favorites.clear();
        completed.clear();
        rawNodes.clear();
        try {
            Path p = path();
            if (!Files.exists(p)) {
                return;
            }
            JsonObject root = JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.has("favorites") && root.get("favorites").isJsonArray()) {
                for (JsonElement el : root.getAsJsonArray("favorites")) {
                    FavoriteEntry e = GSON.fromJson(el, FavoriteEntry.class);
                    if (e != null && e.id != null) {
                        favorites.add(e);
                    }
                }
            }
            if (root.has("completed") && root.get("completed").isJsonObject()) {
                JsonObject comp = root.getAsJsonObject("completed");
                for (Map.Entry<String, JsonElement> en : comp.entrySet()) {
                    Set<String> ids = new HashSet<>();
                    if (en.getValue().isJsonArray()) {
                        for (JsonElement idEl : en.getValue().getAsJsonArray()) {
                            ids.add(idEl.getAsString());
                        }
                    }
                    completed.put(en.getKey(), ids);
                }
            }
            if (root.has("rawNodes") && root.get("rawNodes").isJsonObject()) {
                JsonObject raw = root.getAsJsonObject("rawNodes");
                for (Map.Entry<String, JsonElement> en : raw.entrySet()) {
                    Set<String> ids = new HashSet<>();
                    if (en.getValue().isJsonArray()) {
                        for (JsonElement idEl : en.getValue().getAsJsonArray()) {
                            ids.add(idEl.getAsString());
                        }
                    }
                    if (!ids.isEmpty()) {
                        rawNodes.put(en.getKey(), ids);
                    }
                }
            }
        } catch (Throwable t) {
            // Повреждённый файл не роняет клиент — стартуем с пустого хранилища.
            org.apache.logging.log4j.LogManager.getLogger("jeicrafttree")
                    .error("[FAV] load failed", t);
            favorites.clear();
            completed.clear();
            rawNodes.clear();
        }
    }

    public void save() {
        try {
            Path p = path();
            Files.createDirectories(p.getParent());
            JsonObject root = new JsonObject();
            JsonArray favs = new JsonArray();
            for (FavoriteEntry e : favorites) {
                JsonObject o = new JsonObject();
                o.addProperty("id", e.id);
                o.addProperty("name", e.name);
                o.addProperty("item", e.item);
                o.addProperty("count", e.count);
                o.addProperty("date", e.date);
                favs.add(o);
            }
            root.add("favorites", favs);
            JsonObject comp = new JsonObject();
            for (Map.Entry<String, Set<String>> en : completed.entrySet()) {
                JsonArray arr = new JsonArray();
                for (String id : en.getValue()) {
                    arr.add(id);
                }
                comp.add(en.getKey(), arr);
            }
            root.add("completed", comp);
            JsonObject raw = new JsonObject();
            for (Map.Entry<String, Set<String>> en : rawNodes.entrySet()) {
                JsonArray arr = new JsonArray();
                for (String id : en.getValue()) {
                    arr.add(id);
                }
                raw.add(en.getKey(), arr);
            }
            root.add("rawNodes", raw);
            Files.writeString(p, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            org.apache.logging.log4j.LogManager.getLogger("jeicrafttree")
                    .error("[FAV] save failed", t);
        }
    }

    /** Стабильный id дерева: строковый хэш корня (item id + количество). */
    public static String treeId(ItemStack root) {
        if (root == null || root.isEmpty()) {
            return "unknown";
        }
        String s = BuiltInRegistries.ITEM.getKey(root.getItem()) + "x" + Math.max(1, root.getCount());
        return sha16(s);
    }

    private static String sha16(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                sb.append(String.format("%02x", d[i]));
            }
            return sb.toString();
        } catch (Throwable t) {
            return Integer.toHexString(s.hashCode());
        }
    }

    public List<FavoriteEntry> getFavorites() {
        return List.copyOf(favorites);
    }

    @Nullable
    public FavoriteEntry find(String id) {
        for (FavoriteEntry e : favorites) {
            if (e.id.equals(id)) {
                return e;
            }
        }
        return null;
    }

    public boolean isFavorite(String id) {
        return find(id) != null;
    }

    /** Добавить дерево; возвращает true, если добавлено (false — уже было). */
    public boolean addFavorite(ItemStack root) {
        String id = treeId(root);
        if (isFavorite(id)) {
            return false;
        }
        favorites.add(new FavoriteEntry(id, root.getHoverName().getString(),
                BuiltInRegistries.ITEM.getKey(root.getItem()).toString(),
                Math.max(1, root.getCount()), System.currentTimeMillis()));
        save();
        return true;
    }

    /** Убрать дерево; возвращает true, если удалено. */
    public boolean removeFavorite(String id) {
        boolean removed = favorites.removeIf(e -> e.id.equals(id));
        completed.remove(id);
        rawNodes.remove(id);
        if (removed) {
            save();
        }
        return removed;
    }

    /** Переключить избранное; возвращает true, если ТЕПЕРЬ в избранном. */
    public boolean toggleFavorite(ItemStack root) {
        String id = treeId(root);
        if (isFavorite(id)) {
            removeFavorite(id);
            return false;
        }
        addFavorite(root);
        return true;
    }

    public Set<String> getCompleted(String treeId) {
        return completed.getOrDefault(treeId, Set.of());
    }

    /** Отметка «Сделано» для узла; persist сразу (между перезапусками). */
    public void markDone(String treeId, String nodeId, boolean done) {
        Set<String> ids = completed.computeIfAbsent(treeId, k -> new HashSet<>());
        if (done) {
            ids.add(nodeId);
        } else {
            ids.remove(nodeId);
            if (ids.isEmpty()) {
                completed.remove(treeId);
            }
        }
        save();
    }

    /** registry id предметов, помеченных «основными» (сырьевыми) для дерева. */
    public Set<String> getRawNodes(String treeId) {
        return rawNodes.getOrDefault(treeId, Set.of());
    }

    /** Отметка «основной» (сырьё) для предмета дерева; persist сразу.
     *  Вызывается только если дерево в избранном (CraftTreeScreen.toggleNodeRaw). */
    public void markRaw(String treeId, ResourceLocation itemId, boolean raw) {
        Set<String> ids = rawNodes.computeIfAbsent(treeId, k -> new HashSet<>());
        if (raw) {
            ids.add(itemId.toString());
        } else {
            ids.remove(itemId.toString());
            if (ids.isEmpty()) {
                rawNodes.remove(treeId);
            }
        }
        save();
    }
}
