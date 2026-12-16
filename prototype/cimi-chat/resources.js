'use strict';

const resourceIcons={'代码库':'CodeXml','知识库':'BookOpen','文档':'FileText'};
function hydrateWorkspace(){
  // 只升级缺失的字段，保留已保存的空选择、历史记录与任务快照。
  D.library??=initialResources();
  for(const g of D.groups){
    g.resources??=defaultBindings(g.id,D.library);
    for(const c of [g.config,g.draft,g.publication?.config]){
      if(c?.mode==='阶段协作')c.mode=c.lead?'中心化':'去中心化';
    }
  }
  for(const t of D.tasks){
    if(t.config.mode==='阶段协作')t.config.mode=t.config.lead?'中心化':'去中心化';
    t.resources??=['001','042','043','108','201','305'].includes(t.id)?copy(G(t.team).resources):[];
    t.references??=[];
  }
}
function teamResourceOption(r,selected){
  return box('resource',r.id,icon(resourceIcons[r.type],20)+'<span class="fill"><b>'+esc(r.name)+'</b><small>'+esc(r.type+' · '+r.version+' · '+r.source)+'</small></span>',selected);
}
function resourceChoice(g){
  return '<section class="picker team-resources">'+sect('团队资源',link('addResource','添加资源','Plus'))+
    '<p class="muted">选择新任务可用的资料。保存后生效，已有任务保留原来的引用和版本。读取资料仍需相应权限。</p>'+
    '<div id="selectedResources"></div>'+
    '<div class="resource-search"><label class="pick-line">'+icon('Filter',15)+'<select id="resourceKind" aria-label="资源类型">'+opt(['全部类型',...Object.keys(resourceIcons)])+'</select></label>'+
      searchField('searchResources','搜索代码库、知识库或文档')+'</div>'+
    '<div class="choice-list">'+D.library.filter(resourceVisible).map(r=>teamResourceOption(r,g?.resources?.some(z=>z.id===r.id))).join('')+'</div></section>';
}
function groupResources(g){
  return '<section>'+sect('团队资源 <small>'+g.resources.length+'</small>',owned(g)?link('bind '+g.id,'配置','Settings2'):'')+
    (owned(g)?g.resources.map(r=>btn('resourceInfo '+r.id,icon(resourceIcons[r.type],16)+'<span class="cut fill">'+esc(r.name)+'</span>'+label(r.version),'resources')).join('')||'<small>尚未绑定资源</small>':'<small>仅团队成员可查看</small>')+'</section>';
}
const resourceVisible=r=>!['trade-core','trade-api'].includes(r.id)||owned(G('shop'));
function referencingTeams(r){
  return D.groups.filter(g=>projectAccess(g)&&g.resources.some(z=>z.id===r.id));
}
function libraryRecords(filter,has){
  if(!canEdit())return blank('当前身份无权查看项目资源');
  const list=D.library.filter(r=>resourceVisible(r)&&(filter==='全部'||filter===r.type)&&has(r.type,r.name,r.source,r.version,...referencingTeams(r).map(g=>g.name)));
  return '<div class="list-box">'+(list.map(r=>{
    const names=referencingTeams(r).map(g=>g.name);
    return btn('resourceInfo '+r.id,'<span class="docicon">'+icon(resourceIcons[r.type],20)+'</span><div class="fill"><b class="cut">'+esc(r.name)+'</b><small class="cut">'+esc(r.source+' · '+r.version)+'</small></div><span class="desktop cut usage">'+esc(names.join('、')||'尚未绑定')+'</span>'+label(r.type)+icon('ChevronRight',16),'record');
  }).join('')||blank('没有匹配的资源'))+'</div>';
}

function contextPanel(t,origin=''){
  if(!canRead(t))return '';
  const g=G(t.team);
  const fact=(title,body,by,status='已引用',more='')=>'<article class="fact">'+row('<b class="fill">'+esc(title)+'</b>',label(status,status==='待确认'?'waiting':'done'))+prose(body)+'<small>'+esc(by)+'</small>'+more+'</article>';
  const fileFact=(f,status)=>fact(f.name,f.body,nameOf(f.author)+' · v'+f.n+' · '+f.time,status,link('file '+t.id+' '+f.id,'查看原件','FileText'));
  const facts=(t.observations||[]).map(o=>fact(o.source+' · '+o.authority,o.statement,nameOf(o.by)+' · '+o.at,'已确认'));
  if(t.dev&&g.parent)for(const memo of g.memory)facts.push(fact(memo.title,memo.body,memo.source,'专项记忆'));
  if(t.id==='042'){
    const chart=t.files.find(f=>f.chart&&f.n===1);
    if(chart)facts.push(fileFact(chart,'已采纳'));
    if(t.steps[2]?.state!=='done')facts.push(fact('换货单如何计入退货','历史口径剔除换货单。本次复盘仍需财务确认，结论暂未汇总。','Pico · 售后工单核对','待确认'));
  }
  if(t.story){
    const weekly=t.resources.find(r=>r.id==='weekly');
    const input=t.messages.find(m=>m.from==='atlas'&&m.body.includes('两周各'));
    facts.push(fact('华东经营周报 · 两期对比',metricText,'Atlas · 已签收订单 · 两个自然周'+(weekly?' · '+weekly.version:''),'已采纳',input?link('jump '+input.id,'定位核对消息','CornerUpLeft'):''));
  }
  for(const f of t.files){
    if(t.dev||f.ref||f.name==='渠道与配送交叉抽样')facts.push(fileFact(f,'已引用'));
    else if(!f.chart&&t.steps.some(s=>s.state==='done'&&s.output===f.body&&s.name===f.name)&&!(t.story&&f.author==='echo'))facts.push(fileFact(f,'核对结果'));
  }
  for(const m of t.memory)facts.push(fact(m.title,m.body,m.source||'团队记忆'));
  for(const r of t.references)facts.push(fact(r.name,r.body,r.type+' · '+r.source+' · '+r.version+' · '+nameOf(r.by)+' '+r.time));
  const messages=t.sources.map(mid=>g.messages.find(m=>m.id===mid)).filter(Boolean);
  const available=t.resources.filter(r=>owned(g)&&g.resources.some(z=>z.id===r.id)&&!(t.story&&r.id==='weekly')&&!t.references.some(x=>x.id===r.id));
  return '<section>'+sect(t.dev?'L1 · 局部引用':'L1 · 检索与核对依据',origin||label(facts.length+' 条'))+
    (facts.join('')||'<small>'+(g.parent?'仅引用源提案与项目目录，不带入群聊历史。':'暂无已引用的资料或核对结果')+'</small>')+
    (t.dev&&canReference(t)?link('resources '+t.id,'引用资料','Paperclip'):'')+'</section>'+
    (messages.length?'<section>'+sect('来源消息')+messages.map(m=>btn('source '+t.id+' '+m.id,'<div class="fill"><b class="cut">'+esc(m.body||'附件')+'</b><small>'+esc(nameOf(m.from)+' · '+m.time+' · '+g.name)+'</small></div>'+icon('CornerUpLeft',15),'record')).join('')+'</section>':'')+
    (available.length?'<section>'+sect('尚未引用的团队资源')+'<small>按本任务获准使用的资源范围展示。</small>'+available.map(r=>'<details class="fact"><summary>'+esc(r.name+' · '+r.version)+'</summary>'+prose(r.body)+'<small>'+esc(r.source)+'</small>'+(canReference(t)?link('reference '+t.id+' '+r.id,'引用到本任务','Link2'):'')+'</details>').join('')+'</section>':'');
}

function searchField(key,hint){
  return '<label class="search">'+icon('Search',15)+'<input type="search" id="'+key+'" aria-label="'+hint+'" placeholder="'+hint+'" autocomplete="off"></label><small class="no-results" hidden>没有匹配项，试试其他关键词。</small>';
}
function rosterSections(roster){
  return '<div class="roster-pair">'+[false,true].map(agent=>{
    const list=catalog.filter(agent?bot:human);
    return '<section class="picker">'+sect(agent?'从 AgentHub 选择':'添加人员','<small class="chosen-count">已选 '+list.filter(z=>roster.includes(z)).length+'</small>')+
      searchField(agent?'searchAgents':'searchPeople',agent?'搜索 Agent 名称或能力':'搜索人员姓名或职责')+
      '<div class="choice-list scroll">'+list.map(z=>box('roster',z,av(z,26)+'<span class="fill"><b>'+esc(nameOf(z))+'</b><small>'+esc(people[z].role)+'</small></span>'+
        (people[z].locked?label('未获授权'):z===me()?label('我'):''),roster.includes(z),z===me()||people[z].locked)).join('')+'</div></section>';
  }).join('')+'</div>';
}
function refineSheet(kind,k){
  if(!canEdit())return;
  if(kind==='addResource')return dialog('添加资源',select('资源类型','resourceType',Object.keys(resourceIcons))+input('名称','resourceName')+input('来源','resourceSource','','仓库路径、知识库或文档地址')+input('版本','resourceVersion','v1','标签、修订号或提交编号')+area('内容摘要','resourceBody','','记录可供任务引用的摘要')+tip('当前为本地演示。只保存引用信息，不连接外部系统。'),confirmBar('saveResource','添加到资源库'));
  if(kind==='resourceInfo'){
    const r=D.library.find(r=>r.id===k);if(!r)return;
    return dialog(r.name,line('类型',esc(r.type))+line('来源',esc(r.source))+line('版本',esc(r.version))+prose(r.body)+
      heading('团队使用范围',D.groups.filter(owned).map(g=>box('boundTeam',g.id,groupMark(g,26)+'<span class="cut">'+esc(g.name)+'</span>',g.resources.some(z=>z.id===k))).join('')||'<small>暂无可管理的团队</small>')+tip('勾选后用于新任务，实际读取仍需权限。'),confirmBar('setTeams '+k,'保存范围'));
  }
}
function saveBindings(g,resources){
  if(!owned(g)||JSON.stringify(g.resources)===JSON.stringify(resources))return false;
  g.resources=copy(resources);g.ver++;
  log(g,'配置团队资源 v'+g.ver+' · '+(resources.map(r=>r.name).join('、')||'未绑定'),'资料');
  return true;
}
function resourceAction(cmd,k,x){
  if(['resourceInfo','addResource'].includes(cmd)){openSheet(cmd,k||'');return true}
  if(cmd==='setTeams'&&canEdit()){
    const ids=checked('boundTeam');
    for(const team of D.groups.filter(owned))saveBindings(team,D.library.filter(r=>r.id===k?ids.includes(team.id):team.resources.some(z=>z.id===r.id)));
    done('已保存资源的团队范围');return true;
  }
  if(cmd==='saveResource'&&canEdit()){
    const r={id:id(),type:val('resourceType'),name:val('resourceName'),version:val('resourceVersion'),source:val('resourceSource'),body:val('resourceBody')};
    if(!r.name||!r.version||!r.source||!r.body){toast('请填写名称、来源、版本和摘要');return true}
    D.library.unshift(r);
    if(ui.page==='team'){
      save();closeAll();
      $('.team-resources .choice-list').insertAdjacentHTML('afterbegin',teamResourceOption(r,true));
      el('resourceKind').selectedIndex=0;el('searchResources').value='';
      filterOptions(el('searchResources'));teamCounts();toast('已加入资源库，保存团队后完成绑定');return true
    }
    ui.filter='全部';ui.q='';done('已添加，可选择使用团队');openSheet('resourceInfo',r.id);return true;
  }
  if(cmd==='reference'){
    const t=T(k),team=t&&G(t.team),r=t?.resources.find(z=>z.id===x);
    if(!r||!canReference(t)||!team.resources.some(z=>z.id===x)||t.references.some(z=>z.id===x)){toast('请核对任务状态、授权和已有引用');return true}
    t.references.unshift({...copy(r),by:me(),time:now()});
    log(t,'引用 '+r.name+' · '+r.version+' · '+r.source,'资料');done('已记录依据和版本');return true;
  }
  return false;
}
function filterOptions(field){
  const picker=field.closest('.picker');
  if(!picker)return;
  const q=field.value.trim().toLowerCase();
  const type=$('#resourceKind',picker)?.value;
  const rows=$$('.choice',picker);
  for(const row of rows){
    const resource=type&&D.library.find(r=>r.id===$('input',row).value);
    row.hidden=!row.textContent.toLowerCase().includes(q)||!!(resource&&type!=='全部类型'&&type!==resource.type);
  }
  $('.no-results',picker).hidden=rows.some(r=>!r.hidden);
}
document.addEventListener('input',e=>{
  if(e.target.type==='search')filterOptions(e.target);
});
document.addEventListener('change',e=>{
  if(e.target.id==='resourceKind')return filterOptions(el('searchResources'));
  if(e.target.name!=='roster')return;
  const picker=e.target.closest('.picker');
  if(picker)$('.chosen-count',picker).textContent='已选 '+$$('input:checked',picker).length;
  if(el('teamLead'))refreshLeader();
});
