'use strict';
const $=(s,root=document)=>root.querySelector(s);
const $$=(s,root=document)=>[...root.querySelectorAll(s)];
const el=k=>document.getElementById(k);
const esc=(v='')=>String(v??'').replace(/[&<>"']/g,k=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[k]));
const mobile=()=>innerWidth<=790;
const ui={page:'chat',g:'sales',t:'',tab:'chat',panel:false,showNav:false,fold:{dev:true,buy:true,lab:true},filter:'全部',q:'',editor:null,sheet:null,reply:null,attachments:[],pop:null};
const icon=(i,size=18,cls='')=>`<svg class="ico ${cls}" aria-hidden="true" width="${size}" height="${size}" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.55" stroke-linejoin="round" stroke-linecap="round">${glyphs[i]||glyphs.Circle}</svg>`;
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
const tones={lin:'clay',zhou:'slate',chen:'moss',nova:'slate',probe:'jade',echo:'sand',atlas:'moss',sec:'clay',perf:'slate',lan:'jade',zhao:'sand',pico:'jade',iris:'clay',bai:'sand',wu:'slate'};
function av(k,size=34){
  const p=people[k];
  if(!p)return '<span class="unclaimed">'+icon('UserRound',16)+'</span>';
  const brand=k==='cimi'||k==='assistant';
  const mark=brand?'<span class="cimi-glyph"></span>':esc(p.name.slice(0,1));
  return `<span class="avatar ${brand?'sys':tones[k]||'stone'}" title="${esc(p.name)}" style="--s:${size}px">${mark}</span>`;
}
function members(ids,n=4,size=25){
  return `<span class="pile">${[...new Set(ids)].slice(0,n).map(k=>av(k,size)).join('')}${ids.length>n?'<span class="overflow-num">+'+(ids.length-n)+'</span>':''}</span>`;
}
function groupMark(g,size=26){
  const members=g.parent?[g.owner,...g.members.filter(bot),...g.members]:g.members;
  const parts=[...new Set(members)].slice(0,4);
  if(parts.length<4)return '<span class="avatar stone" style="--s:'+size+'px">'+icon(g.icon,Math.round(size*.57))+'</span>';
  return '<span class="mark" style="--s:'+size+'px">'+parts.map(k=>'<span class="avatar '+(tones[k]||'stone')+'">'+esc(nameOf(k)[0])+'</span>').join('')+'</span>';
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
const navPages={agenda:['CalendarCheck','工作安排'],rules:['CalendarClock','例行规则'],settings:['Settings','Teams 设置'],desk:['LayoutDashboard','工作台'],hub:['Globe','Teams Hub'],lab:['Gauge','运行与评估'],guide:['BookOpen','体验指南'],todo:['Inbox','我的待办'],tasks:['SquareCheckBig','任务中心'],artifacts:['FolderClosed','交付物'],library:['LibraryBig','资源库'],teams:['UsersRound','团队管理'],ops:['Activity','运行监控'],pack:['Package','Cimi Pack'],saved:['Bookmark','我的收藏']};
const workPages=['agenda','todo','tasks','artifacts','library','rules','desk'];
const workLabels=['今天','我的待办','全部任务','交付物','资源库','例行规则','工作台'];
const workSwitch=()=>'<nav class="work-switch" aria-label="工作安排">'+workPages.map((k,i)=>btn('page '+k,workLabels[i],ui.page===k?'on':'')).join('')+'</nav>';
function roomSignal(g){
  if(!preferences().badges||!owned(g))return '';
  const active=taskList(g).filter(live);
  const need=active.some(t=>todos(t).some(a=>a.handler===me()));
  const state=need?'await':active.some(t=>t.fault||t.risk)?'risk':g.run||active.some(t=>t.state==='active')?'busy':'';
  return state?'<i aria-label="'+({await:'等你处理',risk:'受阻',busy:'运行中'})[state]+'" class="signal '+state+'"></i>':'';
}
function roomLink(g){
  const current=ui.page==='chat'&&ui.g===g.id;
  const mark=g.parent?icon('CornerUpLeft',15,'indent-icon'):g.personal&&g.personal!=='council'?av(g.config.lead,27):groupMark(g,27);
  return btn('group '+g.id,mark+'<span class="cut">'+esc(g.id==='range'?'优惠券灰度预研':g.name)+'</span>'+spacer+roomSignal(g),
    'room'+(current?' chosen':'')+(g.parent?' child':''),g.name+(g.parent?'（专项）':g.personal==='council'?' · 单人 Team':''));
}
function sidebar(){
  const list=D.groups.filter(visibleGroup),rooms=list.filter(g=>!g.parent);
  const main=rooms.filter(g=>g.project||g.id==='sales'||g.id===ui.g||g.pinned);
  const projects=main.map(g=>roomLink(g)+list.filter(h=>h.parent===g.id&&h.watch?.includes(me())).map(roomLink).join('')).join('');
  const badges=preferences().badges;
  return `<aside class="side">
    <div class="brand">${btn('home','<span class="cimi-glyph"></span>Cimi Teams','logo')}${spacer}${ib('newMenu','SquarePen','发起协作',18)}</div>
    ${btn('search',icon('Search',17)+'搜索与召唤'+spacer+'<kbd>⌘K</kbd>','lookup')}
    ${btn('page agenda',icon('CalendarCheck',18)+'工作安排'+spacer+(badges?counter(agendaPending().length):''),'navitem '+(workPages.includes(ui.page)?'chosen':''))}
    <nav class="rooms scroll" data-keep="side" aria-label="协作者">
      <div class="side-label">个人协作者${spacer}${ib('personalMenu','Plus','添加个人协作者',16)}</div>
      ${privateRooms().filter(g=>!g.hidden).map(roomLink).join('')}
      <div class="side-label">项目协作${spacer}${ib('projectMenu','Plus','添加项目协作',16)}</div>
      ${projects}
      ${btn('switchGroup',icon('ChevronsUpDown',16)+'切换团队','room more-rooms','切换到其他团队')}
    </nav>
    <div class="identity">${btn('identity',av(me(),31)+'<span><b>'+nameOf(me())+'</b><small>'+esc(people[me()].role)+'</small></span>'+icon('ChevronsUpDown',14),'','切换演示身份')+spacer+
      ib('theme',D.theme==='dark'?'Sun':'Moon',D.theme==='dark'?'切换到亮色':'切换到暗色',17)+ib('govern','Settings','治理与设置',18)}</div>
  </aside>`;
}
const navBtn=()=>ib('nav','Menu','团队会话',21,'mobile-nav');
function chatHead(){
  const g=G(),t=T(),r=context();
  const back=t?g:g.parent?G(g.parent):null;
  const mode=t?'T-'+t.id+' · '+(t.revise?'返工中':stateOf(t)):g.personal?g.personal==='council'?'单人 Team · Council':'仅自己可见':g.parent?'专项 · '+nameOf(g.owner)+' 负责':g.project?'项目 Team':'公共讨论';
  const title=t||g.personal||g.parent?'<h1 class="cut">'+esc(r.name)+'</h1>':
    btn('switchGroup','<h1 class="cut">'+esc(r.name)+'</h1>'+icon('ChevronDown',15),'group-title','切换团队');
  return `<header class="head">${navBtn()}
    <div class="title-line">${back?btn('group '+back.id,icon('ArrowLeft',16)+'<span class="cut">'+esc(back.name)+'</span>','back-room','返回 '+back.name):''}
    ${title}<small class="sub cut">${esc(mode)}</small></div>
    ${spacer}<div class="tools">${ib('search here','Search','搜索当前会话',18,'desktop')}${ib('panel','PanelRight',ui.panel?'收起侧栏':'打开协作侧栏',19,ui.panel?'litbtn':'')}${ib('roomMore','Ellipsis','更多操作',19)}</div></header>
    ${discussing(t)&&canRead(t)?discussionBar(t):''}`;
}
