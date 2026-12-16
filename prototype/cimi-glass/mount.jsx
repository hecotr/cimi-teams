// Adapter for the prototype's string-rendered pages. Bot keeps the official Liquid Glass send button.
import {createRoot} from 'react-dom/client'
import {flushSync} from 'react-dom'
import {GlassButton} from './vendor/liquid-glass/glass-button'

const roots=new Map()
function mount(node,element){
  if(!roots.has(node))roots.set(node,createRoot(node))
  flushSync(()=>roots.get(node).render(element))
}
window.unmountKit=()=>{
  for(const root of roots.values())root.unmount()
  roots.clear()
}
window.mountKit=()=>{
  const botSend=document.getElementById('botSendMount')
  if(botSend)mount(botSend,<GlassButton material="tinted" size="sm" className="glass-primary bg-[#e9ecff] text-[#3542b5]" data-act="botSend">发送</GlassButton>)
}
