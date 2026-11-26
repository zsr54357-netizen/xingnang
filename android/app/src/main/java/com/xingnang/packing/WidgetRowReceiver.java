package com.xingnang.packing;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Receives direct clicks from rows in the widget's list. */
public class WidgetRowReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        WidgetProviderBase.handleRowAction(context, intent);
    }
}
