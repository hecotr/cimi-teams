'use strict';
function done(msg='',scroll=false){
  closeAll();refresh(scroll);if(msg)toast(msg);
}
function changeTeam(){
  const g=G(ui.teamKey),roster=checked('roster'),title=val('teamName'),enabled=val('enabled')==='启用';
  if(!canConfigure(ui.teamKey))return toast('请使用本团队成员身份');
  if(g&&g.ver!==Number($('.team-page').dataset.rev))return toast('团队已在其他页面更新，请重新打开设置后核对');
  if(!title)return teamProblem('basic','请填写团队名称','teamName');
  if(!roster.includes(me())||!roster.some(bot))return teamProblem('members','请保留当前成员并选择至少一个可用 Agent','searchAgents');
  if(roster.some(z=>people[z].locked))return toast('请移除不可用成员');
  if(g&&!enabled&&taskList(g).some(live))return teamProblem('basic','仍有活跃任务，请先完成或取消','enabled');
  if(g&&!roster.includes(roomAdmin(g)))return teamProblem('members','请保留公共讨论管理员','searchPeople');
  if(g?.config.lead&&!roster.includes(g.config.lead))return teamProblem('members','请先在编排设置中更换协调成员','searchPeople');
  const mode=val('mode'),lead=mode==='中心化'?val('teamLead'):'';
  if(!g&&mode==='中心化'&&!roster.includes(lead))return toast('请指定一位已选择的协调成员');
  if(!g&&mode==='自定义策略'&&!val('customRule'))return teamProblem('basic','请填写分工规则','customRule');
  const additions=g?roster.filter(z=>!g.members.includes(z)):[];
  const next=g||group('g'+id(),title,'BriefcaseBusiness',roster,val('teamWorkflow'),lead);
  if(!g){
    next.config.mode=mode;
    if(val('roomPolicy')==='Leader 响应'&&!lead)return teamProblem('basic','Leader 响应需要选择中心化模式并指定协调成员','mode');
    next.admin=me();
    next.config.policy=val('roomPolicy');
    if(mode==='自定义策略')next.config.rule=val('customRule');
    D.groups.unshift(next);
  }
  else{
    next.ver++;
    for(const s of next.config.stages){
      s.actors=s.actors.filter(z=>roster.includes(z));
      if(!s.actors.length)s.actors=roster.slice();
    }
  }
  Object.assign(next,{name:title,members:roster,resources:copy(D.library.filter(r=>checked('resource').includes(r.id))),description:val('teamDescription'),enabled,archived:val('enabled')==='归档',temp:val('type')==='临时团队',pack:checked('packable').length>0});
  next.roles=Object.fromEntries(roster.map(z=>[z,val('role-'+z)||people[z].role]));
  log(next,'保存团队 v'+next.ver+' · '+val('enabled'),'团队');
  post(next,'cimi',(additions.length?additions.map(nameOf).join('、')+' 已加入团队':g?'已更新团队设置':'已创建团队')+' · '+next.name+' v'+next.ver+'。');
  save();if(enabled)goRoom(next.id);else goPage('teams');toast('已保存团队配置');
}
function transferFile(t,f){
  if(t.files.some(q=>q.ref===f.id))return;
  t.files.unshift({...copy(f),id:id(),ref:f.id});log(t,'带入团队资料 '+f.name+' v'+f.n,'资料');
}
function doIssue(){
  const {k,kind}=ui.sheet,pack=kind==='delegate',adding=kind==='addToTask',g=G(val('groupKey')||ui.g);
  if(!g?.enabled||g.archived||!owned(g)||pack&&!g.pack)return toast('当前身份或团队未获授权');
  const m=k&&g.messages.find(m=>m.id===k),extra=g.messages.filter(z=>checked('sourceMsg').includes(z.id));
  if(k&&!m)return toast('找不到原消息，请重新选择');
  const draft=!pack&&!m&&issueDraftKey();
  const policy=val('roomPolicy');
  if(!adding&&(!policies.includes(policy)||policy==='Leader 响应'&&!g.config.lead))return toast('请核对会话响应方式与协调成员');
  let t;
  if(adding){
    if(!val('relation'))return toast('请选择要补充的任务');
    t=T(val('relation'));
    if(!t||!canRead(t)||!live(t)||t.archived||t.team!==g.id)return toast('不能向这项任务补充信息');
    if(!m&&!val('more'))return toast('请填写补充说明');
    if(m)appendSource(t,m,g);
    if(val('more'))appendSource(t,post(g,me(),val('more')),g);
    extra.forEach(z=>appendSource(t,z,g));
  }else if(!pack&&isDiscussionMode()){
    if(!val('subject'))return toast('请填写任务名称');
    t=createDiscussion(g,val('subject'),val('background'),m,extra);
    t.config.policy=policy;
  }else{
    if(!val('subject')||!val('expected')||!val('criteria'))return toast('请填写任务名称、期望交付物和验收条件');
    if(pack&&(!val('packID')||!val('delegation')))return toast('请补齐项目和委托编号');
    if(pack&&Object.hasOwn(D.packRequests,val('delegation'))){
      const orig=T(D.packRequests[val('delegation')]);if(orig)goRoom(orig.id);
      return toast('同一委托已受理，未重复创建');
    }
    const params=executionPlan(g,val('subject'));
    if(!params)return;
    params.config.policy=policy;
    if(pack)Object.assign(params,{pack:val('packID'),delegation:val('delegation')});
    if(!pack&&usesAnalysis(g,params)){
      const origin=m||post(g,me(),params.goal,{reply:draft===g.id?ui.reply:null});
      t=createJourney(g,origin,false,params);
      extra.forEach(z=>appendSource(t,z,g));
    }else t=createWork(g,params,m,extra);
  }
  g.files.filter(f=>checked('refs').includes(f.id)).forEach(f=>transferFile(t,f));
  if(draft&&D.drafts[draft]===ui.sheet.draft)D.drafts[draft]='';
  save();goRoom(t.id);toast((adding?'已补充到任务 T-':discussing(t)?'已创建待启动任务 T-':'已创建任务 T-')+t.id);
}
function updateTask(t){
  if(!actionable(t))return toast('任务处于等待或只读状态');
  const roster=checked('roster'),affected=checked('impact'),change=val('workflow')!=='default';
  const required=[me(),val('owner'),val('reviewer'),...t.steps.flatMap(s=>[s.who,...s.helpers,s.handoff?.to]),...todos(t).map(a=>a.handler)];
  if(required.some(z=>z&&!roster.includes(z)))return toast('请保留当前成员、责任人和已有分工的执行者');
  if(!val('goal')||!val('criteria'))return toast('请补全目标与验收条件');
  const different=val('criteria')!==t.criteria||val('goal')!==t.goal;
  if((different||change||affected.length||val('owner')!==t.owner||val('reviewer')!==t.reviewer)&&!val('reason'))return toast('请说明变更依据');
  if(different&&t.steps.some(s=>s.state==='done')&&!affected.length)return toast('请确认需重新核验的工作范围');
  if((change||different||affected.length)&&t.owner!==me())return toast('请由业务负责人确认影响范围');
  const cfg=val('workflow')==='group'?copy(G(t.team).config):change?applyStages(t.config,val('workflow'),roster):t.config;
  if(change){
    cfg.policy=t.config.policy;
    if(cfg.policy==='Leader 响应'&&!cfg.lead)return toast('先在会话顶部修改响应方式，或选择有协调成员的编排');
  }
  if(cfg.lead&&!roster.includes(cfg.lead))return toast('请保留当前编排的协调成员');
  if(change&&t.id==='108')return toast('此样例的编排与 Pack 独立验证约定绑定');
  const priorMembers=t.members;
  const before=nameOf(t.owner)+' / '+nameOf(t.reviewer);
  Object.assign(t,{due:val('due'),goal:val('goal'),priority:val('priority'),members:roster,owner:val('owner'),reviewer:val('reviewer'),criteria:val('criteria')});
  if(roster.join(',')!==priorMembers.join(',')){
    log(t,'任务成员更新 · '+roster.map(nameOf).join('、')+'。仅对本次任务生效。','成员');
  }
  if(change){t.config=cfg;t.stage=0;log(t,'切换至 '+cfg.label+' v'+cfg.rev,'编排')}
  if(different||affected.length||change){
    t.revision=(t.revision||1)+1;t.revise=!!version(t);
    t.steps.forEach(s=>{
      if(affected.includes(s.id)||s.depends.some(i=>affected.includes(t.steps[i].id))){
        s.state='open';s.output='';if(!affected.includes(s.id))affected.push(s.id);
      }
    });
    if(t.id==='108'){t.stage=1;t.steps[1].state='running';t.steps[2].state='open'}
  }
  const msg='更新任务 · 业务负责人 / 验收人从 '+before+' 调整至 '+nameOf(t.owner)+' / '+nameOf(t.reviewer)+'。'+(affected.length?'需复核 '+affected.map(i=>stepBy(t,i).name).join('、')+'。':'')+val('reason');
  post(t,'cimi',msg);log(t,msg,'任务变更');done('任务已更新');
}
function nextStage(t){
  const s=currentStage(t),why=val('gateProof');
  if(activeGate(t))return toast(activeGate(t));
  if(!why)return toast('请提供本阶段的放行依据');
  if(t.id==='108'&&(version(t).n<3||t.revise||version(t).state!=='verified'))return toast('须验证符合当前要求的修复版本');
  if(s.gate==='人工确认'||s.gate==='独立验证'&&t.id!=='108'){
    t.state='waiting';req(t,'stage','确认阶段 · '+s.name,t.reviewer,'',{detail:why});
  }else{
    log(t,'放行 '+s.name+' · '+why,'阶段');enterStage(t);
  }
}
function enterStage(t){
  if(t.stage>=t.config.stages.length-1)return;
  t.stage++;
  const next=currentStage(t);
  post(t,'cimi','已进入「'+next.name+'」 · '+next.goal);
  if(t.id!=='108'){
    const prior=t.steps.filter(s=>s.stage===t.stage);
    if(!prior.length)assignTeamWork(t);
    else for(const s of prior)if(s.state!=='done'&&s.who&&!need(t,s).length)s.state='running';
  }
}
function taskCommands(cmd,key,x){
  const sheet=ui.sheet||{},k=sheet.k||key,t=T(k),s=t&&stepBy(t,sheet.extra||x);
  if(!canEdit())return toast('观察者仅可查看');
  if(cmd==='doIssue')return doIssue();
  if(cmd==='writeDoc'){
    const r=anyRoom(k);
    if(!owned(r)||r.team&&(!canRead(r)||!actionable(r)))return toast('当前为只读状态');
    if(!val('subject')||!val('body'))return toast('请填写名称和内容');
    if(sheet.kind==='newMemo')r.memory.unshift({title:val('subject'),body:val('body'),source:nameOf(me())+' · '+now()+' 确认'});
    else{
      const f=artifact(val('subject'),1+Math.max(0,...r.files.filter(f=>f.name===val('subject')).map(f=>f.n)),me(),val('body'));
      r.files.unshift(f);post(r,me(),'已添加工作文档。',{file:f.id});
    }
    log(r,'保存 '+val('subject'),'资料');return done('已保存',true);
  }
  if(['approve','deny','escalate'].includes(cmd)){
    const a=todo(key);
    if(cmd!=='escalate')return decide(a,cmd==='approve',val('reason'));
    if(a.handler!==me()||a.answer)return toast('仅处理人可操作');
    const task=T(a.tid),to=task.members.includes(a.escalate)?a.escalate:task.members.find(z=>human(z)&&z!==me());
    if(!to||to===me()||['handoff','pack','review','ruling','grant'].includes(a.kind))return toast('此待办须由指定处理人确认');
    a.handler=to;a.escalate=me();a.read=false;log(task,'转交给 '+nameOf(to),'升级');
    return done('已升级到'+nameOf(to));
  }
  if(!t||!owned(t))return toast('请使用任务成员身份');
  if(cmd==='updateTask')return updateTask(t);
  if(cmd==='sendMore'){
    if(!val('body')||!canRead(t)||!live(t))return toast('请填写有效的补充信息');
    const g=G(t.team);appendSource(t,post(g,me(),val('body')),g);
    return done('补充信息已同步',true);
  }
  if(!canRead(t)||(!actionable(t)&&!(sheet.kind==='deliver'&&t.state==='deliver')))return toast('请确认任务状态或授权');
  if(cmd==='confirmScope'){
    if(k!=='201'||t.reviewer!==me()||!val('body')||!val('subject'))return toast('请由采购负责人确认材料名称与变更依据');
    const scope=val('affected'),items=t.steps.slice(0,2).filter((s,i)=>scope==='all'||+scope===i);
    const f=artifact(val('subject'),1+t.files.filter(z=>z.name===val('subject')).length,me(),val('body'));
    t.files.unshift(f);
    items.forEach(s=>{s.state='running';s.output=''});
    if(t.stage>1)t.steps.slice(2).forEach(s=>{s.state='open';s.depends=[0,1];s.output=''});
    t.stage=1;t.revise=!!version(t);
    const reason='已提交补件「'+f.name+'」，重新核验 '+items.map(s=>s.name).join('、')+'。'+f.body;
    post(t,me(),reason,{file:f.id});log(t,reason,'补件');t.decisions.unshift({body:reason,time:now()});
  }else if(cmd==='saveWork'){
    if(!val('subject'))return toast('请填写工作内容');
    const step=work(val('subject'),val('worker'),'open',checked('deps').map(Number));
    if(sheet.extra)step.source=sheet.extra;
    t.steps.push(step);if(version(t))t.revise=true;
    if(val('notify'))t.subscriptions.push({name:'完成 '+step.name,target:val('notify'),step:step.id,action:'跟进工作结果',active:true});
    log(t,'新增工作项 · '+step.name,'分工');post(t,'cimi','新增工作项 · '+step.name);
  }else if(['helpers','finish','requestHand','take'].includes(cmd)){
    if(t.scenario&&!t.revise)return toast('请从任务会话中的对应环节操作');
    if(!s||s.handoff||s.state==='done'||need(t,s).length||s.test)return toast('请检查依赖、执行者或工作状态');
    if(cmd==='take'){
      if(s.who||!qualified(t,s))return toast('当前无法认领');
      s.who=me();s.state='running';s.helpers=s.helpers.filter(z=>z!==me());post(t,me(),'已认领「'+s.name+'」。');
      log(t,nameOf(me())+' 认领 '+s.name,'分工');
    }else if(cmd==='helpers'){
      s.helpers=checked('helpers').filter(z=>z!==s.who);log(t,'更新协作成员 '+s.helpers.map(nameOf).join('、'),'分工');
    }else if(cmd==='finish'){
      if(!val('proof')||!s.who||!bot(s.who)&&s.who!==me())return toast('请由执行者补充完成依据');
      completeWork(t,s,val('proof'));
    }else{
      if(!val('recipient')||!val('note'))return toast('请填写接手人和交接内容');
      s.handoff={to:val('recipient'),note:val('note')};
      req(t,'handoff','接手 '+s.name,val('recipient'),'',{step:s.id,detail:val('note')});
    }
  }else if(cmd==='runVerify'){
    if(t.dispute!=='open'||!val('method')||!val('until'))return toast('请补全验证方式和停止条件');
    if(!consume(t,val('worker'),'一轮交叉验证'))return done();
    const detail=val('method')+'。'+val('until')+'。抽样复核显示，直播订单中的延迟发货占异常订单的 58%。物流与渠道效应同时存在。';
    t.files.unshift(artifact('交叉验证记录',1,val('worker'),detail));
    post(t,val('worker'),detail);t.dispute='ruling';t.state='waiting';
    req(t,'ruling','裁决华东退货归因',t.owner,'',{detail});
  }else if(cmd==='doPublish'){
    if(t.story||t.scenario&&!t.revise)return toast('请在任务会话中按当前验收约定交付');
    if(!val('subject')||!val('body'))return toast('请填写产物名称和版本内容');
    if(t.id!=='108'&&activeGate(t))return toast(activeGate(t));
    if(t.id==='108'&&t.steps[0].state!=='done')return toast('请先完成定位工作');
    t.expected=val('subject');publish(t,val('body'));version(t).criteria=t.criteria;t.revise=false;
  }else if(cmd==='commitStage'){
    if(sheet.kind==='advance'){const prev=t.stage;nextStage(t);if(t.state==='active'&&t.stage===prev)return}
    if(sheet.kind==='review'){submitReview(t);if(t.state!=='review')return}
    if(sheet.kind==='deliver')sendToPack(t);
  }else return;
  done('',true);
}
