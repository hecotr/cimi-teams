import {buildSync} from 'esbuild';
import {execFileSync} from 'node:child_process';
execFileSync('./node_modules/.bin/tailwindcss',['-i','kit.css','-o','utilities.css','--minify']);
buildSync({entryPoints:['mount.jsx'],bundle:true,minify:true,jsx:'automatic',outfile:'kit.js',legalComments:'inline',
  banner:{js:'/*! Liquid Glass UI · eb79ea7\n'+readFileSync('vendor/liquid-glass/LICENSE','utf8')+'*/'}});
// Optional offline distribution. Open index.html directly for development.
import {readFileSync, writeFileSync} from 'node:fs';
const read=(name,enc='utf8')=>readFileSync(new URL(name,import.meta.url),enc);
const inline=(name,type)=>'data:'+type+';base64,'+read('assets/'+name,'base64');
const logo=inline('cimi.svg','image/svg+xml');
const avatars=inline('profiles.png','image/png');
const license=read('assets/LUCIDE-LICENSE.txt');
const output=process.argv[2]||'../Cimi-ryan.html';
const html=read('index.html')
  .replace(/<link rel="stylesheet" href="\.\/([\w.-]+)">/g,(_,name)=>
    '<style>\n'+read(name).replaceAll('assets/profiles.png',avatars)+'\n</style>')
  .replace(/<script src="([\w.-]+)"><\/script>/g,(_,name)=>{
    const content=(name==='icons.js'?'/*\n'+license+'\n*/\n':'')+read(name);
    return '<script>\n'+content.replace(/<\/script/gi,'<\\/script')+'\n</script>';
  })
  .replaceAll('assets/cimi.svg',logo);
  const bundled=html.replaceAll("assets/night.jpg",inline("night.jpg","image/jpeg")).replaceAll("assets/lake.jpg",inline("lake.jpg","image/jpeg"));
writeFileSync(output,bundled);
console.log(output+' · '+(Buffer.byteLength(bundled)/1048576).toFixed(2)+' MB');
