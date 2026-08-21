function parseLocalDate(value) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value || '')) return null
  const [year, month, day] = value.split('-').map(Number)
  const parsed = new Date(year, month - 1, day)
  return parsed.getFullYear() === year && parsed.getMonth() === month - 1 && parsed.getDate() === day ? parsed : null
}

export function reportRange(period, customFrom = '', customTo = '', now = new Date()) {
  let from
  let to
  if (period === 'Custom') {
    from = parseLocalDate(customFrom)
    to = parseLocalDate(customTo)
    if (!from || !to || from > to) return null
    to.setDate(to.getDate() + 1)
  } else {
    from = new Date(now.getFullYear(), now.getMonth(), now.getDate())
    if (period === 'Week') {
      const mondayOffset = (from.getDay() + 6) % 7
      from.setDate(from.getDate() - mondayOffset)
    } else if (period === 'Month') {
      from = new Date(now.getFullYear(), now.getMonth(), 1)
    }
    to = new Date(from)
    if (period === 'Day') to.setDate(to.getDate() + 1)
    else if (period === 'Week') to.setDate(to.getDate() + 7)
    else if (period === 'Month') to.setMonth(to.getMonth() + 1)
    else return null
  }
  return { fromUtc: from.toISOString(), toUtc: to.toISOString() }
}
