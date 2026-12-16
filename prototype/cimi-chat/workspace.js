'use strict';
const sk=(t,s)=>t.id+' '+s.id;
const stepBy=(t,key)=>t.steps.find(s=>s.id===key);
const heading=(k,html)=>`<div class="block"><h3>${k}</h3>${html}</div>`;
function stepLine(t,s,full=false){
  const done=s.state==='done',owner=s.who,locked=need(t,s).length;
  const status=stepState(t,s),act='work '+sk(t,s);
  const sym=done?icon('CircleCheck',17,'good'):locked?icon('Clock',16,'muted'):icon(owner?'CircleDashed':'Circle',17,owner?'accent':'muted');
  const foot=[s.helpers.length?'协作 '+s.helpers.map(nameOf).join('、'):'',locked?'等待 '+need(t,s).map(i=>t.steps[i].name).join('、'):'',done?s.output:''].filter(Boolean).join(' · ');
  return btn(act,sym+`<div class="fill"><b class="cut">${esc(s.name)}</b>${full&&foot?'<small class="cut">'+esc(foot)+'</small>':''}</div>${full?label(status,done?'done':locked?'':'active'):''}${owner?(full?members([owner,...s.helpers],3,25):av(owner,23)):label('认领','waiting')}${full?icon('ChevronRight',15):''}`,'step '+(full?'full':'')+(done?' finished':''),s.name+' · '+status+' · '+nameOf(owner));
}
function mainAction(t){
  if(!owned(t))return '';
  if(discussing(t))return '';
  if(!live(t))return t.archived?'':action('archive '+t.id,'归档任务','Archive');
  if(t.state==='paused')return prime('pause '+t.id,'恢复任务','Play');
  const visit=todos(t).find(a=>a.kind==='grant')||todos(t)[0];
  if(visit?.kind==='proof'&&t.scenario?.kind==='supplier'&&t.steps[0].state!=='done'&&actionable(t))return scenarioAction(t);
  if(visit)return prime('todo '+visit.id,visit.handler===me()?'处理待办':'查看待办','Inbox');
  if(t.fault)return t.fault==='denied'?prime('retry '+t.id,'重新申请授权','ShieldCheck'):soft('control '+t.id,'处理异常','Activity');
  if(t.dev)return link('task '+t.id,'回到任务会话','MessageCircle');
  if(t.story)return journeyAction(t);
  if(t.scenario&&!t.revise)return scenarioAction(t);
  if(t.state==='deliver')return prime('deliver '+t.id,'提交到 Pack','Package');
  if(t.dispute==='open')return prime('verify '+t.id,'发起定向验证','GitBranch');
  const v=version(t);
  if(t.id==='108'&&(!v||v.n===2||t.revise))return prime('publish '+t.id,v?.n===2?'按新要求提交 v3':'提交返工版 v'+(v.n+1),'Upload');
  if(v&&['testing','submitted'].includes(v.state))return prime('check '+t.id+' '+v.n,v.state==='testing'?'接收 v'+v.n+' 测试结果':'发起独立验证','CircleCheck');
  const s=activeSteps(t).find(s=>!need(t,s).length&&s.state!=='done');
  if(s)return prime('work '+sk(t,s),s.who?'处理工作项':'认领工作项','SquareCheckBig');
  if(t.stage<t.config.stages.length-1)return prime('advance '+t.id,'确认阶段','GitBranch');
  if(!v||t.revise)return prime('publish '+t.id,'提交交付物','Upload');
  return prime('review '+t.id,'提交协作验收','CircleCheck');
}
function liveCard(t){
  if(discussionOnly(t))return '';
  if(!canRead(t)&&!owned(t))return '';
  if(t.story&&canRead(t))return journeyCard(t);
  if(t.scenario&&!t.revise&&canRead(t))return scenarioCard(t);
  const a=todos(t)[0],v=version(t);
  let title=a?.title||currentStage(t)?.name||'当前分工';
  let body=currentTip(t);
  if(t.dispute==='open'){title='归因存在分歧';body='渠道与售后证据指向不同原因，需交叉验证。'}
  else if(t.id==='108'&&v.n===2){title='需求变更 · 验收条件 v2';body='v2 针对常规流量。请提交包含峰值场景的 v3，单独验证。'}
  return `<div class="next"><div class="row">${icon(a?'Inbox':'GitBranch',17,'accent')}<b>${esc(title)}</b>${spacer}${state(t)}</div>
    <p>${esc(body)}</p><div class="button-row">${mainAction(t)}${t.id==='201'&&actionable(t)?action('resubmit '+t.id,'补件复核','FilePlus2'):''}${t.id==='108'&&t.checks.find(x=>x.status==='running'&&x.n!==v.n)&&actionable(t)?action('check 108 2','接收 v2 迟到报告'):''}${v&&canRead(t)?link('version '+t.id+' '+v.n,'查看 v'+v.n,'FileText'):''}</div></div>`;
}
function taskPanel(t){
  return sect('任务访问')+tip('当前身份或授权范围无法查看工作区材料。')+mainAction(t)+sep+link('group '+t.team,'返回公共讨论','MessageCircle');
}
function versionRow(t,v){
  return btn('version '+t.id+' '+v.n,`<span class="docicon">${icon(t.id==='108'?'CodeXml':'FileText',20)}</span>
   <span class="fill"><b class="cut">${esc(v.name)} · v${v.n}</b><small class="cut">T-${t.id}　${esc(t.name)} · ${ui.page==='artifacts'?esc(G(t.team).name)+' · ':''}${nameOf(v.author)}</small></span>${label(docStates[v.state],v.state==='accepted'||v.state==='verified'?'done':v.state==='returned'?'blocked':'active')}${icon('ChevronRight',16)}`,'record');
}
function timeline(entries){
  return `<div class="timeline">${entries.map(e=>`<div><small>${esc([e.time,e.kind,qr(e.version)].filter(Boolean).join(' · '))}</small><p>${esc(e.body)}</p></div>`).join('')||blank('暂无新记录','Clock')}</div>`;
}
function stages(t){
  if(!t.config.stages.length)return '';
  return `<div class="path">${t.config.stages.map((s,i)=>btn('snapshot '+t.id,icon(i<t.stage||t.state==='done'?'CircleCheck':i===t.stage?'CircleDot':'Circle',16)+esc(s.name),i===t.stage?'accent':i<t.stage?'good':'muted')).join(icon('ChevronRight',13))}</div>`;
}
function workspace(t,tab){
  const key=t.id;
  let body='';
  if(tab==='work'&&discussionOnly(t))body=blank(discussing(t)?'先讨论，开始执行后在这里查看分工。':'讨论已结束，没有派发工作项。','MessageCircle');
  else if(tab==='work')body=planTools(t)+stages(t)+sect('任务分工',actionable(t)?soft('addWork '+key,'新增工作项','Plus'):'')+
    t.steps.map(s=>stepLine(t,s,true)).join('');
  if(tab==='files')body=(discussionOnly(t)?'':sect('正式交付',actionable(t)&&!t.story&&!t.dev&&(!t.scenario||t.revise)?soft('publish '+key,'提交版本','Upload'):'')+
    ([...t.versions].reverse().map(v=>versionRow(t,v)).join('')||'<p class="muted">尚未提交正式版本</p>'))+
    sect('任务工作区',actionable(t)?link('newFile '+key,'新建文档','Plus'):'')+
    (t.files.map(f=>fileLink(t,f)).join('')||'<p class="muted">聊天中发送的附件会保存在这里</p>')+sect('团队记忆',canReference(t)?link('resources '+key,'引用资料','BookOpen'):'')+
    (t.memory.map(m=>tip(m.title+' · '+m.body)).join('')||'<p class="muted">未引用团队资料</p>');
  if(tab==='events')body=sect('决策记录')+timeline(t.decisions)+sect('协作动态')+timeline(t.log)+heading('关联的公共消息',G(t.team).messages.filter(m=>t.sources.includes(m.id)).map(m=>resultMsg(G(t.team),m)).join('')||'<small>未关联</small>');
  return `<section class="work-section" data-section="${tab}">${body}</section>`;
}


function taskRow(t){
  return btn('task '+t.id,dot(t)+`<span class="fill"><b class="cut">${esc(t.name)}</b><small class="cut">T-${t.id} · ${esc(G(t.team).name)}　${esc(canRead(t)?currentTip(t):'查看访问范围')}</small></span>
   <span class="desktop row">${av(t.owner,24)}${nameOf(t.owner)}</span><small class="desktop deadline">${discussionOnly(t)?'':when(t.due)}</small>${state(t)}${icon('ChevronRight',16)}`,'record');
}
function todoRow(a){
  const t=T(a.tid);
  return btn('todo '+a.id,icon(a.answer?'CircleCheck':a.read?'MailOpen':'Mail',19,a.answer?'good':'accent')+`<div class="fill"><b class="cut">${esc(a.title)} ${qr(a.version)}</b><small class="cut">T-${t.id} · ${esc(t.name)}　${esc(a.due)} 前</small></div>${av(a.handler,24)}${label(a.answer?'已处理':a.read?'已读待办':'待处理',a.answer?'done':'review')}${icon('ChevronRight',15)}`,'record');
}
function teamTile(g){
  return `<div class="tile"><div class="row">${groupMark(g,42)}<div class="fill"><h3 class="cut">${esc(g.name)}</h3>
   <small>${g.temp?'临时':'固定'}团队 · v${g.ver} · ${g.enabled?'已启用':g.archived?'已归档':'未启用'}</small></div>${ib('teamConfig '+g.id,'Settings2','管理团队')}</div>
   <p>${esc(g.description||'项目协作团队')}</p>
   ${owned(g)?link('bind '+g.id,'团队资源 · '+g.resources.length,'LibraryBig'):''}
   <div class="row">${btn('members '+g.id,members(g.members,5,26))}${spacer}${link('flow '+g.id,'编辑编排','Workflow')}</div>
   <div class="tile-foot">${link('teamConfig '+g.id,g.enabled?'团队设置':'启用与授权')}${link('release '+g.id,'发布与版本')}${spacer}${g.enabled?soft('group '+g.id,'进入讨论','MessageCircle'):''}</div></div>`;
}
const filters={library:['全部','代码库','知识库','文档'],tasks:['全部','我负责','我执行','我参与','我关注','待启动','进行中','等待中','待验收','返工中','异常','已完成','讨论已结束','已归档'],todo:['全部','待我处理','其他成员','已处理'],teams:['全部','固定团队','临时团队','未启用'],artifacts:['全部','待验收','协作已验收','已退回'],ops:['全部','异常','已暂停'],pack:['全部','待业务验收','已完成']};
function pageContents(){
  const key=ui.page,f=ui.filter,q=ui.q.trim().toLowerCase(),all=f==='全部';
  const has=(...xs)=>xs.join(' ').toLowerCase().includes(q);
  const tasks=D.tasks.filter(t=>projectAccess(t)&&has(t.name,G(t.team).name,'T-'+t.id,t.priority,nameOf(t.owner))&&(all||stateOf(t)===f||f==='我负责'&&t.owner===me()||f==='我执行'&&t.steps.some(s=>s.who===me())||f==='我参与'&&t.members.includes(me())||f==='我关注'&&t.watch?.includes(me())||f==='异常'&&t.fault||f==='已归档'&&t.archived));
  let content='';
  if(key==='teams')return '<div class="grid">'+(D.groups.filter(g=>projectAccess(g)&&has(g.name,g.description)&&(all||f==='临时团队'&&g.temp||f==='固定团队'&&!g.temp||f==='未启用'&&!g.enabled)).map(teamTile).join('')||blank('没有匹配的团队'))+'</div>';
  if(key==='todo')content=D.todos.filter(a=>projectAccess(T(a.tid))&&has(a.title,T(a.tid).name,nameOf(a.handler))&&(all||(f==='已处理'?a.answer:!a.answer&&(f==='待我处理'?a.handler===me():a.handler!==me())))).map(todoRow).join('');
  const inTeam=t=>!ui.teamFilter||t.team===ui.teamFilter;
  if(key==='tasks'){
    const list=tasks.filter(t=>inTeam(t)&&(f==='已归档'||!t.archived)).sort(taskOrder);
    return ui.view==='board'?taskBoard(list):groupedRecords(list,taskRow);
  }
  if(key==='artifacts'){
    const list=D.tasks.filter(t=>canRead(t)&&inTeam(t)).flatMap(t=>[...t.versions].reverse().filter(v=>(all||docStates[v.state]===f)&&has(t.name,G(t.team).name,'T-'+t.id,v.name,'v'+v.n)).map(v=>({t,v,team:t.team})));
    return groupedRecords(list,({t,v})=>versionRow(t,v));
  }
  if(key==='library')return libraryRecords(f,has);
  if(key==='saved')content=[...D.groups.filter(projectAccess),...privateRooms(),...D.tasks.filter(canRead)].flatMap(r=>r.messages.filter(m=>D.saved.includes(m.id)&&has(m.body)).map(m=>resultMsg(r,m))).join('');
  if(key==='ops')content=tasks.filter(t=>live(t)&&!discussing(t)).map(t=>btn('control '+t.id,icon('Activity',19,t.fault?'warn':'accent')+`<div class="fill"><b class="cut">${esc(t.name)}</b><small class="cut">${esc(canRead(t)?currentTip(t):'访问已受限')}</small></div><div class="usage desktop"><small>${t.used.toLocaleString()} / ${t.config.limit.toLocaleString()} tokens</small><progress max="${t.config.limit}" value="${t.used}"></progress></div>${state(t)}${icon('ChevronRight',16)}`,'record')).join('');
  if(key==='pack')content=tasks.filter(t=>t.pack).map(t=>btn('pack '+t.id,icon('Package',22,'accent')+`<div class="fill"><b class="cut">${esc(t.name)}</b><small>${esc(t.pack)} / ${esc(t.delegation)} · 团队 v${t.ver} · 编排 v${t.config.rev}</small></div>${state(t)}${icon('ChevronRight',16)}`,'record')).join('');
  return '<div class="list-box">'+(content||blank('暂无匹配的记录'))+'</div>';
}
function pageView(){
  if(['agenda','rules'].includes(ui.page))return agendaPage();
  if(ui.page==='settings')return settingsPage();
  if(ui.page==='team')return teamPage();
  if(ui.page==='flow')return editorView();
  if(['desk','guide','lab','hub'].includes(ui.page))return productPage();
  const k=ui.page;
  const right={library:canEdit()?prime('addResource','添加资源','Plus'):'',tasks:prime('issue','创建任务','Plus'),todo:action('identity',nameOf(me()),'UserRound'),teams:prime('createGroup','创建团队','Plus'),ops:action('audit','审计记录','History'),pack:prime('delegate','发起委托','Plus')};
  const intro={pack:'模拟项目入口 · 项目负责人在这里委托任务，接收 Teams 交付并确认最终业务结果。',ops:'当前项目 · 以下为演示的运行与消耗数据。点击任务查看触发记录、预算和异常处理。'};
  return `<main class="page"><header class="head">${navBtn()}<h1>${navPages[k][1]}</h1>${spacer}${right[k]||''}</header>
    ${workPages.includes(k)?workSwitch():''}<div class="scroll page-inner" data-keep="list-${k}"><div class="inside">
    ${intro[k]?tip(intro[k]):''}${pageTools(k)}
    <div class="toolbar">${tabs((filters[k]||[]).map(n=>[n,n]),ui.filter,'filter')}
    <label class="search">${icon('Search',16)}<input id="filterText" aria-label="筛选记录" placeholder="搜索" value="${esc(ui.q)}"></label></div>
    <div id="pageContent">${pageContents()}</div></div></div></main>`;
}
function resultMsg(r,m){
  return btn('locate '+r.id+' '+m.id,av(m.from,30)+`<div class="fill"><b class="cut">${esc(m.body||'附件')}</b><small>${esc(r.name)} · ${nameOf(m.from)} · ${m.time}</small></div>`,'record');
}
function results(q='',scope=false){
  const term=q.toLowerCase(),has=(...x)=>x.join(' ').toLowerCase().includes(term);
  const rooms=scope?(context().team&&!canRead(context())?[]:[context()]):[...privateRooms(),...D.groups.filter(visibleGroup),...D.tasks.filter(canRead)];
  const rows=rooms.flatMap(r=>[
    !scope&&has(r.name,r.id,r.team?'T-'+r.id:'')?r.team?taskRow(r):btn('group '+r.id,groupMark(r)+esc(r.name)+spacer+label(r.personal?'仅自己可见':r.parent?'专项 Team':'公共讨论'),'record'):'',
    ...(scope||term?(scope?roomMessages(r):r.messages).filter(m=>has(nameOf(m.from),m.body)).reverse().map(m=>resultMsg(r,m)):[]),
    ...(term?r.files.filter(f=>has(f.name)).map(f=>fileLink(r,f)):[]),
    ...(term&&r.versions?r.versions.filter(v=>has(v.name)).map(v=>versionRow(r,v)):[])
  ]).filter(Boolean);
  const commands=scope?[]:Object.entries(navPages).filter(([k,[i,name]])=>has(name,workLabels[workPages.indexOf(k)],k==='lab'?'审计 回放 治理 监控':'',k==='teams'?'组队 编排':'',k==='pack'?'业务委托':''))
    .map(([k,[i,name]])=>btn('page '+k,icon(i,17)+'<span class="fill">'+esc(name)+'</span>'+icon('ArrowRight',15),'record summon'));
  if(!scope&&term){
    const t=ui.page==='chat'&&(T()||focusedWork(G())),g=ui.page==='chat'&&G();
    const shortcuts=[['audit','审计记录','History'],['evaluation','评估与回放','Gauge'],['feedback','记录反馈','MessageSquarePlus'],
      ['feedback list','我的反馈','NotebookPen'],['identity','切换演示身份','UsersRound']];
    if(t&&owned(t))shortcuts.push(['control '+t.id,'任务管理','Settings2']);
    if(g&&!g.personal&&owned(g))shortcuts.push(['teamConfig '+g.id,'团队设置与编排','Settings2'],['flow '+g.id,'编辑编排','Workflow']);
    for(const [act,name,symbol] of shortcuts)if(has(name))commands.unshift(item(act,name,symbol));
  }
  if(!scope&&canEdit()&&term)for(const r of D.library.filter(r=>resourceVisible(r)&&has(r.name,r.source,r.type)))
    commands.push(btn('resourceInfo '+r.id,icon('LibraryBig',17)+esc(r.name),'record summon'));
  return [...commands,...rows].slice(0,60).join('')||blank('未找到相关内容','Search');
}
