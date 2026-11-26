package com.xingnang.packing;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

public abstract class WidgetProviderBase extends AppWidgetProvider {
    public static final String ACTION_NEXT = "com.xingnang.packing.action.WIDGET_NEXT";
    public static final String ACTION_ROW = "com.xingnang.packing.action.WIDGET_ROW";
    public static final String EXTRA_APPWIDGET_ID = AppWidgetManager.EXTRA_APPWIDGET_ID;
    public static final String EXTRA_PAGE = "widgetPage";
    public static final String EXTRA_VIEW = "widgetView";
    public static final String EXTRA_ROW_ACTION = "rowAction";
    public static final String EXTRA_PACKAGE_ID = "packageId";
    public static final String EXTRA_ITEM_ID = "itemId";
    public static final String EXTRA_LIST_ID = "listId";
    public static final String EXTRA_TODO_ID = "todoId";
    private static final int PAGE_COUNT = 3;
    private static final int PAGE_PACKING = 1;
    private static final int PAGE_TODO = 2;
    private static final String[] DOTS = {
        "● ○ ○",
        "○ ● ○",
        "○ ○ ●"
    };

    protected abstract int getLayoutRes();

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        if (appWidgetIds == null) {
            return;
        }
        for (int appWidgetId : appWidgetIds) {
            updateWidget(context, manager, appWidgetId);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_NEXT.equals(intent.getAction())) {
            int appWidgetId = intent.getIntExtra(
                EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID
            );
            if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                int nextPage = (WidgetDataStore.getPage(context, appWidgetId) + 1) % PAGE_COUNT;
                WidgetDataStore.setPage(context, appWidgetId, nextPage);
                WidgetDataStore.setView(context, appWidgetId, "root");
                AppWidgetManager manager = AppWidgetManager.getInstance(context);
                if (manager.getAppWidgetInfo(appWidgetId) != null) {
                    updateWidget(context, manager, appWidgetId);
                }
                return;
            }
        }
        if (ACTION_ROW.equals(intent.getAction())) {
            handleRowAction(context, intent);
            return;
        }
        super.onReceive(context, intent);
    }

    private void handleRowAction(Context context, Intent intent) {
        int appWidgetId = intent.getIntExtra(EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return;
        String action = intent.getStringExtra(EXTRA_ROW_ACTION);
        if (action == null) action = "noop";
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        switch (action) {
            case "open_pack": {
                String packageId = intent.getStringExtra(EXTRA_PACKAGE_ID);
                if (packageId != null && !packageId.isEmpty()) {
                    WidgetDataStore.setView(context, appWidgetId, "pkg:" + packageId);
                    if (manager.getAppWidgetInfo(appWidgetId) != null) {
                        updateWidget(context, manager, appWidgetId);
                    }
                }
                return;
            }
            case "open_todo": {
                String listId = intent.getStringExtra(EXTRA_LIST_ID);
                if (listId != null && !listId.isEmpty()) {
                    WidgetDataStore.setView(context, appWidgetId, "todo:" + listId);
                    if (manager.getAppWidgetInfo(appWidgetId) != null) {
                        updateWidget(context, manager, appWidgetId);
                    }
                }
                return;
            }
            case "back":
                WidgetDataStore.setView(context, appWidgetId, "root");
                if (manager.getAppWidgetInfo(appWidgetId) != null) {
                    updateWidget(context, manager, appWidgetId);
                }
                return;
            case "toggle_pack": {
                String packageId = intent.getStringExtra(EXTRA_PACKAGE_ID);
                String itemId = intent.getStringExtra(EXTRA_ITEM_ID);
                Boolean checked = WidgetSnapshot.togglePackItem(context, packageId, itemId);
                if (checked != null) {
                    queueToggle(context, "pack", packageId, itemId, null, null, checked.booleanValue());
                    WidgetDataStore.updateAll(context);
                }
                return;
            }
            case "toggle_todo": {
                String listId = intent.getStringExtra(EXTRA_LIST_ID);
                String todoId = intent.getStringExtra(EXTRA_TODO_ID);
                Boolean checked = WidgetSnapshot.toggleTodoItem(context, listId, todoId);
                if (checked != null) {
                    queueToggle(context, "todo", null, null, listId, todoId, checked.booleanValue());
                    WidgetDataStore.updateAll(context);
                }
                return;
            }
            case "noop":
            default:
                return;
        }
    }

    private void queueToggle(Context context, String type, String packageId, String itemId, String listId, String todoId, boolean checked) {
        try {
            JSONObject action = new JSONObject();
            action.put("type", type);
            if (packageId != null) action.put("packageId", packageId);
            if (itemId != null) action.put("itemId", itemId);
            if (listId != null) action.put("listId", listId);
            if (todoId != null) action.put("todoId", todoId);
            action.put("checked", checked);
            WidgetDataStore.appendAction(context, action);
        } catch (JSONException ignored) {
        }
    }

    @Override
    public void onDeleted(Context context, int[] appWidgetIds) {
        if (appWidgetIds != null) {
            for (int appWidgetId : appWidgetIds) {
                WidgetDataStore.clearPage(context, appWidgetId);
            }
        }
        super.onDeleted(context, appWidgetIds);
    }

    private void updateWidget(Context context, AppWidgetManager manager, int appWidgetId) {
        int page = Math.floorMod(WidgetDataStore.getPage(context, appWidgetId), PAGE_COUNT);
        String view = WidgetDataStore.getView(context, appWidgetId);
        if (view == null || view.isEmpty()) view = "root";
        boolean listPage = page == PAGE_PACKING || page == PAGE_TODO;

        JSONObject data = loadData(context);
        RemoteViews views = new RemoteViews(context.getPackageName(), getLayoutRes());
        views.setTextViewText(R.id.widgetDots, DOTS[page]);

        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }

        Intent next = new Intent(context, getClass());
        next.setAction(ACTION_NEXT);
        next.putExtra(EXTRA_APPWIDGET_ID, appWidgetId);
        PendingIntent nextPending = PendingIntent.getBroadcast(context, appWidgetId, next, flags);
        views.setOnClickPendingIntent(R.id.widgetRoot, nextPending);
        views.setOnClickPendingIntent(R.id.widgetNext, nextPending);

        if (listPage) {
            views.setViewVisibility(R.id.widgetSummary, View.GONE);
            views.setViewVisibility(R.id.widgetList, View.VISIBLE);

            Intent adapter = new Intent(context, WidgetListService.class);
            adapter.putExtra(EXTRA_APPWIDGET_ID, appWidgetId);
            adapter.putExtra(EXTRA_PAGE, page);
            adapter.putExtra(EXTRA_VIEW, view);
            adapter.setData(Uri.parse("xingnang://widget/" + appWidgetId + "/" + page + "/" + Uri.encode(view)));
            views.setRemoteAdapter(R.id.widgetList, adapter);

            Intent rowIntent = new Intent(context, getClass());
            rowIntent.setAction(ACTION_ROW);
            rowIntent.putExtra(EXTRA_APPWIDGET_ID, appWidgetId);
            int rowFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                // Collection row fill-in extras need a mutable PendingIntent
                // template on Android 12+.
                rowFlags |= PendingIntent.FLAG_MUTABLE;
            }
            PendingIntent rowPending = PendingIntent.getBroadcast(
                context,
                100000 + appWidgetId,
                rowIntent,
                rowFlags
            );
            views.setPendingIntentTemplate(R.id.widgetList, rowPending);
        } else {
            views.setViewVisibility(R.id.widgetSummary, View.VISIBLE);
            views.setViewVisibility(R.id.widgetList, View.GONE);
            PageContent content = buildContent(data, page);
            views.setTextViewText(R.id.widgetLabel, content.label);
            views.setTextViewText(R.id.widgetValue, content.value);
            views.setTextViewText(R.id.widgetSub, content.sub);
            views.setTextViewText(R.id.widgetLabel2, content.label2);
            views.setTextViewText(R.id.widgetValue2, content.value2);
            views.setTextViewText(R.id.widgetSub2, content.sub2);
        }

        manager.updateAppWidget(appWidgetId, views);
        if (listPage) {
            manager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.widgetList);
        }
    }

    private JSONObject loadData(Context context) {
        try {
            return new JSONObject(WidgetDataStore.load(context));
        } catch (JSONException error) {
            return new JSONObject();
        }
    }

    private PageContent buildContent(JSONObject data, int page) {
        boolean tripActive = data.optBoolean("tripActive", false);
        int tripDays = data.optInt("tripDays", 0);
        String tripRange = data.optString("tripRange", "");
        double totalCny = data.optDouble("totalCny", 0);
        double allowanceCny = data.optDouble("allowanceCny", 0);
        double expenseCny = data.optDouble("expenseCny", 0);

        return new PageContent(
            "出差总天数",
            tripDays + " 天",
            tripActive
                ? (tripRange.isEmpty() ? "本次出差进行中" : tripRange)
                : "还没有进行中的出差",
            "应报销总额",
            money(totalCny),
            tripActive
                ? "补贴 " + money(allowanceCny) + " · 支出 " + money(expenseCny)
                : "去行囊开始一趟出差"
        );
    }

    private String money(double value) {
        return String.format(Locale.CHINA, "¥ %,.2f", value);
    }

    private static final class PageContent {
        final String label;
        final String value;
        final String sub;
        final String label2;
        final String value2;
        final String sub2;

        PageContent(String label, String value, String sub, String label2, String value2, String sub2) {
            this.label = label;
            this.value = value;
            this.sub = sub;
            this.label2 = label2;
            this.value2 = value2;
            this.sub2 = sub2;
        }
    }
}
