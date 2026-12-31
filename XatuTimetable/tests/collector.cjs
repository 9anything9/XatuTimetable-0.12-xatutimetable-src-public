const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const code=fs.readFileSync(__dirname+'/../app/src/main/assets/collect.js','utf8');
async function test(){
  const fields={'setting.kind':{value:'std'}, startWeek:{value:''}, ids:{value:'555'},'semester.id':{value:'888'}};
  const form={elements:{namedItem:n=>fields[n]}};
  let hits=0;
  const result=process.argv[2]?fs.readFileSync(process.argv[2],'utf8'):'<script>var unitCount=12; new TaskActivity();</script>';
  const win={location:{hostname:'jwgl2018.xatu.edu.cn',pathname:'/eams/courseTableForStd.action'},frames:[],
    document:{forms:{namedItem:()=>form},querySelector:()=>null,getElementById:n=>({
      courseTableType:fields['setting.kind'],startWeek:fields.startWeek,contentDiv:{children:[{}],querySelector:()=>null}
    })[n]},
    fetch:async (url,opts)=>{
      assert.equal(url,'/eams/courseTableForStd!courseTable.action');
      assert.equal(opts.method,'POST');assert.equal(new URLSearchParams(opts.body).get('startWeek'),'');
      assert.equal(new URLSearchParams(opts.body).get('ids'),'555');
      assert.equal(new URLSearchParams(opts.body).get('semester.id'),'888');
      hits++;
      return {ok:true,text:async()=>result};
    }};
  const read=()=>vm.runInNewContext(code,{window:win,URLSearchParams});
  fields.startWeek.value='7';
  fields['setting.kind'].value='class';assert.equal(read(),'student');
  fields['setting.kind'].value='std';win.document.querySelector=()=>true;assert.equal(read(),'login');
  win.document.querySelector=()=>null;assert.equal(hits,0);
  assert.equal(read(),'loading');assert.equal(read(),'loading');
  await new Promise(r=>setImmediate(r));
  const text=read();assert.ok(text.startsWith('table:var unitCount'));
  assert.equal(hits,1);
  if(process.argv[3])fs.writeFileSync(process.argv[3],text.slice(6));
  const initial='jQuery("#example").semesterCalendar({empty:"false",onChange:"",value:"888"},"searchTable()");function searchTable(){if(jQuery("#courseTableType").val()=="std"){bg.form.addInput(form,"ids","555");}else{bg.form.addInput(form,"ids","666");}}';
  fields.ids.value=fields['semester.id'].value='';
  win.document.scripts=[{textContent:initial}];
  win.document.getElementById=n=>n==='courseTableType'?fields['setting.kind']:null;
  assert.equal(read(),'loading');
  await new Promise(r=>setImmediate(r));
  assert.ok(read()===text);assert.equal(hits,2);
  delete win.__weekRead;
  win.document.scripts=[];
  const post=win.fetch;
  win.fetch=async(url,opts)=>url==='/eams/courseTableForStd.action'?{ok:true,text:async()=>initial}:post(url,opts);
  assert.equal(read(),'loading');
  await new Promise(r=>setImmediate(r));
  assert.ok(read()===text);assert.equal(hits,3);
  win.document.forms.namedItem=()=>null;
  win.document.links=[{textContent:"我的课表"}];
  win.fetch=async(url,opts)=>url==='/eams/courseTableForStd.action'?
    {ok:true,text:async()=>opts.method==='POST'?initial:'<html></html>'}:post(url,opts);
  assert.equal(read(),'loading');
  await new Promise(r=>setImmediate(r));
  assert.ok(read()===text);assert.equal(hits,4);
  console.log('PASS collector: login, student, week, fields, single POST, response');
}
test().catch(e=>{console.error(e);process.exitCode=1});


