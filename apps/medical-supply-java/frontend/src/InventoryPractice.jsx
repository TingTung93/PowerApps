import React, { useEffect, useMemo, useRef, useState } from 'react'
import { Alert, Box, Button, Card, CardContent, Chip, FormControl, InputLabel, MenuItem, Select, Stack, TextField, Typography } from '@mui/material'
import CheckCircleRounded from '@mui/icons-material/CheckCircleRounded'
import QrCodeScannerRounded from '@mui/icons-material/QrCodeScannerRounded'

export const SUPPLY_TRAINING_BARCODE = 'MSDEMO100001'
export const SUPPLY_TRAINING_SECONDARY = 'LOTTRAIN123'

const code39 = {
  '0': 'nnnwwnwnn', '1': 'wnnwnnnnw', '2': 'nnwwnnnnw', '3': 'wnwwnnnnn', '4': 'nnnwwnnnw', '5': 'wnnwwnnnn',
  '6': 'nnwwwnnnn', '7': 'nnnwnnwnw', '8': 'wnnwnnwnn', '9': 'nnwwnnwnn', A: 'wnnnnwnnw', B: 'nnwnnwnnw',
  C: 'wnwnnwnnn', D: 'nnnnwwnnw', E: 'wnnnwwnnn', F: 'nnwnwwnnn', G: 'nnnnnwwnw', H: 'wnnnnwwnn',
  I: 'nnwnnwwnn', J: 'nnnnwwwnn', K: 'wnnnnnnww', L: 'nnwnnnnww', M: 'wnwnnnnwn', N: 'nnnnwnnww',
  O: 'wnnnwnnwn', P: 'nnwnwnnwn', Q: 'nnnnnnwww', R: 'wnnnnnwwn', S: 'nnwnnnwwn', T: 'nnnnwnwwn', '*': 'nwnnwnwnn'
}

function PracticeBarcode({ value, label }) {
  const bars = useMemo(() => {
    let x = 12; const output = []
    ;`*${value}*`.split('').forEach(character => { code39[character].split('').forEach((width, index) => {
      const pixels = width === 'w' ? 4 : 2
      if (index % 2 === 0) output.push(<rect key={`${character}-${x}-${index}`} x={x} y="8" width={pixels} height="68" fill="#101820" />)
      x += pixels
    }); x += 2 })
    return { output, width: x + 12 }
  }, [value])
  return <Box sx={{ p: 2, bgcolor: '#fff', border: '1px solid', borderColor: 'divider', borderRadius: 2, textAlign: 'center', overflowX: 'auto' }}>
    <Typography variant="caption" color="text.secondary">{label}</Typography>
    <svg role="img" aria-label={`${label}: ${value}`} viewBox={`0 0 ${bars.width} 92`} width={Math.max(340, bars.width)} height="112" style={{ display: 'block', maxWidth: '100%', margin: '4px auto 0' }}>
      <rect width="100%" height="100%" fill="#fff" />{bars.output}<text x={bars.width / 2} y="89" textAnchor="middle" fontFamily="monospace" fontSize="11">{value}</text>
    </svg>
  </Box>
}

const exercises = [
  { id: 'new-lot', title: 'Receive a new lot', summary: 'Scan, review the lot, and record the amount received.', steps: [
    { type: 'scan', title: 'Scan the practice item', text: 'Scan the barcode below. You can type the number if a scanner is not connected.', barcode: SUPPLY_TRAINING_BARCODE },
    { type: 'choice', title: 'The lot is not in inventory', text: 'What should you choose for a new lot that just arrived?', label: 'Choose an action', options: ['Receive new lot', 'Remove from stock'], answer: 'Receive new lot' },
    { type: 'choice', title: 'Check the quantity', text: 'The packing slip says 5 arrived. Which amount should you record?', label: 'Quantity received', options: ['5', '1'], answer: '5' },
    { type: 'confirm', title: 'Wait for confirmation', text: 'Before shelving the supplies, check that the app says “Received successfully” and shows the new total.', action: 'I checked the result' }
  ]},
  { id: 'existing-lot', title: 'Change an existing lot', summary: 'Choose receive, remove, or correct after scanning.', steps: [
    { type: 'scan', title: 'Scan the lot already in stock', text: 'The practice screen will treat this as a lot with 10 in stock.', barcode: SUPPLY_TRAINING_BARCODE },
    { type: 'choice', title: 'Two items were used', text: 'Which action records supplies leaving inventory?', label: 'What changed?', options: ['Remove from stock', 'Receive more', 'Correct count'], answer: 'Remove from stock' },
    { type: 'choice', title: 'Check the expected total', text: 'There were 10. Two were removed. What should remain?', label: 'Amount remaining', options: ['8', '12'], answer: '8' },
    { type: 'confirm', title: 'Confirm the change', text: 'Check the product, lot, amount removed, and new total before moving on.', action: 'Confirm practice removal' }
  ]},
  { id: 'stacked', title: 'Scan a two-part UDI label', summary: 'Scan the product barcode, then the lot and expiration barcode.', steps: [
    { type: 'scan', title: 'Scan the product barcode first', text: 'The app should wait for the second part instead of treating this as a complete item.', barcode: SUPPLY_TRAINING_BARCODE, label: 'Part 1 — product' },
    { type: 'scan', title: 'Scan the lot barcode second', text: 'This completes the practice label with its lot information.', barcode: SUPPLY_TRAINING_SECONDARY, label: 'Part 2 — lot and expiration' },
    { type: 'choice', title: 'Review the combined result', text: 'What should you check before receiving?', label: 'Choose an answer', options: ['Product, lot, expiration, and quantity', 'Only the scanner beep'], answer: 'Product, lot, expiration, and quantity' }
  ]},
  { id: 'count', title: 'Count inventory', summary: 'Enter the physical count and review the difference.', steps: [
    { type: 'confirm', title: 'Count what is on the shelf', text: 'The practice ledger says 10, but you physically count 8.', action: 'I counted 8' },
    { type: 'choice', title: 'Enter what you actually counted', text: 'Which number belongs in the new count field?', label: 'New total count', options: ['8', '2'], answer: '8' },
    { type: 'confirm', title: 'Review the difference', text: 'The app should show a difference of −2. Stop and recount if that does not make sense.', action: 'Save practice count' }
  ]},
  { id: 'batch', title: 'Use the batch scanner', summary: 'Review every queued line before posting.', steps: [
    { type: 'scan', title: 'Add a practice scan', text: 'Scan the synthetic item into the practice queue.', barcode: SUPPLY_TRAINING_BARCODE },
    { type: 'choice', title: 'One line needs attention', text: 'What should you do before posting the batch?', label: 'Choose an answer', options: ['Fix or remove that line', 'Post everything anyway'], answer: 'Fix or remove that line' },
    { type: 'confirm', title: 'Post only ready lines', text: 'Check each product, lot, and quantity. The real batch button records all ready lines together.', action: 'Post practice batch' }
  ]},
  { id: 'find', title: 'Find an inventory item', summary: 'Search by barcode or lot and read the current stock details.', steps: [
    { type: 'scan', title: 'Search with the practice barcode', text: 'Scan into the search field to find the matching supply.', barcode: SUPPLY_TRAINING_BARCODE },
    { type: 'choice', title: 'Read the current record', text: 'Which information matters before changing stock?', label: 'Choose an answer', options: ['Product, lot, expiration, and amount', 'Workstation name'], answer: 'Product, lot, expiration, and amount' },
    { type: 'confirm', title: 'Open the item', text: 'From the item details, you can review past activity or start a stock change.', action: 'Finish search practice' }
  ]}
]

export function InventoryPractice({ openLive }) {
  const [selectedId, setSelectedId] = useState(''); const [completed, setCompleted] = useState([])
  const selected = exercises.find(item => item.id === selectedId)
  if (selected) return <Exercise exercise={selected} onBack={() => setSelectedId('')} onComplete={() => { setCompleted(items => items.includes(selected.id) ? items : [...items, selected.id]); setSelectedId('') }} />
  return <Stack spacing={1.5}><Alert severity="info">Practice is separate from your real inventory. Nothing here is saved to the active, inactive, or history ledgers.</Alert>
    {exercises.map(exercise => <Card key={exercise.id} variant="outlined"><CardContent><Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} justifyContent="space-between" alignItems={{ sm: 'center' }}>
      <Box><Stack direction="row" spacing={1} alignItems="center"><Typography variant="h6">{exercise.title}</Typography>{completed.includes(exercise.id) && <Chip size="small" color="success" icon={<CheckCircleRounded />} label="Practiced" />}</Stack><Typography color="text.secondary">{exercise.summary}</Typography></Box>
      <Button variant={completed.includes(exercise.id) ? 'outlined' : 'contained'} onClick={() => setSelectedId(exercise.id)}>{completed.includes(exercise.id) ? 'Practice again' : 'Start practice'}</Button>
    </Stack></CardContent></Card>)}<Button sx={{ alignSelf: 'flex-start' }} onClick={() => openLive('scan')}>Open real Scan Inventory</Button>
  </Stack>
}

function Exercise({ exercise, onBack, onComplete }) {
  const [step, setStep] = useState(0); const [value, setValue] = useState(''); const [error, setError] = useState(''); const input = useRef(null)
  const current = exercise.steps[step]
  useEffect(() => { setValue(''); setError(''); if (current.type === 'scan') setTimeout(() => input.current?.focus(), 0) }, [step, current.type])
  const advance = () => {
    if (current.type === 'scan' && value.trim().toUpperCase() !== current.barcode) { setError(`That scan does not match this practice label. Try ${current.barcode}.`); return }
    if (current.type === 'choice' && value !== current.answer) { setError('That is not the safest choice for this example. Read the instruction and try again.'); return }
    if (step === exercise.steps.length - 1) onComplete(); else setStep(number => number + 1)
  }
  return <Card><CardContent sx={{ p: { xs: 2.5, sm: 4 } }}><Button onClick={onBack} sx={{ ml: -1 }}>← All practice workflows</Button><Stack direction="row" spacing={1} sx={{ mt: 2 }}><Chip color="primary" size="small" label={`Step ${step + 1} of ${exercise.steps.length}`} /><Chip size="small" label="Practice only" /></Stack>
    <Typography variant="h4" sx={{ mt: 2 }}>{exercise.title}</Typography><Typography variant="h6" sx={{ mt: 3 }}>{current.title}</Typography><Typography color="text.secondary" sx={{ my: 1 }}>{current.text}</Typography>
    {current.type === 'scan' && <Stack spacing={2}><PracticeBarcode value={current.barcode} label={current.label || 'Practice item barcode'} /><TextField inputRef={input} fullWidth label="Scan the practice barcode" value={value} placeholder={current.barcode} onChange={event => { setValue(event.target.value); setError('') }} onKeyDown={event => { if (event.key === 'Enter' || event.key === 'Tab') { event.preventDefault(); advance() } }} InputProps={{ startAdornment: <QrCodeScannerRounded color="action" sx={{ mr: 1 }} /> }} /></Stack>}
    {current.type === 'choice' && <FormControl fullWidth><InputLabel>{current.label}</InputLabel><Select label={current.label} value={value} onChange={event => { setValue(event.target.value); setError('') }}>{current.options.map(option => <MenuItem key={option} value={option}>{option}</MenuItem>)}</Select></FormControl>}
    {current.type === 'confirm' && <Alert severity="success" icon={<CheckCircleRounded />}>Synthetic item: <b>{SUPPLY_TRAINING_BARCODE}</b></Alert>}{error && <Alert severity="warning" sx={{ mt: 2 }}>{error}</Alert>}
    <Stack direction="row" justifyContent="space-between" sx={{ mt: 3 }}><Button disabled={!step} onClick={() => setStep(number => number - 1)}>Back</Button><Button variant="contained" disabled={(current.type === 'scan' || current.type === 'choice') && !value} onClick={advance}>{current.type === 'confirm' ? current.action : 'Continue'}</Button></Stack>
  </CardContent></Card>
}
