'use strict';
const val=k=>el(k)?.value?.trim()||'';
const checked=k=>$$('input[name="'+k+'"]:checked').map(e=>e.value);
const projects=(pack=false)=>D.groups.filter(g=>g.enabled&&!g.archived&&owned(g)&&(!pack||g.pack));
function issueDraftKey(){
  if(ui.page==='desk')return 'desk';
  if(ui.page==='chat'&&!T())return ui.g;
  return '';
}
function issueFields(g,m,isPack,adding=false){
  const draft=issueDraftKey();
  const src=m?m.body:!isPack&&draft?D.drafts[draft]||'':'';
  const east=g.id==='sales'&&src===orderText;
  const pending=!isPack&&!adding&&(ui.route==='discuss'||!ui.route&&wantsDiscussion(src));
  const existing=adding?taskList(g).filter(t=>live(t)&&canRead(t)):[];
  const choose=m?heading('带入公共消息',boxes(g.messages.filter(z=>z!==m&&z.body).slice(-8).reverse().map(z=>box('sourceMsg',z.id,'<span class="cut">'+esc(nameOf(z.from)+' · '+z.body)+'</span>')))):'';
  const fields=adding?
    select('选择已有任务','relation',[['','请选择本团队的任务'],...existing.map(t=>[t.id,'T-'+t.id+' · '+t.name])])+
    area('补充说明','more',m?'':src,m?'可补充说明，也可只带入上面的消息':'要补充哪些信息？')+
    tip('补充内容在公共讨论和所选任务中可见，保留原任务编号。'):
    (isPack?pair(input('Pack 项目','packID','PK-388'),input('委托编号','delegation','DL-'+(D.serial+1))):startOptions(pending))+
    select('会话响应方式 · 仅限本任务','roomPolicy',policies.filter(p=>p!=='Leader 响应'||g.config.lead),g.config.policy)+
    input('任务名称','subject',east?'华东退货原因分析':pending?discussionTitle(src):src.replace(/@\S+\s*/g,'').slice(0,40),'想讨论或完成什么？')+
    '<div id="discussionFields"'+(pending?'':' hidden')+'>'+area('讨论背景（选填）','background',src,'可以只填写上面的任务名称',2)+
      '<p class="start-note">先创建任务会话。可以邀请成员、上传资料，讨论后再决定是否执行。</p></div>'+
    '<div id="executionFields"'+(pending?' hidden':'')+'>'+executionFields(g,src,east)+'</div>';
  return (m?tip(nameOf(m.from)+' · '+(m.body||'附件')):'')+fields+
    (choose?'<details><summary>同时带入其他消息</summary>'+choose+'</details>':'')+
    (g.files.length?'<details><summary>引用指定版本的团队资料</summary>'+boxes(g.files.map(f=>box('refs',f.id,esc(f.name+' · v'+f.n))))+'</details>':'');
}
function moreForms(kind,k,x){
  const t=T(k),g=G(k);
  if(['issue','delegate','addToTask'].includes(kind)){
    const pack=kind==='delegate',adding=kind==='addToTask',gs=projects(pack);
    const group=ui.page==='desk'?ui.deskTeam:ui.g;
    const current=gs.find(z=>z.id===group)||(ui.page==='chat'?null:gs[0]);
    if(!current)return dialog('暂无可用团队',tip('请确认已加入团队，且团队已启用。'),spacer+action('page teams','团队管理'));
    const m=k&&current.messages.find(z=>z.id===k);
    if(adding&&!taskList(current).some(t=>live(t)&&canRead(t)))return dialog('补充到已有任务',tip('当前团队没有你可以补充的任务。'),spacer+action('close','返回'));
    return dialog(pack?'Cimi Pack · 发起委托':adding?'补充到已有任务':'创建任务',
      (!m&&ui.page!=='chat'?select('接收团队','groupKey',gs.map(z=>[z.id,z.name]),current.id):row(groupMark(current),'<b>'+esc(current.name)+'</b>',spacer,label('公共讨论','active')))+
      '<div id="issueFields">'+issueFields(current,m,pack,adding)+'</div>',confirmBar('doIssue',pack?'确认委托':adding?'确认补充':'创建任务'),true);
  }
  if(kind==='supplement')return dialog('补充信息',summary(t)+area('补充内容','body','','补充信息会同步到公共讨论和任务会话。')+tip('如需更改正式验收条件，请进入任务设置并确认受影响范围。'),confirmBar('sendMore','补充到任务'));
  if(kind==='manage'&&discussionOnly(t))return dialog('任务设置',summary(t)+heading('讨论主题',prose(t.goal))+
    line('发起人',personBtn(t.owner,t))+line('启动方式','先讨论')+tip(discussing(t)?'开始执行时再确认目标、期限和验收要求，由团队安排分工。':'讨论已结束，记录仅供回看。'),
    spacer+(canStart(t)?action('inviteDiscussion '+k,'邀请成员','UserRoundPlus'):''));
  if(kind==='manage'){
    if(!actionable(t))return dialog('任务设置',summary(t)+tip(live(t)?'任务当前不可编辑。恢复执行后可调整设置。':'任务已结束，以下设置只供回看。')+
      heading('任务目标',prose(t.goal))+line('业务负责人',esc(nameOf(t.owner)))+line('协作验收人',esc(nameOf(t.reviewer)))+
      line('截止日期',esc(t.due))+line('优先级',esc(t.priority))+heading('验收条件',prose(t.criteria)));
    const base=G(t.team),possible=[...new Set([...t.members,...base.members,...catalog.filter(bot)])];
    return dialog('任务设置',summary(t)+area('任务目标','goal',t.goal,'',2)+
      pair(input('截止日期','due',t.due,'','date'),select('优先级','priority',priorities,t.priority))+
      pair(select('业务负责人','owner',chosenUsers(possible.filter(human)),t.owner),select('协作验收人','reviewer',chosenUsers(possible.filter(human)),t.reviewer))+
      heading('任务参与者 · 可从 Agent Hub 临时加入',peopleGrid(possible,t.members,'roster',[me()]))+
      select('流程编排','workflow',[['default','保持当前 · '+t.config.label+' v'+t.config.rev],['group','改用团队默认 · v'+base.config.rev],...presetsList()])+
      area('验收条件','criteria',t.criteria,'',2)+
      heading('需要重新核验的工作',boxes(t.steps.map(s=>box('impact',s.id,esc(s.name)))))+
      input('变更依据','reason','','变更编排、职责或验收条件时必填')+
      tip('影响范围由当前负责人确认。只重开所选工作及其后续依赖，保留原始证据。变更编排将从首阶段重新确认。'),confirmBar('updateTask','确认变更'),true);
  }
  if(kind==='control'&&discussionOnly(t))return dialog('运行与权限',summary(t)+sep+line('执行状态','未启动执行')+
    line('讨论成员',t.members.length+' 位')+tip('讨论期间没有派发工作项，也没有生成验收待办。')+
    (canRead(t)?heading('记录',timeline(t.log)):''),spacer+(ui.t===k&&ui.page==='chat'?'':link('task '+k,'任务会话','MessageCircle')));
  if(kind==='control'){
    const inRoom=ui.page==='chat'&&ui.t===k;
    const shortcuts='<div class="button-row run-links">'+(canRead(t)?link('members '+k,'参与成员','UsersRound')+
      (t.pack?link('pack '+k,'项目委托','Package'):link('source '+k,'来源消息','CornerUpLeft')):'')+'</div>';
    const buttons=owned(t)&&live(t)?(t.state==='paused'?prime('pause '+k,'恢复任务','Play'):action('pause '+k,'暂停','Pause'))+
      (t.fault==='denied'?action('retry '+k,'重新申请授权'):t.grant&&actionable(t)?action('revoke '+k,'撤回授权','ShieldCheck')+action('budget '+k,'模拟额度耗尽','Gauge'):'')+action('stop '+k,'取消任务','','danger'):'';
    return dialog('运行与权限',summary(t)+shortcuts+sep+line('任务授权',esc(t.grant?t.scope||'仅限任务工作区':'已隔离，禁止读取和发布'))+(canRead(t)?line('资源范围',esc(t.resource||'本任务文件与引用')):'')+
      line('执行轮次',t.turns+' 次 · 并发上限 '+t.config.parallel)+line('Token 用量',t.used.toLocaleString()+' / '+t.config.limit.toLocaleString())+
      `<progress max="${t.config.limit}" value="${t.used}"></progress>`+
      (t.fault?tip(currentTip(t)):'')+(canRead(t)?heading('事件订阅',t.subscriptions.map(s=>line(esc(s.name),nameOf(s.target)+' · '+(s.active?'订阅中':s.fired?'已触发':'已停止'))).join('')||'<small>无活动订阅</small>'):'')+
      '<div class="button-row">'+buttons+'</div>'+heading('执行轨迹',canRead(t)?timeline(t.log):tip('当前无权访问历史材料。')),(inRoom?'':link('task '+k,'任务会话','MessageCircle'))+(t.state==='active'||t.state==='paused'||t.fault==='denied'?'':mainAction(t)));
  }
  if(kind==='stop'||kind==='revoke'||kind==='budget')return dialog(({stop:'取消任务',revoke:'撤回任务授权',budget:'模拟运行预算耗尽'})[kind],summary(t)+tip(kind==='stop'?'将停止派发、撤销待办并保留历史记录。':kind==='revoke'?'停止读取和发布，隔离当前任务材料，生成授权复核待办。':'将阻塞调度，向业务负责人发起预算待办。')+input('操作说明','reason','','填写原因'),confirmBar('applyControl','确认操作'));
  if(kind==='enableFlow'){
    const e=ui.editor;
    return dialog('启用新版协作编排',line('团队',esc(g.name))+line('协作模式',esc(e.config.mode))+line('流程编排',esc(e.config.label)+' · v'+(g.config.rev+1))+line('响应策略',esc(e.config.policy))+line('协调成员',e.config.lead?nameOf(e.config.lead):'无固定负责人')+line('阶段数量',String(e.config.stages.length))+tip('已发起的任务仍使用各自快照。新交办的任务可选择此次发布的版本。'),confirmBar('activate','确认启用'));
  }
}
