'use strict';

// 规则卡、试运行和夜梦都是离线演示。保存的是规则与模拟回执，不注册系统定时任务。
const currentRule=r=>r.ruleDrafts?.[me()];
const routineBy=id=>D.routines.find(rule=>rule.id===id);
function isRoutineRequest(text){
  return /每(?:个)?(?:工作日|天|日|周|星期)|工作日.{0,5}(?:早|点|:)|定时/.test(text)&&/汇总|晨报|日报|提醒|周报|发到|整理|风险|发送/.test(text);
}
function draftRoutine(r,text){
  const weekly=/每(?:个)?(?:周|星期)([一二三四五六日天])/.exec(text);
  const time=/(\d{1,2})\s*(?:点|[:：])\s*(\d{1,2})?/.exec(text);
  let hour=Number(time?.[1]||9);
  if(/下午|晚上/.test(text)&&hour<12)hour+=12;
  const minute=Number(time?.[2]||0);
  if(hour>23||minute>59){post(r,'assistant','请用 24 小时制重新指定触发时间。');return}
  const risk=/CI|超时|失败|24\s*小时/i.test(text);
  const rule={id:id(),owner:me(),enabled:false,by:'probe',at:[hour,minute].map(n=>String(n).padStart(2,'0')).join(':'),
    days:weekly?'每周'+weekly[1]:/工作日/.test(text)?'周一至周五':'每天',title:risk?'风险晨报':weekly?'项目周报':'项目日报',
    condition:risk?'昨夜新增 CI 失败，或 PR 超过 '+(text.match(/(\d+)\s*小时/)?.[1]||24)+' 小时未合并':'汇总已合入的需求和风险',skip:/不变|没变化|无变化|跳过/.test(text)||risk};
  r.ruleDrafts??={};r.ruleDrafts[me()]=rule;
  post(r,r.personal?'assistant':'probe','已整理成「'+rule.title+'」草稿。试运行会同时检查有变化和无变化两种情况。',{process:['解析触发时间和项目','检查只读权限与重复投递策略']});
}
function routineFields(rule){
  return '<div class="rule-fields">'+line('触发',esc(rule.days+' '+rule.at+' · Asia/Shanghai'))+line('条件',esc(rule.condition))+
    line('送达',esc(nameOf(rule.by)+' 只读 → 电商交易平台'))+line('策略',(rule.skip?'无变化跳过 · ':'')+'试运行不调用模型')+'</div>';
}
function trialReceipt(rule){
  if(!rule.tried)return '';
  const found=rule.title==='风险晨报'?'CI 失败 1 项 · PR #463 等待 31 小时':'新增合入 2 项 · 风险 1 项';
  return '<div class="trial-result" role="status"><b>模拟命中</b>　'+found+'<br><b>重复检查</b>　'+(rule.skip?'无变化，已跳过':'仅发送一次')+' · 实际发送 0 次 · 0 tokens</div>';
}
function routineCard(rule){
  return decisionFrame('R38 · 自动化规则',rule.title,routineFields(rule)+trialReceipt(rule),
    action('routineTest '+rule.id,'试运行','Play')+spacer+prime('routineEnable '+rule.id,'启用','Check'),rule.id,'routineReject '+rule.id);
}
function ruleRow(rule){
  return btn('routineInfo '+rule.id,'<time>'+esc(rule.at)+'</time>'+icon('Clock3',16)+'<b>'+esc(rule.title)+'</b>'+
    '<span class="fill cut">'+esc(rule.days+' · '+nameOf(rule.by))+'</span><small>'+(rule.enabled?'已启用':'已暂停')+'</small>'+icon('ChevronRight',15),'rule-row');
}
function routineTimeline(){
  const list=D.routines.filter(rule=>rule.enabled).sort((a,b)=>a.at.localeCompare(b.at));
  return '<section class="schedule-block">'+sect('计划与例行',link('page rules','例行规则','ArrowUpRight'))+
    (list.map(ruleRow).join('')||'<p class="muted">暂无已启用的规则</p>')+
    (me()==='chen'?nightLink():'')+'</section>';
}
function planToolsForHome(){
  return (inProject()?'<section class="schedule-block">'+sect('电商交易平台',link('example risk','用一句话创建','Plus'))+
    D.routines.map(ruleRow).join('')+(me()==='chen'?nightLink():'')+'</section>':'')+
    '<section class="schedule-block">'+sect('其他例行任务')+toolRow('schedule','CalendarClock','周期报告',D.rule?.enabled?'经营报告 · 上海 '+D.rule.at:'配置经营周报、日报与补跑策略')+link('page lab','管理触发与订阅','Activity')+'</section>';
}
function routineSheet(kind,k){
  if(kind!=='routineInfo'||!inProject())return;
  const rule=routineBy(k);if(!rule)return;
  return dialog('R38 · '+rule.title,routineFields(rule)+line('维护人',nameOf(rule.owner))+line('送达去重','每次触发按规则、日期与结果摘要去重')+
    line('补跑','当天漏跑可手动补跑一次')+line('并发与预算','同时 1 次 · 每日 1 份 · 只读')+trialReceipt(rule),
    action('routineTest '+k,'试运行','Play')+spacer+(rule.owner===me()?prime('routineToggle '+k,rule.enabled?'暂停规则':'启用规则'):''));
}
function routineAction(cmd,k){
  const r=context(),draft=currentRule(r);
  const rule=draft?.id===k?draft:routineBy(k);
  if(!rule||!inProject())return toast('规则不可用');
  if(cmd==='routineInfo')return openSheet(cmd,k);
  if(cmd==='routineTest'){rule.tried=true;return refresh()}
  if(rule.owner!==me())return toast('仅规则创建人可处理');
  if(cmd==='routineToggle'){rule.enabled=!rule.enabled;return done(rule.enabled?'已启用':'已暂停')}
  if(rule!==draft)return;
  if(cmd==='routineEnable'){
    rule.enabled=true;D.routines.push(rule);log(G('shop'),rule.title+' · '+rule.days+' '+rule.at,'规则启用');
    post(r,r.personal?'assistant':'probe','已启用「'+rule.title+'」。'+rule.days+' '+rule.at+' 检查变化，送达电商交易平台。',{rule:rule.id});
  }else if(cmd==='routineReject'){
    const reason=takeNote(k);
    post(r,me(),'已退回「'+rule.title+'」'+(reason?' · '+reason:''));
    post(r,r.personal?'assistant':'probe','规则尚未启用。可以补充触发条件后重新生成。');
  }else return;
  delete r.ruleDrafts[me()];done('',true);
}
