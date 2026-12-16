'use strict';
// A session is either a group or a task within one group. A person is never an address.
const storeKey='cimi.teams.workspace.v5';
function readSample(){try{return JSON.parse(localStorage.getItem(storeKey))||sample()}catch{return sample()}}
let D=readSample();
const privateRooms=()=>D.spaces?.[D.user]||[];
const G=(key=ui.g)=>D.groups.find(g=>g.id===key)||privateRooms().find(g=>g.id===key);
const projectAccess=r=>!r.project||r.members.includes(D.user)&&G(r.project)?.members.includes(D.user);
const visibleGroup=g=>g.enabled&&!g.archived&&projectAccess(g);
const T=(key=ui.t)=>D.tasks.find(t=>t.id===key);
const context=()=>T()||G();
const anyRoom=key=>G(key)||T(key);
const bot=k=>!!people[k]?.shape||people[k]?.shape===0;
const human=k=>!!people[k]?.photo||people[k]?.photo===0;
const me=()=>D.user;
const nameOf=k=>people[k]?.name||'待认领';
const canEdit=()=>me()!=='guest';
const live=t=>t&&!['done','cancel','closed'].includes(t.state);
const discussing=t=>t?.state==='pending';
const discussionOnly=t=>discussing(t)||t?.state==='closed';
const canStart=t=>discussing(t)&&t.owner===me()&&owned(t)&&canRead(t)&&!t.archived;
const version=t=>t.versions.at(-1);
const taskList=g=>D.tasks.filter(t=>t.team===g.id&&!t.archived);
const todos=t=>D.todos.filter(a=>a.tid===t.id&&!a.answer);
const mine=()=>D.todos.filter(a=>a.handler===me()&&!a.answer&&projectAccess(T(a.tid)));
const todo=k=>D.todos.find(a=>a.id===k);
const owned=r=>!!r&&r.members.includes(me())&&canEdit()&&projectAccess(r);
const actionable=t=>t.state==='active'&&owned(t);
const canReference=t=>!!t&&canRead(t)&&!t.archived&&(actionable(t)||discussing(t))&&owned(G(t.team));
const canRead=t=>!!t?.grant&&me()!=='guest'&&t.members.includes(me())&&projectAccess(t);
const need=(t,s)=>s.depends.filter(i=>t.steps[i]?.state!=='done');
const currentStage=t=>t.config.stages[t.stage];
const activeSteps=t=>t.steps.filter(s=>s.state!=='done');
const titleState={pending:'待启动',closed:'讨论已结束',active:'进行中',review:'待验收',waiting:'等待中',done:'已完成',paused:'已暂停',blocked:'已阻塞',pack:'待业务验收',deliver:'待交付',cancel:'已取消'};
const stateOf=t=>t.state==='active'&&t.revise?'返工中':titleState[t.state];
const docStates={testing:'验证中',submitted:'待验证',ready:'已提交',review:'待验收',returned:'已退回',verified:'验证通过',accepted:'协作已验收',draft:'工作文件'};
const qr=n=>n?'v'+n:'';
const stepState=(t,s)=>s.block|| (s.state==='done'?'已完成':s.handoff?'待交接':s.restricted&&!t.grant?'缺少授权':need(t,s).length?'等待依赖':t.state==='paused'?'已暂停':!live(t)?stateOf(t):s.state==='running'?'执行中':s.who?'待开始':'待认领');
function currentTip(t){
  if(discussing(t))return '先讨论 · 尚未派工，由'+nameOf(t.owner)+'决定是否执行';
  if(t.state==='closed')return '已结束讨论，保留会话记录';
  if(t.state==='paused')return '已暂停新调度，恢复时复核资源和依赖';
  if(t.fault==='denied')return '授权申请已退回，需要重新申请';
  if(t.fault==='members')return '当前阶段缺少可用成员，请核对参与者和授权';
  if(t.state==='cancel')return '已停止调度，工作记录保留';
  if(t.state==='done')return t.pack?'Pack 已完成业务验收':'全部验收通过';
  if(!t.grant)return '等待恢复任务授权';
  if(t.dev&&!t.fault)return devStatus(t);
  if(t.story&&t.grant&&!t.fault)return journeyTip(t);
  if(t.scenario&&!t.fault&&!t.revise)return scenarioTip(t);
  const a=todos(t)[0];
  if(a)return '等待'+nameOf(a.handler)+' · '+a.title;
  const v=version(t);
  if(t.revise&&t.id==='108')return '仅重做修复与独立回归，保留已确认的根因';
  if(t.state==='deliver')return '协作验收通过，等待提交 Pack';
  if(v?.state==='testing')return 'Probe 正在验证 v'+v.n;
  const s=activeSteps(t).filter(s=>!need(t,s).length);
  if(s.length)return s.slice(0,2).map(s=>(s.who?nameOf(s.who):'待认领')+' · '+s.name).join('，');
  return currentStage(t)&&t.stage<t.config.stages.length-1?'等待推进至下一阶段':v?'等待确认验收条件':'等待提交'+t.expected;
}
function save(){try{localStorage.setItem(storeKey,JSON.stringify(D));return true}catch{toast('本地存储不可用，当前操作仅在本页保留')}}
function log(r,body,kind='协作'){
  const e={time:now(),body,kind,by:me(),room:r.id};
  r.log.unshift(e);if(!r.personal)D.audit.unshift(e);
}
function post(r,from,body,props={}){
  const m=message(from,body,props);
  if(r.project){
    D.messageOrder=(D.messageOrder||0)+1;
    m.order=D.messageOrder;
    // 专项内的讨论和任务共用原始消息，项目大群只挂接标明来源的交接与回执。
    if(r.parent&&r.focus)m.devTask??=r.focus;
  }
  r.messages.push(m);return m;
}
function req(t,kind,title,handler=me(),v='',extra={}){
  const prior=todos(t).find(a=>a.kind===kind&&a.version===v&&a.step===extra.step);
  if(prior)return prior;
  const a=waiting(t,kind,title,handler,v,extra);
  D.todos.unshift(a);notifyUser(a);log(t,title+' · 交由'+nameOf(handler)+'处理','待办');return a;
}
function closed(a,answer){
  a.answer=answer;a.at=now();a.by=me();a.read=true;
  const t=T(a.tid);
  const text=nameOf(me())+' · '+a.title+' · '+answer;
  t.decisions.unshift({body:text,time:a.at,version:a.version,ref:a.id});
  log(t,text,'决定');
}
function publicCard(t,body,actor='cimi'){
  const g=G(t.team);
  const latest=g.messages.at(-1);
  if(latest?.cards?.includes(t.id)&&!body)return;
  post(g,actor,body||'任务状态已更新',{cards:[t.id]});
}
function appendSource(t,m,g){
  m.cards??=[];
  if(!m.cards.includes(t.id))m.cards.push(t.id);
  if(!t.sources.includes(m.id)){
    t.sources.push(m.id);
    post(t,'cimi',nameOf(m.from)+' · '+(m.body||'附件'),{source:m.id});
    log(t,'关联公共讨论中的消息 · '+nameOf(m.from),'来源');
  }
}
function createWork(g,params,source,extras=[]){
  const t=newTask(g,String(++D.serial),params.name,params);
  D.tasks.unshift(t);
  const m=source||post(g,me(),t.pack?'Cimi Pack 发起项目委托':'创建任务 · '+t.name);
  appendSource(t,m,g);
  extras.forEach(x=>appendSource(t,x,g));
  log(t,'已创建独立任务会话，团队 v'+t.ver+' · 编排 v'+t.config.rev,'创建');
  if(t.pack)D.packRequests[t.delegation]=t.id;
  // 任务已由团队受理。讨论和有预设分工的演示场景保持原样。
  if(t.state==='active'&&!t.steps.length)assignTeamWork(t);
  return t;
}
function activeGate(t){
  if(!actionable(t))return '请检查任务状态或当前身份';
  if(!t.grant)return '请先恢复本任务授权';
  if(t.fault||t.used>t.config.limit)return '请先处理运行异常或预算';
  if(activeSteps(t).length)return '尚有工作项待完成';
  if(todos(t).length)return '请先完成当前待办';
  return '';
}
function finishTask(t,state='done'){
  if(state==='cancel'&&t.scenario?.child&&live(T(t.scenario.child)))finishTask(T(t.scenario.child),'cancel');
  if(t.scenario?.kind==='takeover'){
    t.scope='临时执行权限已回收';G(t.team).enabled=false;
    log(t,'已解除本次执行授权，工作记录保留','权限');
  }
  if(t.story?.authorized){t.story.authorized=false;log(t,'已回收临时复核权限','权限')}
  if(t.dev){
    t.run=null;
    const g=G(t.team);
    if(state==='cancel'&&g.parent&&g.focus===t.id&&!taskList(g).some(other=>other!==t&&live(other))){
      g.archived=true;g.enabled=false;
      log(G(g.parent),'已取消并归档专项「'+g.name+'」','专项');
    }
  }
  t.state=state;t.subscriptions.forEach(s=>s.active=false);
  todos(t).forEach(a=>a.answer='任务已结束');
  for(const s of t.steps)delete s.handoff;
  log(t,'停止本任务订阅和新调度，工作区转为只读','控制');
}
function consume(t,member,body){
  if(!live(t)||discussing(t)||t.state==='paused'||!t.grant||t.fault)return false;
  if(t.used+320>t.config.limit){
    t.state='blocked';t.fault='budget';
    req(t,'budget','追加运行预算',t.owner);return false;
  }
  t.used+=320;t.turns++;log(t,nameOf(member)+' · '+body+' · Turn '+t.turns,'执行');return true;
}
function resolveTriggers(t,s){
  for(const sub of t.subscriptions.filter(x=>x.active&&x.name!=='修复版本提交')){
    if(sub.step!=null?sub.step!==s.id:activeSteps(t).some(x=>x.who!==sub.target))continue;
    if(consume(t,sub.target,'订阅命中 '+sub.name)){
      post(t,sub.target,'已收到「'+sub.name+'」通知。接下来我会'+sub.action+'。');
      sub.active=false;sub.fired=true;
      const next=t.steps.find(k=>k.who===sub.target&&k.state==='open'&&!need(t,k).length);
      if(next)next.state='running';
    }
  }
}
function completeWork(t,s,evidence){
  if(s.state==='done'||!actionable(t)||s.handoff||need(t,s).length||!s.who||(s.restricted&&!t.grant))return;
  if(s.test)return toast('请在交付物中验证对应修复版本');
  if(bot(s.who)&&t.grant&&!consume(t,s.who,s.name))return refresh();
  s.state='done';s.output=evidence;
  const f=artifact(s.name,1+Math.max(0,...t.files.filter(f=>f.name===s.name).map(f=>f.n)),s.who,evidence,{helpers:[...s.helpers]});
  t.files.unshift(f);post(t,s.who,'已完成「'+s.name+'」。'+evidence,{file:f.id});
  log(t,nameOf(s.who)+' 提交了 '+s.name+' v'+f.n,'提交');resolveTriggers(t,s);
  if(s.teamPlanned){
    let slots=t.config.parallel-t.steps.filter(z=>z.state==='running').length;
    for(const next of t.steps){
      if(slots<=0)break;
      if(next.teamPlanned&&next.state==='open'&&next.who&&!need(t,next).length){
        next.state='running';slots--;
        log(t,nameOf(next.who)+' 开始「'+next.name+'」','分工');
      }
    }
  }
  if(t.id==='042'&&t.steps.slice(0,2).every(x=>x.state==='done')&&!t.dispute){
    t.dispute='open';
    post(t,'cimi','两项核查对首要原因的判断不同，请指定一次交叉验证。',{dispute:true});
    log(t,'渠道数据与售后工单结论存在分歧，暂停自动讨论','分歧');
  }
}
function runCheck(t,v,source){
  let record=t.checks.find(x=>x.n===v.n);
  if(record){
    if(!record.sources.includes(source)){record.sources.push(source);log(t,source+' 已并入 v'+v.n+' 的独立验证，无重复执行','去重')}
    return record;
  }
  if(!consume(t,'probe','独立验证 v'+v.n))return;
  record={n:v.n,sources:[source],status:'running'};t.checks.push(record);v.state='testing';
  const s=t.steps.find(s=>s.test);if(s)s.state='running';
  post(t,'probe','开始独立验证 v'+v.n+'。本次结果只适用于这一版。');
  return record;
}
function returnCheck(t,n){
  const v=t.versions.find(x=>x.n===n),record=t.checks.find(x=>x.n===n);
  if(!actionable(t)||!record||record.status!=='running'||!t.grant)return;
  record.status='verified';record.time=now();v.state='verified';
  record.evidence='独立回归 32 / 32 通过 · '+(n===2?'常规流量 P95 为 860 ms':'峰值流量 P95 为 920 ms');
  if(v===version(t)){
    const s=t.steps.find(w=>w.test);if(s){s.state='done';s.output=record.evidence}
  }
  log(t,'Probe 回传 v'+n+' 报告'+(v===version(t)?'':'，仅记入历史版本'),'验证');
  post(t,'probe','v'+n+' 验证结果已回传。'+record.evidence+'。',{version:n});
}
function publish(t,body){
  const dev=t.id==='108',n=(version(t)?.n||0)+1;
  const author=dev?'nova':t.steps.at(-1)?.who||me();
  const v=artifact(t.expected,n,author,body,{input:dev?'需求 v2':'任务要求 v'+(t.revision||1),state:dev?'submitted':'ready',round:t.round||0});
  t.versions.push(v);
  if(dev){
    const s=t.steps[1];s.state='done';s.output=body;
    const test=t.steps.find(s=>s.test);test.state='open';test.output='';
    if(t.subscriptions.some(x=>x.active&&x.name==='修复版本提交'))runCheck(t,v,'提交事件');
  }
  log(t,'发布 '+v.name+' v'+n+' · '+v.input,'产物');
  post(t,author,'已提交'+v.name+' v'+n+'。',{version:n});
}
function submitReview(t){
  const v=version(t);
  if(activeGate(t))return toast(activeGate(t));
  if(!v||!['verified','ready'].includes(v.state)||t.revise)return toast('须先补齐本轮产物和独立验证');
  if(t.id==='108'&&v.n<3)return toast('验收条件已变更，请补交 v3 并独立验证');
  if(t.dispute&&t.dispute!=='settled')return toast('仍有分歧待定向验证或裁决');
  if(t.stage<t.config.stages.length-1)return toast('请先完成阶段确认');
  v.state='review';t.state='review';req(t,'review','验收'+v.name,t.reviewer,v.n);
  publicCard(t,'协作产物已提交，等待'+nameOf(t.reviewer)+'验收。');
}
function sendToPack(t){
  if(t.state!=='deliver'||!t.pack||!owned(t))return;
  const n=version(t).n,label='D'+(t.deliveries.length+1);
  t.deliveries.push({id:label,n,delegation:t.delegation,time:now(),state:'待业务验收'});
  t.state='pack';req(t,'pack','业务验收 · '+label,t.owner,n,{delivery:label});
  publicCard(t,'交付 '+label+' 已提交到 Cimi Pack。');
}
function rework(t,reason,pack){
  const v=version(t), dev=t.id==='108';
  if(pack){
    const d=t.deliveries.at(-1);d.state='已退回';d.reason=reason;
    t.round=(t.round||0)+1;t.delegation='DL-'+t.id+'-R'+t.round;
    D.packRequests[t.delegation]=t.id;
  }else v.state='returned';
  t.state='active';t.revise=true;t.reason=reason;
  if(dev){
    t.steps[1].state='running';t.steps[2].state='open';t.stage=1;
    t.subscriptions.filter(x=>x.name==='修复版本提交').forEach(s=>s.active=true);
  }else t.steps.push(work('返工 · '+reason.slice(0,35),t.steps.at(-1)?.who||t.owner,'running'));
  post(t,'cimi','v'+v.n+' 退回。'+reason+'。'+(dev?'保留联合定位证据，重新提交修复和独立验证。':'补齐返工项后提交新版本。'));
  publicCard(t,'交付需修改，原有版本和决定已保留。');
}
