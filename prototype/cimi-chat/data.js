'use strict';
const people={
  lin:{name:'林越',role:'业务负责人',photo:1},
  lan:{name:'周岚',role:'财务负责人',photo:0},
  xia:{name:'夏知遥',role:'运营经理',photo:3},
  zhao:{name:'赵闻',role:'技术负责人',photo:2},
  bai:{name:'白露',role:'采购专员',photo:5},
  wu:{name:'吴越',role:'开发工程师',photo:4},
  guest:{name:'陈宇',role:'项目观察者',photo:7},
  atlas:{name:'Atlas',role:'数据分析',color:'#4e6bfa',tone:'#dfe8ff',shape:0},
  pico:{name:'Pico',role:'运营核查',color:'#069c83',tone:'#ccf5e5',shape:1},
  echo:{name:'Echo',role:'报告撰写',color:'#aa59e1',tone:'#f2e0ff',shape:2},
  nova:{name:'Nova',role:'开发实现',color:'#5265d6',tone:'#e2e8ff',shape:3},
  pulse:{name:'Pulse',role:'运行观测',color:'#ef8734',tone:'#ffe9d2',shape:2},
  probe:{name:'Probe',role:'独立测试',color:'#0e9a8e',tone:'#cef4f0',shape:0},
  iris:{name:'Iris',role:'资质核验',color:'#f39039',tone:'#ffecd8',shape:1},
  mint:{name:'Mint',role:'财务核验',color:'#43a865',tone:'#daf6e4',shape:3},
  sage:{name:'Sage',role:'数据库诊断',color:'#3f86ce',tone:'#deeefe',shape:1},
  lane:{name:'Lane',role:'物流复核',color:'#337c96',tone:'#d5f1fa',shape:1},
  orbit:{name:'Orbit',role:'网络专家',color:'#748093',tone:'#f3f4f6',shape:3,locked:true},
  cimi:{name:'Cimi Teams',role:'协作服务',system:true}
};
const high=(name,mode,gate,goal,fail='退回上一阶段')=>({name,mode,gate,goal,fail,actors:[],rounds:2,entry:'前置工作已完成',hook:'通知参与成员'});
const presets={
  analysis:{label:'协同分析',stages:[]},
  free:{label:'无固定流程',stages:[]},
  lead:{label:'负责人调度',stages:[]},
  round:{label:'专家圆桌',stages:[high('独立发言','圆桌讨论','全部提交','独立意见'),high('汇总结论','中心化','人工确认','评审结论')]},
  pilot:{label:'研发交付',stages:[high('意图锁定','圆桌讨论','人工确认','需求与验收条件'),high('生成与验证','并行协作','独立验证','代码和测试证据','本阶段返工'),high('交付确认','交叉评审','人工确认','交付清单')]},
  native:{label:'AI Native 产研',stages:[high('意图锁定','圆桌讨论','人工确认','需求与验收条件'),high('生成与验证','并行协作','独立验证','代码与回归结果','本阶段返工'),high('交付确认','交叉评审','人工确认','交付清单'),high('部署执行','顺序执行','人工确认','发布批准和部署记录'),high('持续反馈','事件驱动','全部提交','反馈摘要')]},
  supplier:{label:'供应商准入',stages:[high('资料受理','顺序执行','全部提交','申请与附件'),high('资质审查','并行协作','全部提交','两项核验意见'),high('准入决定','中心化','人工确认','准入决定')]}
};
const id=()=>Math.random().toString(36).slice(2,11)+Date.now().toString(36);
const copy=o=>JSON.parse(JSON.stringify(o));
function dateStr(n=0){
  const d=new Date();d.setDate(d.getDate()+n);
  return [d.getFullYear(),('0'+(d.getMonth()+1)).slice(-2),('0'+d.getDate()).slice(-2)].join('-');
}
const now=()=>new Date().toTimeString().slice(0,5);
const message=(from,body,extra={})=>({id:id(),from,body,time:now(),...extra});
const work=(name,who='',state='open',depends=[],helpers=[])=>({id:id(),name,who,state,depends,helpers,output:'',test:false});
const artifact=(name,n,author,body,extra={})=>({id:id(),name,n,author,body,time:now(),...extra});
function config(code,members,lead=''){
  const flow=copy(presets[code]);
  flow.stages.forEach(s=>s.actors=members.slice());
  return {...flow,lead,mode:lead?'中心化':'去中心化',policy:lead?'Leader 响应':'人工讨论',rule:'重要决定须由真人确认，交付时附上可核对的依据。',rev:1,parallel:3,limit:50000};
}
function group(key,name,icon,members,code='free',lead=''){
  return {id:key,name,icon,members,resources:[],config:config(code,members,lead),ver:1,enabled:true,pack:true,temp:false,description:'',roles:{},messages:[],files:[],memory:[],log:[]};
}
function newTask(g,key,name,props={}){
  return {id:key,name,team:g.id,ver:g.ver,config:copy(g.config),roles:copy(g.roles),members:[...g.members],owner:'lin',reviewer:'lin',
    state:'active',stage:0,priority:'普通',due:dateStr(1),goal:name,criteria:'工作项已完成，交付材料完整并经负责人确认。',expected:'成果说明',
    resources:copy(g.resources),references:[],messages:[],steps:[],files:[],versions:[],deliveries:[],sources:[],log:[],decisions:[],checks:[],subscriptions:[],memory:[],used:0,turns:0,grant:true,...props};
}
function waiting(t,kind,title,handler,version='',extra={}){
  return {id:id(),tid:t.id,kind,title,handler,version,escalate:t.members.find(z=>z!==handler&&people[z]?.photo!=null)||handler,due:dateStr(1)+' 18:00',read:false,time:now(),...extra};
}
function initialResources(){
  return [
    ['metric','经营指标知识库','知识库','2026.12','指标口径 / 退货率','按已签收订单统计，剔除换货与重复售后工单。比较相同长度的自然周。'],
    ['weekly','华东经营周报','文档','v2','经营分析 / 经营周报','按区域、渠道记录签收与退货笔数，包含分周汇总和计算口径。'],
    ['trade','交易服务代码库','代码库','main · a61c92e','cimi / checkout-service','支付请求、连接池配置和超时回归用例。演示仅保留指定提交的摘要。'],
    ['test','交易验收规范','文档','v3','研发中心 / 交付验收','保留需求版本、修复提交、回归范围与独立验证结果。'],
    ['entry','供应商准入手册','知识库','v4','采购 / 准入规范','核对登记主体、证照有效期和收款证明，审批前保留两项核验意见。'],
    ['research','工作台访谈纪要','文档','v1','体验 / 用户访谈','重点核对团队选择、交办入口和任务进度的可见性。']
  ].map(([id,name,type,version,source,body])=>({id,name,type,version,source,body}));
}
function defaultBindings(key,list){
  const ids={sales:['metric','weekly'],dev:['trade','test'],buy:['entry'],lab:['research']};
  return copy(list.filter(r=>ids[key]?.includes(r.id)));
}
function sample(){
  const library=initialResources();
  const a=group('sales','经营分析团队','ChartColumnIncreasing',['lin','lan','atlas','pico','echo'],'analysis');
  const b=group('dev','交易研发组','CodeXml',['lin','zhao','wu','nova','pulse','probe'],'pilot');
  const s=group('buy','供应商准入组','Boxes',['lin','bai','iris','mint'],'supplier','bai');
  const d=group('lab','产品体验组','Palette',['lin','xia','atlas','echo'],'round');
  for(const team of [a,b,s,d])team.resources=defaultBindings(team.id,library);
  d.config.mode='圆桌讨论';b.config.mode='中心化';
  a.config.policy='智能路由';a.ver=3;a.config.rev=2;
  a.description='跟踪经营指标、核查异常并提供决策依据。';
  a.memory=[{title:'退货率计算口径',body:'按已签收订单计算，剔除换货和重复工单。',source:'经营例会 · 周岚确认'}];
  a.files=[artifact('经营指标使用规范.md',2,'lan','退货率按已签收订单统计。环比使用相同口径、相同自然周的订单。')];
  b.ver=2;b.config.rev=4;b.description='处理交易链路问题，组织独立验证和分阶段交付。';
  b.config.stages[1].actors=['nova','pulse','probe','zhao'];b.config.lead='zhao';
  s.config.policy='指定响应';s.description='受理供应商资料，并行核验证照、收款信息，提交采购决定。';
  d.description='围绕产品体验，邀请不同岗位和专家给出独立判断。';d.temp=true;
  const m=(time,from,body,extra={})=>message(from,body,{time,...extra});
  const chart=m('10:03','atlas','第 49 周全国退货率为 3.2%，较前一周上升 0.6 个百分点。华东增幅最明显。',{chart:true});
  const demand=m('10:06','lin','@Atlas 复盘第 49 周华东退货率上升原因，明天下午给我一份分析报告。');
  const previous=m('昨天','lan','请把换货订单的处理规则补进周报模板。',{cards:['043']});
  const issued=m('10:06','atlas','收到，我来拆分渠道数据，@Pico 同步核对售后记录。',{cards:['042']});
  a.messages=[previous,m('10:02','lin','@Atlas 第 49 周退货率怎么样？帮我看看各区域的变化。'),chart,demand,issued];
  const east=newTask(a,'042','第 49 周华东归因复盘',{
    goal:'定位华东退货率上升的主要原因，按渠道拆分并给出改善建议。',criteria:'拆分渠道、核对售后工单，区分短期异常和持续趋势，附数据依据。',expected:'华东退货分析报告',priority:'高',sources:[demand.id,chart.id],used:8240,turns:4,
    steps:[work('按渠道拆分退货数据','atlas','running'),work('核对售后原因','pico','running'),work('确认财务统计口径'),work('汇总报告与建议','echo','open',[0,1,2])],
    files:[artifact('区域退货率 · 第 49 周',1,'atlas','全国 3.2%（上升 0.6 个百分点）\n华东 4.8%（上升 1.5 个百分点）\n华南 2.9%　华北 2.5%　西部 2.1%',{chart:true,time:'10:03'})],
    messages:[m('10:06','cimi','已带入交办消息和区域退货率数据，工作区仅限本任务使用。'),m('10:07','atlas','我会按渠道和商品拆分订单。@Pico 请同步核对退货工单，区分物流和商品原因。'),m('10:08','pico','正在交叉核对售后记录。换货单的统计方式还需要财务确认。'),m('10:09','echo','渠道、售后和财务口径都确认后，我会把结论汇总成报告。')],
    subscriptions:[{name:'所有前置工作完成',target:'echo',action:'汇总分析报告',active:true}],
    resource:'售后工单 · 华东',memory:[a.memory[0]],log:[{time:'10:07',body:'Atlas 和 Pico 并行执行，Echo 等待前置工作。'},{time:'10:06',body:'从公共讨论创建任务，固定团队 v3 和编排 v2。'}]
  });
  east.steps[2].candidates=['lin','lan'];east.steps[1].restricted=true;
  const report=newTask(a,'043','周报口径修订',{goal:'统一换货单与退货单的统计方式。',reviewer:'lin',sources:[previous.id],state:'review',expected:'周报模板',due:dateStr(0),used:6320,turns:3,
    steps:[work('核对财务口径','lan','done'),work('修订周报模板','echo','done',[0])],
    versions:[artifact('周报模板',1,'echo','统计定义\n退货率 = 完成退货的订单数 ÷ 已签收订单数。\n\n变更说明\n换货单单列，重复售后工单按原订单去重。历史周报同时标注计算口径。',{state:'review',time:'09:36'})],
    messages:[m('09:25','lan','确认换货单单列，售后重复工单按原订单去重。'),m('09:36','echo','已更新周报模板，提交 v1 等待验收。')]});
  const last=newTask(a,'039','渠道经营周报',{state:'done',archived:true,steps:[work('汇总各区域指标','atlas','done')],versions:[artifact('渠道经营周报',1,'atlas','各渠道汇总已归档。',{state:'accepted'})],messages:[m('昨天','atlas','周报已归档。')]});

  const devOrder=m('09:32','zhao','Pack 已委托我们修复支付超时。请保留旧版压测结果，按新标准独立验证。',{cards:['108']});
  b.messages=[m('09:20','wu','排查到慢请求集中在连接池等待。'),devOrder,m('10:01','nova','修复 v2 已提交。新增峰值流量场景会影响测试范围，计划单独提交 v3。')];
  const dev=newTask(b,'108','支付超时修复',{
    goal:'修复连接池等待导致的支付超时，确保峰值压测达到目标。',priority:'紧急',criteria:'峰值场景 P95 ≤ 1 秒，独立回归通过，并提交修复与压测证据。',expected:'支付修复包',pack:'PK-388',delegation:'DL-388',reviewer:'zhao',stage:1,sources:[devOrder.id],used:16280,turns:6,
    steps:[work('联合定位根因','nova','done',[],['pulse']),work('提交修复版本','nova','done',[0]),work('独立回归测试','probe','running',[1])],
    files:[artifact('慢请求样本摘要.md',1,'pulse','慢请求集中在连接池等待。采样时间 09:00 至 09:12。'),artifact('根因记录.md',1,'nova','观测和代码核对一致，保留关联证据。',{helpers:['pulse']})],
    versions:[artifact('支付修复包',2,'nova','缩短连接占用时长，增加慢查询记录。原验收条件为常规流量下 P95 ≤ 1 秒。',{state:'testing',time:'09:51',input:'需求 v1',criteria:'常规流量 P95 ≤ 1 秒，仅覆盖原需求场景。'})],
    checks:[{n:2,sources:['提交事件'],status:'running'}],
    subscriptions:[{name:'修复版本提交',target:'probe',action:'执行独立回归',active:true}],
    messages:[m('09:37','pulse','慢请求集中在连接池等待。我和 @Nova 已共同提交根因记录。'),m('09:51','nova','修复包 v2 已提交，等待独立验证。'),m('09:52','probe','已接到提交事件，正在验证 v2。'),m('10:01','zhao','新增验收条件，峰值流量下 P95 也要控制在 1 秒内。原有测试证据请保留。')],
    log:[{time:'09:52',body:'版本提交事件唤醒 Probe，仅验证 v2。'},{time:'09:32',body:'已受理 Cimi Pack 委托 DL-388，N1 意图已确认。'}]
  });
  dev.steps[2].test=true;
  const blocked=newTask(b,'109','订单告警阈值排查',{state:'blocked',config:config('free',b.members),resource:'订单日志样本',grant:false,
    steps:[work('提取告警样本','pulse','open'),work('梳理告警范围','nova','running')],messages:[m('09:26','pulse','访问日志的任务委托已过期，需要重新授权。其余工作不受影响。')],fault:'grant'});
  blocked.steps[0].restricted=true;
  const supplier=newTask(s,'201','青禾商贸准入',{stage:1,reviewer:'bai',goal:'核对青禾商贸的主体资质与收款信息，形成准入决定。',expected:'资质审查意见',
    steps:[work('核验证照','iris','done'),work('核对收款信息','mint','running')],
    messages:[m('09:05','bai','本次申请材料完整，开始并行核验。'),m('09:18','iris','主体登记资料核对一致。'),m('09:20','mint','收款证明和主体信息正在交叉核验。')]});
  const missing=newTask(s,'202','远帆供应补件',{stage:0,state:'waiting',reviewer:'bai',fault:'material',steps:[work('补充收款证明','bai')],messages:[m('08:59','mint','缺少收款证明，已退回资料受理。')]});
  s.messages=[m('09:10','bai','两家供应商并行处理，远帆供应需要补件。',{cards:['201','202']})];
  d.messages=[m('09:48','xia','请大家从信息查找和日常操作两个角度，评审新版工作台。')];
  const design=newTask(d,'305','工作台体验评审',{steps:[work('独立评审','atlas','running'),work('汇总体验问题','echo','open',[0])],messages:[m('09:50','xia','请给出独立意见，保留各自的依据。')]});
  d.messages[0].cards=['305'];design.sources=[d.messages[0].id];
  supplier.steps[0].output='资质核验通过。企业登记与证照主体一致。';
  supplier.files.push(artifact('资质审查意见',1,'iris',supplier.steps[0].output));
  supplier.sources=[s.messages[0].id];missing.sources=[s.messages[0].id];
  supplier.due=dateStr(3);missing.due=dateStr(2);missing.owner='bai';
  dev.due=dateStr(0);blocked.due=dateStr(2);design.owner='xia';design.due=dateStr(4);
  b.messages.push(m('10:07','pulse','告警阈值排查需要额外的日志权限，已申请复核。',{cards:['109']}));
  blocked.sources=[b.messages.at(-1).id];
  return {library,user:'lin',serial:305,groups:[a,b,s,d],tasks:[east,report,dev,blocked,supplier,missing,design,last],
    todos:[waiting(report,'review','验收周报模板','lin',1),waiting(blocked,'grant','恢复订单日志样本授权','lin'),waiting(missing,'material','补充收款证明','bai')],
    drafts:{},saved:[],prefs:{ctrl:false},audit:[],packRequests:{'DL-388':'108'}};
}
