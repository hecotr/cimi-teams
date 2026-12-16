'use strict';
function processRow(m){
  if(!m.process?.length)return '';
  return '<details class="process" data-expand="'+m.id+'"><summary>'+icon('ChevronRight',14)+'已完成 '+m.process.length+' 个步骤</summary>'+
    m.process.map(step=>'<div>'+icon('Check',13)+esc(step)+'</div>').join('')+'</details>';
}
function handoffRow(m){
  if(!m.handoff)return '';
  const [who,state,focus]=m.handoff;
  return '<div class="handoff">'+icon('ArrowRight',15)+'交给 '+av(who,17)+nameOf(who)+' <small>'+esc(state)+' · '+esc(focus)+'</small></div>';
}
function pulse(t){
  if(!t||!canRead(t))return '';
  const running=t.phase==='blocked'||t.phase==='local';
  const percent=running?80:t.state==='review'||t.state==='done'||['dream','promote'].includes(t.phase)?100:t.run?65:0;
  const mark=t.risk?'caution':t.state==='review'?'await':live(t)?'busy':'complete';
  const small=t.dev==='quick',title=small&&t.expected.endsWith('支付渠道')?'订单导出 · 支付渠道':t.name;
  return btn('task '+t.id,'<div class="pulse-title"><i class="signal '+mark+'"></i><small>'+(small?'小需求':'研发任务')+' · T-'+t.id+'</small><b class="cut">'+esc(title)+'</b>'+spacer+
    '<small>'+esc(t.config.mode)+'</small>'+icon('ChevronRight',15)+'</div>'+
    '<div class="pulse-detail"><span class="cut">'+esc(devStatus(t))+'</span>'+spacer+(percent?'<progress value="'+percent+'" max="100"></progress><small>'+percent+'%</small>':'')+'</div>','pulse','进入任务会话 · '+title);
}
function devStatus(t){
  if(t.state==='paused'||t.fault||t.state==='cancel')return currentTip(t);
  if(t.risk&&t.phase!=='local')return t.risk;
  return ({discussion:'等待团队收敛共识',consensus:'待'+nameOf(t.owner)+'确认共识',local:'周航已接管 · 等待本地回交',working:t.run?'Probe · 独立回归中':'等待周航接管',
    review:'待'+nameOf(t.reviewer)+'验收',changes:'已退回 · 等待修订',stopped:'审阅已停止',dream:'结项 Dreaming',promote:'待确认项目记忆',done:'已完成 · 已归档',resolve:'等待陈明复核',recheck:'等待林越复核'})[t.phase]||stateOf(t);
}
function decisionForDiff(key){
  const t=T(key);
  return t&&focusedWork(context())===t&&canProgress(t)&&todos(t).some(a=>a.handler===me()&&a.kind==='merge');
}
function showingDiff(t){
  return ui.panel&&!ui.preview&&ui.sideTab==='summary'&&focusedWork(context())===t;
}
function extraReply(m,r){
  const matrix=m.matrix?'<div class="risk-matrix">'+m.matrix.map(([k,title,body])=>'<div>'+av(k,22)+'<b>'+esc(title)+'</b><span>'+esc(body)+'</span></div>').join('')+'</div>':'';
  const proposals=m.proposal&&r.personal&&inProject()?'<div class="proposal-actions">'+
    (m.next&&r.messages.at(-1)===m?link('example '+m.next,m.next==='ceiling'?'按 200 元试算':'整理建议','Sparkles'):'')+
    link('shareProposal '+m.id,m.sent?'查看已分享的提案':'带入团队讨论 → 电商交易平台','Share2')+'</div>':'';
  const derive=m.derive&&owned(r)?link('derive '+m.derive,r.messages.find(x=>x.id===m.derive)?.child?'查看专项 Team':'派生专项 Team','Layers'):'';
  const task=m.consensus&&T(m.consensus),frozen=task?.frozen;
  const card=frozen&&frozen.message===m.id?'<details class="frozen" data-expand="frozen-'+m.id+'"><summary>共识卡 · '+nameOf(frozen.by)+'已确认 · '+esc(frozen.at)+'</summary>'+consensusBody(task)+'</details>':'';
  return matrix+proposals+derive+card+
    (m.brief?link('page agenda','查看工作安排','CalendarCheck'):'')+
    (m.rule?link('routineInfo '+m.rule,'查看规则','CalendarClock')+link('page rules','工作安排','ArrowRight'):'')+
    (m.showDiff&&!showingDiff(T(m.showDiff))&&!decisionForDiff(m.showDiff)?link('diff '+m.showDiff,'查看 Diff','CodeXml'):'')+
    (m.conflict?link('task '+m.conflict,'回到记忆冲突','ArrowRight'):'')+
    (m.archivedTeam?link('group '+m.archivedTeam,'查看归档','Archive'):'')+
    (m.origin?link('locate shop '+m.origin,'源提案','CornerUpLeft'):'');
}
function conversationActions(r){
  if(r.archived||!owned(r))return '';
  const t=focusedWork(r);
  if(t&&(!canRead(t)||t.state==='paused'||t.fault))return '';
  const items=[];
  if(t&&live(t)){
    const a=todos(t)[0];
    if(t.phase==='discussion'){
      if(!t.checked)items.push(link('example atlas','请 Atlas 核对','AtSign'));
      items.push(action('collect '+t.id,'收敛共识','MessagesSquare'));
    }else if(['blocked','local','working'].includes(t.phase)&&t.dev!=='quick'){
      if(me()==='zhou')items.push(action('buildOpen '+t.id,t.phase==='local'?'回交代码与经验':'在 Cimi Build 中接管','Laptop'));
      else items.push(link('switch zhou','切换到周航接管','UserRound'));
    }else if(t.phase==='changes')items.push(action('reviseDev '+t.id,'按意见生成修订版','PencilLine'));
    else if(t.phase==='stopped')items.push(action('resumeDev '+t.id,'继续审阅','Play'));
    else if(a&&a.handler!==me())items.push(link('switch '+a.handler,'切换为'+nameOf(a.handler)+'处理','UserRound'));
  }
  if(!runHost(r)&&!currentRule(r)&&(!t||!live(t))){
    if(r.personal==='assistant'){
      if(inProject())items.push(link('example coupon','推演优惠券方案','Lightbulb'),link('example risk','设置风险晨报','CalendarClock'));
      items.push(link('brief','离开简报','Sparkles'));
      if(me()==='chen')items.push(nightLink());
    }else if(r.personal==='product'&&inProject())items.push(link('example coupon','推演优惠券方案','Lightbulb'));
    else if(r.personal==='council')items.push(link('example council','会诊订单状态机','MessagesSquare'));
    else if(r.id==='shop')items.push(link('example quick','试填订单导出需求','SquarePen'));
  }
  return items.length?'<div class="room-actions button-row">'+items.join('')+'</div>':'';
}
function controlStrip(host){
  const {kind,branches}=host.run;
  if(kind==='dream')return '<div class="control-strip">'+icon('Moon',16)+'结项 Dreaming · 提炼项目记忆'+spacer+link('runAction wrap','查看结果')+'</div>';
  const council=kind==='council';
  const left=council?branches.map(b=>'<span class="'+b.state+'">'+(b.state==='skipped'?icon('Check',12):'<i class="signal busy"></i>')+nameOf(b.who)+'</span>').join('')+'<small>会诊中</small>':
    '<span>'+icon('Check',14)+'Nova</span>'+icon('ArrowRight',13)+'<span><i class="signal busy"></i>Probe · 回归中</span>';
  const skip=council&&branches.filter(b=>b.state==='running').length===1?'':link('runAction skip','跳过');
  return '<div class="control-strip"><div class="strip-progress">'+left+'</div>'+spacer+
    btn('nowSend','立即插话','link immediate','立即插话 · ⌘ / Ctrl + Enter')+skip+link('runAction wrap',council?'到此收口':'查看回归结果')+'</div>';
}
function devComposer(r){
  const host=runHost(r),running=!!host,dream=host?.run.kind==='dream';
  const mode=ui.route&&ui.route!=='auto'?routeTitle():focusedWork(r)?.config.mode||r.config.mode;
  const draft=D.drafts[r.id]||'',q=findMessage(r,ui.reply);
  const hint=running?(host.run.kind==='council'?'interrupt':'empty'):null;
  const placeholder=running&&!dream?'补充条件，Enter 在下一步生效':r.personal?'说说你的想法':'发消息，@ 提及成员';
  return '<div class="compose-area dev-input">'+
    '<div class="composer'+(running?' is-running':'')+(draft.trim()?' has-text':'')+'">'+
    (running?controlStrip(host):'')+
    (q?row('<div class="quote cut fill">'+esc(nameOf(q.from)+' · '+q.body)+'</div>',ib('unquote','X','取消引用',14)):'')+
    (ui.attachments.length?'<div class="row pending">'+ui.attachments.map((f,i)=>btn('detach '+i,'<span class="cut">'+esc(f.name)+'</span>'+icon('X',14),'attachment')).join('')+'</div>':'')+
    '<textarea id="draft" rows="2" aria-label="消息内容" placeholder="'+placeholder+'">'+esc(draft)+'</textarea>'+
    '<div class="tools foot-tools">'+ib('attach','Paperclip','添加附件',18)+ib('mentions','AtSign','提及成员',18)+
    ib('composerMore','Plus','更多输入操作',18)+btn('modeInfo',esc(mode)+icon('ChevronDown',13),'compose-action mode','协作模式 · '+mode)+
    spacer+(hint&&!dream?btn('example '+hint,hint==='empty'?'补充空值检查':'补充读写比','steer-example'):'')+
    (running&&!dream?ib('runAction stop','Square','停止本轮',15):'')+
    ib('send','ArrowUp',running?'温和补充 · Enter':preferences().shortcut==='ctrl'?'⌘ / Ctrl + Enter 发送':'发送消息',18,'send')+'</div><input id="upload" multiple hidden type="file"></div></div>';
}
function diffPreview(t,v=version(t)){
  if(!v?.diff)return '';
  return '<div class="diff-preview">'+row('<b>'+esc(v.name)+'</b>',spacer,'<small>v'+v.n+' · '+v.diff.length+' 个文件</small>',ib('download '+t.id+' '+v.id,'Download','下载变更与测试摘要',15))+
    v.diff.map(([path,...lines])=>'<details open data-expand="diff-'+v.id+'-'+esc(path)+'"><summary>'+icon('ChevronRight',14)+esc(path)+spacer+
      '<small class="good">+'+lines.filter(l=>l.startsWith('+')).length+'</small><small class="danger">−'+lines.filter(l=>l.startsWith('-')).length+'</small></summary>'+
      '<pre>'+lines.map(l=>'<code class="'+(l.startsWith('+')?'added':'removed')+'">'+esc(l)+'</code>').join('')+'</pre></details>').join('')+
    '<p class="tests">'+icon('CircleCheck',16)+esc(v.tests)+'</p>'+(v.revision?prose('修订意见 · '+v.revision):'')+'</div>';
}
function developmentPanel(g,t){
  const work=t||focusedWork(g);
  if(work&&!canRead(work))return taskPanel(work);
  if(ui.sideTab==='context')return g.personal?'<section>'+sect('L1 · 局部引用')+
    (g.files.map(f=>fileLink(g,f)).join('')||prose('此会话仅自己可见。'))+'</section>'+groupMemory(g):memoryPanel(g,work);
  if(ui.sideTab==='log'){
    const branches=(g.councils||[]).slice().reverse().map(c=>'<section>'+sect('Council · 并发会诊')+
      '<div class="parallel">'+c.branches.map(b=>row(av(b.who,24),'<b>'+nameOf(b.who)+'</b>',spacer,'<span>'+councilSubjects[b.who]+'</span>',
        '<small>'+({running:'进行中',skipped:'已跳过',done:'已完成',stopped:'已停止'})[b.state]+'</small>')).join('')+'</div></section>').join('');
    return branches+'<section>'+sect('交接与决策')+timeline([...(work?.log||[]),...g.log])+'</section>';
  }
  if(!work)return groupPanel(g);
  const v=version(work);
  return '<section class="dev-work">'+row('<small>T-'+work.id+' · '+esc(work.config.mode)+'</small>',spacer,state(work))+
    '<h3>'+esc(work.name)+'</h3>'+prose(devStatus(work))+(v?diffPreview(work):'')+
    (work.frozen?'<details class="frozen" data-expand="frozen-'+work.id+'"><summary>已冻结共识 · 验收条件</summary>'+consensusBody(work)+'</details>':prose(work.criteria))+
    (t?'':link('task '+work.id,'进入任务会话','ArrowUpRight'))+'</section>'+
    '<section>'+sect('成员与分工',link('members '+work.id,'查看成员'))+work.steps.map(s=>stepLine(work,s)).join('')+
    (!work.steps.length?line('负责人',nameOf(work.owner)):'')+'</section>'+
    (work.versions.length>1||work.files.length?workspace(work,'files'):'')+
    (!t&&g.id==='shop'?'<section>'+sect('其他任务')+taskList(g).filter(other=>other!==work&&canRead(other)).map(taskRow).join('')+'</section>':'');
}

function openDev(t,show=false){
  if(!t||!canRead(t))return toast('没有当前任务的读取权限');
  goRoom(roomFor(t).id);
  if(show&&innerWidth>=1160){ui.sideTab='summary';ui.panel=true;render(true)}
}
function devAction(cmd,k,x,node){
  const r=context();
  if(cmd==='todo'){
    const a=todo(k),t=a&&T(a.tid);
    if(!t?.dev||!['consent','merge','resolve','recheck','handover','implementation','promote'].includes(a.kind))return false;
    if(!canRead(t)){toast('请先恢复任务授权');return true}
    if(a.handler===me()){a.read=true;save()}
    el('arrival')?.remove();openDev(t,a.kind==='merge');return true;
  }
  if(cmd==='version'&&T(k)?.dev&&versionBy(T(k),x)?.diff&&version(T(k))===versionBy(T(k),x))cmd='diff';
  if(cmd==='personalBot'){openSheet(cmd);return true}
  if(cmd==='addPartner'){addPartner();return true}
  if(cmd==='hidePartner'&&r.personal==='partner'){
    r.hidden=true;save();goRoom(personalKey('assistant'));toast('已从左栏收起，仍可搜索历史消息');return true;
  }
  if(cmd==='modeInfo'){
    if(ui.pop===cmd){closePop();return true}
    const t=focusedWork(r),mode=t?.config.mode||r.config.mode;
    let menu='<div class="mode-intro"><b>'+esc(mode)+'</b>'+prose(collaborationModes[mode]||r.config.rule)+'</div>';
    if(!r.personal&&!runHost(r))menu+=item('routeMenu','消息处理方式 · '+routeTitle(),'Route');
    if(t&&owned(t))menu+=item('control '+t.id,'任务管理','Settings2');
    else if(!r.personal&&!r.team)menu+=item('policy','响应策略','Zap');
    pop(node,menu+item('detail context','记忆与上下文','BookOpen'),cmd);return true;
  }
  if(cmd==='scopeMenu'){
    pop(node,item('scope shop','电商交易平台','Layers')+item('scope all','全部项目','LayoutGrid'));return true;
  }
  if(cmd==='composerMore'){
    pop(node,item('emoji','表情','Smile')+item('detail context','记忆与上下文','BookOpen')+
      (r.personal?'':r.team?item('addWork '+r.id,'添加工作项','ListPlus'):item('issue','创建任务','SquareCheckBig')));return true;
  }
  if(['buildOpen','takeLocal','returnCloud','reviewCloud'].includes(cmd)){buildAction(cmd,k);return true}
  if(cmd.startsWith('routine')){routineAction(cmd,k);return true}
  if(['editTopic','undoTopic','retireTopic','topicEvidence'].includes(cmd)){openSheet(cmd,k);return true}
  if(!['scope','brief','example','demo','derive','collect','shareProposal','diff','nowSend','runAction','devYes','devNo','legacyYes','legacyNo','night','resolveMemory','commitTopic','reviseDev','resumeDev'].includes(cmd))return false;
  closePop();
  switch(cmd){
    case 'scope':preferences().allProjects=k==='all';save();goPage('agenda');break;
    case 'demo':{
      const role={morning:'lin',quick:'lin',coupon:'lin',council:'zhou',risk:'chen'}[k];
      if(role!==me())switchUser(role);
      if(k==='morning')goPage('agenda');else nextExample(k);break;
    }
    case 'brief':{
      const room=G(personalKey('assistant')),last=room.messages.at(-1);
      if(!last?.brief||last.body!==briefText())post(room,'assistant',briefText(),{brief:true,process:['按当前身份核对待办','整理项目动向']});
      save();goRoom(room.id);break;
    }
    case 'example':nextExample(k);break;
    case 'shareProposal':sendProposal(r,k);break;
    case 'derive':deriveSpecialist(k);break;
    case 'collect':collectConsensus(T(k));done('',true);break;
    case 'diff':{
      const t=T(k);if(!t||!canRead(t))return true;
      if(ui.page!=='chat'||focusedWork(r)!==t)goRoom(t.id);
      closeAll();ui.preview=null;ui.sideTab='summary';ui.panel=true;render();
      $('.diff-preview')?.scrollIntoView({block:'nearest'});break;
    }
    case 'nowSend':
      if(val('draft')||ui.attachments.length)send(true);
      else{el('draft')?.focus();toast('输入补充内容，再点立即插话或按 ⌘ / Ctrl + Enter')}
      break;
    case 'runAction':completeRun(runHost(r),k);refresh(true);break;
    case 'resumeDev':{
      const t=T(k);
      if(t.phase==='stopped'&&canProgress(t)){t.phase='working';t.run={kind:'quick',until:Date.now()+22000};refresh(true)}break;
    }
    case 'reviseDev':reviseDev(T(k));break;
    case 'devYes':case 'devNo':devResolve(todo(k),cmd==='devYes');break;
    case 'legacyYes':case 'legacyNo':legacyResolve(todo(k),cmd==='legacyYes');break;
    case 'night':simulateNight();break;
    case 'resolveMemory':{const a=todo(k);if(a)resolveConflict(T(a.tid),a,x);break}
    case 'commitTopic':changeTopic(k,x);break;
  }
  return true;
}
