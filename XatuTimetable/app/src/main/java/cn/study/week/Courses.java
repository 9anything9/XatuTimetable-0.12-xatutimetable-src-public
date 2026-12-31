package cn.study.week;

import com.github.xatutimetable.timetableview.Schedule;
import com.github.xatutimetable.timetableview.Time;
import com.google.gson.*;
import java.util.*;

public final class Courses {
    public static final int WEEK_LIMIT = 53;
    public static final class Lesson {
        public final String name, teacher, room;
        public final int day, start, end;
        public final SortedSet<Integer> weeks = new TreeSet<>();
        Lesson(JsonObject o) {
            name = field(o,"name");
            teacher = field(o,"teacher");
            room = field(o,"room");
            if(name.isEmpty()) throw new IllegalArgumentException();
            day = number(o.get("day"),7);
            start = number(o.get("start"),16);
            end = number(o.get("end"),16);
            if(start > end) throw new IllegalArgumentException();
            for(JsonElement w : o.getAsJsonArray("weeks")) weeks.add(number(w,WEEK_LIMIT));
            if(weeks.isEmpty()) throw new IllegalArgumentException();
        }
        public Schedule sticker() {
            Schedule s = new Schedule();
            s.setClassTitle(name);
            s.setProfessorName(teacher);
            s.setClassPlace(room);
            s.setDay(day-1);
            s.setStartTime(new Time(start,0));
            s.setEndTime(new Time(end+1,0));
            return s;
        }
        public String details() {
            return name+"  ·  周"+"一二三四五六日".charAt(day-1)+"  "+start+"–"+end+" 节\n"
                +(room.isEmpty() ? "地点待定" : room)+"  "+teacher+"\n教学周  "+weeks;
        }
    }

    private static int number(JsonElement value, int max) {
        if(!value.getAsJsonPrimitive().isNumber() || !value.getAsString().matches("[1-9][0-9]?"))
            throw new IllegalArgumentException();
        int x = value.getAsInt();
        if(x>max) throw new IllegalArgumentException();
        return x;
    }
    private static String field(JsonObject o,String key) {
        if(!o.has(key)) return "";
        JsonPrimitive v=o.getAsJsonPrimitive(key);
        if(!v.isString() || v.getAsString().length()>120) throw new IllegalArgumentException();
        return v.getAsString().trim();
    }

    // Validate the entire import before the activity offers to replace its previous data.
    public static List<Lesson> parse(String raw) {
        JsonArray rows;
        if(raw.contains("new TaskActivity")) rows=Eams.parse(raw);
        else try {
            rows=raw.trim().startsWith("[") ? JsonParser.parseString(raw).getAsJsonArray() : table(raw);
        } catch(RuntimeException ex) {
            throw new IllegalArgumentException("请使用课程 JSON 数组或带表头的制表符分隔明细，不能直接导入登录页或课表截图。");
        }
        if(rows.size()==0 || rows.size()>500) throw new IllegalArgumentException("需包含 1 至 500 条课程记录。");
        List<Lesson> result = new ArrayList<>();
        for(JsonElement e:rows) {
            try {result.add(new Lesson(e.getAsJsonObject()));}
            catch(RuntimeException ex) {
                throw new IllegalArgumentException("第 "+(result.size()+1)+" 条课程有误，请检查课程名、星期、节次（1–16）和周次（1–53）。");
            }
        }
        return result;
    }

    // A separate input for copied, row-oriented spreadsheets. No HTML or script evaluation.
    static JsonArray table(String raw) {
        String[] lines=raw.replace("\uFEFF","").split("\\r?\\n");
        List<String> headers=Arrays.asList(lines[0].split("\\t",-1));
        int title=headers.indexOf("课程名称"), day=headers.indexOf("星期"), periods=headers.indexOf("节次"),
            weeks=headers.indexOf("周次"), teacher=headers.indexOf("教师"), room=headers.indexOf("教室");
        if(title<0 || day<0 || periods<0 || weeks<0) throw new IllegalArgumentException();
        JsonArray rows=new JsonArray();
        for(int i=1;i<lines.length;i++) {
            if(lines[i].trim().isEmpty()) continue;
            String[] f=lines[i].split("\\t",-1);
            JsonObject o=new JsonObject();
            o.addProperty("name",f[title]);
            if(teacher>=0) o.addProperty("teacher",f[teacher]);
            if(room>=0) o.addProperty("room",f[room]);
            String d=f[day].trim().replaceFirst("^(星期|周)","").replace("天","日");
            int index="一二三四五六日".indexOf(d);
            if(d.length()!=1) throw new IllegalArgumentException();
            o.addProperty("day",index<0 ? Integer.parseInt(d) : index+1);
            int[] p=range(f[periods].trim().replaceFirst("^第","").replaceFirst("节$",""),16);
            o.addProperty("start",p[0]); o.addProperty("end",p[1]);
            JsonArray ws=new JsonArray();
            for(String group:f[weeks].split("[、，,]",-1)) {
                group=group.trim().replace("（","(").replace("）",")");
                int parity=group.endsWith("(单)")?1:group.endsWith("(双)")?0:-1;
                String part=group.replaceFirst("\\([单双]\\)$","").replaceFirst("周$","").replaceFirst("^第","");
                int[] bounds=range(part, WEEK_LIMIT);
                int before=ws.size();
                for(int w=bounds[0];w<=bounds[1];w++) if(parity<0 || w%2==parity) ws.add(w);
                if(ws.size()==before) throw new IllegalArgumentException();
            }
            o.add("weeks",ws);
            rows.add(o);
        }
        return rows;
    }
    static int[] range(String value,int max) {
        if(!value.matches("[0-9]{1,2}([-~至][0-9]{1,2})?")) throw new IllegalArgumentException();
        String[] a=value.split("[-~至]");
        int first=Integer.parseInt(a[0]),last=Integer.parseInt(a[a.length-1]);
        if(first<1 || first>last || last>max) throw new IllegalArgumentException();
        return new int[]{first,last};
    }
    public static List<Lesson> filter(List<Lesson> all,int week) {
        List<Lesson> list=new ArrayList<>();
        for(Lesson c:all) if(c.weeks.contains(week)) list.add(c);
        list.sort(Comparator.comparingInt(c->c.day*100+c.start));
        return list;
    }
}

