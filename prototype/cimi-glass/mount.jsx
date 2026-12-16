// Adapter for the prototype's string-rendered pages. All controls come from upstream.
import {createRoot} from 'react-dom/client'
import {flushSync} from 'react-dom'
import {useState} from 'react'
import {GlassButton} from './vendor/liquid-glass/glass-button'
import {GlassCard} from './vendor/liquid-glass/glass-card'
import {GlassTabs} from './vendor/liquid-glass/glass-tabs'
import {GlassSelect} from './vendor/liquid-glass/glass-select'
import {
  GlassDropdownMenu,
  GlassDropdownMenuTrigger,
  GlassDropdownMenuContent,
  GlassDropdownMenuItem,
  GlassDropdownMenuSeparator
} from './vendor/liquid-glass/glass-dropdown-menu'
import {GlassButtonGroup, GlassButtonGroupItem} from './vendor/liquid-glass/glass-button-group'

const roots=new Map()
function mount(node,element){
  if(!roots.has(node))roots.set(node,createRoot(node))
  flushSync(()=>roots.get(node).render(element))
}
window.unmountKit=()=>{
  for(const root of roots.values())root.unmount()
  roots.clear()
}

function DeskSelect({initial,options}){
  const [value,setValue]=useState(initial||'')
  return <GlassSelect
    label="接收团队"
    className="desk-select"
    value={value}
    options={options}
    placeholder="自动推荐团队"
    onValueChange={next=>{
      const v=next||''
      setValue(v)
      if(window.setDeskTeam)window.setDeskTeam(v)
    }}
  />
}

function DeskSend(){
  const mountNode=document.getElementById('deskTeamMount')
  const team=mountNode?.dataset.value||''
  const typed=(document.getElementById('desk-text')?.value||'').trim()
  const label=team?(typed?'发送到公共讨论':'进入公共讨论'):(typed?'自动匹配团队':'找合适的团队')
  const act=team?'sendDesk '+team:'recommend'
  return <GlassButton material="tinted" size="sm" className="glass-primary bg-[#e9ecff] text-[#3542b5]" data-act={act}>{label}</GlassButton>
}

function DeskNewMenu(){
  const run=act=>()=>{if(window.dispatch)window.dispatch(act)}
  return <GlassDropdownMenu>
    <GlassDropdownMenuTrigger className="desk-new-trigger">＋ 新建</GlassDropdownMenuTrigger>
    <GlassDropdownMenuContent align="start">
      <GlassDropdownMenuItem onSelect={run('issue')}>创建任务</GlassDropdownMenuItem>
      <GlassDropdownMenuItem onSelect={run('createGroup')}>创建团队</GlassDropdownMenuItem>
      <GlassDropdownMenuSeparator/>
      <GlassDropdownMenuItem onSelect={run('page hub')}>浏览团队服务</GlassDropdownMenuItem>
      <GlassDropdownMenuItem onSelect={run('page guide')}>体验指南</GlassDropdownMenuItem>
    </GlassDropdownMenuContent>
  </GlassDropdownMenu>
}

function DeskQuick(){
  const run=act=>()=>{if(window.dispatch)window.dispatch(act)}
  return <GlassButtonGroup aria-label="快捷操作" size="md">
    <GlassButtonGroupItem onClick={run('issue')}>创建任务</GlassButtonGroupItem>
    <GlassButtonGroupItem onClick={run('createGroup')}>创建团队</GlassButtonGroupItem>
    <GlassButtonGroupItem onClick={run('page hub')}>浏览团队服务</GlassButtonGroupItem>
    <GlassButtonGroupItem onClick={run('page guide')}>体验指南</GlassButtonGroupItem>
  </GlassButtonGroup>
}

function WorkViewTabs({value}){
  return <GlassTabs aria-label="工作视图" size="sm" value={value}
    options={[{value:'list',label:'列表'},{value:'board',label:'看板'},{value:'teams',label:'按团队'}]}
    highlightClassName="bg-white" className="bg-white/70"
    onValueChange={next=>queueMicrotask(()=>{if(window.setWorkView)window.setWorkView(next)})}/>
}

function mountDeskSend(){
  const host=document.getElementById('deskAction')
  if(host)mount(host,<DeskSend/>)
}
window.mountAction=mountDeskSend

window.mountKit=()=>{
  const teamMount=document.getElementById('deskTeamMount')
  if(teamMount){
    let options=[]
    try{options=JSON.parse(teamMount.dataset.options||'[]')}catch{}
    mount(teamMount,<DeskSelect initial={teamMount.dataset.value||''} options={options}/>)
  }
  mountDeskSend()
  const newMount=document.getElementById('deskNewMount')
  if(newMount)mount(newMount,<DeskNewMenu/>)
  const quick=document.getElementById('deskQuick')
  if(quick)mount(quick,<DeskQuick/>)
  const viewTabs=document.getElementById('workViewTabs')
  if(viewTabs){
    const view=document.getElementById('deskWorkBody')?.dataset.view||'list'
    mount(viewTabs,<WorkViewTabs value={view}/>)
  }
  for(const node of document.querySelectorAll('.glass-card-slot')){
    mount(node,<GlassCard tint={.74} blur={14} className="w-full h-full rounded-[18px]"
      optics={{tintColor:'#f4f8ff',borderColor:'#ffffff',borderAlpha:.65,borderWidth:1}}/>)
  }
  const botSend=document.getElementById('botSendMount')
  if(botSend)mount(botSend,<GlassButton material="tinted" size="sm" className="glass-primary bg-[#e9ecff] text-[#3542b5]" data-act="botSend">发送</GlassButton>)
}
