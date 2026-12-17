const http = require('node:http');
const net = require('node:net');
const fs = require('node:fs');
const path = require('node:path');
const output = path.resolve(process.env.QA_OUTPUT || 'be/target/patient-qa');
fs.mkdirSync(output, {recursive:true});
const mails = [], calls = [];
net.createServer(socket => {
 socket.write('220 qa.local ESMTP\r\n');
 let buffer='', data=false, mail='', to='';
 socket.on('data', chunk => {
  buffer+=chunk.toString(); let index;
  while((index=buffer.indexOf('\r\n'))>=0) {
   const line=buffer.slice(0,index); buffer=buffer.slice(index+2);
   if(data) {
    if(line==='.') { mails.push({to,raw:mail}); fs.writeFileSync(path.join(output,'mails.json'),JSON.stringify(mails,null,2)); data=false;mail='';socket.write('250 received\r\n'); }
    else mail+=line+'\r\n';
   } else if(/^EHLO|^HELO/i.test(line)) socket.write('250-qa.local\r\n250 8BITMIME\r\n');
   else if(/^RCPT TO:/i.test(line)) {to=line;socket.write('250 OK\r\n');}
   else if(/^DATA/i.test(line)) {data=true;socket.write('354 End with dot\r\n');}
   else if(/^QUIT/i.test(line)) {socket.end('221 Bye\r\n');}
   else socket.write('250 OK\r\n');
  }
 }); socket.on('error',()=>{});
}).listen(1026,'127.0.0.1');
http.createServer(async(req,res) => {
 if(req.url==='/__mails') {res.setHeader('Content-Type','application/json');return res.end(JSON.stringify(mails));}
 if(req.url==='/__calls') {res.setHeader('Content-Type','application/json');return res.end(JSON.stringify(calls));}
 let raw='';for await(const chunk of req) raw+=chunk;
 let body;try{body=JSON.parse(raw)}catch{body={}}
 const question=body.contents?.[0]?.parts?.[0]?.text || body.content?.parts?.[0]?.text || '';
 const call={url:req.url,question,at:Date.now(),closed:null};calls.push(call);
 res.on('close',()=>{call.closed=Date.now(); fs.writeFileSync(path.join(output,'ai-calls.json'),JSON.stringify(calls,null,2));});
 if(req.url.includes('embedContent')) {res.setHeader('Content-Type','application/json');return res.end(JSON.stringify({embedding:{values:Array.from({length:3072},(_,i)=>i===0?1:0)}}));}
 if(question.includes('QA_ERROR')) {res.writeHead(500);return res.end('{"error":"controlled QA failure"}');}
 if(req.url.includes('streamGenerateContent')) {
  res.writeHead(200,{'Content-Type':'text/event-stream','Cache-Control':'no-cache'});
  const tokens=['QA: ',question,'. Phản hồi kiểm thử; không phải tư vấn y khoa.'];
  let index=0;const delay=question.includes('QA_SLOW')?700:80;
  const timer=setInterval(()=>{if(index===tokens.length){clearInterval(timer);res.end();return;}res.write('data: '+JSON.stringify({candidates:[{content:{parts:[{text:tokens[index++]}]}}]})+'\n\n');},delay);
  res.on('close',()=>clearInterval(timer)); return;
 }
 const text=question.includes('===1===')?'===1===\nTrích dẫn thử nghiệm.\n===2===\nNguồn thử nghiệm thứ hai.':'Câu hỏi gợi ý một?\nCâu hỏi gợi ý hai?\nCâu hỏi gợi ý ba?';
 res.setHeader('Content-Type','application/json');res.end(JSON.stringify({candidates:[{content:{parts:[{text}]}}]}));
}).listen(8092,'127.0.0.1',()=>console.log('QA SMTP 1026 and Gemini stub 8092 ready'));
