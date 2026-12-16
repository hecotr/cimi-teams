'use strict';

const teamSections={basic:'基本信息',members:'成员与职责',resources:'团队资源'};
const teamPath=()=>'team/'+(ui.teamKey||'new')+'/'+ui.teamSection;
function canConfigure(key){
  const g=key&&G(key);
  return canEdit()&&(!key||g&&owned(g));
}
function openTeamPage(key='',section='basic'){
  if(!canConfigure(key))return toast('需要团队成员身份才能编辑');
  const from=ui.page==='chat'?'room/'+context().id+'/'+ui.tab:'page/'+(ui.page==='flow'?'teams':ui.page);
  closeAll();
  Object.assign(ui,{page:'team',teamKey:key,teamSection:section,teamFrom:from,showNav:false,preview:null});
  render();
}
function exitTeamPage(){
  closeAll();
  const [where,key,tab]=(ui.teamFrom||'page/teams').split('/');
  if(where==='room'&&anyRoom(key)){
    goRoom(key);if(T()&&tab!=='chat'){ui.tab=tab;render()}
  }else goPage(Object.hasOwn(navPages,key)?key:'teams');
}
function teamPage(){
  const g=G(ui.teamKey),roster=g?.members||[me()],fresh=!g;
  const about=input('团队名称','teamName',g?.name,'例如，财务核算组')+
    area('职责范围','teamDescription',g?.description,'描述这个团队能帮大家完成什么工作',2)+
    pair(select('团队类型','type',['固定团队','临时团队'],g?.temp?'临时团队':'固定团队'),select('团队状态','enabled',['启用','停用','归档'],g?.archived?'归档':g&&!g.enabled?'停用':'启用'))+
    box('packable','yes','允许接收 Cimi Pack 的项目委托',g?.pack??false);
  const collaboration=fresh?newTeamSetup():
    row(label(g.config.mode,'active'),'<b class="cut">'+esc(g.config.stages.length?g.config.label:'无固定流程')+'</b>',
      label('v'+g.config.rev),spacer,link('flow '+g.id,'编辑模式与编排','Workflow'))+
    '<p class="muted">'+esc(collaborationModes[g.config.mode])+'</p>';
  const roles=catalog.filter(z=>!people[z].locked).map(z=>'<div data-role-key="'+z+'">'+input(nameOf(z),'role-'+z,g?.roles[z]||people[z].role)+'</div>').join('');
  const section=(key,content)=>'<section class="team-section" data-section="'+key+'" '+(ui.teamSection===key?'':'hidden')+'>'+content+'</section>';
  return '<main class="page team-page" data-editing="'+esc(ui.teamKey)+'" data-user="'+esc(me())+'" data-rev="'+(g?.ver||0)+'">'+
    '<header class="head">'+navBtn()+ib('cancelTeam','ArrowLeft','返回')+'<h1 class="cut">'+(fresh?'创建团队':'团队设置')+'</h1>'+
      (fresh?'':'<small class="desktop cut">'+esc(g.name)+' · v'+g.ver+'</small>')+spacer+
      ib('feedback','MessageSquarePlus','记录反馈')+action('cancelTeam','取消','','desktop')+prime('saveTeam',fresh?'创建团队':'保存设置','Check')+'</header>'+
    '<div class="team-tabs">'+tabs(Object.entries(teamSections).map(([key,name])=>[key,name+(key==='basic'?'':'<span id="'+key+'Count"></span>')]),ui.teamSection,'teamSection')+'</div>'+
    '<div class="scroll page-inner team-body"><div class="inside">'+
      section('basic','<div class="team-block">'+sect('团队信息')+about+'</div><div class="team-block">'+sect('默认协作方式')+collaboration+'</div>'+
        '<div class="button-row">'+soft('teamSection members','选择成员','UserRoundPlus')+link('teamSection resources','配置团队资源','LibraryBig')+'</div>')+
      section('members','<div class="team-block">'+sect('团队成员')+'<p class="muted">分别搜索人员和 Agent，至少选择一个可用 Agent。已有任务保留原来的参与者。</p>'+
        rosterSections(roster)+'</div><div class="team-block">'+sect('成员职责')+'<div class="pair roles">'+roles+'</div></div>'+
        soft('teamSection resources','配置团队资源','LibraryBig'))+
      section('resources','<div class="team-block">'+resourceChoice(g)+'</div>')+
    '</div></div></main>';
}
function selectTeamSection(key){
  if(!Object.hasOwn(teamSections,key)||ui.page!=='team')return;
  ui.teamSection=key;
  for(const section of $$('.team-section'))section.hidden=section.dataset.section!==key;
  for(const button of $$('.team-tabs button'))button.classList.toggle('on',button.dataset.act==='teamSection '+key);
  $('.team-body').scrollTop=0;
  try{history.replaceState(null,'','#'+teamPath())}catch{}
}
function teamCounts(){
  if(!el('membersCount'))return;
  const roster=checked('roster'),ids=checked('resource');
  el('membersCount').textContent=roster.length;
  el('resourcesCount').textContent=ids.length;
  for(const div of $$('[data-role-key]'))div.hidden=!roster.includes(div.dataset.roleKey);
  el('selectedResources').innerHTML=ids.length?
    D.library.filter(r=>ids.includes(r.id)).map(r=>btn('unbind '+r.id,esc(r.name)+icon('X',13),'picked','取消选择 '+r.name)).join(''):
    '<small>暂未选择资源，可稍后配置。</small>';
}
function teamProblem(section,text,focus){
  selectTeamSection(section);toast(text);el(focus)?.focus();
}
function teamPageAction(cmd,k){
  if(cmd==='createGroup'){openTeamPage();return true}
  if(['teamConfig','invite','bind'].includes(cmd)){
    openTeamPage(k,cmd==='invite'?'members':cmd==='bind'?'resources':'basic');return true
  }
  if(ui.page!=='team')return false;
  if(cmd==='teamSection'){selectTeamSection(k);return true}
  if(cmd==='cancelTeam'){exitTeamPage();return true}
  if(cmd==='saveTeam'){changeTeam();return true}
  if(cmd==='unbind'){
    const input=$$('input[name="resource"]').find(d=>d.value===k);
    if(input){input.checked=false;teamCounts()}return true
  }
  return false;
}
document.addEventListener('change',e=>{
  if(e.target.closest('.team-page')&&['roster','resource'].includes(e.target.name))teamCounts();
});
