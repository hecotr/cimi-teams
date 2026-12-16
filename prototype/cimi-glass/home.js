'use strict';

// 工作台：一个连续的雾白工作空间。顶部发起，中部处理待办，下部管理我的工作。
function workMeter(t){
  if(!canRead(t)||discussionOnly(t)||!t.steps.length)return '';
  const total=t.steps.length,n=total-activeSteps(t).length;
  return '<span class="meter" aria-label="已完成 '+n+' / '+total+' 个工作项" title="工作项完成数"><i style="--pct:'+100*n/total+'%"></i>'+n+'/'+total+'</span>';
}
const homePrimaryFilters=['全部','我负责','我参与','进行中','已完成'];
const homeMoreFilters=['我执行','我关注','待启动','等待中','待验收','返工中','异常','讨论已结束','已归档'];
function homeTeams(){
  return D.groups.filter(g=>g.enabled&&!g.archived&&owned(g));
}
function homeTasks(){
  const f=ui.deskFilter||'全部',q=(ui.deskQ||'').trim().toLowerCase(),team=ui.deskTeamFilter||'';
  const has=(...xs)=>xs.join(' ').toLowerCase().includes(q);
  const match=t=>{
    if(team&&t.team!==team)return false;
    if(!has(t.name,G(t.team)?.name||'','T-'+t.id,t.priority||'',nameOf(t.owner)))return false;
    if(f==='全部')return !t.archived;
    if(f==='已归档')return !!t.archived;
    if(t.archived)return false;
    if(f==='我负责')return t.owner===me();
    if(f==='我参与')return t.members?.includes(me());
    if(f==='我执行')return t.steps?.some(s=>s.who===me());
    if(f==='我关注')return t.watch?.includes(me());
    if(f==='进行中')return live(t);
    if(f==='已完成')return t.state==='done';
    if(f==='异常')return !!t.fault||t.state==='blocked';
    return stateOf(t)===f;
  };
  return D.tasks.filter(match).sort(taskOrder);
}
function attentionKind(a){
  return ({review:'交付验收',pack:'业务验收',grant:'权限申请',material:'信息补充',budget:'预算确认',stage:'阶段确认',ruling:'归因裁决',handoff:'工作交接',scope:'要求变更',weeks:'范围确认',expert:'专家复核'})[a.kind]||'待处理';
}
function attentionAction(a){
  return ({review:'查看报告',pack:'业务验收',grant:'审核授权',material:'立即补充',budget:'确认预算',stage:'确认阶段',ruling:'提交裁决',handoff:'接受交接',scope:'查看并决定',weeks:'查看并决定',expert:'查看并决定'})[a.kind]||'立即处理';
}
function attentionCard(a){
  const t=T(a.tid);if(!t)return '';
  return `<article class="attention-card" data-kind="${esc(a.kind)}">
    <div class="ac-body">
      <div class="ac-top">${label(attentionKind(a),'active')}${spacer}<small>${esc(a.due)} 前</small></div>
      <b class="ac-title cut">${esc(a.title)}${a.version?' v'+a.version:''}</b>
      <small class="ac-sub cut">T-${t.id} · ${esc(t.name)}</small>
      <div class="ac-foot">${btn('todo '+a.id,esc(attentionAction(a))+icon('ArrowRight',15),'ac-action','处理 '+a.title)}</div>
    </div>
  </article>`;
}
function deskAttention(){
  const pending=mine();
  if(!pending.length)return '';
  const more=pending.length>3;
  const shown=ui.deskShowAll?pending:pending.slice(0,3);
  return `<section class="desk-section desk-attention" aria-label="需要我处理">
    <div class="desk-section-head">
      <h3>需要我处理 ${counter(pending.length)}</h3>${spacer}
      ${more?btn('deskMore',esc(ui.deskShowAll?'收起':'展开全部 '+pending.length)+icon(ui.deskShowAll?'ChevronUp':'ChevronDown',14),'link'):''}
      ${btn('deskHistory',icon('History',14)+'已处理','link')}
    </div>
    <div class="attention-grid">${shown.map(attentionCard).join('')}</div>
  </section>`;
}
function deskTaskOpen(t){
  if(!canRead(t))return '<div class="work-open-note">'+icon('ShieldCheck',16)+'当前授权范围不包含任务材料。</div>';
  const steps=t.steps||[];
  const pending=todos(t).find(a=>a.handler===me());
  const v=version(t);
  const stepsHtml=discussionOnly(t)?'<div class="work-open-note">'+icon('MessageCircle',16)+'先讨论阶段，尚未派发工作项。</div>':
    steps.length?`<div class="work-open-steps">${steps.slice(0,5).map(s=>`<div class="work-step">
      ${s.who?av(s.who,22):'<span class="unclaimed">'+icon('UserRound',13)+'</span>'}
      <span class="fill cut">${esc(s.name)}</span><small>${esc(s.who?nameOf(s.who):'待认领')}</small>${label(stepState(t,s),s.state==='done'?'done':'active')}
    </div>`).join('')}${steps.length>5?'<small class="work-more-steps">另有 '+(steps.length-5)+' 项工作</small>':''}</div>`:
    '<div class="work-open-note">'+icon('ListChecks',16)+'尚未分配工作项。</div>';
  const latest=t.log?.[0]||t.messages?.filter(m=>m.body)?.at(-1);
  return `<div class="work-task-open">
    <div class="work-open-col"><h4>当前分工</h4>${stepsHtml}</div>
    <div class="work-open-col"><h4>最新进展</h4>
      <p class="work-tip">${esc(canRead(t)?currentTip(t):'查看访问范围')}</p>
      ${latest?`<small class="work-latest">${esc((latest.time?latest.time+' · ':'')+(latest.body||''))}</small>`:''}
    </div>
    <div class="work-open-actions">
      ${pending?soft('todo '+pending.id,'处理待办','Inbox'):''}
      ${v?link('version '+t.id+' '+v.n,'查看交付物','FileText'):''}
      ${link('task '+t.id,'进入任务会话','MessageCircle')}
    </div>
  </div>`;
}
function deskTaskRow(t){
  const open=!!ui.deskOpen?.[t.id];
  const owner=people[t.owner]?t.owner:'';
  const pending=todos(t).find(a=>a.handler===me());
  return `<article class="work-task${open?' open':''}" data-task="${esc(t.id)}">
    <button type="button" class="work-task-head" data-act="deskExpand ${t.id}" aria-expanded="${open}">
      ${groupMark(G(t.team),34)}
      <span class="work-task-main">
        <b class="cut">${esc(t.name)}</b>
        <small class="cut">T-${t.id} · ${esc(G(t.team)?.name||'')} · ${esc(canRead(t)?currentTip(t):'查看访问范围')}</small>
      </span>
      <span class="work-task-meta">
        ${workMeter(t)}
        ${owner?`<span class="work-owner desktop">${av(owner,22)}<small>${esc(nameOf(owner))}</small></span>`:''}
        ${!discussionOnly(t)&&t.due?`<small class="work-due desktop">${esc(when(t.due))}</small>`:''}
        ${state(t)}
        ${pending?'<i class="lit"></i>':''}
        ${icon(open?'ChevronUp':'ChevronDown',16)}
      </span>
    </button>
    ${open?deskTaskOpen(t):''}
  </article>`;
}
function deskWorkBody(){
  const list=homeTasks();
  if(ui.view==='board')return taskBoard(list);
  if(ui.view==='teams')return groupedRecords(list,taskRow);
  return list.length?`<div class="work-task-list">${list.map(deskTaskRow).join('')}</div>`:
    `<div class="empty work-empty">${icon('SquareCheckBig',32)}没有匹配的工作</div>`;
}
function deskFilters(){
  const more=homeMoreFilters.includes(ui.deskFilter);
  return `<div class="desk-filters">
    <div class="desk-filter-chips" role="group" aria-label="筛选我的工作">
      ${homePrimaryFilters.map(f=>btn('deskFilter '+f,esc(f),'chip'+(ui.deskFilter===f?' on':''))).join('')}
    </div>
    <label class="desk-filter-select">${icon('Filter',14)}<select id="deskMoreFilter" aria-label="更多筛选">
      <option value="">更多筛选</option>
      ${homeMoreFilters.map(f=>`<option value="${esc(f)}" ${ui.deskFilter===f?'selected':''}>${esc(f)}</option>`).join('')}
    </select></label>
    <label class="desk-filter-select">${icon('UsersRound',14)}<select id="deskTeamFilter" aria-label="按团队筛选">
      <option value="">全部团队</option>
      ${D.groups.filter(g=>g.enabled&&!g.archived).map(g=>`<option value="${esc(g.id)}" ${ui.deskTeamFilter===g.id?'selected':''}>${esc(g.name)}</option>`).join('')}
    </select></label>
    ${spacer}
    <div class="segments desk-view-seg">${[['list','列表','List'],['board','看板','LayoutGrid'],['teams','按团队','UsersRound']].map(([id,title,i])=>btn('view '+id,icon(i,15)+title,id===ui.view?'selected':'')).join('')}</div>
  </div>`;
}
function dashboard(){
  const pending=mine(),reviews=pending.filter(a=>a.kind==='review').length;
  const active=D.tasks.filter(t=>live(t)&&!t.archived&&t.members?.includes(me())).length;
  const date=new Date().toLocaleDateString('zh-CN',{month:'long',day:'numeric',weekday:'long'});
  const teams=homeTeams();
  if(!teams.some(g=>g.id===ui.deskTeam))ui.deskTeam='';
  return `<main class="page home-page">
    <header class="head desk-head">${navBtn()}
      <div class="desk-title"><h1>工作台</h1><small>${date}</small></div>${spacer}
      ${ib('search','Search','全局搜索')}${link('page guide','体验指南','BookOpen')}${ib('feedback','MessageSquarePlus','记录反馈')}
    </header>
    <div class="desk-scroll scroll" data-keep="desk">
      <div class="desk-wrap">
        <section class="desk-hero">
          <div class="desk-greet">
            <h2>你好，${esc(nameOf(me()))}</h2>
            <p>${pending.length?'有 <strong>'+pending.length+'</strong> 件事需要你处理'+(reviews?'，其中 '+reviews+' 件待验收':''):'待办已清空'}<span class="desk-dot">·</span>${active} 项任务正在进行</p>
          </div>
          <div class="askbox">
            <textarea id="desk-text" maxlength="500" rows="2" aria-label="输入问题或描述任务" placeholder="想交给团队什么事？输入问题或描述期望的结果…">${esc(D.drafts.desk||'')}</textarea>
            <div class="desk-send">
              ${deskPicker()}
              ${btn('newMenu',icon('Plus',16)+'新建','btn ghost desk-new-btn','新建任务、团队或浏览服务')}
              ${link('hint ask','试填退货率问题','Sparkles')}
              ${spacer}
              <span id="deskAction">${deskAction()}</span>
            </div>
            <div id="suggested" aria-live="polite"></div>
          </div>
          <div class="deskLinks">${link('issue','创建任务','SquareCheckBig')}${link('createGroup','创建团队','UsersRound')}${link('page hub','浏览团队服务','Globe')}${link('page guide','体验指南','BookOpen')}</div>
        </section>
        ${deskAttention()}
        <section class="desk-section desk-work" aria-label="我的工作">
          <div class="desk-section-head">
            <h3>我的工作 <small>${homeTasks().length} 项</small></h3>
            <label class="search desk-search">${icon('Search',15)}<input id="deskTaskQuery" aria-label="搜索我的工作" placeholder="搜索任务、团队或编号" value="${esc(ui.deskQ||'')}"></label>
          </div>
          ${deskFilters()}
          <div id="deskWorkBody" data-view="${esc(ui.view)}">${deskWorkBody()}</div>
        </section>
        <div class="desk-bottom">${link('fresh','从头体验','CirclePlay')}${link('feedback list','我的反馈','NotebookPen')}</div>
      </div>
    </div>
  </main>`;
}
function homeAction(cmd,k,x){
  if(cmd==='deskMore'){ui.deskShowAll=!ui.deskShowAll;render();return true}
  if(cmd==='deskHistory'){goPage('todo','已处理');return true}
  if(cmd==='deskExpand'){ui.deskOpen??={};ui.deskOpen[k]=!ui.deskOpen[k];render();return true}
  if(cmd==='deskFilter'){ui.deskFilter=k;render();return true}
  if(cmd==='deskRefresh'){render();return true}
  return false;
}
document.addEventListener('change',e=>{
  const d=e.target;
  if(d.id==='deskTeamFilter'){ui.deskTeamFilter=d.value;el('deskWorkBody').innerHTML=deskWorkBody()}
  if(d.id==='deskMoreFilter'&&d.value){ui.deskFilter=d.value;render()}
});
