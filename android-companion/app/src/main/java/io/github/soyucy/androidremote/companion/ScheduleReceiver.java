package io.github.soyucy.androidremote.companion;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class ScheduleReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        TaskLog.write(context, "alarm_received", intent.getAction());
        if ("weekday_alarm".equals(intent.getAction())) TaskScheduler.get(context).logDelivery(intent);
        if ("weekday_alarm".equals(intent.getAction()) || DiagnosticSchedule.ACTION.equals(intent.getAction())) {
            try { CompanionService.startFromSchedule(context, intent); }
            catch (RuntimeException e) {
                TaskLog.write(context, "service_start_error", e.toString());
                // Reconcile keeps the appointment pending so a later service start can recover it.
                TaskScheduler.get(context).reconcile(false, "receiver_recovery");
            }
        } else TaskScheduler.get(context).reconcile(false, intent.getAction());
    }
}
