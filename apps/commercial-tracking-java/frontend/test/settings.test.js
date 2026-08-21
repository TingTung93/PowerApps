import assert from 'node:assert/strict'
import { sameSettings, scannerDraft, sharedDraft, validateScanner, validateShared } from '../src/settings.js'

const scanner = scannerDraft({ completionMode: 'automatic', soundEnabled: false }, 'WS-1')
assert.equal(scanner.soundEnabled, 'false')
assert.equal(validateScanner(scanner), '')
assert.match(validateScanner({ ...scanner, idleDelayMs: 0 }), /80 and 2000/)
assert.match(validateScanner({ ...scanner, deviceId: '' }), /Device ID/)

const shared = sharedDraft({ locations: 'Main', pendingAttentionMinutes: 5, retainRawBarcode: false })
assert.equal(shared.pendingAttentionMinutes, '5')
assert.equal(shared.retainRawBarcode, 'false')
assert.equal(validateShared(shared), '')
assert.match(validateShared({ ...shared, locations: '' }), /one receiving location/)
assert.match(validateShared({ ...shared, pendingAttentionMinutes: '1.5' }), /1 and 1440/)
assert.equal(sameSettings(shared, { ...shared }), true)
assert.equal(sameSettings(shared, { ...shared, timeFormat: '24h' }), false)

console.log('SettingsTest: PASS')
