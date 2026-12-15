import {test,after} from 'node:test'
import assert from 'node:assert/strict'
import {fileURLToPath} from 'node:url'
import {JSDOM} from 'jsdom'
import {loadComponent} from './helpers/component.mjs'
const {window}=new JSDOM('<!doctype html><html><body></body></html>',{url:'http://localhost:5173/',pretendToBeVisual:true})
window.HTMLElement.prototype.scrollTo=function(options){this.scrollTop=options.top}
for(const key of ['window','document','location','sessionStorage','Element','HTMLElement','SVGElement','Node','Document','ShadowRoot'])globalThis[key]=key==='window'?window:window[key]
const {createApp,nextTick}=await import('vue')
const App=await loadComponent(fileURLToPath(new URL('../src/App.vue',import.meta.url)))
const doc=(id,folderId=null,status='READY')=>({id,filename:id+'.pdf',folderId,status,pageCount:3,chunkCount:4,fileSize:1024,createdAt:'2026-11-07T00:00:00Z'})
const json=value=>new Response(JSON.stringify(value),{headers:{'Content-Type':'application/json'}})
async function tick(){await new Promise(r=>setImmediate(r));await nextTick()}
async function until(predicate){for(let i=0;i<80;i++){await tick();if(predicate())return}assert.fail('UI did not settle')}
function button(label,root=document){
 const result=[...root.querySelectorAll('button')].find(el=>{
  const content=el.cloneNode(true)
  for(const decoration of content.querySelectorAll('[aria-hidden="true"]'))decoration.remove()
  return content.textContent.replace(/\s+/g,' ').trim()===label
 })
 assert.ok(result,`Missing button ${label}`)
 return result
}
function type(element,value){element.value=value;element.dispatchEvent(new window.Event('input',{bubbles:true}))}
function choose(element,value){element.value=value;element.dispatchEvent(new window.Event('change',{bubbles:true}))}
function setup(format='pdf',configure=()=>{}){
 sessionStorage.clear();location.hash='#/library';document.body.innerHTML='<div id="app"></div>'
 const state={documents:[{...doc('network','course'),filename:'network.'+format},doc('java'),doc('failed',null,'FAILED')],folders:[{id:'course',name:'计算机网络',parentId:null,documentCount:1}],calls:[]}
 configure(state)
 globalThis.fetch=async(url,options={})=>{
  const body=options.body instanceof FormData?options.body:options.body?JSON.parse(options.body):null;state.calls.push({url,method:options.method||'GET',body})
  if(state.respond){const custom=await state.respond(url,options,body);if(custom!==undefined)return custom}
  if(url==='/api/folders'&&!options.method)return json(state.folders)
  if(url.startsWith('/api/documents?'))return json(state.documents)
  if(url==='/api/folders'&&options.method==='POST'){const folder={id:'new-folder',...body,documentCount:0};state.folders.push(folder);return json(folder)}
  if(url==='/api/documents/folder'){for(const d of state.documents)if(body.documentIds.includes(d.id))d.folderId=body.folderId;return new Response(null,{status:204})}
  if(url.startsWith('/api/documents/network/excerpt?')){
   const location=Number(url.split('=')[1])
   const locationLabel=format==='pdf'?`第 ${location} 页`:(['docx','md'].includes(format)?'正文块 ':'幻灯片 ')+location
   return json({documentId:'network',filename:'network.'+format,location,totalLocations:3,locationLabel,text:format==='pdf'&&location===2?'':'位置'+location+'的正文'})
  }
  if(url==='/api/rag/stream')return new Response(('event: sources\ndata: [{"id":"S1","source":{"documentId":"network","filename":"network.pdf","pageNumber":2,"content":"可追溯原文"}}]\n\nevent: token\ndata: 解释\n\nevent: done\ndata: {"answer":"网络解释 [S1]","refused":false}\n\n').replace('network.pdf','network.'+format))
  if(url==='/api/chat/stream')return new Response('data: 通用学习方法\n\n')
  if(url==='/api/quiz')return json({quiz:{questions:[{question:'测试题',options:['甲','乙','丙','丁'],answerIndex:0,explanation:'解析',citationId:'S1'}]},citations:[]})
  throw Error('Unexpected request '+url)
 }
 const app=createApp(App);app.mount('#app');return {state,app}
}
after(()=>window.close())
test('library to scoped study streams answers and keeps them across navigation and scope changes',async()=>{
 const {state,app}=setup()
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  const network=[...document.querySelectorAll('.document-table tbody tr')].find(el=>el.textContent.includes('network.pdf'))
  button('学习',network).click();await tick()
  type(document.querySelector('.composer textarea'),'解释网络');document.querySelector('.composer').dispatchEvent(new window.Event('submit',{bubbles:true,cancelable:true}))
  await until(()=>document.querySelector('.answer')?.textContent.includes('解释网络')&&document.body.textContent.includes('网络解释'))
  assert.deepEqual(state.calls.find(c=>c.url==='/api/rag/stream').body.documentIds,['network'])
  assert.ok(document.body.textContent.includes('可追溯原文'))
  button('资料库',document.querySelector('.primary-nav')).click();await tick()
  button('学习对话',document.querySelector('.primary-nav')).click();await tick()
  assert.ok(document.body.textContent.includes('网络解释'))
  document.querySelector('.scope-button').click();await tick()
  const checks=[...document.querySelectorAll('.scope-list input')];checks[0].click();checks[1].click();await tick();button('使用这些资料').click();await tick()
  assert.equal(document.querySelectorAll('.messages .message').length,0)
  assert.equal(document.querySelectorAll('.session-row').length,2)
  const old=[...document.querySelectorAll('.session-title')].find(el=>el.textContent.includes('解释网络'));old.click();await tick()
  assert.ok(document.body.textContent.includes('网络解释'))
 }finally{app.unmount()}
})
test('folder creation and file move use persisted endpoints and update the library',async()=>{
 const {state,app}=setup()
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  button('新建文件夹').click();await tick();type(document.querySelector('.modal input'),'期末复习');choose(document.querySelector('.modal select'),'course')
  document.querySelector('.modal').dispatchEvent(new window.Event('submit',{bubbles:true,cancelable:true}));await until(()=>!document.querySelector('.modal'))
  assert.deepEqual(state.calls.find(c=>c.url==='/api/folders'&&c.method==='POST').body,{name:'期末复习',parentId:'course'})
  assert.ok(document.querySelector('h1').textContent.includes('期末复习'))
  button('资料库',document.querySelector('.primary-nav')).click();document.querySelector('.folder-tree button').click();await tick()
  const row=[...document.querySelectorAll('.document-table tbody tr')].find(el=>el.textContent.includes('java.pdf'))
  button('移动',row).click();await tick();choose(document.querySelector('.modal select'),'new-folder');document.querySelector('.modal').dispatchEvent(new window.Event('submit',{bubbles:true,cancelable:true}))
  await until(()=>state.calls.some(c=>c.url==='/api/documents/folder')&&!document.querySelector('.modal'))
  assert.deepEqual(state.calls.find(c=>c.url==='/api/documents/folder').body,{documentIds:['java'],folderId:'new-folder'})
  assert.equal(state.documents.find(d=>d.id==='java').status,'READY')
 }finally{app.unmount()}
})
test('free questions use chat and practice waits for an explicit READY scope',async()=>{
 const {state,app}=setup()
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  button('学习对话',document.querySelector('.primary-nav')).click();await tick();button('自由提问').click();await tick()
  type(document.querySelector('.composer textarea'),'如何复习');document.querySelector('.composer').dispatchEvent(new window.Event('submit',{bubbles:true,cancelable:true}))
  await until(()=>document.body.textContent.includes('通用学习方法'))
  assert.ok(state.calls.some(c=>c.url==='/api/chat/stream'));assert.ok(!state.calls.some(c=>c.url==='/api/rag/stream'))
  button('依据资料').click();await tick();assert.equal(document.querySelectorAll('.scope-list label').length,2)
  document.querySelector('.scope-list input').click();await tick();button('使用这些资料').click();await tick()
  button('生成练习').click();await until(()=>document.body.textContent.includes('测试题'))
  assert.deepEqual(state.calls.find(c=>c.url==='/api/quiz').body.documentIds,['network'])
  assert.equal(document.querySelectorAll('.session-row').length,2)
 }finally{app.unmount()}
})
test('Chinese composition Enter keeps the draft and does not send a request',async()=>{
 const {state,app}=setup()
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  const row=[...document.querySelectorAll('.document-table tbody tr')].find(el=>el.textContent.includes('network.pdf'));button('学习',row).click();await tick()
  const textarea=document.querySelector('.composer textarea');type(textarea,'正在输入')
  textarea.dispatchEvent(new window.KeyboardEvent('keydown',{key:'Enter',isComposing:true,bubbles:true,cancelable:true}));await tick()
  assert.equal(state.calls.filter(c=>c.url==='/api/rag/stream').length,0);assert.equal(textarea.value,'正在输入')
 }finally{app.unmount()}
})
test('practice without a scope resumes the requested task after choosing documents',async()=>{
 const {state,app}=setup()
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  button('学习对话',document.querySelector('.primary-nav')).click();await tick()
  button('生成练习').click();await tick()
  assert.ok(document.querySelector('.scope-dialog'));assert.ok(!state.calls.some(c=>c.url==='/api/quiz'))
  document.querySelector('.scope-list input').click();await tick();button('使用这些资料').click()
  await until(()=>document.body.textContent.includes('测试题'))
  assert.deepEqual(state.calls.find(c=>c.url==='/api/quiz').body.documentIds,['network'])
  assert.ok(!state.calls.some(c=>c.url==='/api/rag/stream'))
 }finally{app.unmount()}
})
test('Word opens a numbered text preview and keeps a download link to the original',async()=>{
 const {state,app}=setup('docx')
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  for(const ext of ['.doc','.docx','.ppt','.pptx'])assert.ok(document.querySelector('input[type=file]').accept.includes(ext))
  const row=[...document.querySelectorAll('.document-table tbody tr')].find(el=>el.textContent.includes('network.docx'))
  assert.ok(row.textContent.includes('3 个正文块'));row.querySelector('.file-title').click()
  await until(()=>document.querySelector('.preview-text')?.textContent==='位置1的正文')
  assert.ok(document.querySelector('.document-preview').textContent.includes('正文块 1'))
  assert.equal(document.querySelector('.document-preview a').getAttribute('href'),'/api/documents/network/file')
  button('下一处').click();await until(()=>document.querySelector('.preview-text')?.textContent==='位置2的正文')
  assert.ok(state.calls.some(c=>c.url==='/api/documents/network/excerpt?location=2'))
 }finally{app.unmount()}
})
test('PowerPoint citations display slide numbers and open that exact slide text',async()=>{
 const {state,app}=setup('pptx')
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  const row=[...document.querySelectorAll('.document-table tbody tr')].find(el=>el.textContent.includes('network.pptx'));button('学习',row).click();await tick()
  type(document.querySelector('.composer textarea'),'解释幻灯片');document.querySelector('.composer').dispatchEvent(new window.Event('submit',{bubbles:true,cancelable:true}))
  await until(()=>document.body.textContent.includes('网络解释'))
  assert.ok(document.querySelector('.sources').textContent.includes('幻灯片 2'))
  button('查看对应正文').click();await until(()=>document.querySelector('.preview-text')?.textContent==='位置2的正文')
  assert.ok(state.calls.some(c=>c.url==='/api/documents/network/excerpt?location=2'))
 }finally{app.unmount()}
})

test('library shows saved recognition problems and previews PDF pages before the document can be used for questions',async()=>{
 const {app}=setup('pdf',state=>{
  Object.assign(state.documents[0],{status:'PARSED',errorCode:'EMBEDDING_FAILED'})
  Object.assign(state.documents[2],{pageCount:0,errorCode:'NO_EXTRACTABLE_TEXT'})
 })
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  const row=filename=>[...document.querySelectorAll('.document-table tbody tr')].find(el=>el.textContent.includes(filename))
  assert.match(row('failed.pdf').textContent,/识别失败.*没有读出文字/)
  assert.match(row('java.pdf').textContent,/可提问/)
  const pdf=row('network.pdf')
  assert.match(pdf.textContent,/准备提问失败.*文字已读出/)
  assert.doesNotMatch(pdf.textContent,/学习 ↗/)
  button('预览文字',pdf).click()
  await until(()=>document.querySelector('.preview-text')?.textContent==='位置1的正文')
  assert.match(document.querySelector('.document-preview').textContent,/第 1 页/)
  button('下一处').click()
  await until(()=>document.querySelector('.preview-text')?.textContent.includes('这一页没有读出文字'))
  assert.match(document.querySelector('.document-preview').textContent,/第 2 页/)
 }finally{app.unmount()}
})
test('inline citations open a highlighted reader beside the answer on wide screens',async()=>{
 const originalWidth=window.innerWidth;window.innerWidth=1500
 const {state,app}=setup('pptx',state=>{state.respond=url=>url==='/api/documents/network/excerpt?location=2'?json({filename:'network.pptx',location:2,totalLocations:3,locationLabel:'幻灯片 2',text:'前文 可追溯原文 后文'}):undefined})
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  button('学习',document.querySelector('.document-table tbody tr')).click();await tick()
  type(document.querySelector('.composer textarea'),'解释网络');document.querySelector('.composer').dispatchEvent(new window.Event('submit',{bubbles:true,cancelable:true}))
  await until(()=>document.querySelector('.inline-citation'));document.querySelector('.inline-citation').click()
  await until(()=>document.querySelector('.reader-drawer mark')?.textContent==='可追溯原文')
  assert.ok(document.querySelector('main.with-reader'));assert.ok(document.querySelector('.messages').textContent.includes('网络解释'))
  assert.deepEqual([...document.querySelectorAll('.citation-marker')].map(marker=>marker.textContent.trim()),['S1','S1','S1'])
  assert.ok(state.calls.some(c=>c.url==='/api/documents/network/excerpt?location=2'))
  window.dispatchEvent(new window.KeyboardEvent('keydown',{key:'Escape'}));await tick();assert.equal(document.querySelector('.reader-drawer'),null)
 }finally{app.unmount();window.innerWidth=originalWidth}
})
test('narrow previews keep keyboard focus in the dialog and return it to the citation',async()=>{
 const originalWidth=window.innerWidth;window.innerWidth=375
 const {app}=setup('md')
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  button('学习',document.querySelector('.document-table tbody tr')).click();await tick()
  type(document.querySelector('.composer textarea'),'解释笔记')
  document.querySelector('.composer').dispatchEvent(new window.Event('submit',{bubbles:true,cancelable:true}))
  await until(()=>document.querySelector('.inline-citation'))
  const citation=document.querySelector('.inline-citation')
  citation.focus();citation.click()
  await until(()=>document.querySelector('.preview-text'))
  const preview=document.querySelector('.document-preview')
  const close=preview.querySelector('[aria-label="关闭资料预览"]')
  assert.equal(preview.getAttribute('aria-modal'),'true')
  assert.equal(document.activeElement,close)
  window.dispatchEvent(new window.KeyboardEvent('keydown',{key:'Tab',shiftKey:true,cancelable:true}))
  assert.equal(document.activeElement,preview.querySelector('a[download]'))
  window.dispatchEvent(new window.KeyboardEvent('keydown',{key:'Escape'}));await tick()
  assert.equal(document.querySelector('.document-preview'),null)
  assert.equal(document.activeElement,citation)
 }finally{app.unmount();window.innerWidth=originalWidth}
})
test('practice hides explanations, grades answers, and retains progress when switching pages',async()=>{
 const {app}=setup()
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  button('学习',document.querySelector('.document-table tbody tr')).click();await tick();button('生成练习').click()
  await until(()=>document.querySelector('.practice-card'))
  assert.equal(document.querySelector('.practice-card .explanation'),null);assert.equal(button('提交答案').disabled,true)
  document.querySelectorAll('[role=radio]')[1].click();await tick();button('提交答案').click();await tick()
  assert.ok(document.querySelector('.practice-score').textContent.includes('0 / 1'));assert.ok(document.querySelector('.practice-card .explanation').textContent.includes('答案：A'))
  button('资料库',document.querySelector('.primary-nav')).click();await tick();button('学习对话',document.querySelector('.primary-nav')).click();await tick()
  assert.ok(document.querySelector('.practice-score').textContent.includes('0 / 1'))
  button('再练一次').click();await tick();assert.equal(document.querySelector('.practice-card .explanation'),null)
 }finally{app.unmount()}
})
test('unsent drafts are independent and survive switching conversations',async()=>{
 const {app}=setup()
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  button('学习',document.querySelector('.document-table tbody tr')).click();await tick()
  type(document.querySelector('.composer textarea'),'我的资料问题草稿');await tick();button('自由提问').click();await tick()
  assert.equal(document.querySelector('.composer textarea').value,'');type(document.querySelector('.composer textarea'),'通用问题草稿');await tick()
  const docSession=[...document.querySelectorAll('.session-title')].find(b=>b.textContent.includes('资料学习'));docSession.click();await tick();assert.equal(document.querySelector('.composer textarea').value,'我的资料问题草稿')
  const general=[...document.querySelectorAll('.session-title')].find(b=>b.textContent.includes('自由提问'));general.click();await tick();assert.equal(document.querySelector('.composer textarea').value,'通用问题草稿')
 }finally{app.unmount()}
})
test('filtered source selection includes folder descendants and preserves hidden choices',async()=>{
 const {app}=setup('pdf',state=>{state.folders.push({id:'child',name:'第一章',parentId:'course',documentCount:1});state.documents[1].folderId='child'})
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  button('学习对话',document.querySelector('.primary-nav')).click();await tick();button('依据资料').click();await tick()
  choose(document.querySelector('[aria-label="按文件夹选择资料"]'),'course');await tick();assert.equal(document.querySelectorAll('.scope-list label').length,2)
  button('选中当前结果').click();await tick();type(document.querySelector('.scope-search'),'nothing');await tick()
  assert.equal(document.querySelectorAll('.scope-list label').length,0);assert.ok(document.querySelector('.scope-dialog').textContent.includes('已选 2'))
  button('使用这些资料').click();await tick();assert.equal(document.querySelectorAll('.scope-chips>span').length,2)
 }finally{app.unmount()}
})
test('drag uploads keep each failure, finish valid files, and retry without uploading duplicates',async()=>{
 let uploads=0,embeddingCalls=0
 const {state,app}=setup('pdf',state=>{state.respond=(url,options,body)=>{
  if(url==='/api/documents'&&options.method==='POST'){uploads++;const item={...doc('uploaded'),filename:body.get('file').name,status:'UPLOADED'};state.documents.push(item);return json(item)}
  if(url==='/api/documents/uploaded/process'){state.documents.find(d=>d.id==='uploaded').status='PARSED';return json(state.documents.find(d=>d.id==='uploaded'))}
  if(url==='/api/documents/uploaded/embeddings'){embeddingCalls++;if(embeddingCalls===1)return new Response(JSON.stringify({message:'模型服务暂不可用'}),{status:502,headers:{'Content-Type':'application/json'}});state.documents.find(d=>d.id==='uploaded').status='READY';return json({status:'READY'})}
  if(url==='/api/documents/uploaded')return json(state.documents.find(d=>d.id==='uploaded'))
 }})
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  const event=new window.Event('drop',{bubbles:true,cancelable:true});Object.defineProperty(event,'dataTransfer',{value:{files:[new File(['bad'],'bad.txt'),new File(['pdf'],'notes.pdf')]}})
  document.querySelector('.library-view').dispatchEvent(event)
  await until(()=>document.querySelectorAll('.upload-queue li.failed').length===2&&button('重试此文件',document.querySelectorAll('.upload-queue li.failed')[1]).disabled===false)
  assert.ok(document.querySelector('.upload-queue').textContent.includes('请选择 PDF'));assert.ok(document.querySelector('.upload-queue').textContent.includes('模型服务暂不可用'))
  button('重试此文件',document.querySelectorAll('.upload-queue li')[1]).click();await until(()=>document.querySelectorAll('.upload-queue li.ready').length===1)
  assert.equal(uploads,1);assert.equal(embeddingCalls,2);assert.equal(document.querySelectorAll('.upload-queue li.failed').length,1)
 }finally{app.unmount()}
})
test('empty filters offer a reset and deleting a conversation requires an explicit confirmation',async()=>{
 const {app}=setup()
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  choose(document.querySelector('[aria-label="处理状态"]'),'processing');await tick()
  assert.ok(document.querySelector('.library-empty').textContent.includes('没有符合条件的资料'));button('清除筛选').click();await tick();assert.equal(document.querySelectorAll('.document-table tbody tr').length,3)
  button('学习',document.querySelector('.document-table tbody tr')).click();await tick();document.querySelector('.session-delete').click();await tick()
  assert.equal(document.querySelectorAll('.session-row').length,1);assert.ok(document.querySelector('.modal').textContent.includes('删除这段对话'))
  button('取消',document.querySelector('.modal')).click();await tick();assert.equal(document.querySelectorAll('.session-row').length,1)
 }finally{app.unmount()}
})
test('source preview failures keep the actual citation text and original file entry',async()=>{
 const {app}=setup('pdf',state=>{state.respond=url=>url==='/api/documents/network/excerpt?location=2'?new Response('{}',{status:404,headers:{'Content-Type':'application/json'}}):undefined})
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  button('学习',document.querySelector('.document-table tbody tr')).click();await tick();type(document.querySelector('.composer textarea'),'网络');document.querySelector('.composer').dispatchEvent(new window.Event('submit',{bubbles:true,cancelable:true}))
  await until(()=>document.querySelector('.inline-citation'));document.querySelector('.inline-citation').click()
  await until(()=>document.querySelector('.document-preview .dialog-error'))
  assert.match(document.querySelector('.reader-original-quote').textContent,/可追溯原文/)
  assert.equal(button('重新读取').disabled,false)
  assert.equal(document.querySelector('.document-preview a[target=_blank]').getAttribute('href'),'/api/documents/network/file#page=2')
 }finally{app.unmount()}
})
test('streamed answers do not pull readers away after they scroll up',async()=>{
 let controller
 const encoder=new TextEncoder()
 const {app}=setup('pdf',state=>{state.respond=url=>url==='/api/rag/stream'?new Response(new ReadableStream({start(value){controller=value}})):undefined})
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  button('学习',document.querySelector('.document-table tbody tr')).click();await tick();type(document.querySelector('.composer textarea'),'网络');document.querySelector('.composer').dispatchEvent(new window.Event('submit',{bubbles:true,cancelable:true}));await until(()=>!!controller)
  controller.enqueue(encoder.encode('event: token\ndata: 第一部分\n\n'));await until(()=>document.body.textContent.includes('第一部分'))
  const feed=document.querySelector('.feed');Object.defineProperty(feed,'scrollHeight',{value:1000,configurable:true});Object.defineProperty(feed,'clientHeight',{value:100,configurable:true});feed.scrollTop=0;feed.dispatchEvent(new window.Event('scroll'));await tick()
  controller.enqueue(encoder.encode('event: token\ndata: 第二部分\n\n'));await until(()=>document.body.textContent.includes('第二部分'))
  assert.equal(feed.scrollTop,0);button('回到最新回答').click();await tick();assert.equal(feed.scrollTop,1000)
  controller.close();await until(()=>!document.querySelector('.composer textarea').disabled)
 }finally{app.unmount()}
})
test('copying and exporting keeps the response and source location available to the learner',async()=>{
 let copied='',download
 const originalClick=window.HTMLAnchorElement.prototype.click
 const oldClipboard=Object.getOwnPropertyDescriptor(globalThis.navigator,'clipboard')
 Object.defineProperty(globalThis.navigator,'clipboard',{value:{writeText:async text=>{copied=text}},configurable:true})
 window.HTMLAnchorElement.prototype.click=function(){download={href:this.href,name:this.download}}
 const {app}=setup()
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  button('学习',document.querySelector('.document-table tbody tr')).click();await tick();type(document.querySelector('.composer textarea'),'网络学习');document.querySelector('.composer').dispatchEvent(new window.Event('submit',{bubbles:true,cancelable:true}))
  await until(()=>document.querySelector('.message-actions'));button('复制回答').click();await until(()=>copied.length>0);assert.equal(copied,'网络解释 [S1]')
  button('导出对话').click();assert.equal(download.name,'网络学习.md');assert.ok(download.href.startsWith('blob:'))
 }finally{app.unmount();window.HTMLAnchorElement.prototype.click=originalClick;if(oldClipboard)Object.defineProperty(globalThis.navigator,'clipboard',oldClipboard);else delete globalThis.navigator.clipboard}
})
test('failed answers can be retried with the original question and document scope',async()=>{
 let count=0
 const {state,app}=setup('pdf',state=>{state.respond=url=>{if(url==='/api/rag/stream'&&count++===0)return new Response(JSON.stringify({message:'模型繁忙'}),{status:502,headers:{'Content-Type':'application/json'}})}})
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  button('学习',document.querySelector('.document-table tbody tr')).click();await tick();type(document.querySelector('.composer textarea'),'解释网络');document.querySelector('.composer').dispatchEvent(new window.Event('submit',{bubbles:true,cancelable:true}))
  await until(()=>document.querySelector('.message.failed')||document.querySelector('.message-actions .text-button'))
  button('重试本次请求').click();await until(()=>document.body.textContent.includes('网络解释'))
  const calls=state.calls.filter(c=>c.url==='/api/rag/stream');assert.equal(calls.length,2);assert.deepEqual(calls[0].body,calls[1].body)
 }finally{app.unmount()}
})

test('Markdown opens a text preview and follows citations to the correct body block',async()=>{
 const {state,app}=setup('md')
 try{
  await until(()=>document.querySelectorAll('.document-table tbody tr').length===3)
  assert.ok(document.querySelector('input[type=file]').accept.includes('.md'))
  const row=[...document.querySelectorAll('.document-table tbody tr')].find(el=>el.textContent.includes('network.md'))
  assert.match(row.textContent,/MD.*3 个正文块/);row.querySelector('.file-title').click()
  await until(()=>document.querySelector('.preview-text')?.textContent==='位置1的正文')
  assert.ok(document.querySelector('.document-preview').textContent.includes('正文块 1'))
  document.querySelector('[aria-label="关闭资料预览"]').click();await tick();button('学习',row).click();await tick()
  type(document.querySelector('.composer textarea'),'解释笔记');document.querySelector('.composer').dispatchEvent(new window.Event('submit',{bubbles:true,cancelable:true}))
  await until(()=>document.querySelector('.inline-citation'));assert.match(document.querySelector('.sources').textContent,/正文块 2/)
  document.querySelector('.inline-citation').click();await until(()=>document.querySelector('.preview-text')?.textContent==='位置2的正文')
  assert.ok(state.calls.some(c=>c.url==='/api/documents/network/excerpt?location=2'))
  assert.equal(document.querySelector('.document-preview a[download]').download,'network.md')
 }finally{app.unmount()}
})
