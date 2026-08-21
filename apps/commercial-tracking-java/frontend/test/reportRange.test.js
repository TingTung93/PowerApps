import assert from 'node:assert/strict'
import { reportRange } from '../src/reportRange.js'

const now = new Date(2026, 7, 21, 14, 30)
const day = reportRange('Day', '', '', now)
assert.equal(new Date(day.toUtc) - new Date(day.fromUtc), 24 * 60 * 60 * 1000)

assert.equal(reportRange('Custom', '', '2026-08-21'), null)
assert.equal(reportRange('Custom', '2026-02-30', '2026-03-01'), null)
assert.equal(reportRange('Custom', '2026-08-22', '2026-08-21'), null)

const custom = reportRange('Custom', '2026-08-20', '2026-08-21')
assert.equal(new Date(custom.toUtc) - new Date(custom.fromUtc), 48 * 60 * 60 * 1000)

console.log('ReportRangeTest: PASS')
