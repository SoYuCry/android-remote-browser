package io.github.soyucy.androidremote.companion;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/** One persisted random appointment and at most one automatic attempt per weekday window. */
final class TaskScheduler {
    private static TaskScheduler instance;
    private final Context context;
    private final SharedPreferences prefs;
    private final AlarmManager alarms;
    private String error = "";
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ScheduleWindow.ZONE);
    static synchronized TaskScheduler get(Context c) {
        if (instance == null) instance = new TaskScheduler(c.getApplicationContext());
        return instance;
    }
    private TaskScheduler(Context c) {
        context = c;
        prefs = c.createDeviceProtectedStorageContext().getSharedPreferences("weekday_schedule", 0);
        alarms = c.getSystemService(AlarmManager.class);
    }
    synchronized boolean enabled() { return prefs.getBoolean("enabled", false); }
    boolean permitted() { return Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms(); }
    synchronized void setEnabled(boolean value) {
        if (!prefs.edit().putBoolean("enabled", value).commit()) { error = "保存设置失败"; return; }
        reconcile(false);
    }
    private PendingIntent alarm() {
        return PendingIntent.getBroadcast(context, 1745, new Intent(context, ScheduleReceiver.class).setAction("weekday_alarm"), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    private void registerAlarm(long trigger, long due, String reason, String source) {
        String id = UUID.randomUUID().toString();
        long registeredAt = System.currentTimeMillis();
        long registeredElapsed = SystemClock.elapsedRealtime();
        Intent intent = new Intent(context, ScheduleReceiver.class).setAction("weekday_alarm")
                .putExtra("alarmId", id).putExtra("alarmDue", due).putExtra("alarmTrigger", trigger)
                .putExtra("alarmRegisteredAt", registeredAt).putExtra("alarmRegisteredElapsed", registeredElapsed);
        TaskLog.write(context, "alarm_register_request", "id=" + id + " source=" + source
                + " reason=" + reason + " due=" + due + " trigger=" + trigger
                + " registeredAt=" + registeredAt + " registeredElapsed=" + registeredElapsed);
        try {
            // Keep the existing PendingIntent identity and replacement behavior. UPDATE_CURRENT
            // updates its extras too: a received ID is a metadata snapshot, not proof that an
            // already queued broadcast originated from that particular registration.
            PendingIntent operation = PendingIntent.getBroadcast(context, 1745, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, operation);
            TaskLog.write(context, "alarm_registered", "id=" + id + " due=" + due + " trigger=" + trigger);
        } catch (SecurityException e) {
            error = "请开启定时执行权限";
            TaskLog.write(context, "alarm_register_error", "id=" + id + " error=" + e);
        }
    }
    private void cancelAlarm(String reason, String source) {
        alarms.cancel(alarm());
        TaskLog.write(context, "alarm_cancelled", "source=" + source + " reason=" + reason);
    }
    synchronized void logDelivery(Intent intent) {
        long now = System.currentTimeMillis();
        long elapsed = SystemClock.elapsedRealtime();
        long registeredAt = intent.getLongExtra("alarmRegisteredAt", 0);
        long registeredElapsed = intent.getLongExtra("alarmRegisteredElapsed", 0);
        long trigger = intent.getLongExtra("alarmTrigger", 0);
        TaskLog.write(context, "alarm_delivery", "id=" + intent.getStringExtra("alarmId")
                + " payloadDue=" + intent.getLongExtra("alarmDue", 0) + " payloadTrigger=" + trigger
                + " currentDue=" + prefs.getLong("due", 0) + " receivedAt=" + now
                + " receivedElapsed=" + elapsed + " registeredAt=" + registeredAt
                + " registeredElapsed=" + registeredElapsed
                + " triggerOffsetMs=" + (trigger == 0 ? "unknown" : Long.toString(now - trigger))
                + " clockDeltaMs=" + (registeredAt == 0 ? "unknown" : Long.toString(
                        (now - registeredAt) - (elapsed - registeredElapsed)))
                + " enabled=" + enabled() + " accessibility=" + (QuickActionService.current() != null));
    }
    synchronized void reconcile(boolean allowRun) {
        reconcile(allowRun, "caller");
    }
    synchronized void reconcile(boolean allowRun, String source) {
        error = "";
        if (!enabled()) { cancelAlarm("disabled", source); return; }
        if (!permitted()) { error = "请开启定时执行权限"; TaskLog.write(context, "schedule_permission_missing", "source=" + source); return; }
        long now = System.currentTimeMillis();
        long due = prefs.getLong("due", 0);
        TaskLog.write(context, "schedule_check", "source=" + source + " allowRun=" + allowRun
                + " now=" + now + " due=" + due + " untilDueMs=" + (due - now)
                + " interactive=" + context.getSystemService(android.os.PowerManager.class).isInteractive());
        String handled = ScheduleWindow.normalize(prefs.getString("handled", ""));
        if (due != 0 && (!ScheduleWindow.inWindow(due) || ScheduleWindow.key(due).compareTo(handled) <= 0)) due = 0;
        // Upgrade once: retain an existing afternoon appointment unless a morning window comes first.
        if (!prefs.getBoolean("two_windows", false)) {
            long candidate = ScheduleWindow.next(now, handled, new SecureRandom());
            if (candidate != 0 && (due == 0 || (candidate < due && !ScheduleWindow.key(candidate).equals(ScheduleWindow.key(due))))) due = candidate;
            if (!prefs.edit().putBoolean("two_windows", true).putString("handled", handled)
                    .putLong("due", due).commit()) { error = "保存任务状态失败"; return; }
        }
        if (due != 0 && now >= due) {
            String day = ScheduleWindow.key(due);
            TaskLog.write(context, "schedule_due", day + " due=" + due + " lateMs=" + (now - due) + " allowRun=" + allowRun);
            if (allowRun) {
                // A cold process may receive the alarm before accessibility has rebound.
                // Wait only while this appointment remains eligible; no action has been claimed yet.
                if (QuickActionService.current() == null) {
                    error = "等待快捷操作无障碍服务";
                    registerAlarm(now + 60_000, due, "accessibility_retry", source);
                    return;
                }
                if (!ScheduleWindow.canExecute(due, now)) {
                    error = "等待下一个可执行工作日";
                    registerAlarm(now + 60_000, due, "calendar_retry", source);
                    return;
                }
                // Claim before launching: process death cannot replay a partially completed action.
                if (!prefs.edit().putString("handled", day).putLong("due", 0)
                        .putString("last", label(day) + " 已触发；若无后续结果，任务可能被系统中断").commit()) { error = "保存任务状态失败"; return; }
                TaskLog.write(context, "schedule_claim", day);
                if (!ScheduleWindow.inWindow(now)) TaskLog.write(context, "schedule_late_execution",
                        day + " due=" + due + " lateMs=" + (now - due));
                int result = QuickActionController.get(context).start("schedule-" + day);
                if (result != 202) record("schedule-" + day, result == 409 ? "失败：已有操作正在执行" : "失败：无障碍服务不可用或飞书未安装");
                handled = day;
                due = 0;
            }
        }
        if (due == 0) {
            due = ScheduleWindow.next(now, handled, new SecureRandom());
            TaskLog.write(context, "schedule_next", "due=" + due);
            if (!prefs.edit().putLong("due", due).commit()) { error = "保存执行时间失败"; return; }
        }
        if (due == 0) {
            cancelAlarm("calendar_unavailable", source);
            error = "后续工作日日历待更新，自动任务暂停";
            return;
        }
        registerAlarm(Math.max(due, now + 1000), due, "appointment", source);
    }
    synchronized void record(String id, String result) {
        if (!id.startsWith("schedule-")) return;
        if (!ScheduleWindow.normalize(id.substring(9)).equals(ScheduleWindow.normalize(prefs.getString("handled", "")))) return;
        TaskLog.write(context, "schedule_result", id + " " + result);
        prefs.edit().putString("last", label(id.substring(9)) + " " + result).commit();
    }
    private static String label(String key) {
        String normalized = ScheduleWindow.normalize(key);
        return normalized.substring(0, 10) + (normalized.endsWith("/0") ? " 上午" : " 下午");
    }
    synchronized String description() {
        String next = prefs.getLong("due", 0) == 0 ? "待安排" : FORMAT.format(Instant.ofEpochMilli(prefs.getLong("due", 0)));
        return (enabled() ? "已开启" : "已关闭") + " · 北京时间中国大陆工作日 08:35–08:50、17:50–18:05，每个时段随机一次\n"
                + (enabled() ? "下次：" + next + "\n" : "")
                + (!error.isEmpty() ? error + "\n" : enabled() && !permitted() ? "请开启定时执行权限\n" : "")
                + "最近结果：" + prefs.getString("last", "暂无") + "\n按2026年官方日历排除放假日，调休上班日照常执行；预约任务延迟后继续执行，直到成功。";
    }
}
