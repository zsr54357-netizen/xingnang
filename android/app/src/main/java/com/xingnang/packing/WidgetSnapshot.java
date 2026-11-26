package com.xingnang.packing;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Read/write helpers for the widget's local snapshot of the web app data. */
final class WidgetSnapshot {
    private WidgetSnapshot() {
    }

    static JSONObject load(Context context) {
        try {
            return new JSONObject(WidgetDataStore.load(context));
        } catch (JSONException error) {
            return new JSONObject();
        }
    }

    static void save(Context context, JSONObject data) {
        WidgetDataStore.saveSnapshot(context, data.toString());
    }

    static JSONArray packages(JSONObject data) {
        JSONArray value = data.optJSONArray("packages");
        return value == null ? new JSONArray() : value;
    }

    static JSONArray todoLists(JSONObject data) {
        JSONArray value = data.optJSONArray("todoLists");
        return value == null ? new JSONArray() : value;
    }

    static JSONObject findPackage(JSONObject data, String packageId) {
        if (packageId == null) return null;
        JSONArray packages = packages(data);
        for (int index = 0; index < packages.length(); index += 1) {
            JSONObject pkg = packages.optJSONObject(index);
            if (pkg != null && packageId.equals(pkg.optString("id"))) return pkg;
        }
        return null;
    }

    static JSONObject findTodoList(JSONObject data, String listId) {
        if (listId == null) return null;
        JSONArray lists = todoLists(data);
        for (int index = 0; index < lists.length(); index += 1) {
            JSONObject list = lists.optJSONObject(index);
            if (list != null && listId.equals(list.optString("id"))) return list;
        }
        return null;
    }

    static JSONArray items(JSONObject pkg) {
        JSONArray value = pkg == null ? null : pkg.optJSONArray("items");
        return value == null ? new JSONArray() : value;
    }

    static JSONArray todoItems(JSONObject list) {
        JSONArray value = list == null ? null : list.optJSONArray("items");
        return value == null ? new JSONArray() : value;
    }

    static JSONObject findItem(JSONObject pkg, String itemId) {
        if (itemId == null) return null;
        JSONArray items = items(pkg);
        for (int index = 0; index < items.length(); index += 1) {
            JSONObject item = items.optJSONObject(index);
            if (item != null && itemId.equals(item.optString("id"))) return item;
        }
        return null;
    }

    static JSONObject findTodoItem(JSONObject list, String todoId) {
        if (todoId == null) return null;
        JSONArray items = todoItems(list);
        for (int index = 0; index < items.length(); index += 1) {
            JSONObject item = items.optJSONObject(index);
            if (item != null && todoId.equals(item.optString("id"))) return item;
        }
        return null;
    }

    static String parentId(JSONObject pkg) {
        return pkg == null ? "" : pkg.optString("parentId", "");
    }

    static Stats packStats(JSONObject data, String packageId, boolean includeChildren) {
        Stats stats = new Stats();
        JSONObject pkg = findPackage(data, packageId);
        if (pkg == null) return stats;
        addItems(stats, items(pkg));
        if (includeChildren) {
            JSONArray packages = packages(data);
            for (int index = 0; index < packages.length(); index += 1) {
                JSONObject child = packages.optJSONObject(index);
                if (child == null || !packageId.equals(parentId(child))) continue;
                stats.children += 1;
                addItems(stats, items(child));
            }
        }
        return stats;
    }

    static Stats allPackStats(JSONObject data) {
        Stats stats = new Stats();
        JSONArray packages = packages(data);
        for (int index = 0; index < packages.length(); index += 1) {
            JSONObject pkg = packages.optJSONObject(index);
            if (pkg != null) addItems(stats, items(pkg));
        }
        return stats;
    }

    static Stats todoStats(JSONObject list) {
        Stats stats = new Stats();
        JSONArray items = todoItems(list);
        for (int index = 0; index < items.length(); index += 1) {
            JSONObject item = items.optJSONObject(index);
            if (item == null) continue;
            stats.total += 1;
            if (item.optBoolean("checked", false)) stats.done += 1;
        }
        return stats;
    }

    static Stats allTodoStats(JSONObject data) {
        Stats stats = new Stats();
        JSONArray lists = todoLists(data);
        stats.children = lists.length();
        for (int index = 0; index < lists.length(); index += 1) {
            JSONObject list = lists.optJSONObject(index);
            if (list == null) continue;
            Stats one = todoStats(list);
            stats.total += one.total;
            stats.done += one.done;
        }
        return stats;
    }

    private static void addItems(Stats stats, JSONArray items) {
        for (int index = 0; index < items.length(); index += 1) {
            JSONObject item = items.optJSONObject(index);
            if (item == null) continue;
            stats.total += 1;
            if (item.optBoolean("checked", false)) stats.done += 1;
        }
    }

    /** Toggles a packing item in the native snapshot. Returns its new checked state, or null. */
    static Boolean togglePackItem(Context context, String packageId, String itemId) {
        JSONObject data = load(context);
        JSONObject pkg = findPackage(data, packageId);
        JSONObject item = findItem(pkg, itemId);
        if (item == null) return null;
        boolean checked = !item.optBoolean("checked", false);
        try {
            item.put("checked", checked);
        } catch (JSONException error) {
            return null;
        }
        Stats stats = allPackStats(data);
        try {
            data.put("packTotal", stats.total);
            data.put("packDone", stats.done);
            data.put("packRemaining", stats.total - stats.done);
            data.put("packPercent", stats.total == 0 ? 0 : Math.round(stats.done * 100f / stats.total));
        } catch (JSONException ignored) {
        }
        save(context, data);
        return checked;
    }

    /** Toggles a todo item in the native snapshot. Returns its new checked state, or null. */
    static Boolean toggleTodoItem(Context context, String listId, String todoId) {
        JSONObject data = load(context);
        JSONObject list = findTodoList(data, listId);
        JSONObject item = findTodoItem(list, todoId);
        if (item == null) return null;
        boolean checked = !item.optBoolean("checked", false);
        try {
            item.put("checked", checked);
        } catch (JSONException error) {
            return null;
        }
        Stats stats = allTodoStats(data);
        try {
            data.put("todoTotal", stats.total);
            data.put("todoDone", stats.done);
            data.put("todoRemaining", stats.total - stats.done);
            data.put("todoListCount", stats.children);
        } catch (JSONException ignored) {
        }
        save(context, data);
        return checked;
    }

    static final class Stats {
        int total;
        int done;
        int children;

        int remaining() {
            return Math.max(0, total - done);
        }

        int percent() {
            return total == 0 ? 0 : Math.round(done * 100f / total);
        }
    }
}
