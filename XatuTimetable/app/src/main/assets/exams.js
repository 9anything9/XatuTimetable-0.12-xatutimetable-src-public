(function collect(win) {
  if(win.location.hostname!=='jwgl2018.xatu.edu.cn' || !win.location.pathname.startsWith('/eams/'))return 'wait';
  const clean=s=>String(s||'').replace(/\s+/g,' ').trim();
  const seen=new Map(), pending=new Set();
  let batchMissing=false,batchControl=null;
  let menu,unresolved=0,found=false,login=false;
  function visit(w,depth){
    if(depth>4)return;
    let doc;
    try {doc=w.document;}catch(_){return;}
    if(doc.querySelector('input[type=password]')) {login=true;return;}
    for(const a of doc.links){
      if(!menu && clean(a.textContent)==='我的考试' && a.getClientRects().length &&
        (!a.target || ['_self','_parent','_top'].includes(a.target)) && a.origin===win.location.origin &&
        a.pathname.startsWith('/eams/') && a.getAttribute('href')!=='#')menu=a;
    }
    const examPage=/考试批次|考试安排|考试场次/.test((doc.body && doc.body.innerText)||'');
    const exact=doc.querySelector('select#examBatchId, select[name="examBatch.id"]');
    if(exact)batchControl=exact;
    for(const select of doc.querySelectorAll('select')){
      const label=clean(select.previousElementSibling && select.previousElementSibling.innerText);
      const labelCell=clean(select.parentElement && select.parentElement.previousElementSibling && select.parentElement.previousElementSibling.innerText);
      if(!/考试批次|考试场次/.test(label+labelCell) && !/exam.*(batch|type|turn)|batch/i.test(select.name||select.id) &&
        !/考试批次|考试场次/.test((select.parentElement && select.parentElement.innerText)||''))continue;
      if(!batchControl && /examBatch/i.test(select.id||select.name))batchControl=select;
      if(!select.value || /^[.。…]+$/.test(clean((select.selectedOptions[0] && select.selectedOptions[0].textContent))))batchMissing=true;
    }
    parseTables(doc,examPage,false);
    for(let i=0;i<w.frames.length;i++)visit(w.frames[i],depth+1);
  }
  function parseTables(doc,examPage,detached){
    for(const table of doc.querySelectorAll('table')){
      if(!detached && !table.getClientRects().length)continue;
      const rows=Array.from(table.rows);
      let cols=null;
      for(const tr of rows){
        const cells=Array.from(tr.cells,c=>clean(c.innerText||c.textContent));
        if(!cells.length || (!detached && !tr.getClientRects().length))continue;
        if(!cols){
          const find=re=>cells.findIndex(v=>re.test(v.replace(/[\s：:*]/g,'')));
          const title=find(/^(课程名称|考试课程名称|课程名|考试课程|考试科目|考试名称|科目名称|课程|科目)$/);
          const date=find(/^(考试日期|日期|考试日|考试年月日)$/);
          const time=find(/^(考试时间|考试安排|考试时间及地点|考试时间和地点|考试日期及时间|考试起止时间|考试时间段|时间|起止时间|考试安排时间|开考时间|开始时间|考试时段)$/);
          const place=find(/^(考试地点|考场名称|考场信息|考场位置|教室名称|考试教室|考场地点|考场|地点|教室|考试场地|考场安排)$/);
          const end=find(/^(结束时间|考试结束时间)$/);
          if(title>=0 && (time>=0 || date>=0 || (examPage && find(/^(课程序号|课程代码|课程类别)$/)>=0)) && (examPage || place>=0 || /考试|开考/.test(cells.join('')))){
            cols={title,date,time,place,end};found=true;
          }
          continue;
        }
        const c=cols,name=cells[c.title];
        if(cells.length<2 || !name || /取消|已停考/.test(cells.join(' ')))continue;
        if(c.time<0 && c.date<0 && !detached){pending.add(name);continue;}
        if(name.length>120 || name==='课程名称' || /暂无数据|没有数据|^合计/.test(name))continue;
        const dateText=c.time>=0 ? [cells[c.date],cells[c.time],cells[c.end]].join(' ') : cells.join(' ');
        const d=dateText.match(/(20\d{2})\s*[-/.年]\s*(\d{1,2})\s*[-/.月]\s*(\d{1,2})/);
        const clock=dateText.match(/(?:[01]?\d|2[0-3])\s*[:：]\s*[0-5]\d/g);
        if(!d || !clock || clock.length>2){pending.add(name);unresolved++;continue;}
        const date=d[1]+'-'+d[2].padStart(2,'0')+'-'+d[3].padStart(2,'0');
        const instant=new Date(date+'T00:00:00Z');
        if(!isFinite(instant) || instant.toISOString().slice(0,10)!==date){unresolved++;continue;}
        const times=clock.map(t=>t.replace(/\s/g,'').replace('：',':').padStart(5,'0'));
        if(times.length===2 && times[1]<=times[0]){unresolved++;continue;}
        const key=name+'|'+date+'|'+times[0];
        seen.set(key,{name:name.slice(0,120),date,time:times.join('-'),place:(cells[c.place]||'').slice(0,120)});
      }
    }
  }
  visit(win,0);
  const force=false /*refresh*/;
  if(login && !batchControl)return 'login';
  if(batchControl){
    const batch=String(batchControl.value||'').trim();
    if(!/^\d+$/.test(batch))return 'pick';
    const doc=batchControl.ownerDocument;
    const semester=doc.querySelector('[name="semester.id"]');
    const key=batch+'|'+(semester?semester.value:'');
    let state=win.__xatuExamQuery;
    if(force || !state || state.control!==batchControl || state.key!==key){
      state=win.__xatuExamQuery={key,control:batchControl,status:'query',started:Date.now()};
      win.__examPreview=null;
      const url='/eams/stdExamTable!examTable.action?examBatch.id='+encodeURIComponent(batch)+'&_='+Date.now();
      win.fetch(url,{method:'GET',credentials:'same-origin',mode:'same-origin',cache:'no-store',
        headers:{'X-Requested-With':'XMLHttpRequest','Accept':'text/html, */*; q=0.01'}})
        .then(r=>r.ok?r.text():Promise.reject())
        .then(html=>{
          if(html.length>2000000){state.status='large';return;}
          const fragment=new DOMParser().parseFromString(html,'text/html');
          if(fragment.querySelector('input[type=password]')){state.status='login';return;}
          if(!fragment.querySelector('table')){state.status='noTable';return;}
          state.page=fragment;
          state.status='ready';
        }).catch(()=>{state.status='network';});
      return 'query';
    }
    if(state.status==='query' && Date.now()-state.started>15000)state.status='network';
    if(state.status==='query' || state.status==='login' || state.status==='large')return state.status;
    if(state.page){
      seen.clear();pending.clear();unresolved=0;found=false;
      parseTables(state.page,true,true);
    }
    if(!seen.size && !found && state.status!=='ready')return state.status;
    if(!seen.size && !found)return 'noTable';
  }
  if(seen.size){
    const body=JSON.stringify({rows:Array.from(seen.values()),skipped:unresolved});
    if(seen.size>200 || body.length>120000)return 'large';
    if(win.__examPreview===body)return 'exams:'+body;
    win.__examPreview=body;return 'reading';
  }
  win.__examPreview=null;
  if(login)return 'login';
  if(pending.size>0 && pending.size<=200)return 'draft:'+JSON.stringify({titles:Array.from(pending),batch:batchMissing});
  if(found)return 'empty';
  if(menu && !win.location.pathname.includes("/stdExamTable") && !win.__examOpened && true /*auto*/){
    win.__examOpened=true;
    menu.click();return "opening";
  }
  return 'select';
})(window)





