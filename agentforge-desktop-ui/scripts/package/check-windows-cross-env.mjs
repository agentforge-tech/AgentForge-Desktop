import { spawnSync } from 'node:child_process'

if (process.platform !== 'darwin') {
  throw new Error('Windows cross packaging is supported only from macOS.')
}
const wine = ['wine64', 'wine'].find((command) =>
  spawnSync(command, ['--version'], { stdio: 'ignore' }).status === 0
)
if (wine) {
  console.log(`[AgentForge] Wine detected: ${wine}`)
} else {
  const docker = spawnSync('docker', ['info'], { stdio: 'ignore' }).status === 0
  if (!docker) {
    // NSIS 目标在 electron-builder 24 中不需要 wine/docker，无两者时仅警告继续。
    console.warn('[AgentForge] Wine/Docker not detected; NSIS cross-build proceeds (msi targets would need wine).')
  } else {
    console.log('[AgentForge] Docker detected')
  }
}
console.log('[AgentForge] Windows NSIS cross packaging on macOS is supported by electron-builder.')
