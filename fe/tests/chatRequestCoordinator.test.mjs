import assert from 'node:assert/strict'
import test from 'node:test'
import { ChatRequestCoordinator } from '../src/lib/chatRequestCoordinator.ts'

test('A then B then C cancels earlier work and ignores all its callbacks/finalizers', () => {
  const cancelled = []
  const coordinator = new ChatRequestCoordinator(7, async () => 7, async id => { cancelled.push(id) })
  const a = coordinator.begin('A')
  const b = coordinator.begin('B')
  const c = coordinator.begin('C')
  assert.deepEqual(cancelled, ['A', 'B'])
  assert.equal(a.controller.signal.aborted, true)
  assert.equal(b.controller.signal.aborted, true)
  assert.equal(coordinator.isCurrent(a), false)
  assert.equal(coordinator.isCurrent(b), false)
  coordinator.finish(a)
  coordinator.finish(b)
  assert.equal(coordinator.isCurrent(c), true)
  assert.equal(c.sequence, 3)
  assert.equal(c.supersedesRequestId, 'B')
})

test('questions sent before bootstrap resolves share one session', async () => {
  let resolve
  let creates = 0
  const coordinator = new ChatRequestCoordinator(null, () => {
    creates++
    return new Promise(done => { resolve = done })
  }, async () => {})
  const a = coordinator.begin('A')
  const first = coordinator.getSession('question A')
  const b = coordinator.begin('B')
  const second = coordinator.getSession('question B')
  resolve(42)
  assert.deepEqual(await Promise.all([first, second]), [42, 42])
  assert.equal(creates, 1)
  assert.equal(coordinator.isCurrent(a), false)
  assert.equal(coordinator.isCurrent(b), true)
})

test('failed explicit cancel still carries supersession into the new request', async () => {
  const coordinator = new ChatRequestCoordinator(7, async () => 7, async () => { throw Error('offline') })
  coordinator.begin('A')
  const b = coordinator.begin('B')
  await Promise.resolve()
  assert.equal(b.supersedesRequestId, 'A')
  assert.equal(coordinator.isCurrent(b), true)
})

test('switching conversations invalidates callbacks without cancelling work on the server', () => {
  const cancelled = []
  const coordinator = new ChatRequestCoordinator(7, async () => 7, async id => { cancelled.push(id) })
  const a = coordinator.begin('A')
  coordinator.detach()
  assert.equal(coordinator.isCurrent(a), false)
  assert.equal(a.controller.signal.aborted, true)
  assert.deepEqual(cancelled, [])
})

test('retry bootstrap uses the same idempotency key after a network failure', async () => {
  const ids = []
  const coordinator = new ChatRequestCoordinator(null, async id => {
    ids.push(id)
    if (ids.length === 1) throw Error('offline')
    return 7
  }, async () => {})
  await assert.rejects(coordinator.getSession('A'))
  assert.equal(await coordinator.getSession('A'), 7)
  assert.equal(ids[0], ids[1])
})

test('duplicate retry can be rejected without cancelling its own active request', () => {
  const coordinator = new ChatRequestCoordinator(7, async () => 7, async () => {})
  const retry = coordinator.begin('same-request')
  assert.equal(coordinator.isRequestActive('same-request'), true)
  assert.equal(coordinator.isRequestActive('another-request'), false)
  coordinator.finish(retry)
  assert.equal(coordinator.isRequestActive('same-request'), false)
})
