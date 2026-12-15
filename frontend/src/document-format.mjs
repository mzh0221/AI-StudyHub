export const uploadAccept='.pdf,.doc,.docx,.ppt,.pptx,.md'
export function fileType(filename){return filename?.split('.').pop()?.toUpperCase()||'FILE'}
export function isOffice(filename){return /\.(docx?|pptx?)$/i.test(filename||'')}
export function hasTextPreview(filename){return isOffice(filename)||/\.md$/i.test(filename||'')}
export function locationLabel(filename,number){return /\.(docx?|md)$/i.test(filename)?`正文块 ${number}`:/\.pptx?$/i.test(filename)?`幻灯片 ${number}`:`第 ${number} 页`}
export function locationCount(filename,count){return !count?'待解析':/\.(docx?|md)$/i.test(filename)?`${count} 个正文块`:/\.pptx?$/i.test(filename)?`${count} 张幻灯片`:`${count} 页`}
