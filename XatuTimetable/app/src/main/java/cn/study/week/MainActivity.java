package cn.study.week;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import com.github.xatutimetable.timetableview.*;
import com.google.gson.Gson;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity {
    private static final int PICK=12, PICK_EXAM=22, NOTIFY_REQ=31;

    private List<Courses.Lesson> all=new ArrayList<>();
    private List<Exam> exams=new ArrayList<>();
    private SharedPreferences data;
    private TimetableView grid;
    private int week;
    private boolean demo;
    private boolean examPage;
    private GestureDetector gesture;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.main);
        View root=findViewById(android.R.id.content);
        if(android.os.Build.VERSION.SDK_INT>=35) {
            root.setOnApplyWindowInsetsListener((view,insets)->{
                android.graphics.Insets b=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                view.setPadding(b.left,b.top,b.right,b.bottom);
                return insets;
            });
            root.requestApplyInsets();
        }
        data=getSharedPreferences("courses",MODE_PRIVATE);
        week=data.getInt("week",1);
        grid=findViewById(R.id.grid);
        findViewById(R.id.prev).setOnClickListener(v->show(week-1));
        findViewById(R.id.next).setOnClickListener(v->show(week+1));
        findViewById(R.id.week).setOnClickListener(v->chooseWeek());
        findViewById(R.id.load).setOnClickListener(v->importMenu());
        findViewById(R.id.source).setOnClickListener(v->source());
        findViewById(R.id.home_course).setOnClickListener(v->switchPage(false));
        findViewById(R.id.tab_course).setOnClickListener(v->switchPage(false));
        findViewById(R.id.tab_exam).setOnClickListener(v->switchPage(true));
        findViewById(R.id.exam_online).setOnClickListener(v->
            startActivityForResult(new Intent(this,PortalActivity.class).putExtra("exam",true),23));
        findViewById(R.id.exam_import).setOnClickListener(v->importExamMenu());
        findViewById(R.id.exam_add).setOnClickListener(v->editExam(null));
        findViewById(R.id.exam_clear).setOnClickListener(v->clearExams());
        gesture=new GestureDetector(this,new GestureDetector.SimpleOnGestureListener(){
            @Override public boolean onFling(MotionEvent a,MotionEvent b,float vx,float vy){
                float dx=b.getX()-a.getX(),dy=b.getY()-a.getY();
                if(Math.abs(dx)>80 && Math.abs(dx)>Math.abs(dy)*1.5){
                    switchPage(dx<0);
                    return true;
                }
                return false;
            }
        });
        root.setOnTouchListener((v,e)->gesture.onTouchEvent(e));
        try {
            demo=!data.contains("lessons");
            all=Courses.parse(demo ? read(getAssets().open("demo.json")) : data.getString("lessons",""));
        } catch(Exception ex) {message("读取失败","请重新导入课表。");}
        show(week);
        exams=Exam.load(this);
        renderExams();
        if("exam".equals(getIntent().getStringExtra("tab"))) switchPage(true);
    }

    @Override public void onBackPressed(){
        if(examPage) switchPage(false);
        else super.onBackPressed();
    }
    private Object examBack;
    private void switchPage(boolean toExam) {
        if(android.os.Build.VERSION.SDK_INT>=33 && toExam!=examPage){
            if(toExam){
                android.window.OnBackInvokedCallback callback=()->switchPage(false);
                examBack=callback;
                getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,callback);
            }else if(examBack!=null){
                getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback((android.window.OnBackInvokedCallback)examBack);
                examBack=null;
            }
        }
        examPage=toExam;
        findViewById(R.id.home_course).setVisibility(toExam?View.VISIBLE:View.GONE);
        findViewById(R.id.page_course).setVisibility(toExam?View.GONE:View.VISIBLE);
        findViewById(R.id.page_exam).setVisibility(toExam?View.VISIBLE:View.GONE);
        findViewById(R.id.source).setVisibility(toExam?View.GONE:View.VISIBLE);
        findViewById(R.id.load).setVisibility(toExam?View.GONE:View.VISIBLE);
        ((TextView)findViewById(R.id.title)).setText(toExam?"考试提醒":"一周课表");
        TextView tc=findViewById(R.id.tab_course),te=findViewById(R.id.tab_exam);
        tc.setTextColor(toExam?0xff7C8C87:0xff155A50);
        te.setTextColor(toExam?0xff155A50:0xff7C8C87);
        tc.setTypeface(null,toExam?Typeface.NORMAL:Typeface.BOLD);
        te.setTypeface(null,toExam?Typeface.BOLD:Typeface.NORMAL);
        if(toExam) renderExams();
    }

    private Set<String> pendingTitles(){
        return new TreeSet<>(data.getStringSet("pendingExamTitles",Collections.emptySet()));
    }
    private void savePending(Set<String> titles){
        data.edit().putStringSet("pendingExamTitles",new HashSet<>(titles)).apply();
    }
    private void previewPending(String payload){
        try{
            String[] titles=new Gson().fromJson(com.google.gson.JsonParser.parseString(payload)
                    .getAsJsonObject().get("titles"),String[].class);
            if(titles==null || titles.length==0 || titles.length>200)throw new IllegalArgumentException();
            Set<String> selected=new TreeSet<>();
            new AlertDialog.Builder(this).setTitle("选择待定科目（暂不提醒）")
                .setMultiChoiceItems(titles,null,(dialog,index,checked)->{
                    if(checked)selected.add(titles[index]);else selected.remove(titles[index]);
                }).setNegativeButton("取消",null).setPositiveButton("导入所选",(dialog,index)->{
                    Set<String> allPending=pendingTitles();
                    allPending.addAll(selected);
                    for(Exam saved:exams)allPending.remove(saved.title);
                    savePending(allPending);switchPage(true);
                }).show();
        }catch(RuntimeException error){message("未导入","没有可用的科目。");}
    }
    private void drawPending(LinearLayout list,Set<String> pending){
        if(pending.isEmpty())return;
        TextView hint=new TextView(this);
        hint.setText("时间待定 · 点击补全日期和时间后开启提醒");
        hint.setPadding(24,24,24,16);hint.setTextColor(0xff536560);list.addView(hint);
        for(String title:pending){
            LinearLayout row=new LinearLayout(this);
            Button name=new Button(this);name.setText(title);name.setAllCaps(false);
            name.setOnClickListener(v->{Exam draft=new Exam();draft.title=title;editExam(draft);});
            row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            Button remove=new Button(this);remove.setText("移除");
            remove.setOnClickListener(v->{Set<String> next=pendingTitles();next.remove(title);savePending(next);renderExams();});
            row.addView(remove);list.addView(row);
        }
    }
    private void renderExams() {
        LinearLayout list=findViewById(R.id.exam_list);
        list.removeAllViews();
        exams=Exam.load(this);
        ((TextView)findViewById(R.id.exam_summary)).setText(exams.isEmpty()
            ?"从教务系统导入本人考试安排":"共 "+exams.size()+" 场考试 · 考前 1 天和 30 分钟提醒");
        Set<String> pending=pendingTitles();
        for(Exam saved:exams)pending.remove(saved.title);
        savePending(pending);
        if(!pending.isEmpty())((TextView)findViewById(R.id.exam_summary)).setText(exams.size()+" 场已安排 · "+pending.size()+" 门待定");
        if(exams.isEmpty() && pending.isEmpty()){
            TextView tip=new TextView(this);
            tip.setText("还没有考试安排。\n点「教务一键导入」，登录后打开「我的考试」。\n也可以导入 JSON 或手动添加。");
            tip.setTextColor(0xff536560);tip.setTextSize(14);
            tip.setPadding(24,36,24,24);
            list.addView(tip);
            return;
        }
        for(Exam e:exams){
            View item=LayoutInflater.from(this).inflate(R.layout.exam_item,list,false);
            ((TextView)item.findViewById(R.id.exam_title)).setText(e.title);
            StringBuilder when=new StringBuilder();
            if(!e.date.isEmpty()) when.append(e.date);
            if(!e.time.isEmpty()) when.append("  ").append(e.time);
            ((TextView)item.findViewById(R.id.exam_when)).setText(when.toString());
            ((TextView)item.findViewById(R.id.exam_place)).setText(e.place.isEmpty()?"地点待定":e.place);
            ((TextView)item.findViewById(R.id.exam_count)).setText(e.countdown());
            item.setOnClickListener(v->editExam(e));
            item.findViewById(R.id.exam_del).setOnClickListener(v->{
                List<Exam> next=new ArrayList<>(exams);next.remove(e);
                Exam.save(this,next);renderExams();
            });
            list.addView(item);
        }
        drawPending(list,pending);
    }

    private String examKey(Exam e){
        return e.title.trim().replaceAll("\\s+","")+"|"+e.startMillis;
    }
    private void previewOnline(String raw){
        try{
            com.google.gson.JsonObject result=com.google.gson.JsonParser.parseString(raw).getAsJsonObject();
            List<Exam> found=Exam.parseJson(result.getAsJsonArray("rows").toString());
            int skipped=result.get("skipped").getAsInt();
            Map<String,Exam> merged=new LinkedHashMap<>();
            for(Exam old:Exam.load(this))merged.put(examKey(old),old);
            int added=0,changed=0;
            StringBuilder rows=new StringBuilder();
            for(Exam e:found){
                if(e.time.isEmpty())throw new IllegalArgumentException();
                Exam old=merged.get(examKey(e));
                if(old==null)added++;
                else{
                    if(e.place.isEmpty())e.place=old.place;
                    if(e.time.length()==5 && old.time.startsWith(e.time))e.time=old.time;
                    if(!e.place.equals(old.place)||!e.time.equals(old.time))changed++;
                }
                merged.put(examKey(e),e);
                rows.append("\n\n").append(e.details());
            }
            String summary="本页 "+found.size()+" 场，新增 "+added+" 场，更新 "+changed+" 场。"
                +(skipped>0?"\n跳过 "+skipped+" 行，请核对未定时间的考试。":"")
                +"\n保留其他提醒。若考试改期，请删除旧场次。";
            new AlertDialog.Builder(this).setTitle("核对考试安排").setMessage(summary+rows)
                .setNegativeButton("取消",null).setPositiveButton("确认导入",(d,i)->{
                    Exam.save(this,new ArrayList<>(merged.values()));
                    switchPage(true);
                    if(android.os.Build.VERSION.SDK_INT>=33 &&
                        checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=PackageManager.PERMISSION_GRANTED)
                        requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},NOTIFY_REQ);
                }).show();
        }catch(RuntimeException ex){message("未更改考试安排","无法识别完整考试时间，请检查教务页面。");}
    }
    private void importExamMenu() {
        if(android.os.Build.VERSION.SDK_INT>=33 &&
            checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},NOTIFY_REQ);
        }
        String[] options={"选择考试 JSON 文件","粘贴考试 JSON","查看 JSON 格式"};
        new AlertDialog.Builder(this).setTitle("导入考试").setItems(options,(d,i)->{
            if(i==0) startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK_EXAM);
            if(i==1) {
                EditText input=new EditText(this);
                input.setHint("[{\"name\":\"高等数学\",\"date\":\"2027-01-04\",\"time\":\"10:20-12:20\",\"place\":\"教2-301\"}]");
                input.setMaxLines(8);input.setSaveEnabled(false);
                new AlertDialog.Builder(this).setTitle("粘贴考试 JSON").setView(input)
                    .setPositiveButton("预览",(a,b)->previewExams(input.getText().toString()))
                    .setNegativeButton("取消",null).show();
            }
            if(i==2) message("考试 JSON 格式",
                "考试用 JSON 数组表示，每项一场考试：\n\n"
                +"[{\"name\":\"高等数学\",\"date\":\"2027-01-04\",\"time\":\"10:20-12:20\",\"place\":\"教2-301\"},\n"
                +" {\"name\":\"大学英语\",\"date\":\"2027-01-05\",\"time\":\"10:20-12:20\",\"place\":\"教1-401\"}]\n\n"
                +"字段说明：\n"
                +"· name（或 title / course）：课程名，必填\n"
                +"· date：考试日期 yyyy-MM-dd，必填\n"
                +"· time：HH:mm 或 HH:mm-HH:mm，可选，默认 09:00\n"
                +"· place（或 room）：地点，可选\n\n"
                +"确认后会在考前 1 天与考前 30 分钟通知你。");
        }).show();
    }

    private void previewExams(String text) {
        try {
            List<Exam> found=Exam.parseJson(text);
            StringBuilder s=new StringBuilder("共 "+found.size()+" 场考试，确认后覆盖现有考试提醒并设定通知：\n");
            for(int i=0;i<found.size();i++){
                Exam e=found.get(i);
                s.append("\n").append(i+1).append(". ").append(e.title)
                 .append("  ").append(e.date).append(" ").append(e.time)
                 .append(e.place.isEmpty()?"":"  "+e.place);
            }
            new AlertDialog.Builder(this).setTitle("核对考试安排").setMessage(s.toString())
                .setNegativeButton("取消",null).setPositiveButton("保存并提醒",(d,i)->{
                    Exam.save(this,found);renderExams();
                    message("已保存","已添加 "+found.size()+" 场考试，将在考前 1 天与考前 30 分钟通知你。");
                }).show();
        } catch(IllegalArgumentException ex) {
            message("未更改考试安排",ex.getMessage());
        }
    }

    private void editExam(Exam src) {
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(24,12,24,4);
        EditText title=field(form,"考试名称（如 高等数学）",src==null?"":src.title);
        EditText date=field(form,"日期 yyyy-MM-dd",src==null?"":src.date);
        EditText time=field(form,"时间 HH:mm-HH:mm",src==null?"":src.time);
        EditText place=field(form,"地点（可选）",src==null?"":src.place);
        new AlertDialog.Builder(this).setTitle(src==null?"添加考试":"编辑考试").setView(form)
            .setNegativeButton("取消",null).setPositiveButton("保存",(d,i)->{
                String dt=date.getText().toString().trim(),tm=time.getText().toString().trim();
                if(!dt.matches("\\d{4}-\\d{2}-\\d{2}")){message("日期格式有误","请按 yyyy-MM-dd 填写，例如 2026-01-12。");return;}
                if(!tm.matches("([01]?\\d|2[0-3]):[0-5]\\d(-([01]?\\d|2[0-3]):[0-5]\\d)?")){message("时间格式有误","请填写开始时间，例如 08:30 或 08:30-10:30。");return;}
                int sh=9,sm=0;
                if(tm.matches("\\d{1,2}:\\d{2}.*")){
                    try{String[] a=tm.split("[:：-]");sh=Integer.parseInt(a[0]);sm=Integer.parseInt(a[1]);}catch(Exception ignore){}
                }
                Exam e=new Exam();
                e.title=title.getText().toString().trim();if(e.title.isEmpty())e.title="考试";
                e.date=dt;e.time=tm;e.place=place.getText().toString().trim();
                String[] p=dt.split("-");
                Calendar c=Calendar.getInstance();c.clear();
                c.set(Integer.parseInt(p[0]),Integer.parseInt(p[1])-1,Integer.parseInt(p[2]),sh,sm,0);
                c.setLenient(false);
                try{e.startMillis=c.getTimeInMillis();}catch(IllegalArgumentException invalid){message("日期有误","请核对月份和日期。");return;}
                if(src!=null && src.startMillis==0){Set<String> rest=pendingTitles();rest.remove(src.title);savePending(rest);}
                List<Exam> next=new ArrayList<>(exams);
                if(src!=null)next.remove(src);
                next.add(e);
                Exam.save(this,next);renderExams();
            }).show();
    }
    private EditText field(LinearLayout form,String hint,String value){
        EditText t=new EditText(this);t.setHint(hint);t.setText(value);
        t.setSingleLine(true);t.setTextSize(14);form.addView(t);return t;
    }

    private void clearExams(){
        if(exams.isEmpty() && pendingTitles().isEmpty())return;
        new AlertDialog.Builder(this).setTitle("清空全部考试提醒？")
            .setNegativeButton("取消",null).setPositiveButton("清空",(d,i)->{
                savePending(Collections.emptySet());Exam.save(this,new ArrayList<>());renderExams();
            }).show();
    }

    private void chooseWeek() {
        NumberPicker p=new NumberPicker(this);
        p.setMinValue(1); p.setMaxValue(Courses.WEEK_LIMIT); p.setValue(week);
        new AlertDialog.Builder(this).setTitle("选择教学周").setView(p)
            .setPositiveButton("确定",(d,i)->{p.clearFocus();show(p.getValue());})
            .setNegativeButton("取消",null).show();
    }

    private void show(int w) {
        week=w;
        data.edit().putInt("week",week).apply();
        ((Button)findViewById(R.id.week)).setText("第 "+w+" 周  ▾");
        findViewById(R.id.prev).setEnabled(w>1);
        findViewById(R.id.next).setEnabled(w<Courses.WEEK_LIMIT);
        grid.removeAll();
        List<Courses.Lesson> list=Courses.filter(all,w);
        String status=demo ? "模拟课表 · 未连接教务" : "本机课表 · 已保存";
        ((TextView)findViewById(R.id.summary)).setText(status+(list.isEmpty()?"  /  本周无课":"  /  本周 "+list.size()+" 次课"));
        Map<Integer,String> descriptions=new HashMap<>();
        for(int i=0;i<list.size();) {
            Courses.Lesson c=list.get(i);
            Schedule s=c.sticker();
            int end=c.end, j=i+1;
            StringBuilder details=new StringBuilder(c.details());
            while(j<list.size() && list.get(j).day==c.day && list.get(j).start<=end) {
                Courses.Lesson extra=list.get(j++);
                end=Math.max(end,extra.end);
                details.append("\n\n").append(extra.details());
            }
            if(j>i+1) {
                s.setClassTitle((j-i)+" 门重叠"); s.setClassPlace("点开查看");
                s.setEndTime(new Time(end+1,0));
            }
            descriptions.put(descriptions.size(),details.toString());
            grid.add(new ArrayList<>(Collections.singletonList(s)));
            i=j;
        }
        grid.setOnStickerSelectEventListener((id,items)->message("第 "+week+" 周 · 课程详情",descriptions.get(id)));
    }

    private void source() {
        startActivityForResult(new Intent(this,PortalActivity.class),14);
    }
    private void importMenu() {
        String[] options={"选择教务响应、JSON 或 TSV 文件","粘贴课表明细","查看导入格式","清除本地数据并恢复示例"};
        new AlertDialog.Builder(this).setTitle("导入课表").setItems(options,(d,i)->{
            if(i==0) startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK);
            if(i==1) {
                EditText input=new EditText(this);
                input.setHint("粘贴教务响应正文、JSON 或表格");
                input.setMaxLines(8);input.setSaveEnabled(false);
                new AlertDialog.Builder(this).setTitle("粘贴课表").setView(input)
                    .setPositiveButton("预览",(a,b)->preview(input.getText().toString()))
                    .setNegativeButton("取消",null).show();
            }
            if(i==2) message("导入格式","西安工业大学教务可直接导入包含 TaskActivity 的整学期响应正文（TXT 或 HTML）。\n\n表格需以制表符分列，表头为课程名称、星期、节次、周次，可选教师、教室。示例为周一、3-4、1-16周(单)。每行一段连续课程。\n\nJSON 数组示例\n[{\"name\":\"示例课\",\"day\":1,\"start\":3,\"end\":4,\"weeks\":[1,3,5]}]\n\n仅支持 1–16 节。不要粘贴登录页或账号信息。");
            if(i==3) new AlertDialog.Builder(this).setTitle("清除已导入的课表？")
                .setNegativeButton("取消",null).setPositiveButton("清除",(a,b)->{data.edit().clear().apply();recreate();}).show();
        }).show();
    }
    private String read(InputStream stream) throws IOException {
        if(stream==null) throw new IOException();
        try(InputStream in=stream;ByteArrayOutputStream buf=new ByteArrayOutputStream()) {
            byte[] b=new byte[4096]; int n;
            while((n=in.read(b))!=-1) {
                if(buf.size()+n>524288) throw new IOException();
                buf.write(b,0,n);
            }
            return buf.toString("UTF-8").replaceFirst("^\uFEFF","");
        }
    }
    @Override protected void onActivityResult(int code,int result,Intent intent) {
        super.onActivityResult(code,result,intent);
        if(code==23){
            switchPage(true);
            if(result==RESULT_OK && intent!=null && intent.hasExtra("draftRows"))previewPending(intent.getStringExtra("draftRows"));
            if(result==RESULT_OK && intent!=null && intent.hasExtra("examRows"))previewOnline(intent.getStringExtra("examRows"));
            return;
        }
        if(code==14 && result==RESULT_OK && intent!=null && intent.hasExtra("schedule")) {
            preview(intent.getStringExtra("schedule"));return;
        }
        if(code==PICK_EXAM && result==RESULT_OK && intent!=null && intent.getData()!=null) {
            Uri uri=intent.getData();
            new Thread(()->{
                try {
                    String text=read(getContentResolver().openInputStream(uri));
                    runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()) previewExams(text);});
                } catch(Exception ex) {
                    runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()) message("文件读取失败","请选择 512 KB 内的 UTF-8 JSON 文件。原考试安排已保留。");});
                }
            }).start();
            return;
        }
        if(code==PICK && result==RESULT_OK && intent!=null && intent.getData()!=null) {
            Uri uri=intent.getData();
            new Thread(()->{
                try {
                    String text=read(getContentResolver().openInputStream(uri));
                    runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()) preview(text);});
                } catch(Exception ex) {
                    runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()) message("文件读取失败","请选择 512 KB 内的 UTF-8 文本。原课表已保留。");});
                }
            }).start();
        }
    }
    private void preview(String text) {
        try {
            if(text.length()>524288) throw new IllegalArgumentException("内容过长。");
            List<Courses.Lesson> parsed=Courses.parse(text);
            int first=Courses.WEEK_LIMIT;
            for(Courses.Lesson c:parsed) first=Math.min(first,c.weeks.first());
            int target=first;
            StringBuilder sample=new StringBuilder("共 "+parsed.size()+" 条，确认后替换本机课表。\n");
            for(int j=0;j<Math.min(3,parsed.size());j++) sample.append("\n").append(parsed.get(j).details()).append("\n");
            new AlertDialog.Builder(this).setTitle("核对课程").setMessage(sample.toString())
                .setNegativeButton("取消",null).setPositiveButton("确认导入",(d,i)->{
                    data.edit().putString("lessons",new Gson().toJson(parsed)).apply();
                    all=parsed; demo=false; show(target);
                }).show();
        } catch(IllegalArgumentException ex) {message("未更改原课表",ex.getMessage());}
    }
    private void message(String title,String body) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(body).setPositiveButton("知道了",null).show();
    }
}



