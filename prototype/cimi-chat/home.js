'use strict';

// 工作台以一条消息为起点，个人工作在独立的栏内滚动。
function deskOverview(){
  const pending=mine(),story=homeStory();
  const list=D.tasks.filter(t=>!t.archived&&canRead(t)).sort(taskOrder);
  function queueItem(a){
    const t=T(a.tid),review=t===story&&a.kind==='review'&&t.state==='review';
    return btn(review?'checkpoint':'todo '+a.id,
      '<div class="fill"><b class="cut">'+esc(a.title)+' '+qr(a.version)+'</b><small class="cut">T-'+t.id+' · '+esc(t.name)+'</small></div>'+
      (review?'<span class="resume-review">继续验收</span>':icon('ChevronRight',15)),'rail-row',a.title+' · '+a.due+' 前');
  }
  function taskItem(t){
    return btn('task '+t.id,dot(t)+'<div class="fill"><b class="cut">'+esc(t.name)+'</b><small class="cut">'+esc(currentTip(t))+'</small></div>'+state(t),'rail-row',t.name+' · '+stateOf(t));
  }
  return '<aside class="desk-rail scroll" aria-label="我的工作" data-keep="desk-overview">'+
    '<section>'+sect('我的待办 '+counter(pending.length),link('page todo','全部','ChevronRight'))+
      (pending.slice(0,4).map(queueItem).join('')||'<p class="muted">暂无待处理事项</p>')+'</section>'+
    '<section>'+sect('我参与的任务',link('page tasks mine','全部','ChevronRight'))+
      (list.slice(0,5).map(taskItem).join('')||'<p class="muted">尚未参与任务</p>')+'</section></aside>';
}
function dashboard(){
  const folded=!preferences().showRail;
  return '<main class="page home-page'+(folded?' compact':'')+'">'+
    '<header class="head">'+navBtn()+'<h1>工作台</h1>'+label('本地模拟')+spacer+
      link('page guide','体验指南','BookOpen')+
      ib('feedback','MessageSquarePlus','记录反馈')+
      ib('deskFold',folded?'PanelRightOpen':'PanelRightClose',folded?'展开我的工作':'收起我的工作',18,'rail-toggle')+'</header>'+
    '<div class="desk-grid"><div class="desk-main scroll" data-keep="desk">'+
      '<div class="desk"><div class="greet"><h2>'+esc(nameOf(me()))+'，今天想交给团队什么事？</h2></div>'+
      '<div class="askbox"><textarea id="desk-text" maxlength="500" rows="3" aria-label="输入问题或描述任务" placeholder="问一个问题，或描述想要的结果…">'+esc(D.drafts.desk||'')+'</textarea>'+
        '<div class="button-row desk-send">'+deskPicker()+link('hint ask','试填退货率问题','Sparkles')+spacer+'<span id="deskAction">'+deskAction()+'</span></div><div id="suggested" aria-live="polite"></div></div>'+
      '<div class="deskLinks">'+link('issue','创建任务','SquareCheckBig')+link('createGroup','创建团队','UsersRound')+link('page hub','浏览团队服务','Globe')+'</div></div>'+
      '<div class="desk-bottom">'+link('fresh','从头体验','CirclePlay')+link('feedback list','我的反馈','NotebookPen')+'</div>'+
    '</div>'+deskOverview()+'</div></main>';
}
