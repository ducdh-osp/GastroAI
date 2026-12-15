import type { MedicationReminder } from '../api/medication'

const vietnamClockFormatter = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Asia/Ho_Chi_Minh',
  year: 'numeric', month: '2-digit', day: '2-digit',
  hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
})

export function getVietnamClock(now = new Date()) {
  const parts = vietnamClockFormatter.formatToParts(now)
  const part = (type: Intl.DateTimeFormatPartTypes) => parts.find((item) => item.type === type)!.value
  return {
    date: `${part('year')}-${part('month')}-${part('day')}`,
    time: `${part('hour')}:${part('minute')}`,
  }
}

export type MedicationStatus = 'expired' | 'paused' | 'scheduled' | 'active'

export function getMedicationStatus(
  reminder: Pick<MedicationReminder, 'startDate' | 'endDate' | 'active'>,
  today: string,
): MedicationStatus {
  // The end date is inclusive, matching the backend's reminder and confirmation rules.
  if (reminder.endDate && reminder.endDate < today) return 'expired'
  if (!reminder.active) return 'paused'
  if (reminder.startDate && reminder.startDate > today) return 'scheduled'
  return 'active'
}
