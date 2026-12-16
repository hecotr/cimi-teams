'use strict';
const policies=['指定响应','智能路由','Leader 响应','人工讨论','自主响应'];
const priorities=['普通','高','紧急'];
const presetsList=()=>[['free','无固定流程'],...Object.entries(presets).filter(([,p])=>p.stages.length).map(([k,p])=>[k,p.label+' · '+p.stages.length+' 阶段'])];
const flowChoices=()=>[['default','沿用团队当前编排'],...presetsList()];
const leaderOptions=r=>[['','无固定负责人'],...chosenUsers(r.members)];
const qualified=(t,s)=>!s.candidates||s.candidates.includes(me());
const peopleGrid=(list,selected,key='who',disabled=[])=>boxes(list.map(z=>box(key,z,av(z,25)+'<span class="cut">'+nameOf(z)+'</span>'+spacer+'<small>'+esc(people[z].locked?'未获授权':people[z].role)+'</small>',selected.includes(z),disabled.includes(z)||people[z].locked)));
function sampleProof(t,s){
  const idx=t.steps.indexOf(s);
  if(t.id==='042')return ['按签收订单拆分，直播渠道贡献了 61% 的增量，主要集中在两款商品。','抽查 120 条工单，延迟配送是首要反馈，商品尺寸问题次之。','仅计入完成退货的订单，换货单单列，重复工单按原订单去重。','交叉核对物流、渠道和财务数据，建议优先优化华东仓的发货时效。'][idx]||'';
  if(t.id==='201')return idx===1?'收款账户、开户名与主体一致。':'企业登记信息与申请材料一致。';
  return bot(s.who)?'已完成「'+s.name+'」并将依据存入任务工作区。':'';
}
function forms(kind,k,x){
  const t=T(k),s=t&&stepBy(t,x),g=G(k);
  if(kind==='newFile'||kind==='newMemo'){
    const memo=kind==='newMemo';
    return dialog(memo?'添加团队记忆':'新建工作文档',input(memo?'记忆标题':'文档名','subject','',memo?'例如，财务核算口径':'例如，验收依据.md')+area('内容','body','','输入正文',6)+tip(memo?'保存时将记录当前确认人。':'保存在「'+anyRoom(k).name+'」，同名文档会生成新版本。'),confirmBar('writeDoc','保存'));
  }
  if(kind==='todo'){
    const a=todo(k),task=T(a.tid),v=a.version&&versionBy(task,a.version),yes={pack:'业务通过',review:'通过验收',grant:'恢复授权',handoff:'接受交接',material:'提交材料',budget:'追加 10,000',stage:'确认放行',ruling:'提交裁决'};
    const can=a.handler===me()&&!a.answer&&owned(task)&&task.state!=='paused'&&(a.kind==='grant'||task.grant);
    const desc={grant:'只为本任务恢复访问，其他任务和团队授权保持不变。',review:'验收只对这里列出的版本生效。退回时请说明影响范围。',pack:'本次为 Pack 业务验收。退回将发起返工委托，保留之前的交付和协作验收记录。',handoff:'接受前由原执行者负责，业务负责人和验收人保持不变。',stage:'确认当前阶段的材料符合放行条件。',budget:'本次追加额度仅适用于当前任务。',material:'补齐缺失材料，保留其他申请和已核验的证据。',ruling:'交叉验证已结束。请给出最终结论，并保留依据。'};
    return dialog(a.title+' '+qr(a.version),summary(task)+sep+line('处理人',personBtn(a.handler,task))+line('截止时间',esc(a.due))+
      (!a.answer&&a.escalate!==a.handler?line('逾期提醒',nameOf(a.escalate)):'')+(canRead(task)&&v?heading('验收条件',prose(v.criteria||task.criteria))+versionRow(task,v)+prose(v.body)+
      (task.checks.find(q=>q.n===v.n)?.evidence?tip(task.checks.find(q=>q.n===v.n).evidence):''):'')+
      (a.detail&&canRead(task)?heading('处理依据',prose(a.detail)):'')+
      (a.answer?heading('已处理',prose(a.answer)+'<small>'+esc(a.at)+'</small>'):tip(desc[a.kind])+(can?area(a.kind==='material'?'补件说明':a.kind==='ruling'?'裁决与依据':'处理意见','reason','',a.kind==='ruling'?'说明判断与取舍':a.kind==='material'?'填写材料名称与适用范围':'退回时必填')+(['stage','material','budget'].includes(a.kind)&&a.escalate!==a.handler?soft('escalate '+k,'转交升级处理','ArrowUpRight'):''):tip('请以'+nameOf(a.handler)+'身份处理，确认任务状态与授权。'))),
      link('task '+task.id,'任务会话','MessageCircle')+spacer+(can?(['material','ruling','budget'].includes(a.kind)?'':action('deny '+k,a.kind==='handoff'?'拒绝交接':'退回','','danger'))+prime('approve '+k,yes[a.kind]):!a.answer&&me()!==a.handler?soft('switch '+a.handler,'切换为'+nameOf(a.handler)):''));
  }
  if(kind==='claim'||kind==='work'){
    if(t.scenario&&!t.revise&&canRead(t))return dialog(s.name,summary(t)+line('执行人',nameOf(s.who))+line('状态',stepState(t,s))+prose(s.output||currentTip(t)),link('task '+k,'任务会话')+spacer+mainAction(t));
    if(!canRead(t))return dialog('查看工作项',tip('当前任务授权不足。'),spacer+action('control '+k,'运行与权限'));
    const locked=need(t,s),ready=s.state!=='done'&&actionable(t)&&!s.handoff&&!locked.length;
    const can=ready&&s.who&&(s.who===me()||bot(s.who));
    return dialog(s.name,summary(t)+sep+line('状态',esc(stepState(t,s)))+line('业务负责人',personBtn(t.owner,t))+line('工作项执行人',s.who?personBtn(s.who,t):'暂无')+
      line('协作者',s.helpers.length?members(s.helpers):'暂无')+(s.depends.length?heading('依赖工作',s.depends.map(i=>stepLine(t,t.steps[i])).join('')):'')+
      (s.source?link('locate '+k+' '+s.source,'定位来源消息','TextQuote'):'')+
      (s.output?heading('工作依据',prose(s.output)):'')+
      (s.handoff?tip('正等待'+nameOf(s.handoff.to)+'接受交接。原执行人仍负责。'):s.test?tip('测试由 Probe 独立执行，仅当前版本的结果可用于验收。'):!s.who?tip('可认领成员 · '+(s.candidates||t.members.filter(human)).map(nameOf).join('、')+'。仅首个有效认领生效。'):can?area(bot(s.who)?'模拟 Agent 提交的依据':'完成说明与依据','proof',sampleProof(t,s),'填写核对结果、数据或依据',4):ready?tip('请切换到'+nameOf(s.who)+'的身份完成。'):'')+
      (ready&&!s.test?heading('协作成员',peopleGrid(t.members.filter(z=>z!==s.who),s.helpers,'helpers')+link('helpers '+sk(t,s),'更新协作者','Check')):''),
      (ready&&s.who&&!s.test?action('handoff '+sk(t,s),'交接工作','UsersRound'):'')+spacer+
      (ready&&!s.who&&qualified(t,s)?prime('take '+sk(t,s),'确认认领'):ready&&s.test?mainAction(t):can?prime('finish '+sk(t,s),bot(s.who)?'模拟完成':'提交完成'):s.handoff?mainAction(t):ready&&human(s.who)?prime('switch '+s.who,'切换为'+nameOf(s.who)):''));
  }
  if(kind==='handoff')return dialog('交接工作项',summary(t)+select('接手人','recipient',chosenUsers(t.members.filter(z=>human(z)&&z!==s.who)))+area('交接内容','note','','列出已完成的工作和剩余部分')+tip('接手人同意后更换工作项执行人，业务负责人和验收人不变。'),confirmBar('requestHand','发起交接'));
  if(kind==='addWork')return dialog('新增工作项',summary(t)+input('工作内容','subject',t.messages.find(m=>m.id===x)?.body||'')+
      select('工作项执行人','worker',[['','开放认领'],...chosenUsers(t.members)])+heading('依赖工作项',boxes(t.steps.map((s,i)=>box('deps',i,esc(s.name)))))+
      heading('完成通知',select('订阅此工作结果的 Agent','notify',[['','无'],...chosenUsers(t.members.filter(bot))])),confirmBar('saveWork','添加工作项'));
  if(kind==='publish'){
    const n=(version(t)?.n||0)+1;
    const body=k==='108'?'修复连接池占用，补充峰值回归用例与资源采样。'+(t.reason||''):t.steps.map(s=>s.output).filter(Boolean).join('\n');
    return dialog('提交交付物 · v'+n,summary(t)+heading('验收条件',prose(t.criteria))+input('交付物名称','subject',t.expected)+area('本版内容与依据','body',body,'填写交付内容',5)+tip(k==='108'?'将唤醒 Probe 独立验证此版本，保留历史测试报告。':'版本提交后仍需单独申请协作验收。'),confirmBar('doPublish','提交 v'+n));
  }
  if(kind==='review'||kind==='advance'||kind==='deliver'){
    const v=version(t),stage=currentStage(t),next=t.config.stages[t.stage+1],adv=kind==='advance',pack=kind==='deliver';
    return dialog(adv?'阶段确认':pack?'交付至 Cimi Pack':'提交协作验收',summary(t)+sep+
     (adv?line('当前阶段',esc(stage.name))+line('放行条件',esc(stage.gate))+line('下一阶段',esc(next?.name))+area('确认依据','gateProof',t.steps.map(s=>s.output).filter(Boolean).join('\n'),'请填写核对依据'):
      line(pack?'业务负责人':'协作验收人',personBtn(pack?t.owner:t.reviewer,t))+heading('验收条件',prose(t.criteria))+versionRow(t,v))+
      tip(adv?'将保存阶段证据和放行决定。需要人工确认的阶段会生成待办。':pack?'提交本次交付后由 Pack 端负责人独立验收。':'将为指定的真人验收人创建版本待办。'),confirmBar('commitStage',adv?'确认并推进':'确认提交'));
  }
  if(kind==='resubmit'){
    return dialog('补件与复核范围',summary(t)+heading('现有核验意见',t.steps.slice(0,2).map(s=>line(esc(s.name),nameOf(s.who)+' · '+stepState(t,s))).join(''))+
      input('材料名称','subject','收款证明修订件')+area('变更说明','body','补充银行盖章页，企业主体与证照均未变更。','',2)+
      select('确认受影响的分支','affected',[['1','仅收款信息 · Mint'],['0','仅主体证照 · Iris'],['all','两项都需要重新核验']],'1')+
      tip('由采购负责人确认范围。其余分支保留原有证据。核验完成后重新汇总，再确认准入。'),
      t.reviewer===me()?confirmBar('confirmScope','确认并发起复核'):spacer+prime('scopeAs '+t.reviewer,'切换为'+nameOf(t.reviewer)+'确认'));
  }
  if(kind==='verify')return dialog('归因分歧 · 定向验证',summary(t)+t.steps.slice(0,2).map(s=>heading(nameOf(s.who)+' 的依据',prose(s.output))).join('')+
    select('验证执行者','worker',chosenUsers(t.members.filter(bot)),'atlas')+input('验证方法','method','按渠道和物流延迟交叉分组，复核签收订单')+input('停止条件','until','仅做一轮交叉复核，保留剩余分歧交由业务负责人决定')+
    tip('模拟执行一轮验证并为业务负责人生成裁决待办。'),confirmBar('runVerify','发起验证'));
}
