'use strict';

// 工作台以一条消息为起点，个人工作在独立的栏内滚动。
function deskOverview(){
  const story=homeStory(),pending=mine().sort((a,b)=>Number(b.tid===story?.id)-Number(a.tid===story?.id));
  const list=D.tasks.filter(t=>!t.archived&&canRead(t)).sort(taskOrder);
  function queueItem(a){
    const t=T(a.tid),review=t===story&&a.kind==='review'&&t.state==='review';
    return btn(review?'checkpoint':'todo '+a.id,
      '<div class="fill"><b class="cut">'+esc(a.title)+' '+qr(a.version)+'</b><small class="cut">T-'+t.id+' · '+esc(t.name)+'</small></div>'+
      (review?'<span class="resume-review">继续验收</span>':icon('ChevronRight',15)),'rail-row',a.title+' · '+a.due+' 前');
  }
  function taskItem(t){
    return btn('task '+t.id,dot(t)+'<div class="fill"><b class="cut">'+esc(t.name)+'</b><small class="cut">'+esc(currentTip(t))+'</small></div>'+state(t),'rail-row',t.name+' · '+stateOf(t));
  }
  return '<aside class="desk-rail scroll" aria-label="我的工作" data-keep="desk-overview">'+
    '<section>'+sect('我的待办 <small>'+pending.length+'</small>',link('page todo','全部','ChevronRight'))+
      (pending.slice(0,4).map(queueItem).join('')||'<p class="muted">暂无待处理事项</p>')+'</section>'+
    '<section>'+sect('我参与的任务',link('page tasks mine','全部','ChevronRight'))+
      (list.slice(0,5).map(taskItem).join('')||'<p class="muted">尚未参与任务</p>')+'</section></aside>';
}
function dashboard(){
  const folded=!preferences().showRail;
  return '<main class="page home-page'+(folded?' compact':'')+'">'+
    '<header class="head">'+navBtn()+'<h1>工作台</h1>'+label('本地模拟')+spacer+
      link('page guide','体验指南','BookOpen')+
      ib('feedback','MessageSquarePlus','记录反馈')+
      ib('deskFold',folded?'PanelRightOpen':'PanelRightClose',folded?'展开我的工作':'收起我的工作',18,'rail-toggle')+'</header>'+
    ''+workSwitch()+'<div class="desk-grid"><div class="desk-main scroll" data-keep="desk">'+
      '<div class="desk"><div class="greet"><h2>'+esc(nameOf(me()))+'，今天想交给团队什么事？</h2></div>'+
      '<div class="askbox"><textarea id="desk-text" maxlength="500" rows="3" aria-label="输入问题或描述任务" placeholder="问一个问题，或描述想要的结果…">'+esc(D.drafts.desk||'')+'</textarea>'+
        '<div class="button-row desk-send">'+deskPicker()+link('hint ask','试填退货率问题','Sparkles')+spacer+'<span id="deskAction">'+deskAction()+'</span></div><div id="suggested" aria-live="polite"></div></div>'+
      '<div class="deskLinks">'+link('issue','创建任务','SquareCheckBig')+link('createGroup','创建团队','UsersRound')+link('page hub','浏览团队服务','Globe')+'</div></div>'+
      '<div class="desk-bottom">'+link('fresh','从头体验','CirclePlay')+link('feedback list','我的反馈','NotebookPen')+'</div>'+
    '</div>'+deskOverview()+'</div></main>';
}

// 旧工作台的快速交办与推荐仍可从工作安排进入。
const inProject=()=>!!lenses[me()]&&owned(G('shop'));
const allProjects=()=>!inProject()||preferences().allProjects;
function agendaPending(){
  return mine().filter(a=>allProjects()||G(T(a.tid).team).project==='shop');
}
function agendaPage(){
  const roles=Object.keys(lenses).map(k=>btn('switch '+k,esc(nameOf(k))+' <small>'+lenses[k]+'</small>',me()===k?'on':'','切换为'+nameOf(k)+' · '+people[k].role)).join('');
  const body=ui.page==='rules'?planToolsForHome():agendaOverview();
  return '<main class="page agenda"><header class="head">'+navBtn()+'<h1>工作安排</h1>'+
    (inProject()?btn('scopeMenu',esc(allProjects()?'全部项目':G('shop').name)+icon('ChevronDown',14),'scope-select','切换工作范围'):'')+
    spacer+'<div class="lenses" aria-label="角色透镜">'+roles+'</div><i class="slash desktop"></i>'+
    link('page guide','体验指南','BookOpen')+ib('workMenu','Ellipsis','更多工作入口')+'</header>'+
    '<div class="scroll agenda-scroll" data-keep="page-'+ui.page+'-'+me()+'"><div class="agenda-column">'+workSwitch()+body+'</div></div></main>';
}
function briefText(){
  const items=agendaPending(),dev=items.filter(a=>T(a.tid).dev);
  if(!inProject())return items.length?'有 '+items.length+' 件事等你处理。先看看「'+items[0].title+'」。':'暂时没有待处理事项。';
  if(allProjects()&&items.length!==dev.length){
    const count=items.length-dev.length;
    return '电商交易平台有 '+dev.length+' 项待办，其他项目还有 '+count+' 项。\n先看看「'+items[0].title+'」。';
  }
  const first=dev[0]&&T(dev[0].tid);
  if(me()==='lin'&&dev.length===2&&dev.some(a=>T(a.tid).dev==='range')&&dev.some(a=>T(a.tid).expected==='订单导出 · 支付渠道'))
    return '昨晚 Nova 和 Probe 完成了订单导出，等你验收。\n优惠券叠加重构还有一处待确认，首批灰度只开放给自营订单吗？';
  if(me()==='zhou'){
    const n=dev.filter(a=>a.kind==='implementation').length,pr=dev.find(a=>a.kind==='merge');
    const takeover=dev.find(a=>a.kind==='handover');
    if(takeover)return '「'+T(takeover.tid).name+'」需要你接管，Nova 已完成主要逻辑。\n请在 Cimi Build 核对并发锁和历史订单快照。';
    if(n||pr)return (n?'你有 '+n+' 项实现任务。':'')+(pr?'「'+T(pr.tid).name+'」的独立回归已通过，可以审阅 Diff。':'')+(dev.some(a=>T(a.tid).risk)?'\n支付沙箱还没就绪，建议先处理账单分页。':'');
  }
  if(me()==='chen'){
    const risk=D.tasks.find(t=>t.risk&&t.team==='payguard'&&live(t));
    return (risk?'支付回调仍在等沙箱，联调可能延期 1 天。':'专项进度正常。')+'\n'+(first?.priorTopic?'夜梦发现「'+first.priorTopic.title+'」的新旧口径不一致，原规则仍在生效。':'目前没有待确认的记忆冲突。');
  }
  return first?'「'+first.name+'」需要你'+({merge:'核对版本并验收',promote:'选择值得保留的项目记忆',consent:'确认共识',handover:'接管后回交代码',recheck:'重新核对口径'}[dev[0].kind]||'处理')+'。其他进度已同步到工作安排。':'待办已清空。新的决定和交付会汇总在这里。';
}
function briefBlock(){
  const today=new Date().toLocaleDateString('zh-CN',{month:'long',day:'numeric',weekday:'long'}).replace('星期',' · 星期');
  return '<div class="welcome">'+row('<h2>早上好，'+nameOf(me())+'</h2>',spacer,'<time>'+esc(today)+'</time>')+
    '<div class="brief">'+btn('brief',av('assistant',29)+'<span>Cimi 主助手</span><small>离开简报</small>'+icon('ArrowUpRight',14),'brief-link')+
    '<p>'+esc(briefText())+'</p></div></div>';
}
function attentionItem(a){
  const t=T(a.tid);
  if(!t.dev)return todoRow(a);
  const actions={consent:['MessagesSquare','确认共识'],merge:['CodeXml',t.dev==='pr'?'审阅 Diff':'验收 Diff'],resolve:['BrainCircuit','核对冲突'],
    recheck:['History','重新核对'],implementation:['GitBranch','查看任务'],handover:['Laptop','接管开发'],promote:['BookOpen','确认沉淀']};
  const [symbol,call]=actions[a.kind]||['ClipboardList','查看'];
  const meta={merge:version(t)?.tests,consent:t.dev==='range'?'首批灰度范围 · Echo 已整理共识':'适用范围与封顶口径 · Echo 已整理共识',
    resolve:'夜梦 Dreaming · 新旧口径待确认',recheck:'陈明已保留原规则',implementation:t.risk||'trade-core · 明天前交付',handover:'Nova 完成 80% · 并发边界待处理',promote:'结项 Dreaming · 待你选择'}[a.kind];
  const build=me()==='zhou'&&['implementation','merge','handover'].includes(a.kind);
  const title=t.dev==='range'?'优惠券叠加重构':t.dev==='conflict'?a.title:t.name;
  return '<div class="attention-row">'+btn('todo '+a.id,'<span class="action-icon '+a.kind+'">'+icon(symbol,19)+'</span>'+
    '<span class="fill"><b>'+esc(title)+'</b><small>'+esc(meta||a.title)+'</small></span>'+
    '<span class="call"><i class="signal await"></i>'+call+icon('ChevronRight',15)+'</span>','action-row')+
    (build?link('buildOpen '+t.id,'在 Cimi Build 中打开','Laptop'):'')+'</div>';
}
function projectRadar(){
  const groups=D.groups.filter(g=>g.parent==='shop'&&!g.archived&&g.enabled&&(me()==='chen'||g.owner===me()));
  const rows=groups.map(g=>{
    const t=T(g.focus),risk=t?.risk,stage={discussion:'方案讨论',consensus:'待确认共识',working:'研发中',blocked:'等待接管',local:'本地开发',review:'待验收',dream:'整理中',promote:'待沉淀'}[t?.phase]||'讨论中';
    return btn('group '+g.id,groupMark(g,32)+'<span class="fill"><b>'+esc(g.name)+'</b><small>'+esc(risk||(g.id==='range'?'灰度范围与第一批商户':g.coupon?'结算链路与回归验证':'专项 Team'))+'</small></span>'+
      '<span class="lead">'+av(g.owner,21)+nameOf(g.owner)+'</span><span class="call">'+(risk?'<i class="signal risk"></i>':'')+stage+icon('ChevronRight',15)+'</span>','action-row project-row');
  }).join('');
  const small=D.tasks.filter(t=>t.dev==='quick'),completed=small.filter(t=>!live(t)).length;
  return '<section class="schedule-block">'+sect(me()==='chen'?'大需求全景':'正在推进',link('page tasks mine','全部任务','ArrowUpRight'))+
    (rows||'<p class="muted">没有进行中的专项</p>')+
    (me()==='chen'?'<details class="rollup"><summary>本周小需求 · '+completed+' 项已完成，'+(small.length-completed)+' 项进行中</summary>'+small.map(taskRow).join('')+'</details>':'')+'</section>';
}
function agendaOverview(){
  const pending=agendaPending(),other=mine().length-pending.length;
  const list=(items,title)=>'<section class="schedule-block">'+sect(title)+(items.map(attentionItem).join('')||'<p class="muted">已处理完，暂无新的待办。</p>')+'</section>';
  const radar=inProject()&&me()!=='zhou'?projectRadar():'';
  const work=me()==='zhou'?list(pending.filter(a=>a.kind==='merge'),'待 Code Review')+list(pending.filter(a=>a.kind!=='merge'),'指派给我'):list(pending,'需要我拍板');
  const rest=allProjects()?D.tasks.filter(t=>!t.dev&&!t.archived&&canRead(t)&&live(t)&&!todos(t).length).sort(taskOrder).slice(0,5):[];
  return briefBlock()+(me()==='chen'?radar+work:work+radar)+
    (rest.length?sect('参与的任务')+rest.map(taskRow).join(''):'')+
    (inProject()?routineTimeline():'')+
    (other?'<div class="other-projects">'+link('scope all','其他项目还有 '+other+' 项待办','Layers')+'</div>':'');
}
