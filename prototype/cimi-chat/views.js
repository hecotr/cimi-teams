'use strict';
function closePop(){el('pop')?.remove();ui.pop=null}
function closeAll(){
  closePop();ui.sheet=null;el('dock').replaceChildren();
}
const taskTools=['snapshot','control','manage'];
function openSheet(kind,k='',extra=''){
  closePop();
  const prior=ui.sheet;
  const sameTask=prior&&taskTools.includes(prior.kind)&&taskTools.includes(kind)&&prior.k===k;
  const form=sameTask?(prior.kind==='manage'?$('.dock-body'):prior.form):null;
  ui.sheet={kind,k,extra,form};
  if(kind==='issue'||kind==='addToTask')ui.sheet.draft=D.drafts[issueDraftKey()];
  paintSheet();
}
const dialog=(title,html,foot='',wide=false)=>({title,html,foot,wide});
const back=()=>action('close','取消');
const confirmBar=(key,name,more='')=>more+spacer+back()+prime(key,name);
function managementTabs(t,kind){
  if(!canRead(t))return '';
  const options=[['snapshot','任务编排'],['control','运行与权限'],['manage','任务设置']];
  return '<div class="tabs management-tabs">'+options.map(([id,name])=>
    btn(id+' '+t.id,name,kind===id?'on':'')).join('')+'</div>';
}
function paintSheet(){
  const {kind,k,extra,painted,form}=ui.sheet;
  const t=T(k),management=taskTools.includes(kind);
  if(management&&(!t||!owned(t)||kind!=='control'&&!canRead(t)))return closeAll();
  const v=buildSheet(kind,k)||memorySheet(kind,k)||routineSheet(kind,k)||discussionSheet(kind,k)||refineSheet(kind,k,extra)||journeySheet(kind,k,extra)||operationSheet(kind,k,extra)||details(kind,k,extra)||forms(kind,k,extra)||moreForms(kind,k,extra);
  if(!v)return closeAll();
  const previous=$('.dock-body'),scroll=previous?.scrollTop||0;
  const title=management?'任务管理':v.title;
  const note=el('feedbackBox');
  el('dock').innerHTML='<aside class="detail-dock'+(v.wide?' wide':'')+'" aria-labelledby="sheetTitle">'+
    '<div class="dock-title row">'+ib('close','ArrowLeft','返回上一视图',18,'dock-back')+'<h2 id="sheetTitle" class="cut">'+esc(title)+'</h2>'+spacer+
    ib('feedback','MessageSquarePlus','记录当前反馈')+ib('close','X','关闭',18,'dock-close')+'</div>'+
    (management?managementTabs(t,kind):'')+
    '<div class="dock-body scroll">'+v.html+'</div>'+
    (v.foot?'<div class="dock-foot button-row">'+v.foot+'</div>':'')+'</aside>';
  if(note)el('dock').append(note);
  if(kind==='manage'&&actionable(t)&&canRead(t)&&(form||painted&&previous)){
    $('.dock-body').replaceWith(form||previous);
  }
  if(painted)$('.dock-body').scrollTop=scroll;
  else ($('.detail-dock [autofocus]')||$('.detail-dock .on')||$('.dock-title button:not(.dock-back)'))?.focus({preventScroll:true});
  ui.sheet.painted=true;
}
const chosenUsers=ids=>ids.map(k=>[k,nameOf(k)+' · '+people[k].role]);
const profiles=Object.keys(people).filter(human);
const catalog=Object.keys(people).filter(k=>k!=='guest'&&k!=='cimi'&&k!=='assistant');
const area=(title,key,value='',placeholder='',rows=3)=>field(title,`<textarea id="${key}" rows="${rows}" placeholder="${esc(placeholder)}" maxlength="6000">${esc(value)}</textarea>`);
const field=(title,html)=>`<label class="field"><span>${esc(title)}</span>${html}</label>`;
const pair=(...a)=>'<div class="pair">'+a.join('')+'</div>';
const input=(title,key,value='',placeholder='',type='text')=>field(title,`<input type="${type}" id="${key}" value="${esc(value)}" placeholder="${esc(placeholder)}" maxlength="100">`);
const opt=(items,v='')=>items.map(x=>{const [k,text]=Array.isArray(x)?x:[x,x];return `<option value="${esc(k)}" ${String(k)===String(v)?'selected':''}>${esc(text)}</option>`}).join('');
const select=(title,key,items,v)=>field(title,`<select id="${key}">${opt(items,v)}</select>`);
const box=(key,value,html,checked=false,lock=false)=>`<label class="choice"><input type="checkbox" name="${key}" value="${esc(value)}" ${checked?'checked':''} ${lock?'disabled':''}>${html}</label>`;
const boxes=rows=>'<div class="choices">'+rows.join('')+'</div>';
const prose=s=>'<p class="prose">'+esc(s)+'</p>';
const sep='<hr>';
const versionBy=(t,n)=>t.versions.find(v=>v.n===Number(n));
const summary=t=>row(dot(t),'<b class="fill cut">T-'+t.id+'　'+esc(t.name)+'</b>',state(t));
const chooseId=k=>btn('switch '+k,av(k,34)+'<b>'+nameOf(k)+'</b><small>'+people[k].role+'</small>'+spacer+(me()===k?icon('Check',18,'accent'):''),'record');
const historyRows=(t,n)=>timeline(t.decisions.filter(a=>a.version===n));
function details(kind,k,x){
  const t=T(k),r=anyRoom(k);
  if(kind==='personalBot'){
    const choices=chosenUsers(catalog.filter(k=>bot(k)&&!people[k].locked));
    return dialog('添加个人 Bot',select('选择协作者','partnerBot',choices,'nova')+
      input('会话名称（选填）','partnerName','','默认使用 Bot 名称')+
      tip('仅当前身份可见。添加已有的 Bot 会重新打开原会话。'),confirmBar('addPartner','进入对话'));
  }
  if(kind==='identity')return dialog('切换演示身份',tip('切换视角可体验成员的处理权限。每个人都在团队和任务会话中协作。')+profiles.map(chooseId).join(''));
  if(kind==='reset')return dialog('恢复初始样例',prose('将重置本浏览器内所有演示身份的设置、任务、消息和附件。已保存的反馈会保留。'),confirmBar('resetNow','恢复初始数据'));
  if(kind==='chart')return dialog('经营分析 · 第 49 周退货率',trend(true),'',true);
  if(kind==='search'){
    const here=k==='here';
    return dialog(here?'搜索当前会话':'搜索与召唤',
      `<label class="search big">${icon('Search')}<input id="finder" aria-label="搜索内容" placeholder="搜索命令、团队、任务、消息与文件" autofocus></label><div id="found">${results('',here)}</div>`,'',true);
  }
  if(kind==='profile'){
    const room=anyRoom(x),p=people[k];
    return dialog(bot(k)?'Agent 资料':'成员资料',row(av(k,54),'<div><h2>'+p.name+'</h2><small>'+esc(roles(room,k))+'</small></div>',spacer,label(bot(k)?'Agent Hub':'项目成员','active'))+sep+
      line(room.team?'所属任务':'所属团队',esc(room.name))+line('可见范围',room.personal?'仅自己可见':room.team?'本任务参与者':'团队公共讨论')+
      (room.team?room.steps.filter(s=>s.who===k||s.helpers.includes(k)).map(s=>stepLine(room,s)).join(''):'')+
      (bot(k)?tip('通过 Harness 调用。执行范围取决于任务授权、可用资料和剩余预算。'):''),
      ui.page==='chat'&&context()===room&&ui.tab==='chat'&&el('draft')&&room.members.includes(k)&&owned(room)?spacer+prime('mention '+k,'在'+(room.personal?'个人会话':room.team?'任务会话':'公共讨论')+'中提及','AtSign'):'');
  }
  if(kind==='members'&&discussionOnly(t))return dialog('讨论成员 · '+t.members.length,t.members.map(z=>teamMember(t,z)).join(''),spacer+(canStart(t)?action('inviteDiscussion '+k,'邀请成员','UserRoundPlus'):''));
  if(kind==='members')return dialog((t?'任务成员':'团队成员')+' · '+r.members.length,r.members.map(z=>teamMember(r,z)).join('')+sep+line('协调方式',r.config.lead?nameOf(r.config.lead)+' 负责调度':esc(r.config.mode))+line('响应策略',esc(r.config.policy)),
    (t?link('snapshot '+k,'查看任务编排','Workflow'):link('flow '+k,'编辑协作编排','Workflow'))+spacer+(owned(r)?prime((t?'manage ':'teamConfig ')+k,'管理成员','UsersRound'):''));
  if(kind==='audit')return dialog('项目审计记录',timeline(D.audit.filter(a=>T(a.room)?canRead(T(a.room)):G(a.room)&&projectAccess(G(a.room))).map(a=>({...a,kind:nameOf(a.by)+' · '+anyRoom(a.room).name+' · '+a.kind}))));
  if(kind==='snapshot'){
    const c=t.config;
    return dialog('任务协作编排',summary(t)+sep+line('团队版本','v'+t.ver)+line('编排版本',esc(c.label)+' v'+c.rev)+line('协作模式',esc(c.mode))+line('消息响应',esc(c.policy))+line('运行中调整',esc(adjustOptions.find(o=>o[0]===(c.adjust||'confirm'))[1]))+line('并发 / 预算',c.parallel+' 路 · '+c.limit.toLocaleString()+' tokens')+tip(c.rule)+c.stages.map((s,i)=>heading(row(label('N'+(i+1),!discussionOnly(t)&&t.stage===i?'active':''),esc(s.name),spacer,members(s.actors)),line('协作方式',esc(s.mode))+line('产物',esc(s.goal))+line('放行条件',esc(s.gate))+line('未通过',esc(s.fail)))).join(''),
      spacer+action('flow '+t.team,'查看团队默认编排','Workflow'));
  }
  if(kind==='pack'){
    return dialog('Cimi Pack · 项目委托',summary(t)+sep+line('来源项目',esc(t.pack))+line('当前委托',esc(t.delegation))+line('业务负责人',personBtn(t.owner,t))+line('协作验收',personBtn(t.reviewer,t))+line('使用版本','团队 v'+t.ver+' · 编排 v'+t.config.rev)+
      heading('验收条件',prose(t.criteria))+heading('交付记录',t.deliveries.map(d=>line(d.id+' · v'+d.n,esc(d.delegation+'　'+d.state+(d.reason?' · '+d.reason:'')))).join('')||tip('协作验收通过后可提交至 Pack。项目负责人确认业务结果后，委托结束。'))+timeline(t.decisions),
      action('task '+k,'任务会话','MessageCircle')+spacer+mainAction(t));
  }
  if(kind==='file'||kind==='version'){
    if(t&&!canRead(t))return dialog('访问受限',tip('请确认任务成员和资源授权。'));
    const is=kind==='version',v=is?versionBy(t,x):r.files.find(f=>f.id===x);
    const check=is&&t.checks.find(y=>y.n===v.n);
    return dialog(v.name+' · v'+v.n,row(av(v.author,27),nameOf(v.author),'<small>'+v.time+'</small>',spacer,label(docStates[v.state]||'工作文件','active'))+
      (v.input?line('输入依据',esc(v.input)):'')+sep+(v.chart?trend():prose(v.body))+
      (v.data?.startsWith('data:image/')?'<img alt="附件预览" class="preview" src="'+esc(v.data)+'">':'')+
      (is?heading('本版验收依据',prose(v.criteria||t.criteria))+(check?heading('独立验证 · v'+v.n,prose(check.evidence||'正在执行')+line('触发来源',esc(check.sources.join('、')))):'')+heading('验收记录',historyRows(t,v.n)):''),
      action('download '+k+' '+v.id,'下载','Download')+(!is&&t&&actionable(t)&&!v.data?link('merge '+k+' '+v.id,'模拟并发合并'):'')+spacer+(t?action('task '+k,'任务会话','MessageCircle'):'')+(is&&v===version(t)&&!decisionFor(t)&&!t.dev?mainAction(t):''));
  }
  if(kind==='resources'){
    const g=t?G(t.team):r;
    return dialog('团队资料与记忆',tip(t?'明确选择要引用的资料，保留当前版本。':'在团队内共享。引用至任务时保留版本和出处。')+
      heading('共享文件',g.files.map(f=>row(fileLink(g,f),spacer,canReference(t)?link('cite '+k+' '+f.id,'引用'):'')).join('')||'<small>暂无共享文件</small>')+
      heading('团队记忆',referenceTopics(g).map((m,i)=>'<div class="memo">'+row('<b>'+esc(m.title)+'</b>',spacer,canReference(t)?link('remember '+k+' '+i,'引用'):'')+prose(m.body)+'<small>'+esc(m.source)+'</small></div>').join('')||'<small>暂无共享记忆</small>'),
      owned(g)?spacer+action('newMemo '+g.id,'添加记忆','BrainCircuit')+prime('newFile '+g.id,'新建文档','Plus'):'');
  }
}
