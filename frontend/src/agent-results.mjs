/** Preserve execution provenance; IDs are assigned across the entire turn by the server. */
export function collectAgentResults(executions) {
  const sources = new Map()
  const toolResults = []
  for (const [index, execution] of executions.entries()) {
    if (!['searchDocuments', 'generateQuiz'].includes(execution.tool)) continue
    const citations = execution.tool === 'searchDocuments' ? execution.result : execution.result.citations
    const quiz = execution.tool === 'generateQuiz' ? execution.result.quiz : undefined
    for (const citation of citations) {
      const previous = sources.get(citation.id)
      if (previous && JSON.stringify(previous.source) !== JSON.stringify(citation.source)) {
        throw new Error('工具来源编号冲突，无法可靠展示引用，请重试')
      }
      sources.set(citation.id, citation)
    }
    toolResults.push({ executionIndex: index, tool: execution.tool, sources: citations, quiz })
  }
  return { sources: [...sources.values()], toolResults }
}
