'use strict';
// 首次使用引导：9 步聚焦式导览，跨 Super Cimi、侧栏、工作台、团队、任务、交付物、资源与更多工具。
const onboardState={active:false,index:0,start:null,raf:0};
function onboardSteps(){
  const has=sel=>document.querySelector(sel);
  const rectOf=sel=>{const e=has(sel);if(!e)return null;const r=e.getBoundingClientRect();return r.width&&r.height?r:null};
  function clip(r,cap=9999){
    if(!r)return {x:innerWidth/2-100,y:innerHeight/2-30,width:200,height:60};
    const top=Math.max(8,r.top),bottom=Math.min(innerHeight-8,r.bottom);
    return {x:Math.max(4,r.left),y:top,width:Math.max(40,r.width),height:Math.max(48,Math.min(cap,Math.max(48,bottom-top)))};
  }
  function union(selectors,cap=9999){
    const rs=selectors.map(rectOf).filter(Boolean);
    if(!rs.length)return clip(null);
    const left=Math.min(...rs.map(r=>r.left)),top=Math.min(...rs.map(r=>r.top));
    const right=Math.max(...rs.map(r=>r.right)),bottom=Math.max(...rs.map(r=>r.bottom));
    return clip({left,top,right,bottom},cap);
  }
  return [
    {
      chapter:'开始',
      title:'从一句话开始',
      body:'这里是 Super Cimi，你的个人工作助手。\n直接说出想推进的事，也可以让她帮你查待办、看进度、找报告；发到团队前会先请你确认。',
      placement:'below',next:'下一步',
      prepare(){closeAll();goPage('bot')},
      target(){const r=rectOf('.bot-composer');return r?clip(r):clip(null)}
    },
    {
      chapter:'全局导航',
      title:'侧栏是完整功能地图',
      body:'左上角按钮随时展开或收起侧栏。\n侧栏包含工作台、Super Cimi、交付物、资源、团队会话，以及团队管理和更多工具。',
      placement:'right',next:'下一步',
      prepare(){
        closeAll();goPage('desk');
        ui.sideOpen=true;ui.moreTools=true;
        ui.showNav=innerWidth<=790;
        render();
      },
      target(){return clip(rectOf('.side'))}
    },
    {
      chapter:'工作台',
      title:'发起工作，处理待办',
      body:'顶部用一句话发起新工作，或选择团队直接发送。\n「需要我处理」集中展示验收、授权、补充信息等需要你决定的事项。',
      placement:'bottom',next:'下一步',
      prepare(){
        closeAll();goPage('desk');
        ui.sideOpen=true;ui.moreTools=true;ui.showNav=false;
        render();
        const sc=has('.desk-scroll');if(sc)sc.scrollTop=0;
      },
      target(){return union(['.desk-hero','.desk-attention'],480)}
    },
    {
      chapter:'工作台',
      title:'我的工作：列表、看板与筛选',
      body:'任务中心的能力融在工作台：搜索、按状态/团队筛选，切换列表、看板、按团队。\n点击任务行可展开查看分工、进展和下一步。',
      placement:'bottom',next:'下一步',
      prepare(){
        closeAll();goPage('desk');
        ui.sideOpen=true;ui.moreTools=true;ui.showNav=false;ui.view='board';
        render();
        const w=has('.desk-work'),sc=has('.desk-scroll');
        if(w&&sc)sc.scrollTop=Math.max(0,w.offsetTop-12);
      },
      target(){return union(['.desk-work'],520)}
    },
    {
      chapter:'团队协作',
      title:'团队会话：公共讨论',
      body:'了解团队成员、公共讨论与任务卡；用 @ 提及成员，消息可转为任务或补充到已有任务。\n顶部可切换团队、查看响应策略和成员。',
      placement:'below',next:'下一步',
      prepare(){
        closeAll();
        const g=D.groups.find(x=>x.id==='sales'&&x.enabled&&owned(x))||D.groups.find(x=>x.enabled&&!x.archived&&owned(x));
        if(g){
          ui.sideOpen=true;ui.moreTools=true;ui.showNav=false;
          goRoom(g.id);ui.panel=false;ui.tab='chat';render(true);
        }else goPage('desk');
      },
      target(){return union(['.room-main'],520)}
    },
    {
      chapter:'团队协作',
      title:'任务会话：分工与进度',
      body:'左侧查看任务讨论与工作项；右侧切换概览、成员与分工、产物、上下文和动态。\n标题旁的「任务管理」可调整编排、运行权限与任务设置。',
      placement:'left',next:'下一步',
      prepare(){
        closeAll();
        const t=T('042')||D.tasks.find(x=>!x.archived&&x.members?.includes(me()))||D.tasks.find(x=>!x.archived);
        if(t){
          ui.sideOpen=true;ui.moreTools=true;ui.showNav=false;
          goRoom(t.id);ui.panel=true;ui.sideTab='summary';ui.tab='chat';render();
        }else goPage('desk');
      },
      target(){const r=rectOf('.panel');return r?clip(r):union(['.room-main'],520)}
    },
    {
      chapter:'成果与资料',
      title:'交付物：跨任务成果中心',
      body:'按团队和状态查找所有正式交付与版本，查看验收状态，点击即可预览并追溯到所属任务。',
      placement:'bottom',next:'下一步',
      prepare(){
        closeAll();goPage('artifacts');
        ui.sideOpen=true;ui.moreTools=true;ui.showNav=false;
        render();
      },
      target(){return union(['#pageContent'],520)}
    },
    {
      chapter:'成果与资料',
      title:'资源与团队管理',
      body:'资源库统一管理代码库、知识库和文档，并绑定到团队。\n团队管理可设置成员职责、团队资源、协作编排与发布版本。',
      placement:'bottom',next:'下一步',
      prepare(){
        closeAll();goPage('teams');
        ui.sideOpen=true;ui.moreTools=true;ui.showNav=false;
        render();
      },
      target(){return union(['#pageContent'],520)}
    },
    {
      chapter:'更多能力',
      title:'更多工具：服务与运行治理',
      body:'Teams Hub 浏览和调用已发布团队服务；运行与评估查看监控、权限、审计与成本。\n体验指南可随时重新打开这份引导。',
      placement:'right',next:'开始使用',
      prepare(){
        closeAll();goPage('hub');
        ui.sideOpen=true;ui.moreTools=true;ui.showNav=false;
        render();
      },
      target(){return union(['.side > .actions.bottom'],700)}
    }
  ];
}
function onboardEnsureStyle(){
  if(document.getElementById('ob-style'))return;
  const st=document.createElement('style');st.id='ob-style';
  st.textContent=`
  #ob-mock{position:fixed;inset:0;z-index:9999;font-family:Inter,"Segoe UI","PingFang SC","Microsoft YaHei",sans-serif;pointer-events:auto}
  #ob-mock .ob-spot{position:fixed;border-radius:16px;box-shadow:0 0 0 9999px rgba(15,23,42,.46),0 0 0 2px rgba(255,255,255,.96),0 0 0 6px rgba(79,86,216,.22);pointer-events:none;transition:left .18s ease,top .18s ease,width .18s ease,height .18s ease}
  #ob-mock .ob-card{position:fixed;width:min(372px,calc(100vw - 24px));background:#fff;border:1px solid #dfe3ee;border-radius:17px;box-shadow:0 18px 50px rgba(15,23,42,.26);padding:17px 19px 14px;color:#1b2333;pointer-events:auto;box-sizing:border-box}
  #ob-mock .ob-chapter{font-size:10.5px;color:#8a93a6;letter-spacing:.6px;margin-bottom:4px}
  #ob-mock .ob-step{font-size:11.5px;color:#4f56d8;font-weight:650;letter-spacing:.4px}
  #ob-mock h3{font-size:17px;margin:6px 0 7px;font-weight:650;letter-spacing:-.3px;line-height:1.35}
  #ob-mock p{font-size:13px;line-height:1.72;color:#525d75;margin:0;white-space:pre-wrap}
  #ob-mock .ob-foot{display:flex;align-items:center;gap:9px;margin-top:14px}
  #ob-mock .ob-dots{display:flex;gap:5px;align-items:center}
  #ob-mock .ob-dot{width:6px;height:6px;border-radius:50%;background:#d8ddea}
  #ob-mock .ob-dot.on{width:16px;border-radius:4px;background:#4f56d8}
  #ob-mock .ob-spacer{flex:1}
  #ob-mock .ob-link{font-size:12.5px;color:#8a93a6;background:none;border:0;cursor:pointer;padding:6px 2px;white-space:nowrap}
  #ob-mock .ob-link:hover{color:#4f56d8}
  #ob-mock .ob-next{background:#4f56d8;color:#fff;border:0;border-radius:9px;padding:8px 15px;font-size:13px;font-weight:600;cursor:pointer;white-space:nowrap}
  #ob-mock .ob-next:hover{background:#3f47c5}
  #ob-mock .ob-arrow{position:absolute;width:12px;height:12px;background:#fff;border-left:1px solid #dfe3ee;border-top:1px solid #dfe3ee}
  @media(max-width:790px){
    #ob-mock .ob-card{left:12px!important;right:12px;width:auto;bottom:12px!important;top:auto!important;padding:15px 16px 13px}
    #ob-mock h3{font-size:16px}
    #ob-mock p{font-size:12.5px}
    #ob-mock .ob-link{font-size:12px}
    #ob-mock .ob-next{padding:8px 13px}
    #ob-mock .ob-arrow{display:none}
  }`;
  document.head.appendChild(st);
}
function onboardDraw(){
  if(!onboardState.active)return;
  const steps=onboardSteps(),step=steps[onboardState.index];
  if(!step)return;
  const r=step.target();
  const pad=8;
  const x=Math.max(4,r.x-pad),y=Math.max(4,r.y-pad),w=r.width+pad*2,h=r.height+pad*2;
  const root=document.getElementById('ob-mock');
  if(!root)return;
  const total=steps.length,stepNo=onboardState.index+1;
  root.innerHTML='<div class="ob-spot" style="left:'+x+'px;top:'+y+'px;width:'+w+'px;height:'+h+'px"></div>'+
    '<div class="ob-card" role="dialog" aria-modal="true" aria-label="使用引导：'+esc(step.title)+'">'+
    '<div class="ob-chapter">'+esc(step.chapter)+'</div>'+
    '<div class="ob-step">步骤 '+stepNo+' / '+total+'</div>'+
    '<h3>'+esc(step.title)+'</h3><p>'+esc(step.body)+'</p>'+
    '<div class="ob-foot"><div class="ob-dots">'+Array.from({length:total},(_,i)=>'<span class="ob-dot'+(i<stepNo?' on':'')+'"></span>').join('')+'</div>'+
    '<span class="ob-spacer"></span>'+
    (stepNo>1?'<button type="button" class="ob-link" data-ob="back">上一步</button>':'')+
    (stepNo<total?'<button type="button" class="ob-link" data-ob="skip">跳过引导</button>':'')+
    '<button type="button" class="ob-next" data-ob="next">'+esc(step.next)+'</button></div></div>';
  const card=root.querySelector('.ob-card');
  const cw=card.offsetWidth,ch=card.offsetHeight;
  const vw=innerWidth,vh=innerHeight;
  let placement=innerWidth<=790?'mobile':step.placement;
  if(placement==='right'){
    const left=x+w+20,top=Math.max(16,Math.min(vh-ch-16,y+h/2-ch/2));
    if(left+cw>vw-16)placement='below';else{card.style.left=left+'px';card.style.top=top+'px';}
  }
  if(placement==='left'){
    const left=Math.max(16,x-cw-20),top=Math.max(16,Math.min(vh-ch-16,y+h/2-ch/2));
    if(left<16||x-cw-20<16)placement='below';else{card.style.left=left+'px';card.style.top=top+'px';}
  }
  if(placement==='below'){
    let left=Math.max(16,Math.min(vw-cw-16,x+w/2-cw/2));
    let top=y+h+18;
    if(top+ch>vh-16)top=Math.max(16,y-ch-18);
    card.style.left=left+'px';card.style.top=top+'px';
    const arrow=document.createElement('i');arrow.className='ob-arrow';
    arrow.style.left=Math.max(22,Math.min(cw-30,x+w/2-left-6))+'px';
    if(top<y){arrow.style.bottom='-7px';arrow.style.transform='rotate(225deg)'}else{arrow.style.top='-7px';arrow.style.transform='rotate(45deg)'}
    card.appendChild(arrow);
  }
  if(placement==='bottom'){
    card.style.left=Math.max(16,(vw-cw)/2)+'px';card.style.bottom='22px';card.style.top='auto';
  }
  root.querySelector('[data-ob="back"]')?.addEventListener('click',()=>onboardToggle(-1));
  root.querySelector('[data-ob="skip"]')?.addEventListener('click',()=>finishOnboarding());
  root.querySelector('[data-ob="next"]')?.addEventListener('click',()=>{
    if(onboardState.index>=steps.length-1)finishOnboarding();else onboardToggle(1);
  });
  root.querySelector('.ob-next')?.focus({preventScroll:true});
}
function onboardShowStep(index){
  if(!onboardState.active)return;
  const steps=onboardSteps();
  onboardState.index=Math.max(0,Math.min(steps.length-1,index));
  const step=steps[onboardState.index];
  try{step.prepare()}catch(e){console.error(e);goPage('desk')}
  onboardEnsureStyle();
  let root=document.getElementById('ob-mock');
  if(!root){root=document.createElement('div');root.id='ob-mock';document.body.appendChild(root)}
  cancelAnimationFrame(onboardState.raf);
  onboardState.raf=requestAnimationFrame(()=>onboardDraw());
}
function onboardToggle(delta){onboardShowStep(onboardState.index+delta)}
function startOnboarding(){
  if(onboardState.active)return;
  D.prefs??={};
  D.prefs.onboarded=true;
  save();
  onboardState.active=true;
  onboardState.index=0;
  onboardState.start={
    kind:ui.page==='chat'?'room':'page',
    key:ui.page==='chat'?context().id:ui.page,
    page:ui.page,view:ui.view,sideOpen:ui.sideOpen,showNav:ui.showNav,moreTools:ui.moreTools
  };
  onboardEnsureStyle();
  let root=document.getElementById('ob-mock');
  if(!root){root=document.createElement('div');root.id='ob-mock';document.body.appendChild(root)}
  onboardShowStep(0);
}
function finishOnboarding(){
  if(!onboardState.active)return;
  onboardState.active=false;
  cancelAnimationFrame(onboardState.raf);
  document.getElementById('ob-mock')?.remove();
  const s=onboardState.start;onboardState.start=null;
  if(s){
    if(s.kind==='room'&&anyRoom(s.key))goRoom(s.key);
    else goPage(s.kind==='page'&&(s.page==='bot'||navPages[s.page])?s.page:'desk');
    Object.assign(ui,{view:s.view,sideOpen:s.sideOpen,showNav:s.showNav,moreTools:s.moreTools});
    render();
  }
  toast('可随时在「体验指南」重新查看使用引导');
}
document.addEventListener('keydown',e=>{
  if(!onboardState.active)return;
  if(e.key==='Escape'){e.preventDefault();e.stopImmediatePropagation();finishOnboarding();return}
  if(e.key==='ArrowRight'||e.key==='Enter'){
    if(e.target?.closest?.('#ob-mock')&&e.key==='Enter')return;
    e.preventDefault();e.stopImmediatePropagation();
    const total=onboardSteps().length;
    if(onboardState.index>=total-1)finishOnboarding();else onboardToggle(1);
  }
  if(e.key==='ArrowLeft'){e.preventDefault();e.stopImmediatePropagation();if(onboardState.index>0)onboardToggle(-1)}
});
window.addEventListener('resize',()=>{
  if(!onboardState.active)return;
  cancelAnimationFrame(onboardState.raf);
  onboardState.raf=requestAnimationFrame(()=>onboardDraw());
});
window.addEventListener('scroll',()=>{
  if(!onboardState.active)return;
  cancelAnimationFrame(onboardState.raf);
  onboardState.raf=requestAnimationFrame(()=>onboardDraw());
},true);
