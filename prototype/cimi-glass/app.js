'use strict';
const $=(s,root=document)=>root.querySelector(s);
const $$=(s,root=document)=>[...root.querySelectorAll(s)];
const el=k=>document.getElementById(k);
const esc=(v='')=>String(v??'').replace(/[&<>"']/g,k=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[k]));
const mobile=()=>innerWidth<=790;
const ui={page:'bot',g:'sales',t:'',tab:'chat',panel:innerWidth>=1160,showNav:false,sideOpen:false,fold:{dev:true,buy:true,lab:true},filter:'全部',q:'',deskFilter:'全部',deskQ:'',deskTeamFilter:'',deskOpen:{},editor:null,sheet:null,reply:null,attachments:[],pop:null};
const icon=(i,size=18,cls='')=>`<svg class="ico ${cls}" aria-hidden="true" width="${size}" height="${size}" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round" stroke-linecap="round">${glyphs[i]||glyphs.Circle}</svg>`;
const btn=(act,html,cls='',tip='')=>`<button type="button" class="${cls}" data-act="${esc(act)}" ${tip?'title="'+esc(tip)+'" aria-label="'+esc(tip)+'"':''}>${html}</button>`;
const ib=(act,i,tip,size=18,cls='')=>btn(act,icon(i,size),'ib '+cls,tip);
const action=(act,text,i='',cls='')=>btn(act,(i?icon(i,16):'')+esc(text),'btn '+cls);
const prime=(act,text,i='')=>action(act,text,i,'primary');
const soft=(act,text,i='')=>action(act,text,i,'soft');
const link=(act,text,i='')=>btn(act,(i?icon(i,15):'')+esc(text),'link');
const label=(text,cls='')=>`<span class="tag ${cls}">${esc(text)}</span>`;
const row=(...args)=>'<div class="row">'+args.join('')+'</div>';
const spacer='<span class="fill"></span>';
const counter=n=>n>0?'<span class="counter">'+n+'</span>':'';
const blank=(text,i='Inbox')=>`<div class="empty">${icon(i,34)}${text}</div>`;
const tip=(text)=>`<div class="note">${icon('Info',16)}<span>${esc(text)}</span></div>`;
const line=(k,v)=>`<div class="line"><span>${k}</span><div>${v}</div></div>`;
const sect=(title,more='')=>`<div class="sect"><h3>${title}</h3>${more}</div>`;
const tabs=(options,value,act)=>`<div class="tabs">${options.map(([k,n])=>btn(act+' '+k,n,k===value?'on':'')).join('')}</div>`;
const when=d=>!d?'未设期限':d===dateStr()?'今天':d===dateStr(1)?'明天':d.slice(5).replace('-','月')+'日';
let toastTimer;
function toast(txt){
  const n=el('notice');n.textContent=txt;n.classList.add('show');
  clearTimeout(toastTimer);toastTimer=setTimeout(()=>n.classList.remove('show'),3000);
}
function av(k,size=34){
  const p=people[k];
  if(!p)return '<span class="unclaimed">'+icon('UserRound',16)+'</span>';
  const common=`style="--s:${size}px;`;
  if(k==='cimi')return `<span class="avatar sys" ${common}"><img alt="" src="assets/cimi.svg"></span>`;
  if(human(k))return `<span class="avatar person" title="${p.name}" ${common}background-position:${[.45,50,99.55][p.photo%3]}% ${[.45,50,99.55][Math.floor(p.photo/3)]}%"></span>`;
  const ears=[
    '<path d="M20 13V7m-4 0h8" stroke-width="3"/>',
    '<path d="M15 14 10 7m16 6 4-6" stroke-width="3.5"/>',
    '<path d="M10 17V7l9 7m2 0 9-7v10" stroke-width="3"/>',
    '<path d="M14 12h12" stroke-width="6"/>'
  ][p.shape];
  return `<span class="avatar robot" title="${p.name}" ${common}background:${p.tone}">
  <svg viewBox="0 0 40 40" fill="none"><g stroke="${p.color}" stroke-linecap="round" fill="${p.color}">${ears}
   <rect x="4" y="19" width="32" height="8" rx="3"/><rect x="7" y="11" width="26" height="22" rx="${[9,11,7,5][p.shape]}"/></g>
   <rect x="9.5" y="14.5" width="21" height="15" rx="7" fill="#fff" opacity=".98"/>
   <path d="M16 20v4m8-4v4" stroke="#202938" stroke-width="3" stroke-linecap="round"/></svg></span>`;
}
function members(ids,n=4,size=25){
  return `<span class="pile">${[...new Set(ids)].slice(0,n).map(k=>av(k,size)).join('')}${ids.length>n?'<span class="overflow-num">+'+(ids.length-n)+'</span>':''}</span>`;
}
function groupMark(g,size=26){
  return `<span class="mark ${g.icon}" style="--s:${size}px">${icon(g.icon,Math.round(size*.61))}</span>`;
}
const state=t=>label(stateOf(t),t.state);
const dot=t=>icon(({pending:'MessageCircle',closed:'Archive',done:'CircleCheck',paused:'CirclePause',blocked:'CircleAlert',review:'Clock3',pack:'Clock3',waiting:'Clock',cancel:'Circle'})[t.state]||'CircleDashed',16,'status '+t.state);
const roles=(r,k)=>r.roles?.[k]||people[k]?.role;
const personBtn=(k,r=context())=>btn('profile '+k+' '+r.id,av(k,23)+'<span>'+nameOf(k)+'</span>','who');
function teamMember(r,k){
  const s=r.steps?.find(s=>s.who===k&&s.state!=='done');
  const role=s?stepState(r,s):roles(r,k);
  return btn('profile '+k+' '+r.id,av(k,31)+`<span class="cut">${nameOf(k)}${k===me()?'（我）':''}</span>${bot(k)?label('Agent','bot'):''}${spacer}<small class="cut">${esc(role)}</small>`,'member');
}
function rich(s){
  return esc(s).replace(/@[\w一-龥]+/g,m=>'<strong>'+m+'</strong>').replace(/(\d+(?:\.\d+)?%)/g,'<b>$1</b>');
}
const navPages={settings:['Settings','Teams 设置'],bot:['Bot','Super Cimi'],desk:['LayoutDashboard','工作台'],hub:['Globe','Teams Hub'],lab:['Gauge','运行与评估'],guide:['BookOpen','体验指南'],todo:['Inbox','我的待办'],tasks:['SquareCheckBig','任务中心'],artifacts:['FolderClosed','交付物'],library:['LibraryBig','资源'],teams:['UsersRound','团队管理'],ops:['Activity','运行监控'],pack:['Package','Cimi Pack'],saved:['Bookmark','我的收藏']};
function sidebar(){
  const badges=preferences().badges;
  const navItem=k=>btn('page '+k,icon(navPages[k][0],18)+navPages[k][1]+spacer+(badges&&k==='desk'?counter(mine().length):''),'navitem '+(ui.page===k||k==='desk'&&['todo','tasks'].includes(ui.page)||k==='teams'&&['team','flow'].includes(ui.page)?'chosen':''));
  const rooms=D.groups.filter(g=>g.enabled&&!g.archived).map(g=>{
    const chosen=ui.page==='chat'&&ui.g===g.id, open=!ui.fold[g.id];
    return `<div class="group">
      <div class="group-heading">
       ${btn('toggle '+g.id,groupMark(g,27)+'<b class="cut">'+esc(g.name)+'</b>'+spacer+(open||!badges?'':counter(taskList(g).filter(t=>todos(t).some(a=>a.handler===me())).length))+(chosen?'':icon(open?'ChevronDown':'ChevronRight',15)),'group-name')}
       ${chosen?ib('switchGroup','ChevronsUpDown','切换到其他团队',16):''}
      </div>
      ${open?`<div class="group-list">
        ${btn('group '+g.id,icon('MessageCircle',16)+'公共讨论','room '+(chosen&&!ui.t?'chosen':''))}
        ${taskList(g).map(t=>btn('task '+t.id,dot(t)+'<span class="cut">'+esc(t.name)+'</span>'+(badges&&todos(t).some(a=>a.handler===me())?'<i class="lit"></i>':''),'room '+(chosen&&t.id===ui.t?'chosen':''),t.name+' · '+stateOf(t))).join('')}
      </div>`:''}
    </div>`;
  }).join('');
  return `<aside class="side">
    <div class="brand">${btn('home','<img src="assets/cimi.svg" alt="">Cimi Teams','logo')}${spacer}${ib('newMenu','SquarePen','发起协作',19)}</div>
    ${btn('search',icon('Search',16)+'搜索'+spacer+'<kbd>Ctrl K</kbd>','lookup')}
    <div class="actions">${navItem('desk')}${navItem('bot')}${navItem('artifacts')}${navItem('library')}</div>
    <div class="side-label">${btn('switchGroup','团队会话 '+icon('ChevronDown',14),'switch-group','快速切换团队')} ${spacer}${ib('createGroup','Plus','创建团队',17)}</div>
    <div class="rooms scroll" data-keep="side">${rooms||blank('暂无启用团队')}</div>
    <div class="actions bottom">${navItem('teams')}${btn('moreTools',icon('Ellipsis',18)+'更多工具'+spacer+icon(ui.moreTools?'ChevronUp':'ChevronDown',14),'navitem')}
    <div class="tools-extra" ${ui.moreTools?'':'hidden'}>${navItem('hub')}${navItem('lab')}${navItem('guide')}</div></div>
    <div class="identity">${btn('identity',av(me(),32)+'<b>'+nameOf(me())+'</b>'+icon('ChevronsUpDown',14),'','切换演示身份')+spacer+ib('feedback','MessageSquarePlus','记录反馈')+ib('settings','Settings','Teams 设置',18,ui.page==='settings'?'active':'')}</div>
  </aside>`;
}
const navBtn=()=>ib('nav',mobile()?'Menu':'PanelLeft','打开或收起侧栏',21,'nav-toggle');
function chatHead(){
  const g=G(),t=T(),r=context();
  const options=t?
    btn('source '+t.id,icon('CornerUpLeft',15)+'原消息','ghost desktop','返回原消息')+btn('control '+t.id,icon('Settings2',17)+'<span>任务管理</span>','ghost task-admin','任务管理'):
    btn('members '+r.id,members(r.members,4,28),'head-pile','团队成员')+ib('teamConfig '+g.id,'Settings2','团队设置',19,'desktop');
  return `<header class="head">${navBtn()}
  <div class="title-line">${t?`<small>T-${t.id}</small><h1 class="cut">${esc(t.name)}</h1>${state(t)}`:btn('switchGroup',`<h1 class="cut">${esc(g.name)}</h1>${icon('ChevronDown',16)}`,'group-title','切换团队')+'<i class="slash"></i><span class="sub">公共讨论</span>'}</div>
  ${spacer}<div class="tools">${btn('policy',icon('Zap',15)+'<span>'+esc(r.config.policy)+'</span>','ghost room-policy','会话响应方式 · '+r.config.policy)}${options}<i class="slash desktop"></i>${ib('search here','Search','搜索当前会话',19)}${ib('panel','PanelRight','协作侧栏',19,ui.panel?'litbtn':'')}</div></header>
  ${t?tabs([['chat','任务会话'],...(discussionOnly(t)?[['files','讨论资料']]:[['work','工作项 '+t.steps.length],['files','文件与交付']]),['events','动态与决策']],ui.tab,'tab')+attentionBar(t):''}`;
}
