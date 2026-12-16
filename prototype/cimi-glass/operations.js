'use strict';
const missions={
  takeover:{team:'dev',title:'订单超时 · 临时排查',lead:'pulse',steps:[['整理告警与慢查询','pulse'],['核对受限配置','sage'],['恢复后验证','pulse']],result:'订单超时排查记录'},
  access:{team:'dev',title:'告警降噪 · 日志局部撤权',lead:'pulse',steps:[['梳理告警范围','nova'],['提取日志样本','pulse'],['核对离线回执','probe']],result:'告警排查摘要'},
  nested:{team:'lab',title:'One · 费用归属确认',lead:'echo',steps:[['提取结算摘要','atlas'],['委托财务核验','echo'],['核对项目归属','echo']],result:'费用归属结论'},
  finance:{team:'finance',title:'核验脱敏结算摘要',lead:'mint',steps:[['比对期间与总额','mint']],result:'财务意见'},
  supplier:{team:'buy',title:'新供应商准入',lead:'iris',steps:[['证照与主体','iris'],['收款信息','mint']],result:'供应商核验意见'},
  recurring:{team:'sales',title:'定时经营周报',lead:'echo',steps:[['汇总区域数据','atlas'],['撰写与校验','echo']],result:'经营报告'}
};
function scenarioTip(t){
  const j=t.scenario;
  if(todos(t)[0])return '等待'+nameOf(todos(t)[0].handler)+' · '+todos(t)[0].title;
  const child=j.child&&T(j.child);
  return ({
    takeover:['Pulse 梳理异常，Sage 需要人工核对受限配置。','已暂停 Sage，等待你接管受限工作。','你正在接管。填写核对依据后回交。','已回交，等待针对本次变更的验证。'][j.phase],
    access:['日志委托过期，提取已停止。仍可先整理告警。','告警已整理。请恢复日志只读权限。','已恢复授权，本地设备离线。先核对之前提交的操作。','已核实先前操作，只需接收迟到报告。'][j.phase],
    nested:!child?'调用方仅允许传递期间和汇总金额。':child.state==='done'?'财务意见已返回，上游仍需汇总和验收。':child.state==='cancel'?'下游已取消，请重新委托或停止。':'等待财务团队的核验意见。',
    finance:'仅核验摘要。禁止再次委托给上游团队。',
    supplier:j.unknown?'等待负责人判断补件范围。':j.missing?'缺少收款证明，证照仍可核验。':activeSteps(t).length?'分别提交适用的核验依据。':'两项证据齐备，等待提交准入决定。',
    recurring:'规则已触发，等待模拟团队完成本次运行。'
  })[j.kind]||'处理下一个工作项';
}
function scenarioAction(t){
  const j=t.scenario,child=j.child&&T(j.child);
  if(j.kind==='nested'&&child&&live(child))return prime('task '+j.child,'查看财务核验','ArrowRight');
  if(j.kind==='supplier'&&activeSteps(t).length){
    if(j.unknown)return prime('impact '+t.id,'确认影响范围');
    if(j.missing&&t.steps[0].state==='done')return prime('impact '+t.id,'补交收款证明');
    return prime('branch '+t.id+' '+(t.steps[0].state==='done'?1:0),'核验'+(t.steps[0].state==='done'?'收款信息':'主体证照'));
  }
  if(j.kind==='takeover'&&j.phase===2)return prime('handover '+t.id,'填写依据并回交');
  const title=({
    takeover:['模拟排查','接管核对','填写依据并回交','模拟恢复验证'][j.phase],
    access:['只推进告警梳理','申请恢复只读授权','核对离线操作','复核迟到结果'][j.phase],
    nested:child?.state==='done'?'汇总并提交验收':'委托财务团队',finance:'模拟核验并回传',supplier:'提交准入决定',recurring:'模拟本次运行'
  })[j.kind];
  return prime('runScene '+t.id+' '+j.phase,title||'查看下一步','ArrowRight');
}
function scenarioCard(t){
  const j=t.scenario,child=j.child&&T(j.child);
  let more='';
  if(j.parent)more+=link('task '+j.parent,'上游任务','ArrowLeft');
  if(live(t)&&actionable(t)&&!t.fault){
    if(j.kind==='finance')more+=link('loop '+t.id,'尝试反向委托');
    if(j.kind==='nested')more+=link('resend '+t.id,'重送同一委托');
    if(j.kind==='supplier'&&!j.unknown){
      if(!j.missing&&t.steps.every(s=>s.state!=='done'))more+=action('branch '+t.id+' 1','先核验收款信息');
      more+=link('impact '+t.id,'补件复核');
    }
  }
  if(child)more+=link('task '+child.id,'子任务 T-'+child.id);
  if(!live(t)&&j.kind==='takeover')more+=link('template '+t.team,'复用团队','UsersRound');
  if(version(t))more+=link('version '+t.id+' '+version(t).n,'查看交付');
  const path=t.steps.map(s=>'<div class="'+(s.state==='done'?'finished':'')+'"><b>'+esc(s.name)+'</b><small>'+nameOf(s.who)+' · '+(s.block||stepState(t,s))+'</small></div>').join('');
  return '<div class="next">'+row('<b class="fill">'+esc(j.kind==='supplier'?j.parallel?'独立阶段并行':'同一阶段内并行':missions[j.kind].title)+'</b>',state(t))+
    '<div class="runpath">'+path+'</div>'+prose(currentTip(t))+'<div class="button-row">'+mainAction(t)+more+'</div></div>';
}
function launchMission(kind,opts={}){
  const m=missions[kind];
  let g=G(m.team);
  if(!canEdit())return;
  if(kind==='takeover'){
    g=group('temp'+id(),'订单诊断 · 临时团队','Activity',[me(),'sage','pulse'],'lead','pulse');g.temp=true;g.pack=false;
    g.description='一次性排查，结项后回收临时执行权限。';D.groups.unshift(g);
  }
  if(kind==='finance'&&!g){
    g=group('finance','财务核验组','BriefcaseBusiness',[me(),'lan','mint'],'lead','mint');
    g.description='接收经授权的脱敏摘要。';D.groups.push(g);
  }
  if(!g?.enabled||!owned(g)||m.steps.some(s=>!g.members.includes(s[1]))){toast('请核对当前成员、团队状态和分工，建议切换为林越');return}
  const j={kind,phase:0,...opts};
  const key=kind==='recurring'?opts.name:opts.name||m.title;
  const steps=m.steps.map(([task,k],i)=>work(task,k,i===0||kind==='supplier'?'running':'open',kind==='supplier'||!i?[]:[i-1]));
  if(kind==='access'){steps[1].block='授权过期';steps[1].depends=[]}
  if(kind==='supplier'&&opts.missing)steps[1].block='等待补件';
  const t=createWork(g,{name:key,owner:me(),reviewer:kind==='supplier'?'bai':me(),steps,scenario:j,config:config('lead',g.members,m.lead),expected:m.result,criteria:'完成所列工作，附每项核对依据，仅向获准接收方交付。'});
  if(kind==='supplier'&&!g.members.includes('bai'))t.reviewer=me();
  if(kind==='finance'){t.config.limit=2400;t.scope='仅期间、总额和匹配结论';t.resource='四季度 · 18,600 元，虚构数据'}
  if(kind==='recurring')t.reviewer=opts.simple?'echo':'pico';
  if(kind==='access'){t.scope='仅告警摘要，日志已隔离';t.resource='告警标签 · 本地日志不出设备'}
  if(kind==='takeover')t.scope='只读告警，不可代替人修改配置';
  post(t,m.lead,scenarioTip(t));log(t,'已载入演示 · '+m.title,'协作');
  if(kind==='supplier'&&j.missing)req(t,'proof','补充收款证明',t.owner);
  return t;
}
function missionEvidence(t,i,body){
  const s=t.steps[i];
  if(s.state==='done')return true;
  if(bot(s.who)&&!consume(t,s.who,s.name))return false;
  s.output=body;s.state='done';delete s.block;
  const f=artifact(s.name,1+t.files.filter(z=>z.name===s.name).length,s.who,body);t.files.unshift(f);
  post(t,s.who,body,{file:f.id});log(t,s.name+' · '+body,'核验');return true
}
function submitMission(t){
  if(todos(t).length||!actionable(t)||activeSteps(t).length)return;
  publish(t,t.steps.map(s=>s.name+' · '+s.output).join('\n'));
  version(t).criteria=t.criteria;t.revise=false;
  submitReview(t)
}
function autoResult(t,by,body,reason){
  const v=artifact(t.expected,(version(t)?.n||0)+1,t.steps.at(-1).who,body,{state:'accepted',criteria:t.criteria});
  t.versions.push(v);t.reviewer=by;
  const text=nameOf(by)+' · '+reason;t.decisions.unshift({body:text,time:now(),version:v.n});
  log(t,text,'验收');post(t,by,text,{version:v.n});finishTask(t);publicCard(t,'已按约定完成验收。');
}
function runMission(t){
  const j=t.scenario,p=j.phase;
  if(j.kind==='takeover'){
    if(p===0){
      if(!missionEvidence(t,0,'已排除重复告警。剩余核查需要人工访问受限配置。'))return;
      t.steps[1].block='待人工接管';post(t,'sage','已暂停受限操作，我会保留检查点。');
    }else if(p===1){
      if(t.owner!==me())return toast('请由任务负责人接管');
      const s=t.steps[1];delete s.block;s.who=me();s.state='running';log(t,'由'+nameOf(me())+'接管受限操作，保留 Pulse 结论','接管');
      post(t,me(),'我接手配置核对，Sage 等待回交。')
    }else if(p===3){
      if(!missionEvidence(t,2,'按回交证据复核，告警恢复正常。未重复受限操作。'))return;
      return submitMission(t)
    }else return;
  }else if(j.kind==='access'){
    if(p===0){if(!missionEvidence(t,0,'已使用告警摘要，合并重复告警。未读取受限日志。'))return}
    if(p===1){
      req(t,'restoreLogs','恢复本地日志只读权限',t.owner,'',{detail:'仅 Pulse · 设备 DEV-02 · 授权目录 /orders/sample · 有效期 30 分钟。仅回传条数。'});
      return
    }
    if(p===2){
      if(!missionEvidence(t,1,'已查到操作 LOG-01 成功回执，重连后不重复执行。原始日志留在设备。'))return;
      post(t,'pulse','迟到的统计摘要已隔离，请复核授权范围。');
    }
    if(p===3){if(!missionEvidence(t,2,'只保留异常计数 12，已丢弃超出范围的字段。'))return;return submitMission(t)}
  }else if(j.kind==='nested'){
    const child=j.child&&T(j.child);
    if(!child||child.state==='cancel'){
      if(!missionEvidence(t,0,'提取四季度总额 18,600 元。未传递明细与个人凭据。'))return;
      const sub=launchMission('finance',{parent:t.id});if(!sub)return;
      j.child=sub.id;t.steps[1].state='running';
      post(t,'echo','委托 FIN-'+t.id+' 已受理。子任务 T-'+sub.id+' 仅收到期间与汇总金额。');log(t,'财务子任务使用独立身份和额度，预算上限 2,400','委托');
    }else if(child.state==='done'){
      if(!missionEvidence(t,1,'财务核验通过，回执 FIN-'+t.id)||!missionEvidence(t,2,'期间和项目一致，待上游验收。'))return;
      return submitMission(t)
    }else return;
  }else if(j.kind==='finance'){
    const parent=T(j.parent);
    if(!parent||!actionable(parent)||!canRead(parent))return toast('上游当前不能接收结果。');
    if(!missionEvidence(t,0,'核对汇总数据一致，仅回传匹配结果。'))return;
    autoResult(t,'mint','总额与期间一致。','已授权的内部对账自验通过');
    log(parent,'收到财务核验结论，等待上游自行验收','回执');post(parent,'cimi','FIN-'+parent.id+' 核验通过，已回传结论。');
    return
  }else if(j.kind==='supplier'){
    if(j.unknown||j.missing)return;
    return submitMission(t)
  }else if(j.kind==='recurring'){
    if(!missionEvidence(t,0,'汇总各区域订单，保留统计口径。'))return;
    if(!j.simple&&!t.versions.length){
      const v=artifact(t.expected,1,'echo','区域小计未包含华东渠道 A。',{state:'returned'});
      t.versions.push(v);post(t,'pico','独立复核发现华东渠道漏计，退回区域小计。',{version:1});
      t.decisions.unshift({body:'Pico 退回 · 漏计华东，保留其他区域',time:now(),version:1});
      log(t,'仅重算华东，其他区域沿用','返工');
    }
    if(!missionEvidence(t,1,j.simple?'已核对退货笔数与总订单数。':'已补计华东渠道 A，重新核对区域合计。'))return;
    autoResult(t,t.reviewer,metricText,j.simple?'授权范围内自验通过，800 ÷ 10,000 = 8%':'独立核对渠道清单和统计口径，修订版通过');
    return
  }
  j.phase++;log(t,scenarioTip(t),'进度');
}
function scenarioForm(kind,k,x){
  const a=kind==='todo'?todo(k):null,t=a?T(a.tid):T(k);
  if(kind==='supply')return dialog('受理供应商',input('供应商名称','supplierName','青禾商贸')+
    select('核验安排','parallel',[['same','同一阶段并行核验'],['split','法务与财务独立放行']],'split')+
    select('收款证明','missing',['材料齐全','待补盖章页'])+tip('每次受理创建独立申请。补件时只重开受影响的核验。'),confirmBar('newSupply','确认受理'));
  if(kind==='schedule'){
    const r=D.rule||{};
    return dialog('例行任务 · 经营分析团队',select('交付与验收','frequency',['每周一 · 独立复核','每日 · 已授权自验'],r.frequency)+
      pair(input('触发时间 · 上海','at',r.at||'09:00','','time'),select('上次未完成时','overlap',['跳过','另开任务'],r.overlap))+
      input('本次触发编号','eventID','EV-'+(D.serial+1))+
      (r.last?line('上次触发',link('task '+r.last,'T-'+r.last+' · '+r.lastEvent)):'')+
      tip('仅在本地模拟时钟触发。重复编号返回上次任务，停用不影响已受理的工作。'),
      (r.enabled?link('disableSchedule','停用规则'):'')+spacer+action('saveSchedule','仅保存规则')+prime('trigger','保存并模拟触发'));
  }
  if(!t?.scenario)return;
  if(a?.kind==='proof'&&!a.answer&&a.handler===me())return scenarioForm('impact',t.id);
  if(a?.kind==='restoreLogs'){
    return dialog(a.title,summary(t)+prose(a.detail)+tip(a.answer||'仅恢复这一项资源，告警整理的结果仍可使用。'),
      !a.answer&&a.handler===me()&&actionable(t)?confirmBar('grantLogs '+k,'恢复授权'):link('task '+t.id,'回到任务'));
  }
  if(kind==='handover')return dialog('回交给团队',summary(t)+area('人工核对依据','handProof','确认订单服务参数与批准记录一致。')+tip('只回传结论与下一步，受限凭据留在本地。'),confirmBar('confirmHand '+k,'确认回交'));
  if(kind==='impact')return dialog('补件与复核',summary(t)+select('本次变化','impact',t.scenario.unknown?['仅收款证明','企业主体变更']:['仅收款证明','企业主体变更','范围不明'])+
    input('材料或依据','material','收款证明盖章页')+tip('仅收款证明变化时保留证照结论。更换主体会重验两项。范围不明时暂停汇总。'),confirmBar('applyImpact '+k,'确认范围'));
}
function scenarioCommand(cmd,k,x){
  if(!canEdit())return toast('当前身份为只读');
  const launch=(kind,opts)=>{let fresh=launchMission(kind,opts);if(fresh){save();goRoom(fresh.id)}return fresh};
  if(cmd==='launch'){
    if(!['takeover','access','nested'].includes(k))return;
    const existing=D.tasks.find(t=>t.scenario?.kind===k&&live(t)&&owned(t));
    if(existing)return goRoom(existing.id);
    return launch(k);
  }
  if(cmd==='newSupply'){
    if(!val('supplierName'))return toast('填写供应商名称');
    return launch('supplier',{name:val('supplierName')+'准入',parallel:val('parallel')==='split',missing:val('missing')!=='材料齐全'});
  }
  if(cmd==='disableSchedule'){D.rule.enabled=false;return done('已停用未来触发，已受理的任务保留')}
  if(cmd==='saveSchedule'||cmd==='trigger'){
    const event=val('eventID');
    if(!val('at')||cmd==='trigger'&&!event)return toast('填写触发时间与编号');
    const r=D.rule={...D.rule,frequency:val('frequency'),at:val('at'),overlap:val('overlap'),enabled:true};
    if(cmd==='saveSchedule')return done('已保存本地规则');
    const earlier=D.tasks.find(t=>t.scenario?.event===event);
    if(earlier){save();goRoom(earlier.id);return toast('已受理该编号，没有重复触发')}
    if(r.overlap==='跳过'&&r.last&&live(T(r.last)))return done('前一任务还在运行，已跳过');
    const simple=r.frequency.startsWith('每日');
    const task=launch('recurring',{name:simple?'简版经营日报':'经营周报 · 独立复核',simple,event});
    if(task){r.last=task.id;r.lastEvent=event;log(task,'上海 '+r.at+' · 触发 '+event,'规则');save()}return
  }
  const a=cmd==='grantLogs'?todo(k):null,t=a?T(a.tid):T(k),j=t?.scenario;
  if(!j||!actionable(t)||!canRead(t)||t.fault)return toast('先核对当前身份、授权和工作状态。');
  if(cmd==='runScene'){
    if(j.phase!==+x||todos(t).length)return;
    runMission(t)
  }
  if(cmd==='branch'){
    const i=+x;
    if(j.kind!=='supplier'||j.unknown||i===1&&j.missing)return;
    if(!missionEvidence(t,i,(i?'账户与收款证明一致':'主体与证照一致')+(j.parallel?'。本阶段已独立放行。':'。已提交本项意见。')))return done();
    if(j.parallel)log(t,(i?'财务':'法务')+'独立放行','门禁');
  }
  if(cmd==='applyImpact'){
    if(j.kind!=='supplier'||!val('material')||t.owner!==me())return toast('请由负责人补齐依据');
    const scope=val('impact');
    j.unknown=scope==='范围不明';
    if(!j.unknown){
      t.steps.forEach((s,i)=>{if(i===1||scope==='企业主体变更'){s.state='running';s.output='';delete s.block}});
      j.missing=false;
      todos(t).filter(z=>z.kind==='proof').forEach(z=>closed(z,'已补件'));
    }
    const text=scope+' · '+val('material')+' · '+(j.unknown?'暂停汇总':scope==='仅收款证明'?'复核收款信息，证照分支保持原状':'重验两项');
    log(t,text,'补件');post(t,me(),text);t.files.unshift(artifact(val('material'),t.files.length+1,me(),text));
  }
  if(cmd==='confirmHand'){
    if(j.phase!==2||!val('handProof')||t.steps[1].who!==me())return toast('请由接管人填写核对证据');
    missionEvidence(t,1,val('handProof'));j.phase=3;t.steps[2].state='running';log(t,'人工回交，Sage 解除暂停','交接');
  }
  if(cmd==='grantLogs'){
    if(a.answer||a.handler!==me()||j.phase!==1)return;
    closed(a,'只读授权已恢复');t.scope='仅 Pulse 在指定设备读取 /orders/sample，限 30 分钟';delete t.steps[1].block;j.phase=2;
    post(t,'pulse','本地设备暂时离线。将核实 LOG-01 的既有回执。');
  }
  if(cmd==='loop'){log(t,'拒绝向本次调用链的上游再次委托','权限');return done('已阻止循环委托，原工作保留')}
  if(cmd==='resend'){log(t,'同一委托重送，仅返回已受理回执','去重');return done('已返回 T-'+t.id+'，没有重复创建')}
  done('',true)
}
