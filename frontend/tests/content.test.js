import assert from 'node:assert/strict'
import test from 'node:test'
import { advicePreview } from '../src/utils/content.js'

test('previews concrete recommendations rather than their introduction', () => {
  assert.deepEqual(advicePreview('今天剩余时间可以按这个顺序安排：\n\n1. **完成接口测试**\n2. 整理开发记录\n3. 准备明天的计划'), ['完成接口测试', '整理开发记录'])
})

test('skips markdown headings when a list is available', () => {
  assert.deepEqual(advicePreview('## 安排建议\n先处理紧急事项。\n- 修复登录问题\n- 检查请求日志'), ['修复登录问题', '检查请求日志'])
})

test('supports prose-only advice without requiring a list', () => {
  assert.deepEqual(advicePreview('安排如下：\n先完成最重要的接口。\n剩余时间用于复盘。'), ['先完成最重要的接口。', '剩余时间用于复盘。'])
})

test('handles empty and short responses without placeholder advice', () => {
  assert.deepEqual(advicePreview(''), [])
  assert.deepEqual(advicePreview('先休息一下。'), ['先休息一下。'])
})
