import fs from 'node:fs'
import { fromUi } from '../lib/paths.mjs'

const tag = process.env.GITHUB_REF_NAME || process.argv[2] || ''
if (!/^v\d+\.\d+\.\d+$/.test(tag)) {
  throw new Error(`Expected a version tag such as v1.0.0, got: ${tag || '(empty)'}`)
}

const packagePath = fromUi('package.json')
const pkg = JSON.parse(fs.readFileSync(packagePath, 'utf8'))
pkg.version = tag.slice(1)
fs.writeFileSync(packagePath, `${JSON.stringify(pkg, null, 2)}\n`)
console.log(`[AgentForge] release version: ${pkg.version}`)
