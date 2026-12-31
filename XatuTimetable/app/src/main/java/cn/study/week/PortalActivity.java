package cn.study.week;

import android.app.*;
import android.os.*;
import android.content.Intent;
import android.net.Uri;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import com.google.gson.*;
import java.io.*;


public final class PortalActivity extends Activity {
    private static final String JW="jwgl2018.xatu.edu.cn";
    private WebView web;
    private LinearLayout layout;
    private final java.util.ArrayDeque<WebView> parents=new java.util.ArrayDeque<>();
    private boolean asking, examMode;
    private Button importNow, draftButton;
    private boolean refreshBatch;
    private boolean manualRead;
    private String entry(){return examMode?"/eams/stdExamTable.action":"/eams/courseTableForStd.action";}
    private TextView status,host;
    private String script;
    private boolean campus,closed;
    private int generation, attempts;
    private static boolean school(Uri u) {
        String h=u.getHost();
        return h!=null && u.getUserInfo()==null && ("https".equals(u.getScheme()) &&
            (h.equals("xatu.edu.cn") || h.endsWith(".xatu.edu.cn")));
    }
    private boolean canNavigate(Uri u) {
        return ("https".equalsIgnoreCase(u.getScheme()) && u.getHost()!=null && !u.getHost().isEmpty() && u.getUserInfo()==null)
                || (campus && http(u));
    }
    private boolean http(Uri u) {
        return "http".equals(u.getScheme()) && JW.equals(u.getHost()) &&
            u.getUserInfo()==null && (u.getPort()==-1||u.getPort()==80) &&
            u.getPath()!=null;
    }
    private Button action(String title,View.OnClickListener click) {
        Button b=new Button(this); b.setText(title); b.setOnClickListener(click); return b;
    }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        examMode=getIntent().getBooleanExtra("exam",false);

        try(InputStream in=getAssets().open(examMode?"exams.js":"collect.js")) {
            script=new java.util.Scanner(in,"UTF-8").useDelimiter("\\A").next();
        } catch(IOException e) {finish();return;}
        layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);
        layout.setFitsSystemWindows(true);
        LinearLayout bar=new LinearLayout(this);
        bar.addView(action("返回应用",v->returnToApp()));
        if(Build.VERSION.SDK_INT>=33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::returnToApp);
        }
        bar.addView(action("统一登录",v->web.loadUrl("https://ehall.xatu.edu.cn/")));
        bar.addView(action(examMode?"我的考试":"校内教务",v->{
            Uri page=Uri.parse(web.getUrl()==null?"":web.getUrl());
            if(JW.equals(page.getHost()) && canNavigate(page)) {
                web.loadUrl(page.getScheme()+"://"+JW+entry());
            }else if(campus) web.loadUrl("http://"+JW+entry());
            else confirmCampus("http://"+JW+entry());
        }));
        bar.addView(action("重试",v->{
            if(examMode)script=script.replace("false /*auto*/","true /*auto*/");
            if(web.getUrl()!=null && JW.equals(Uri.parse(web.getUrl()).getHost()))
                web.loadUrl(Uri.parse(web.getUrl()).getScheme()+"://"+JW+entry());
            else web.reload();
        }));
        for(int n=0;n<bar.getChildCount();n++){
            Button tab=(Button)bar.getChildAt(n);
            tab.setLayoutParams(new LinearLayout.LayoutParams(0,-2,n==3?0.75f:1f));
            tab.setTextSize(14);tab.setPadding(2,0,2,0);
            if(n==0)tab.setTextColor(0xff155a50);
        }
        layout.addView(bar);
        host=new TextView(this);status=new TextView(this);
        for(TextView t:new TextView[]{host,status}) {t.setPadding(24,8,24,8);layout.addView(t);}
        if(examMode){
            LinearLayout tools=new LinearLayout(this);
            importNow=action("重读所选批次",v->{
                Uri here=Uri.parse(web.getUrl()==null?"":web.getUrl());
                if(!JW.equals(here.getHost()) || !canNavigate(here)){status.setText("请先进入教务系统的我的考试页面。");return;}
                attempts=0;manualRead=false;refreshBatch=true;poll(++generation);
            });
            importNow.setTextColor(0xff155a50);
            draftButton=action("导入待定科目",v->{
                attempts=0;manualRead=true;poll(++generation);
            });
            draftButton.setEnabled(false);
            tools.addView(importNow,new LinearLayout.LayoutParams(0,-2,1));
            tools.addView(draftButton,new LinearLayout.LayoutParams(0,-2,1));
            layout.addView(tools);
        }
        web=new WebView(this);layout.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(layout);
        configure();
        web.loadUrl("https://ehall.xatu.edu.cn/");
    }
    private void configure() {
        WebSettings settings=web.getSettings();
        settings.setSupportMultipleWindows(true);
        web.setWebChromeClient(new WebChromeClient(){
            @Override public boolean onCreateWindow(WebView opener,boolean dialog,boolean gesture,android.os.Message result){
                if(closed || opener!=web || !gesture || parents.size()>=3){
                    status.setText("未打开新窗口，请直接点上方「校内教务」。");
                    return false;
                }
                generation++;
                parents.push(opener);
                opener.setVisibility(View.GONE);
                web=new WebView(PortalActivity.this);
                layout.addView(web,new LinearLayout.LayoutParams(-1,0,1));
                configure();
                host.setText("新窗口");
                status.setText("正在打开，请稍候。若未加载，请点返回。");
                ((WebView.WebViewTransport)result.obj).setWebView(web);
                result.sendToTarget();
                return true;
            }
            @Override public void onCloseWindow(WebView page){
                if(!closed && web==page && !parents.isEmpty())backPage();
            }
        });
        settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);
        settings.setBuiltInZoomControls(true);settings.setDisplayZoomControls(false);
        settings.setUseWideViewPort(true);settings.setLoadWithOverviewMode(true);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req) {
                Uri u=req.getUrl();
                if(canNavigate(u) || "about:blank".equals(u.toString())) return false;
                if(v!=web || !req.isForMainFrame())return true;
                if(http(u) && "GET".equals(req.getMethod())){
                    confirmCampus(u.toString());
                }else if("http".equals(u.getScheme()) && u.getUserInfo()==null && u.getHost()!=null &&
                    u.getHost().endsWith(".xatu.edu.cn") && u.getPort()==-1 && "GET".equals(req.getMethod())){
                    String https=u.buildUpon().scheme("https").build().toString();
                    if(https.equals(v.getUrl())) status.setText("门户返回了明文链接，请点「校内教务」。");
                    else v.loadUrl(https);
                }else{
                    status.setText("此跳转无法在应用内打开，请点「校内教务」直接进入。");
                }
                return true;
            }
            @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap icon) {
                if(v!=web || "about:blank".equals(url))return;
                manualRead=false;
                if(examMode)draftButton.setEnabled(false);
                generation++;
                Uri u=Uri.parse(url);
                if(!canNavigate(u)) {v.stopLoading();status.setText("未打开该链接，请点「校内教务」。");return;}
                host.setText(u.getScheme()+"://"+u.getHost());
                host.setTextColor(school(u)?0xff146751:0xffa23515);
                if(!school(u) && !http(u)) {
                    status.setText("外部页面，请核对上方域名。");
                    return;
                }
                if(examMode){status.setText(http(u)?"HTTP 网页，请勿输入密码。请打开「我的考试」。":"登录后进入教学管理信息系统 → 我的考试。");return;}
                status.setText(http(u)?"明文连接，请勿输入密码。仅在已登录时查看学生课表。":"请本人登录，进入教务系统 → 我的课表 → 学生课表。");
            }
            @Override public void onPageFinished(WebView v,String url) {
                if(closed || v!=web || !url.equals(v.getUrl()))return;
                Uri u=Uri.parse(url);
                if(JW.equals(u.getHost()) && (school(u)||campus&&http(u))) {
                    attempts=0;poll(++generation);
                }
            }
            @Override public void onReceivedError(WebView v,WebResourceRequest req,WebResourceError error) {
                if(v==web && req.isForMainFrame()){generation++;status.setText("连接失败，请检查校园网或使用文件导入。");}
            }
        });
    }
    @Override public void onBackPressed(){returnToApp();}
    private void returnToApp(){
        if(closed || isFinishing())return;
        closed=true;
        generation++;
        setResult(RESULT_CANCELED);
        finish();
    }
    private void backPage(){
        if(parents.isEmpty()){finish();return;}
        generation++;
        WebView old=web;
        web=parents.pop();
        layout.removeView(old);old.destroy();
        web.setVisibility(View.VISIBLE);
        Uri u=Uri.parse(web.getUrl()==null?"":web.getUrl());
        host.setText(u.getHost());
        host.setTextColor(school(u)?0xff146751:0xffa23515);
        status.setText("已返回上一页。");
        if(JW.equals(u.getHost()) && canNavigate(u)){attempts=0;poll(generation);}
    }
    private void confirmCampus(String target) {
        if(asking || closed)return;
        asking=true;
        final WebView current=web;
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("校内教务使用 HTTP")
            .setMessage("该地址不加密，课表及会话信息可能被查看或篡改。只在可信校园网且已有教务登录状态时继续。若要求输入密码，请返回统一登录或使用文件导入。")
            .setNegativeButton("取消",(d,i)->{if(current==web && !parents.isEmpty())backPage();}).setPositiveButton(examMode?"查看本人考试":"查看本人课表",(d,i)->{
                if(web==current && !closed){campus=true;web.loadUrl(target);}
            }).create();
        dialog.setOnDismissListener(d->asking=false);
        dialog.setOnCancelListener(d->{if(current==web && !parents.isEmpty())backPage();});
        dialog.show();
    }
    private void poll(int id) {
        if(closed||generation!=id)return;
        if(examMode && attempts>0 && attempts%12==0)status.setText("等待考试安排。请确认学期，打开我的考试列表。");
        String run=refreshBatch?script.replace("false /*refresh*/","true /*refresh*/"):script;
        refreshBatch=false;
        web.evaluateJavascript(run,raw->{
            if(closed||generation!=id)return;
            String value;
            try {value=JsonParser.parseString(raw).getAsString();}
            catch(RuntimeException e){value="error";}
            if(examMode){
                if(value.startsWith("draft:")){
                    String payload=value.substring(6);
                    if(manualRead){
                        closed=true;setResult(RESULT_OK,new Intent().putExtra("draftRows",payload));finish();return;
                    }
                    status.setText("当前只有课程名，未识别到考试时间。请切换考试批次，或先导入待定科目。");
                    draftButton.setEnabled(true);
                    if(++attempts<150) web.postDelayed(()->poll(id),1200);
                    return;
                }
                draftButton.setEnabled(false);
                if(!value.equals("reading"))manualRead=false;
                if(value.startsWith("exams:")){
                    closed=true;
                    setResult(RESULT_OK,new Intent().putExtra("examRows",value.substring(6)));finish();return;
                }
                switch(value){
                    case "query":status.setText("正在查询教务考试日期、时间和考场…");break;
                    case "network":status.setText("考试查询失败，请检查网络后点重读所选批次。");break;
                    case "noTable":status.setText("未返回考试表，请检查登录状态或切换学期。");break;
                    case "refreshing":status.setText("已重新选择当前批次，正在等待教务返回。");break;
                    case "pick":status.setText("请先在网页中选择具体考试批次。");break;
                    case "opening":script=script.replace("true /*auto*/","false /*auto*/");status.setText("正在打开我的考试…");break;
                    case "reading":status.setText("正在核对考试时间和地点…");break;
                    case "login":status.setText("请通过统一登录进入教务系统。");break;
                    case "empty":status.setText("未找到有明确日期和时间的考试，请检查学期或切换考试批次。");break;
                    case "large":status.setText("考试条目过多，请缩小查询范围。");return;
                    default:status.setText("请打开「我的考试」，选择学期和批次。只读取当前页。");
                }
                if(++attempts<150) web.postDelayed(()->poll(id),1200);
                else status.setText("未识别考试列表，请点重试。已有提醒未更改。");
                return;
            }
            if(value.startsWith("table:")){
                String source=value.substring(6);
                try{
                    Courses.parse(source);
                    closed=true;
                    setResult(RESULT_OK,new Intent().putExtra("schedule",source));finish();
                }catch(IllegalArgumentException e){status.setText(e.getMessage());}
                return;
            }
            switch(value) {
                case "student":status.setText("请选择学生课表。");break;
                case "loading":status.setText("正在读取整学期课表，无需切换教学周。");break;
                case "semester":status.setText("未识别学期，请切换学期或点重试。");break;
                case "missing":status.setText("未找到本人课表信息，请点重试或重新登录。");break;
                case "error":status.setText("教务请求失败，请检查校园网后点重试。");return;
                case "format":status.setText("教务返回的课表格式有变化，原课表已保留。");return;
                case "login":status.setText("需要登录。请使用校方 HTTPS 统一登录，原课表已保留。");return;
                case "wait":break;
                default:status.setText("未收到完整课表，原数据已保留。请检查学期后重试或导入文件。");return;
            }
            if(++attempts<150) web.postDelayed(()->poll(id),1200);
            else status.setText("等待超时，请打开学生课表后点重试。");
        });
    }
    @Override public void onDestroy() {
        closed=true;
        if(web!=null){web.stopLoading();((ViewGroup)web.getParent()).removeView(web);web.destroy();}
        while(!parents.isEmpty()){WebView old=parents.pop();layout.removeView(old);old.destroy();}
        super.onDestroy();
    }
}








