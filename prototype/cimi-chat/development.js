'use strict';

// 个人房间在同一工作区内按身份保存，不出现在团队目录、服务、跨团队检索和审计里。
const lenses={lin:'PM',zhou:'Dev',chen:'PMO'};
const personalKey=kind=>kind+'-'+me();
function ensurePersonalRooms(){
  D.spaces??={};
  if(D.spaces[me()]){
    for(const g of privateRooms()){
      if(g.run?.kind==='council')g.councils[g.councils.length-1]=g.run;
    }
    return;
  }
  D.spaces[me()]=[
    ['assistant','Cimi 主助手','Sparkles',['assistant'],'Smart','想先了解哪件事？我可以整理你离开后的进展，或陪你推演一个新需求。'],
    ['product','产品推演 Bot','Lightbulb',['echo'],'Smart','把设想发给我，我们一起核对目标、取舍和验收标准。'],
    ['council','架构评审小队','Layers',['atlas','sec','perf'],'Council','我负责架构取舍，SecBot 看并发安全，PerfBot 评估延迟。我们会先独立审阅，再一起归纳风险。']
  ].map(([kind,name,icon,bots,mode,hello])=>{
    const r=group(personalKey(kind),name,icon,[me(),...bots],'free',bots[0]);
    r.personal=kind;r.pack=false;r.config.mode=mode;
    r.roles={atlas:'架构评审',echo:'产品推演'};
    post(r,bots[0],hello,{time:'08:45'});
    return r;
  });
}
function addPartner(){
  const key=val('partnerBot');
  if(!canEdit()||!catalog.includes(key)||!bot(key)||people[key].locked)return toast('当前 Bot 不可用');
  let room=privateRooms().find(r=>r.personal==='partner'&&r.config.lead===key);
  if(!room){
    room=group(personalKey('partner-'+key),nameOf(key),'Sparkles',[me(),key],'free',key);
    room.personal='partner';room.config.mode='Smart';room.pack=false;
    post(room,key,'我负责'+people[key].role+'。这里的消息仅你可见。');
    privateRooms().push(room);
  }
  if(val('partnerName'))room.name=val('partnerName');
  room.hidden=false;save();goRoom(room.id);
}
function ensureProject(){
  ensurePersonalRooms();
  if(G('shop'))return seedDevelopment();
  const g=group('shop','电商交易平台','Boxes',['lin','zhou','chen','echo','atlas','nova','probe']);
  g.project='shop';g.config.mode='Smart';g.roles={atlas:'交易架构',echo:'产品与共识'};
  g.description='订单、优惠与结算服务的产品和研发协作。';
  g.resources=[
    {id:'trade-core',type:'代码库',name:'trade-core',version:'main · a28e6f1',source:'电商交易平台 / trade-core',body:'交易核心服务，包含订单导出、优惠计算和结算流水。'},
    {id:'trade-api',type:'文档',name:'交易接口文档',version:'v3.2',source:'电商交易平台 / API',body:'订单 CSV 兼容约定、售后枚举和异步对账快照。'}
  ];
  D.library.push(...copy(g.resources));
  D.groups.unshift(g);seedDevelopment();
}

// 演示使用统一的 group / newTask / waiting / artifact 结构。晨间留待确认的是预研范围，
// 实施专项只在私下推演结果被明确分享、派生时创建。
const devExamples={
  quick:'@Nova 订单导出 CSV 接口帮我加一个「退款原因」字段，沿用售后表标准枚举，今天上线。',
  coupon:'大促期间想放开满减券和品类券叠加，但担心资损，帮我算几种封顶方案并对比利弊。',
  ceiling:'把 50%、60% 和 70% 三档放在一起，按原价 200 元试算。',
  settle:'就用 60% 这一档，整理成可以和团队讨论的建议。',
  atlas:'@Atlas 核对一下现有结算服务的限制。',
  council:'我们要把订单状态机改成事件溯源，帮我从架构复杂度、并发安全和 P99 延迟三个角度泼冷水。',
  interrupt:'补充前提：读写比 20:1，且不能引入新的中间件。',
  empty:'顺便检查一下空值时 CSV 别输出 null 字符串。',
  risk:'每个工作日早上 9 点，如果昨晚有 CI 失败或者有超过 24 小时没合并的 PR，帮我整理一份风险晨报发到电商交易平台群；没变化就跳过。'
};
const couponRule='满减券与品类券允许叠加，合计优惠不超过原价的 60%，不含运费券。';
const snapshotRule='修改 PricingPipeline 必须同步更新异步对账快照版本。';
const orderDiff=[
  ['export_service.go','- row = append(row, order.Status)','+ reason := aftersale.Label(order.RefundReason)','+ row = append(row, order.Status, reason)'],
  ['export_service_test.go','+ assert.Equal(t, "缺货", row[8])','+ assert.Equal(t, "", emptyRow[8])']
];
const stackDiff=[
  ['pricing_pipeline.go','- return applySingle(order, coupons)','+ total := stack(order, eligible(coupons))','+ return min(total, order.Price * 60 / 100)'],
  ['reconcile_snapshot.go','- const Version = 2','+ const Version = 3','+ lock.ByOrder(order.ID)'],
  ['pricing_pipeline_test.go','+ testConcurrentSettlement(t)','+ testLegacyOrders(t)']
];
function devTask(g,dev,name,props={}){
  const key=String(++D.serial);
  const t=newTask(g,key,name,{project:g.project,dev,phase:'working',...props});
  t.config.mode=['range','coupon','conflict'].includes(dev)?'Smart':'BuildReview';t.config.stages=[];
  D.tasks.unshift(t);return t;
}
function specialist(key,name,owner,watch){
  const project=G('shop');
  const g=group(key,name,'Layers',[...project.members]);
  Object.assign(g,{parent:project.id,project:project.id,owner,watch,temp:true,pack:false,
    resources:copy(project.resources),roles:copy(project.roles),description:'专项 Team · '+nameOf(owner)+' 负责'});
  g.config.mode='Smart';
  D.groups.push(g);
  return g;
}
function seedDevelopment(){
  const project=G('shop');
  if(project.seeded)return;
  project.seeded=true;
  D.routines??=[{id:'daily',owner:'chen',enabled:true,title:'交易日报',at:'17:30',days:'工作日',condition:'汇总日内订单与售后趋势',by:'echo'}];
  project.manifest=3;
  project.memory=[
    {key:'single',title:'结算链路单券互斥',body:'同一笔订单只能使用一张优惠券。',source:'T-162 · 结算引擎一期',by:'zhou',time:'06-16',authority:'verified'},
    {key:'enum',title:'售后字段枚举',body:'导出字段复用售后表标准枚举，未发生退款时使用空串。',source:'T-231 · 售后数据规范',by:'lin',time:'11-28',authority:'consensus'},
    {key:'refund',title:'退款对账时点',body:'按退款申请日归集。',source:'T-220 · 售后对账一期',by:'chen',time:'10-11',authority:'consensus'}
  ];
  const quick=devTask(project,'quick','订单导出加字段',{phase:'review',state:'review',due:dateStr(),
    goal:'订单明细 CSV 增加支付渠道列，保留原字段顺序。',criteria:'旧模板兼容，空渠道输出空串。',expected:'订单导出 · 支付渠道',
    steps:[work('补充支付渠道','nova','done'),work('旧模板兼容回归','probe','done',[0])]});
  const quickSource=post(project,'lin','@Nova 昨晚提到的支付渠道，也加到订单明细最后一列。',{time:'昨天',cards:[quick.id]});
  quick.sources=[quickSource.id];
  const diff=[['export_service.go','- row = append(row, order.Status)','+ row = append(row, order.Status, channel)'],['export_service_test.go','+ assert.Equal(t, "微信支付", row[7])']];
  addDiff(quick,diff,'12 / 12 通过 · 旧模板、空渠道、列顺序');
  post(quick,'nova','订单明细末尾已追加「支付渠道」，旧列位置保持不变。',{time:'07:53',process:['读取订单明细字段','修改 2 个文件','通过单元测试'],handoff:['probe','completed','独立回归']});
  post(quick,'probe','旧模板可以继续导入。未填写渠道的订单输出空串，12 项回归全部通过。',{time:'08:04',process:['读取旧模板','比对 12 条渠道样本']});
  quick.log=[{kind:'交接',time:'07:53',body:'Nova → Probe · 支付渠道独立回归'},{kind:'验证',time:'08:04',body:version(quick).tests}].reverse();
  const range=specialist('range','优惠券叠加重构 · 预研','lin',['lin','chen']);
  const scope=devTask(range,'range','优惠券叠加重构',{phase:'consensus',state:'waiting',goal:'确定第一批灰度范围',criteria:'自营订单先行，排除跨境与第三方店铺。'});
  range.focus=scope.id;
  post(range,'zhou','跨境结算还依赖两套汇率快照，建议先在自营订单验证。',{time:'08:10'});
  post(range,'chen','首批灰度控制在自营订单的 5%，待回归稳定再扩量。',{time:'08:16'});
  post(range,'echo','预研结论已经整理好。灰度范围确定后，再由产品和研发对齐具体叠加口径。',{time:'08:20',process:['核对结算范围','整理 2 条项目意见']});
  const pay=specialist('payguard','支付回调幂等','zhou',['zhou','chen']);
  const lock=devTask(pay,'implementation','补齐支付回调幂等锁',{owner:'zhou',reviewer:'zhou',risk:'依赖支付沙箱，联调可能延期 1 天',due:dateStr(),
    steps:[work('接入回调互斥锁','zhou','running'),work('并发回放','probe','open',[0])]});
  pay.focus=lock.id;
  const bill=devTask(project,'implementation','补齐账单游标分页',{owner:'zhou',reviewer:'zhou',steps:[work('分页边界处理','zhou','running')]});
  for(const t of [lock,bill])post(t,'nova',t.risk||'接口已预留 nextCursor。请补齐最后一页和空账单的处理。',{time:'08:15'});
  const review=devTask(project,'pr','PR #482 · 退款回调去重',{owner:'zhou',reviewer:'zhou',phase:'review',state:'review',expected:'退款回调去重',steps:[work('去重与回放','nova','done')]});
  addDiff(review,[['refund_callback.go','- return consume(event)','+ if seen(event.ID) { return nil }','+ return consumeOnce(event)']],'18 / 18 通过 · 重复通知与乱序回放');
  post(review,'probe','退款回调的重复和乱序回放已通过，等待周航审阅。',{time:'08:17',process:['读取 PR #482','回放 18 组事件']});
  const conflict=createConflict('refund',{key:'posted',title:'退款对账时点',body:'按退款入账日归集，跨日退款以账务流水为准。',source:'T-296 · 财务日切调整',by:'lin',time:'12-15',authority:'consensus'});
  D.todos.unshift(waiting(quick,'merge','验收订单导出加字段','lin',1),waiting(scope,'consent','确认优惠券灰度范围','lin'),
    waiting(lock,'implementation',lock.name,'zhou'),waiting(bill,'implementation',bill.name,'zhou'),waiting(review,'merge','审阅 PR #482','zhou',1),
    waiting(conflict,'resolve','确认退款对账时点','chen'));
  post(project,'chen','今天先过订单导出，再对齐大促优惠券的适用范围。',{time:'08:35'});
  post(project,'zhou','昨晚的订单导出已回归。我在处理支付回调，优惠券的结算限制可以请 @Atlas 一起核对。',{time:'08:37'});
}
function addDiff(t,diff,tests,author='nova'){
  const v=artifact(t.expected,t.versions.length+1,author,tests+'\n\n'+diff.map(lines=>lines.join('\n')).join('\n\n'),{diff,tests,state:'review'});
  t.versions.push(v);return v;
}
function createConflict(oldKey,next){
  const g=G('shop'),old=g.memory.find(m=>m.key===oldKey);
  const t=devTask(g,'conflict',old.title+' · 口径冲突',{owner:'chen',reviewer:'chen',state:'waiting',phase:'resolve',priorTopic:copy(old),candidate:copy(next)});
  post(t,'echo','发现两条口径不一致的项目记忆。原规则仍在生效，请陈明核对来源后决定。',{process:['比对项目记忆目录','定位新旧口径与证据']});
  return t;
}

function focusedWork(r){
  if(r?.team)return r.dev?r:null;
  const t=r?.focus&&T(r.focus);
  return t&&(r.parent||live(t))?t:null;
}
const canProgress=t=>live(t)&&canRead(t)&&!t.fault&&t.state!=='paused'&&!t.archived;
function runHost(r){
  if(!r)return null;
  const host=r.team||r.personal?r:focusedWork(r);
  return host?.run&&(host.team?canProgress(host):owned(host))?host:null;
}
function roomMessages(r){
  if(!r.dev)return r.messages;
  if(!canRead(r))return [];
  const linked=G(r.team).messages.filter(m=>m.devTask===r.id||m.cards?.includes(r.id)||m.consensus===r.id||r.sources.includes(m.id));
  return [...linked,...r.messages].sort((a,b)=>(a.order||0)-(b.order||0));
}
const findMessage=(r,key)=>key&&roomMessages(r).find(m=>m.id===key);

const roomFor=t=>G(t.team).focus===t.id?G(t.team):t;
function devRoute(r,text){
  if(!text.trim()||ui.route&&ui.route!=='auto')return;
  const t=focusedWork(r);
  if(t&&(!canProgress(t)||t.phase==='stopped'))return {type:'discussion',hint:'仅记录讨论'};
  if(r.id==='shop'&&!t&&/先不|暂不|不执行|只讨论|不要执行|先别改/.test(text)&&/退款原因|售后原因/.test(text))return {type:'discussion',hint:'仅记录讨论'};
  if(runHost(r)?.run.kind==='dream')return {type:'discussion',hint:'结项整理中'};
  if(runHost(r))return {type:'steer',hint:'补充到当前工作'};
  if(inProject()&&isRoutineRequest(text))return {type:'routine',hint:'生成例行规则草稿'};
  if(r.personal)return {type:r.personal==='council'?'council':'personal',hint:'仅自己可见'};
  if(r.id==='shop'&&!t&&/@Nova|帮我|请|加一个|增加|新增/i.test(text)&&/CSV|订单导出|退款原因/i.test(text)&&/退款原因|售后原因/.test(text)&&!/不要|先别|不用|不必|别改|先讨论|不执行|暂不|只讨论/.test(text)){
    if(!['nova','probe'].every(k=>r.members.includes(k))||me()!=='zhou'&&!r.members.includes('lin'))return {type:'missingRole',hint:'需确认团队成员'};
    return {type:'quick',hint:'直接实现并独立回归'};
  }
  if(t?.dev==='coupon'&&t.phase==='discussion'&&!/先不|暂不|不要|先别|别急/.test(text)&&/收敛|就按|定下来|开干|达成共识/.test(text))return {type:'agree',hint:'整理共识草稿'};
  if(t?.dev==='coupon'&&t.phase==='discussion'&&/@Atlas/i.test(text))return {type:'atlas',hint:'请 Atlas 核对结算约束'};
  if(t?.dev||r.parent||r.id==='shop'&&!/@|T-?\d+|交办|请|查清|帮我|创建任务/i.test(text))return {type:'discussion',hint:'仅记录讨论'};
}
function devReply(r,m,route){
  const t=focusedWork(r);
  switch(route.type){
    case 'personal':respondPrivately(r,m);break;
    case 'routine':draftRoutine(r,m.body);break;
    case 'quick':startQuick(r,m);break;
    case 'missingRole':post(r,'cimi','暂未派工，请先在团队设置核对 Nova、Probe 和验收人的授权。');break;
    case 'council':startCouncil(r,m);break;
    case 'steer':steerRun(r,m,route.immediate);break;
    case 'agree':collectConsensus(t);break;
    case 'atlas':checkPricing(t);break;
    case 'discussion':break;
    default:return false;
  }
  return true;
}
function nextExample(key){
  if(!inProject()&&key!=='council')return toast('请先切换到电商交易平台的成员身份');
  const target=({quick:'shop',coupon:personalKey('assistant'),council:personalKey('council'),risk:personalKey('assistant')})[key];
  if(target&&(ui.page!=='chat'||context().id!==target)&&!(key==='coupon'&&ui.page==='chat'&&context().personal==='product'))goRoom(target);
  if(!el('draft'))return toast('请先处理当前决定');
  if(target&&runHost(context()))return toast('当前仍在运行，可以在这里补充或收口');
  const previous=el('draft').value.trim();
  if(previous&&previous!==devExamples[key])return toast('已保留你的草稿，请先发送或清空');
  el('draft').value=devExamples[key];updateDraft();el('draft').focus();
}
function respondPrivately(r,m){
  const k=r.config.lead;
  if(/简报|进度|离开|待办|工作安排/.test(m.body)){
    post(r,k,briefText(),{brief:true,process:['核对我的待办','汇总项目变化']});return;
  }
  if(inProject()&&(/券|大促|封顶|叠加|资损/.test(m.body)||r.round&&/档|方案|测算|原价|60%|整理|继续/.test(m.body))){
    const round=r.round=(r.round||0)+1;
    const answers=['建议把两张券的合计优惠封顶在原价的 60%。以 200 元订单为例，最多优惠 120 元，商品实付至少 80 元。\n50% 更保守，70% 能提高用券率，但每单最多多让利 20 元。建议先在自营订单灰度。',
      '原价 200 元、合计券额 150 元时，三档的实付下限分别是 100、80、60 元。选 60% 能比最宽松的一档少让利 20 元。运费单独结算。',
      '建议满减券和品类券允许叠加，商品合计优惠封顶 60%。统一在结算末端校验，排除运费券，先用存量订单做回归。'];
    post(r,k,answers[Math.min(round,3)-1],{process:['按原价 200 元建立测算样本','比较三档优惠上限'],proposal:'coupon',next:round===1?'ceiling':round===2?'settle':''});
  }else post(r,k,'这条想法会留在你的私人会话里。可以继续补充目标、约束和准备交付的结果。',{privateNote:true});
}
function sendProposal(r,mid){
  const m=r.messages.find(m=>m.id===mid),g=G('shop');
  if(!r.personal||!owned(r)||!m?.proposal||!owned(g)||g.archived||!g.enabled)return toast('当前没有分享权限');
  if(m.sent)return goRoom(g.id,m.sent);
  // 仅转交结构化结论与依据，避免复制发起人原始消息、试错过程或附件。
  const council=m.proposal==='council';
  const shared=post(g,me(),council?m.summary:'大促优惠券叠加提案\n'+couponRule+'原价 200 元的订单最多优惠 120 元，较 70% 档少让利 20 元。',{shared:m.proposal});
  m.sent=shared.id;log(g,council?'收到订单状态机评审结论':'收到优惠券叠加提案及三档测算摘要','提案');
  if(!council){
    post(g,'zhou','需要改结算和异步对账，建议单独拉一个实施专项。');
    post(g,'chen','由林越负责，周航把关技术。把讨论和交付留在专项里。',{derive:shared.id});
  }
  save();goRoom(g.id);
}
function deriveSpecialist(mid){
  const parent=G('shop'),m=parent.messages.find(m=>m.id===mid&&m.shared==='coupon');
  if(!m||!owned(parent)||!parent.enabled||parent.archived)return;
  if(m.child)return goRoom(m.child);
  const existing=D.groups.find(g=>g.parent===parent.id&&g.coupon&&!g.archived);
  if(existing){m.child=existing.id;save();return goRoom(existing.id)}
  if(!['lin','zhou','chen','atlas','nova','probe','echo'].every(k=>parent.members.includes(k)))return toast('请先在团队设置核对本次实施的负责人和协作者');
  const g=specialist('coupon-'+id(),'优惠券叠加重构','lin',[...Object.keys(lenses)]);
  g.coupon=true;m.child=g.id;g.origin=m.id;
  const t=devTask(g,'coupon','优惠券叠加重构',{phase:'discussion',goal:'大促满减券和品类券允许叠加',criteria:'封顶 60%，运费券独立，旧订单兼容，并发重复结算不多扣。',expected:'叠加结算与回归证据'});
  g.focus=t.id;
  const source=post(g,'lin','先确认自营大促的结算范围。商品优惠最多抵原价的 60%，大家看能否落地？',{origin:m.id});
  t.sources.push(source.id);
  post(g,'zhou','优惠顺序一变，旧订单回放的金额也可能变。要保留历史版本。');
  post(g,'chen','风控按商品原价核对，运费券不能算进封顶。');
  post(g,'lin','同意。验收加上并发重复结算，确保金额只扣一次。');
  post(g,'zhou','我来负责技术实现。先核对现有引擎能否支持二次校验。');
  log(g,'仅引用源提案与只读 S1 目录 v'+parent.manifest+' · 林越负责','派生专项');
  log(parent,'派生专项「'+g.name+'」· 林越负责','专项');
  save();goRoom(g.id);
}
function checkPricing(t){
  if(!t||t.checked||!canProgress(t))return;
  t.checked=true;
  post(roomFor(t),'atlas','现有折扣引擎只校验一次。需要修改 PricingPipeline，在合并券额后增加二次封顶校验，并沿用老订单的快照版本。',{process:['读取项目记忆 · 结算链路单券互斥','核对 trade-core / PricingPipeline']});
  log(t,'Atlas 核对 PricingPipeline 二次封顶限制','依据');
}
function collectConsensus(t){
  if(!t||t.phase!=='discussion'||!canProgress(t))return;
  checkPricing(t);
  t.phase='consensus';t.state='waiting';
  post(roomFor(t),'echo','共识已整理，请'+nameOf(t.owner)+'确认目标、边界和验收标准。',{process:['提炼范围与争议项','引用架构核查结果'],consensus:t.id});
  req(t,'consent','确认优惠券叠加共识',t.owner);
}
function dispatchCoupon(t){
  const g=G(t.team);
  const card=g.messages.findLast(m=>m.consensus===t.id);
  t.frozen={by:me(),at:now(),message:card?.id,goal:t.goal,criteria:t.criteria,reviewer:t.reviewer,rule:couponRule,
    evidence:'三档测算 · Atlas 对 PricingPipeline 的核查',note:t.revisionNote||''};
  t.config.mode='BuildReview';
  t.steps=[work('数据模型与叠加结算','nova','done'),work('并发锁与老订单兼容','zhou','running',[0]),work('独立回归','probe','open',[1])];
  t.phase='blocked';t.state='active';t.risk='并发锁与存量订单的快照版本不一致';t.branch='feat/coupon-stacking';
  post(g,'echo','已冻结共识，按 BuildReview 派发给 Nova。',{handoff:['nova','completed','实现叠加结算与回归']});
  post(g,'nova','数据模型和二次封顶已完成。并发回放时，旧订单与新版对账快照不一致，需要周航接管。',{process:['读取共识与项目目录','修改折扣模型和结算逻辑','定位旧订单快照版本差异'],handoff:['zhou','waiting','并发锁与旧订单兼容'],cards:[t.id]});
  log(t,'共识已冻结 · Echo → Nova · BuildReview','派发');
  log(t,'Nova 完成 80% · 等待周航接管 '+t.branch,'交接');
  req(t,'handover','接管优惠券叠加结算','zhou');
}
function startQuick(g,m){
  const t=devTask(g,'quick','订单导出加字段',{owner:me(),reviewer:me()==='zhou'?'zhou':'lin',goal:m.body,expected:'订单导出 · 退款原因',due:dateStr(),sources:[m.id],
    criteria:'复用售后枚举，保持旧列顺序，退款原因为空时不输出 null。',steps:[work('追加退款原因字段','nova','done'),work('边界与兼容回归','probe','running',[0])]});
  g.focus=t.id;
  t.run={kind:'quick',until:Date.now()+30000};
  log(t,'Nova → Probe · 独立回归测试与边界检查','交接');
  post(g,'nova','CSV 末尾已追加「退款原因」，复用售后表标准枚举。老模板的列序保持不变。',{devTask:t.id,process:['读取 export_service.go','核对项目记忆 · 售后字段枚举','修改 2 个文件','单元测试通过'],handoff:['probe','completed','独立回归测试与边界检查'],cards:[t.id]});
}
function finishQuick(t){
  t.run=null;t.steps.forEach(s=>s.state='done');t.phase='review';t.state='review';
  const v=addDiff(t,orderDiff,'16 / 16 通过 · 空值、枚举与旧模板');
  post(roomFor(t),'probe','空值已输出为空串，不会出现 “null”。退款原因枚举和历史模板回归全部通过。',{devTask:t.id,process:['断言空值输出为空串','回归 16 个导出用例'],showDiff:t.id});
  log(t,'Probe · '+v.tests,'独立验证');req(t,'merge','验收退款原因字段',t.reviewer,v.n);
  if(ui.page==='chat'&&focusedWork(context())===t&&innerWidth>=1160){ui.sideTab='summary';ui.panel=true}
}

const councilSubjects={atlas:'架构复杂度',sec:'并发安全',perf:'P99 延迟'};
function startCouncil(g,m){
  const round={kind:'council',source:m.id,branches:Object.keys(councilSubjects).map(who=>({who,state:'running'})),until:Date.now()+45000};
  g.councils??=[];g.councils.push(round);g.run=round;
  log(g,'Atlas、SecBot、PerfBot 独立会诊','并发');
  if(innerWidth>=1160){ui.panel=true;ui.sideTab='log'}
}
function finishCouncil(g,reason){
  const run=g.run,limited=run.steer&&/20\s*[:：]\s*1|中间件/.test(run.steer);
  run.branches.forEach(b=>{if(b.state==='running')b.state=reason==='stop'?'stopped':'done'});
  g.councils[g.councils.length-1]=run;g.run=null;
  if(reason==='stop'){log(g,'会诊已停止，保留已收集的记录','停止');post(g,'atlas','已停止本次会诊。');return}
  const risks={atlas:'事件版本演进与历史重放会放大维护成本。先在退款链路试点。',sec:'同一订单并发写入会重复扣减。按订单版本做乐观锁和幂等校验。',perf:limited?'读写比 20:1，全量回放会拉高 P99。沿用现有数据库，定期物化快照。':'高频查询逐次回放会抬高 P99。保留读模型，压测快照间隔。'};
  const matrix=run.branches.filter(b=>b.state==='done').map(b=>[b.who,councilSubjects[b.who],risks[b.who]]);
  const body='暂不全量迁移。'+(limited?'在读写比 20:1、不能新增中间件的条件下，':'')+'先给退款状态变更加一份只追加的事件日志，保留原状态表。双写核对一周，再按 P99 和账实差异决定是否扩大范围。';
  post(g,'atlas',body,{matrix,proposal:'council',process:[...matrix.map(([who,topic])=>nameOf(who)+' · '+topic+'独立审阅'),'Atlas 汇总风险与建议'],
    summary:'订单状态机 · 架构评审建议\n'+body+'\n'+matrix.map(([,topic,risk])=>topic+' · '+risk).join('\n')});
  log(g,(reason==='wrap'?'到此收口 · ':'')+'Atlas 汇总 '+matrix.length+' 路独立意见','会诊结论');
}
function completeRun(host,reason='auto'){
  if(!host?.run||host.team&&!canProgress(host))return;
  if(host.run.kind==='council'){
    const next=host.run.branches.find(b=>b.state==='running');
    if(reason==='skip'&&host.run.branches.filter(b=>b.state==='running').length>1){
      next.state='skipped';log(host,'跳过 '+nameOf(next.who)+' · '+councilSubjects[next.who],'控制');return;
    }
    return finishCouncil(host,reason);
  }
  if(reason==='stop'){
    host.run=null;host.phase='stopped';host.steps.at(-1).state='open';
    log(host,'已停止自动审阅，可重新发起','停止');return;
  }
  if(host.run.kind==='dream')return preparePromotion(host);
  if(reason==='skip')log(host,'跳过等待，读取已有测试结果','控制');
  finishQuick(host);
}
function steerRun(r,m,immediate=false){
  const host=runHost(r);if(!host)return;
  const run=host.run;
  m.steer=immediate?'immediate':'checkpoint';
  run.steer=(run.steer||'')+' '+m.body;
  if(host.team)m.devTask=host.id;
  log(host,(immediate?'立即插话':'温和补充')+' · '+m.body,'插话');
  if(run.kind==='quick'){
    post(r,'probe',/null|空值|空串/i.test(m.body)?'收到，已把空值断言加入回归。':'收到，我会在本轮回归中核对这条补充。',{devTask:host.id});
    run.until=Date.now()+2300;
  }else{
    const n=run.branches.filter(b=>b.state==='running').length;
    post(r,'atlas',(immediate?'已立即同步至 ':'会在下一个检查点同步至 ')+n+' 路审阅，汇总时会考虑这条约束。');
    run.until=Math.max(run.until,Date.now()+6000);
  }
}
// 仅推进离线演示。保留正在输入的草稿、消息选区和已打开的操作抽屉。
setInterval(()=>{
  if(ui.sheet||ui.pop||ui.attachments.length||ui.reply||el('feedbackBox')||ui.page!=='chat'||document.hidden||window.getSelection()?.toString()||el('draft')?.value.trim())return;
  const host=runHost(context());
  if(!host||Date.now()<host.run.until||host.team&&!canProgress(host))return;
  const feed=$('.feed'),nearEnd=feed&&feed.scrollHeight-feed.clientHeight-feed.scrollTop<64;
  completeRun(host);refresh(nearEnd);
},550);

function buildSheet(kind,k){
  if(kind!=='buildOpen')return;
  const t=T(k);
  if(!t?.dev||!canRead(t))return;
  const coupon=t.dev==='coupon',local=t.phase==='local',v=version(t),review=t.phase==='review';
  const can=me()==='zhou'&&canProgress(t)&&['working','local','blocked','review'].includes(t.phase);
  const branch=t.branch||'trade/'+t.id;
  return dialog('Cimi Build · 模拟本地接管',summary(t)+line('工作树','<code>trade-core / '+esc(branch)+'</code>')+
    line('项目记忆','S1 只读目录 v'+G('shop').manifest)+
    (coupon?line('已冻结共识',esc(t.frozen.rule))+line('已有改动','Nova · 数据模型、二次封顶 · 80%'):'')+
    (review&&v?diffPreview(t):local?heading('本地验证完成',prose(coupon?'已修订并发互斥与历史快照，保留 v2 订单兼容分支。':'已补齐相关边界测试。')+tip(coupon?'全量测试 128 / 128 通过':'全量测试 24 / 24 通过'))+
      (coupon?box('experience','include','<span><b>附带 1 条代码避坑经验</b><small>memory-v2 · '+esc(snapshotRule)+'</small></span>',t.includeTip!==false):''):
      heading('待处理',prose(t.risk||t.name))),
    !can?link('task '+t.id,'返回任务'):review?spacer+prime('reviewCloud '+t.id,'回到云端审阅'):local?
    spacer+prime('returnCloud '+k,'回交云端专项 Team','Cloud'):spacer+prime('takeLocal '+k,'在 Cimi Build 中接管','Laptop'),true);
}
function buildAction(cmd,k){
  const t=T(k);
  if(!t?.dev||!canProgress(t)||!owned(t))return toast('任务已变化，请检查状态或权限');
  if(me()!=='zhou')return toast('需要由技术负责人周航接管');
  if(cmd==='buildOpen')return openSheet(cmd,k);
  if(cmd==='reviewCloud')return openDev(t,true);
  if(cmd==='takeLocal'&&['working','blocked'].includes(t.phase)){
    t.phase='local';log(t,'周航接管 · 分支、共识与项目目录已带入本地','Cimi Build');return refresh();
  }
  if(cmd==='returnCloud'&&t.phase==='local'){
    const coupon=t.dev==='coupon',r=roomFor(t);
    t.includeTip=coupon&&checked('experience').includes('include');
    t.steps.forEach(s=>s.state='done');t.state='review';t.phase='review';t.risk='';
    const a=todos(t).find(a=>['implementation','handover'].includes(a.kind));
    if(a)closed(a,'回交云端');
    const diff=coupon?stackDiff:[[t.team==='payguard'?'callback.go':'bill.go',t.team==='payguard'?'+ return lock.Once(event.ID)':'+ if !hasNext { cursor = "" }']];
    if(!coupon)t.expected=t.name;
    const v=addDiff(t,diff,coupon?'128 / 128 通过 · 封顶、并发与旧订单':'24 / 24 通过 · 正常路径与边界','zhou');
    post(r,'zhou','已回交代码和全量测试证据。'+(t.includeTip?'附带一条快照经验，待结项确认。':''),{devTask:k});
    post(r,'probe','独立回归完成。'+v.tests+'。',{devTask:k,process:['拉取周航回交的 Diff','核对冻结的验收条件','独立执行回归'],showDiff:t.id,handoff:[t.reviewer,'waiting','验收本次交付']});
    log(t,'周航 → Probe · 代码、回归证据'+(t.includeTip?'、1 条本地经验':''),'回交');
    log(t,'Probe → '+nameOf(t.reviewer)+' · '+v.tests,'验证');
    req(t,'merge',coupon?'验收优惠券叠加重构':'审阅'+t.name,t.reviewer,v.n);
    save();return openDev(t,true);
  }
}
