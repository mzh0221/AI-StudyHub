<script setup lang="ts">
import {computed,ref,watch,onBeforeUnmount} from 'vue'
import {ArrowDownToLine, ExternalLink, X} from '@lucide/vue'
import {fileType} from './document-format.mjs'
import {api,ApiError} from './api'
const props=defineProps<{documentId:string;filename:string;initialLocation:number;docked?:boolean;sourceText?:string;citationId?:string}>()
defineEmits<{close:[]}>()
const format=computed(()=>fileType(props.filename))
const locationKind=computed(()=>format.value==='PDF'?'页':format.value.startsWith('PPT')?'张幻灯片':'个正文块')
type Excerpt={filename:string;location:number;totalLocations:number;locationLabel:string;text:string}
const excerpt=ref<Excerpt>(),location=ref(props.initialLocation),loading=ref(false),error=ref('')
const previewText=ref<HTMLPreElement>()
const highlight=computed(()=>{
 const text=excerpt.value?.text||'',quote=props.sourceText||'';const index=quote?text.indexOf(quote):-1
 return index<0?null:{before:text.slice(0,index),quote,after:text.slice(index+quote.length)}
})
let controller:AbortController|undefined
async function load(){
 if(!Number.isInteger(location.value)||location.value<1){error.value='请输入有效的位置编号';return}
 controller?.abort();const request=new AbortController();controller=request;loading.value=true;error.value=''
 try{const result=await api<Excerpt>(`/documents/${props.documentId}/excerpt?location=${location.value}`,{signal:request.signal});if(!request.signal.aborted)excerpt.value=result}
 catch(e){if(!request.signal.aborted)error.value=e instanceof ApiError&&e.status===404?'暂时无法读取这个位置。可打开原文件，或稍后重新读取。':e instanceof Error?e.message:String(e)}
 finally{if(controller===request)loading.value=false}
}
function step(offset:number){location.value=(excerpt.value?.location||location.value)+offset;void load()}
watch(()=>[props.documentId,props.initialLocation],()=>{excerpt.value=undefined;location.value=props.initialLocation;void load()},{immediate:true})
watch([previewText,highlight],([text])=>{
 if(!text)return
 const quote=text.querySelector('mark')
 text.scrollTop=quote?Math.max(0,quote.offsetTop-text.clientHeight/4):0
},{flush:'post'})
onBeforeUnmount(()=>controller?.abort())
</script>
<template>
 <div :class="docked?'reader-drawer':'overlay preview-overlay'" @click.self="$emit('close')">
  <section class="modal document-preview" :role="docked?'complementary':'dialog'"
   :aria-modal="docked?undefined:true" :aria-label="'提取文本：'+filename">
   <div class="modal-heading">
    <div>
     <p class="reader-label">资料原文</p>
     <h2>{{filename}}</h2>
     <p class="reader-location">
      <span v-if="citationId" class="citation-marker">{{citationId}}</span>
      <span>{{excerpt?.locationLabel || (format==='PDF'?'按页查看':format.startsWith('PPT')?'按幻灯片查看':'按正文块查看')}}</span>
      <span v-if="excerpt" class="quiet">／ 共 {{excerpt.totalLocations}} {{locationKind}}</span>
     </p>
    </div>
    <button class="icon-button" @click="$emit('close')" aria-label="关闭资料预览"><X aria-hidden="true" /></button>
   </div>
   <div class="preview-toolbar">
    <button class="secondary small" @click="step(-1)" :disabled="loading||!excerpt||excerpt.location<=1">上一处</button>
    <form @submit.prevent="load">
     <label>位置 <input aria-label="位置编号" type="number" min="1" :max="excerpt?.totalLocations" v-model.number="location"></label>
     <button class="secondary small" :disabled="loading">跳转</button>
    </form>
    <button class="secondary small" @click="step(1)" :disabled="loading||!excerpt||excerpt.location>=excerpt.totalLocations">下一处</button>
   </div>
   <p v-if="error" class="dialog-error" role="alert">{{error}}
    <button class="text-button" @click="load" :disabled="loading">重新读取</button>
   </p>
   <p v-if="loading" class="quiet" role="status">正在读取…</p>
   <pre v-else-if="excerpt&&!error" ref="previewText" class="preview-text" tabindex="0" aria-label="资料提取文本"><template v-if="highlight">{{highlight.before}}<mark>{{highlight.quote}}</mark>{{highlight.after}}</template><template v-else>{{excerpt.text.trim()||(format==='PDF'?'这一页没有读出文字。可打开原文件核对。':'此处没有可提取的正文文字。')}}</template></pre>
   <p v-if="sourceText&&!loading&&(error||(!highlight&&excerpt))" class="reader-original-quote">
    <span v-if="citationId" class="citation-marker">{{citationId}}</span>
    <span>本次引用片段</span><br>{{sourceText}}
   </p>
   <div class="modal-footer reader-footer">
    <small v-if="format==='PDF'">扫描页的识别结果可与原文件核对</small>
    <small v-else-if="format.startsWith('DOC')||format==='MD'">正文块按段落或表格划分</small>
    <button v-if="docked" class="secondary small" @click="$emit('close')">返回回答</button>
    <a v-if="format==='PDF'" class="secondary small" :href="`/api/documents/${documentId}/file#page=${excerpt?.location||initialLocation}`"
     target="_blank" rel="noopener noreferrer">打开原始 PDF <ExternalLink aria-hidden="true" /></a>
    <a class="primary small" :href="`/api/documents/${documentId}/file`" :download="filename">下载原文件 <ArrowDownToLine aria-hidden="true" /></a>
   </div>
  </section>
 </div>
</template>
