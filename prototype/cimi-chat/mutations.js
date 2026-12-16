'use strict';
function changeRun(cmd,k,x){
  const t=T(k),g=t&&G(t.team);
  if(!t||!owned(t))return toast('请使用当前任务成员身份');
  if(discussionOnly(t)&&cmd!=='archive')return toast('讨论尚未进入执行流程');
  if(cmd==='pause'){
    if(!live(t))return;
    if(t.state==='paused'){
      t.state=t.held||'active';delete t.held;
      if(!t.grant||t.fault)t.state=t.fault==='material'?'waiting':'blocked';
      log(t,'恢复调度，已检查授权、剩余预算与工作依赖','调度');
    }else{t.held=t.state;t.state='paused';log(t,'暂停新调度，保留已完成工作','调度')}
  }else if(cmd==='archive'){
    if(live(t))return toast('请先完成或取消任务');
    t.archived=true;log(t,'任务已归档','归档');
  }else if(cmd==='retry'&&t.fault==='denied'){
    t.fault='grant';req(t,'grant','重新申请任务授权',t.owner);
  }else if(cmd==='check'){
    if(!actionable(t)||!canRead(t))return toast('当前无法执行验证');
    const v=versionBy(t,x);
    if(v.state==='submitted')runCheck(t,v,'手动发起');else returnCheck(t,+x);
  }else if(cmd==='cite'||cmd==='remember'){
    if(!canReference(t))return toast('请确认团队资料授权');
    if(cmd==='cite')transferFile(t,g.files.find(f=>f.id===x));
    else{
      const topic=referenceTopics(g)[x];
      if(!topic)return toast('记忆条目已变更，请重新选择');
      if(!t.memory.some(m=>m.title===topic.title&&m.body===topic.body)){
        t.memory.unshift(copy(topic));log(t,'引用记忆 '+topic.title,'记忆');
      }
    }
    return done('已存入本任务工作区');
  }else if(cmd==='applyControl'){
    if(!live(t))return;
    const kind=ui.sheet.kind;
    if(kind==='stop')finishTask(t,'cancel');
    if(kind==='revoke')revoke(t);
    if(kind==='budget'){
      t.used=t.config.limit;t.state='blocked';t.fault='budget';
      req(t,'budget','追加运行预算',t.owner);
    }
    log(t,({stop:'取消任务',budget:'运行额度耗尽',revoke:'撤回授权'})[kind]+' · '+val('reason'),'控制');
  }
  done('',true);
}
function download(k,x){
  const r=anyRoom(k);
  if(r.team&&!canRead(r))return toast('无访问权限');
  const f=[...r.files,...(r.versions||[])].find(y=>y.id===x);
  if(!f)return;
  const a=document.createElement('a');
  a.href=f.data||URL.createObjectURL(new Blob([f.body],{type:'text/plain;charset=utf-8'}));
  a.download=f.data?f.name:f.name+'-v'+f.n+'.txt';
  a.click();if(!f.data)setTimeout(()=>URL.revokeObjectURL(a.href),1000);
}
async function attachFiles(files){
  const r=context();
  for(const file of files){
    if(!el('draft')||context()!==r||!owned(r))return;
    const total=JSON.stringify(D).length+JSON.stringify(ui.attachments).length;
    if(total+file.size*1.4>3600000||file.size>1024*1024){toast('原型本地附件单个限 1 MB，总容量约 3 MB');continue}
    const data=await new Promise(ok=>{const f=new FileReader();f.onload=()=>ok(f.result);f.onerror=()=>ok('');f.readAsDataURL(file)});
    if(!data||context()!==r)continue;
    ui.attachments.push(artifact(file.name,1,me(),Math.ceil(file.size/1024)+' KB · 本地附件',{data}));
  }
  render(true);
}
function send(immediate=false){
  const r=context(),body=val('draft');
  if(!el('draft')||!owned(r)||!body&&!ui.attachments.length)return;
  if(r.team&&(!canRead(r)||!live(r)))return toast('任务工作区当前不可写');
  const route=messageRoute(r,body);route.immediate=immediate;
  for(const f of ui.attachments){
    f.n=1+Math.max(0,...r.files.filter(x=>x.name===f.name).map(x=>x.n));r.files.unshift(f);
  }
  const m=post(r,me(),body,{reply:ui.reply,files:ui.attachments.map(f=>f.id)});
  ui.reply=null;ui.attachments=[];D.drafts[r.id]='';ui.route='';respondMessage(r,m,route);
  closePop();save();render(true);
  if(ui.sheet&&taskTools.includes(ui.sheet.kind))paintSheet();
  el('draft')?.focus();
}
function pop(anchor,menu,type='menu'){
  if(!anchor)return;
  const box=anchor.getBoundingClientRect(),pos=box.bottom+6;
  closePop();ui.pop=type;
  const p=document.createElement('div');p.id='pop';p.className='popover scroll '+type;p.innerHTML=menu;
  document.body.appendChild(p);
  p.style.left=Math.max(9,Math.min(box.left,innerWidth-p.offsetWidth-12))+'px';
  p.style.top=Math.max(8,Math.min(innerHeight-p.offsetHeight-9,pos+p.offsetHeight>innerHeight?box.top-p.offsetHeight-6:pos))+'px';
}
const item=(act,name,i,extra='')=>btn(act,icon(i,16)+esc(name)+spacer+extra,'option');
function mentionList(str='',typed=false){
  const box=el('draft');if(!box)return;
  const r=context();
  const options=r.members.filter(k=>nameOf(k).toLowerCase().startsWith(str.toLowerCase())).map(k=>btn('mention '+k,av(k,24)+nameOf(k)+spacer+'<small>'+esc(roles(r,k))+'</small>','option')).join('');
  if(!options)return closePop();
  pop(typed?box:$('.foot-tools'),'<small class="caption">'+(r.personal?'仅自己可见':'公开提及')+' · '+esc(r.name)+'</small>'+options,typed?'suggest':'mentions');
  if(typed)$('#pop button')?.classList.add('point');
}
function insertText(text,mention=false){
  closeAll();
  const d=el('draft');if(!d)return;
  const a=d.value.slice(0,d.selectionStart),start=mention?a.replace(/@[^@\s]*$/,'').length:d.selectionStart;
  d.setRangeText(text,start,d.selectionEnd,'end');d.focus();updateDraft();
}
function updateHint(){
  const box=el('draft');if(!box)return;
  const text=box.value.trim();
  box.closest('.composer').classList.toggle('has-text',!!text||!!ui.attachments.length);
  if(el('routeHint'))el('routeHint').textContent=text?messageRoute(context(),text).hint:(discussing(context())?'讨论中 · 可 @ 成员发表意见':context().team?'当前任务 · 输入消息或查进度':ui.route==='discuss'?'发送后创建待启动任务':ui.route==='new'?'发送后将创建并执行任务':'团队成员可见');
  box.style.height='';const h=box.offsetHeight;
  if(box.scrollHeight>h+2)box.style.height=Math.min(154,box.scrollHeight+3)+'px';
}
function updateDraft(){
  const d=el('draft');
  D.drafts[context().id]=d.value;updateHint();save();
  const m=d.value.slice(0,d.selectionStart).match(/@([^@\s]*)$/);
  if(m)mentionList(m[1],true);else closePop();
}
function menus(cmd,k,node){
  const r=context(),t=T();
  if(cmd==='newMenu')return pop(node,item('issue','创建任务','SquareCheckBig')+item('createGroup','创建团队','UsersRound')+item('page saved','我的收藏','Bookmark'));
  if(cmd==='msgMenu')return pop(node,(el('draft')?item('reply '+k,'引用回复','Reply')+item('react '+k,'点赞','SmilePlus')+
    (r.personal?'':t?discussionOnly(t)?'':item('addWork '+t.id+' '+k,'转为工作项','ListPlus'):item('issue '+k,'创建任务','SquareCheckBig')+item('addToTask '+k,'补充到已有任务','ListPlus'))+
    item('pin '+k,r.pin===k?'取消置顶':'置顶消息','Pin'):'')+
    item('favorite '+k,D.saved.includes(k)?'取消收藏':'收藏消息','Bookmark')+item('copy '+k,'复制内容','Copy'));
  if(cmd==='policy')return pop(node,'<small class="caption">当前'+(t?'任务':'团队')+'响应策略</small>'+policies.map((v,i)=>item('setPolicy '+i,v,'Zap',r.config.policy===v?icon('Check',14):'')).join('')+sep+(t?item('snapshot '+r.id,'查看编排','Workflow'):item('flow '+r.id,'编辑团队编排','Workflow')));
  if(cmd==='mentions')return mentionList();
  if(cmd==='emoji')return pop(node,[...'👍👏🎉🌟💡✅😊😄🤝🙏🚀💪'].map(v=>btn('emote '+v,v)).join(''),'faces');
}
function messageAction(cmd,k){
  const r=context(),m=findMessage(r,k);
  if(['copy','react','pin','reply','favorite'].includes(cmd)&&!m)return toast('原消息当前不可用');
  if(cmd==='copy')return navigator.clipboard?.writeText(m.body).then(()=>toast('已复制')).catch(()=>toast('浏览器未开放剪贴板权限'))||toast('浏览器未开放剪贴板权限');
  if(cmd==='favorite'){D.saved=D.saved.includes(k)?D.saved.filter(i=>i!==k):[...D.saved,k];refresh();return toast(D.saved.includes(k)?'已加入我的收藏':'已取消收藏')}
  if(!el('draft'))return toast('当前是只读会话');
  if(cmd==='react'){m.likes??=[];m.likes=m.likes.includes(me())?m.likes.filter(z=>z!==me()):[...m.likes,me()]}
  if(cmd==='pin')r.pin=r.pin===k?'':k;
  if(cmd==='reply')ui.reply=k;
  if(cmd==='unquote')ui.reply=null;
  if(cmd==='detach')ui.attachments.splice(+k,1);
  if(cmd==='setPolicy'){
    if(policies[k]==='Leader 响应'&&!r.config.lead)return toast('请先在编排中指定协调成员');
    r.config.policy=policies[k];r.config.rev++;log(r,'消息策略改为 '+policies[k],'编排');
  }
  refresh();if(cmd==='reply')el('draft').focus();
}

function collaborationMenu(cmd,node){
  if(ui.pop===cmd)return closePop();
  const g=G(),t=T();
  const pages=(...keys)=>keys.map(key=>item('page '+key,navPages[key][1],navPages[key][0])).join('');
  const feedbackItems=item('feedback','记录反馈','MessageSquarePlus')+item('feedback list','我的反馈','NotebookPen');
  let menu='';
  if(cmd==='personalMenu')menu=item('personalBot','添加个人 Bot','UserRoundPlus')+item('group '+personalKey('council'),'进入单人 Team','Layers');
  if(cmd==='projectMenu')menu=item('createGroup','创建团队','UsersRound')+pages('teams','hub');
  if(cmd==='govern')menu=item('settings','Teams 设置','Settings')+pages('saved','guide')+feedbackItems+sep+
    '<small class="caption">治理与观测中心</small>'+pages('teams','hub','lab','ops')+item('audit','审计记录','History')+pages('pack');
  if(cmd==='workMenu')menu=(inProject()?item(allProjects()?'scope shop':'scope all',allProjects()?'只看电商交易平台':'查看全部项目','Layers'):'')+item('issue','创建任务','Plus')+pages('desk','teams','hub','lab','pack')+sep+feedbackItems;
  if(cmd==='roomMore'){
    const focus=!t&&focusedWork(g);
    if(focus&&owned(focus))menu+=item('control '+focus.id,'任务管理 · T-'+focus.id,'Settings2');
    if(g.personal==='partner')menu+=item('hidePartner','从左栏收起','Archive');
    if(t)menu=item('control '+t.id,'任务管理','Settings2')+
      (actionable(t)&&!t.scenario&&!t.dev&&t.id!=='108'?item('adapt '+t.id,'调整分工与流程','GitBranch'):'')+
      item('source '+t.id,'原消息','CornerUpLeft')+item('watch '+t.id,t.watch?.includes(me())?'取消关注':'关注任务','Bookmark')+
      (t.pack?item('pack '+t.id,'Cimi Pack 委托','Package'):'');
    else if(!g.personal)menu+=item('teamConfig '+g.id,'团队设置与编排','Settings2')+item('flow '+g.id,'编辑编排','Workflow')+
      item('release '+g.id,'对外发布','Globe')+item('members '+g.id,'团队成员','UsersRound')+
      item('issue','创建任务','SquareCheckBig')+item('resources '+g.id,'团队资料与记忆','BookOpen');
    menu+=item('search here','搜索当前会话','Search')+pages('artifacts','library')+sep+feedbackItems;
  }
  pop(node,menu,cmd);
}
