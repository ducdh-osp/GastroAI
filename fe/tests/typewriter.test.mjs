import assert from 'node:assert/strict'
import test from 'node:test'
import { revealEnd } from '../src/lib/typewriter.ts'

test('reveals whole words instead of cutting through them', () => {
  const content = 'Bạn nên uống đủ nước'
  assert.equal(content.slice(0, revealEnd(content, 1)), 'Bạn')
  assert.equal(content.slice(0, revealEnd(content, 3)), 'Bạn')
  assert.equal(content.slice(0, revealEnd(content, 5)), 'Bạn nên')
})

test('stays within the bounds of the content', () => {
  assert.equal(revealEnd('Xin chào', 0), 0)
  assert.equal(revealEnd('Xin chào', 100), 8)
  assert.equal(revealEnd('', 5), 0)
})

test('keeps line breaks so markdown lists are revealed line by line', () => {
  const content = '- Cơm\n- Cháo'
  assert.equal(content.slice(0, revealEnd(content, 3)), '- Cơm')
})
