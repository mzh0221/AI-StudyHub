<script setup lang="ts">
import {computed} from 'vue'
import {Check, X} from '@lucide/vue'
import type {Quiz,PracticeState} from './types'
const props=defineProps<{quiz:Quiz;attempt?:PracticeState}>()
const emit=defineEmits<{'update:attempt':[value:PracticeState];openSource:[id:string]}>()
const state=computed(()=>props.attempt||{answers:{},submitted:false})
const answered=computed(()=>props.quiz.questions.filter((q,i)=>Number.isInteger(state.value.answers[i])&&state.value.answers[i]>=0&&state.value.answers[i]<q.options.length).length)
const score=computed(()=>props.quiz.questions.filter((q,i)=>state.value.answers[i]===q.answerIndex).length)
function choose(index:number,answer:number){if(!state.value.submitted)emit('update:attempt',{...state.value,answers:{...state.value.answers,[index]:answer}})}
function optionKey(event:KeyboardEvent,index:number,current:number){
 if(!['ArrowDown','ArrowRight','ArrowUp','ArrowLeft'].includes(event.key)||state.value.submitted)return
 event.preventDefault();const count=props.quiz.questions[index]!.options.length
 const next=(current+(['ArrowDown','ArrowRight'].includes(event.key)?1:-1)+count)%count
 choose(index,next);(event.currentTarget as HTMLElement).parentElement?.querySelectorAll<HTMLElement>('[role=radio]')[next]?.focus()
}
function submit(){if(answered.value===props.quiz.questions.length)emit('update:attempt',{...state.value,submitted:true})}
function reveal(){emit('update:attempt',{...state.value,submitted:true,revealed:true})}
</script>
<template>
 <section class="quiz practice-card" aria-label="资料练习">
  <div class="practice-heading"><div><b>知识自测</b><p>提交后查看解析和引用</p></div><span>{{quiz.questions.length}} 道题</span></div>
  <div v-if="state.submitted" class="practice-score" role="status">{{state.revealed?'已展开答案，可对照资料复习':`本次答对 ${score} / ${quiz.questions.length} 题`}}</div>
  <fieldset v-for="(question,i) in quiz.questions" :key="i" class="practice-question"><legend>{{i+1}}. {{question.question}}</legend><button v-for="(option,j) in question.options" :key="j" type="button" role="radio" :aria-checked="state.answers[i]===j" :class="['practice-option',{selected:state.answers[i]===j,correct:state.submitted&&j===question.answerIndex,incorrect:state.submitted&&state.answers[i]===j&&j!==question.answerIndex}]" :disabled="state.submitted" @click="choose(i,j)" @keydown="optionKey($event,i,j)"><span>{{String.fromCharCode(65+j)}}</span><span>{{option}}</span><b v-if="state.submitted&&j===question.answerIndex"><Check aria-hidden="true" />正确答案</b><b v-else-if="state.submitted&&state.answers[i]===j"><X aria-hidden="true" />答错</b></button><div v-if="state.submitted" class="explanation">答案：{{String.fromCharCode(65+question.answerIndex)}}<br>{{question.explanation}} <button class="citation-marker quiz-citation" :aria-label="`查看来源 ${question.citationId}`" @click="emit('openSource',question.citationId)">{{question.citationId}}</button></div></fieldset>
  <div class="practice-footer"><span>{{state.submitted?'可在下方核对引用资料':`已作答 ${answered} / ${quiz.questions.length}`}}</span><template v-if="!state.submitted"><button class="text-button" @click="reveal">直接看解析</button><button class="primary small" @click="submit" :disabled="answered!==quiz.questions.length">提交答案</button></template><button v-else class="secondary small" @click="emit('update:attempt',{answers:{},submitted:false})">再练一次</button></div>
 </section>
</template>
