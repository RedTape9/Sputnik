const { test } = require('node:test')
const assert = require('node:assert/strict')
const render = require('./board.cjs')

function card(number, label, title, state = 'open') {
  return { number, title, state, labels: [{ name: label }, { name: 'P0' }] }
}

test('puts each task in one status column, excluding the index and pull requests', () => {
  const issues = [
    card(1, 'kanban', 'Board'),
    card(2, 'backlog', 'Audio'),
    card(3, 'in-progress', 'Play'),
    card(4, 'review', 'Test'),
    card(5, 'in-progress', 'Build', 'closed'),
    { ...card(6, 'review', 'PR'), pull_request: {} },
  ]
  const output = render(issues)
  const row = output.split('\n').find(line => line.includes('Audio'))
  assert.ok(row)
  assert.deepEqual(row.split('|').slice(1, -1).map(s => s.match(/#\d+/)[0]), ['#2', '#3', '#4', '#5'])
  assert.doesNotMatch(output, /#1\b|#6\b/)
})

test('normalizes table separators and does not inject arbitrary links or mentions', () => {
  const output = render([card(14, 'review', 'Fix | [click](bad) @everyone')])
  assert.match(output, /#14/)
  assert.doesNotMatch(output, /\]\(bad\)|@everyone|Fix \|/)
})
