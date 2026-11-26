package com.xingnang.packing;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Supplies the scrollable package / todo lists shown inside the widget. */
public class WidgetListService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        int appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        );
        int page = intent.getIntExtra(WidgetProviderBase.EXTRA_PAGE, 2);
        String view = intent.getStringExtra(WidgetProviderBase.EXTRA_VIEW);
        return new Factory(getApplicationContext(), appWidgetId, page, view);
    }

    private static final class Factory implements RemoteViewsFactory {
        private final Context context;
        private final int appWidgetId;
        private final int page;
        private final String initialView;
        private final List<Row> rows = new ArrayList<>();

        Factory(Context context, int appWidgetId, int page, String initialView) {
            this.context = context;
            this.appWidgetId = appWidgetId;
            this.page = page;
            this.initialView = initialView == null ? "root" : initialView;
        }

        @Override
        public void onCreate() {
            rebuild();
        }

        @Override
        public void onDataSetChanged() {
            rebuild();
        }

        @Override
        public void onDestroy() {
            rows.clear();
        }

        @Override
        public int getCount() {
            return rows.size();
        }

        @Override
        public RemoteViews getViewAt(int position) {
            if (position < 0 || position >= rows.size()) return null;
            Row row = rows.get(position);
            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_list_row);
            views.setTextViewText(R.id.widgetRowTitle, row.title == null ? "" : row.title);
            views.setTextViewText(R.id.widgetRowSub, row.sub == null ? "" : row.sub);
            views.setViewVisibility(R.id.widgetRowSub, row.sub == null || row.sub.isEmpty() ? View.GONE : View.VISIBLE);

            if (row.checkable) {
                views.setViewVisibility(R.id.widgetRowCheck, View.VISIBLE);
                views.setTextViewText(R.id.widgetRowCheck, row.checked ? "✓" : "○");
                int color = context.getColor(row.checked ? R.color.widget_accent : R.color.widget_text_secondary);
                views.setTextColor(R.id.widgetRowCheck, color);
            } else {
                views.setViewVisibility(R.id.widgetRowCheck, View.GONE);
            }

            if (row.showArrow) {
                views.setViewVisibility(R.id.widgetRowArrow, View.VISIBLE);
            } else {
                views.setViewVisibility(R.id.widgetRowArrow, View.GONE);
            }

            if (row.action != null) {
                Intent rowIntent = new Intent(context, WidgetRowReceiver.class);
                rowIntent.setAction(WidgetProviderBase.ACTION_ROW);
                rowIntent.putExtra(WidgetProviderBase.EXTRA_APPWIDGET_ID, appWidgetId);
                rowIntent.putExtra(WidgetProviderBase.EXTRA_ROW_ACTION, row.action);
                if (row.packageId != null) rowIntent.putExtra(WidgetProviderBase.EXTRA_PACKAGE_ID, row.packageId);
                if (row.itemId != null) rowIntent.putExtra(WidgetProviderBase.EXTRA_ITEM_ID, row.itemId);
                if (row.listId != null) rowIntent.putExtra(WidgetProviderBase.EXTRA_LIST_ID, row.listId);
                if (row.todoId != null) rowIntent.putExtra(WidgetProviderBase.EXTRA_TODO_ID, row.todoId);
                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= 23) {
                    flags |= PendingIntent.FLAG_IMMUTABLE;
                }
                PendingIntent pending = PendingIntent.getBroadcast(
                    context,
                    appWidgetId * 1000 + position,
                    rowIntent,
                    flags
                );
                views.setOnClickPendingIntent(R.id.widgetRowRoot, pending);
            }
            return views;
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public boolean hasStableIds() {
            return false;
        }

        @Override
        public RemoteViews getLoadingView() {
            return null;
        }

        @Override
        public int getViewTypeCount() {
            return 1;
        }

        private void rebuild() {
            rows.clear();
            JSONObject data = WidgetSnapshot.load(context);
            if (page == 1) {
                buildPackRows(data);
            } else if (page == 2) {
                buildTodoRows(data);
            }
            if (rows.isEmpty()) {
                rows.add(Row.empty("还没有可显示的内容", "打开行囊添加一些数据"));
            }
        }

        private void buildPackRows(JSONObject data) {
            if (initialView.startsWith("pkg:")) {
                String packageId = initialView.substring(4);
                JSONObject pkg = WidgetSnapshot.findPackage(data, packageId);
                if (pkg == null) {
                    buildPackRoot(data);
                    return;
                }
                rows.add(Row.back("‹ 返回全部包裹"));
                WidgetSnapshot.Stats tree = WidgetSnapshot.packStats(data, packageId, true);
                rows.add(Row.header(
                    pkg.optString("name", "包裹"),
                    tree.total == 0 ? "还没有物品" : "已带 " + tree.done + " / " + tree.total + " 件"
                ));

                JSONArray packages = WidgetSnapshot.packages(data);
                List<JSONObject> children = new ArrayList<>();
                for (int index = 0; index < packages.length(); index += 1) {
                    JSONObject child = packages.optJSONObject(index);
                    if (child == null || !packageId.equals(WidgetSnapshot.parentId(child))) continue;
                    children.add(child);
                }
                if (!children.isEmpty()) {
                    rows.add(Row.section("子包裹", children.size() + " 个"));
                    for (JSONObject child : children) {
                        String childId = child.optString("id");
                        WidgetSnapshot.Stats stats = WidgetSnapshot.packStats(data, childId, false);
                        rows.add(Row.packageRow(
                            child.optString("name", "子包裹"),
                            stats.total == 0 ? "空子包" : "已带 " + stats.done + " / " + stats.total + " 件",
                            childId
                        ));
                    }
                }

                JSONArray items = WidgetSnapshot.items(pkg);
                if (items.length() > 0) {
                    rows.add(Row.section("本包物品", items.length() + " 件"));
                    for (int index = 0; index < items.length(); index += 1) {
                        JSONObject item = items.optJSONObject(index);
                        if (item == null) continue;
                        rows.add(Row.packItem(packageId, item));
                    }
                }
                if (children.isEmpty() && items.length() == 0) {
                    rows.add(Row.empty("这个包裹还是空的", "打开行囊添加物品或子包裹"));
                }
                return;
            }
            buildPackRoot(data);
        }

        private void buildPackRoot(JSONObject data) {
            rows.add(Row.header("按包裹查看", "点一级包裹进入，子包和物品在下一级"));
            JSONArray packages = WidgetSnapshot.packages(data);
            int count = 0;
            for (int index = 0; index < packages.length(); index += 1) {
                JSONObject pkg = packages.optJSONObject(index);
                if (pkg == null) continue;
                String parentId = WidgetSnapshot.parentId(pkg);
                if (!parentId.isEmpty() && WidgetSnapshot.findPackage(data, parentId) != null) continue;
                String packageId = pkg.optString("id");
                WidgetSnapshot.Stats stats = WidgetSnapshot.packStats(data, packageId, true);
                String sub;
                if (stats.total == 0) {
                    sub = stats.children > 0 ? stats.children + " 个子包 · 还没有物品" : "空包裹";
                } else {
                    sub = (stats.children > 0 ? stats.children + " 个子包 · " : "")
                        + "已带 " + stats.done + " / " + stats.total + " 件";
                }
                rows.add(Row.packageRow(pkg.optString("name", "包裹"), sub, packageId));
                count += 1;
            }
            if (count == 0) {
                rows.add(Row.empty("还没有包裹", "打开行囊新建一个包裹"));
            }
        }

        private void buildTodoRows(JSONObject data) {
            if (initialView.startsWith("todo:")) {
                String listId = initialView.substring(5);
                JSONObject list = WidgetSnapshot.findTodoList(data, listId);
                if (list == null) {
                    buildTodoRoot(data);
                    return;
                }
                rows.add(Row.back("‹ 返回待办清单"));
                WidgetSnapshot.Stats stats = WidgetSnapshot.todoStats(list);
                rows.add(Row.header(
                    list.optString("name", "待办清单"),
                    stats.total == 0 ? "还没有待办" : "已完成 " + stats.done + " / " + stats.total + " 项"
                ));
                JSONArray items = WidgetSnapshot.todoItems(list);
                for (int index = 0; index < items.length(); index += 1) {
                    JSONObject item = items.optJSONObject(index);
                    if (item == null) continue;
                    String note = item.optString("note", "");
                    boolean checked = item.optBoolean("checked", false);
                    String sub = note.isEmpty() ? (checked ? "已完成" : "待办") : note;
                    rows.add(Row.todoItem(listId, item, sub));
                }
                if (items.length() == 0) {
                    rows.add(Row.empty("这份清单还没有待办", "打开行囊添加待办"));
                }
                return;
            }
            buildTodoRoot(data);
        }

        private void buildTodoRoot(JSONObject data) {
            rows.add(Row.header("待办清单", "点一份清单进入，完成项可直接勾选"));
            JSONArray lists = WidgetSnapshot.todoLists(data);
            if (lists.length() == 0) {
                rows.add(Row.empty("还没有待办清单", "打开行囊新建一份清单"));
                return;
            }
            for (int index = 0; index < lists.length(); index += 1) {
                JSONObject list = lists.optJSONObject(index);
                if (list == null) continue;
                WidgetSnapshot.Stats stats = WidgetSnapshot.todoStats(list);
                String sub = stats.total == 0
                    ? "还没有待办"
                    : stats.remaining() + " 项未完成 · 共 " + stats.total + " 项";
                rows.add(Row.todoList(list.optString("id"), list.optString("name", "待办清单"), sub));
            }
        }
    }

    private static final class Row {
        final String title;
        final String sub;
        final String action;
        final String packageId;
        final String itemId;
        final String listId;
        final String todoId;
        final boolean checkable;
        final boolean checked;
        final boolean showArrow;

        private Row(
            String title,
            String sub,
            String action,
            String packageId,
            String itemId,
            String listId,
            String todoId,
            boolean checkable,
            boolean checked,
            boolean showArrow
        ) {
            this.title = title;
            this.sub = sub;
            this.action = action;
            this.packageId = packageId;
            this.itemId = itemId;
            this.listId = listId;
            this.todoId = todoId;
            this.checkable = checkable;
            this.checked = checked;
            this.showArrow = showArrow;
        }

        static Row header(String title, String sub) {
            return new Row(title, sub, null, null, null, null, null, false, false, false);
        }

        static Row section(String title, String sub) {
            return new Row(title, sub, null, null, null, null, null, false, false, false);
        }

        static Row back(String title) {
            return new Row(title, null, "back", null, null, null, null, false, false, false);
        }

        static Row empty(String title, String sub) {
            return new Row(title, sub, null, null, null, null, null, false, false, false);
        }

        static Row packageRow(String title, String sub, String packageId) {
            return new Row(title, sub, "open_pack", packageId, null, null, null, false, false, true);
        }

        static Row packItem(String packageId, JSONObject item) {
            boolean checked = item.optBoolean("checked", false);
            String sub = (checked ? "已带" : "待带")
                + (item.optBoolean("fixed", false) ? " · 固定" : "")
                + (item.optInt("qty", 1) > 1 ? " · ×" + item.optInt("qty", 1) : "");
            return new Row(
                item.optString("name", "物品"),
                sub,
                "toggle_pack",
                packageId,
                item.optString("id"),
                null,
                null,
                true,
                checked,
                false
            );
        }

        static Row todoList(String listId, String title, String sub) {
            return new Row(title, sub, "open_todo", null, null, listId, null, false, false, true);
        }

        static Row todoItem(String listId, JSONObject item, String sub) {
            return new Row(
                item.optString("title", "待办"),
                sub,
                "toggle_todo",
                null,
                null,
                listId,
                item.optString("id"),
                true,
                item.optBoolean("checked", false),
                false
            );
        }
    }
}
