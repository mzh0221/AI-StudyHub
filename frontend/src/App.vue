<script setup lang="ts">
import {ref,computed,onMounted,onBeforeUnmount,nextTick,watch} from 'vue'
import {api,stream} from './api'
import {
 ArrowDown, ArrowRight, BookOpen, Check, ChevronDown, Copy, Download, FileText, Folder as FolderIcon,
 Library, Menu, MessageSquare, Plus, RefreshCw, Search, Send, Square, Upload, X
} from '@lucide/vue'
import FolderTree from './FolderTree.vue'
import EvidencePanel from './EvidencePanel.vue'
import DocumentPreview from './DocumentPreview.vue'
import AnswerContent from './AnswerContent.vue'
import {uploadProblem,visibleScopeIds} from './upload-queue.mjs'
import {conversationMarkdown} from './conversation-export.mjs'
import {fileType,isOffice,hasTextPreview,locationCount,uploadAccept} from './document-format.mjs'
import {collectAgentResults} from './agent-results.mjs'
import {folderRows,descendantIds,documentsInFolder,normalizeScope,scopeKey,scopeIsReady} from './library.mjs'
import {restoreSessions,saveSessions} from './sessions.mjs'
import type {DocumentItem,Folder,Source,Session,Message,PracticeState} from './types'

const mobileMenu=ref(false),wideScreen=ref(window.innerWidth>=1250)
const dragging=ref(false),followOutput=ref(true),copyLabel=ref('')
type UploadTask={id:string;filename:string;folderId?:string;folderName:string;phase:'waiting'|'uploading'|'reading'|'preparing'|'ready'|'failed'|'cancelled';error?:string;documentId?:string}
const uploadTasks=ref<UploadTask[]>([]),scopeFolder=ref('all')
const uploadFilesById=new Map<string,File>()
let dragDepth=0
const view=ref<'library'|'study'>(location.hash==='#/study'?'study':'library')
const documents=ref<DocumentItem[]>([]),folders=ref<Folder[]>([]),activeFolder=ref('all')
const checked=ref<string[]>([]),query=ref(''),statusFilter=ref('all'),sort=ref('newest')
const error=ref(''),notice=ref(''),loading=ref(false),connected=ref(false),uploading=ref(false),uploadLabel=ref('')
const processing=ref<Record<string,string>>({}),sessions=ref<Session[]>(restoreSessions(sessionStorage)),sessionId=ref('')
const input=ref(''),busy=ref(false),feed=ref<HTMLElement>(),uploadInput=ref<HTMLInputElement>()
const scopeOpen=ref(false),scopeDraft=ref<string[]>([]),scopeSearch=ref(''),saved=ref(true)
const modal=ref<null|{kind:'create'|'rename'|'move-folder'|'move-documents'|'delete-folder'|'delete-documents'|'delete-session';id?:string;name?:string;ids?:string[]}>(null)
const preview=ref<{id:string;filename:string;location:number;text?:string;citationId?:string}>()
const modalName=ref(''),modalTarget=ref(''),modalBusy=ref(false)
let pendingRequest:{text:string;action:'ask'|'quiz'|'review'}|undefined
let abort:AbortController|undefined,saveTimer:ReturnType<typeof setTimeout>|undefined,refreshVersion=0
const readerDocked=computed(()=>view.value==='study'&&wideScreen.value)
const uploadSummary=computed(()=>({ready:uploadTasks.value.filter(t=>t.phase==='ready').length,failed:uploadTasks.value.filter(t=>t.phase==='failed').length,waiting:uploadTasks.value.filter(t=>t.phase==='waiting').length}))
const uploadPhaseLabel={waiting:'排队中',uploading:'上传中',reading:'读取文字中',preparing:'准备提问中',ready:'可提问',failed:'未完成',cancelled:'已取消排队'}
const rows=computed(()=>folderRows(folders.value))
const currentFolder=computed(()=>folders.value.find(f=>f.id===activeFolder.value))
const folderTrail=computed(()=>{const trail:Folder[]=[];const seen=new Set<string>();let folder=currentFolder.value;while(folder&&!seen.has(folder.id)){seen.add(folder.id);trail.unshift(folder);folder=folders.value.find(f=>f.id===folder?.parentId)}return trail})
const folderTitle=computed(()=>activeFolder.value==='all'?'全部资料':activeFolder.value==='unfiled'?'未分类':currentFolder.value?.name||'资料库')
const childFolders=computed(()=>activeFolder.value==='unfiled'?[]:folders.value.filter(f=>f.parentId===(currentFolder.value?.id||null)))
const visibleDocuments=computed(()=>{
 let list=documentsInFolder(documents.value,folders.value,activeFolder.value).filter((d:DocumentItem)=>d.filename.toLowerCase().includes(query.value.trim().toLowerCase()))
 if(statusFilter.value==='ready')list=list.filter((d:DocumentItem)=>d.status==='READY'&&!processing.value[d.id])
 if(statusFilter.value==='failed')list=list.filter((d:DocumentItem)=>d.status==='FAILED'||d.status==='DELETING'||(d.status==='PARSED'&&!!d.errorCode))
 if(statusFilter.value==='processing')list=list.filter((d:DocumentItem)=>!!processing.value[d.id]||['UPLOADED','PROCESSING','EMBEDDING'].includes(d.status)||(d.status==='PARSED'&&!d.errorCode))
 return [...list].sort((a,b)=>sort.value==='name'?a.filename.localeCompare(b.filename,'zh-CN'):new Date(b.createdAt).getTime()-new Date(a.createdAt).getTime())
})
const selectable=computed(()=>visibleDocuments.value.filter(d=>!isProcessing(d)&&d.status!=='DELETING'))
const allChecked=computed(()=>selectable.value.length>0&&selectable.value.every(d=>checked.value.includes(d.id)))
const readyCount=computed(()=>documentsInFolder(documents.value,folders.value,activeFolder.value,true).filter((d:DocumentItem)=>d.status==='READY'&&!processing.value[d.id]).length)
const activeSession=computed(()=>sessions.value.find(s=>s.id===sessionId.value))
const currentMessages=computed(()=>activeSession.value?.messages||[])
const documentMode=computed(()=>activeSession.value?.kind!=='general')
const sessionDocuments=computed(()=>documents.value.filter(d=>activeSession.value?.documentIds.includes(d.id)))
const validScope=computed(()=>!!activeSession.value&&scopeIsReady(activeSession.value,documents.value))
const readyDocuments=computed(()=>documents.value.filter(d=>d.status==='READY'&&!processing.value[d.id]))
const scopeChoices=computed(()=>documentsInFolder(readyDocuments.value,folders.value,scopeFolder.value,true).filter((d:DocumentItem)=>(d.filename+' '+folderName(d.folderId)).toLowerCase().includes(scopeSearch.value.trim().toLowerCase())))
const folderOptions=computed(()=>{
 if(modal.value?.kind!=='move-folder')return rows.value
 const excluded=descendantIds(folders.value,modal.value.id)
 return rows.value.filter(f=>!excluded.has(f.id))
})
const modalTitle=computed(()=>({create:'新建文件夹',rename:'重命名文件夹','move-folder':'移动文件夹','move-documents':'移动资料','delete-folder':'删除文件夹','delete-documents':'删除资料','delete-session':'删除对话'}[modal.value?.kind||'create']))
function handle(e:unknown){error.value=e instanceof Error?e.message:String(e)}
function route(next:'library'|'study'){mobileMenu.value=false;view.value=next;location.hash='/'+next}
function onHash(){mobileMenu.value=false;view.value=location.hash==='#/study'?'study':'library'}
function selectFolder(id:string){activeFolder.value=id;route('library')}
function isProcessing(d:DocumentItem){return !!processing.value[d.id]||['PROCESSING','EMBEDDING'].includes(d.status)}
function parsingLabel(doc:DocumentItem){
 return hasTextPreview(doc.filename)?'正在提取正文':'正在读取 PDF（扫描页可能需要识别）'
}
function status(doc:DocumentItem){
 return processing.value[doc.id]||({
  READY:'可提问',UPLOADED:'等待解析',PROCESSING:parsingLabel(doc),
  PARSED:doc.errorCode?'准备提问失败':'已读出文字，等待准备提问',
  EMBEDDING:'正在准备提问',FAILED:'识别失败',DELETING:'待清理'
 }[doc.status]||doc.status)
}
function recognitionHint(doc:DocumentItem){
 if(processing.value[doc.id])return ''
 if(doc.status==='PARSED'&&doc.errorCode)return '文字已读出，可先预览。点击「重试」继续准备提问。'
 if(doc.status!=='FAILED')return ''
 switch(doc.errorCode){
  case 'NO_EXTRACTABLE_TEXT':
   if(fileType(doc.filename)==='MD')return 'Markdown 没有可读取的正文，请检查文件内容与 UTF-8 编码。'
   return isOffice(doc.filename)
    ?'没有读出正文。纯图片文档可导出为 PDF 后重新上传。'
    :'没有读出文字。请确认扫描页清晰，或上传可选中文字的 PDF。'
  case 'OCR_UNAVAILABLE':
   return '图片文字识别服务未就绪。可先上传可选中文字的 PDF。'
  case 'OCR_BUSY':
   return '图片文字识别服务繁忙，请稍后重试。'
  case 'OCR_TIMEOUT':
   return '识别超时。请尝试拆分 PDF，或换一份清晰的文件。'
  case 'OCR_PAGE_LIMIT':
   return '需要识别的页面较多，建议拆成较短的 PDF 后上传。'
  case 'OCR_IMAGE_TOO_LARGE':
   return '扫描页尺寸过大，请缩小页面后上传。'
  case 'OCR_FAILED':
  case 'OCR_IO_ERROR':
   return '扫描页文字识别失败。可以重试，或换一份清晰的 PDF。'
  case 'INTERRUPTED':
  case 'OCR_INTERRUPTED':
   return '上次处理已中断，请重试。'
  case 'FILE_NOT_FOUND':
   return '找不到原文件，请重新上传。'
  default:
   return '无法读出文档内容。请重试，或检查原文件是否能正常打开。'
 }
}
function canPreviewText(doc:DocumentItem){
 return doc.pageCount>0&&['PARSED','EMBEDDING','READY'].includes(doc.status)
}
function uploadedDate(value:string){const date=new Date(value);return Number.isNaN(date.getTime())?'':new Intl.DateTimeFormat('zh-CN',{month:'short',day:'numeric'}).format(date)+'上传'}
function size(bytes:number){return bytes>=1048576?(bytes/1048576).toFixed(1)+' MB':Math.max(1,Math.round(bytes/1024))+' KB'}
function folderName(id:string|null){return rows.value.find(f=>f.id===id)?.path||'未分类'}
function toggleAll(){checked.value=allChecked.value?[]:selectable.value.map(d=>d.id)}
function patchDocument(doc:DocumentItem){const index=documents.value.findIndex(d=>d.id===doc.id);if(index<0)documents.value.unshift(doc);else documents.value[index]=doc}
async function refresh(){
 const version=++refreshVersion;loading.value=true
 try{
  const [tree,list]=await Promise.all([api<Folder[]>('/folders'),(async()=>{
   const list:DocumentItem[]=[]
   for(let offset=0;;offset+=100){const page=await api<DocumentItem[]>(`/documents?limit=100&offset=${offset}`);list.push(...page);if(page.length<100)return list}
  })()]);if(version!==refreshVersion)return
  documents.value=[...new Map(list.map(d=>[d.id,d])).values()];folders.value=tree
  checked.value=checked.value.filter(id=>list.some(d=>d.id===id))
  if(!['all','unfiled'].includes(activeFolder.value)&&!tree.some(f=>f.id===activeFolder.value))activeFolder.value='all'
  connected.value=true
 }catch(e){connected.value=false;handle(e)}finally{if(version===refreshVersion)loading.value=false}
}
async function processDocument(doc:DocumentItem,onPhase?:(phase:'reading'|'preparing')=>void){
 if(isProcessing(doc))return
 onPhase?.(doc.status==='PARSED'?'preparing':'reading')
 processing.value[doc.id]=doc.status==='PARSED'?'正在准备提问':parsingLabel(doc);error.value=''
 try{
  if(doc.status!=='PARSED')patchDocument(await api<DocumentItem>(`/documents/${doc.id}/process`,{method:'POST'}))
  onPhase?.('preparing');processing.value[doc.id]='正在准备提问'
  await api(`/documents/${doc.id}/embeddings`,{method:'POST'})
  patchDocument(await api<DocumentItem>(`/documents/${doc.id}`))
 }finally{await refresh();delete processing.value[doc.id]}
}
async function runUploads(tasks:UploadTask[]){
 uploading.value=true;error.value='';notice.value=''
 try{
  for(const raw of tasks){
   const task=uploadTasks.value.find(t=>t.id===raw.id);if(!task||task.phase==='cancelled')continue
   uploadLabel.value=task.filename;task.error=undefined
   try{
    let doc=documents.value.find(d=>d.id===task.documentId)
    if(!doc){
     const file=uploadFilesById.get(task.id);if(!file)throw new Error('请重新选择这个文件')
     const problem=uploadProblem(file);if(problem)throw new Error(problem)
     task.phase='uploading';const form=new FormData();form.append('file',file);if(task.folderId)form.append('folderId',task.folderId)
     doc=await api<DocumentItem>('/documents',{method:'POST',body:form});task.documentId=doc.id;patchDocument(doc)
    }
    if(doc.status!=='READY')await processDocument(doc,phase=>{task.phase=phase})
    task.phase='ready';uploadFilesById.delete(task.id)
   }catch(e){task.phase='failed';task.error=e instanceof Error?e.message:String(e)}
  }
  notice.value=`${uploadSummary.value.ready} 份资料可提问`+(uploadSummary.value.failed?`，${uploadSummary.value.failed} 份未完成，可在处理记录中重试`:'')
 }finally{uploading.value=false;uploadLabel.value=''}
}
async function enqueueFiles(files:File[]){
 if(!files.length)return
 if(uploading.value){error.value='当前批次正在处理，请完成后再添加文件';return}
 const tasks=files.map(file=>{const id=crypto.randomUUID();uploadFilesById.set(id,file);return {id,filename:file.name,folderId:currentFolder.value?.id,folderName:currentFolder.value?.name||'未分类',phase:'waiting' as const}})
 uploadTasks.value.push(...tasks);await runUploads(tasks)
}
async function uploadFiles(event:Event){const element=event.target as HTMLInputElement;try{await enqueueFiles([...(element.files||[])])}finally{element.value=''}}
function dragEnter(event:DragEvent){if(event.dataTransfer?.types.includes('Files')){dragDepth++;dragging.value=true}}
function dragLeave(){if(--dragDepth<=0){dragDepth=0;dragging.value=false}}
function dropFiles(event:DragEvent){dragging.value=false;dragDepth=0;void enqueueFiles([...(event.dataTransfer?.files||[])])}
function cancelQueued(){for(const task of uploadTasks.value)if(task.phase==='waiting'){task.phase='cancelled';uploadFilesById.delete(task.id)}}
function clearUploads(){if(!uploading.value){uploadTasks.value=[];uploadFilesById.clear()}}
function learnUploaded(){learn(uploadTasks.value.filter(t=>t.phase==='ready'&&t.documentId).map(t=>t.documentId!))}
async function retry(doc:DocumentItem){try{await processDocument(doc);notice.value='资料已就绪'}catch(e){handle(e)}}
function openModal(kind:NonNullable<typeof modal.value>['kind'],id?:string,ids?:string[]){
 error.value='';const folder=folders.value.find(f=>f.id===id);modal.value={kind,id,name:folder?.name,ids}
 modalName.value=kind==='rename'?folder?.name||'':''
 modalTarget.value=kind==='move-folder'?folder?.parentId||'':kind==='create'?currentFolder.value?.id||'':''
}
async function submitModal(){
 if(!modal.value||modalBusy.value)return
 const action=modal.value;modalBusy.value=true;error.value=''
 try{
  if(action.kind==='create'){
   const folder=await api<Folder>('/folders',{method:'POST',body:JSON.stringify({name:modalName.value.trim(),parentId:modalTarget.value||null})});activeFolder.value=folder.id;notice.value='文件夹已创建'
  }else if(action.kind==='rename'){
   await api(`/folders/${action.id}`,{method:'PATCH',body:JSON.stringify({name:modalName.value.trim()})});notice.value='文件夹名称已更新'
  }else if(action.kind==='move-folder'){
   await api(`/folders/${action.id}/move`,{method:'POST',body:JSON.stringify({parentId:modalTarget.value||null})});notice.value='文件夹已移动'
  }else if(action.kind==='move-documents'){
   await api('/documents/folder',{method:'PATCH',body:JSON.stringify({documentIds:action.ids,folderId:modalTarget.value||null})});checked.value=[];notice.value='资料已移动'
  }else if(action.kind==='delete-folder'){
   await api(`/folders/${action.id}`,{method:'DELETE'});if(activeFolder.value===action.id)activeFolder.value='unfiled';notice.value='文件夹已删除，资料保存在未分类中'
  }else if(action.kind==='delete-session'){removeSession(action.id!);notice.value='对话已删除'
  }else{
   let removed=0;for(const id of action.ids||[]){await api(`/documents/${id}`,{method:'DELETE'});removed++}checked.value=[];notice.value=`已删除 ${removed} 份资料`
  }
  modal.value=null
 }catch(e){handle(e)}finally{modalBusy.value=false;await refresh()}
}
async function openDocument(id:string,page=1,sourceFilename?:string){
 const filename=sourceFilename||documents.value.find(d=>d.id===id)?.filename||'source.pdf'
 if(hasTextPreview(filename)){preview.value={id,filename,location:page};return}
 const tab=window.open('about:blank','_blank');if(tab)tab.opener=null
 try{const response=await fetch(`/api/documents/${id}/file`);if(!response.ok)throw new Error('原文件无法打开，请刷新资料列表');const url=URL.createObjectURL(await response.blob());if(tab)tab.location.href=`${url}#page=${page}`;else{const a=document.createElement('a');a.href=url;a.download=filename;a.click()}setTimeout(()=>URL.revokeObjectURL(url),60000)}catch(e){tab?.close();handle(e)}
}
function openSource(source:Source){preview.value={id:source.source.documentId,filename:source.source.filename,location:source.source.pageNumber,text:source.source.content,citationId:source.id}}
function selectScopeResults(){scopeDraft.value=visibleScopeIds(scopeChoices.value,scopeDraft.value)}
function resize(){
 wideScreen.value=window.innerWidth>=1250
 if(window.innerWidth>780)mobileMenu.value=false
}
function saveDraft(){if(activeSession.value)activeSession.value.draft=input.value}
function setPractice(message:Message,key:string,value:PracticeState){message.practice={...message.practice,[key]:value}}
async function copyMessage(message:Message){try{await navigator.clipboard.writeText(message.text);copyLabel.value=message.id;setTimeout(()=>{if(copyLabel.value===message.id)copyLabel.value=''},1800)}catch{notice.value='无法自动复制，可选择回答文字后复制'}}
function exportSession(){
 const session=activeSession.value;if(!session?.messages.length)return
 const url=URL.createObjectURL(new Blob([conversationMarkdown(session)],{type:'text/markdown;charset=utf-8'}))
 const link=document.createElement('a');link.href=url;link.download=(session.title.replace(/[\\/:*?"<>|]/g,'_')||'学习对话')+'.md';link.click();setTimeout(()=>URL.revokeObjectURL(url),1000)
}
function repeatMessage(message:Message,index:number){const text=message.request?.text||currentMessages.value[index-1]?.text;if(text)void send(text,message.request?.action||'ask')}
function onFeedScroll(){const el=feed.value;if(el)followOutput.value=el.scrollHeight-el.clientHeight-el.scrollTop<100}
function jumpToLatest(){followOutput.value=true;void scroll(true)}
function createSession(kind:'documents'|'general',ids:string[]=[]){
 if(busy.value)return
 saveDraft()
 const session:Session={id:crypto.randomUUID(),title:kind==='documents'?'资料学习':'自由提问',kind,documentIds:[...ids].sort(),messages:[],updatedAt:Date.now()}
 sessions.value=[session,...sessions.value].slice(0,12);sessionId.value=session.id;input.value='';route('study');return sessions.value[0]
}
function learn(ids:string[]){
 const ready=normalizeScope(ids,readyDocuments.value)
 if(!ready.length){error.value='请先选择已就绪的资料';return}
 if(ready.length>100){error.value='每次学习最多选择100份资料';return}
 createSession('documents',ready)
}
function learnFolder(){learn(documentsInFolder(documents.value,folders.value,activeFolder.value,true).map((d:DocumentItem)=>d.id))}
function closeScope(){scopeOpen.value=false;pendingRequest=undefined}
function openScope(){scopeFolder.value='all';error.value='';pendingRequest=undefined;scopeDraft.value=[...(activeSession.value?.documentIds||[])];scopeSearch.value='';scopeOpen.value=true}
function applyScope(){
 const ids=normalizeScope(scopeDraft.value,readyDocuments.value)
 if(!ids.length){error.value='请选择至少一份已就绪的资料';return}
 if(ids.length>100){error.value='每次学习最多选择100份资料';return}
 if(activeSession.value?.kind!=='documents'||scopeKey(ids)!==scopeKey(activeSession.value.documentIds)){const draft=input.value;createSession('documents',ids);input.value=draft}
 const pending=pendingRequest;closeScope()
 if(pending)void send(pending.text,pending.action)
}
function newSession(){if(activeSession.value&&scopeIsReady(activeSession.value,readyDocuments.value))createSession(activeSession.value.kind,activeSession.value.documentIds);else createSession('documents')}
function useSession(id:string){if(busy.value)return;saveDraft();sessionId.value=id;input.value=activeSession.value?.draft||'';followOutput.value=true;route('study');void scroll(true)}
function removeSession(id:string){if(busy.value)return;sessions.value=sessions.value.filter(s=>s.id!==id);if(sessionId.value===id){sessionId.value=sessions.value[0]?.id||'';input.value=activeSession.value?.draft||''}}
async function scroll(force=false){await nextTick();if(force||followOutput.value)feed.value?.scrollTo({top:feed.value.scrollHeight,behavior:'instant'})}
async function send(text=input.value,action:'ask'|'quiz'|'review'='ask'){
 if(busy.value||!text.trim())return
 let session=activeSession.value
 if(!session){session=createSession('documents');if(!session)return}
 if(!scopeIsReady(session,readyDocuments.value)){input.value=text;openScope();pendingRequest={text,action};error.value='选择本次使用的资料后，即可开始学习';return}
 if(action!=='ask'&&session.kind==='general'){error.value='请先选择资料，再生成练习或复习任务';openScope();pendingRequest={text,action};return}
 const requestText=text.trim();if(requestText.length>2000){error.value='问题不能超过2000字';return}
 input.value='';session.draft='';error.value='';busy.value=true;followOutput.value=true;abort=new AbortController()
 session.messages.push({id:crypto.randomUUID(),role:'user',text:requestText})
 const message:Message={id:crypto.randomUUID(),role:'assistant',text:'',request:{text:requestText,action}};session.messages.push(message)
 // Use Vue's reactive message, not the raw object pushed into the array.
 const response=session.messages[session.messages.length-1]!
 if(session.messages.length===2)session.title=requestText.slice(0,22)
 session.updatedAt=Date.now();await scroll()
 const payload={message:requestText,documentIds:[...session.documentIds],topK:5}
 try{
  if(action==='quiz'){
   const data=await api('/quiz',{method:'POST',body:JSON.stringify(payload),signal:abort.signal});response.text='根据本次资料生成的练习题';response.quiz=data.quiz;response.sources=data.citations
  }else if(action==='review'){
   const data=await api('/agent',{method:'POST',body:JSON.stringify({...payload,conversationId:session.id}),signal:abort.signal});const result=collectAgentResults(data.executions);response.text=data.answer;response.sources=result.sources;response.toolResults=result.toolResults
  }else await stream(session.kind==='documents'?'/rag/stream':'/chat/stream',session.kind==='documents'?payload:{message:requestText,conversationId:session.id},(event,data)=>{
   if(event==='error')throw new Error(data.message||'本次请求失败')
   if(event==='sources')response.sources=data
   if(event==='token'||event==='message')response.text+=String(data)
   if(event==='done'){response.text=data.answer;response.refused=data.refused;if(data.refused)response.sources=[]}
   void scroll()
  },abort.signal)
 }catch(e){if((e as Error).name==='AbortError')response.text+='\n[已停止生成]';else{response.failed=true;response.text+='\n本次请求失败，请重试。';handle(e)}}finally{busy.value=false;session.updatedAt=Date.now();await scroll()}
}
function composerEnter(event:KeyboardEvent){if(event.isComposing||event.keyCode===229)return;event.preventDefault();void send()}
function practice(){void send(input.value.trim()||'请根据所选资料生成练习题，并提供答案、解释和出处。','quiz')}
function review(){void send(input.value.trim()||'请先搜索所选资料的核心知识，再生成练习题，帮助我进行复习。','review')}
const activePanel=computed(()=>modal.value?'action':scopeOpen.value?'scope':preview.value?'reader':mobileMenu.value?'navigation':null)
const panelSelectors={action:'.overlay > form.modal',scope:'.scope-dialog',reader:'.document-preview',navigation:'.sidebar'}
const focusable='button:not(:disabled), input:not(:disabled), select:not(:disabled), a[href], [tabindex="0"]'
const panelOpeners=new Map<NonNullable<typeof activePanel.value>,HTMLElement>()
function closeOverlays(event:KeyboardEvent){
 const current=activePanel.value
 if(!current)return
 if(event.key==='Escape'){
  if(current==='action'&&!modalBusy.value)modal.value=null
  if(current==='scope')closeScope()
  if(current==='reader')preview.value=undefined
  if(current==='navigation')mobileMenu.value=false
 }
 if(event.key==='Tab'&&(current!=='reader'||!readerDocked.value)){
  const panel=document.querySelector(panelSelectors[current])
  const elements=panel?.querySelectorAll<HTMLElement>(focusable)
  const first=elements?.[0],last=elements?.[elements.length-1]
  const outside=!panel?.contains(document.activeElement)
  if(event.shiftKey&&(outside||document.activeElement===first)){event.preventDefault();last?.focus()}
  else if(!event.shiftKey&&(outside||document.activeElement===last)){event.preventDefault();first?.focus()}
 }
}
watch(activePanel,async (current,previous)=>{
 const opener=document.activeElement
 await nextTick()
 if(current!==activePanel.value)return
 const previousStillOpen=previous&&document.querySelector(panelSelectors[previous])&&
  (previous!=='navigation'||mobileMenu.value)
 if(previous&&!previousStillOpen){
  const target=panelOpeners.get(previous)
  panelOpeners.delete(previous)
  if(target?.isConnected){target.focus();if(!current||document.querySelector(panelSelectors[current])?.contains(target))return}
 }
 if(!current)return
 if(!panelOpeners.has(current)&&opener instanceof HTMLElement)panelOpeners.set(current,opener)
 const panel=document.querySelector(panelSelectors[current])
 panel?.querySelector<HTMLElement>('[autofocus]')?.focus()
 if(!panel?.contains(document.activeElement))panel?.querySelector<HTMLElement>(focusable)?.focus()
})
watch(input,saveDraft)
watch([activeFolder,query,statusFilter],()=>{checked.value=[]})
watch(sessions,()=>{clearTimeout(saveTimer);saveTimer=setTimeout(()=>{saved.value=saveSessions(sessionStorage,sessions.value)},300)},{deep:true})
onMounted(()=>{sessionId.value=sessions.value[0]?.id||'';input.value=activeSession.value?.draft||'';window.addEventListener('resize',resize);window.addEventListener('hashchange',onHash);window.addEventListener('keydown',closeOverlays);void refresh()})
onBeforeUnmount(()=>{saveDraft();abort?.abort();clearTimeout(saveTimer);saveSessions(sessionStorage,sessions.value);window.removeEventListener('resize',resize);window.removeEventListener('hashchange',onHash);window.removeEventListener('keydown',closeOverlays)})
</script>
<template>
<div :class="['workspace',{'menu-open':mobileMenu}]">
  <button v-if="mobileMenu" class="sidebar-scrim" @click="mobileMenu=false" aria-label="关闭导航"></button>
  <aside class="sidebar" id="workspace-sidebar">
    <a class="brand" href="#/library" @click="route('library')">
      <span class="brand-mark"><BookOpen aria-hidden="true" /></span>
      <span>AI StudyHub</span>
    </a>
    <nav class="primary-nav" aria-label="工作空间">
      <button :class="{active:view==='library'}" :aria-current="view==='library'?'page':undefined" @click="route('library')">
        <Library aria-hidden="true" />
        <span>资料库</span>
        <small aria-hidden="true">{{documents.length}}</small>
      </button>
      <button :class="{active:view==='study'}" :aria-current="view==='study'?'page':undefined" @click="route('study')">
        <MessageSquare aria-hidden="true" />
        <span>学习对话</span>
      </button>
    </nav>
    <FolderTree :folders="folders" :documents="documents" :active="view==='library'?activeFolder:''" @select="selectFolder" @create="openModal('create')" />
    <div class="section-heading recent-heading">
      <span>最近对话</span>
      <button class="icon-button" @click="newSession" :disabled="busy" title="新建对话" aria-label="新建对话"><Plus aria-hidden="true" /></button>
    </div>
    <div class="session-list">
      <div v-if="!sessions.length" class="quiet empty-folders">选择资料后开始学习</div>
      <div v-for="session in sessions" :key="session.id" :class="['session-row',{active:view==='study'&&sessionId===session.id}]">
        <button class="session-title" @click="useSession(session.id)" :disabled="busy" :title="session.title">
          <component :is="session.kind==='documents'?BookOpen:MessageSquare" aria-hidden="true" />
          <span class="ellipsis">{{session.title}}</span>
        </button>
        <button class="session-delete icon-button" @click="openModal('delete-session',session.id)" :disabled="busy" :aria-label="`删除对话 ${session.title}`">
          <X aria-hidden="true" />
        </button>
      </div>
    </div>
    <div class="sidebar-footer">
      <span :class="['connection',{online:connected}]"></span>
      {{connected?'服务已连接':'等待后端连接'}}
      <button v-if="!connected" class="reconnect-button" @click="refresh" :disabled="loading">重新连接</button>
      <small>{{saved?'当前标签页保存对话':'对话保存在当前页面'}}</small>
    </div>
  </aside>
  <main :class="{'with-reader':preview&&readerDocked}">
    <header>
      <button class="mobile-menu" @click="mobileMenu=!mobileMenu" :aria-expanded="mobileMenu" aria-controls="workspace-sidebar" aria-label="打开工作空间导航">
        <Menu aria-hidden="true" />
      </button>
      <div class="breadcrumb">
        <span>工作空间</span>
        <span class="separator" aria-hidden="true">/</span>
        <b>{{view==='library'?'资料库':'学习对话'}}</b>
        <template v-if="view==='library'&&currentFolder">
          <span class="separator" aria-hidden="true">/</span>
          <span>{{currentFolder.name}}</span>
        </template>
      </div>
      <div class="header-actions">
        <button class="secondary header-compact" @click="refresh" :disabled="loading" :aria-label="loading?'刷新中':'刷新资料'" title="刷新资料">
          <RefreshCw aria-hidden="true" />
          <span>{{loading?'刷新中…':'刷新资料'}}</span>
        </button>
        <button v-if="view==='study'&&currentMessages.length" class="secondary header-compact" @click="exportSession" aria-label="导出对话" title="导出对话">
          <Download aria-hidden="true" />
          <span>导出对话</span>
        </button>
        <button v-if="view==='study'" class="primary" @click="newSession" :disabled="busy"><Plus aria-hidden="true" /><span>新对话</span></button>
      </div>
    </header>
    <div v-if="error" class="banner error" role="alert">
      <span>{{error}}</span>
      <button class="icon-button" @click="error=''" aria-label="关闭提示"><X aria-hidden="true" /></button>
    </div>
    <div v-if="notice" class="banner notice" role="status">
      <span>{{notice}}</span>
      <button class="icon-button" @click="notice=''" aria-label="关闭通知"><X aria-hidden="true" /></button>
    </div>
    <section v-if="view==='library'" class="library-view" :class="{'drop-active':dragging}" @dragenter.prevent="dragEnter" @dragover.prevent @dragleave.prevent="dragLeave" @drop.prevent="dropFiles">
      <div v-if="dragging" class="drop-cover">
        <b>松开文件，添加到{{currentFolder?.name||'未分类'}}</b>
        <span>支持 PDF、Word、PowerPoint、Markdown · 每份最大 10 MB</span>
      </div>
      <nav v-if="activeFolder!=='all'" class="folder-breadcrumb" aria-label="文件夹路径">
        <button @click="selectFolder('all')" :disabled="activeFolder==='all'">全部资料</button>
        <template v-for="folder in folderTrail" :key="folder.id">
          <span>/</span>
          <button @click="selectFolder(folder.id)" :disabled="folder.id===activeFolder">{{folder.name}}</button>
        </template>
        <template v-if="activeFolder==='unfiled'"><span>/</span><b>未分类</b></template>
      </nav>
      <div class="library-intro">
        <div>
          <h1>{{folderTitle}}</h1>
          <p v-if="activeFolder==='all'">上传并整理课程资料，选择资料后开始学习</p>
        </div>
        <div class="library-primary-actions">
          <button class="secondary" @click="openModal('create')"><Plus aria-hidden="true" />新建文件夹</button>
          <button class="primary" @click="uploadInput?.click()" :disabled="uploading">
            <Upload aria-hidden="true" />
            {{uploading?'处理中…':'上传资料'}}
          </button>
          <input ref="uploadInput" class="file-input" type="file" multiple :accept="uploadAccept" @change="uploadFiles">
        </div>
      </div>
      <div class="library-stats">
        <span><b>{{documentsInFolder(documents,folders,activeFolder,true).length}}</b> 份资料</span>
        <span><b>{{readyCount}}</b> 份可用于学习</span>
        <span class="quiet">PDF / Word / PowerPoint / Markdown · 单份最大 10 MB</span>
        <button class="text-button" @click="learnFolder" :disabled="busy">用此范围开始学习<ArrowRight aria-hidden="true" /></button>
      </div>
      <div v-if="uploading" class="processing-banner">
        <span class="spinner"></span>
        <span>正在处理 {{uploadLabel}}<small>上传后可在列表查看读取状态。扫描 PDF 可能需要较长时间。</small></span>
      </div>
      <section v-if="uploadTasks.length" class="upload-queue" aria-label="上传处理记录">
        <div class="queue-heading">
          <div>
            <b>资料处理</b>
            <small>
              {{uploadSummary.ready}}
              份可提问 ·
              {{uploadSummary.failed}}
              份未完成
              <span v-if="uploadSummary.waiting"> · {{uploadSummary.waiting}} 份排队中</span>
            </small>
          </div>
          <button v-if="uploading&&uploadSummary.waiting" class="text-button" @click="cancelQueued">取消排队</button>
          <button v-if="!uploading&&uploadSummary.ready" class="primary small" @click="learnUploaded" :disabled="busy">
            学习已完成资料
            <ArrowRight aria-hidden="true" />
          </button>
          <button class="icon-button" v-if="!uploading" @click="clearUploads" aria-label="收起处理记录"><X aria-hidden="true" /></button>
        </div>
        <ul>
          <li v-for="task in uploadTasks" :key="task.id" :class="task.phase">
            <span class="pdf-icon">{{fileType(task.filename)}}</span>
            <div><b>{{task.filename}}</b><small>{{task.error||('存入 '+task.folderName)}}</small></div>
            <span class="queue-phase" role="status">{{uploadPhaseLabel[task.phase]}}</span>
            <button v-if="task.phase==='failed'" class="text-button" @click="runUploads([task])" :disabled="uploading">重试此文件</button>
          </li>
        </ul>
      </section>
      <div v-if="childFolders.length&&!query" class="folder-grid">
        <button v-for="folder in childFolders" :key="folder.id" class="folder-card" @click="selectFolder(folder.id)">
          <FolderIcon aria-hidden="true" />
          <div><b>{{folder.name}}</b><small>{{folder.documentCount}} 份资料</small></div>
          <ArrowRight aria-hidden="true" />
        </button>
      </div>
      <div class="library-toolbar">
        <label class="search-box"><Search aria-hidden="true" /><input v-model="query" placeholder="搜索文件名" aria-label="搜索文件名"></label>
        <select v-model="statusFilter" aria-label="处理状态">
          <option value="all">全部状态</option>
          <option value="ready">可提问</option>
          <option value="processing">待处理 / 处理中</option>
          <option value="failed">需要处理</option>
        </select>
        <select v-model="sort" aria-label="排序"><option value="newest">最近上传</option><option value="name">文件名排序</option></select>
        <div v-if="currentFolder" class="folder-actions">
          <button @click="openModal('rename',currentFolder.id)">重命名</button>
          <button @click="openModal('move-folder',currentFolder.id)">移动文件夹</button>
          <button class="danger-text" @click="openModal('delete-folder',currentFolder.id)">删除文件夹</button>
        </div>
      </div>
      <div v-if="checked.length" class="selection-bar">
        <span>已选 {{checked.length}} 份</span>
        <button class="primary small" @click="learn(checked)" :disabled="busy">开始学习<ArrowRight aria-hidden="true" /></button>
        <button @click="openModal('move-documents',undefined,[...checked])" :disabled="checked.length>100">移动到…</button>
        <button class="danger-text" @click="openModal('delete-documents',undefined,[...checked])" :disabled="busy">删除</button>
        <button class="clear-selection" @click="checked=[]">取消选择</button>
      </div>
      <div class="document-table-wrap">
        <table class="document-table" role="table" aria-label="资料列表">
          <thead role="rowgroup">
            <tr role="row">
              <th role="columnheader" class="check-column">
                <input type="checkbox" :checked="allChecked" @change="toggleAll" :disabled="!selectable.length" aria-label="选择当前列表资料">
              </th>
              <th role="columnheader">文件名</th>
              <th role="columnheader">处理状态</th>
              <th role="columnheader">信息</th>
              <th role="columnheader" class="row-action-header">操作</th>
            </tr>
          </thead>
          <tbody role="rowgroup">
            <tr v-for="doc in visibleDocuments" :key="doc.id" role="row" :class="{selected:checked.includes(doc.id)}">
              <td role="cell">
                <input type="checkbox" v-model="checked" :value="doc.id" :disabled="isProcessing(doc)||doc.status==='DELETING'" :aria-label="`选择 ${doc.filename}`">
              </td>
              <td role="cell" class="file-cell">
                <button class="file-title" :title="doc.filename" @click="openDocument(doc.id)">
                  <span class="pdf-icon">{{fileType(doc.filename)}}</span>
                  <span><b>{{doc.filename}}</b><small>{{folderName(doc.folderId)}}</small></span>
                </button>
              </td>
              <td role="cell" class="status-cell">
                <span :class="['status-badge',{ready:doc.status==='READY'&&!processing[doc.id],failed:!isProcessing(doc)&&(doc.status==='FAILED'||doc.status==='DELETING'||(doc.status==='PARSED'&&!!doc.errorCode)),running:isProcessing(doc)}]">
                  <span v-if="isProcessing(doc)" class="spinner"></span>
                  {{status(doc)}}
                </span>
                <small v-if="recognitionHint(doc)" class="recognition-hint">{{recognitionHint(doc)}}</small>
              </td>
              <td role="cell" class="file-meta">
                {{locationCount(doc.filename,doc.pageCount)}}
                <small>{{size(doc.fileSize)}} · {{uploadedDate(doc.createdAt)}}</small>
              </td>
              <td role="cell" class="row-actions">
                <button v-if="canPreviewText(doc)" @click="preview={id:doc.id,filename:doc.filename,location:1}">预览文字</button>
                <button v-if="doc.status==='READY'&&!isProcessing(doc)" class="text-button" @click="learn([doc.id])" :disabled="busy">
                  学习
                  <ArrowRight aria-hidden="true" />
                </button>
                <button v-if="['FAILED','UPLOADED','PARSED'].includes(doc.status)&&!isProcessing(doc)" class="text-button" @click="retry(doc)">{{doc.errorCode||doc.status==='FAILED'?'重试':'继续处理'}}</button>
                <button @click="openModal('move-documents',undefined,[doc.id])" :disabled="isProcessing(doc)||doc.status==='DELETING'">移动</button>
                <button class="danger-text" @click="openModal('delete-documents',undefined,[doc.id])" :disabled="busy||isProcessing(doc)">删除</button>
              </td>
            </tr>
          </tbody>
        </table>
        <div v-if="!visibleDocuments.length" class="library-empty">
          <span class="empty-symbol"><FileText aria-hidden="true" /></span>
          <h3>{{loading?'正在读取资料…':query||statusFilter!=='all'?'没有符合条件的资料':'此处还没有资料'}}</h3>
          <p>{{query||statusFilter!=='all'?'试试其他关键词，或清除筛选条件。':'拖入课程资料或点击上传。处理完成后即可提问、核对原文和练习。'}}</p>
          <button v-if="query||statusFilter!=='all'" class="secondary" @click="query='';statusFilter='all'">清除筛选</button>
          <button v-else class="secondary" @click="uploadInput?.click()" :disabled="uploading">上传资料</button>
        </div>
      </div>
    </section>
    <section v-else class="study-view">
      <div class="study-toolbar">
        <div class="segmented">
          <button :class="{active:documentMode}" :aria-pressed="documentMode" @click="openScope" :disabled="busy">
            <BookOpen aria-hidden="true" />
            依据资料
          </button>
          <button :class="{active:!documentMode}" :aria-pressed="!documentMode" @click="activeSession?.kind==='general'?undefined:createSession('general')" :disabled="busy">
            <MessageSquare aria-hidden="true" />
            自由提问
          </button>
        </div>
        <button class="scope-button" @click="openScope" :disabled="busy">
          {{documentMode?'选择资料 · '+(activeSession?.documentIds.length||0)+' 份':'选择资料开始知识库学习'}}
          <ChevronDown aria-hidden="true" />
        </button>
      </div>
      <div v-if="documentMode&&sessionDocuments.length" class="scope-chips">
        <span v-for="doc in sessionDocuments" :key="doc.id" :title="doc.filename">{{doc.filename}}</span>
        <small v-if="!validScope">部分资料需重新选择</small>
      </div>
      <div class="feed" ref="feed" @scroll="onFeedScroll" aria-label="学习对话记录">
        <section v-if="!currentMessages.length" class="study-welcome">
          <h1>{{documentMode?'围绕课程资料提问':'自由提问'}}</h1>
          <p>{{documentMode?'从所选资料中找答案，沿着引用核对原文，再用练习巩固理解。':'可以聊数学、语言、科学等学科，带上你卡住的题目，或一起制定复习计划。'}}</p>
          <button v-if="documentMode&&!activeSession?.documentIds.length" class="primary" @click="openScope">
            选择学习资料
            <ArrowRight aria-hidden="true" />
          </button>
          <div v-if="documentMode" class="study-prompts">
            <button @click="send('请总结所选资料的核心知识点，按主题组织，并引用出处。')"><span>梳理知识</span><b>帮我建立这份资料的知识框架</b><ArrowRight aria-hidden="true" /></button>
            <button @click="practice" :disabled="!documentMode"><span>练习巩固</span><b>根据资料出几道题，检查理解</b><ArrowRight aria-hidden="true" /></button>
            <button @click="review" :disabled="!documentMode"><span>综合复习</span><b>整理重点并生成练习任务</b><ArrowRight aria-hidden="true" /></button>
          </div>
          <div v-else class="study-prompts">
            <button @click="send('如何用主动回忆的方法复习一门课程？')"><span>学习方法</span><b>如何用主动回忆来复习</b><ArrowRight aria-hidden="true" /></button>
            <button @click="send('请用生活中的例子解释条件概率，并给我一道简单的自测题。')"><span>数学</span><b>用生活中的例子理解条件概率</b><ArrowRight aria-hidden="true" /></button>
            <button @click="send('请对比英语的一般过去时和现在完成时，并各举一个日常对话中的例子。')"><span>英语</span><b>分清一般过去时和现在完成时</b><ArrowRight aria-hidden="true" /></button>
          </div>
        </section>
        <section v-else class="messages">
          <article v-for="(message,messageIndex) in currentMessages" :key="message.id" :class="['message',message.role]">
            <div class="avatar" aria-hidden="true"><span v-if="message.role==='user'">我</span><BookOpen v-else aria-hidden="true" /></div>
            <div class="message-body">
              <div class="message-label">
                {{message.role==='user'?'你':'StudyHub'}}
                <span v-if="message.refused"> · 资料不足</span>
                <span v-if="message.failed"> · 请求失败</span>
              </div>
              <div v-if="message.role==='user'" class="answer">{{message.text}}</div>
              <AnswerContent v-else :text="message.text||'正在整理内容…'" :sources="message.sources" @open-source="openSource" />
              <section v-for="result in message.toolResults" :key="result.executionIndex" class="tool-result">
                <div class="source-title">{{result.tool==='generateQuiz'?'练习题':'资料检索'}} · 第 {{result.executionIndex+1}} 步</div>
                <EvidencePanel :sources="result.sources" :quiz="result.quiz" :attempt="message.practice?.['tool-'+result.executionIndex]" @update:attempt="setPractice(message,'tool-'+result.executionIndex,$event)" @open-source="openSource" />
              </section>
              <EvidencePanel v-if="!message.toolResults" :sources="message.sources" :quiz="message.quiz" :attempt="message.practice?.main" @update:attempt="setPractice(message,'main',$event)" @open-source="openSource" />
              <div v-if="message.role==='assistant'&&message.text&&!busy" class="message-actions">
                <button @click="copyMessage(message)">
                  <component :is="copyLabel===message.id?Check:Copy" aria-hidden="true" />
                  {{copyLabel===message.id?'已复制':'复制回答'}}
                </button>
                <button v-if="message.failed" class="text-button" @click="repeatMessage(message,messageIndex)">重试本次请求</button>
              </div>
            </div>
          </article>
        </section>
      </div>
      <footer class="composer-wrap">
        <button v-if="!followOutput&&currentMessages.length" class="secondary small jump-latest" @click="jumpToLatest">
          回到最新回答
          <ArrowDown aria-hidden="true" />
        </button>
        <div class="composer-context">
          <span><component :is="documentMode?BookOpen:MessageSquare" aria-hidden="true" />{{documentMode?'依据所选资料回答':'使用模型通用知识'}}</span>
          <small>{{documentMode?'回答可展开查看来源':'当前对话使用独立上下文'}}</small>
        </div>
        <form class="composer" @submit.prevent="send()">
          <textarea v-model="input" aria-label="输入问题" maxlength="2000" rows="2" :placeholder="documentMode?'输入你想理解的问题…':'输入你的问题…'" @keydown.enter.exact="composerEnter" :disabled="busy"></textarea>
          <div class="composer-actions">
            <div class="learning-actions">
              <button type="button" @click="practice" :disabled="busy||!documentMode"><FileText aria-hidden="true" />生成练习</button>
              <button type="button" @click="review" :disabled="busy||!documentMode"><BookOpen aria-hidden="true" />综合复习</button>
            </div>
            <span class="input-count">{{input.length}} / 2000</span>
            <button v-if="busy" type="button" class="primary" @click="abort?.abort()">停止<Square aria-hidden="true" /></button>
            <button v-else class="primary" :disabled="!input.trim()">发送<Send aria-hidden="true" /></button>
          </div>
        </form>
        <p class="disclaimer">AI 与 OCR 结果请结合原文核对。切换资料范围会开启新对话。</p>
      </footer>
    </section>
  </main>
  <DocumentPreview v-if="preview" :document-id="preview.id" :filename="preview.filename" :initial-location="preview.location" :docked="readerDocked" :source-text="preview.text" :citation-id="preview.citationId" @close="preview=undefined" />
  <div v-if="modal" class="overlay" @click.self="!modalBusy&&(modal=null)">
    <form class="modal" role="dialog" aria-modal="true" :aria-label="modalTitle" @submit.prevent="submitModal">
      <div class="modal-heading">
        <h2>{{modalTitle}}</h2>
        <button class="icon-button" type="button" @click="modal=null" :disabled="modalBusy" aria-label="关闭对话框"><X aria-hidden="true" /></button>
      </div>
      <p v-if="error" class="dialog-error" role="alert">{{error}}</p>
      <template v-if="['create','rename'].includes(modal.kind)">
        <label class="field-label">名称<input v-model="modalName" autofocus maxlength="80" placeholder="例如：概率统计"></label>
      </template>
      <template v-if="['create','move-folder','move-documents'].includes(modal.kind)">
        <label class="field-label">
          {{modal.kind==='move-documents'?'目标文件夹':'上级文件夹'}}
          <select v-model="modalTarget">
            <option value="">{{modal.kind==='move-documents'?'未分类':'根目录'}}</option>
            <option v-for="folder in folderOptions" :key="folder.id" :value="folder.id">{{folder.path}}</option>
          </select>
        </label>
        <p v-if="modal.kind==='move-documents'" class="quiet">移动 {{modal.ids?.length}} 份资料，内容与处理结果保持关联。</p>
      </template>
      <p v-if="modal.kind==='delete-folder'" class="modal-copy">删除「{{modal.name}}」？其中资料会移到未分类。包含子文件夹时，请先整理子文件夹。</p>
      <p v-if="modal.kind==='delete-session'" class="modal-copy">删除这段对话及当前标签页中的练习记录？需要保留时，可先导出对话。</p>
      <p v-if="modal.kind==='delete-documents'" class="modal-copy">确认删除 {{modal.ids?.length}} 份资料及其原文件、片段和向量？</p>
      <div class="modal-footer">
        <button type="button" class="secondary" @click="modal=null" :disabled="modalBusy">取消</button>
        <button :class="['primary',{'danger':modal.kind.startsWith('delete')}]" :disabled="modalBusy||(['create','rename'].includes(modal.kind)&&!modalName.trim())">{{modalBusy?'处理中…':'确认'}}</button>
      </div>
    </form>
  </div>
  <div v-if="scopeOpen" class="overlay" @click.self="closeScope">
    <section class="scope-dialog" role="dialog" aria-modal="true" aria-label="选择学习资料">
      <div class="modal-heading">
        <div><h2>选择学习资料</h2><p class="quiet">本次提问与练习使用同一组资料。</p></div>
        <button class="icon-button" @click="closeScope" aria-label="关闭资料选择"><X aria-hidden="true" /></button>
      </div>
      <p v-if="error" class="dialog-error" role="alert">{{error}}</p>
      <input class="scope-search" autofocus aria-label="搜索已就绪资料" v-model="scopeSearch" placeholder="搜索已就绪资料">
      <div class="scope-filter">
        <select v-model="scopeFolder" aria-label="按文件夹选择资料">
          <option value="all">全部文件夹</option>
          <option value="unfiled">未分类</option>
          <option v-for="folder in rows" :key="folder.id" :value="folder.id">{{folder.path}}</option>
        </select>
        <button class="text-button" @click="selectScopeResults" :disabled="!scopeChoices.length||scopeDraft.length>=100">选中当前结果</button>
        <span>{{scopeChoices.length}} 份可选</span>
      </div>
      <div class="scope-list">
        <label v-for="doc in scopeChoices" :key="doc.id">
          <input type="checkbox" v-model="scopeDraft" :value="doc.id">
          <span class="pdf-icon">{{fileType(doc.filename)}}</span>
          <span><b>{{doc.filename}}</b><small>{{folderName(doc.folderId)}} · {{locationCount(doc.filename,doc.pageCount)}}</small></span>
        </label>
        <div v-if="!scopeChoices.length" class="library-empty">
          <p>{{scopeSearch||scopeFolder!=='all'?'当前条件下没有可提问的资料。':'还没有可提问的资料，上传并处理完成后会显示在这里。'}}</p>
          <button v-if="scopeSearch||scopeFolder!=='all'" class="secondary" @click="scopeSearch='';scopeFolder='all'">清除筛选</button>
          <button v-else class="secondary" @click="closeScope();route('library')">前往资料库</button>
        </div>
      </div>
      <div class="modal-footer">
        <span class="quiet">已选 {{scopeDraft.length}} / 100 份</span>
        <button class="secondary" @click="scopeDraft=[]">清空</button>
        <button class="primary" @click="applyScope" :disabled="!scopeDraft.length||scopeDraft.length>100">使用这些资料</button>
      </div>
    </section>
  </div>
</div>
</template>
