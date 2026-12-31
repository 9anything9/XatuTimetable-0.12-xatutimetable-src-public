package cn.study.week;

import com.google.gson.*;
import java.util.*;
import java.util.regex.*;

/** XATU EAMS HTML text only. No browser, eval, or network access. */
final class Eams {
    private static final Pattern TEACHER=Pattern.compile("\\bname\\s*:\\s*(\"(?:[^\"\\\\]++|\\\\.)*\")");
    private static final Pattern PERIOD=Pattern.compile("index\\s*=\\s*(\\d+)\\s*\\*\\s*unitCount\\s*\\+\\s*(\\d+)\\s*;");
    private static final Pattern UNITS=Pattern.compile("var\\s+unitCount\\s*=\\s*(\\d+)\\s*;");
    private static final Pattern ACT=Pattern.compile("activity\\s*=\\s*new\\s+TaskActivity\\(\\s*actTeacherId\\.join\\(','\\),\\s*actTeacherName\\.join\\(','\\),\\s*");
    private static final Pattern ARG=Pattern.compile("(\"(?:[^\"\\\\]++|\\\\.)*+\")\\s*,\\s*");
    private static void require(boolean condition) {
        if(!condition) throw new IllegalArgumentException();
    }
    static JsonArray parse(String raw) {
        try {return extract(raw);}
        catch(RuntimeException e) {
            throw new IllegalArgumentException("课表响应不完整或格式已变化，请复制整个学期的响应正文。原课表已保留。");
        }
    }
    private static JsonArray extract(String raw) {
        Matcher unit=UNITS.matcher(raw);
        require(unit.find());
        int count=Integer.parseInt(unit.group(1));
        require(count>0 && count<=16);
        int stop=raw.indexOf(".marshalTable(",unit.end());
        require(stop>0 && raw.indexOf("fillTable(",stop)>stop);
        String body=raw.substring(unit.end(),stop);
        String[] blocks=body.split("var\\s+actTeachers\\s*=\\s*");
        require(blocks.length>1 && blocks.length<=501);
        JsonArray rows=new JsonArray();
        int slots=0;
        for(int b=1;b<blocks.length;b++) {
            String block=blocks[b];
            int endList=block.indexOf("];");
            require(endList>=0);
            Set<String> names=new LinkedHashSet<>();
            Matcher teacher=TEACHER.matcher(block.substring(0,endList));
            while(teacher.find()) names.add(JsonParser.parseString(teacher.group(1)).getAsString());
            Matcher act=ACT.matcher(block);
            require(act.find());
            Matcher arg=ARG.matcher(block);
            int pos=act.end();
            String[] fields=new String[5];
            for(int i=0;i<fields.length;i++) {
                arg.region(pos,block.length());
                require(arg.lookingAt());
                fields[i]=JsonParser.parseString(arg.group(1)).getAsString();
                pos=arg.end();
            }
            String title=fields[1].replaceFirst("\\([A-Za-z0-9_-]+\\.\\d+\\)$","");
            String mask=fields[4];
            require(mask.matches("0[01]{52}"));
            JsonArray weeks=new JsonArray();
            for(int i=1;i<mask.length();i++) if(mask.charAt(i)=='1') weeks.add(i);
            require(weeks.size()>0);
            SortedSet<Integer> times=new TreeSet<>();
            Matcher p=PERIOD.matcher(block.substring(pos));
            while(p.find()) {
                int day=Integer.parseInt(p.group(1)), period=Integer.parseInt(p.group(2));
                require(day>=0 && day<7 && period>=0 && period<count);
                require(times.add(day*count+period));
                slots++;
            }
            require(!times.isEmpty());
            JsonObject row=null;
            int last=-2;
            for(int t:times) {
                if(t!=last+1 || t/count!=last/count) {
                    row=new JsonObject();
                    row.addProperty("name",title);
                    row.addProperty("day",t/count+1);
                    row.addProperty("start",t%count+1);
                    row.addProperty("room",fields[3]);
                    row.addProperty("teacher",String.join("、",names));
                    row.add("weeks",weeks);
                    rows.add(row);
                }
                row.addProperty("end",t%count+1);
                last=t;
            }
        }
        require(body.split("new\\s+TaskActivity\\s*\\(",-1).length==blocks.length);
        require(body.split("\\]\\s*=\\s*activity\\s*;",-1).length==slots+1);
        return rows;
    }
}
