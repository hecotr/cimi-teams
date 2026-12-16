'use strict';
// The walkthrough and free exploration use the same tasks, todos, files and decisions.
const goods=[['棉麻衬衫',42,102],['轻便跑鞋',35,83],['双肩包',29,65],['随行杯',23,52],['折叠伞',18,40]];
const samples='上周每组抽取 100 单。渠道 A 的准时组退 6 单、延迟组退 16 单，其他渠道分别退 4 单和 10 单。商品和线路构成可能不同。';
const matched='Lane 另取上周同款同线路的 100 对订单，准时组 100 单退 6 单，延迟组 100 单退 14 单。';
const recommendations=['优先改善渠道 A 的配送时效，减少延迟送达。','建议物流负责人先核查渠道 A 退货增量靠前商品的超时订单，按线路排查延误，试行提前揽收。一周后对比试点和相似未试点线路的准时率，退货观察期结束后再比较退货率。'];
const supportsAnalysis=g=>!g.config.stages.length&&(g.config.mode==='去中心化'||g.config.mode==='中心化'&&g.config.lead==='echo')&&
  ['atlas','pico','echo'].every(k=>!g.roles?.[k]||g.roles[k]===people[k].role);
const isEastOrder=(g,body)=>g.id==='sales'&&/退货/.test(body)&&/华东/.test(body)&&!(/华南|华北|西部/.test(body))&&['echo','atlas','pico'].every(k=>g.members.includes(k));
const adjustOptions=[['confirm','用户确认'],['leader','Leader Agent 决定'],['local','Agent 局部自主调整'],['full','Agent 自主调整整个任务的编排']];
const pageAction=(r,title,extra='')=>'<div class="button-row">'+r+spacer+(title?link(title,extra):'')+'</div>';
function createJourney(g,m,checkpoint=false,params={}){
  const cfg=copy(params.config||g.config);
  if(checkpoint&&!D.initialized)Object.assign(cfg,{label:'经营归因分析',mode:'中心化',lead:'echo',policy:'Leader 响应'});
  const key=T('001')?String(++D.serial):'001';
  const t=newTask(g,key,params.name||(key==='001'?'华东退货原因分析':'华东退货分析 · T-'+key),{
    config:cfg,owner:me(),reviewer:params.reviewer||me(),goal:params.goal||m.body,priority:params.priority||'高',due:params.due||dateStr(1),dueTime:params.dueTime||'10:00',
    criteria:params.criteria||'说明退货增量、可能原因、依据和改善建议，单列未证实的解释。',expected:params.expected||'华东退货分析报告',
  });
  D.tasks.unshift(t);appendSource(t,m,g);
  const inquiry=g.messages.find(z=>z.id===m.reply);if(inquiry?.metric&&!inquiry.follow)inquiry.follow=t.id;
  return startAnalysis(t,checkpoint);
}
function startAnalysis(t,checkpoint=false){
  const cfg=t.config;
  t.story={phase:'research',count:0,weeks:0,base:t.criteria};
  t.steps=[work('核对渠道退货明细','atlas','running'),work('复查售后与配送记录','pico','running'),work('汇总一页报告','echo','open',[0,1])];
  const central=cfg.mode==='中心化'&&cfg.lead==='echo';
  D.lastStory=t.id;t.roles.echo=central?'Leader · 统筹与报告':'汇总与报告';
  log(t,cfg.mode+' · Echo 汇总，'+nameOf(t.reviewer)+' 验收',t.startMode==='discuss'?'启动':'创建');
  post(t,central?'echo':'cimi',(central?'我来汇总一页报告。@Atlas 核对两周的渠道增量，@Pico 检查售后和配送记录。':'团队已按职责分工。Atlas 核对渠道增量，Pico 检查售后和配送记录，两项完成后由 Echo 汇总报告。')+(t.due?when(t.due)+(t.dueTime||'')+'前提交。':''));
  post(t,'atlas','两周各 10,000 单，退货多了 300 笔。我先按渠道拆分，稍后核对增量最大的商品。');
  post(t,'pico','有一批退货涉及延期签收。建议向前多查 4 周，判断是不是持续现象。');
  const a=req(t,'weeks','是否加查 4 周配送记录？',t.owner,'',{detail:'Pico 使用现有只读权限，预计增加 10 分钟。Atlas 并行核对，报告交期不变。',due:dateStr(1)+' 09:00'});
  if(checkpoint){
    applyJourneyDecision(a,true,'同意补查');
    for(const n of [3,5]){
      const msg=post(t,me(),n===3?'加上退货增量最大的前 3 款商品。':'查下进度，顺便把前 3 款改成前 5 款。');
      const change=proposeChange(t,msg);applyJourneyDecision(change,true,'按退货笔数增量排序');
    }
    advanceJourney(t);
    applyJourneyDecision(todos(t).find(a=>a.kind==='expert'),true,'同意邀请 Lane');
    advanceJourney(t);advanceJourney(t);
  }
  return t;
}
function journeyTip(t){
  const a=todos(t)[0],j=t.story;
  if(a)return '等待'+nameOf(a.handler)+' · '+a.title+(a.version?' v'+a.version:'');
  return ({research:'Atlas 和 Pico 正在核对渠道与配送'+(j.count?'，含增量前 '+j.count+' 款商品':'')+'。',lane:'Lane 正在对照同款、同线路的订单。',report:'Echo 正在汇总证据，未证实的解释会单列。',revise:'Echo 正在修改「'+j.fix+'」，原报告与意见已保留。',review:'报告已提交，等待验收。'})[j.phase]||'等待复核归因方案';
}
function journeyAction(t){
  const j=t.story,cmd='storyNext '+t.id+' '+j.phase;
  return prime(cmd,({lane:'模拟 Lane 提交复核',research:'模拟团队完成初查',report:'模拟 Echo 提交报告',revise:'模拟收到修订版 v'+((version(t)?.n||0)+1)})[j.phase]||'查看进展','Play');
}
function journeyCard(t){
  const a=todos(t)[0],v=version(t);
  const title=a?.title||(t.state==='done'?'已完成 · 最终报告 v'+v?.n:t.revise?'按意见修订':stateOf(t));
  const auto=actionable(t)&&t.owner===me()?link('autoPlay '+t.id,t.story.auto?'关闭自动推进':'自动推进',t.story.auto?'Pause':'Play'):'';
  const tools=canRead(t)&&actionable(t)&&!v&&!a&&t.story.phase==='research'?link('quickDraft goods','试填商品要求','PencilLine'):'';
  return '<div class="next">'+row(icon(a?'Inbox':'SquareCheckBig',18,'violet'),'<b class="fill">'+esc(title)+'</b>',state(t))+
    prose(!t.grant?'相关材料已隔离。':a?.detail||currentTip(t))+'<div class="button-row">'+mainAction(t)+tools+auto+
    (v?link('version '+t.id+' '+v.n,'查看报告 v'+v.n,'FileText'):'')+'</div></div>';
}
function proposeChange(t,m){
  const body=m.body;
  const values=[...body.matchAll(/前\s*([1-5一二三四五])\s*款/g)],last=values.at(-1)?.[1];
  const count=last?(Number(last)||'一二三四五'.indexOf(last)+1):0;
  const j=t.story;
  if(j&&count===j.count&&count)return post(t,'cimi','已有此项要求，保留前 '+count+' 款商品，不重复派工。');
  const existing=todos(t).find(a=>a.kind==='scope');
  if(existing&&existing.request===body)return existing;
  if(existing){existing.answer='已被更新的提议替代';existing.at=now()}
  const title=j&&count?'商品对比调整为前 '+count+' 款':'确认补充要求';
  const detail=j&&count?(j.count?'原范围为前 '+j.count+' 款。':'原报告未要求按商品排序。')+'Atlas 按退货笔数增量核对前 '+count+' 款，Echo 更新汇总。保留渠道与配送证据，交期不变。':body;
  post(t,j&&!['人工讨论','指定响应'].includes(t.config.policy)?'echo':'cimi',detail+' 等待'+nameOf(t.owner)+'确认。');
  return req(t,'scope',title,t.owner,'',{detail,request:body,count,revision:t.revision||1,source:m.id});
}
function applyJourneyDecision(a,yes,note){
  const t=T(a.tid),j=t.story;
  if(!yes&&!note)note='保留原安排';
  if(a.kind==='scope'&&(a.revision!==(t.revision||1)||t.state!=='active'))return false;
  closed(a,(yes?'已确认':'未采纳')+' · '+note);
  post(t,me(),a.title+' · '+(yes?'同意':'保留原安排')+(note?'，'+note:''));
  if(a.kind==='scope'&&yes){
    if(j&&a.count){
      j.count=a.count;
      t.criteria=j.base+' 按退货笔数增量列出前 '+j.count+' 款商品。';
      let step=t.steps.find(s=>s.sku);
      if(!step){
        step={...work('','atlas','open',[0]),sku:true};
        t.steps[2].depends.push(t.steps.length);t.steps.push(step)
      }
      step.name='按增量核对前 '+j.count+' 款商品';
      step.state='open';step.output='';
      if(t.steps[0].state==='done')recordGoods(t);
    }else{
      t.criteria+=' '+a.request;
      const idx=t.steps.length;
      t.steps.push(work('核对补充要求 · '+a.request.slice(0,32),j?'atlas':t.members.find(bot)||t.owner,'running'));
      if(j)t.steps[2].depends.push(idx);
      if(j)post(t,'echo','请在工作项中补全核验依据，汇总将等待这项工作。');
    }
    t.revision=(t.revision||1)+1;t.revise=!!version(t);
    log(t,'要求 v'+t.revision+' 生效 · '+a.detail,'要求变更');
    post(t,'cimi','已纳入当前任务。'+a.detail);
  }
  if(a.kind==='weeks'){
    j.weeks=yes?4:0;
    if(yes)t.steps[1].name='向前补查 4 周配送记录';
    post(t,'pico',yes?'已加查 4 周。可以在输入框里随时询问进度。':'按原范围核对上周记录。');
  }
  if(a.kind==='expert'){
    if(yes){
      if(!t.members.includes('lane'))t.members.push('lane');
      j.phase='lane';j.authorized=true;
      t.steps[2].depends.push(t.steps.length);
      t.steps.push(work('同款同线路专项复核','lane','running'));
      post(t,'echo','已邀请 Lane。仅限此项只读复核，约 20 分钟。不会加入固定团队。');
    }else{j.phase='report';post(t,'echo','按现有证据提交。保留渠道和配送两种解释，分别标明限制。')}
  }
  return true;
}
function recordGoods(t){
  const s=t.steps.find(s=>s.sku);
  if(s&&s.state!=='done')completeWork(t,s,goods.slice(0,t.story.count).map(([name,b,a])=>name+' +'+(a-b)+' 笔').join('，'));
}
function advanceJourney(t){
  const j=t.story;
  if(!actionable(t)||t.fault||!canRead(t)||todos(t).length)return;
  const pendingHandoff=t.steps.find(s=>s.handoff||s.state!=='done'&&s.who&&!bot(s.who));
  if(pendingHandoff)return toast('请先完成工作项「'+pendingHandoff.name+'」。');
  const finish=(s,body)=>{
    if(s.state!=='done'&&!s.handoff&&bot(s.who))completeWork(t,s,body);
    return s.state==='done';
  };
  if(j.phase==='research'){
    if(!finish(t.steps[0],'渠道 A 从 260 笔升到 485 笔，贡献 225 笔增量，其他渠道从 240 笔升到 315 笔。建议先排查渠道 A。'))return;
    recordGoods(t);
    if(!finish(t.steps[1],(j.weeks?'向前多查了 4 周。':'核对了上周。')+'多个渠道都有配送延迟线索，建议先查物流。'))return;
    if(!actionable(t)||!consume(t,'echo','渠道与配送交叉抽样'))return;
    j.phase='dispute';
    post(t,'echo',samples+' 已到一轮上限，我建议请物流专家 Lane 再核对一次。');
    t.files.unshift(artifact('渠道与配送交叉抽样',1,'echo',samples));
    req(t,'expert','要请 Lane 复核配送线索吗？',t.owner,'',{detail:'渠道与配送两种解释都可能成立。只需决定是否加做一次同款同线路的对照。'});
  }else if(j.phase==='lane'){
    if(!finish(t.steps.find(s=>s.name==='同款同线路专项复核'),matched+' 优先排查配送，仍未证明因果关系。'))return;
    j.phase='report';j.matched=true;j.authorized=false;
    log(t,'Lane 一次性复核结束，收回临时读取权限','权限');
  }else if(j.phase==='report'||j.phase==='revise'){
    const revision=j.phase==='revise',last=version(t);
    const s=revision?t.steps.find(s=>s.repair===last.n):t.steps[2];
    if(t.steps.some(w=>w!==s&&w.state!=='done'))return toast('请在工作项中完成附加核验，保留未完成的依赖。');
    const finding=j.matched?matched:'交叉抽样中，两个渠道的延迟组退货比例都偏高。';
    let advice=last?.report?.advice||recommendations[0],limits=last?.report?.limits||'尚不能确定这两周退货率上升的主因。';
    if(revision&&j.fix==='改善建议')advice=recommendations[1];
    if(revision&&j.fix==='样本说明')limits=samples+' 未对照两周的延迟占比与订单构成，无法证明配送是增量主因。';
    const extra=revision?j.correction||'':'';
    if(!s)return toast('找不到返工项，请核对当前分工。');
    if(!finish(s,revision?'已按意见复核「'+j.fix+'」，提交新版本。':'核对渠道、配送、商品和证据限制，已整理一页报告。'))return;
    const rows=goods.slice(0,j.count),content=[metricText,'渠道 A 增加 225 笔，占新增退货的 75%。',...rows.map(([n,b,a])=>n+'　'+b+' → '+a+'（+'+(a-b)+'）'),finding,limits,advice,extra].filter(Boolean).join('\n');
    const v=artifact(t.expected,(last?.n||0)+1,'echo',content,{criteria:t.criteria,input:'任务要求 v'+(t.revision||1),state:'review',report:{rows,finding,limits,advice,extra,matched:j.matched,weeks:j.weeks},diff:revision?{fix:j.fix,reason:last.reason,old:j.fix==='改善建议'?last.report.advice:last.report.limits,after:j.fix==='改善建议'?advice:limits}:null});
    t.versions.push(v);t.revise=false;t.state='review';j.phase='review';
    post(t,'echo',revision?'修订版已提交。可以直接对照上版和你的意见。':'一页报告已提交。已核实的事实和仍待验证的原因分开列出。',{version:v.n});
    req(t,'review','验收华东退货分析报告',t.reviewer,v.n,{detail:'已提交 v'+v.n+'，等待'+nameOf(t.reviewer)+'验收。'});
    log(t,'Echo 提交一页报告 v'+v.n,'交付');
  }
}
function reviewBody(t,v){
  const p=v.report,d=v.diff;
  const table=p.rows.length?'<table class="numbers"><thead><tr><th>增量前 '+p.rows.length+' 款</th><th>前一周</th><th>上周</th><th>增量</th></tr></thead><tbody>'+
    p.rows.map(([n,b,a])=>'<tr><td>'+esc(n)+'</td><td>'+b+'</td><td>'+a+'</td><td>+'+(a-b)+'</td></tr>').join('')+'</tbody></table><small>商品与渠道有重叠，两项增量不能相加。</small>':'';
  return row(label(docStates[v.state],v.state==='accepted'?'done':'review'),av('echo',24),'Echo · '+v.time,spacer,link('task '+t.id,'T-'+t.id,'MessageCircle'))+
    (d?'<div class="comparison">'+row('<b>修改了'+esc(d.fix)+'</b>',spacer,link('version '+t.id+' '+(v.n-1),'回看 v'+(v.n-1)))+prose('退回意见　'+d.reason)+line('原文',esc(d.old))+line('修订',esc(d.after))+'</div>':'')+
    heading('退货率从 5% 升至 8%',prose(metricText+'其中渠道 A 增加 225 笔，占全部增量的 75%。')+table)+
    heading('可能原因与局限',prose(p.finding+p.limits))+
    heading('改善建议',prose(p.advice))+(p.extra?prose(p.extra):'')+
    '<details><summary>核对数据依据与验收条件</summary>'+prose(v.criteria)+prose('Atlas · 两周周报和渠道明细。Pico · '+(p.weeks?'多查 4 周配送记录。':'上周配送记录。'))+prose(samples)+(p.matched?prose(matched):'')+'</details>'+
    (v.reason?tip('退回意见 · '+v.reason):'')+historyRows(t,v.n);
}
function journeySheet(kind,k,x){
  const a=kind==='todo'?todo(k):null,t=a?T(a.tid):T(k);
  if(!t)return;
  if(a&&['scope','weeks','expert'].includes(a.kind)){
    const can=owned(t)&&canRead(t)&&!a.answer&&a.handler===me()&&actionable(t);
    const expert=a.kind==='expert';
    return dialog(a.title,summary(t)+line('处理人',nameOf(a.handler))+line('处理期限',esc(a.due))+
      (canRead(t)?prose(a.detail)+(expert?heading('一轮交叉核对',prose(samples))+heading('Lane · Agent Hub',prose('约 20 分钟，使用原预算。仅在本任务只读脱敏商品、渠道、线路、时效和退货标记。复核结束即回收权限。')):''):'')+
      (a.answer?tip(a.answer):can?input('补充说明（可选）','reason'):tip('当前不能处理，请核对身份与任务状态。')),
      link('task '+t.id,'任务会话')+spacer+(can?action('storyNo '+k,expert?'按现有证据提交':'保留原安排')+prime('storyYes '+k,expert?'邀请 Lane 复核':'确认调整'):!a.answer&&a.handler!==me()?action('switch '+a.handler,'切换为'+nameOf(a.handler)):''));
  }
  if(!t.story||!canRead(t))return;
  const v=a?.kind==='review'?versionBy(t,a.version):['version','editReview','acceptReport'].includes(kind)?versionBy(t,x):null;
  if(!v?.report)return;
  const current=version(t)===v&&t.state==='review'&&todos(t).find(z=>z.kind==='review'&&z.version===v.n);
  const can=current&&current.handler===me()&&owned(t);
  const id=t.id+' '+v.n;
  if(kind==='editReview'&&can)return dialog('退回修改 · v'+v.n,summary(t)+select('需要修改的条目','fix',['改善建议','样本说明'])+
    area('给 Echo 的意见','reason','请写清先查哪些订单、谁来做，以及如何验证效果。','填写修改意见')+
    tip('Echo 修改所选条目，复核后重新提交。沿用仍适用的统计和抽样，不重开任务。演示按所选条目生成示例修订内容。'),
    action('version '+id,'回看报告')+spacer+prime('returnReport '+id,'确认退回 v'+v.n));
  if(kind==='acceptReport'&&can)return dialog('确认验收 · v'+v.n,summary(t)+prose(v.criteria)+tip('以这一版作为最终报告，保留尚未证实的事项。通过后关闭待办并完成任务。'),action('version '+id,'返回报告')+spacer+prime('finishReport '+id,'确认通过 v'+v.n));
  return dialog(v.name+' · v'+v.n,reviewBody(t,v),
    action('download '+t.id+' '+v.id,'下载','Download')+spacer+
    (can?action('editReview '+id,'退回修改')+prime('acceptReport '+id,'验收通过 v'+v.n):v!==version(t)?soft('version '+t.id+' '+version(t).n,'查看最新版本'):current?soft('switch '+current.handler,'切换为'+nameOf(current.handler)):link('task '+t.id,'回到任务')),true);
}
function journeyDispatch(cmd,k,x){
  const t=T(k);
  if(cmd==='storyNext'){
    if(!t?.story||!owned(t)||t.story.phase!==x||!actionable(t))return;
    advanceJourney(t);done('',true);
  }
  if(cmd==='storyYes'||cmd==='storyNo'){
    const a=todo(k),task=a&&T(a.tid);
    if(a&&!a.answer&&a.handler===me()&&owned(task)&&canRead(task)&&actionable(task)&&applyJourneyDecision(a,cmd==='storyYes',val('reason')))done('已记录本次决定',true);
    else toast('这条提议已变化，请重新核对');
  }
  if(cmd==='finishReport'||cmd==='returnReport'){
    const a=todos(t).find(a=>a.kind==='review'&&a.version===+x);
    const v=version(t);
    if(!a||me()!==a.handler||!canRead(t)||!owned(t)||v.n!==+x||t.state!=='review')return toast('当前版本或处理人已变化');
    if(cmd==='finishReport')return decide(a,true,'已核对 v'+x+' 的数据、复核范围与建议');
    if(!val('reason'))return toast('请填写意见');
    v.reason=val('reason');v.state='returned';t.state='active';t.revise=true;
    t.story.fix=val('fix');t.story.phase='revise';
    closed(a,'退回「'+t.story.fix+'」 · '+v.reason);
    post(t,me(),'退回 v'+x+' · '+v.reason);
    t.steps.push({...work('修订'+t.story.fix,'echo','running'),repair:v.n});
    post(t,'echo','已收到。仅修改「'+t.story.fix+'」，保留本次核对过的数据和原版本。');
    done('已退回，原待办关闭',true);
  }
}
