'use strict';

// 工作台与群聊走同一消息路由，用户确认目标团队后才发出。
function deskPicker(){
  const teams=projects();
  if(!teams.some(g=>g.id===ui.deskTeam))ui.deskTeam='';
  return '<label class="pick-line">'+icon('UsersRound',16)+'<select id="deskTeam" aria-label="选择团队">'+
    opt([['','自动推荐团队'],...teams.map(g=>[g.id,g.name])],ui.deskTeam)+'</select></label>';
}
function deskAction(){
  if(!ui.deskTeam)return prime('recommend','找合适的团队','ArrowRight');
  return (D.drafts.desk||'').trim()?prime('sendDesk '+ui.deskTeam,'发送到公共讨论','SendHorizontal'):prime('sendDesk '+ui.deskTeam,'进入公共讨论','ArrowRight');
}
function deskHint(group,q){
  const type=q?messageRoute(group,q).type:'';
  const effect=type==='discuss'?'发送后创建待启动任务，先讨论，不派工。':type==='new'?'发送后将创建任务并立即执行。':type==='metric'?'查询周报不会创建任务。':type==='link'?'将尝试补充到指定任务。':'';
  return esc(group.name)+'的成员可见。'+effect;
}
function refreshDesk(recommend=false){
  if(el('deskAction'))el('deskAction').innerHTML=deskAction();
  const q=val('desk-text'),out=el('suggested');if(!out)return;
  out.innerHTML=ui.deskTeam?'<small>'+deskHint(G(ui.deskTeam),q)+'</small>':'';
  if(!recommend)return;
  if(!q){toast('先写下问题，或试填一个示例');el('desk-text').focus();return}
  const target=projects().find(g=>q.includes(g.name))||projects().find(g=>g.id===(/供应商|证照|准入/.test(q)?'buy':/支付|超时|修复/.test(q)?'dev':/体验|评审|产品/.test(q)?'lab':/华东|退货|经营|销售|促销|双十二/.test(q)?'sales':''));
  out.innerHTML=target?'<div class="suggestion">'+groupMark(target,36)+'<div class="fill"><b>'+esc(target.name)+'</b><small>'+deskHint(target,q)+'</small></div>'+
    prime('sendDesk '+target.id,'发送到公共讨论','SendHorizontal')+'</div>':
    tip('没有匹配的可用团队。可在上方直接选择团队，或浏览团队服务。');
}
function sendDesk(k){
  const g=projects().find(g=>g.id===k),body=val('desk-text');
  if(!g)return toast('请重新选择可用团队');
  if(!body)return goRoom(k);
  // 不带入该会话暂存的引用、附件或草稿。
  const draft=D.drafts[k]||'',pending=context()===g&&{attachments:ui.attachments,reply:ui.reply};
  ui.attachments=[];ui.reply=null;ui.route='';ui.deskTeam='';D.drafts.desk='';
  goRoom(k);
  el('draft').value=body;
  send();
  if(pending){Object.assign(ui,pending);render(true)}
  if(draft){el('draft').value=draft;updateDraft()}
}
function switchMenu(node){
  if(ui.pop==='team-menu')return closePop();
  const groups=D.groups.filter(g=>g.enabled&&!g.archived);
  pop(node,'<div class="picker-title">切换到公共讨论</div>'+groups.map(g=>btn('group '+g.id,groupMark(g,26)+'<span class="cut">'+esc(g.name)+'</span>'+spacer+(g===G()&&!T()&&ui.page==='chat'?icon('Check',16):''),'option')).join('')+item('page teams','团队管理','Settings2'),'team-menu');
}

function visibleDocument({kind,k,x}){
  const r=anyRoom(k);
  if(!r||(r.team?!canRead(r):!owned(r)))return;
  return kind==='version'?r.team&&versionBy(r,x):r.files.find(f=>f.id===x);
}
function showPreview(kind,k,x){
  const r=anyRoom(k);
  if(!visibleDocument({kind,k,x}))return toast('该版本已不可用或当前身份无权查看');
  closeAll();
  const same=ui.page==='chat'&&context()===r;
  if(!same)goRoom(k);
  const origin=ui.preview?.origin||{tab:ui.tab,panel:ui.panel,scroll:$('.panel-body')?.scrollTop||0};
  ui.preview={kind,k,x,origin};ui.panel=true;ui.tab='chat';ui.showNav=false;
  if(!same&&r.team)ui.sideTab='files';
  render(origin.tab!=='chat');
}
function previewPanel(){
  const {kind,k,x}=ui.preview;
  const doc=journeySheet(kind,k,x)||details(kind,k,x);
  const t=T(k);
  if(kind==='file'&&t?.story&&canRead(t)){
    const file=t.files.find(f=>f.id===x);
    const v=file?.author==='echo'&&file.name==='汇总一页报告'&&versionBy(t,1);
    if(v?.report)doc.html+='<div class="linked-report">'+link('version '+t.id+' 1',v.name+' · v1','FileText')+reviewBody(t,v)+'</div>';
  }
  const back=ui.preview.origin.tab==='files'?'文件与交付':T()?sideNames[ui.sideTab]:'团队空间';
  return '<aside class="panel preview-panel '+(ui.preview.wide?'wide':'')+'" aria-label="产物预览"><div class="panel-top">'+
    link('endPreview',back,'ArrowLeft')+spacer+label(kind==='version'?'正式交付':'工作材料')+ib('wideRead',ui.preview.wide?'PanelRight':'Maximize2',ui.preview.wide?'恢复分栏':'宽屏阅读',16,'desktop')+ib('endPreview','X','关闭预览',17)+'</div>'+
    '<div class="preview-scroll scroll" data-keep="preview-'+esc(k+'-'+kind+'-'+x)+'"><h2 id="previewTitle">'+esc(doc.title)+'</h2>'+doc.html+'</div>'+
    (doc.foot?'<div class="preview-actions button-row">'+doc.foot+'</div>':'')+'</aside>';
}
function endPreview(){
  const origin=ui.preview?.origin;
  ui.preview=null;ui.tab=origin?.tab||'chat';ui.panel=innerWidth>=1160||!!origin?.panel;
  render();
  const pane=$('.panel-body');if(pane&&origin)pane.scrollTop=origin.scroll;
}

// 列表、分组、看板共享相同的团队范围、搜索与状态筛选。
function viewTools(k){
  const list=[['list','列表','List'],...(k==='tasks'?[['board','看板','LayoutGrid']]:[]),['teams','按团队','UsersRound']];
  const teams=D.groups.filter(g=>k!=='artifacts'||D.tasks.some(t=>t.team===g.id&&canRead(t)&&t.versions.length));
  return '<div class="view-controls"><div class="segments">'+list.map(([id,title,i])=>btn('view '+id,icon(i,15)+title,id===ui.view?'selected':'')).join('')+'</div>'+
    '<label class="pick-line">'+icon('Filter',14)+'<select id="teamFilter" aria-label="按团队筛选">'+opt([['','全部团队'],...teams.map(g=>[g.id,g.name])],ui.teamFilter)+'</select></label>'+
    spacer+'</div>';
}
function groupedRecords(entries,draw){
  if(!entries.length)return blank('暂无匹配的记录');
  if(ui.view!=='teams')return '<div class="list-box">'+entries.map(draw).join('')+'</div>';
  return D.groups.map(g=>{
    const selected=entries.filter(e=>e.team===g.id);
    return !selected.length?'':'<section class="record-group">'+row(groupMark(g,27),'<h3>'+esc(g.name)+'</h3>',label(selected.length+' 项'))+'<div class="list-box">'+selected.map(draw).join('')+'</div></section>';
  }).join('');
}
function taskBoard(list){
  const lanes=[['进行中',['active']],[list.some(discussing)?'待启动、等待与异常':'等待与异常',['pending','paused','waiting','blocked']],['待验收与交付',['review','pack','deliver']],['已结束',['done','cancel','closed']]];
  return '<div class="task-board">'+lanes.map(([title,states],n)=>{
    const tasks=list.filter(t=>states.includes(t.state));
    return '<section class="lane lane-'+n+'"><div class="row"><i></i><b>'+title+'</b>'+spacer+'<small>'+tasks.length+'</small></div>'+
      (tasks.map(t=>btn('task '+t.id,row('<small>T-'+t.id+'</small>',spacer,state(t))+'<b>'+esc(t.name)+'</b>'+
      '<small class="cut">'+esc(G(t.team).name)+'</small><p>'+esc(canRead(t)?currentTip(t):'查看访问范围')+'</p>'+
      row(av(t.owner,21),'<small>'+esc(nameOf(t.owner))+'</small>',spacer,'<small>'+(discussionOnly(t)?'':when(t.due))+'</small>'),'board-card')).join('')||'<small class="lane-empty">暂无任务</small>')+'</section>';
  }).join('')+'</div>';
}

function refineAction(act,node){
  const [cmd,k,x]=act.split(' ');
  if(cmd==='switchGroup'){switchMenu(node);return true}
  if(cmd==='recommend'){refreshDesk(true);return true}
  if(cmd==='sendDesk'){sendDesk(k);return true}
  if(cmd==='view'){ui.view=k;render();return true}
  if(cmd==='endPreview'){endPreview();return true}
  if(cmd==='file'||cmd==='version'){showPreview(cmd,k,x);return true}
  if(cmd==='todo'){
    const a=todo(k),t=a&&T(a.tid);
    if(a?.kind==='review'&&t?.story&&canRead(t)&&versionBy(t,a.version)?.report&&ui.page!=='desk'){
      if(a.handler===me()){a.read=true;save()}
      if(el('arrival')?.dataset.todo===a.id)el('arrival').remove();
      showPreview('version',t.id,a.version);return true;
    }
  }
  return resourceAction(cmd,k,x);
}
document.addEventListener('change',e=>{
  const d=e.target;
  if(d.id==='deskTeam'&&ui.page==='desk'){ui.deskTeam=d.value;refreshDesk()}
  if(d.id==='teamFilter'){ui.teamFilter=d.value;el('pageContent').innerHTML=pageContents()}
});

const collaborationModes={
  '去中心化':'成员按职责匹配或自主认领，按依赖协作。',
  '中心化':'由协调成员拆分工作、分派任务并汇总。',
  '圆桌讨论':'成员独立给出意见，再汇总分歧和结论。',
  '混合':'默认按职责协作，指定阶段可单独设置分工方式。',
  '自定义策略':'用团队规则描述分工与失败回退。原型保留规则供核对。'
};
function newTeamSetup(){
  return pair(select('协作模式 · 成员怎样配合','mode',Object.keys(collaborationModes),'去中心化'),
    select('流程编排 · 可选模板','teamWorkflow',presetsList(),'free'))+
    '<small id="modeHint">'+collaborationModes['去中心化']+'</small>'+
    select('公共讨论响应方式 · 新任务默认沿用','roomPolicy',policies,'智能路由')+
    '<div id="coordinator" hidden>'+select('协调成员 · 从已选成员中指定','teamLead',chosenUsers([me()]),me())+'</div>'+
    '<div id="customRules" hidden>'+area('分工规则','customRule','','填写匹配条件和失败时的处理人',2)+'</div>';
}
function refreshLeader(){
  const lead=val('teamLead'),list=checked('roster');
  el('teamLead').innerHTML=opt(chosenUsers(list),list.includes(lead)?lead:me());
}
function applyStages(base,key,roster){
  const result=copy(base),flow=config(key,roster);
  result.label=flow.label;result.stages=flow.stages;
  return result;
}
document.addEventListener('change',e=>{
  if(e.target.id!=='mode')return;
  const mode=val('mode');
  el('modeHint').textContent=collaborationModes[mode];
  if(ui.page==='flow'&&!ui.sheet){
    syncFlow();
    for(const node of $$('[data-mode-text]'))node.textContent=mode;
  }
  if(el('coordinator')){
    el('coordinator').hidden=mode!=='中心化';
    el('customRules').hidden=mode!=='自定义策略';
  }
});
