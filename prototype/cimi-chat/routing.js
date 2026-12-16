'use strict';
// Public messages, access changes and decisions use distinct actions.
function revoke(t){
  if(!t.grant||!live(t)||!owned(t)||t.fault||t.state==='paused')return toast('请先处理当前异常或恢复任务');
  t.prior=t.state;t.grant=false;t.state='blocked';t.fault='grant';
  req(t,'grant','复核任务资源授权',t.owner);
  log(t,'已撤回访问，隔离原会话。停止读取和发布，迟到结果需重新核对受众。','权限');
  post(t,'cimi','授权已收窄，相关资料和在途结果已隔离。');
}
function decide(a,yes,reason){
  if(!a||a.answer||a.handler!==me()||!canEdit())return toast('仅当前处理人可以决定');
  const t=T(a.tid),v=version(t);
  if(!live(t)||t.state==='paused'||!owned(t))return toast('当前任务无法处理');
  if(a.kind!=='grant'&&!t.grant)return toast('请先确认授权');
  if(!yes&&!reason)return toast('请填写理由');
  const note=()=>closed(a,(yes?'已确认':'已退回')+(reason?' · '+reason:''));
  if(a.kind==='review'||a.kind==='pack'){
    const pack=a.kind==='pack';
    if(v?.n!==a.version||t.state!==a.kind||pack&&t.deliveries.at(-1)?.id!==a.delivery)return toast('已不是当前版本');
    note();
    if(yes){
      if(pack){t.deliveries.at(-1).state='业务已通过';finishTask(t)}
      else{v.state='accepted';if(t.pack)t.state='deliver';else finishTask(t)}
      publicCard(t,pack?'Pack 已通过业务交付 '+a.delivery+'。':t.pack?'协作验收通过，等待交付 Pack。':'交付物已验收，可回看结果。');
    }else rework(t,reason,pack);
  }else{
    if(a.kind==='handoff'){
      const s=stepBy(t,a.step);
      if(!s?.handoff)return toast('交接已处理');
      if(yes){s.who=s.handoff.to;s.helpers=s.helpers.filter(k=>k!==s.who)}
      delete s.handoff;post(t,'cimi',s.name+' · 当前执行者为'+nameOf(s.who));
    }else if(a.kind==='ruling'){
      if(!reason)return toast('请填写裁决与依据');
      t.dispute='settled';t.state='active';post(t,me(),'归因裁决 · '+reason);
    }else if(a.kind==='stage'){
      t.state='active';
      if(yes)enterStage(t);
      else{t.stage=Math.max(0,t.stage-1);t.steps.push(work('补充阶段材料',t.owner))}
      if(!yes)post(t,'cimi','当前阶段为「'+currentStage(t).name+'」');
    }else if(a.kind==='grant'){
      if(yes){t.grant=true;t.fault='';t.state=t.prior||'active';t.prior='';t.scope='任务内只读';post(t,'cimi','已恢复任务范围内的只读授权。')}
      else{t.state='blocked';t.fault='denied'}
    }else if(a.kind==='budget'){
      t.config.limit=t.used+10000;t.fault='';t.state='active';
    }else if(a.kind==='material'){
      if(!reason)return toast('请填写材料说明');
      t.state='active';t.fault='';post(t,me(),'已补充材料 · '+reason);
    }
    note();
  }
  closeAll();refresh();toast('已记录决定，各入口已同步');
}
const routeLabels={auto:'自动判断',silent:'仅讨论',fast:'查进度',turn:'邀请成员',new:'创建任务 · 立即执行',discuss:'创建任务 · 先讨论',link:'补充到已有任务',change:'提出变更'};
const routeTitle=()=>routeLabels[ui.route]||routeLabels.auto;
const topicText='上周华东地区的退货率是多少？和前一周比怎么样？';
const orderText='请查清华东退货率上升的原因，明天上午 10 点前给我一页报告，列出依据和改善建议。';
const metricText='上周华东 10,000 单，退货 800 笔，退货率 8%。前一周 10,000 单，退货 500 笔，退货率 5%。上升 3 个百分点。';
function messageRoute(r,raw){
  const route=devRoute(r,raw);if(route)return route;
  const body=raw.replace(/^>.*$/gm,'').replace(/「[^」]*」|“[^”]*”/g,'').trim();
  const names=r.members.filter(k=>body.toLowerCase().includes('@'+nameOf(k).toLowerCase()));
  const invited=names.filter(bot),policy=r.config.policy;
  const ref=body.match(/T-?(\d{3,})/i);
  const target=r.team?r:ref&&T(ref[1])?.team===r.id?T(ref[1]):null;
  const asks=/进度|进展|现在怎么样|怎么样了|到哪|状态|卡在|谁在|完成了[吗么]|结果呢|现在如何|完成情况|还差|在查什么|在做什么|需要我|做完|几成/.test(body);
  const condition=/不用|不必|不要|先别|无需|别建|暂不|先聊|先讨论|只讨论|别执行|不派工|等.+再|(?:通过|批准|确认)后再|如果|假如|先不|仅讨论|不(?:创建|新建|建)|是否(?:要|需要)?(?:创建|新建)/.test(body);
  const manual=ui.route||'auto',auto=manual==='auto';
  const silent={type:'silent',hint:'仅记录讨论 · 不派工'};
  if(manual==='silent'||!body||auto&&names.length&&!invited.length)return silent;
  if(!r.team&&(manual==='discuss'||auto&&!ref&&wantsDiscussion(body))){
    return {type:'discuss',hint:'创建任务 · 先讨论，暂不派工'};
  }
  if(discussing(r))return discussionRoute(r,body,manual,invited,asks);
  const deliverable=body.split(/[。！？!?\n]/).some(clause=>
    /帮我|给我|麻烦|请(?!问)|(?:明天|今天|下班)[^，,]{0,10}前/.test(clause)&&/(?:整理|输出|写|做|给|出一份|提供|生成)[^，,]*(?:报告|清单|方案|报表)/.test(clause));
  const intent=deliverable||/交办|(?:创建|新建|建)(?:一个|个|一项|项)?任务|安排.{0,8}(排查|核查|调研)|查清|查明|给.{0,8}结论|提交一份|生成.{0,8}报告|给.{0,12}报告|请.{0,5}修复|排查.{0,12}原因|分析.{0,12}原因/.test(body);
  const adjustment=/(加上|增加|改成|调整|改为|补上|改到|补查|追加|再看|加查|更换|多查|补充|纳入|顺便|前\s*\d+\s*款|拆成|新增)/.test(body);
  if(auto&&condition&&!asks)return silent;
  if(auto&&!r.team&&ref&&!asks&&/关联|补到|补充到|同步到|(?:给|向|为)\s*T-?\d+\s*补充/i.test(body)){
    const ok=target&&canRead(target)&&live(target)&&!target.archived;
    return {type:'link',target:ok?target:null,hint:ok?'补充到 T-'+target.id+' · 保留原任务':'无法补充到此任务，请核对编号或权限'};
  }
  const change=manual==='change'||auto&&target&&adjustment&&!condition&&!invited.length&&target.state==='active';
  const query=manual==='fast'||auto&&asks&&!invited.length;
  if(query||change)return {type:'lookup',query,change,target,ref:!!ref,hint:[query?'Teams 助手查进度':'',change?'变更提议 · 等待确认':''].filter(Boolean).join(' + ')};
  if(!r.team&&(manual==='new'||auto&&intent&&!condition&&!/(?:[?？]|[吗么呢][。！!]?)$/.test(body)))return {type:'new',invited,hint:'发送后将创建任务并立即执行 · 由团队分工'};
  if(auto&&!r.team&&r.id==='sales'&&!names.length&&/退货率|退货情况/.test(body))return {type:'metric',hint:'查询已有经营周报 · 不建任务'};
  if(r.team&&(!actionable(r)||!r.grant))return silent;
  const eligible=r.members.filter(bot).filter(k=>!(k==='lane'&&r.story?.phase!=='lane'));
  const match=/物流|延迟|售后/.test(body)?'pico':/数据|渠道|订单|退货/.test(body)?'atlas':'';
  const smart=eligible.includes(match)?match:eligible[0];
  const talk=manual==='turn'||/[?？]|请|帮|分析|麻烦|怎么看|建议|核实/.test(body);
  const ids=invited.length?invited:!talk?[]:manual==='turn'?[smart]:policy==='Leader 响应'?[r.config.lead]:
    policy==='智能路由'?[smart]:policy==='自主响应'?[...new Set([smart,...eligible])].slice(0,2):[];
  const agents=ids.filter(k=>k&&bot(k)&&r.members.includes(k));
  return agents.length?{type:'turn',target:agents,hint:'邀请 '+agents.map(nameOf).join('、')+' · 当前会话可见'}:
    {type:'silent',hint:talk?'仅讨论 · 可 @ 指定成员':silent.hint};
}
function respondMessage(r,m,route){
  if(devReply(r,m,route))return;
  if(route.type==='silent')return;
  if(route.type==='discuss'){
    const created=createDiscussion(r,discussionTitle(m.body)||'新讨论','',m);
    toast('已创建待启动任务 T-'+created.id);return;
  }
  if(discussing(r)&&route.type!=='lookup')return discussionReply(r,m,route);
  const t=route.target;
  if(route.type==='metric'){
    post(r,'cimi',metricText,{fast:true,metric:true});return;
  }
  if(route.type==='lookup'){
    if(route.query){
      const list=t?[t]:route.ref?[]:taskList(r).filter(live);
      const text=list.map(task=>{
        if(!canRead(task))return 'T-'+task.id+' · 请先核对授权';
        const latest=task.log.find(a=>a.kind!=='查询')?.time||task.messages.filter(x=>x!==m&&!x.fast).at(-1)?.time||'暂无';
        const focus=task.steps.filter(s=>s.who&&m.body.toLowerCase().includes(nameOf(s.who).toLowerCase()));
        const details=focus.length?focus.map(s=>nameOf(s.who)+' · '+s.name+' · '+stepState(task,s)).join('，'):currentTip(task);
        return 'T-'+task.id+' '+task.name+' · '+stateOf(task)+'\n'+details+'\n最近记录 '+latest+' · '+(todos(task).find(a=>a.handler===me())?.title||'暂无需要你处理的事项');
      });
      post(r,'cimi',text.join('\n\n')||'当前范围没有匹配的任务。',{fast:true});
      log(r,'读取已有进度，未邀请成员','查询');
    }
    if(route.change){
      if(!t||!canRead(t)||!actionable(t))return post(r,'cimi','请指定有权调整的进行中任务。');
      if(!r.team)appendSource(t,m,r);
      proposeChange(t,m);
    }
    return;
  }
  if(route.type==='link'){
    if(!t||!canRead(t)||!live(t))return post(r,'cimi','未补充信息。请从消息菜单选择「补充到已有任务」，再核对任务编号。');
    appendSource(t,m,r);return;
  }
  if(route.type==='new'){
    for(const k of route.invited||[])post(r,k,'收到，我会在任务会话里跟进团队分工。',{reply:m.id});
    if(isEastOrder(r,m.body)&&supportsAnalysis(r))return createJourney(r,m);
    const title=r.members.reduce((body,k)=>body.replace('@'+nameOf(k),''),m.body).slice(0,42).trim()||'新的协作任务';
    createWork(r,{name:title,goal:m.body,owner:me(),reviewer:me(),expected:'任务交付报告'},m);
    toast('已建立任务会话，分工可在会话中查看');return;
  }
  route.target.forEach(k=>{
    if(r.id==='108'&&k==='probe'&&/验证|测试|回归/.test(m.body)){
      const n=Number(m.body.match(/v(\d+)/i)?.[1]||version(r).n),v=r.versions.find(x=>x.n===n);
      if(!v)return post(r,k,'尚未收到这个版本。');
      const record=runCheck(r,v,'公开 @');
      if(record)post(r,k,'v'+n+' 的验证已登记。本次请求沿用同一条记录。');return;
    }
    if(k==='lane'&&r.story?.phase!=='lane')return post(r,'cimi','Lane 的专项复核已结束。再次邀请需要重新授权。');
    if(r.team&&!consume(r,k,'群内定向邀请'))return;
    if(!r.team)log(r,nameOf(k)+' 在团队讨论中响应 · 不建立独立任务','消息');
    if(k==='atlas'&&r.id==='sales'&&/退货|区域/.test(m.body))post(r,k,metricText,{metric:true});
    else if(r.story&&k==='echo'&&r.story.phase==='research')post(r,'cimi','邀请已送达。Echo 正在汇总材料，进度可直接查询。');
    else if(r.story&&k==='pico')post(r,k,'我会核对配送记录。延迟和退货同时出现，还需要排除商品和线路差异。');
    else post(r,k,r.team?'收到。我会结合「'+r.name+'」的现有证据跟进。':'我负责'+people[k].role+'。需要持续跟进时，可以创建任务或补充到已有任务。');
  });
}
