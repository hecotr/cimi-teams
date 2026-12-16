// Optional offline distribution. Open index.html directly for development.
import {readFileSync, writeFileSync} from 'node:fs';
const read=(name,enc='utf8')=>readFileSync(new URL(name,import.meta.url),enc);
const inline=(name,type)=>'data:'+type+';base64,'+read('assets/'+name,'base64');
const logo=inline('cimi.svg','image/svg+xml');
const avatars=inline('profiles.png','image/png');
const license=read('assets/LUCIDE-LICENSE.txt');
const output=process.argv[2]||'Cimi-Teams.html';
const html=read('index.html')
  .replace(/<link rel="stylesheet" href="\.\/([\w.-]+)">/g,(_,name)=>
    '<style>\n'+read(name).replaceAll('assets/profiles.png',avatars)+'\n</style>')
  .replace(/<script src="([\w.-]+)"><\/script>/g,(_,name)=>{
    const content=(name==='icons.js'?'/*\n'+license+'\n*/\n':'')+read(name);
    return '<script>\n'+content.replace(/<\/script/gi,'<\\/script')+'\n</script>';
  })
  .replaceAll('assets/cimi.svg',logo);
writeFileSync(output,html);
console.log(output+' · '+(Buffer.byteLength(html)/1048576).toFixed(2)+' MB');
