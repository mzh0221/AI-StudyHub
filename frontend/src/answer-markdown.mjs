import MarkdownIt from 'markdown-it'
import DOMPurify from 'dompurify'
const md=new MarkdownIt({html:false,breaks:true,linkify:false})
md.core.ruler.after('inline','studyhub-citations',state=>{
 const allowed=new Set(state.env.sourceIds||[])
 for(const block of state.tokens){
  if(block.type!=='inline'||!block.children)continue
  const children=[];let linkDepth=0
  for(const token of block.children){
   if(token.type==='link_open')linkDepth++
   if(token.type==='link_close')linkDepth--
   if(token.type!=='text'||linkDepth){children.push(token);continue}
   let offset=0
   for(const match of token.content.matchAll(/\[(S\d+)\]/g)){
    if(!allowed.has(match[1]))continue
    if(match.index>offset){const text=new state.Token('text','',0);text.content=token.content.slice(offset,match.index);children.push(text)}
    const citation=new state.Token('citation','button',0);citation.content=match[1];children.push(citation);offset=match.index+match[0].length
   }
   if(offset===0)children.push(token)
   else if(offset<token.content.length){const text=new state.Token('text','',0);text.content=token.content.slice(offset);children.push(text)}
  }
  block.children=children
 }
})
md.renderer.rules.citation=(tokens,index)=>{
 const id=md.utils.escapeHtml(tokens[index].content)
 return `<button type="button" class="citation-marker inline-citation" data-citation-id="${id}" aria-label="查看来源 ${id}">${id}</button>`
}
md.renderer.rules.link_open=(tokens,index,options,env,renderer)=>{
 tokens[index].attrSet('target','_blank');tokens[index].attrSet('rel','noopener noreferrer')
 return renderer.renderToken(tokens,index,options)
}
export function answerHtml(text,sourceIds=[]){
 return DOMPurify.sanitize(md.render(text,{sourceIds}),{ADD_ATTR:['data-citation-id','target'],FORBID_TAGS:['img','video','audio','iframe','style','form','input']})
}
