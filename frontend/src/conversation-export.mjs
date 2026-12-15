import {locationLabel} from './document-format.mjs'
export function conversationMarkdown(session){
 const lines=['# '+session.title,'',session.kind==='general'?'对话类型：自由提问':'对话类型：依据资料','']
 for(const message of session.messages){
  lines.push(message.role==='user'?'## 你':'## StudyHub','',message.text,'')
  const groups=message.toolResults?.length?message.toolResults:[{sources:message.sources,quiz:message.quiz}]
  for(const group of groups){
   for(const [index,q] of (group.quiz?.questions||[]).entries()){
    lines.push(`### 练习 ${index+1}：${q.question}`,...q.options.map((option,i)=>`${String.fromCharCode(65+i)}. ${option}`),'',`答案：${String.fromCharCode(65+q.answerIndex)}`,q.explanation+` [${q.citationId}]`,'')
   }
   for(const citation of group.sources||[]){const s=citation.source;lines.push(`> [${citation.id}] ${s.filename} · ${s.locationLabel||locationLabel(s.filename,s.pageNumber)}`,'',...s.content.split('\n').map(line=>'> '+line),'')}
  }
 }
 return lines.join('\n')
}
