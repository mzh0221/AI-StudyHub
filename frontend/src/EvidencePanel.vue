<script setup lang="ts">
import {ArrowRight, ChevronRight} from '@lucide/vue'
import {locationLabel,hasTextPreview} from './document-format.mjs'
import QuizPractice from './QuizPractice.vue'
import type {Source,Quiz,PracticeState} from './types'
const props=defineProps<{sources?:Source[];quiz?:Quiz;attempt?:PracticeState}>()
const emit=defineEmits<{openSource:[source:Source];'update:attempt':[value:PracticeState]}>()
function openCitation(id:string){const source=props.sources?.find(s=>s.id===id);if(source)emit('openSource',source)}
</script>
<template>
 <QuizPractice v-if="quiz" :quiz="quiz" :attempt="attempt"
  @update:attempt="emit('update:attempt',$event)" @open-source="openCitation" />
 <div v-if="sources?.length" class="sources">
  <div class="source-title">引用原文 <small>{{sources.length}} 个片段</small></div>
  <details v-for="source in sources" :key="source.id">
   <summary>
    <span class="citation-marker">{{source.id}}</span>
    <span class="source-location">
     <b>{{source.source.filename}}</b>
     <small>{{source.source.locationLabel||locationLabel(source.source.filename,source.source.pageNumber)}}</small>
    </span>
    <ChevronRight class="source-toggle" aria-hidden="true" />
   </summary>
   <div class="source-excerpt">
    <p>{{source.source.content}}</p>
    <button class="text-button" @click="emit('openSource',source)">
     {{hasTextPreview(source.source.filename)?'查看对应正文':'查看引用原文'}}
     <ArrowRight aria-hidden="true" />
    </button>
   </div>
  </details>
 </div>
</template>
