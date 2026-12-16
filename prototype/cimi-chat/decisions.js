'use strict';

// 一个待办只占用一个输入位。按身份和决定保存临时说明，切换页签不丢失。
const noteDrafts=new Map();
const noteKey=key=>me()+'/'+key;
const takeNote=key=>(noteDrafts.get(noteKey(key))||'').trim();
function decisionFrame(kind,title,body,actions,key,reject='',rejectText='退回修改'){
  const note=reject?'<input id="decisionNote" data-note="'+esc(key)+'" value="'+esc(noteDrafts.get(noteKey(key)))+
    '" aria-label="纠偏说明" placeholder="退回时可附一句纠偏说明" maxlength="320">':'';
  return '<div class="compose-area deciding"><section class="decision" data-decision="'+esc(key)+'" aria-label="'+esc(kind)+'">'+
    '<div class="decision-content scroll" data-keep="decision-'+esc(key)+'">'+
    '<div class="decision-title">'+icon('CircleDot',16)+'<small>'+esc(kind)+'</small><b>'+esc(title)+'</b></div>'+
    body+note+'</div><div class="decision-actions button-row">'+(reject?action(reject,rejectText,'','reject-note'):'')+actions+'</div></section></div>';
}
function consensusBody(t){
  const snapshot=t.frozen||t,note=t.frozen?t.frozen.note:t.revisionNote;
  return line('目标',esc(snapshot.goal))+line(t.frozen?'已确认口径':'拟定口径',esc(snapshot.rule||couponRule))+
    line('负责与验收',nameOf(snapshot.reviewer)+'负责验收，周航负责技术实现')+line('验收标准',esc(snapshot.criteria))+
    line('引用依据',esc(snapshot.evidence||'三档测算 · Atlas 对 PricingPipeline 的核查'))+
    (note?line('修订要求',esc(note)):'');
}
function devDecision(t,a){
  const yes='devYes '+a.id,no='devNo '+a.id;
  if(a.kind==='consent'){
    const pre=t.dev==='range';
    return decisionFrame('共识卡',pre?'确认首批灰度范围':'优惠券叠加重构',pre?
      prose('首批开放 5% 自营订单，排除跨境与第三方店铺。林越负责验收，周航跟进回归。')+(t.revisionNote?line('修订',esc(t.revisionNote)):''):
      consensusBody(t),spacer+prime(yes,pre?'确认共识':'确认并派发执行','Check'),a.id,no);
  }
  if(a.kind==='merge'){
    const v=version(t);
    return decisionFrame(t.dev==='pr'?'Code Review':'交付验收',v.name+' · v'+v.n,
      '<div class="evidence">'+icon('CircleCheck',16)+esc(v.tests)+'</div>',
      (showingDiff(t)?'':link('diff '+t.id,'查看 Diff','CodeXml'))+spacer+prime(yes,t.dev==='coupon'?'正式验收并结项':'验收并合入','Check'),a.id,no);
  }
  if(a.kind==='promote'){
    const choices=t.candidates.map(m=>box('promoteTopic',m.key,'<span><b>'+esc(m.title)+' · '+m.authority+'</b>'+
      '<span>'+esc(m.body)+'</span><small>'+(m.key==='stack'?'新增 · 与旧单券假设并列，待核对':'新增 · 无相同条目')+' · '+esc(m.source)+'</small></span>',
      !t.excluded?.includes(m.key))).join('');
    return decisionFrame('结项 Dreaming','项目记忆晋升建议卡',choices,spacer+prime(yes,'确认沉淀到项目记忆','BookOpen'),a.id,no,'仅归档');
  }
  if(['resolve','recheck'].includes(a.kind)){
    const compare=(m,name)=>'<div><small>'+name+'</small><b>'+esc(m.title)+'</b>'+prose(m.body)+topicSource(m)+'</div>';
    const body='<div class="comparison">'+compare(t.priorTopic,'旧规则 · 生效中')+compare(t.candidate,'新口径 · 待确认')+'</div>';
    const act='resolveMemory '+a.id+' ';
    return decisionFrame('夜梦 Dreaming',a.kind==='resolve'?'记忆冲突待确认卡':'复核候选口径',body,
      a.kind==='resolve'?link(act+'talk','进入项目群讨论')+spacer+prime(act+'new','以新口径覆盖并归档旧规则'):
      spacer+prime(act+'resend','交陈明确认'),a.id,act+(a.kind==='resolve'?'old':'withdraw'),a.kind==='resolve'?'保留旧规则并通知林越复核':'撤回新口径');
  }
  return '';
}
function legacyDecision(t,a){
  const type=a.kind,v=version(t),review=type==='review'&&t.story,detail=a.detail||v?.criteria||t.criteria;
  const inspect=review?(ui.preview?.kind==='version'?'':link('version '+t.id+' '+v.n,'查看版本','FileText')):link('todo '+a.id,'查看依据','ArrowUpRight');
  const labels={review:'通过验收',pack:'业务通过',grant:'恢复授权',handoff:'接受交接',stage:'确认放行',weeks:'确认调整',scope:'确认调整',expert:'邀请 Lane 复核'};
  const quick=labels[type];
  const button=review?prime('acceptReport '+t.id+' '+v.n,'验收通过 v'+v.n):quick?prime('legacyYes '+a.id,quick):prime('todo '+a.id,'处理待办');
  const body=prose(type==='grant'?'仅恢复当前任务的只读授权。':type==='pack'?'确认本轮业务交付，退回将发起返工委托。':detail);
  return decisionFrame('待你决定',a.title,body,(quick?inspect:'')+spacer+button,a.id,quick?'legacyNo '+a.id:'',review?'退回修改':'退回');
}
function decisionFor(r){
  const t=focusedWork(r)||r.team&&r;
  if(t&&live(t)&&owned(t)&&t.state!=='paused'){
    const a=todos(t).find(a=>a.handler===me()&&(a.kind==='grant'||t.grant)&&!['implementation','handover'].includes(a.kind));
    const preview=ui.preview;
    if(a?.version&&preview?.kind==='version'&&preview.k===t.id&&Number(preview.x)!==Number(a.version)){
      return decisionFrame('历史版本','当前正在回看 v'+preview.x,prose('这版仅供对照。切回待验收版本后再决定。'),
        spacer+action('version '+t.id+' '+a.version,'查看待验收 v'+a.version,'FileText'),a.id);
    }
    if(a)return t.dev&&['consent','merge','promote','resolve','recheck'].includes(a.kind)?devDecision(t,a):legacyDecision(t,a);
  }
  const rule=currentRule(r);
  return rule&&owned(r)&&!r.archived?routineCard(rule):'';
}
function legacyResolve(a,yes){
  if(!a||a.answer||me()!==a.handler)return toast('已由其他成员处理');
  const t=T(a.tid),reason=takeNote(a.id);
  if(a.kind==='review'&&t.story&&!yes){openSheet('editReview',t.id,a.version);if(reason&&el('reason'))el('reason').value=reason;return}
  if(['scope','weeks','expert'].includes(a.kind)){
    if(owned(t)&&actionable(t)&&canRead(t)&&applyJourneyDecision(a,yes,reason))done('已记录本次决定',true);
    return;
  }
  if(!yes&&!reason){el('decisionNote')?.focus();return toast('请填写退回意见')}
  decide(a,yes,reason);
}
function devResolve(a,yes){
  if(!a||a.answer||a.handler!==me())return toast('当前待办不可处理');
  const t=T(a.tid),v=version(t),reason=takeNote(a.id),r=roomFor(t);
  if(!canProgress(t)||!owned(t)||a.version&&a.version!==v?.n)return toast('版本或授权已更新，请重新核对');
  if(a.kind==='promote'){
    if(yes)return acceptPromotion(t,a);
    closed(a,'仅归档 '+reason);return archiveSpecialist(t,'未晋升项目记忆');
  }
  if(!yes){
    closed(a,'退回修改'+(reason?' · '+reason:''));t.revisionNote=reason;
    post(r,me(),'退回修改'+(reason?' · '+reason:''),{devTask:t.id});
    t.phase='changes';t.state='active';if(v)v.state='returned';
    log(t,'待按意见更新 · 保留已退回记录','修订');
    post(r,a.kind==='consent'?'echo':'nova','已保留原记录和退回意见。可以继续补充，或按意见生成修订版。',{devTask:t.id});
    return done('',true);
  }
  if(a.kind==='consent'){
    closed(a,'共识确认');captureFact(t,'decision',t.dev==='range'?t.criteria:couponRule,'consensus');
    if(t.dev==='range')return archiveSpecialist(t,'首批灰度范围已确认');
    dispatchCoupon(t);
  }else if(a.kind==='merge'){
    closed(a,'验收通过 v'+v.n);v.state='accepted';t.risk='';
    captureFact(t,'fact',v.tests,'verified');
    if(t.dev==='coupon'){
      t.phase='dream';t.state='waiting';t.run={kind:'dream',until:Date.now()+1800};
      if(t.includeTip)captureFact(t,'pitfall',snapshotRule,'verified');
      post(r,'probe','交付已验收。正在从已确认的结论和回归证据中提炼项目记忆。');
    }else{
      t.phase='done';finishTask(t);t.archived=true;
      post(r,'probe','已验收并合入，任务归档。可以在交付物中回看本次版本。',{devTask:t.id,showDiff:t.id});
      if(G(t.team).parent){G(t.team).archived=true;G(t.team).enabled=false}
      toast('已合入 · 任务归档');
    }
  }
  done('',true);
}
function reviseDev(t){
  if(!canProgress(t)||t.phase!=='changes')return;
  const v=version(t);
  if(!v){
    t.phase='consensus';t.state='waiting';
    post(roomFor(t),'echo','已将修订要求附入共识卡，请再次确认。',{consensus:t.id});
    req(t,'consent','复核修订后的共识',t.owner);
  }else{
    const diff=copy(v.diff);
    if(t.dev==='quick'&&/旧列|旧模板|列序|顺序/.test(t.revisionNote))diff.at(-1).push('+ assert.Equal(t, previous, row[:len(previous)])');
    if(t.dev==='coupon'&&/历史|快照|老订单/.test(t.revisionNote))diff.at(-1).push('+ testSnapshotReplay(t, 2)');
    const next=addDiff(t,diff,v.tests.replace(/ · 修订复测$/,'')+' · 修订复测',v.author);
    next.revision=t.revisionNote;t.phase='review';t.state='review';
    post(roomFor(t),'probe','已按退回意见重新提交 v'+next.n+'，请对照原意见复核。',{showDiff:t.id,devTask:t.id,process:['复核修订要求','执行回归']});
    req(t,'merge','验收修订版 · '+t.name,t.reviewer,next.n);
  }
  done('',true);
}
document.addEventListener('input',e=>{
  if(e.target.dataset.note)noteDrafts.set(noteKey(e.target.dataset.note),e.target.value);
});
document.addEventListener('change',e=>{
  if(e.target.name==='promoteTopic'){
    const t=focusedWork(context());
    if(t?.phase==='promote'){t.excluded=t.candidates.map(m=>m.key).filter(k=>!checked('promoteTopic').includes(k));save()}
  }
});
