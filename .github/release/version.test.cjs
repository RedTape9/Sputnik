const assert = require('node:assert')
const test = require('node:test')
const { readVersion, checkTag } = require('./version.cjs')

const gradle = `
android {
    defaultConfig {
        versionCode = 7
        versionName = "1.4.0"
    }
}`

test('version name and code are read from the Gradle build file', () => {
  assert.deepStrictEqual(readVersion(gradle), { name: '1.4.0', code: 7 })
  assert.throws(() => readVersion('android {}'), /versionName/)
})

test('a release tag must equal v + versionName', () => {
  assert.strictEqual(checkTag('v1.4.0', gradle), '1.4.0')
  assert.throws(() => checkTag('v1.4.1', gradle), /v1\.4\.1.*1\.4\.0/)
  assert.throws(() => checkTag('1.4.0', gradle), /v1\.4\.0/)
  assert.throws(() => checkTag('', gradle))
})

test('pre-release tags are accepted when the build file names them', () => {
  assert.strictEqual(checkTag('v2.0.0-rc.1', gradle.replace('1.4.0', '2.0.0-rc.1')), '2.0.0-rc.1')
})

const { summarize } = require('./summary.cjs')

test('test reports are added up into one summary line per module', () => {
  const reports = {
    'domain/build/test-results/test/TEST-a.xml': '<testsuite tests="5" skipped="1" failures="0" errors="0">',
    'domain/build/test-results/test/TEST-b.xml': '<testsuite tests="3" skipped="0" failures="2" errors="0">',
    'app/build/test-results/testDebugUnitTest/TEST-c.xml': '<testsuite tests="4" skipped="0" failures="0" errors="1">',
  }
  assert.strictEqual(summarize(reports), [
    '| Module | Tests | Failed | Skipped |',
    '|---|---|---|---|',
    '| app | 4 | 1 | 0 |',
    '| domain | 8 | 2 | 1 |',
    '| **Total** | **12** | **3** | **1** |',
  ].join('\n'))
  assert.match(summarize({}), /No test reports/)
})

const { planRelease } = require('./version.cjs')

test('a version on main that has no tag yet is published under v + versionName', () => {
  const plan = planRelease({ refType: 'branch', refName: 'main', gradle, tags: ['v1.3.0', 'v1.4.0-rc.1'] })
  assert.deepStrictEqual(plan, { tag: 'v1.4.0', version: '1.4.0', publish: true })
})

test('a push to main that keeps an already released version publishes nothing', () => {
  const plan = planRelease({ refType: 'branch', refName: 'main', gradle, tags: ['v1.4.0'] })
  assert.deepStrictEqual(plan, { tag: 'v1.4.0', version: '1.4.0', publish: false })
})

test('a pushed tag is published when it matches and rejected when it does not', () => {
  const pushed = planRelease({ refType: 'tag', refName: 'v1.4.0', gradle, tags: ['v1.4.0'] })
  assert.deepStrictEqual(pushed, { tag: 'v1.4.0', version: '1.4.0', publish: true })
  assert.throws(() => planRelease({ refType: 'tag', refName: 'v1.5.0', gradle, tags: [] }), /does not match/)
})
