export function scannerDraft(settings = {}, deviceId = '') {
  return {
    completionMode: settings.completionMode || 'automatic',
    terminator: settings.terminator || 'Enter',
    idleDelayMs: Number(settings.idleDelayMs ?? 120),
    burstThresholdMs: Number(settings.burstThresholdMs ?? 50),
    minimumLength: Number(settings.minimumLength ?? 6),
    soundEnabled: String(settings.soundEnabled ?? false),
    deviceId: String(deviceId || '')
  }
}

export function sharedDraft(settings = {}) {
  return {
    locations: String(settings.locations || ''),
    timeFormat: settings.timeFormat || '12h',
    pendingAttentionMinutes: String(settings.pendingAttentionMinutes ?? '5'),
    retainRawBarcode: String(settings.retainRawBarcode ?? 'false')
  }
}

export function sameSettings(left, right) {
  return JSON.stringify(left) === JSON.stringify(right)
}

export function validateScanner(settings) {
  if (!/^[A-Z0-9-]{1,40}$/.test(settings.deviceId || '')) return 'Enter a valid workstation Device ID.'
  if (!['automatic', 'terminator', 'manual'].includes(settings.completionMode)) return 'Choose a valid scanner completion mode.'
  if (!['Enter', 'Tab'].includes(settings.terminator)) return 'Choose a valid scanner terminator.'
  const ranges = [
    ['Idle delay', settings.idleDelayMs, 80, 2000],
    ['Burst threshold', settings.burstThresholdMs, 10, 500],
    ['Minimum length', settings.minimumLength, 4, 100]
  ]
  for (const [label, value, min, max] of ranges) {
    if (!Number.isInteger(Number(value)) || Number(value) < min || Number(value) > max) return `${label} must be between ${min} and ${max}.`
  }
  return ''
}

export function validateShared(settings) {
  if (!settings.locations || !settings.locations.split('|').some(value => value.trim())) return 'Keep at least one receiving location.'
  const pending = Number(settings.pendingAttentionMinutes)
  if (!Number.isInteger(pending) || pending < 1 || pending > 1440) return 'Pending attention threshold must be between 1 and 1440 minutes.'
  return ''
}
