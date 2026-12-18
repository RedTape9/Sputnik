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

module.exports = { readVersion, checkTag }

if (require.main === module) {
  try {
    console.log(checkTag(process.argv[2] ?? '', fs.readFileSync('app/build.gradle.kts', 'utf8')))
  } catch (error) {
    console.error(error.message)
    process.exit(1)
  }
}
