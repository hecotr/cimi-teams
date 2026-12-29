'use strict';
const sideNames={summary:'概览',people:'成员与分工',files:'产物',context:'上下文',log:'动态'};
const quickMessages={goods:'请加上退货笔数比前一周增加最多的前 3 款商品。',mixed:'进度如何？顺便把前 3 款改成前 5 款。',status:'现在进度怎么样？需要我做什么？',ask:topicText,order:orderText};
const pageName=()=>ui.page==='settings'?'Teams 设置 / '+settingsTabs[settingTab(ui.settingsTab)][1]:ui.page==='team'?(ui.teamKey?'团队设置 · '+G(ui.teamKey).name:'创建团队')+' / '+teamSections[ui.teamSection]:ui.page==='chat'?context().name:navPages[ui.page]?.[1]||'协作编排';
const homeStory=()=>D.tasks.find(t=>t.story&&t.id===D.lastStory&&canRead(t))||D.tasks.find(t=>t.story&&canRead(t));
const taskOrder=(a,b)=>Number(!live(a))-Number(!live(b))||Number(discussing(a))-Number(discussing(b))||Number(!todos(a).some(z=>z.handler===me()))-Number(!todos(b).some(z=>z.handler===me()))||a.due.localeCompare(b.due)||priorities.indexOf(b.priority)-priorities.indexOf(a.priority);
function seedWorkspace(){
  hydrateWorkspace();
  if(D.initialized)return;
  if(!T('001')&&me()==='lin'&&isEastOrder(G('sales'),orderText)){
    const g=G('sales');
    const t=createJourney(g,post(g,me(),orderText),true);
    t.messages.forEach((m,i)=>m.time=i<4?'09:10':i<12?'09:24':i<18?'11:10':i<t.messages.length-2?'11:35':'14:00');
    const decisionTimes=['09:10','09:20','09:24','11:15','14:00'];
    D.todos.filter(a=>a.tid===t.id).reverse().forEach((a,i)=>{a.time=decisionTimes[i];if(a.answer)a.at=a.time});
    t.decisions.slice().reverse().forEach((a,i)=>a.time=decisionTimes[i]);
    let stamp='09:10';
    t.log.slice().reverse().forEach(e=>{
      if(e.body.includes('前 3 款'))stamp='09:20';
      if(e.body.includes('前 5 款'))stamp='09:24';
      if(e.body.includes('核对渠道退货明细'))stamp='10:26';
      if(e.body.includes('交叉抽样'))stamp='11:10';
      if(e.kind==='决定'&&e.body.includes('Lane'))stamp='11:15';
      if(e.body.includes('专项复核'))stamp='11:35';
      if(e.body.includes('汇总一页报告'))stamp='14:00';
      e.time=stamp;
    });
    t.files.forEach(f=>f.time=f.author==='lane'?'11:35':f.name==='汇总一页报告'?'14:00':f.author==='echo'?'11:10':'10:34');
    const v=version(t);if(v)v.time='14:00';
    const a=todos(t).find(z=>z.kind==='review');if(a)a.time='14:00';
    g.messages.at(-1).time='14:00';
  }
  D.initialized=true;save()
}
function startProduct(){
  seedWorkspace();
  Object.assign(ui,{preview:null,deskTeam:'',teamFilter:'',view:'list',page:'chat',t:'',tab:'chat',showNav:false,sideOpen:false,sideTab:'summary',route:'',filter:'全部',q:''});
  const [kind,key,tab]=location.hash.slice(1).split('/');
  if(kind==='team'&&key&&canConfigure(key==='new'?'':key)){
    ui.page='team';ui.teamKey=key==='new'?'':key;ui.teamSection=Object.hasOwn(teamSections,tab)?tab:'basic';ui.teamFrom='page/teams';
  }else if(kind==='room'&&anyRoom(key)){
    const r=anyRoom(key);ui.t=r.team?key:'';ui.g=r.team||key;ui.fold[ui.g]=false;
    if(ui.t&&['chat','work','files','events'].includes(tab))ui.tab=tab;
  }else ui.page=kind==='page'&&Object.hasOwn(navPages,key)?key:(preferences().landing||'bot');
  if(ui.page==='settings')ui.settingsTab=settingTab(tab);
  if(ui.page==='desk')ui.deskTeam=preferredTeam();
  ui.view=preferredView(ui.page);
  if(ui.page==='todo')ui.filter='待我处理';
  ui.restoring=true;render(true);ui.restoring=false
}
window.addEventListener('popstate',()=>{
  closeAll();ui.reply=null;ui.attachments=[];
  startProduct();
});
function afterScreen(){
  const path=ui.page==='settings'?'page/settings/'+settingTab(ui.settingsTab):ui.page==='team'?teamPath():ui.page==='chat'?'room/'+context().id+'/'+ui.tab:'page/'+(ui.page==='flow'?'teams':ui.page);
  if(location.hash!=='#'+path){
    try{if(ui.restoring)history.replaceState(null,'','#'+path);else history.pushState(ui.page==='settings'?{fromTeams:true}:null,'','#'+path)}catch{}
  }
  if(ui.page==='team')teamCounts();
  if(ui.page==='desk'&&ui.deskTeam)refreshDesk();
  const arrival=el('arrival');
  if(arrival&&(!preferences().notifyTodo||!mine().some(a=>a.id===arrival.dataset.todo)))arrival.remove();
  const head=$('.head');
  if(head&&ui.page!=='chat'&&ui.page!=='flow'&&!head.querySelector('[data-act="feedback"]'))head.insertAdjacentHTML('beforeend',ib('feedback','MessageSquarePlus','记录反馈'));
  if(ui.page==='flow'&&head)head.insertAdjacentHTML('beforeend',ib('feedback','MessageSquarePlus','记录反馈',17,'flow-note'));
  const header=$('.head .tools');
  if(header)header.insertAdjacentHTML('afterbegin',btn('feedback',icon('MessageSquarePlus',17)+'<span>反馈</span>','ghost record-note','记录反馈'));
  const chosen=$('.room.chosen');if(chosen&&!ui.showNav)chosen.scrollIntoView({block:'nearest'});
}
function attentionBar(t){
  if(discussing(t)&&canRead(t))return discussionBar(t);
  const a=todos(t).find(a=>a.handler===me());
  const text=a?a.title:canRead(t)?currentTip(t):'工作区访问受限';
  return '<div class="attention '+(a?'need':'')+'">'+icon(a?'BellRing':'CircleDot',15)+'<span class="cut fill" title="'+esc(text)+'">'+esc(text)+'</span>'+
    workMeter(t)+(a?link('todo '+a.id,'去处理','ArrowRight'):link('watch '+t.id,t.watch?.includes(me())?'已关注':'关注',t.watch?.includes(me())?'BookmarkCheck':'Bookmark'))+'</div>';
}
function taskDetails(t){
  if(!canRead(t))return taskPanel(t);
  const tab=ui.sideTab||'summary',a=todos(t).find(z=>z.handler===me()),v=version(t);
  const urgent=a?btn('todo '+a.id,icon('Inbox',16)+'<span class="cut fill">'+esc(a.title)+'</span>'+icon('ChevronRight',15),'urgent'):'';
  const bar='<section class="summaryStrip">'+row(state(t),spacer,discussionOnly(t)?'':t.due?'<small>'+when(t.due)+' '+esc(t.dueTime||'')+' 前提交</small>':'<small>未设期限</small>')+urgent+'</section>'+tabs(Object.entries(discussionOnly(t)?{...sideNames,people:'成员',files:'资料'}:sideNames),tab,'detail');
  if(discussionOnly(t))return bar+discussionDetails(t,tab);
  let body='';
  if(tab==='summary')body='<section class="meta">'+sect('任务目标')+prose(t.goal)+sect('交付与标准')+prose(t.criteria)+
    line('承接团队',esc(G(t.team).name))+line('协作模式',esc(t.config.mode))+
    (currentStage(t)&&currentStage(t).mode!==t.config.mode?line('当前阶段',esc(currentStage(t).name+' · '+currentStage(t).mode)):'')+
    line('业务负责人',personBtn(t.owner,t))+line('团队协调',esc(coordination(t)))+line('协作验收',personBtn(t.reviewer,t))+line('工作项',link('detail people',t.steps.filter(s=>s.state==='done').length+' / '+t.steps.length+' 已完成','ListChecks'))+
    line('交付物',v?link('version '+t.id+' '+v.n,v.name+' v'+v.n):'尚未提交')+line('来源',link('source '+t.id,G(t.team).name,'CornerUpLeft'))+'</section>'+
    (t.story&&actionable(t)?'<section>'+sect('试着发消息')+['status','goods','mixed'].map(k=>btn('quickDraft '+k,icon('PencilLine',14)+esc(quickMessages[k]),'draft-pick')).join('')+'</section>':'');
  if(tab==='people')body='<section>'+sect('工作项',link('tab work','查看全部'))+t.steps.map(s=>stepLine(t,s)).join('')+'</section><section>'+sect('本任务成员',link('members '+t.team,'团队名册'))+
    t.members.map(k=>teamMember(t,k)).join('')+(t.story?.matched?tip('Lane 的一次性只读授权已结束。'):'')+'</section>';
  if(tab==='files')body='<section>'+sect('正式交付',link('tab files','工作区'))+([...t.versions].reverse().map(v=>versionRow(t,v)).join('')||'<small>尚未提交</small>')+'</section><section>'+sect('工作材料')+
    (t.files.map(f=>fileLink(t,f)).join('')||'<small>暂无工作材料</small>')+'</section>';
  if(tab==='context')body=contextPanel(t);
  if(tab==='log')body='<section>'+sect('关键动态',link('tab events','全部记录'))+timeline(t.log.slice(0,10))+'</section>';
  return bar+body;
}
function messageDetails(m,r){
  if(!m.metric)return '';
  const source=row(label('经营周报','done'),'<small>华东 · 签收订单</small>');
  const suggestion=owned(r)&&preferences().suggestions?
    '<div class="next-suggestion"><span>'+icon('Sparkles',14)+'下一步建议</span>'+
    btn('quickDraft order','分析退货率上升的原因，整理成一页报告'+icon('ArrowRight',15),'suggest-action','填入建议，发送前可以修改')+'</div>':'';
  return '<div class="metricReply">'+source+(m.follow?link('task '+m.follow,'查看任务 T-'+m.follow,'ArrowRight'):'')+'</div>'+(m.follow?'':suggestion);
}
function pageTools(k){
  if(k==='teams')return '<div class="button-row subnav">'+link('page hub','浏览已发布团队','Globe')+link('page guide','组队与编排示例','Route')+'</div>';
  if(k==='ops'||k==='pack')return '<div class="button-row subnav">'+link('page lab','运行与评估','ArrowLeft')+link('page '+(k==='ops'?'pack':'ops'),k==='ops'?'Cimi Pack':'运行监控','ArrowRight')+'</div>';
  if(k==='tasks'||k==='artifacts')return viewTools(k);
  if(k==='library')return tip('在团队设置中选择可用资源。任务实际采用的资料和版本会列在「上下文」中。');
  return '';
}
const routes=[
  ['找团队查数据','查完经营周报，再决定是否创建任务。','fresh','Sparkles'],
  ['华东退货分析','从群聊进入分工、调整、专家复核与报告验收。','story','ChartColumnIncreasing'],
  ['认领和归因裁决','在旧周报复盘中认领财务口径，比较证据。','task 042','UserRoundCheck'],
  ['支付超时修复','验证 v3，切换赵闻协作验收，再由林越在 Pack 验收。','task 108','CodeXml'],
  ['临时组队与接管','接手需要人工核实的操作，附上依据，再交还团队。','launch takeover','UsersRound'],
  ['局部撤权与恢复','继续不依赖日志的工作，恢复委托并核实离线结果。','launch access','ShieldCheck'],
  ['跨团队委托','从 One 委托项目组，再请财务核验，尝试重复回执。','launch nested','Network'],
  ['供应商准入','选择并行方式，分别查看证照与收款信息的复核范围。','supply','Boxes'],
  ['周期报告','触发一次周报，查看独立复核、局部返工与自动结项。','schedule','CalendarClock'],
  ['团队、编排与发布','选择团队编辑编排，试运行后启用并发布到 Hub。','page teams','Workflow'],
  ['运行治理与评估','查看消耗、授权、运行记录和对照试验。','page lab','Gauge'],
  ['服务调用','选择服务与范围，查看调用记录或发起使用申请。','page hub','Globe']
];
const toolRow=(act,i,title,desc,more='')=>btn(act,'<span class="tool-icon">'+icon(i,20)+'</span><span class="fill"><b>'+esc(title)+'</b><small>'+esc(desc)+'</small></span>'+more+icon('ChevronRight',16),'toolRow');
function guidePage(){
  return '<div class="intro"><h2>从一条消息开始，或直接进入某项工作</h2><p>操作保存在本机。标有「模拟」的按钮让团队推进一步，你可以先离开，再从任务中心或待办回来。</p></div>'+
    '<div class="toolGrid">'+routes.map(([title,desc,act,i])=>toolRow(act,i,title,desc)).join('')+'</div>'+
    '<div class="button-row endLinks">'+action('onboard','使用引导','Route')+link('identity','切换演示身份','UsersRound')+link('feedback list','查看与导出反馈','MessageSquareText')+spacer+link('reset','恢复初始样例','RotateCcw')+'</div>';
}
function productPage(){
  if(ui.page==='desk')return dashboard();
  if(ui.page==='bot')return botPage();
  const k=ui.page,inside=k==='guide'?guidePage():k==='lab'?labPage():hubPage();
  return '<main class="page"><header class="head">'+navBtn()+'<h1>'+navPages[k][1]+'</h1>'+label('本地模拟')+spacer+
    (k==='guide'?action('page desk','工作台','LayoutDashboard'):link('page guide','体验指南','BookOpen'))+
    ib('page todo','Bell','我的待办')+'</header><div class="scroll page-inner" data-keep="page-'+k+'"><div class="inside">'+inside+'</div></div></main>';
}
function productAction(act,node){
  const [cmd,k,x]=act.split(' ');
  if(cmd==='feedback'){feedback(k);return true}
  if(cmd==='onboard'){startOnboarding();return true}
  if(cmd==='deskFold'){
    const page=$('.home-page'),folded=page.classList.toggle('compact');
    preferences().showRail=!folded;save();
    node.outerHTML=ib('deskFold',folded?'PanelRightOpen':'PanelRightClose',folded?'展开我的工作':'收起我的工作',18,'rail-toggle');
    $('.rail-toggle').focus();return true
  }
  if(cmd==='autoPlay'){
    const t=T(k);
    if(t?.story&&actionable(t)&&t.owner===me()){
      t.story.auto=!t.story.auto;
      refresh(true);toast(t.story.auto?'已开启本页自动演示，需要你决定时会停下':'已改为手动推进')
    }
    return true
  }
  if(cmd==='dismissNotice'){el('arrival')?.remove();return true}
  if(cmd==='jumpNotice'){
    el('arrival')?.remove();
    const a=todo(k);if(a){goRoom(a.tid);dispatch('todo '+k)}return true
  }
  if(cmd==='routeMenu'){
    pop(node,Object.entries(routeLabels).filter(([key])=>!(discussing(T())?['new','discuss','link','change']:T()?['new','discuss','link']:['change']).includes(key)).map(([key,name])=>item('chooseRoute '+key,name,'Route',key===(ui.route||'auto')?icon('Check',15):'')).join(''));return true;
  }
  if(cmd==='chooseRoute'){
    closePop();
    if(k==='link')openSheet('addToTask');
    else{ui.route=k;render();el('draft')?.focus()}
    return true
  }
  if(cmd==='detail'){ui.preview=null;ui.sideTab=k;render();return true}
  if(cmd==='watch'){
    const t=T(k);t.watch??=[];t.watch=t.watch.includes(me())?t.watch.filter(z=>z!==me()):[...t.watch,me()];refresh();return true
  }
  if(cmd==='quickDraft'){
    const d=el('draft');if(!d)return true;
    if(k==='order'){
      const id=node.closest('.msg')?.id.slice(1);
      if(!context().messages.some(m=>m.id===id&&m.metric))return true;
      ui.reply=id;ui.route='';
    }
    d.value=quickMessages[k];updateDraft();
    if(innerWidth<1160&&!ui.preview)ui.panel=false;
    render();el('draft')?.focus();return true
  }
  if(cmd==='hint'||cmd==='fresh'){
    if(ui.page!=='desk')goPage('desk');
    D.drafts.desk=topicText;if(cmd==='fresh')ui.deskTeam='';
    save();render();
    const box=el('desk-text');if(box){box.value=topicText;box.focus()}
    refreshDesk(cmd==='fresh');return true;
  }
  if(cmd==='story'||cmd==='checkpoint'){
    let t=homeStory();
    if(!t){
      const g=G('sales');
      if(!owned(g)||!g.enabled||!isEastOrder(g,orderText)){toast('请切换为林越，确认经营分析成员已启用');return true}
      t=createJourney(g,post(g,me(),orderText),cmd==='checkpoint');save()
    }
    goRoom(t.id);
    if(cmd==='checkpoint'&&t.state==='review'){
      const a=todos(t).find(z=>z.kind==='review');if(a)dispatch('todo '+a.id);
    }
    return true
  }
  if(['editReview','acceptReport'].includes(cmd)){openSheet(cmd,k,x);return true}
  if(['storyNext','storyYes','storyNo','returnReport','finishReport'].includes(cmd)){journeyDispatch(cmd,k,x);return true}
  return operationAction(cmd,k,x,node);
}
const feedbackKey='cimi.glass.feedback.v1';
let notes=[];
try{notes=JSON.parse(localStorage.getItem(feedbackKey))||[]}catch{}
function feedback(view=''){
  closePop();
  const old=el('feedbackBox');if(old){el('noteToggle')?.focus();return}
  const box=document.createElement('aside');box.id='feedbackBox';box.className='scroll';box.setAttribute('aria-label','体验反馈');el('dock').append(box);
  const s=ui.sheet,task=(s?.kind==='todo'?T(todo(s.k)?.tid):s&&T(s.k))||(ui.page==='chat'?T():null);
  const shown=ui.preview&&visibleDocument(ui.preview);
  const place=[nameOf(me()),pageName(),task?'T-'+task.id+' '+stateOf(task):'',task&&!shown&&version(task)?'v'+version(task).n:'',ui.page==='chat'&&ui.t&&ui.panel?'侧栏 '+sideNames[ui.sideTab]:'',ui.page==='chat'&&ui.t?({chat:'会话',work:'工作项',files:'文件与交付',events:'动态与决策'})[ui.tab]:'',el('previewTitle')?.textContent,el('sheetTitle')?.textContent,$('.management-tabs .on')?.textContent].filter(Boolean).join(' / ');
  let draft='';
  const asText=()=>notes.map(n=>n.when+'　'+n.place+'\n'+n.text).join('\n\n');
  function paint(list){
    box.innerHTML='<div class="row"><h2>'+(list?'我的反馈 · '+notes.length:'记录当前反馈')+'</h2>'+spacer+'<button type="button" class="ib" id="noteClose" aria-label="关闭反馈">'+icon('X')+'</button></div>'+
      (list?area('全部反馈，可复制到对话里','notesList',asText(),'还没有反馈',9):
      tip(place)+area('哪里不顺手？希望怎样改？','noteText',draft,'例如，想直接在这条消息上同意，不用再开弹窗。',5))+
      '<small id="noteStatus">仅保存在当前浏览器，不会自动发送。</small><div class="button-row endLinks">'+
      '<button type="button" class="link" id="noteToggle">'+(list?'写一条反馈':'全部反馈（'+notes.length+'）')+'</button>'+spacer+
      (list?'<button type="button" class="btn" id="noteExport">导出文本</button><button type="button" class="btn primary" id="noteCopy">复制全部</button>':'<button type="button" class="btn primary" id="noteSave">保存到本机</button>')+'</div>';
    el('noteClose').onclick=()=>box.remove();el('noteToggle').onclick=()=>{if(!list)draft=el('noteText').value;paint(!list)};
    if(list){
      el('notesList').readOnly=true;
      el('noteExport').onclick=()=>downloadText('Cimi-Teams-反馈.txt',asText());
      el('noteCopy').onclick=async()=>{try{await navigator.clipboard.writeText(asText());el('noteStatus').textContent='已复制，可以粘贴到对话中'}catch{el('notesList').select();el('noteStatus').textContent='内容已选中，请按 Ctrl+C 复制'}};
    }else{
      el('noteText').focus();
      el('noteSave').onclick=()=>{
        const text=val('noteText');if(!text){el('noteText').focus();return}
        const updated=[...notes,{text,place,when:new Date().toLocaleString('zh-CN')}];
        try{localStorage.setItem(feedbackKey,JSON.stringify(updated));notes=updated;box.remove();toast('已保存反馈 · 共 '+notes.length+' 条')}
        catch{el('noteStatus').textContent='本地空间不足，请复制意见后再关闭。'}
      }
    }
  }
  paint(view==='list');(el('noteText')||el('noteClose')).focus()
}
function downloadText(name,body){
  const a=document.createElement('a');a.href=URL.createObjectURL(new Blob([body],{type:'text/plain;charset=utf-8'}));a.download=name;a.click();setTimeout(()=>URL.revokeObjectURL(a.href),1000);
}

function notifyUser(a){
  if(!D.initialized||!a||a.handler!==me()||a.answer||!preferences().notifyTodo)return;
  el('arrival')?.remove();
  const elNotice=document.createElement('aside');
  elNotice.id='arrival';elNotice.dataset.todo=a.id;elNotice.setAttribute('role','status');
  elNotice.innerHTML=icon('BellRing',19,'violet')+btn('jumpNotice '+a.id,'<span class="fill"><b class="cut">'+esc(a.title)+'</b><small class="cut">T-'+a.tid+' · 点击处理</small></span>','arrival-link')+ib('dismissNotice','X','暂时关闭通知',16);
  document.body.append(elNotice);setTimeout(()=>elNotice.remove(),8500)
}
// An opt-in local clock only advances scripted member work. It never answers a todo.
setInterval(()=>{
  if(ui.sheet||ui.pop||el('feedbackBox')||['flow','team'].includes(ui.page)||document.activeElement?.matches('input,textarea,select'))return;
  const task=D.tasks.find(t=>t.story?.auto&&t.owner===me()&&actionable(t)&&canRead(t)&&!t.fault&&!todos(t).length&&['research','lane','report','revise'].includes(t.story.phase));
  if(!task)return;
  const j=task.story,before=j.phase;
  advanceJourney(task);
  if(j.phase===before)j.auto=false;
  refresh(ui.page==='chat'&&ui.t===task.id);
},6500);
window.addEventListener('storage',e=>{
  if(e.key===feedbackKey){try{notes=JSON.parse(e.newValue)||[]}catch{}return}
  if(e.key!==storeKey||!e.newValue)return;
  let next;try{next=JSON.parse(e.newValue)}catch{return}
  if(!next?.initialized||!Array.isArray(next.tasks))return;
  D=next;hydrateWorkspace();
  if(!G()||ui.t&&!T()){ui.t='';ui.g='sales';ui.page='desk'}
  const a=ui.sheet;
  if(a&&taskTools.includes(a.kind)){ui.sheet.form=null;paintSheet()}
  if(a&&['todo','version','editReview','acceptReport'].includes(a.kind)){
    if(a.kind==='todo'?todo(a.k):T(a.k)&&versionBy(T(a.k),a.extra))paintSheet();else closeAll()
  }
  if(ui.page!=='flow')render();
});
