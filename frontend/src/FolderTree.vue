<script setup lang="ts">
import {computed} from 'vue'
import {Folder as FolderIcon, FolderOpen, Inbox, Library, Plus} from '@lucide/vue'
import {folderRows,descendantIds} from './library.mjs'
import type {Folder,DocumentItem} from './types'
const props=defineProps<{folders:Folder[];documents:DocumentItem[];active:string}>()
defineEmits<{select:[id:string];create:[]}>()
const rows=computed(()=>folderRows(props.folders))
function total(id:string){const ids=descendantIds(props.folders,id);return props.documents.filter(d=>ids.has(d.folderId)).length}
</script>
<template>
 <div class="section-heading"><span>资料文件夹</span><button class="icon-button" @click="$emit('create')" aria-label="新建文件夹" title="新建文件夹"><Plus aria-hidden="true" /></button></div>
 <div class="folder-tree">
  <button :class="{active:active==='all'}" :aria-current="active==='all'?'location':undefined" @click="$emit('select','all')"><Library aria-hidden="true" /><span>全部资料</span><small>{{documents.length}}</small></button>
  <button :class="{active:active==='unfiled'}" :aria-current="active==='unfiled'?'location':undefined" @click="$emit('select','unfiled')"><Inbox aria-hidden="true" /><span>未分类</span><small>{{documents.filter(d=>!d.folderId).length}}</small></button>
  <button v-for="folder in rows" :key="folder.id" :class="{active:active===folder.id}" :style="{'--folder-depth':folder.depth}" @click="$emit('select',folder.id)" :title="folder.path" :aria-current="active===folder.id?'location':undefined"><component :is="active===folder.id?FolderOpen:FolderIcon" aria-hidden="true" /><span class="ellipsis">{{folder.name}}</span><small>{{total(folder.id)}}</small></button>
  <p v-if="!folders.length" class="quiet empty-folders">按课程或章节整理资料</p>
 </div>
</template>
