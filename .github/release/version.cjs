const fs = require('node:fs')

function readVersion(gradle) {
  const name = /versionName\s*=\s*"([^"]+)"/.exec(gradle)
  const code = /versionCode\s*=\s*(\d+)/.exec(gradle)
  if (!name || !code) throw new Error('versionName or versionCode not found in the build file')
  return { name: name[1], code: Number(code[1]) }
}

/** A release is cut only when the tag and the version built into the app agree. */
function checkTag(tag, gradle) {
  const { name } = readVersion(gradle)
  if (tag !== 'v' + name) {
    throw new Error(`Tag "${tag}" does not match versionName ${name}; expected v${name}`)
  }
  return name
}

/** A pushed tag always publishes; a push to main publishes only a version that has no tag yet. */
function planRelease({ refType, refName, gradle, tags }) {
  if (refType === 'tag') {
    const version = checkTag(refName, gradle)
    return { tag: refName, version, publish: true }
  }
  const version = readVersion(gradle).name
  const tag = 'v' + version
  return { tag, version, publish: !tags.includes(tag) }
}

module.exports = { readVersion, checkTag, planRelease }

if (require.main === module) {
  try {
    const gradle = fs.readFileSync('app/build.gradle.kts', 'utf8')
    if (process.argv[2] === 'plan') {
      const tags = require('node:child_process').execSync('git tag --list', { encoding: 'utf8' }).split('\n')
      const plan = planRelease({
        refType: process.env.GITHUB_REF_TYPE, refName: process.env.GITHUB_REF_NAME, gradle, tags,
      })
      console.log(Object.entries(plan).map(([key, value]) => `${key}=${value}`).join('\n'))
    } else {
      console.log(checkTag(process.argv[2] ?? '', gradle))
    }
  } catch (error) {
    console.error(error.message)
    process.exit(1)
  }
}
