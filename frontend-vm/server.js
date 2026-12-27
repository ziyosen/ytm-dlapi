'use strict';
const http=require('http'),fs=require('fs'),path=require('path');
const root=path.join(__dirname,'public'), port=Number(process.env.PORT||3005);
const api=process.env.ZEINTH_API||'https://zeinth-music-production.up.railway.app';
const types={'.html':'text/html; charset=utf-8','.js':'text/javascript','.css':'text/css','.svg':'image/svg+xml','.webmanifest':'application/manifest+json','.png':'image/png','.ico':'image/x-icon'};
http.createServer(async(req,res)=>{
 try{
  const u=new URL(req.url,'http://x');
  if(u.pathname.startsWith('/api/')||u.pathname==='/health'){
   const headers={}; for(const k of ['range','accept','user-agent']) if(req.headers[k])headers[k]=req.headers[k];
   const up=await fetch(api+u.pathname+u.search,{headers,redirect:'manual'});
   res.writeHead(up.status,Object.fromEntries([...up.headers].filter(([k])=>!['content-encoding','transfer-encoding','connection'].includes(k))));
   if(up.body){for await(const c of up.body)res.write(c);} return res.end();
  }
  let f=path.join(root,u.pathname==='/'?'index.html':decodeURIComponent(u.pathname));
  if(!f.startsWith(root)||!fs.existsSync(f)||fs.statSync(f).isDirectory())f=path.join(root,'index.html');
  res.writeHead(200,{'Content-Type':types[path.extname(f)]||'application/octet-stream','Cache-Control':f.endsWith('index.html')||f.endsWith('sw.js')?'no-cache':'public,max-age=86400'});
  fs.createReadStream(f).pipe(res);
 }catch(e){res.writeHead(502,{'Content-Type':'application/json'});res.end(JSON.stringify({error:'Backend musik belum terjangkau'}));}
}).listen(port,'0.0.0.0',()=>console.log('zeinth frontend vm',port,'api',api));
