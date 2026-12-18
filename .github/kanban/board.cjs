const stages = ['backlog', 'in-progress', 'review', 'done']
const names = ['В плане', 'В работе', 'На проверке', 'Готово']

module.exports = function render(issues) {
  const columns = stages.map(() => [])
  for (const issue of issues) {
    if (issue.pull_request || issue.number === 1) continue
    const labels = issue.labels.map(label => label.name)
    const priority = labels.find(label => /^P[012]$/.test(label))
    if (!priority) continue
    const status = issue.state === 'closed' ? 3 : stages.findLastIndex(stage => labels.includes(stage))
    const title = issue.title.replace(/[^\p{L}\p{M}\p{N} .,—+()-]/gu, ' ').slice(0, 100)
    columns[Math.max(0, status)].push({ priority, title, number: issue.number })
  }

  const root = 'https://github.com/RedTape9/Sputnik/issues'
  const headers = names.map((name, i) => {
    const query = i === 3 ? 'is:issue is:closed' : 'is:issue is:open label:' + stages[i]
    return '[' + name + ' · ' + columns[i].length + '](' + root + '?q=' + encodeURIComponent(query) + ')'
  })
  const table = ['| ' + headers.join(' | ') + ' |', '|---|---|---|---|']
  for (const column of columns) {
    column.sort((a, b) => a.priority.localeCompare(b.priority) || a.number - b.number)
  }
  for (let i = 0; i < Math.max(...columns.map(column => column.length)); i++) {
    const row = columns.map(column => {
      const item = column[i]
      if (!item) return ''
      return '**' + item.priority + '** [#' + item.number + ' ' + item.title + '](' + root + '/' + item.number + ')'
    })
    table.push('| ' + row.join(' | ') + ' |')
  }
  return table.join('\n')
}
