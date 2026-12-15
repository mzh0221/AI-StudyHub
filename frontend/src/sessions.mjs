export const SESSION_KEY='studyhub-workspace-v1'
export function restoreSessions(storage) {
  try {
    const stored=JSON.parse(storage.getItem(SESSION_KEY)||'[]')
    if(!Array.isArray(stored))return []
    return stored.filter(s=>s&&typeof s.id==='string'&&typeof s.title==='string'&&['documents','general'].includes(s.kind)
      &&Array.isArray(s.documentIds)&&s.documentIds.every(id=>typeof id==='string')&&Array.isArray(s.messages)
      &&s.messages.every(m=>m&&typeof m.id==='string'&&['user','assistant'].includes(m.role)&&typeof m.text==='string'))
      .slice(0,12).map(s=>({...s,messages:s.messages.slice(-40)}))
  }catch{return []}
}
export function saveSessions(storage,sessions) {
  try {storage.setItem(SESSION_KEY,JSON.stringify(sessions.slice(0,12).map(s=>({...s,messages:s.messages.slice(-40)}))));return true}catch{return false}
}
