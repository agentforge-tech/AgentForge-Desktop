import test from 'node:test'
import assert from 'node:assert/strict'
import {
  toolIconKey,
  toolLabel,
  isPlatformPluginTool,
  isPlatformMcpTool
} from '../src/constants/toolMeta.js'

test('platform knowledge and agent tools map to dedicated labels and icons', () => {
  assert.equal(toolLabel('platform_knowledge_search'), '检索知识库')
  assert.equal(toolIconKey('platform_knowledge_search'), 'knowledge')

  assert.equal(toolLabel('platform_agent_detail'), '查看关联 Agent')
  assert.equal(toolIconKey('platform_agent_detail'), 'agent')

  assert.equal(toolLabel('platform_agent_talk'), '咨询关联 Agent')
  assert.equal(toolIconKey('platform_agent_talk'), 'agent')
})

test('platform plugin tools are recognized by prefix (method name is dynamic)', () => {
  assert.equal(isPlatformPluginTool('platform_plugin_get_order'), true)
  assert.equal(isPlatformPluginTool('PLATFORM_PLUGIN_GET_ORDER'), true)
  assert.equal(toolLabel('platform_plugin_get_order'), '调用插件：get_order')
  assert.equal(toolIconKey('platform_plugin_get_order'), 'plugin')
  // 大小写变体同样命中
  assert.equal(toolIconKey('PLATFORM_PLUGIN_x'), 'plugin')
})

test('platform mcp tools are recognized by prefix and never fall into local tool names', () => {
  assert.equal(isPlatformMcpTool('platform_mcp_3_srv__query'), true)
  assert.equal(toolLabel('platform_mcp_3_srv__query'), '调用 MCP：query')
  assert.equal(toolIconKey('platform_mcp_3_srv__query'), 'mcp')
  // MCP 动态工具名可能叫 read/grep，但不能被本地工具映射劫持
  assert.equal(toolIconKey('platform_mcp_3_srv__read'), 'mcp')
  assert.equal(toolLabel('platform_mcp_3_srv__read'), '调用 MCP：read')
  assert.equal(toolIconKey('platform_mcp_3_srv__grep'), 'mcp')
})

test('local tools keep their existing mapping', () => {
  assert.equal(toolLabel('read'), '读取文件')
  assert.equal(toolIconKey('read'), 'read')
  assert.equal(toolLabel('bash'), '执行命令')
  assert.equal(toolIconKey('bash'), 'terminal')
})
