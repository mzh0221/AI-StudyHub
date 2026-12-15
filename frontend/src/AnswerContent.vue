<script setup lang="ts">
import {computed} from 'vue'
import {answerHtml} from './answer-markdown.mjs'
import type {Source} from './types'
const props=defineProps<{text:string;sources?:Source[]}>()
const emit=defineEmits<{openSource:[source:Source]}>()
const html=computed(()=>answerHtml(props.text,props.sources?.map(s=>s.id)||[]))
function open(event:MouseEvent){
 const button=(event.target as Element).closest('button[data-citation-id]')
 const source=props.sources?.find(s=>s.id===button?.getAttribute('data-citation-id'))
 if(source)emit('openSource',source)
}
</script>
<template><div class="answer markdown-answer" v-html="html" @click="open"></div></template>
