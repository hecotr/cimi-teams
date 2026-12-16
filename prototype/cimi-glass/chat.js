function trend(large=false){
  const days='一二三四五六日',a=[3.1,3.55,3.32,4.14,3.89,4.52,4.80],b=[2.55,2.64,2.91,2.71,3.18,3.01,3.20];
  const x=i=>35+i*68.8,y=v=>118-32*(v-2);
  const colors=['#6457ed','#13ad9a'];
  function path(data){
    return data.map((v,i)=>i===0?'M35 '+y(v):'C'+[x(i-1)+29,y(data[i-1]),x(i)-29,y(v),x(i),y(v)].join(' ')).join(' ');
  }
  const fillId='fade'+(large?'big':'mini');
  const chart=`<svg class="chart" viewBox="0 0 486 148" aria-label="第 49 周退货率趋势，周日华东 4.8%，全国 3.2%" role="img">
  <defs><linearGradient id="${fillId}" x1="0" y1="0" x2="0" y2="1"><stop stop-color="#8877ff" stop-opacity=".22"/><stop offset="1" stop-color="#8274ff" stop-opacity=".015"/></linearGradient></defs>
  ${[2,3,4,5].map(v=>`<path d="M35 ${y(v)}H450" stroke="#e7e8f1" stroke-dasharray="3,4"/><text x="0" y="${y(v)+4}">${v}%</text>`).join('')}
  <path d="${path(a)}V118H35Z" fill="url(#${fillId})"/>
  ${[b,a].map((data,j)=>`<path d="${path(data)}" fill="none" stroke="${colors[1-j]}" stroke-width="2.6" stroke-linecap="round"/>
  <circle cx="${x(6)}" cy="${y(data[6])}" r="4.6" stroke="white" stroke-width="2" fill="${colors[1-j]}"/>
  <text x="456" y="${y(data[6])+4}" style="fill:${colors[1-j]};font-weight:600">${data[6]}%</text>`).join('')}
  ${a.map((n,i)=>`<g><text text-anchor="middle" x="${x(i)}" y="141">周${days[i]}</text><rect x="${x(i)-25}" y="6" width="50" height="125" fill="transparent"><title>周${days[i]} · 华东 ${n}% · 全国 ${b[i]}%</title></rect><line x1="${x(i)}" x2="${x(i)}" y1="16" y2="118" stroke="#797e9f" stroke-dasharray="2 3"/></g>`).join('')}
  </svg>`;
  const top=`<div class="chart-title"><b>第 49 周退货率</b>${spacer}<span>华东</span><span>全国</span>${large?'':icon('Maximize2',14)}</div>`;
  return large?`<div class="plot large">${top}${chart}</div><table><tr><th>地区</th>${[...days].map(d=>'<th>周'+d+'</th>').join('')}</tr>${[a,b].map((d,i)=>'<tr><td>'+(i?'全国':'华东')+'</td>'+d.map(v=>'<td>'+v+'%</td>').join('')+'</tr>').join('')}</table><p class="muted">数据来自本地经营样例。全国数据按有效签收订单加权计算。</p>`:btn('chart',top+chart,'plot','展开退货率数据');
}
function taskCard(t){
  const s=t.steps.find(s=>!s.who&&!need(t,s).length&&s.state==='open'&&(!s.candidates||s.candidates.includes(me()))),a=todos(t)[0],v=version(t);
  const owner=owned(t),claim=s&&actionable(t)&&!a;
  const button=!canRead(t)&&!owned(t)?'':a?soft('todo '+a.id,a.handler===me()?'处理待办':'查看待办'):claim?link('claim '+t.id+' '+s.id,'认领工作项','UserRoundPlus'):live(t)&&!discussing(t)&&owner?link('supplement '+t.id,'补充信息','Plus'):'';
  return `<section class="receipt">
   <div class="row">${icon('SquareCheckBig',18,'violet')}<small>T-${t.id}</small><b class="cut">${esc(t.name)}</b>${spacer}${state(t)}</div>
   <div class="rc-text">${esc(!canRead(t)?'相关材料的访问已受限':claim?'待认领工作项 · '+s.name:currentTip(t))}</div>
   ${v&&canRead(t)?link('version '+t.id+' '+v.n,v.name+' v'+v.n,'FileText'):''}
   <div class="rc-foot">${members(t.members.filter(bot),4,25)}${spacer}${button}${btn('task '+t.id,'进入任务会话'+icon('ArrowRight',15),'open-room')}</div>
  </section>`;
}
function fileLink(r,f){
  return btn('file '+r.id+' '+f.id,icon(f.chart?'ChartColumnIncreasing':'FileText',18)+'<span class="cut">'+esc(f.name)+'</span>'+label('v'+f.n),'filelink');
}
function say(m,r){
  const k=m.from, sender=people[k],sys=k==='cimi', isTask=!!r.team;
  const right=k===me()&&preferences().messageSide==='right';
  const quoted=r.messages.find(x=>x.id===m.reply),f=r.files.find(f=>f.id===m.file);
  const act=ib('reply '+m.id,'Reply','引用消息',16)+(!isTask?ib('issue '+m.id,'SquareCheckBig','从这条消息创建任务',16):(actionable(r)?ib('addWork '+r.id+' '+m.id,'ListPlus','转为工作项',16):''))+ib('msgMenu '+m.id,'Ellipsis','更多操作',17);
  return `<article class="msg${right?' own-right':''}" id="m${m.id}">
    ${sys?av(k,35):btn('profile '+k+' '+r.id,av(k,37),'sender',sender.name)}
    <div class="msg-content">
      <div class="by">${sys?'<b>Cimi Teams</b>':btn('profile '+k+' '+r.id,esc(sender.name),'author')}${bot(k)?label('Agent','bot'):m.fast?label('快速查询','bot'):''}<time>${m.time}</time>${D.saved.includes(m.id)?icon('Bookmark',13,'violet'):''}${spacer}${ib('msgMenu '+m.id,'Ellipsis','消息操作',16,'touch-more')}</div>
      ${quoted?btn('jump '+quoted.id,esc(nameOf(quoted.from)+' · '+quoted.body),'quote cut'):''}
      ${m.body?'<p class="body">'+rich(m.body)+'</p>':''}
      ${m.chart?trend():''}
      ${messageDetails(m,r)}
      ${f?fileLink(r,f):''}
      ${(m.files||[]).map(key=>r.files.find(f=>f.id===key)).filter(Boolean).map(f=>fileLink(r,f)).join('')}
      ${m.version?link('version '+r.id+' '+m.version,r.expected+' v'+m.version,'FileText'):''}
      ${(m.cards||[]).map(tid=>taskCard(T(tid))).join('')}
      ${m.source?link('source '+r.id+' '+m.source,'查看原消息','CornerUpLeft'):''}
      ${m.dispute&&r.dispute==='open'?soft('verify '+r.id,'发起定向验证','GitBranch'):''}
      ${m.likes?.length?btn('react '+m.id,'👍 '+m.likes.length,'reaction'):''}
    </div>
    <div class="msg-tools">${ib('react '+m.id,'SmilePlus','点赞',16)+act}</div>
  </article>`;
}
function composer(r){
  if(!owned(r)||r.archived||r.team&&(!live(r)||!canRead(r)))return `<div class="readonly">${icon('Eye',16)} ${!owned(r)||r.team&&!canRead(r)?'当前为只读视角':r.state==='closed'?'讨论已结束，历史记录可查':'任务已结束，历史记录可查'}</div>`;
  const q=r.messages.find(x=>x.id===ui.reply),draft=D.drafts[r.id]||'';
  return `<div class="compose-area"><div class="composer">
  ${q?row('<div class="quote cut fill">'+esc(nameOf(q.from)+' · '+q.body)+'</div>',ib('unquote','X','取消引用',14)):''}
  ${ui.attachments.length?'<div class="row pending">'+ui.attachments.map((f,i)=>btn('detach '+i,'<span class="cut">'+esc(f.name)+'</span>'+icon('X',14),'attachment')).join('')+'</div>':''}
  <textarea id="draft" aria-label="消息内容" rows="2" placeholder="${discussing(r)?'说说你的想法，或 @ 成员征求意见':r.team?'在任务会话中补充信息，@ 指定成员':'发消息，或直接描述要完成的任务。输入 @ 提及成员'}">${esc(draft)}</textarea>
  <div class="tools foot-tools">
   ${ib('attach','Paperclip','添加附件',20)}${ib('mentions','AtSign','提及成员',20)}${ib('emoji','Smile','表情',20)}
   <i class="slash"></i>${discussing(r)?btn('summarizeDiscussion '+r.id,icon('MessageSquareText',16)+'整理讨论','compose-action','整理最近的讨论内容'):r.team?btn('addWork '+r.id,icon('ListPlus',18)+'工作项','compose-action'):btn('issue',icon('SquareCheckBig',16)+'创建任务','compose-action','填写表单创建任务')}
   ${spacer}${discussing(r)?(canStart(r)?link('inviteDiscussion '+r.id,'邀请成员','UserRoundPlus'):''):''}${ib('send','SendHorizontal',preferences().shortcut==='ctrl'?'Ctrl + Enter 发送':'Enter 发送',20,'send')}
  </div><input id="upload" multiple hidden type="file">
  </div><div class="routing">${btn('routeMenu',esc(routeTitle())+icon('ChevronDown',12),'route-choice')}<div id="routeHint" aria-live="polite"></div></div></div>`;
}
function thread(r){
  const cutAt=r.messages.findIndex(m=>m.time!=='昨天');
  const pin=(!r.team||canRead(r))&&r.messages.find(m=>m.id===r.pin);
  const allowed=!r.team||canRead(r);
  const report=allowed&&r.team&&r.state==='review'&&version(r)?.report;
  const count=report?1:4;
  const foldable=allowed&&r.team&&!discussionOnly(r)&&r.messages.length>7;
  const folded=foldable&&!ui.historyOpen?.[r.id];
  const history=foldable?btn('history '+r.id,icon(folded?'ChevronDown':'ChevronUp',15)+
    (folded?'展开较早的 '+(r.messages.length-count)+' 条协作记录':'收起较早的协作记录'),'history'):'';
  const summary=report&&folded?
    '<section class="brief"><b>华东退货率从 5% 升至 8%</b><p>渠道 A 占新增退货的 75%。'+esc(report.limits)+'</p>'+
    row(members(r.members.filter(bot),4,24),'<small>已完成 '+(r.steps.length-activeSteps(r).length)+' 项工作</small>',spacer,link('tab files','查看依据','FileText'))+'</section>':'';
  const messages=!allowed?blank('当前授权范围不包含此任务的讨论内容','ShieldCheck'):
    history+summary+(folded?r.messages.slice(-count).map(m=>say(m,r)).join(''):
    r.messages.map((m,i)=>(i===cutAt?(cutAt>0?'<div class="today-wrap">':'')+'<div class="day">今天</div>':'')+say(m,r)).join('')+(cutAt>0?'</div>':''));
  return `<div class="feed scroll" data-keep="feed-${r.id}">
   ${pin?btn('jump '+pin.id,icon('Pin',14)+'<span class="cut">'+esc(pin.body)+'</span>','pinned'):''}
   ${messages||blank('在公共会话里开始协作','MessageCircle')}
   ${r.team?liveCard(r):''}
   </div>${composer(r)}`;
}
function panel(g,t){
  if(ui.preview)return previewPanel();
  const r=t||g;
  return `<aside class="panel">
   <div class="panel-top">${icon(t?'SquareCheckBig':'Layers',18)}<b>${t?'任务详情':'团队空间'}</b>${spacer}${ib('panel','X','收起侧栏',17)}</div>
   <div class="panel-body scroll" data-keep="panel-${r.id}-${ui.sideTab||'summary'}">
    ${t?taskDetails(t):groupPanel(g)}
   </div></aside>`;
}
function groupPanel(g){
  const active=taskList(g).filter(live),conf=g.config;
  return `<section class="member-sec">
   ${sect('团队成员 <small>'+g.members.length+'</small>',owned(g)?link('invite '+g.id,'添加成员','UserRoundPlus'):ib('members '+g.id,'UsersRound','查看成员',17))}
   ${g.members.map(k=>teamMember(g,k)).join('')}
  </section>
  <section>${sect('活跃任务 <small>'+active.length+'</small>',ib('issue','Plus','创建任务',18))}
   ${active.map(t=>btn('task '+t.id,`<div class="row">${dot(t)}<b class="cut">${esc(t.name)}</b>${spacer}${state(t)}</div><div class="card-sub"><small>T-${t.id}</small><small>·</small><small>${discussionOnly(t)?'先讨论':t.due?when(t.due)+'截止':'未设期限'}</small>${spacer}${members([...new Set(t.steps.map(s=>s.who).filter(Boolean))],3,22)}</div>`,'mini-task')).join('')||'<small>暂无进行中的任务</small>'}
  </section>
  <section class="flowbox">${sect('协作编排',ib('flow '+g.id,'Settings2','编辑协作编排',17))}
    ${btn('flow '+g.id,`<span class="flow-art"><i></i><i></i><i></i></span><span><b>${esc(conf.mode)}</b><small class="cut">${esc(conf.stages.length?conf.label+' · '+conf.stages.length+' 个阶段':'无固定流程')}</small></span>${spacer}${icon('ChevronRight',15)}`,'flow-tile')}
  </section>
  ${groupResources(g)}
  ${btn('resources '+g.id,icon('BookOpen',16)+'团队资料与记忆'+spacer+icon('ChevronRight',14),'resources')}`;
}
function shell(){
  const g=G(),t=T();
  const body=ui.page==='chat'?`<main class="room-main">${chatHead()}${!t||ui.tab==='chat'?thread(context()):workspace(t)}</main>${ui.panel?'<div class="veil panel-veil" data-act="panel"></div>'+panel(g,t):''}`:pageView();
  return `${sidebar()}${ui.showNav?'<div class="veil nav-veil" data-act="nav"></div>':''}${body}`;
}
function render(bottom=false){
  if(ui.preview&&(ui.page!=='chat'||context()?.id!==ui.preview.k||!visibleDocument(ui.preview)))ui.preview=null;
  if(ui.page==='team'&&!canConfigure(ui.teamKey))ui.page='teams';
  const team=ui.page==='team'&&$('.team-page');
  const reading=$('.preview-scroll');
  const openSections=reading?$$('details',reading).map(d=>d.open):[];
  const positions=Object.fromEntries($$('[data-keep]').map(e=>[e.dataset.keep,e.scrollTop]));
  const draft=el('draft'),focus=draft&&document.activeElement===draft,idx=draft?.selectionStart;
  const botInput=el('bot-input'),botFocus=botInput&&document.activeElement===botInput,botPos=botInput?.selectionStart;
  const app=el('app');app.className=(ui.sideOpen?'side-open ':'')+(ui.showNav?'show-nav ':'')+(ui.page==='chat'&&ui.panel?'has-panel'+(ui.preview?' previewing':''):'');
  window.unmountKit();
  app.innerHTML=shell();
  window.mountKit();
  if(team&&team.dataset.editing===ui.teamKey&&team.dataset.user===me()){
    $('.team-page').replaceWith(team);selectTeamSection(ui.teamSection);
  }
  afterScreen();
  const preview=$('.preview-scroll');
  if(preview&&reading?.dataset.keep===preview.dataset.keep)$$('details',preview).forEach((d,i)=>d.open=!!openSections[i]);
  $$('[data-keep]').forEach(e=>{
    const key=e.dataset.keep;
    e.scrollTop=(key.startsWith('feed-')||key.startsWith('bot-thread'))&&(bottom||!(key in positions))?e.scrollHeight:positions[key]||0;
  });
  if(focus&&el('draft')){el('draft').focus();el('draft').setSelectionRange(idx,idx)}
  if(botFocus&&el('bot-input')){el('bot-input').focus();el('bot-input').setSelectionRange(botPos,botPos)}
  if(el('draft'))updateHint();
  document.title=pageName()+' · Cimi Teams';
}
function refresh(bottom=false){save();render(bottom);if(ui.sheet)paintSheet()}
