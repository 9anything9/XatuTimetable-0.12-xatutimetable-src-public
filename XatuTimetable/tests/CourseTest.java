import cn.study.week.Courses;
import cn.study.week.Courses.Lesson;
import com.google.gson.Gson;
import com.github.xatutimetable.timetableview.Schedule;
import java.nio.file.*;
import java.util.*;

public class CourseTest {
    static int count;
    static void check(boolean value) {
        if(!value) throw new AssertionError("Failed test "+(count+1));
        count++;
    }
    static void reject(String value) {
        try { Courses.parse(value); throw new AssertionError("Bad input accepted"); }
        catch(IllegalArgumentException expected) { count++; }
    }
    public static void main(String[] args) throws Exception {
        String demo=Files.readString(Path.of(args[0]));
        List<Lesson> all=Courses.parse(demo);
        check(all.size()==3);
        check(Courses.filter(all,1).get(0).name.equals("示例课程甲"));
        check(Courses.filter(all,2).get(0).name.equals("示例课程乙"));
        check(Courses.filter(all,2).size()==2);
        check(Courses.filter(all,6).isEmpty());
        Schedule sun=Courses.filter(all,5).get(1).sticker();
        check(sun.getDay()==6 && sun.getStartTime().getHour()==9 && sun.getEndTime().getHour()==11);
        String header="星期\t节次\t课程名称\t周次\t教室\t教师\n";
        List<Lesson> pasted=Courses.parse(header+"周日\t15-16\t实验\t2-8周(双),11,13-15周（单）\tA101\t老师\n");
        check(pasted.get(0).weeks.toString().equals("[2, 4, 6, 8, 11, 13, 15]"));
        check(pasted.get(0).sticker().getEndTime().getHour()==17);
        check(pasted.get(0).sticker().getProfessorName().equals("老师"));
        check(Courses.parse(new Gson().toJson(pasted)).get(0).details().equals(pasted.get(0).details()));
        reject("[]");
        reject("<html>login</html>");
        reject(header+"周一\t1-2\t实验\t");
        reject(header+"周一\t1-2\t实验\t1-3,???");
        reject(header+"周二\t2-1\t实验\t2");
        reject(header+"周二\t16-17\t实验\t2");
        reject(header+"周八\t1-2\t实验\t2");
        reject(header+"周一\t1-2\t实验\t54");
        reject(demo.replace("\"weeks\"","\"invalid\""));
        reject(demo.replace("\"day\": 7","\"day\": 8"));
        check(Courses.filter(all,2).size()==2);
        String html="var unitCount = 12; var actTeachers = [{id:1,name:\"示例教师\",lab:false}];\n"
            +"activity = new TaskActivity(actTeacherId.join(','),actTeacherName.join(','),\"01\",\"示例课(ABC.01)\",\"1\",\"A101\",\"0101"+"0".repeat(49)+"\",null,null);\n"
            +"index =2*unitCount+4; table0.activities[index][0]=activity;\n"
            +"index =2*unitCount+5; table0.activities[index][0]=activity;\n"
            +"index =6*unitCount+11; table0.activities[index][0]=activity;\n"
            +"table0.marshalTable(2,1,26); fillTable(table0,7,12,0);";
        List<Lesson> realFormat=Courses.parse(html);
        check(realFormat.size()==2);
        check(realFormat.get(0).day==3 && realFormat.get(0).start==5 && realFormat.get(0).end==6);
        check(realFormat.get(1).day==7 && realFormat.get(1).end==12);
        check(realFormat.get(0).weeks.toString().equals("[1, 3]") && realFormat.get(0).teacher.equals("示例教师"));
        reject(html.replace("6*unitCount+11","6*unitCount+12"));
        reject(html.replace("marshalTable","broken"));
        System.out.println("PASS: "+count+" checks");
    }
}

