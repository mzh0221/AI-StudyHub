export function descendantIds(folders,id) {
  const ids=new Set([id]);let changed
  do {changed=false;for(const f of folders)if(ids.has(f.parentId)&&!ids.has(f.id)){ids.add(f.id);changed=true}}while(changed)
  return ids
}
export function folderRows(folders) {
  const result=[],visited=new Set()
  const children=parent=>folders.filter(f=>f.parentId===parent).sort((a,b)=>a.name.localeCompare(b.name,'zh-CN'))
  const walk=(folder,depth,path)=>{if(visited.has(folder.id))return;visited.add(folder.id);const current=[...path,folder.name];result.push({...folder,depth,path:current.join(' / ')});for(const child of children(folder.id))walk(child,depth+1,current)}
  for(const folder of children(null))walk(folder,0,[])
  for(const folder of folders)if(!visited.has(folder.id))walk(folder,0,[])
  return result
}
export function documentsInFolder(documents,folders,id,recursive=false) {
  if(id==='all')return documents
  if(id==='unfiled')return documents.filter(d=>!d.folderId)
  const ids=recursive?descendantIds(folders,id):new Set([id])
  return documents.filter(d=>ids.has(d.folderId))
}
export function scopeKey(ids) {return [...new Set(ids)].sort().join(',')}
export function normalizeScope(ids,documents) {
  const ready=new Set(documents.filter(d=>d.status==='READY').map(d=>d.id))
  return [...new Set(ids)].filter(id=>ready.has(id)).sort()
}
export function scopeIsReady(session,documents) {
  return session.kind==='general'||(session.documentIds.length>0&&normalizeScope(session.documentIds,documents).length===session.documentIds.length)
}
