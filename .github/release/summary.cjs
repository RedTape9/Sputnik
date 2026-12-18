const fs = require('node:fs')
const path = require('node:path')

/** Markdown table of JUnit results; keys are report paths starting with the module name. */
function summarize(reports) {
  const modules = {}
  for (const [file, xml] of Object.entries(reports)) {
    const read = name => Number(new RegExp(`<testsuite[^>]*\\b${name}="(\\d+)"`).exec(xml)?.[1] ?? 0)
    const row = modules[file.split('/')[0]] ??= { tests: 0, failed: 0, skipped: 0 }
    row.tests += read('tests')
    row.failed += read('failures') + read('errors')
    row.skipped += read('skipped')
  }
  const names = Object.keys(modules).sort()
  if (names.length === 0) return 'No test reports were produced.'
  const sum = key => names.reduce((total, name) => total + modules[name][key], 0)
  return [
    '| Module | Tests | Failed | Skipped |',
    '|---|---|---|---|',
    ...names.map(name => `| ${name} | ${modules[name].tests} | ${modules[name].failed} | ${modules[name].skipped} |`),
    `| **Total** | **${sum('tests')}** | **${sum('failed')}** | **${sum('skipped')}** |`,
  ].join('\n')
}

function collect(root) {
  const reports = {}
  for (const module of fs.readdirSync(root)) {
    const results = path.join(root, module, 'build', 'test-results')
    if (!fs.existsSync(results)) continue
    for (const file of fs.readdirSync(results, { recursive: true })) {
      if (path.basename(file).startsWith('TEST-') && file.endsWith('.xml')) {
        reports[`${module}/${file}`] = fs.readFileSync(path.join(results, file), 'utf8')
      }
    }
  }
  return reports
}

module.exports = { summarize }

if (require.main === module) console.log(summarize(collect('.')))
