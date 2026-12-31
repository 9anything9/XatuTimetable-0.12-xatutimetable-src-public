package cn.study.week;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import com.google.gson.*;
import java.util.*;

public final class Exam {
    public String title = "";
    public String date = "";      // yyyy-MM-dd
    public String time = "";      // HH:mm-HH:mm
    public String place = "";
    public long startMillis;

    public Exam() {}

    public String details() {
        StringBuilder s = new StringBuilder(title.isEmpty() ? "考试" : title);
        if (!date.isEmpty()) s.append("\n").append(date);
        if (!time.isEmpty()) s.append("  ").append(time);
        if (!place.isEmpty()) s.append("\n").append(place);
        return s.toString();
    }

    public String countdown() {
        long diff = startMillis - System.currentTimeMillis();
        if (diff < 0) return "已结束";
        long days = diff / 86400000L;
        long hours = (diff % 86400000L) / 3600000L;
        if (days >= 1) return days + " 天后";
        if (hours >= 1) return hours + " 小时后";
        return "即将开始";
    }

    // ---------- 持久化 ----------
    public static final String STORE = "exams";
    private static final String KEY = "list";

    public static List<Exam> load(Context c) {
        SharedPreferences p = c.getSharedPreferences(STORE, Context.MODE_PRIVATE);
        String raw = p.getString(KEY, "[]");
        try {
            JsonArray arr = JsonParser.parseString(raw).getAsJsonArray();
            List<Exam> list = new ArrayList<>();
            for (JsonElement e : arr) {
                try { list.add(new Gson().fromJson(e, Exam.class)); } catch (RuntimeException ignore) {}
            }
            list.sort(Comparator.comparingLong(x -> x.startMillis));
            return list;
        } catch (RuntimeException ex) {
            return new ArrayList<>();
        }
    }

    public static void save(Context c, List<Exam> list) {
        list.sort(Comparator.comparingLong(x -> x.startMillis));
        cancelAll(c);
        c.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit()
            .putString(KEY, new Gson().toJson(list)).apply();
        schedule(c, list);
    }

    // ---------- 提醒调度：考前 1 天与考前 30 分钟 ----------
    public static final String ACTION_REMIND = "cn.study.week.EXAM_REMIND";
    private static final long[] OFFSETS = { 86400000L, 1800000L };

    public static PendingIntent pending(Context c, Exam e, int slot) {
        Intent i = new Intent(c, ExamReceiver.class).setAction(ACTION_REMIND);
        i.putExtra("title", e.title);
        i.putExtra("date", e.date);
        i.putExtra("time", e.time);
        i.putExtra("place", e.place);
        int code = (int) (Math.abs(e.title.hashCode() * 31L + e.startMillis / 60000) % 100000) * 2 + slot;
        int flag = PendingIntent.FLAG_UPDATE_CURRENT;
        if (android.os.Build.VERSION.SDK_INT >= 23) flag |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, code, i, flag);
    }

    public static void schedule(Context c, List<Exam> list) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        long now = System.currentTimeMillis();
        for (Exam e : list) {
            for (int s = 0; s < OFFSETS.length; s++) {
                long when = e.startMillis - OFFSETS[s];
                if (when <= now) continue;
                PendingIntent pi = pending(c, e, s);
                if (android.os.Build.VERSION.SDK_INT >= 23)
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
                else
                    am.set(AlarmManager.RTC_WAKEUP, when, pi);
            }
        }
    }

    public static void cancelAll(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        for (Exam e : load(c)) {
            for (int s = 0; s < OFFSETS.length; s++) am.cancel(pending(c, e, s));
        }
    }

    // ---------- JSON 解析 ----------
    // 支持字段：name/title/course（课程名，必填）、date（yyyy-MM-dd，必填）、
    //          time（HH:mm 或 HH:mm-HH:mm，可选）、place/room（地点，可选）
    public static List<Exam> parseJson(String raw) {
        JsonArray arr;
        try {
            String s = raw == null ? "" : raw.trim().replaceFirst("^\uFEFF", "");
            // 允许单个对象包成数组
            if (s.startsWith("{")) s = "[" + s + "]";
            arr = JsonParser.parseString(s).getAsJsonArray();
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("请粘贴考试 JSON 数组，例如：\n[{\"name\":\"高等数学\",\"date\":\"2027-01-04\",\"time\":\"10:20-12:20\",\"place\":\"教2-301\"}]");
        }
        if (arr.size() == 0 || arr.size() > 200)
            throw new IllegalArgumentException("需包含 1 至 200 条考试记录。");
        List<Exam> result = new ArrayList<>();
        for (int i = 0; i < arr.size(); i++) {
            try {
                result.add(from(arr.get(i).getAsJsonObject()));
            } catch (RuntimeException ex) {
                throw new IllegalArgumentException("第 " + (i + 1) + " 条考试格式有误，请检查课程名与日期（yyyy-MM-dd）。");
            }
        }
        result.sort(Comparator.comparingLong(x -> x.startMillis));
        return result;
    }

    private static Exam from(JsonObject o) {
        Exam e = new Exam();
        e.title = first(o, "name", "title", "course", "kcmc");
        if (e.title.isEmpty()) throw new IllegalArgumentException();
        e.place = first(o, "place", "room", "location", "kdd");
        e.date = normDate(first(o, "date", "examDate", "ksrq"));
        if (e.date.isEmpty()) throw new IllegalArgumentException();
        e.time = normTime(first(o, "time", "examTime", "kssj"));
        int[] hm = startTime(e.time);
        e.startMillis = dateMillis(e.date, hm[0], hm[1]);
        if (e.startMillis == 0) throw new IllegalArgumentException();
        return e;
    }

    private static String first(JsonObject o, String... keys) {
        for (String k : keys) {
            if (o.has(k) && !o.get(k).isJsonNull()) {
                String v = o.get(k).getAsString().trim();
                if (!v.isEmpty()) return v.length() > 120 ? v.substring(0, 120) : v;
            }
        }
        return "";
    }

    private static String pad(int n) { return n < 10 ? "0" + n : "" + n; }

    private static String normDate(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern
            .compile("(20\\d{2})\\s*[-/.年]\\s*(\\d{1,2})\\s*[-/.月]\\s*(\\d{1,2})").matcher(s);
        if (!m.find()) return "";
        int y = Integer.parseInt(m.group(1)), mo = Integer.parseInt(m.group(2)), d = Integer.parseInt(m.group(3));
        if (mo < 1 || mo > 12 || d < 1 || d > 31) return "";
        String out = y + "-" + pad(mo) + "-" + pad(d);
        Calendar c = Calendar.getInstance(); c.clear();
        c.set(y, mo - 1, d);
        if (c.get(Calendar.MONTH) != mo - 1 || c.get(Calendar.DAY_OF_MONTH) != d) return "";
        return out;
    }

    private static String normTime(String s) {
        if (s.isEmpty()) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern
            .compile("(\\d{1,2})\\s*[:：]\\s*(\\d{2})\\s*[-~—–至到]?\\s*(\\d{1,2})?\\s*[:：]?\\s*(\\d{2})?").matcher(s);
        if (!m.find()) return "";
        int sh = Integer.parseInt(m.group(1)), sm = Integer.parseInt(m.group(2));
        if (sh > 23 || sm > 59) return "";
        String start = pad(sh) + ":" + pad(sm);
        String end = "";
        if (m.group(3) != null && m.group(4) != null && !m.group(4).isEmpty()) {
            int eh = Integer.parseInt(m.group(3)), em = Integer.parseInt(m.group(4));
            if (eh <= 23 && em <= 59) end = "-" + pad(eh) + ":" + pad(em);
        }
        return start + end;
    }

    private static int[] startTime(String time) {
        if (time.isEmpty()) return new int[]{9, 0};
        String[] p = time.split("[-:：]");
        return new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1])};
    }

    private static long dateMillis(String date, int hour, int minute) {
        try {
            String[] p = date.split("-");
            Calendar c = Calendar.getInstance();
            c.clear();
            c.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]), hour, minute, 0);
            return c.getTimeInMillis();
        } catch (RuntimeException ex) { return 0; }
    }
}

