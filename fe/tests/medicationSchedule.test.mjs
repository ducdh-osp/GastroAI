import assert from 'node:assert/strict'
import test from 'node:test'
import { getMedicationStatus, getVietnamClock } from '../src/lib/medicationSchedule.ts'

const course = { active: true, startDate: '2026-12-01', endDate: '2026-12-08' }

test('keeps the last treatment day active until midnight in Vietnam', () => {
  const before = getVietnamClock(new Date('2026-12-08T16:59:59Z'))
  const after = getVietnamClock(new Date('2026-12-08T17:00:00Z'))
  assert.deepEqual(before, { date: '2026-12-08', time: '23:59' })
  assert.deepEqual(after, { date: '2026-12-09', time: '00:00' })
  assert.equal(getMedicationStatus(course, before.date), 'active')
  assert.equal(getMedicationStatus(course, after.date), 'expired')
})

test('starts on the first treatment day, including single-day courses', () => {
  const singleDay = { ...course, startDate: '2026-12-08' }
  assert.equal(getMedicationStatus(singleDay, '2026-12-07'), 'scheduled')
  assert.equal(getMedicationStatus(singleDay, '2026-12-08'), 'active')
  assert.equal(getMedicationStatus(singleDay, '2026-12-09'), 'expired')
})

test('courses without an end date remain active until manually stopped', () => {
  const continuous = { ...course, endDate: null }
  assert.equal(getMedicationStatus(continuous, '2027-01-01'), 'active')
  assert.equal(getMedicationStatus({ ...continuous, active: false }, '2027-01-01'), 'paused')
})

test('expired courses stay in the ended group regardless of the saved switch value', () => {
  assert.equal(getMedicationStatus(course, '2026-12-09'), 'expired')
  assert.equal(getMedicationStatus({ ...course, active: false }, '2026-12-09'), 'expired')
})

test('paused courses do not become eligible for confirmation on their start date', () => {
  const paused = { ...course, active: false }
  assert.equal(getMedicationStatus(paused, '2026-11-30'), 'paused')
  assert.equal(getMedicationStatus(paused, '2026-12-08'), 'paused')
})

test('supports an end date without a start date', () => {
  const openStart = { ...course, startDate: null }
  assert.equal(getMedicationStatus(openStart, '2026-12-08'), 'active')
  assert.equal(getMedicationStatus(openStart, '2026-12-09'), 'expired')
})
