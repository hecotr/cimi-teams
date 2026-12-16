'use strict';

// 只允许项目成员引用当前有效的条目。历史记录可对照，但不会重新加入任务。
function referenceTopics(g){
  if(!owned(g))return [];
  const project=g.parent&&G(g.parent);
  const list=project&&owned(project)?[...g.memory,...project.memory]:g.memory;
  return list.filter(m=>!m.status);
}
function unsafeTopic(text){
  let value=text;
  for(let i=0;i<2;i++){
    try{value=decodeURIComponent(value)}catch{break}
  }
  return /token|password|secret|bearer |api[_-]?key|密钥|密码|身份证|https?:\/\/|1[3-9]\d{9}|[\w.+-]+@[\w.-]+\.\w+/i.test(value);
}
// 记录明确的决定和已验证交付。闲聊与纠偏原文留在本地会话，不转写项目目录。
function captureFact(t,kind,statement,authority){
  t.observations??=[];
  if(unsafeTopic(statement))return;
  const evidence=t.decisions[0];
  t.observations.push({id:id(),scope:t.team,kind,statement,authority,source:'T-'+t.id,by:me(),at:now(),
    evidence:kind==='decision'?evidence?.ref:version(t)?.id,confirmation:evidence?.ref});
}
function preparePromotion(t){
  t.run=null;t.phase='promote';t.state='waiting';
  const source='T-'+t.id+' · 优惠券叠加重构';
  const label={decision:['stack','产品规则','已冻结共识'],pitfall:['snapshot','架构避坑','周航回交，Probe 验证']};
  t.candidates=t.observations.filter(o=>label[o.kind]&&o.evidence&&o.confirmation).map(o=>{
    const [key,title,proof]=label[o.kind];
    return {key,title,body:o.statement,authority:o.authority,source:source+' · '+proof,observation:o.id,
      by:o.kind==='decision'?t.owner:'zhou',time:o.at};
  });
  post(roomFor(t),'echo','已过滤调试日志与讨论草稿，提炼出 '+t.candidates.length+' 条项目记忆建议。',{process:['检查正式交付与确认记录','比对项目目录']});
  req(t,'promote','确认项目记忆晋升',t.owner);
}
function acceptPromotion(t,a){
  const project=G(t.project),selected=checked('promoteTopic');
  const topics=t.candidates.filter(m=>selected.includes(m.key));
  if(!topics.length)return toast('请至少选择一条，或选择仅归档');
  if(!owned(project))return toast('项目访问权限已变化');
  const added=[];
  for(const m of topics){
    const known=project.memory.find(x=>x.key===m.key);
    if(known){if(known.body!==m.body)log(project,'已保留不同版本，待复核 · '+m.title,'记忆');continue}
    const pending=m.key==='stack'&&project.memory.some(x=>x.key==='single'&&!x.status);
    project.memory.push({...m,confirmedBy:me(),status:pending?'pending':'',tid:t.id});added.push(m);
  }
  const result=added.length?'已沉淀 '+added.length+' 条项目记忆':'项目已收录相关记忆，保留原条目';
  if(added.length){
    project.manifest++;
    log(project,'S1 v'+project.manifest+' · '+nameOf(me())+'确认 '+added.map(m=>m.title).join('、'),'记忆晋升');
  }
  closed(a,result);archiveSpecialist(t,result);
}
function archiveSpecialist(t,summary){
  const group=G(t.team),project=G(t.project);
  finishTask(t);t.phase='done';t.archived=true;group.archived=true;group.enabled=false;
  post(group,'echo','已结项归档。'+summary);
  post(project,'echo','「'+group.name+'」已结项归档。'+summary+'。',{archivedTeam:group.id});
  log(project,group.name+' · '+summary,'结项');
  save();goRoom(project.id);ui.sideTab='context';ui.panel=innerWidth>=1160;render(true);
}
function nightLink(){
  return btn('night',icon('Moon',16)+'模拟触发夜梦 Dreaming','night-link');
}
function simulateNight(){
  const g=G('shop');
  if(me()!=='chen'||!owned(g))return toast('请由项目负责人陈明复核');
  let t=D.tasks.find(t=>t.dev==='conflict'&&t.priorTopic.key==='single'&&live(t));
  if(!g.memory.some(m=>m.key==='single'&&!m.status))return toast('旧的互斥假设已归档，未发现新冲突');
  const candidate=g.memory.find(m=>m.key==='stack');
  if(!candidate&&!t&&D.tasks.some(t=>t.dev==='coupon'))return toast('叠加规则尚未晋升，未发现新冲突');
  if(t?.phase==='recheck')return toast('已交林越复核，旧规则继续生效');
  if(candidate?.status==='superseded'||candidate?.status==='retired')return toast('候选规则已归档，原规则继续生效');
  if(!t){
    // 允许单独走查剧本五，演示依据明确标注，不伪造当前用户的验收或晋升记录。
    const next=candidate||{key:'stack',title:'产品规则',body:couponRule,source:'T-298 · 优惠券叠加重构（演示样例）',by:'lin',time:'12-15',authority:'consensus'};
    t=createConflict('single',next);
    req(t,'resolve','确认优惠券叠加口径','chen');
    log(g,'夜梦识别单券互斥与叠加规则冲突 · 等待陈明复核','夜梦');
  }
  save();goPage('agenda');el('arrival')?.remove();toast('已将记忆冲突送到「需要我拍板」');
}
function resolveConflict(t,a,option){
  if(!owned(G('shop'))||!canProgress(t)||!a||a.handler!==me()||a.answer)return toast('该冲突已处理或当前身份没有权限');
  const project=G('shop'),next=t.candidate,old=project.memory.find(m=>m.key===t.priorTopic.key);
  const current=project.memory.find(m=>m.key===next.key);
  if(option==='talk'){
    if(!t.thread)t.thread=post(project,me(),'请一起核对「'+t.priorTopic.title+'」和「'+next.title+'」。旧口径仍在生效。',{conflict:t.id}).id;
    save();return goRoom(project.id,t.thread);
  }
  if(option==='new'){
    if(!old||old.status||old.body!==t.priorTopic.body)return toast('原规则已变化，请重新核对');
    old.status='superseded';old.replacedBy=next.key;
    const updated={...next,status:'',confirmedBy:me(),time:now()};
    if(current)Object.assign(current,updated);else project.memory.push(updated);
    closed(a,'采用新口径，旧规则归档为 superseded');
    post(project,'echo','项目记忆已更新。'+next.body+' 所有项目 Bot 将使用新口径。');
    t.phase='done';finishTask(t);t.archived=true;
  }else if(option==='old'){
    const reason=takeNote(a.id);closed(a,'保留旧规则，通知林越复核'+(reason?' · '+reason:''));
    if(current)current.status='pending';
    t.phase='recheck';req(t,'recheck','复核「'+next.title+'」','lin');
    post(t,'chen','保留现行口径，请林越复核。'+reason);
  }else if(option==='resend'){
    closed(a,'已复核，提交陈明确认');t.phase='resolve';req(t,'resolve','重新确认「'+next.title+'」','chen');
  }else if(option==='withdraw'){
    closed(a,'已撤回候选口径');if(current)current.status='retired';
    t.phase='done';finishTask(t);t.archived=true;
  }else return;
  project.manifest++;log(project,a.answer+' · '+next.title,'记忆裁决');
  save();goRoom(project.id);ui.sideTab='context';ui.panel=innerWidth>=1160;render(true);toast(a.answer);
}
function topicSource(m){
  const source=m.tid?(T(m.tid)&&canRead(T(m.tid))?link('task '+m.tid,m.source,'ArrowUpRight'):'来源访问受限'):m.key&&m.source?.startsWith('T-')?link('topicEvidence '+m.key,m.source,'FileText'):esc(m.source);
  if(!m.by)return '<small class="topic-source">'+source+'</small>';
  return '<small class="topic-source">'+source+' · '+nameOf(m.confirmedBy||m.by)+' · '+esc(m.time)+'</small>';
}
function memoryPanel(g,t){
  const project=G(g.project);
  if(!owned(project)||!owned(g)||t&&!canRead(t))return tip('当前没有项目记忆访问权限。');
  const origin=g.origin?link('locate '+project.id+' '+g.origin,'查看源提案','CornerUpLeft'):'';
  const topics=project.memory.filter(m=>!m.status).concat(project.memory.filter(m=>m.status)).map(m=>{
    const status={pending:'待核对 · 未生效',superseded:'superseded · 已归档',retired:'已标废'}[m.status];
    const tools=me()==='chen'&&g===project&&!t&&!m.status?link('editTopic '+m.key,'编辑','PencilLine')+link('retireTopic '+m.key,'标废','Archive'):'';
    const rollback=me()==='chen'&&g===project&&!t&&m.history?.length&&!['pending','superseded'].includes(m.status)?link('undoTopic '+m.key,'回滚','RotateCcw'):'';
    return '<article class="topic '+(m.status||'')+'">'+row('<b>'+esc(m.title)+'</b>',spacer,'<small>'+esc(m.authority)+'</small>')+
      (status?'<small class="topic-status">'+status+'</small>':'')+prose(m.body)+topicSource(m)+
      (tools||rollback?'<div class="button-row">'+tools+rollback+'</div>':'')+'</article>';
  });
  const files=g.files.map(f=>fileLink(g,f));
  const local=t?contextPanel(t,origin):'<section>'+sect('L1 · 局部引用',origin)+
    (files.join('')||'<p class="muted">本轮暂未引用其他资料。</p>')+'</section>';
  return local+
    '<section>'+sect('L2 · 项目记忆','<small>S1 · v'+project.manifest+(g.parent||t?' · 只读':'')+'</small>')+
      topics.join('')+(me()==='chen'&&g===project?nightLink():'')+'</section>'+groupResources(project);
}
function memorySheet(kind,k){
  if(kind==='topicEvidence'&&owned(G('shop'))){
    const topic=G('shop').memory.find(m=>m.key===k)||D.tasks.find(t=>t.dev==='conflict'&&canRead(t)&&t.candidate.key===k)?.candidate;
    if(!topic)return;
    return dialog('历史依据',heading(esc(topic.source),prose(topic.body))+
      line('确认人',nameOf(topic.by))+line('记录时间',esc(topic.time))+
      line('依据等级',esc(topic.authority))+tip('此处保留历史任务的口径摘录与出处。'),spacer+action('close','返回'));
  }
  if(!['editTopic','retireTopic','undoTopic'].includes(kind)||me()!=='chen'||!owned(G('shop')))return;
  const m=G('shop').memory.find(m=>m.key===k);if(!m)return;
  const title=({editTopic:'编辑',retireTopic:'标废',undoTopic:'回滚'})[kind];
  return dialog(title+'项目记忆',heading(esc(m.title),prose(m.body)+topicSource(m))+
    (kind==='editTopic'?area('修订后的口径','topicText',m.body):kind==='undoTopic'?prose(m.history?.at(-1)?.body||m.body):tip('确认后将移出活跃项目目录，保留原文供回滚。')),
    confirmBar('commitTopic '+k+' '+kind,'确认'+title));
}
function changeTopic(k,kind){
  const g=G('shop'),m=g.memory.find(m=>m.key===k);
  if(!m||me()!=='chen'||!owned(g)||ui.sheet?.kind!==kind)return;
  if(D.tasks.some(t=>t.dev==='conflict'&&live(t)&&[t.priorTopic.key,t.candidate.key].includes(k)))return toast('请先处理该条目的记忆冲突');
  const body=val('topicText');
  if(kind==='editTopic'&&(!body||unsafeTopic(body)))return toast('请填写已移除凭据和隐私的内容');
  m.history??=[];
  if(kind==='undoTopic'){
    if(!m.history.length)return toast('没有可回滚的版本');
    Object.assign(m,m.history.pop());
  }else{
    m.history.push({body:m.body,status:m.status||'',authority:m.authority});
    if(kind==='editTopic'){m.body=body;m.authority='consensus'}else m.status='retired';
  }
  m.confirmedBy=me();m.time=now();g.manifest++;log(g,'已更新 '+m.title+' · v'+g.manifest,'项目记忆');done('项目记忆已更新');
}
