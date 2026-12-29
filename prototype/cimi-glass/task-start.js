'use strict';

// 启动方式只决定何时分工。团队的协调角色和工作项执行人分别保存。
function startOptions(pending){
  const option=(value,title,detail,i,selected)=>'<label><input type="radio" name="startMode" value="'+value+'" '+(selected?'checked':'')+'>'+
    '<span>'+icon(i,16)+'<b>'+title+'</b><small>'+detail+'</small></span></label>';
  return '<fieldset class="start-options"><legend>启动方式</legend>'+
    option('now','立即执行','创建后开始分工','Play',!pending)+option('discuss','先讨论','创建任务，暂不派工','MessageCircle',pending)+'</fieldset>';
}
const isDiscussionMode=()=>checked('startMode')[0]==='discuss';
function syncStartMode(){
  const pending=isDiscussionMode();
  el('discussionFields').hidden=!pending;
  el('executionFields').hidden=pending;
}
function changeIssueTeam(g){
  const prior=['subject','goal','background','expected','criteria','due','priority'].map(k=>[k,el(k)?.value]);
  const mode=checked('startMode')[0];
  el('issueFields').innerHTML=issueFields(g,null,ui.sheet.kind==='delegate');
  for(const [k,value] of prior)if(value!=null&&el(k))el(k).value=value;
  if(mode){$('input[name="startMode"][value="'+mode+'"]').checked=true;syncStartMode()}
}
const coordination=r=>r.config.lead?nameOf(r.config.lead)+(bot(r.config.lead)?'（Leader Agent）':'（协调人）'):'无固定协调人';
function executionFields(r,src,east){
  const team=r.team?G(r.team):r;
  return '<p class="assignment-hint" id="assignmentHint">'+esc(assignmentHint(team,r.config))+'</p>'+
    area('目标和范围','goal',src,'描述要解决的问题、约束或期望结果',2)+
    pair(input('期望交付物','expected',east?'华东退货分析报告':'成果报告'),select('协作验收人','reviewer',chosenUsers(r.members.filter(human)),me()))+
    pair(input('截止日期','due',dateStr(1),'','date'),select('优先级','priority',priorities))+
    area('验收条件','criteria','按约定范围交付，保留依据，经指定验收人确认。','',2)+
    select('流程编排','workflow',[['default',r.config.label+' v'+r.config.rev+(r.team?' · 当前任务':' · 团队默认')],...presetsList()]);
}
function executionPlan(r,name){
  const pick=val('workflow');
  if(!val('expected')||!val('criteria'))return toast('请填写期望交付物和验收条件');
  if(!r.members.includes(val('reviewer'))||!human(val('reviewer')))return toast('请重新选择验收人');
  const cfg=pick==='default'?copy(r.config):applyStages(r.config,pick,r.members);
  return {name,goal:val('goal')||name,owner:me(),reviewer:val('reviewer'),due:val('due'),priority:val('priority'),
    expected:val('expected'),criteria:val('criteria'),config:cfg};
}
function usesAnalysis(r,plan){
  const base={id:r.team||r.id,config:plan.config,members:r.members.filter(k=>!r.discussionGuests?.includes(k)),roles:r.roles};
  return supportsAnalysis(base)&&isEastOrder(base,plan.name+' '+plan.goal);
}
function wantsDiscussion(text){
  const deferred=/(?:等|待|以后|之后|通过后|确认后)[^。！？\n]*再(?:去|来|单独|另外)?(?:建|开|创建|新建|拉)|(?:不(?:要|用|必|需要)?|别|无需)(?:单独|另外)?(?:开(?!工)|建|创建|新建|拉)/;
  if(deferred.test(text)||/如果|假如|是否(?:要|需要)?(?:开|建|创建|新建)|[?？]|吗[。！]?$/.test(text))return false;
  const open=/(?:开|创建|新建|建|拉)[^，,。；;\n]{0,24}(?:任务|会话|讨论群|群聊)|(?:开|发起)(?:一)?[个次场]?讨论|单独(?:开|聊|讨论)/.test(text);
  if(!open)return false;
  if(/先讨论|先聊|(?:暂时?|先)?(?:不|别|不用|不要)(?:执行|派工|开工|启动)/.test(text))return true;
  return !/立即执行|直接执行/.test(text)&&/(?:单独|专门)(?:聊|讨论)|(?:任务|会话|群聊|讨论群)[，,：:\s]*(?:我们|一起)?(?:讨论|聊聊)|(?:开|发起)(?:一)?[个次场]?讨论/.test(text);
}
function discussionTitle(text){
  const quoted=text.match(/[「“《"]([^」”》"]+)[」”》"]/);
  const title=quoted?.[1]||text.replace(/^(?:请|我们|帮我|麻烦)?(?:单独|另外)?(?:开|创建|新建|建|拉|发起)(?:一)?[个项次场]?(?:独立|新的?|单独的?)?(?:任务会话|任务|会话|讨论群|群聊)?[，,：:\s]*/,'')
    .replace(/^(?:先|暂时?)?(?:不|不用|不要|别)(?:执行|派工|开工)[，,。；;\s]*/,'')
    .replace(/^(?:我们)?(?:单独|先)?(?:讨论|聊聊|聊)(?:一下|下)?[，,：:\s]*/,'')
    .replace(/[，,。；;！\s]*(?:先不|先别|先讨论|暂不|不用执行|不派工|等.{0,15}再执行).*$/,'').replace(/[，,。！\s]+$/,'');
  return title.trim().slice(0,60);
}
function createDiscussion(g,name,background,m,extra=[]){
  const t=createWork(g,{name,goal:background||name,owner:me(),reviewer:'',due:'',priority:'',expected:'',criteria:'',
    startMode:'discuss',state:'pending'},m,extra);
  if(!m&&background&&background!==name)post(t,me(),background,{discussionBackground:true});
  post(t,'cimi','可以在这里讨论「'+name+'」。需要成员发表意见时，请在消息里 @ 对方。');
  log(t,'先讨论，等待发起人决定是否执行','讨论');
  return t;
}
function discussionSheet(kind,k){
  const t=T(k);
  if(!canStart(t))return;
  if(kind==='startTask')return dialog('开始执行',summary(t)+
    '<p class="start-note">沿用 T-'+t.id+' 的会话、成员和资料。</p>'+
    executionFields(t,t.goal===t.name||wantsDiscussion(t.goal)?t.name:t.goal,t.team==='sales'&&/华东.*退货/.test(t.name)),
    confirmBar('confirmStart '+k,'确认开始执行'),true);
  if(kind==='endDiscussion')return dialog('结束讨论',summary(t)+area('讨论结论（选填）','conclusion','','例如，维持现有统计口径。')+
    tip('结束后会话只读，可回看讨论和资料。不会生成交付物或验收待办。'),confirmBar('confirmEnd '+k,'确认结束'));
  if(kind==='inviteDiscussion'){
    const candidates=catalog.filter(z=>!t.members.includes(z)&&!people[z].locked);
    return dialog('邀请成员',summary(t)+tip('受邀成员可以查看已有讨论和附件，不会自动获派工作。团队名单保持不变。')+
      (candidates.length?peopleGrid(candidates,[],'discussMember'):prose('暂无其他可邀请的成员。')),
      candidates.length?confirmBar('addDiscussMembers '+k,'确认邀请'):back());
  }
}
function recordDecision(t,body){
  t.decisions.unshift({body:nameOf(me())+' · '+body,time:now(),kind:'决定'});
  log(t,body,'决定');
}
function launchDiscussion(t,plan){
  if(!canStart(t)||!plan)return false;
  // 只更新执行所需字段，沿用原任务的成员、消息、文件和配置版本。
  t.discussionGoal=t.goal;
  Object.assign(t,plan,{state:'active'});
  recordDecision(t,'确认开始执行 · '+t.goal);
  post(t,'cimi',nameOf(me())+' 已启动任务 T-'+t.id+'。目标为「'+t.goal+'」。');
  if(usesAnalysis(t,t))startAnalysis(t);else assignTeamWork(t);
  return true;
}
function discussionAction(cmd,k){
  if(!['startTask','endDiscussion','inviteDiscussion','confirmStart','confirmEnd','addDiscussMembers','summarizeDiscussion'].includes(cmd))return false;
  const t=T(k);
  if(cmd==='summarizeDiscussion'){
    if(discussing(t)&&canRead(t)&&context()===t){summarizeDiscussion(t);refresh(true)}
    return true;
  }
  if(!canStart(t)){toast('仅待启动任务的发起人可操作');return true}
  if(['startTask','endDiscussion','inviteDiscussion'].includes(cmd)){openSheet(cmd,k);return true}
  if(cmd==='addDiscussMembers'){
    const invited=checked('discussMember').filter(z=>catalog.includes(z)&&!people[z].locked&&!t.members.includes(z));
    if(!invited.length){toast('请选择需要邀请的成员');return true}
    t.members.push(...invited);
    (t.discussionGuests??=[]).push(...invited);
    const body=invited.map(nameOf).join('、')+' 已加入本次讨论';
    post(t,'cimi',body);log(t,body,'成员');done('已邀请成员',true);return true;
  }
  if(cmd==='confirmStart'){
    const plan=executionPlan(t,t.name);
    if(!launchDiscussion(t,plan))return true;
  }else{
    t.conclusion=val('conclusion');
    const body='讨论已结束'+(t.conclusion?' · '+t.conclusion:'，无需启动执行。');
    recordDecision(t,body);post(t,'cimi',body);
    finishTask(t,'closed');
  }
  ui.preview=null;ui.sideTab='summary';ui.tab='chat';ui.route='';
  done(stateOf(t)+' · T-'+t.id,true);return true;
}

function discussionRoute(t,body,manual,invited,asks){
  const quoteOnly={type:'silent',hint:'保留讨论 · 不派工'};
  if(manual==='fast'||(asks&&!invited.length))return {type:'lookup',query:true,target:t,hint:'查询本次讨论进度'};
  if(/^(?:@\S+\s+)?(?:请|帮我)?(?:总结|汇总|梳理|整理)(?:一下|下)?(?:目前|当前|刚才|这次|本次|以上|一下|的|我们|一下目前)*(?:讨论|意见|共识)/.test(body)){
    return {type:'summary',hint:'整理已有发言，不启动任务'};
  }
  const instruction=/^(?:请|现在|确认|可以|立即|现在就)*(?:开始执行|立即执行|启动任务|开始分工)|^(?:请|我们|那就|就)*(?:按|根据|就按|照).{0,30}(?:讨论|方案|结论|共识|计划|这个|刚才).{0,30}(?:开始执行|执行吧|开始做|制定|交付|提交|出一份|整理一份|给我一份)/.test(body);
  const tentative=/(?:开始执行|立即执行|启动任务|开始分工)(?:之?[前后]|时|的|需要|会|意味着)|[?？]|不(?:要|用|必|许|需要|着急|急|再|执行|启动)|(?:先|暂|还|暂时)不|别|如果|假设|假如|等.+再|之后再|仅讨论|先讨论|再讨论|考虑|是否|能否|建议|吗[。！]?$/.test(body);
  if(manual==='auto'&&instruction&&!tentative&&!invited.length){
    return canStart(t)?{type:'start',hint:'发送即确认开始执行 T-'+t.id+'，沿用当前会话'}:
      {type:'silent',hint:'仅发起人能启动任务，本条保留在讨论中'};
  }
  const member=t.members.find(bot);
  const target=invited.length?invited:manual==='turn'&&member?[member]:[];
  return target.length?{type:'opinion',target,hint:'邀请 '+target.map(nameOf).join('、')+' 发表意见 · 不派工'}:quoteOnly;
}
function summarizeDiscussion(t){
  const points=t.messages.filter(m=>m.from!=='cimi'&&m.body&&!m.summaryRequest&&!m.source&&!m.discussionBackground);
  const lines=points.slice(-6).map(m=>'· '+nameOf(m.from)+'　'+m.body.slice(0,110)+(m.body.length>110?'…':''));
  const text=lines.length?'「'+t.name+'」讨论摘录（最近 '+lines.length+' 条）\n'+lines.join('\n'):'还没有可整理的发言。可以先提出想法或 @ 成员。';
  post(t,'cimi',text,{fast:true});log(t,'整理已有讨论，未派工','讨论');
}
function discussionReply(t,m,route){
  if(!discussing(t)||!canRead(t))return;
  if(route.type==='summary'){m.summaryRequest=true;return summarizeDiscussion(t)}
  if(route.type==='opinion'){
    for(const k of route.target){
      const text=k==='atlas'&&/促销|双十二|折扣/.test(t.name+m.body)?'建议先比较去年同期的毛利和复购率，再决定是否全场打折。':
        k==='atlas'&&/换货|退货/.test(t.name+m.body)?'建议把换货单和实际退款分列，先核对分母是否都是签收订单。':
        k==='pico'?'运营侧建议先确认影响范围、库存和售后承接能力。':
        '从'+people[k].role+'的角度，建议先明确「'+t.name+'」要解决的问题和判断标准。';
      post(t,k,text);log(t,nameOf(k)+' 参与讨论，未分配工作项','讨论');
    }
    return;
  }
  if(route.type!=='start'||!canStart(t))return;
  const goal=m.body.replace(/^(?:请|确认|现在|可以|立即)*(?:开始执行|立即执行|启动任务|开始分工)[，,。！：:\s]*/,'')||t.name;
  const due=/后天/.test(goal)?dateStr(2):/明天/.test(goal)?dateStr(1):/今天/.test(goal)?dateStr():'';
  const dueTime=goal.match(/(?:上午|下午|晚上|中午)?\s*\d{1,2}(?:点(?:半|\d{1,2}分)?|:\d\d)|上午|下午|中午|晚上/)?.[0].trim()||'';
  const expected=goal.match(/执行计划|分析报告|报告|方案|清单|计划|报表/g)?.at(-1)||'任务成果';
  launchDiscussion(t,{goal,due,dueTime,reviewer:t.owner,priority:'普通',expected,config:t.config,
    criteria:'按本次执行要求交付，附上依据，由发起人确认。'});
  if(ui.sheet)closeAll();ui.sideTab='summary';
}

function discussionBar(t){
  const action=canStart(t)?link('endDiscussion '+t.id,'结束讨论')+prime('startTask '+t.id,'开始执行','Play'):
    '<small>由'+esc(nameOf(t.owner))+'决定是否执行</small>';
  return '<div class="attention discussion-bar">'+icon('MessageCircle',15)+
    '<span class="cut fill">先讨论 · 暂未派工</span>'+action+'</div>';
}
function discussionDetails(t,tab){
  const invite=canStart(t)?link('inviteDiscussion '+t.id,'邀请成员','UserRoundPlus'):'';
  if(tab==='log')return '<section>'+sect('关键动态',link('tab events','全部记录'))+timeline(t.log.slice(0,10))+'</section>';
  if(tab==='context')return contextPanel(t);
  if(tab==='files')return '<section>'+sect('讨论资料',link('tab files','工作区'))+
    (t.files.map(f=>fileLink(t,f)).join('')||'<small>会话中的附件会保存在这里。</small>')+'</section>';
  if(tab==='people')return '<section>'+sect('本任务成员 · '+t.members.length,invite)+t.members.map(k=>teamMember(t,k)).join('')+'</section>';
  return '<section class="meta">'+sect('讨论主题')+prose(t.name)+
    (t.goal!==t.name?prose(t.goal):'')+line('发起人',personBtn(t.owner,t))+
    line('参与成员',btn('detail people',members(t.members,4,24)+icon('ChevronRight',13)))+
    line('来源',link('source '+t.id,G(t.team).name,'CornerUpLeft'))+'</section>'+
    (discussing(t)?'<section>'+sect('参与讨论',invite)+
      '<p class="muted">用 @ 邀请成员发表意见。发起人确认开始执行后，团队会自行分工。</p></section>':
      '<section>'+sect('讨论结论')+prose(t.conclusion||'本次讨论已结束，未启动执行。')+'</section>');
}
