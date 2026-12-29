import { execFileSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import { fromUi, uiDir } from '../lib/paths.mjs'
import { run } from '../lib/exec.mjs'
import { loadPackageConfig } from '../lib/package-config.mjs'

// 1、解析打包目标并校验当前平台是否支持。
const target = process.argv[2]
const cross = process.argv.includes('--cross')
const targets = {
  'mac-arm64': {
    platform: 'darwin',
    electron: ['--mac', 'dmg', 'zip', '--arm64', '--config.artifactName=${productName}-${version}-mac-apple-silicon-arm64.${ext}']
  },
  'mac-x64': {
    platform: 'darwin',
    electron: ['--mac', 'dmg', 'zip', '--x64', '--config.artifactName=${productName}-${version}-mac-intel-x64.${ext}']
  },
  'win-x64': {
    platform: 'win32',
    electron: ['--win', 'nsis', '--x64', '--config.artifactName=${productName}-${version}-win-x64.${ext}']
  }
}
const spec = targets[target]
if (!spec) throw new Error(`Usage: node scripts/package/package-desktop.mjs ${Object.keys(targets).join('|')}`)
if (process.platform !== spec.platform && !(cross && target === 'win-x64' && process.platform === 'darwin')) {
  throw new Error(`${target} should be packaged on ${spec.platform}. Use --cross only for win-x64 from macOS.`)
}
if (cross && target !== 'win-x64') throw new Error('--cross is supported only for win-x64')

// Electron 会缓存 ASAR 文件偏移量，覆盖运行中的包会导致页面读到其他资源。
function checkMacOutput() {
  if (spec.platform !== 'darwin') return
  const output = fromUi('release', target === 'mac-arm64' ? 'mac-arm64' : 'mac')
  if (!fs.existsSync(output)) return
  const prefix = fs.realpathSync(output).normalize() + '/'
  const processes = execFileSync('/bin/ps', ['-axww', '-o', 'pid=,comm='], {
    encoding: 'utf8',
    env: { ...process.env, LC_ALL: 'en_US.UTF-8' }
  })
  for (const line of processes.split('\n')) {
    const match = line.match(/^\s*(\d+)\s+(.+)$/)
    if (!match || !match[2].normalize().startsWith(prefix)) continue
    console.error(`[AgentForge] ${output} 中的应用仍在运行 (PID ${match[1]})，请按 Command+Q 完全退出后重新打包。`)
    process.exit(1)
  }
}

checkMacOutput()

// 2、提前读取并校验应用名称和图标配置。
const { appLogo, appName } = loadPackageConfig()
console.log(`[AgentForge] package name: ${appName}`)
console.log(`[AgentForge] package icon: ${appLogo}`)

// 3、构建服务端，准备 JRE 和服务端资源，再构建前端页面。
run(process.execPath, [fromUi('scripts', 'build', 'build-server.mjs')])
run(process.execPath, [fromUi('scripts', 'build', 'prepare-server.mjs')])
if (target === 'win-x64' && process.platform !== 'win32') {
  run(process.execPath, [fromUi('scripts', 'package', 'check-windows-cross-env.mjs')])
  run(process.execPath, [fromUi('scripts', 'build', 'prepare-windows-jre.mjs')])
} else {
  run(process.execPath, [fromUi('scripts', 'build', 'prepare-jre.mjs'), target])
}
run(process.execPath, [fromUi('node_modules', 'vite', 'bin', 'vite.js'), 'build'])

// 4、检查打包所需运行时文件，并确认跨平台打包能力。
// JRE 检查按「目标平台」而非当前宿主平台（mac 交叉打 win 包时 runtime/jre 是 win 版 java.exe）。
const jreBinName = (target === 'win-x64') ? 'java.exe' : 'java'
const java = path.join(uiDir, 'runtime', 'jre', 'bin', jreBinName)
const jar = path.join(uiDir, 'runtime', 'server', 'agentforge-desktop-server.jar')
if (!fs.existsSync(java)) throw new Error(`Embedded JRE missing: ${java}`)
if (!fs.existsSync(jar)) throw new Error(`Embedded server jar missing: ${jar}`)

if (cross && process.platform === 'darwin') {
  // electron-builder 24 支持在 mac 上直接产出 win NSIS 安装包（nsis 目标不需 wine）。
  console.log('[AgentForge] Windows cross packaging enabled: producing NSIS installer on macOS.')
}

// 5、传入应用名称与图标，生成目标平台的桌面安装包。
checkMacOutput()
// electronDist：仅同平台打包时指定本地 electron/dist；交叉打包（mac→win）必须省略，
// 让 electron-builder 解析目标平台 Electron（本地 dist 是 mac 版会导致 electron.exe 缺失）。
const electronDist = path.join(uiDir, 'node_modules', 'electron', 'dist')
const electronDistArgs = (target.startsWith('mac-') || process.platform === 'win32')
  ? [`--config.electronDist=${electronDist}`]
  : []
run(process.execPath, [
  path.join(uiDir, 'node_modules', 'electron-builder', 'out', 'cli', 'cli.js'),
  ...spec.electron,
  `--config.productName=${appName}`,
  `--config.${target.startsWith('mac-') ? 'mac' : 'win'}.icon=${appLogo}`,
  ...electronDistArgs
])
// 6、检查目标平台的应用和运行时产物。
console.log(`[AgentForge] package completed: ${target}`)
if (target.startsWith('mac-')) run(process.execPath, [fromUi('scripts', 'verify', 'verify-mac-package.mjs'), target])
if (target === 'win-x64') run(process.execPath, [fromUi('scripts', 'verify', 'verify-win-package.mjs')])