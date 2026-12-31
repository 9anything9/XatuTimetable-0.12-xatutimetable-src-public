(function readStudentTable(win, depth) {
  try {
    if (depth > 4 || win.location.hostname !== 'jwgl2018.xatu.edu.cn' ||
        !win.location.pathname.startsWith('/eams/')) return 'wait';
    const doc = win.document;
    if (doc.querySelector('input[type=password]')) return 'login';
    const form = doc.forms.namedItem('courseTableForm');
    const menu = !form && Array.from(doc.links || []).some(a => (a.textContent || '').trim() === '我的课表');
    if (form || menu) {
      const type = doc.getElementById('courseTableType');
      if (form && type && type.value && type.value !== 'std') return 'student';
      const field = name => {
        const input = form && form.elements.namedItem(name);
        return input ? String(input.value || '').trim() : '';
      };
      // Read only this page's default semester and the std branch of searchTable.
      // Do not run any script from the returned HTML.
      const defaults = text => {
        const term = /\.semesterCalendar\s*\(\s*\{[^{}]{0,500}?\bvalue\s*:\s*["'](\d+)["']/.exec(text);
        const student = /if\s*\(\s*(?:jQuery|\$)\s*\(\s*["']#courseTableType["']\s*\)\.val\(\)\s*={2,3}\s*["']std["']\s*\)\s*\{\s*bg\.form\.addInput\s*\(\s*form\s*,\s*["']ids["']\s*,\s*["'](\d+)["']/.exec(text);
        return {term:term && term[1],student:student && student[1]};
      };
      const term=field('semester.id').trim();
      const currentId=field('ids');
      const key=(term || 'default')+'|'+currentId;
      const cached=win.__weekRead;
      if (cached && cached.form===form && cached.key===key) return cached.result;
      const state=win.__weekRead={key,form,result:'loading'};
      const params=new URLSearchParams();
      params.set('ignoreHead','1');
      params.set('setting.kind','std');
      params.set('startWeek','');
      const options={credentials:'same-origin',mode:'same-origin',cache:'no-store'};
      const inline=Array.from(doc.scripts||[],s=>s.textContent||'').join('\n');
      const local=form ? defaults(inline) : {};
      const login=text=>/type\s*=\s*["']?password/i.test(text);
      const load=async()=>{
        let semester=term || local.term;
        let student=local.student || (type && type.value === 'std' ? currentId : '');
        if (!/^\d+$/.test(semester) || !/^\d+$/.test(student)) {
          const response=await win.fetch('/eams/courseTableForStd.action',options);
          if (!response.ok) return 'error';
          const html=await response.text();
          if (login(html)) return 'login';
          const initial=defaults(html);
          if (!initial.term || !initial.student) {
            const retry = await win.fetch('/eams/courseTableForStd.action', {...options, method:'POST',
              headers:{'Content-Type':'application/x-www-form-urlencoded; charset=UTF-8','X-Requested-With':'XMLHttpRequest'},
              body:'ignoreHead=1&setting.kind=std&startWeek='});
            if (retry.ok) {
              const retryText=await retry.text();
              if (login(retryText)) return 'login';
              const info=defaults(retryText);
              initial.term=initial.term || info.term;
              initial.student=initial.student || info.student;
            }
          }
          semester=/^\d+$/.test(semester)?semester:initial.term;
          student=/^\d+$/.test(student)?student:initial.student;
        }
        if (!semester || !/^\d+$/.test(semester)) return 'semester';
        if (!student || !/^\d+$/.test(student)) return 'missing';
        params.set('semester.id',semester);
        params.set('ids',student);
        const response=await win.fetch('/eams/courseTableForStd!courseTable.action',{
          ...options, method:'POST',body:params.toString(),
          headers:{'X-Requested-With':'XMLHttpRequest','Content-Type':'application/x-www-form-urlencoded; charset=UTF-8'}
        });
        if (!response.ok) return 'error';
        const text=await response.text();
        if (!text.includes('new TaskActivity')) return login(text)?'login':'empty';
        const start=text.indexOf('var unitCount');
        const end=text.indexOf('</script>',start);
        if(start<0 || end<start || end-start>450000) return 'format';
        return 'table:'+text.slice(start,end);
      };
      load().then(result=>{state.result=result;}).catch(()=>{state.result='error';});
      return state.result;
    }
    for (let i=0;i<win.frames.length;i++) {
      const status=readStudentTable(win.frames[i],depth+1);
      if (status!=='wait') return status;
    }
    return 'wait';
  } catch (_) {return 'wait';}
})(window,0)


