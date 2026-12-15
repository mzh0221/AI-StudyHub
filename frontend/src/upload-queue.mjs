export function uploadProblem(file){
 if(!/\.(pdf|docx?|pptx?|md)$/i.test(file.name))return '请选择 PDF、Word、PowerPoint 或 Markdown 文件'
 if(file.size===0)return '文件为空，请检查后重新选择'
 if(file.size>10*1024*1024)return '超过 10 MB，请压缩或拆分后上传'
 return ''
}
export function visibleScopeIds(choices,selected){
 const ids=new Set(selected)
 for(const doc of choices){if(ids.size>=100)break;ids.add(doc.id)}
 return [...ids]
}
