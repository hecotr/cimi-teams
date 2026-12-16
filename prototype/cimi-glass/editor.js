'use strict';
function startFlow(k){
  const g=G(k);closeAll();ui.preview=null;ui.editor={group:k,idx:0,config:copy(g.draft||g.config),prompt:'',status:g.draft?'已有草稿':'当前版本 v'+g.config.rev};
  ui.editor.config.policy=g.config.policy;
  ui.page='flow';ui.showNav=false;render();
}
function editorView(){
  const e=ui.editor,g=G(e.group),c=e.config,s=c.stages[e.idx];
  const blocks=c.stages.map((n,i)=>btn('editStep '+i,
    '<span class="flow-idx">'+String(i+1).padStart(2,'0')+'</span><span class="fill"><b class="cut">'+esc(n.name)+'</b><small class="cut">'+esc(n.mode)+' · '+esc(n.gate)+'</small></span>'+members(n.actors,2,22),'node '+(i===e.idx?'selected':''))).join('<div class="connector"></div>');
  const configUI=
    pair(select('协调成员','lead',leaderOptions(g),c.lead),line('会话响应方式',esc(g.config.policy)+' · 在会话顶部修改'))+
    pair(input('最大并行数','parallel',c.parallel,'','number'),input('任务预算 · tokens','limit',c.limit,'','number'))+
    select('运行中调整方式','adjustPolicy',adjustOptions,c.adjust||'confirm')+area('团队规则','rule',c.rule)+tip('无固定负责人时，按成员职责和授权分工或开放认领。群内 @ 只指定响应对象。');
  const stageUI=s?row(label('阶段 '+(e.idx+1),'active'),spacer,ib('shift -1','ChevronUp','上移'),ib('shift 1','ChevronDown','下移'),ib('removeStage','Trash2','删除本阶段'))+
     input('阶段名称','stageName',s.name)+
     pair(select('阶段内协作','stageMode',['中心化','去中心化','圆桌讨论','并行协作','顺序执行','交叉评审','事件驱动'],s.mode),select('放行条件','gate',['人工确认','独立验证','全部提交','指定证据齐备'],s.gate))+
     input('进入条件','entry',s.entry)+input('必交产物','stageGoal',s.goal)+
     heading('参与者',peopleGrid(g.members,s.actors,'actors'))+
     pair(select('未通过时','fail',['退回上一阶段','本阶段返工','等待补件','升级人工处理'],s.fail),input('最大讨论轮数','rounds',s.rounds,'','number'))+
     input('退出时触发','hook',s.hook):'';
  return `<main class="page"><header class="head">${navBtn()}${ib('group '+g.id,'ArrowLeft','返回公共讨论')}<h1>协作编排</h1><span class="desktop muted cut">${esc(g.name)}</span>${spacer}<small id="draftStatus" class="desktop">${esc(e.status)}</small>${action('draftFlow','存草稿')}${prime('enableFlow '+g.id,'启用新版','Check')}</header>
    <div class="scroll page-inner studio"><div class="inside">
      <div class="generate">${icon('Sparkles',20,'violet')}<input id="brief" placeholder="描述流程，例如「供应商资质并行核验，采购确认准入」" value="${esc(e.prompt)}">${soft('generate','生成草稿')}</div>
      <div class="flow-choices">
        <div>${select('协作模式 · 成员怎样配合','mode',Object.keys(collaborationModes),c.mode)}<small id="modeHint">${esc(collaborationModes[c.mode])}</small></div>
        <div>${select('流程编排 · 可选模板','preset',[['','选择模板替换阶段'],...presetsList()])}<small>可从空白流程添加阶段，逐项设置参与者和放行条件。</small></div>
      </div>
      <div class="toolbar">${label(c.stages.length?c.stages.length+' 个阶段':'无固定流程')}${spacer}${soft('trial '+g.id,'试运行','Play')}${members(g.members,6,29)}${link('members '+g.id,'团队成员')}</div>
      <div class="canvas">
        <div class="flow-map">
         <div class="row">${groupMark(g,32)}<div class="fill"><h2 class="cut">${esc(c.label)}</h2><small><span data-mode-text>${esc(c.mode)}</span> · ${c.stages.length} 个阶段</small></div>${ib('editStep -1','Settings2','全局编排设置',19,'litbtn')}</div>
         <div class="flow-stack"><div class="start-end">${icon('MessageCircle',15)} 创建任务</div><div class="connector"></div>
          ${blocks||btn('editStep -1',icon('UsersRound',23)+'<span data-mode-text>'+esc(c.mode)+'</span>'+spacer+members(g.members,3),'node selected')}
          <div class="connector"></div>${action('addStage','添加阶段','Plus')}<div class="connector"></div><div class="start-end">${icon('CircleCheck',15)} 协作验收</div>
         </div>
        </div>
        <div class="inspector"><div class="row"><h2>${s?'阶段设置':'全局设置'}</h2>${spacer}${s?link('editStep -1','全局设置','Settings2'):''}</div>
         ${input('编排名称','flowLabel',c.label)}${s?stageUI:configUI}
        </div>
      </div>
    </div></div></main>`;
}
function syncFlow(){
  const e=ui.editor;if(!e||!el('flowLabel'))return;
  const c=e.config,s=c.stages[e.idx];
  e.prompt=val('brief');c.label=val('flowLabel');c.mode=val('mode');
  if(s)Object.assign(s,{name:val('stageName'),mode:val('stageMode'),gate:val('gate'),entry:val('entry'),goal:val('stageGoal'),actors:checked('actors'),fail:val('fail'),rounds:Number(val('rounds')),hook:val('hook')});
  else Object.assign(c,{lead:val('lead'),parallel:Number(val('parallel')),limit:Number(val('limit')),adjust:val('adjustPolicy'),rule:val('rule')});
}
function flowCommand(cmd,k){
  const e=ui.editor,g=G(e.group),c=e.config;
  if(!owned(g))return toast('此身份没有编辑权限');
  syncFlow();
  const steps=c.stages,i=e.idx;
  if(cmd==='preset'||cmd==='generate'){
    const q=e.prompt;
    if(cmd==='generate')k=/供应|准入|资质/.test(q)?'supplier':/研发|部署|N[1-5]/i.test(q)?'native':/测试|验证|交付/.test(q)?'pilot':/圆桌|讨论/.test(q)?'round':/空白|无固定/.test(q)?'free':'';
    if(!k)return toast('可指定供应商准入、圆桌、研发交付或空白流程');
    e.config=applyStages(c,k,g.members);e.idx=0;
    if(cmd==='generate')toast('已匹配本地模板，请核对阶段、角色和放行条件');
  }else if(cmd==='editStep')e.idx=+k;
  else if(cmd==='addStage'){
    steps.push({...high('新增阶段','并行协作','人工确认','阶段结论'),actors:[...g.members]});
    if(steps.length===1&&c.label==='无固定流程')c.label='自定义流程';
    e.idx=steps.length-1;
  }else if(cmd==='shift'){
    const j=i+(+k);
    if(!steps[j])return toast('已到边界');
    steps.splice(j,0,...steps.splice(i,1));e.idx=j;
  }else if(cmd==='removeStage'){
    steps.splice(i,1);e.idx=Math.max(0,i-1);
    if(!steps.length)c.label='无固定流程';
  }else if(cmd==='draftFlow'){
    g.draft=copy(c);e.status='草稿已保存';save();toast('草稿已保存，仅当前团队可见');return render();
  }else if(cmd==='enableFlow'){
    if(!c.label||!Number.isInteger(c.limit)||c.limit<320||!Number.isInteger(c.parallel)||c.parallel<1)return toast('请核对编排名称、并发数和预算');
    if(!c.lead&&(c.mode==='中心化'||c.policy==='Leader 响应'||c.adjust==='leader'))return toast('请在全局设置中指定协调成员');
    if(c.mode==='自定义策略'&&!c.rule)return toast('请在全局设置中填写分工规则');
    if(steps.some(s=>!s.name||!s.goal||!s.actors.length||!Number.isInteger(s.rounds)||s.rounds<1||s.actors.some(z=>!g.members.includes(z))))return toast('请补全每个阶段的名称、产物、可用成员和轮数');
    if(steps.some(s=>/部署|发布生产/.test(s.name)&&s.gate!=='人工确认'))return toast('部署阶段需设置人工确认');
    return openSheet(cmd,k);
  }else if(cmd==='activate'){
    c.policy=g.config.policy;
    if(c.policy==='Leader 响应'&&!c.lead)return toast('请保留协调成员，或先在公共讨论顶部修改响应方式');
    g.flowHistory??=[];g.flowHistory.unshift(copy(g.config));c.rev=g.config.rev+1;g.config=copy(c);delete g.draft;
    log(g,'启用编排 '+c.label+' v'+c.rev+'，在途任务未变更','编排');
    post(g,'cimi','新任务默认使用「'+c.label+'」v'+c.rev+'。');
    closeAll();save();goRoom(g.id);return toast('已启用新编排，可从公共讨论创建任务');
  }
  if(cmd!=='editStep')e.status='待保存';
  render();
}
