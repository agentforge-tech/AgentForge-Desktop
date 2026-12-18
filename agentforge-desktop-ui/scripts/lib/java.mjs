import fs from 'node:fs'
import path from 'node:path'
import { spawnSync } from 'node:child_process'
import { javaExecutable } from './paths.mjs'

/** 后端 agentforge-desktop-server 编译与运行要求的最低 JDK 主版本。 */
export const MIN_JAVA_MAJOR = 17

export function javaBinary(home) {
  if (!home) return ''
  const nested = path.join(home, 'jre', 'bin', javaExecutable)
  if (fs.existsSync(nested)) return nested
  const direct = path.join(home, 'bin', javaExecutable)
  return fs.existsSync(direct) ? direct : ''
}

export function javaVersion(home) {
  const java = javaBinary(home)
  if (!java) return ''
  const result = spawnSync(java, ['-version'], { encoding: 'utf8' })
  return `${result.stdout || ''}${result.stderr || ''}`.trim()
}

/** 解析 JDK/JRE 主版本号：`1.8.x` 视为 8，其余取主版本（如 17、21）。 */
export function javaMajor(home) {
  const text = javaVersion(home)
  const match = text.match(/version "(\d+)(?:\.(\d+))?/)
  if (!match) return 0
  if (match[1] === '1' && match[2]) return Number(match[2])
  return Number(match[1])
}

export function isJava8(home) {
  return javaMajor(home) === 8
}

export function isJava17(home) {
  const major = javaMajor(home)
  return major >= MIN_JAVA_MAJOR
}

export function macJavaHomes() {
  if (process.platform !== 'darwin') return []
  const homes = [
    '/Library/Java/JavaVirtualMachines/jdk-17.jdk/Contents/Home',
    '/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home',
    '/Library/Java/JavaVirtualMachines/zulu-17.jdk/Contents/Home'
  ]
  // `/usr/libexec/java_home -v 17` 可发现用户目录下（~/Library/...）安装的 JDK 17。
  const result = spawnSync('/usr/libexec/java_home', ['-v', '17'], { encoding: 'utf8' })
  if (result.status === 0) {
    const detected = String(result.stdout || '').trim()
    if (detected) homes.unshift(detected)
  }
  return homes
}

export function findJavaHome(candidates = []) {
  const list = [
    ...candidates,
    process.env.AGENTFORGE_DESKTOP_JAVA_HOME,
    process.env.JAVA_HOME,
    ...macJavaHomes()
  ].filter(Boolean)
  return list.find(isJava17) || ''
}
