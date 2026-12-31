package cn.study.week;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public final class ExamReceiver extends BroadcastReceiver {
    public static final String CHANNEL = "exam_remind";

    @Override public void onReceive(Context c, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            Exam.schedule(c, Exam.load(c));
            return;
        }
        if (!Exam.ACTION_REMIND.equals(intent.getAction())) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "考试提醒", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("考试前的提醒通知");
            ch.enableVibration(true);
            nm.createNotificationChannel(ch);
        }
        String title = intent.getStringExtra("title");
        String date = intent.getStringExtra("date");
        String time = intent.getStringExtra("time");
        String place = intent.getStringExtra("place");
        StringBuilder body = new StringBuilder();
        if (date != null && !date.isEmpty()) body.append(date);
        if (time != null && !time.isEmpty()) body.append(" ").append(time);
        if (place != null && !place.isEmpty()) body.append("\n").append(place);
        String exam = title == null || title.isEmpty() ? "考试" : title;

        Intent open = new Intent(c, MainActivity.class);
        open.putExtra("tab", "exam");
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flag = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flag |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(c, 77, open, flag);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(c, CHANNEL);
        else b = new Notification.Builder(c);
        b.setSmallIcon(R.drawable.notebook)
         .setContentTitle("考试提醒 · " + exam)
         .setContentText(body.toString().replace("\n", "  "))
         .setStyle(new Notification.BigTextStyle().bigText(body.toString()))
         .setContentIntent(pi)
         .setAutoCancel(true)
         .setPriority(Notification.PRIORITY_HIGH);
        if (Build.VERSION.SDK_INT < 26) b.setVibrate(new long[]{0, 300, 200, 300});
        nm.notify((int) (System.currentTimeMillis() / 1000), b.build());
    }
}
