'use strict';
// Super Cimi：个人工作助手。个人会话与团队公共讨论分开，涉及发到团队或启动任务前先确认。
const botQuickText={todos:'我现在有哪些待办？',progress:'我的任务进度怎么样？',reports:'帮我找最近的报告',help:'你能做什么？'};
function botThread(){
  D.botChats??={};
  return D.botChats[me()]??=[];
}
function botPush(msg){
  const m={id:id(),time:now(),...msg};
  botThread().push(m);save();return m;
}
function botText(s){return esc(s).replace(/\n/g,'<br>')}
function botOpenTasks(){
  return D.tasks.filter(t=>{const g=G(t.team);return !t.archived&&(t.members?.includes(me())||canRead(t)||!!g&&owned(g))});
}
function botTaskList(q){
  const ref=q.match(/T-?(\d{3,})/i);
  if(ref)return D.tasks.filter(t=>t.id===ref[1]);
  const terms=(q.match(/[\u4e00-\u9fa5A-Za-z]{2,}/g)||[]).filter(x=>!/进度|进展|状态|怎么样|如何|现在|我的|查看|查询|看看|任务|一下|最近|哪些|需要|处理/.test(x));
  const named=terms.length?botOpenTasks().filter(t=>terms.some(x=>t.name.includes(x)||G(t.team)?.name.includes(x))):[];
  if(named.length)return named.sort(taskOrder);
  return botOpenTasks().filter(live).sort(taskOrder).slice(0,6);
}
function botTeamFor(q){
  const groups=D.groups.filter(g=>g.enabled&&!g.archived&&owned(g));
  for(const g of groups){
    const short=(g.name||'').replace(/团队|组$/,'');
    if(q.includes(g.name)||(short.length>=2&&q.includes(short)))return g;
  }
  const hints={sales:/华东|退货|经营|销售|促销|双十二|周报|渠道|指标/,dev:/支付|超时|修复|代码|开发|接口|交易|回归/,buy:/供应商|准入|证照|采购|收款/,lab:/体验|产品|评审|访谈|设计/};
  for(const [key,re] of Object.entries(hints))if(re.test(q)){const g=groups.find(x=>x.id===key);if(g)return g}
  return null;
}
function botRouteLabel(g,route,force){
  if(force==='discuss'||route.type==='discuss')return '创建待启动任务，先讨论，暂不派工';
  if(route.type==='new')return '创建任务并立即执行，团队按职责分工';
  if(route.type==='metric')return '查询已有经营周报，不创建任务';
  if(route.type==='lookup')return route.change?'提出任务变更，等待确认':'查询任务进度，不派工';
  if(route.type==='link')return '补充到已有任务'+(route.target?' T-'+route.target.id:'');
  if(route.type==='turn')return '邀请成员在公共讨论中响应';
  return '发送到公共讨论，不创建任务';
}
function botAnalyze(text,userMsg){
  const q=text.trim();
  if(!q){botPush({from:'cimi',body:'想做什么直接告诉 Super Cimi 就可以。'});return}
  if(/^(你好|嗨|hi|hello|在吗)/i.test(q)||/你能做什么|可以做什么|怎么用|帮助/.test(q)){
    botPush({from:'cimi',body:'我是 Super Cimi，你的个人工作助手。\n· 查待办、看任务进度、找报告：直接出结果，不发到团队。\n· 启动任务或发到团队：我会先列出接收团队和要做的操作，等你确认后才发送。\n你想先做什么？',data:{type:'quick'}});
    return;
  }
  if(/待办|需要我处理|要我处理|我要处理|该我处理|我的事项/.test(q)&&!/任务进度|进度如何/.test(q)){
    const list=mine();
    botPush({from:'cimi',body:list.length?'你有 '+list.length+' 件事需要处理：':'当前没有需要你处理的待办。',data:{type:'todos',ids:list.map(a=>a.id)}});
    return;
  }
  const createVerbs=/帮我|请|麻烦|创建|新建|发起|交办|安排|整理|写|做|出|修复|排查|查清|分析|核对|跟进|准备|生成|提交|交给/.test(q);
  const reportWords=/报告|交付物|产物|成果|文件/.test(q);
  const findVerbs=/查|找|看|有哪些|列出|最近|查看/.test(q);
  if(reportWords&&findVerbs&&!/(查清|排查|分析|创建|新建|发起|交办|安排|整理|写|做一份|做一页|出一份|出一页|生成|提交|修复|给我.{0,16}(报告|方案|清单)|(?:明天|今天|下班).{0,10}前)/.test(q)){
    const tasks=botOpenTasks().filter(t=>canRead(t));
    const ref=q.match(/T-?(\d{3,})/i);
    const scoped=ref?tasks.filter(t=>t.id===ref[1]):tasks;
    const entries=[];
    for(const t of scoped.sort(taskOrder)){
      const v=version(t);if(v)entries.push({kind:'version',tid:t.id,n:v.n,label:v.name+' v'+v.n,task:t.name,state:docStates[v.state]||'工作文件'});
      for(const f of (t.files||[]).slice(0,1))if(entries.length<8)entries.push({kind:'file',tid:t.id,fid:f.id,label:f.name+' v'+f.n,task:t.name,state:'工作材料'});
    }
    botPush({from:'cimi',body:entries.length?'我找到了这些报告和交付物：':'当前没有可查看的报告或交付物。',data:{type:'reports',entries:entries.slice(0,8)}});
    return;
  }
  const progressWords=/进度|进展|状态|怎么样了|到哪了|在做什么|谁在|完成了[吗么]|结果呢|完成情况|还差/.test(q);
  const taskWords=/任务|T-?\d{3,}/i.test(q);
  const dataQuestion=/退货率|销售额|数据|多少|对比|前一周|上周/.test(q)&&!/报告|原因|清单|方案|任务/.test(q);
  if((progressWords||(taskWords&&/查|看|进度|状态|怎么样/.test(q)))&&!createVerbs){
    const list=botTaskList(q).filter(t=>{const g=G(t.team);return canRead(t)||t.members?.includes(me())||!!g&&owned(g)});
    botPush({from:'cimi',body:list.length?'当前进度：':'没有找到匹配的任务。',data:{type:'tasks',ids:list.map(t=>t.id)}});
    return;
  }
  const teams=D.groups.filter(g=>g.enabled&&!g.archived&&owned(g));
  const team=botTeamFor(q);
  const discussIntent=/先讨论|先聊|讨论一下|讨论方案|只讨论|先不执行|暂不执行/.test(q);
  const strongCreate=/创建|新建|发起|交办|安排|查清|修复|排查|整理.{0,10}(报告|清单|方案)|(?:做|写|出).{0,6}(报告|清单|方案)|帮我|请/.test(q);
  if(team&&(createVerbs||dataQuestion||strongCreate||discussIntent||q.includes(team.name))){
    const force=/先讨论|先聊|暂不执行|先不执行|不用执行|只讨论|先不派工/.test(q)?'discuss':'';
    botPropose(team,q,userMsg,force);
    return;
  }
  if(!team&&(strongCreate||dataQuestion||discussIntent)){
    botPush({from:'cimi',body:'我还没确定要交给哪个团队。可以直接说团队名，或选择一个可用团队：',data:{type:'teamPick',sourceId:userMsg.id,teams:teams.map(g=>g.id)}});
    return;
  }
  botPush({from:'cimi',body:'我可以帮你查待办、看任务进度、找报告，或者把一项新工作发到团队——发送前我会先请你确认。',data:{type:'quick'}});
}
function botPropose(team,body,userMsg,force=''){
  const prev=ui.route;ui.route=force;const route=messageRoute(team,body);ui.route=prev;
  const label=botRouteLabel(team,route,force);
  botPush({from:'cimi',body:'准备把这条内容发到「'+team.name+'」的公共讨论。确认后才会发送，成员可以看到。',proposal:{teamId:team.id,body,force,label,status:'pending',sourceId:userMsg.id}});
}
function botProposalHtml(m){
  const p=m.proposal;if(!p)return '';
  const g=G(p.teamId);
  const pending=p.status==='pending';
  return `<div class="bot-proposal ${p.status}">
    <div class="bp-head">${icon('SendHorizontal',15)}<b>待确认的团队操作</b>${label(p.status==='pending'?'等待确认':p.status==='done'?'已发送':'已取消',p.status==='done'?'done':p.status==='pending'?'review':'')}</div>
    <div class="bp-grid">
      <div><small>接收团队</small><b>${esc(g?.name||'团队不可用')}</b></div>
      <div><small>操作</small><b>${esc(p.label)}</b></div>
    </div>
    <p class="bp-body">${esc(p.body)}</p>
    ${pending?`<div class="button-row bp-actions">
      ${prime('botConfirm '+m.id,'确认发送','Check')}
      ${soft('botCancel '+m.id,'取消','X')}
    </div>`:`<small class="bp-state">${p.status==='done'?'已发送到团队公共讨论':'没有发送到团队'}</small>`}
  </div>`;
}
function botMessage(m){
  if(m.from==='me')return `<article class="bot-msg me"><div class="bot-bubble">${botText(m.body)}</div></article>`;
  let extra='';
  const d=m.data||{};
  if(d.type==='todos'){
    const list=(d.ids||[]).map(todo).filter(Boolean);
    if(list.length)extra=`<div class="bot-cards">${list.map(a=>{
      const t=T(a.tid);if(!t)return '';
      return `<button type="button" class="bot-card" data-act="todo ${a.id}">
        <span class="bot-card-icon">${icon(a.kind==='review'?'FileText':'Inbox',17)}</span>
        <span class="fill"><b class="cut">${esc(a.title)}${a.version?' v'+a.version:''}</b><small class="cut">T-${t.id} · ${esc(t.name)} · ${esc(a.due)} 前</small></span>
        ${a.answer?label('已处理','done'):label('待处理','review')}${icon('ChevronRight',15)}
      </button>`;
    }).join('')}</div>`;
  }
  if(d.type==='tasks'){
    const list=(d.ids||[]).map(T).filter(Boolean);
    if(list.length)extra=`<div class="bot-cards">${list.map(t=>{
      const a=todos(t).find(x=>x.handler===me());
      return `<div class="bot-task-card">
        <button type="button" class="bot-card" data-act="task ${t.id}">
          ${dot(t)}<span class="fill"><b class="cut">T-${t.id} · ${esc(t.name)}</b><small class="cut">${esc(stateOf(t))} · ${esc(canRead(t)?currentTip(t):'查看访问范围')}</small></span>${workMeter(t)}${icon('ArrowRight',15)}
        </button>
        ${a?`<div class="bot-task-foot">${link('todo '+a.id,'处理：'+esc(a.title),'Inbox')}</div>`:''}
      </div>`;
    }).join('')}</div>`;
  }
  if(d.type==='reports'){
    const list=d.entries||[];
    if(list.length)extra=`<div class="bot-cards">${list.map(e=>btn((e.kind==='version'?'version ':'file ')+e.tid+' '+(e.kind==='version'?e.n:e.fid),
      `<span class="bot-card-icon">${icon('FileText',17)}</span><span class="fill"><b class="cut">${esc(e.label)}</b><small class="cut">T-${esc(e.tid)} · ${esc(e.task)}</small></span>${label(e.state,'active')}${icon('ChevronRight',15)}`,'bot-card')).join('')}</div>`;
  }
  if(d.type==='teamPick'){
    const teams=(d.teams||[]).map(G).filter(Boolean);
    if(teams.length)extra=`<div class="bot-cards bot-team-pick">${teams.map(g=>btn('botChooseTeam '+m.id+' '+g.id,
      groupMark(g,30)+`<span class="fill"><b class="cut">${esc(g.name)}</b><small class="cut">${esc(g.description||'团队公共讨论')}</small></span>${icon('ChevronRight',15)}`,'bot-card')).join('')}</div>`;
  }
  if(d.type==='quick')extra=`<div class="bot-quick-actions">
    ${btn('botAsk todos',icon('Inbox',15)+'查待办','chip')}
    ${btn('botAsk progress',icon('Activity',15)+'看进度','chip')}
    ${btn('botAsk reports',icon('FileText',15)+'找报告','chip')}
  </div>`;
  if(d.type==='sent'){
    const tasks=(d.tasks||[]).map(T).filter(Boolean);
    if(tasks.length)extra=`<div class="bot-cards">${tasks.map(t=>btn('task '+t.id,groupMark(G(t.team),28)+`<span class="fill"><b class="cut">T-${t.id} · ${esc(t.name)}</b><small class="cut">${esc(stateOf(t))}</small></span>${icon('ArrowRight',15)}`,'bot-card')).join('')}</div>`;
    extra+=`<div class="bot-quick-actions">${btn('group '+d.teamId,icon('MessageCircle',15)+'查看团队讨论','chip')}</div>`;
  }
  return `<article class="bot-msg bot">
    <span class="avatar sys bot-av"><img alt="" src="assets/cimi.svg"></span>
    <div class="bot-msg-body">
      <div class="bot-by"><b>Super Cimi</b><time>${esc(m.time)}</time></div>
      <div class="bot-text">${botText(m.body)}</div>
      ${extra}
      ${botProposalHtml(m)}
    </div>
  </article>`;
}
function botPage(){
  const list=botThread();
  const empty=!list.length;
  const draft=D.drafts['bot:'+me()]||'';
  return `<main class="page bot-page">
    <header class="head bot-head">${navBtn()}
      <div class="bot-brand">${av('cimi',26)}<b>Super Cimi</b><small>个人工作助手</small></div>${spacer}
      ${ib('feedback','MessageSquarePlus','记录反馈')}
    </header>
    <div class="bot-stage">
      ${empty?'':`<div class="bot-thread scroll" id="bot-thread" data-keep="bot-thread">${list.map(botMessage).join('')}</div>`}
      <div class="bot-compose-wrap${empty?' empty':''}">
        ${empty?`<div class="bot-welcome">${av('cimi',40)}<h2>和 Super Cimi 说点什么</h2><p>查待办、看进度、找报告，或者让团队开始一项工作。</p></div>`:''}
        <div class="bot-composer">
          <textarea id="bot-input" rows="1" maxlength="1000" aria-label="给 Super Cimi 发消息" placeholder="和 Super Cimi 说点什么…">${esc(draft)}</textarea>
          <div class="bot-compose-foot">
            <small>${icon('ShieldCheck',13)} 个人会话 · 发到团队前会先确认</small>
            <span id="botSendMount"></span>
          </div>
        </div>
      </div>
    </div>
  </main>`;
}
function sendBot(text){
  const input=el('bot-input');
  const q=(typeof text==='string'?text:(input?.value||'')).trim();
  if(!q)return input?.focus();
  const user={from:'me',body:q,time:now()};
  const um=botPush(user);
  if(input){input.value='';D.drafts['bot:'+me()]='';save()}
  botAnalyze(q,um);
  refresh(true);
}
function botAsk(kind){
  const q=botQuickText[kind];
  if(!q)return;
  const input=el('bot-input');
  if(input){input.value=q;D.drafts['bot:'+me()]=q;save()}
  sendBot(q);
}
function botConfirm(id){
  const m=botThread().find(x=>x.id===id);
  if(!m?.proposal||m.proposal.status!=='pending')return toast('这条确认已失效');
  const p=m.proposal,g=G(p.teamId);
  if(!g||!g.enabled||g.archived||!owned(g)){p.status='cancelled';botPush({from:'cimi',body:'接收团队当前不可用，已取消本次发送。'});refresh(true);return}
  p.status='done';
  const before=new Set(D.tasks.map(t=>t.id));
  const msgStart=g.messages.length;
  const prev=ui.route;ui.route=p.force||'';
  const pm=post(g,me(),p.body);
  const route=messageRoute(g,p.body);
  respondMessage(g,pm,route);
  ui.route=prev;
  const created=D.tasks.filter(t=>!before.has(t.id));
  const added=g.messages.slice(msgStart).filter(x=>x.id!==pm.id&&x.from!=='lin'&&x.body);
  let body='已发送到「'+g.name+'」的公共讨论。';
  if(created.length)body+='\n已创建 '+created.map(t=>'T-'+t.id+'「'+t.name+'」').join('、')+'。';
  else if(route.type==='metric'&&added.length)body+='\n查询结果：'+added.at(-1).body;
  else if(added.length)body+='\n'+added.at(-1).body.split('\n')[0];
  botPush({from:'cimi',body,data:{type:'sent',teamId:g.id,tasks:created.map(t=>t.id)}});
  refresh(true);
}
function botCancel(id){
  const m=botThread().find(x=>x.id===id);
  if(!m?.proposal||m.proposal.status!=='pending')return toast('这条确认已失效');
  m.proposal.status='cancelled';
  botPush({from:'cimi',body:'好的，已取消，不会发送到团队。'});
  refresh(true);
}
function botChooseTeam(msgId,teamId){
  const g=G(teamId),pick=botThread().find(x=>x.id===msgId);
  if(!g||!pick?.data?.sourceId)return;
  const source=botThread().find(x=>x.id===pick.data.sourceId);
  if(!source)return toast('原消息已不在当前会话');
  botPropose(g,source.body,source);
  refresh(true);
}
function botAction(cmd,k,x){
  if(cmd==='botSend'){sendBot();return true}
  if(cmd==='botAsk'){botAsk(k);return true}
  if(cmd==='botConfirm'){botConfirm(k);return true}
  if(cmd==='botCancel'){botCancel(k);return true}
  if(cmd==='botChooseTeam'){botChooseTeam(k,x);return true}
  return false;
}
