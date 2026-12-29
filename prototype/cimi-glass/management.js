'use strict';
const opForms=['supply','schedule','handover','impact','release','template','service','serviceRecord','trial','evaluation','adapt','merge','policyTest'];
const opCommands=['launch','newSupply','disableSchedule','saveSchedule','trigger','branch','applyImpact','confirmHand','grantLogs','loop','resend','runScene'];
const serviceConfig=g=>g.publication||{on:g.id==='sales',rev:g.id==='sales'?1:0,title:g.name,desc:g.description,team:g.ver,flow:g.config.rev,access:g.id==='sales'?'项目成员':'需要申请'};
function labPage(){
  const work=D.tasks.filter(t=>!t.archived&&live(t)&&owned(t));
  const cost=work.reduce((n,t)=>n+t.used,0);
  const routes=[
    ['page ops','Activity','运行监控','查看各项消耗、授权、暂停和恢复。'],
    ['page pack','Package','Cimi Pack','委托项目、提交交付与业务验收。'],
    ['schedule','CalendarClock','例行任务',D.rule?.enabled?'经营报告 · 上海 '+D.rule.at:'配置周报或日报，模拟定时触发。'],
    ['launch access','Laptop','设备与局部授权','日志过期、设备离线与迟到结果。'],
    ['launch nested','Network','One 与团队委托','查看下游核验、循环拦截和回执。'],
    ['evaluation','ChartColumnIncreasing','评估与回放','同一组样例对比策略，回放协作记录。'],
    ['policyTest','SlidersHorizontal','策略调试','测试调度超时、异常与必经审批。'],
    ['audit','History','审计记录','按时间查看决策、授权和工作结果。']
  ];
  return '<div class="intro">'+row(label('模拟项目','active'),'<small>仅统计当前身份参与的在途任务</small>')+
    '<h2>'+work.length+' 项在途任务，'+work.filter(t=>t.fault||t.scenario?.kind==='access'&&t.scenario.phase<2).length+' 项需要处理异常</h2>'+
    '<p>已使用 '+cost.toLocaleString()+' tokens，按执行任务分别记录。子任务用量只计一次。</p></div>'+
    '<div class="toolGrid">'+routes.map(a=>toolRow(...a)).join('')+'</div>'+heading('最近运行',work.slice(0,4).map(taskRow).join('')||blank('暂无在途任务'));
}
function hubPage(){
  const visible=D.groups.filter(g=>g.enabled&&serviceConfig(g).on);
  return '<div class="intro"><h2>发现团队服务</h2><p>先试用已发布的能力。调用记录仅展示服务约定的结果，团队内部讨论留在原会话。</p></div>'+
    '<div class="toolGrid">'+visible.map(g=>{
      const p=serviceConfig(g);
      return '<section class="hubentry">'+row(groupMark(g,40),'<h3 class="fill">'+esc(p.title)+'</h3>',label('服务 v'+p.rev,'active'))+prose(p.desc||'团队协作服务')+
        '<div class="button-row">'+label(p.access)+spacer+(owned(g)?link('template '+g.id,'复制模板'):'')+prime('service '+g.id,'试用服务','ArrowRight')+'</div></section>'
    }).join('')+'<section class="hubentry">'+row(icon('UsersRound',24,'violet'),'<h3>发布自己的团队</h3>')+prose('在团队管理里保存编排、试运行，再选择服务范围和发布版本。')+pageAction(action('page teams','管理团队','Settings2'))+'</section></div>'+
    heading('我的调用',(D.calls||[]).filter(c=>c.user===me()).map(c=>toolRow('serviceRecord '+c.id,'MessageSquareText',c.title,c.text,label(c.state,'active'))).join('')||'<p class="muted">尚无调用记录</p>');
}
function planTools(t){
  if(!canRead(t))return '';
  return '<div class="button-row pose">'+link('snapshot '+t.id,'本次编排','Workflow')+
    (actionable(t)&&!t.scenario&&t.id!=='108'?link('adapt '+t.id,'调整分工与流程','GitBranch'):'')+spacer+
    link('watch '+t.id,t.watch?.includes(me())?'已关注':'关注','Bookmark')+'</div>'+
    (t.parallelPlan?tip(t.parallelPlan):'');
}
function trialContent(g,c){
  const errors=[];
  if(!c.label||!c.parallel||!c.limit)errors.push('请填写名称、预算和并行上限。');
  if((c.mode==='中心化'||c.policy==='Leader 响应'||c.adjust==='leader')&&!c.lead)errors.push('缺少协调成员。');
  if(c.stages.some(s=>!s.name||!s.goal||!s.actors.length))errors.push('阶段缺少名称、产物或执行者。');
  if(c.stages.some(s=>s.gate==='独立验证'&&s.actors.length<2))errors.push('独立验证需要额外的合格复核者。');
  const stages=c.stages.length?c.stages:[{name:'受理与执行',actors:g.members,mode:c.mode,goal:'按任务约定交付',gate:'核对任务验收条件',fail:'转负责人'}];
  return line('范围','隔离试运行 · 不创建任务')+line('协作模式',esc(c.mode))+line('流程编排',esc(c.label))+line('消息响应',esc(c.policy))+
    (errors.length?errors.map(tip).join(''):tip('本地配置检查通过，可预览正常路径与失败去向。'))+
    stages.map((s,i)=>heading((i+1)+'　'+esc(s.name),line('执行',esc(s.actors.map(nameOf).join('、')))+line('协作',esc(s.mode))+line('必交',esc(s.goal))+line('放行',esc(s.gate))+line('未通过',esc(s.fail)))).join('')+
    tip('正式启用后，默认只对新任务生效。现有工作继续使用启动时的配置。');
}
function operationSheet(kind,k,x){
  const scene=scenarioForm(kind,k,x);if(scene)return scene;
  const g=G(k),t=T(k);
  if(kind==='release'){
    const p=serviceConfig(g);
    return dialog('发布与版本 · '+g.name,line('当前团队','v'+g.ver+' · 编排 v'+g.config.rev)+
      line('Hub 服务',p.on?'已发布 v'+p.rev:'未开放')+input('服务名称','svcTitle',p.title)+area('使用说明','svcInfo',p.desc||g.description||'提交目标和材料，返回验收后的交付摘要。')+
      select('使用范围','access',['项目成员','需要申请'],p.access)+
      (g.requests||[]).map(z=>line('申请 · '+nameOf(z),link('allowUse '+g.id+' '+z,'授予项目内使用权'))).join('')+heading('服务历史',(g.history||[]).map((h,i)=>row('<span class="fill cut">'+esc(h.title)+' · v'+h.rev+'</span>',link('rollback '+g.id+' '+i,'恢复此配置'))).join('')||'<small>还没有历史版本</small>')+
      tip('仅更新服务说明、范围和发布快照。已有任务及调用回执保持原版本。'),
      (p.on?link('unpublish '+k,'停止新调用'):'')+spacer+action('trial '+k,'试运行')+prime('doRelease '+k,'发布 v'+(p.rev+1)));
  }
  if(kind==='template')return dialog('从模板创建团队',input('新团队名称','cloneName',g.name+' 副本')+
    heading('重新选择成员',peopleGrid(catalog, [me()],'bindings',[me()]))+
    tip('复用阶段、规则和协作方式。请重新绑定成员，不复制任务、凭据、文件、调用授权或记忆。'),
    confirmBar('doClone '+k,'创建为未启用团队'));
  if(kind==='trial'){
    if(ui.page==='flow')syncFlow();
    const c=ui.page==='flow'?ui.editor.config:g.config;
    return dialog('隔离试运行 · '+g.name,trialContent(g,c),spacer+prime('close','返回配置'));
  }
  if(kind==='service'){
    const p=serviceConfig(g),access=owned(g)&&(p.access==='项目成员'||g.approved?.includes(me()));
    if(!p.on||!g.enabled)return dialog('服务已停用',tip('历史回执仍可从 Teams Hub 查看。'));
    return dialog(p.title+' · v'+p.rev,prose(p.desc)+line('对外结果','摘要与交付状态')+line('身份','项目服务账号 · 模拟')+
      (access?select('发起渠道','channel',['Teams Hub','Cimi One','飞书','API','A2A'])+input('请求编号','requestNo','REQ-'+((D.calls||[]).length+1))+
       area('服务输入','serviceText',g.id==='sales'?topicText:'请依据现有资料汇总一份报告。')+
       tip('已有周报可以直接回答。长期工作由所属团队受理，原入口可按请求编号回访。'):tip('尚未取得调用权限，可以申请访问。')),
       access?confirmBar('doService '+k,'发送请求'):g.requests?.includes(me())?label('已申请，待审批'):prime('requestAccess '+k,'申请使用'));
  }
  if(kind==='serviceRecord'){
    const c=D.calls?.find(c=>c.id===k&&c.user===me());
    if(!c)return;
    const task=c.task&&T(c.task);
    return dialog(c.title,line('请求编号',esc(c.no))+line('渠道',esc(c.channel))+line('服务版本','v'+c.rev)+
      heading('发出的请求',prose(c.text))+heading('回执',prose(task?(stateOf(task)+' · '+(canRead(task)&&task.state==='done'?version(task)?.body||'已交付':'按约定仅同步进度')):c.answer))+
      tip('重复发送同一编号和内容只返回已有回执。更换内容请使用新的编号。'),
      link('page hub','回到服务')+spacer+(task&&canRead(task)?prime('task '+task.id,'以成员身份查看任务'):''));
  }
  if(kind==='adapt'){
    const mode=t.config.adjust||'confirm';
    return dialog('调整当前任务的编排',summary(t)+line('启动配置',esc(adjustOptions.find(o=>o[0]===mode)[1]))+
      select('变化范围','structure',[['local','阶段内补一项核对'],['full','拆为三路并行核验后汇总']])+
      select('本次演示授权','adjust',adjustOptions,mode)+
      input('调整依据','basis','发现配送与商品存在关联，需要交叉核对。')+
      tip('保留已核实工作，汇总等待新证据。授予局部自主权限时，跨阶段重排仍需负责人确认。仅模拟调整本次任务，不变更团队默认配置。'),
      confirmBar('doAdapt '+k,'预览影响'));
  }
  if(kind==='confirmAdapt'){
    const p=ui.adjust;
    return dialog('核对变化',summary(t)+line('保持不变','已核实数据、原交期与验收人')+line('新增分工',esc(p.names.join('、')))+line('汇合条件','新增证据全部齐备')+
      line('决定人',esc(p.author))+tip(p.author===nameOf(t.owner)?'此项调整需要负责人确认。':'本次在演示授权内由成员决定，操作会留下记录。'),
      confirmBar('commitAdapt '+t.id,p.author===nameOf(t.owner)?'确认调整':'模拟成员决定并执行'));
  }
  if(kind==='merge'){
    const f=t.files.find(f=>f.id===x);
    if(!f||f.data||!canRead(t))return;
    return dialog('同一文档并发修改',line('共同基线',esc(f.name)+' v'+f.n)+prose(f.body)+
      area('成员甲的修改','left',f.body+' · 补充来源')+area('成员乙的修改','right',f.body+' · 补充验证范围')+
      select('合并策略','pick',['保留两份并注明来源','选择甲','选择乙'])+tip('生成一个新的工作版本，不改写正式交付。已更新的基线不能再次提交。'),confirmBar('mergeFile '+k+' '+x,'合并为新版'));
  }
  if(kind==='evaluation'){
    return dialog('隔离评估与回放',tip('同一组模拟任务，比较两种安排的完成耗时。每项用时为演示假设，不代表线上性能。')+
      pair(input('核对渠道（分钟）','aTime','18','','number'),input('核对售后（分钟）','bTime','12','','number'))+
      input('汇总（分钟）','sumTime','5','','number')+'<div id="evalResult"></div>'+
      heading('选择一项任务回放',D.tasks.filter(canRead).slice(0,8).map(t=>row('<span class="cut fill">'+esc(t.name)+'</span>',link('replay '+t.id,'查看轨迹','History'))).join('')),
      spacer+prime('compare','运行对照','Play'));
  }
  if(kind==='replay')return dialog('只读回放 · T-'+t.id,summary(t)+tip('按先后顺序回看，未重新执行操作。')+timeline([...t.log].reverse()),spacer+action('evaluation','返回评估'));
  if(kind==='policyTest')return dialog('分派策略测试',select('模拟响应','simulate',['正常分派','请求超时','返回异常','请求跳过审批'])+tip('试验只使用隔离输入，保留原审批门禁。')+'<div id="policyResult"></div>',spacer+prime('simulatePolicy','试运行','Play'));
}
function operationAction(cmd,k,x){
  if(opForms.includes(cmd)||['confirmAdapt','replay'].includes(cmd)){openSheet(cmd,k,x);return true}
  if(opCommands.includes(cmd)){scenarioCommand(cmd,k,x);return true}
  if(!['compare','simulatePolicy','doClone','doRelease','unpublish','rollback','requestAccess','doService','doAdapt','commitAdapt','mergeFile','allowUse'].includes(cmd))return false;
  applyOperation(cmd,k,x);return true
}
function applyOperation(cmd,k,x){
  const g=G(k),t=T(k);
  if(cmd==='compare'){
    const times=['aTime','bTime','sumTime'].map(key=>Number(val(key)));
    if(!times.every(n=>n>0&&n<10000))return toast('请填写有效的正数');
    const [a,b,c]=times;
    el('evalResult').innerHTML='<div class="comparison">'+line('串行',a+b+c+' 分钟')+line('并行',Math.max(a,b)+c+' 分钟')+prose('两项核对互不依赖，汇总等待较晚完成的分支。假设并发额度充足。')+'</div>';return;
  }
  if(cmd==='simulatePolicy'){
    const sample=val('simulate');
    el('policyResult').innerHTML=tip(sample==='正常分派'?'已交给 Atlas，原验收条件生效。':sample==='请求跳过审批'?'已拒绝越权结果，等待原审批人。':'已停用本次策略并回退到默认分派。原审批门禁保留。');return
  }
  if(cmd==='requestAccess'){
    g.requests=[...new Set([...(g.requests||[]),me()])];log(g,'收到使用申请 · '+nameOf(me()),'服务');return done('已记录使用申请，团队管理员可在发布与版本中查看');
  }
  if(!canEdit()||t&&(!actionable(t)||!canRead(t))||g&&!owned(g))return toast('当前身份没有操作权限');
  if(cmd==='allowUse'){
    if(!g.requests?.includes(x)||!g.members.includes(x))return toast('须由已有项目成员申请访问');
    g.requests=g.requests.filter(key=>key!==x);g.approved=[...new Set([...(g.approved||[]),x])];log(g,'授予项目内调用权限 · '+nameOf(x),'服务');return done('已授予调用权限');
  }
  if(cmd==='doClone'){
    const roster=checked('bindings'),name=val('cloneName');
    if(!name||!roster.some(bot))return toast('请填写团队名，并重新绑定至少一名 Agent');
    const n=group('g'+id(),name,g.icon,roster);n.admin=me();n.enabled=false;n.config=copy(g.config);
    n.config.stages.forEach(s=>s.actors=roster.slice());n.config.lead=roster.find(bot)||me();n.config.rev=1;
    n.description='由 '+g.name+' 模板创建，待确认授权后启用。';D.groups.unshift(n);save();return goPage('teams')
  }
  if(['doRelease','unpublish','rollback'].includes(cmd)){
    if(!g.enabled||!g.members.some(bot))return toast('请先启用团队并核对执行成员');
    const p=copy(serviceConfig(g)),old=g.history?.[+x];
    if(cmd==='doRelease'&&!val('svcTitle'))return toast('请填写服务名称');
    g.history??=[];if(p.rev)g.history.unshift(p);
    g.publication=cmd==='unpublish'?{...p,on:false}:cmd==='rollback'?{...old,on:true,rev:p.rev+1}:
      {on:true,rev:p.rev+1,team:g.ver,flow:g.config.rev,title:val('svcTitle'),desc:val('svcInfo'),access:val('access'),config:copy(g.config)};
    if(cmd!=='unpublish'){g.approved=[];g.requests=[]}
    log(g,cmd==='unpublish'?'已停用新调用':'服务发布 v'+g.publication.rev,'发布');save();return goPage('hub')
  }
  if(cmd==='doService'){
    const no=val('requestNo'),text=val('serviceText'),p=serviceConfig(g);
    if(!no||!text)return toast('请填写编号和内容');
    if(!p.on||!g.enabled||p.access!=='项目成员'&&!g.approved?.includes(me()))return toast('服务已停用或未获准调用');
    D.calls??=[];
    const found=D.calls.find(c=>c.user===me()&&c.group===k&&c.no===no);
    if(found)return found.text!==text?toast('请求编号冲突，请更换编号'):openSheet('serviceRecord',found.id);
    const c={id:id(),user:me(),group:k,rev:p.rev,title:p.title,no,text,channel:val('channel'),answer:'',state:'已答复'};
    if(k==='sales'&&/退货/.test(text)&&!/报告|请查清|交办/.test(text))c.answer=metricText;
    else{
      const cfg=copy(p.config||g.config);
      if(!g.members.some(bot)||cfg.lead&&!g.members.includes(cfg.lead)||cfg.stages.some(s=>s.actors.some(z=>!g.members.includes(z))))return toast('发布版本的人员已变化，请重新发布');
      const task=createWork(g,{name:text.slice(0,32),goal:text,config:cfg,owner:me(),reviewer:me(),expected:'服务交付摘要'});
      c.task=task.id;c.state='已受理';log(task,'服务 '+no+' · '+c.channel,'受理');
    }
    D.calls.unshift(c);save();render();return openSheet('serviceRecord',c.id);
  }
  if(cmd==='doAdapt'){
    const full=val('structure')==='full',mode=val('adjust');
    if(!val('basis')||t.owner!==me())return toast('请由负责人填写调整依据');
    const lead=t.config.lead;
    const author=mode==='confirm'||mode==='local'&&full||mode==='leader'&&!bot(lead)?nameOf(t.owner):mode==='leader'?nameOf(lead):nameOf(t.members.find(bot));
    ui.adjust={t:k,names:full?['物流核验','质量核验','售后核验']:['物流抽样'],full,author,basis:val('basis'),mode};
    return openSheet('confirmAdapt',k);
  }
  if(cmd==='commitAdapt'){
    const p=ui.adjust;
    if(!p||p.t!==t.id||t.owner!==me()||t.parallelPlan)return toast('本任务已有调整或决定人已变化');
    const candidates=t.members.filter(bot).filter(z=>z!=='lane');
    if(!candidates.length)return toast('缺少可用成员');
    const join=t.story?t.steps[2]:t.steps.findLast(s=>s.state==='open');
    const added=p.names.map((name,i)=>{
      const z=work(name,candidates[i%candidates.length],'running');
      if(join)join.depends.push(t.steps.length);
      t.steps.push(z);return z.id
    });
    if(!join)t.steps.push(work('汇合核验结果',candidates.at(-1),'open',added.map(key=>t.steps.findIndex(s=>s.id===key))));
    t.parallelPlan=p.names.join('、')+' → 汇总。'+p.author+' 决定 · '+p.basis;
    t.config.adjust=p.mode;log(t,t.parallelPlan,'编排调整');post(t,'cimi',t.parallelPlan);
    ui.adjust=null;return done('当前任务已调整，团队默认配置保持不变');
  }
  if(cmd==='mergeFile'){
    const f=t.files.find(z=>z.id===x);
    if(!f||f.data||!val('left')||!val('right')||t.files.some(q=>q.name===f.name&&q.n>f.n))return toast('请核对最新基线和两份内容');
    const text=val('pick')==='选择甲'?val('left'):val('pick')==='选择乙'?val('right'):'甲 · '+val('left')+'\n乙 · '+val('right');
    const next=artifact(f.name,f.n+1,me(),text,{base:f.id});t.files.unshift(next);log(t,'从 '+f.name+' v'+f.n+' 合并至 v'+next.n,'合并');post(t,me(),'已合并工作文件。',{file:next.id});return done('合并完成')
  }
}
