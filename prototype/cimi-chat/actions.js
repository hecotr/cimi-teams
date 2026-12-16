'use strict';
function goPage(page,filter=''){
  closeAll();ui.route='';
  if(page==='settings')ui.settingsTab='general';
  if(page==='desk')ui.deskTeam=preferredTeam();
  Object.assign(ui,{page,preview:null,view:preferredView(page),teamFilter:'',filter:filter||(page==='todo'?'待我处理':'全部'),q:'',showNav:false});
  render();
}
function goRoom(key,mid=''){
  const r=anyRoom(key);if(!r||r.project&&!owned(r))return toast('来源会话暂不可用');
  closeAll();
  if(context()!==r||ui.page!=='chat'){
    if(context()!==r){ui.attachments=[];ui.reply=null}
    if(context()!==r&&(r.personal||r.project||context()?.personal||context()?.project))ui.panel=panelDefault();
    ui.route='';ui.sideTab='summary';
  }
  ui.preview=null;ui.g=r.team||key;ui.t=r.team?key:'';ui.fold[ui.g]=false;ui.page='chat';ui.tab='chat';ui.showNav=false;
  if(innerWidth<1160)ui.panel=false;
  render(true);
  if(mid){
    const node=el('m'+mid);
    if(!node)return toast('该消息当前不可见');
    node.scrollIntoView({block:'center'});node.classList.add('flash');
  }
}
function switchUser(k){
  const feed=$('.feed'),follow=feed&&feed.scrollHeight-feed.clientHeight-feed.scrollTop<56;
  ui.preview=null;ui.deskTeam='';ui.teamFilter='';
  const personal=G()?.personal;
  D.personal??={};D.personal[me()]={saved:D.saved,drafts:D.drafts};
  D.user=k;D.saved=D.personal[k]?.saved||[];D.drafts=D.personal[k]?.drafts||{};
  ensurePersonalRooms();
  if(personal){ui.g=personalKey(personal==='partner'?'assistant':personal);ui.t=''}
  if(!G()||G().project&&!owned(G())){ui.g='sales';ui.t='';if(ui.page==='chat')ui.page='agenda'}
  ui.reply=null;ui.attachments=[];ui.route='';
  if(ui.page!=='chat'||personal)ui.panel=panelDefault();ui.deskTeam=preferredTeam();ui.view=preferredView(ui.page);
  const a=ui.sheet?.kind==='todo'&&todo(ui.sheet.k);
  if(a&&a.handler===k)a.read=true;
  else closeAll();
  refresh(follow);
}
function dispatch(act,node){
  const [cmd,k,x]=act.split(' ');
  el('notice').classList.remove('show');
  if(['govern','workMenu','roomMore','personalMenu','projectMenu'].includes(cmd))return collaborationMenu(cmd,node);
  if(cmd==='theme'){closePop();toggleTheme();return}
  if(devAction(cmd,k,x,node))return;
  if(cmd==='control'&&ui.sheet?.kind==='control'&&ui.sheet.k===k&&node?.closest('#pop'))return closeAll();
  if(taskTools.includes(cmd)&&(!T(k)||!owned(T(k))||cmd!=='control'&&!canRead(T(k))))return toast('当前身份没有相应的任务权限');
  if(discussionAction(cmd,k)||preferencesAction(cmd,k)||teamPageAction(cmd,k)||refineAction(act,node)||productAction(act,node))return;
  const r=context(),t=T(k);
  if('newMenu msgMenu mentions emoji policy'.split(' ').includes(cmd)){
    if(ui.pop===cmd)return closePop();
    return menus(cmd,k,node);
  }
  closePop();
  if(cmd==='close')return closeAll();
  if(cmd==='home')return goPage('agenda');
  if(cmd==='page')return goPage(k,x==='mine'?'我参与':'');
  if(cmd==='group'||cmd==='task'||cmd==='locate')return goRoom(k,x);
  if(cmd==='jump')return goRoom(r.id,k);
  if(cmd==='source'){
    if(!x&&t.pack&&!t.sources.length)return openSheet('pack',k);
    const g=G(t.team);return goRoom(g.id,x||t.sources[0]||g.messages.find(m=>m.cards?.includes(k))?.id);
  }
  if(cmd==='nav'){ui.showNav=!ui.showNav;return render()}
  if(cmd==='toggle'){
    const opening=ui.fold[k];
    ui.fold[k]=!opening;
    if(opening&&!mobile())return goRoom(k);
    return render();
  }
  if(cmd==='panel'){if(ui.sheet||el('feedbackBox'))return closeAll();ui.preview=null;ui.panel=!ui.panel;return render()}
  if(cmd==='tab'){closeAll();ui.preview=null;ui.panel=k!=='chat';ui.sideTab=k==='events'?'log':'summary';ui.scrollTo=k;return render(k==='chat')}
  if(cmd==='filter'){ui.filter=k;return render()}
  if(cmd==='send')return send();
  if(cmd==='attach')return el('upload').click();
  if(cmd==='mention')return insertText('@'+nameOf(k)+' ',true);
  if(cmd==='emote')return insertText(k);
  if('react pin reply unquote detach setPolicy copy favorite'.split(' ').includes(cmd))return messageAction(cmd,k);
  if(cmd==='scopeAs'){const key=ui.sheet.k;switchUser(k);return openSheet('resubmit',key)}
  if(cmd==='switch')return switchUser(k);
  if(cmd==='resetNow'){
    D=sample();seedWorkspace();ui.fold={dev:true,buy:true,lab:true};ui.panel=panelDefault();ui.attachments=[];ui.reply=null;
    ui.route='';ui.sideTab='summary';ui.g='sales';ui.t='';save();goPage('agenda');return toast('已恢复初始演示数据');
  }
  if(cmd==='flow')return startFlow(k);
  if('editStep shift removeStage addStage draftFlow enableFlow activate generate'.split(' ').includes(cmd))return flowCommand(cmd,k);
  if(cmd==='download')return download(k,x);
  if('pause check cite remember archive retry applyControl'.split(' ').includes(cmd))return changeRun(cmd,cmd==='applyControl'?ui.sheet.k:k,x);
  if(cmd==='resubmit')return openSheet('resubmit',k);
  if(cmd==='todo'){
    const a=todo(k);
    if(!a)return toast('待办已失效');
    if(el('arrival')?.dataset.todo===a.id)el('arrival').remove();
    if(!a.read&&a.handler===me()){a.read=true;save();render()}
  }
  if(cmd==='search'&&k==='here'&&r.team&&!canRead(r))return toast('此任务的讨论内容当前不可见');
  if('issue addToTask delegate supplement handoff addWork verify advance publish review deliver newFile newMemo budget revoke stop'.split(' ').includes(cmd)){
    const room=anyRoom(k);
    if(!canEdit()||room&&!owned(room))return toast('需要对应团队或任务的成员身份');
    if((cmd==='issue'||cmd==='addToTask')&&ui.page==='chat'&&!owned(G()))return toast('请切换到团队成员身份');
    if(t&&!canRead(t)&&cmd!=='stop')return toast('请先确认任务授权');
    if(t&&!actionable(t)&&!['deliver','supplement','stop'].includes(cmd))return toast('请先处理当前待办或恢复任务');
  }
  if('identity chart search newMemo newFile issue addToTask supplement delegate manage verify advance publish review deliver todo handoff work claim addWork members profile snapshot resources audit pack control budget stop revoke file version reset'.split(' ').includes(cmd))
    return openSheet(cmd,k||'',x||'');
  taskCommands(cmd,k,x);
}
document.addEventListener('click',e=>{
  const node=e.target.closest('[data-act]');
  if(!node){if(!e.target.closest('#pop'))closePop();return}
  dispatch(node.dataset.act,node);
});
document.addEventListener('input',e=>{
  const d=e.target;
  if(d.id==='draft')return updateDraft();
  if(d.id==='desk-text'){D.drafts.desk=d.value;save();refreshDesk();return}
  if(d.id==='finder'){el('found').innerHTML=results(d.value.trim(),ui.sheet.k==='here');return}
  if(d.id==='filterText'){ui.q=d.value;el('pageContent').innerHTML=pageContents();return}
  if(ui.page==='flow'&&!ui.sheet&&!d.closest('#dock')){el('draftStatus').textContent='待保存';ui.editor.status='待保存'}
});
document.addEventListener('change',e=>{
  const d=e.target;
  if(d.id==='fix'){
    const r=el('reason');
    if(r&&['请写清先查哪些订单、谁来做，以及如何验证效果。','请补上分组样本量、抽样口径和结论的限制。'].includes(r.value)){
      r.value=d.value==='样本说明'?'请补上分组样本量、抽样口径和结论的限制。':'请写清先查哪些订单、谁来做，以及如何验证效果。';
    }
    return
  }
  if(d.id==='upload')return attachFiles([...d.files]);
  if(d.id==='groupKey')changeIssueTeam(G(d.value));
  if(d.id==='workflow'&&el('assignmentHint')){
    const r=ui.sheet.kind==='startTask'?T(ui.sheet.k):G(val('groupKey')||ui.g);
    const cfg=d.value==='default'?r.config:applyStages(r.config,d.value,r.members);
    el('assignmentHint').textContent=assignmentHint(r.team?G(r.team):r,cfg);
  }
  if(d.name==='startMode')syncStartMode();
  if(d.id==='preset')return flowCommand('preset',d.value);
});
document.addEventListener('paste',e=>{
  if(e.target.id==='draft'&&e.clipboardData?.files.length){e.preventDefault();attachFiles([...e.clipboardData.files])}
});
document.addEventListener('keydown',e=>{
  if(e.isComposing||e.keyCode===229)return;
  if(el('feedbackBox')&&e.key==='Escape')return el('noteClose').click();
  if(e.target.closest('#feedbackBox'))return;
  if(e.altKey&&e.key.toLowerCase()==='f'){e.preventDefault();feedback();return}
  if(e.key==='Escape'){
    if(ui.pop)return closePop();
    if(ui.sheet)return closeAll();
    if(ui.showNav){ui.showNav=false;return render()}
    if(ui.preview)return dispatch('endPreview');
    if(ui.panel&&innerWidth<1160){ui.panel=false;return render()}
    if(ui.reply){ui.reply=null;return render()}
  }
  if((e.ctrlKey||e.metaKey)&&e.key.toLowerCase()==='k'){e.preventDefault();openSheet('search');return}
  if(e.target.id==='decisionNote'&&e.key==='Enter'&&e.target.value.trim()){e.preventDefault();return $('.reject-note')?.click()}
  if(e.target.id==='finder'&&e.key==='Enter'){e.preventDefault();return $('#found button')?.click()}
  if(e.target.id==='brief'&&e.key==='Enter')return flowCommand('generate');
  if(e.target.id!=='draft')return;
  if(ui.pop==='suggest'&&['ArrowDown','ArrowUp','Enter','Tab'].includes(e.key)){
    e.preventDefault();
    const options=$$('#pop button'),old=$('#pop .point'),idx=options.indexOf(old);
    if(e.key==='Enter'||e.key==='Tab')return old?.click();
    old?.classList.remove('point');
    const next=options[(idx+(e.key==='ArrowUp'?-1:1)+options.length)%options.length];
    next.classList.add('point');return next.scrollIntoView({block:'nearest'});
  }
  if(e.key==='Enter'&&!e.shiftKey&&(runHost(context())||preferences().shortcut==='enter'||e.ctrlKey||e.metaKey)){e.preventDefault();send(e.metaKey||e.ctrlKey)}
});
let wasNarrow=innerWidth<1160;
window.addEventListener('resize',()=>{
  if(wasNarrow!==(innerWidth<1160)){
    wasNarrow=!wasNarrow;ui.panel=!!ui.preview||panelDefault();ui.showNav=false;
    if(ui.page==='chat')render(true);
  }
  closePop();
});
if(!G().enabled)ui.g=D.groups.find(g=>g.enabled)?.id||'sales';
ui.panel=panelDefault();
startProduct();
