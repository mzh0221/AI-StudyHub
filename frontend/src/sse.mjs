export async function consumeSSE(response, onEvent) {
  if (!response.ok) {const body=await response.json().catch(()=>({}));throw new Error(body.message||`请求失败 (${response.status})`)}
  if (!response.body) throw new Error('浏览器不支持流式响应')
  const reader=response.body.getReader(), decoder=new TextDecoder();let buffer=''
  const parse=block=>{let event='message';const data=[];for(const line of block.split('\n')) {if(line.startsWith('event:')) event=line.slice(6).trim();if(line.startsWith('data:')) data.push(line.slice(5).replace(/^ /,''))} if(data.length){const raw=data.join('\n');let value=raw;if(!['message','token'].includes(event)){try{value=JSON.parse(raw)}catch{}}onEvent(event,value)}}
  try {while(true){const {value,done}=await reader.read();buffer+=decoder.decode(value,{stream:!done});buffer=buffer.replace(/\r\n/g,'\n');let i;while((i=buffer.indexOf('\n\n'))>=0){parse(buffer.slice(0,i));buffer=buffer.slice(i+2)}if(done){if(buffer.trim())parse(buffer);break}}}finally{reader.releaseLock()}
}
