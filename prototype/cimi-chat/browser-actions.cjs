'use strict';
// 所有入口都由可见按钮或键盘访问。让原有业务回归共用收拢后的导航。
function navigation(p){
  const visible=act=>p.locator('[data-act="'+act+'"]:visible').first();
  const click=act=>visible(act).click();
  const viaSearch=async(key,query='')=>{
    await p.keyboard.press('Control+k');
    await p.fill('#finder',query);
    return p.locator('#found [data-act="'+key+'"]').first().click();
  };
  return async key=>{
    const [command,id]=key.split(' ');
    if(await visible(key).count())return click(key);
    if(command==='page'){
      if(await p.locator('.nav-veil').isVisible())await p.keyboard.press('Escape');
      return viaSearch(key);
    }
    if(command==='task')return viaSearch(key,'T-'+id);
    if(command==='group'){await click('switchGroup');return p.locator('#pop [data-act="'+key+'"]').click()}
    if(command==='detail'||command==='invite'||command==='bind'||command==='quickDraft'){
      if(!await p.locator('.panel:visible').count())await click('panel');
      if(command==='bind')await click('detail context');
    }
    if(['control','flow','adapt','source'].includes(command))await click('roomMore');
    if(['settings','feedback'].includes(command)){
      if(!await visible('govern').count())await click('nav');
      await click('govern');
    }
    return click(key);
  };
}
const nextWork=p=>p.locator('.next .primary:visible,.decision [data-act^="todo "]:visible,.decision [data-act^="version "]:visible').first().click();
module.exports={navigation,nextWork};
