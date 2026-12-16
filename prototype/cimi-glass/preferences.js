'use strict';

// 原型的不同演示身份可以共用浏览器。首次访问时沿用旧版本的显示习惯。
function preferences(){
  const legacy=D.prefs??={};
  legacy.users??={};
  if(!legacy.botDefault){
    for(const p of Object.values(legacy.users))if(p&&p.landing==='desk')p.landing='bot';
    legacy.botDefault=true;
  }
  return legacy.users[me()]??={
    landing:'bot',deskTeam:'',showRail:!legacy.deskFold,panel:legacy.panel!==false,
    messageSide:legacy.messageSide?.[me()]||'right',shortcut:legacy.ctrl?'ctrl':'enter',suggestions:true,
    tasks:'list',artifacts:'list',notifyTodo:true,badges:true
  };
}
const settingsTabs={general:['Settings2','通用'],chat:['MessageCircle','消息与会话'],tasks:['Bell','任务与通知'],account:['UserRound','账号与数据']};
const settingTab=key=>Object.hasOwn(settingsTabs,key)?key:'general';
const preferredView=page=>['tasks','artifacts'].includes(page)?preferences()[page]:'list';
const preferredTeam=()=>projects().find(g=>g.id===preferences().deskTeam)?.id||'';
const panelDefault=()=>innerWidth>=1160&&preferences().panel;
function settingsPage(){
  const prefs=preferences(),tab=settingTab(ui.settingsTab);
  const inputRow=(id,name,help,values)=>{
    const input=values?'<select id="'+id+'" data-pref>'+opt(values,id==='deskTeam'?preferredTeam():prefs[id])+'</select>':
      '<input type="checkbox" role="switch" id="'+id+'" data-pref '+(prefs[id]?'checked':'')+'>';
    return '<div class="pref-row"><div class="fill"><label for="'+id+'">'+name+'</label><p>'+help+'</p></div>'+input+'</div>';
  };
  const jump=(act,name,help,i)=>btn(act,icon(i,19)+'<span class="fill"><b>'+name+'</b><small>'+help+'</small></span>'+icon('ChevronRight',16),'pref-row pref-link');
  const group=(title,body)=>'<section class="pref-group"><h3>'+title+'</h3>'+body+'</section>';
  const content={
    general:()=>group('打开 Teams',inputRow('landing','默认首页','从指定链接进入时，直接打开对应页面。',[['bot','Super Cimi（个人助手）'],['desk','工作台'],['todo','我的待办'],['tasks','任务中心']])+
      inputRow('deskTeam','工作台默认团队','在工作台发送前，仍可切换团队。',[['','自动推荐团队'],...projects().map(g=>[g.id,g.name])]))+
      group('桌面布局',inputRow('showRail','工作台显示「我的工作」','在输入框右侧查看待办和参与的任务。')+
        inputRow('panel','默认展开会话侧栏','查看团队空间或当前任务的详情。'))+
      group('团队配置',jump('page teams','团队管理','分别设置各团队的成员、资源、响应方式和流程。','UsersRound')),
    chat:()=>group('消息显示',inputRow('messageSide','我的消息位置','适用于公共讨论和任务会话。',[['right','右侧（默认）'],['left','左侧（全部靠左）']])+
      '<div class="pref-example" aria-label="消息位置预览"><div>'+av('atlas',25)+'<span>上周退货率为 8%。</span></div>'+
      '<div class="sample-mine">'+av(me(),25)+'<span>和前一周比怎么样？</span></div></div>')+
      group('输入与发送',inputRow('shortcut','发送快捷键','Shift + Enter 始终可以换行。',[['enter','Enter'],['ctrl','Ctrl / ⌘ + Enter']])+
        inputRow('suggestions','显示下一步建议','在查询结果下方推荐后续操作，点选后填入草稿。')),
    tasks:()=>group('默认视图',inputRow('tasks','任务中心','每次进入时使用此视图。',[['list','列表'],['board','看板'],['teams','按团队']])+
        inputRow('artifacts','交付物','选择如何浏览报告、文件和版本。',[['list','列表'],['teams','按团队']]))+
      group('待办通知',inputRow('notifyTodo','显示站内提醒','收到新待办时在页面上方提醒。关闭后仍可在「我的待办」处理。')+
        inputRow('badges','显示侧栏待办标记','在左侧导航显示待办数量和任务旁的圆点。')),
    account:()=>group('当前账号',btn('identity',av(me(),37)+'<span class="fill"><b>'+esc(nameOf(me()))+'</b><small>'+esc(people[me()].role)+'</small></span>切换演示身份'+icon('ChevronRight',16),'pref-row pref-link'))+
      group('我的内容',jump('page saved','我的收藏','查看收藏的会话消息。','Bookmark')+
        jump('feedback list','我的反馈','查看、复制或导出本浏览器内的反馈。','MessageSquarePlus'))+
      group('本地原型','<p class="pref-caption">演示数据保存在当前浏览器中。团队协作、权限和外部服务均为模拟。</p>'+
        jump('reset','恢复初始样例','重置所有演示身份的设置、任务和消息，保留反馈。','RotateCcw'))
  };
  return '<main class="page preferences"><header class="head">'+navBtn()+ib('settingsBack','ArrowLeft','返回')+'<h1>Teams 设置</h1>'+spacer+
    '<small id="pref-status" role="status">'+icon('Check',14)+'更改自动保存</small></header>'+
    '<div class="pref-layout"><nav class="pref-nav" aria-label="设置分类">'+
    Object.entries(settingsTabs).map(([key,[i,name]])=>'<button type="button" data-act="settingsTab '+key+'"'+(tab===key?' aria-current="page"':'')+'>'+icon(i,17)+name+'</button>').join('')+
    '</nav><div class="pref-main scroll" data-keep="settings-'+tab+'"><div class="pref-content"><h2>'+settingsTabs[tab][1]+'</h2>'+
    content[tab]()+'</div></div></div></main>';
}
function preferencesAction(cmd,k){
  if(cmd==='settings'){
    if(ui.page!=='settings')goPage('settings');
    else if(ui.showNav){ui.showNav=false;render()}
    return true;
  }
  if(cmd==='settingsBack'){
    if(history.state?.fromTeams)history.back();else goPage('desk');
    return true;
  }
  if(cmd==='settingsTab'){
    ui.settingsTab=settingTab(k);
    history.replaceState(history.state,'','#page/settings/'+ui.settingsTab);
    render();$('.pref-nav [aria-current]')?.focus();return true;
  }
  return false;
}
document.addEventListener('change',e=>{
  const input=e.target;
  if(!input.matches('.preferences [data-pref]'))return;
  const prefs=preferences();
  prefs[input.id]=input.type==='checkbox'?input.checked:input.value;
  if(input.id==='panel')ui.panel=panelDefault();
  if(input.id==='deskTeam')ui.deskTeam=preferredTeam();
  if(input.id==='notifyTodo'&&!prefs.notifyTodo)el('arrival')?.remove();
  const saved=save();
  if(input.id==='badges')render();
  el('pref-status').textContent=saved?'已保存到本机':'仅本页生效';
});
