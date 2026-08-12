import React, { useEffect, useMemo, useRef, useState } from 'react'
import { Alert, Box, Button, Card, CardContent, Chip, Divider, FormControl, InputLabel, MenuItem, Select, Stack, TextField, Typography } from '@mui/material'
import CheckCircleRounded from '@mui/icons-material/CheckCircleRounded'
import QrCodeScannerRounded from '@mui/icons-material/QrCodeScannerRounded'

export const TRAINING_BARCODE = 'CTDEMO100001'

const code39 = {
  '0': 'nnnwwnwnn', '1': 'wnnwnnnnw', '2': 'nnwwnnnnw', '3': 'wnwwnnnnn', '4': 'nnnwwnnnw',
  '5': 'wnnwwnnnn', '6': 'nnwwwnnnn', '7': 'nnnwnnwnw', '8': 'wnnwnnwnn', '9': 'nnwwnnwnn',
  A: 'wnnnnwnnw', B: 'nnwnnwnnw', C: 'wnwnnwnnn', D: 'nnnnwwnnw', E: 'wnnnwwnnn',
  F: 'nnwnwwnnn', G: 'nnnnnwwnw', H: 'wnnnnwwnn', I: 'nnwnnwwnn', J: 'nnnnwwwnn',
  K: 'wnnnnnnww', L: 'nnwnnnnww', M: 'wnwnnnnwn', N: 'nnnnwnnww', O: 'wnnnwnnwn',
  P: 'nnwnwnnwn', Q: 'nnnnnnwww', R: 'wnnnnnwwn', S: 'nnwnnnwwn', T: 'nnnnwnwwn',
  '*': 'nwnnwnwnn'
}

export function TrainingBarcode({ value = TRAINING_BARCODE }) {
  const bars = useMemo(() => {
    let x = 12
    const output = []
    ;`*${value.toUpperCase()}*`.split('').forEach(character => {
      const pattern = code39[character]
      if (!pattern) return
      pattern.split('').forEach((width, index) => {
        const pixels = width === 'w' ? 4 : 2
        if (index % 2 === 0) output.push(<rect key={`${character}-${x}-${index}`} x={x} y="8" width={pixels} height="72" fill="#101820" />)
        x += pixels
      })
      x += 2
    })
    return { output, width: x + 12 }
  }, [value])
  return <Box sx={{ p: 2, bgcolor: '#fff', border: '1px solid', borderColor: 'divider', borderRadius: 2, textAlign: 'center', overflowX: 'auto' }}>
    <svg role="img" aria-label={`Training barcode ${value}`} viewBox={`0 0 ${bars.width} 96`} width={Math.max(360, bars.width)} height="120" style={{ maxWidth: '100%' }}>
      <rect width="100%" height="100%" fill="#fff" />{bars.output}
      <text x={bars.width / 2} y="93" textAnchor="middle" fontFamily="monospace" fontSize="11" fill="#101820">{value}</text>
    </svg>
  </Box>
}

const workflows = [
  { id: 'receive', title: 'Receive a package', summary: 'Choose a location and scan an arriving package.', steps: [
    { type: 'choice', title: 'Choose where the package arrived', text: 'For this practice package, choose Main Receiving.', label: 'Receiving location', options: ['Main Receiving', 'Mailroom'], answer: 'Main Receiving' },
    { type: 'scan', title: 'Scan the practice package', text: 'Use your scanner on the barcode below. You can type the number if no scanner is connected.' },
    { type: 'confirm', title: 'Check the result', text: 'The screen says “Package received” and shows the correct number. That is the confirmation you wait for during real work.', action: 'I checked the confirmation' }
  ]},
  { id: 'release', title: 'Release a package', summary: 'Choose the recipient, scan, and verify the handoff.', steps: [
    { type: 'choice', title: 'Choose the recipient first', text: 'Select Laboratory for this practice handoff.', label: 'Recipient or department', options: ['Laboratory', 'Shipping Office'], answer: 'Laboratory' },
    { type: 'scan', title: 'Scan the package being handed over', text: 'Scan the practice barcode and compare the number with the label.' },
    { type: 'confirm', title: 'Confirm the handoff', text: 'Check that the package and Laboratory are correct before handing it over.', action: 'Confirm practice handoff' }
  ]},
  { id: 'history', title: 'Find a package', summary: 'Search and read the latest package status.', steps: [
    { type: 'scan', title: 'Search by tracking number', text: 'Scan the practice barcode into the search box.' },
    { type: 'confirm', title: 'Open the matching package', text: 'The search finds one package. Select it to open the details and history.', action: 'Open practice package' },
    { type: 'choice', title: 'Read the latest status', text: 'Which status tells you the package is waiting to be collected?', label: 'Latest status', options: ['Ready for pickup', 'Released'], answer: 'Ready for pickup' }
  ]},
  { id: 'session', title: 'Check today’s work', summary: 'Compare the list with the packages in front of you.', steps: [
    { type: 'confirm', title: 'Compare the package', text: `Confirm that ${TRAINING_BARCODE} appears both on the screen and on the practice label.`, action: 'The package matches' },
    { type: 'choice', title: 'Check for warnings', text: 'What should you do if Needs Attention shows no warnings?', label: 'Choose an answer', options: ['Finish today’s work', 'Create another package record'], answer: 'Finish today’s work' },
    { type: 'confirm', title: 'Finish the practice session', text: 'In real work, finish only after every physical package matches the list.', action: 'Finish practice session' }
  ]},
  { id: 'recipients', title: 'Assign a recipient', summary: 'Assign a waiting package without releasing it.', steps: [
    { type: 'confirm', title: 'Select the waiting package', text: `Select ${TRAINING_BARCODE} from the waiting-package list.`, action: 'Select practice package' },
    { type: 'choice', title: 'Choose who it is for', text: 'Assign this package to Laboratory.', label: 'Recipient', options: ['Laboratory', 'Shipping Office'], answer: 'Laboratory' },
    { type: 'confirm', title: 'Review the assignment', text: 'Assignment records who the package is for. It does not record that the package was handed over.', action: 'Save practice assignment' }
  ]},
  { id: 'manifests', title: 'Prepare a manifest', summary: 'Review a package list before creating the document.', steps: [
    { type: 'choice', title: 'Choose the manifest type', text: 'This package has just arrived. Choose the matching manifest.', label: 'Manifest type', options: ['Inbound', 'Custody handoff'], answer: 'Inbound' },
    { type: 'confirm', title: 'Review the package list', text: `Make sure ${TRAINING_BARCODE} is on the list and the count is 1.`, action: 'The list matches' },
    { type: 'confirm', title: 'Create the practice manifest', text: 'A real manifest should only be created after its package list is correct.', action: 'Create practice manifest' }
  ]},
  { id: 'reports', title: 'Create a report', summary: 'Choose a useful period and review the preview.', steps: [
    { type: 'choice', title: 'Choose the time period', text: 'Your supervisor asked for today’s receiving activity.', label: 'Time period', options: ['Day', 'Month'], answer: 'Day' },
    { type: 'confirm', title: 'Review before creating', text: 'Check the report type, dates, and preview before saving or printing.', action: 'The preview looks right' },
    { type: 'confirm', title: 'Create the practice report', text: 'Training does not create a file or include real package information.', action: 'Create practice report' }
  ]},
  { id: 'attention', title: 'Handle a warning', summary: 'Read a warning and choose the safe next action.', steps: [
    { type: 'choice', title: 'The shared folder is unavailable', text: 'What should you do before recording another handoff?', label: 'Choose an answer', options: ['Restore the shared folder or ask for help', 'Keep scanning and ignore the warning'], answer: 'Restore the shared folder or ask for help' },
    { type: 'confirm', title: 'Read the whole message', text: 'Warnings identify the affected work and tell you whether to try again or ask for help.', action: 'I read the message' },
    { type: 'confirm', title: 'Resolve or report it', text: 'Do not treat warned work as complete. Resolve it or report it before ending your shift.', action: 'Finish warning practice' }
  ]}
]

export function WorkflowWalkthroughs({ onOpenLive }) {
  const [selectedId, setSelectedId] = useState('')
  const [completed, setCompleted] = useState([])
  const selected = workflows.find(item => item.id === selectedId)
  if (selected) return <Exercise workflow={selected} onBack={() => setSelectedId('')} onComplete={() => { setCompleted(current => current.includes(selected.id) ? current : [...current, selected.id]); setSelectedId('') }} />
  return <>
    <Alert severity="info" sx={{ mb: 2 }}>Practice is completely separate from your real package records. Nothing you do here is saved to the shared folder.</Alert>
    <Stack spacing={1.5}>{workflows.map(workflow => <Card key={workflow.id} variant="outlined"><CardContent>
      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} justifyContent="space-between" alignItems={{ sm: 'center' }}>
        <Box><Stack direction="row" spacing={1} alignItems="center"><Typography variant="h6">{workflow.title}</Typography>{completed.includes(workflow.id) && <Chip color="success" size="small" icon={<CheckCircleRounded />} label="Practiced" />}</Stack><Typography color="text.secondary" sx={{ mt: .5 }}>{workflow.summary}</Typography></Box>
        <Button variant={completed.includes(workflow.id) ? 'outlined' : 'contained'} onClick={() => setSelectedId(workflow.id)}>{completed.includes(workflow.id) ? 'Practice again' : 'Start practice'}</Button>
      </Stack>
    </CardContent></Card>)}</Stack>
    <Divider sx={{ my: 3 }} /><Typography variant="body2" color="text.secondary">Ready to work with real packages?</Typography><Button sx={{ mt: 1 }} onClick={() => onOpenLive('receive')}>Open Receive Packages</Button>
  </>
}

function Exercise({ workflow, onBack, onComplete }) {
  const [step, setStep] = useState(0)
  const [value, setValue] = useState('')
  const [error, setError] = useState('')
  const input = useRef(null)
  const current = workflow.steps[step]
  useEffect(() => { setValue(''); setError(''); if (current.type === 'scan') setTimeout(() => input.current?.focus(), 0) }, [step, current.type])
  const advance = () => {
    if (current.type === 'scan' && value.trim().toUpperCase() !== TRAINING_BARCODE) { setError(`That scan does not match the practice package. Try ${TRAINING_BARCODE}.`); return }
    if (current.type === 'choice' && value !== current.answer) { setError('That is not the safest choice for this practice example. Read the instruction and try again.'); return }
    if (step === workflow.steps.length - 1) onComplete()
    else setStep(number => number + 1)
  }
  return <Card><CardContent sx={{ p: { xs: 2.5, sm: 4 } }}>
    <Button onClick={onBack} sx={{ mb: 1, ml: -1 }}>← All walkthroughs</Button>
    <Stack direction="row" spacing={1} alignItems="center"><Chip size="small" color="primary" label={`Step ${step + 1} of ${workflow.steps.length}`} /><Typography variant="overline" color="text.secondary">Practice only</Typography></Stack>
    <Typography variant="h4" sx={{ mt: 2 }}>{workflow.title}</Typography><Typography variant="h6" sx={{ mt: 3 }}>{current.title}</Typography><Typography color="text.secondary" sx={{ mt: 1, mb: 2 }}>{current.text}</Typography>
    {current.type === 'scan' && <Stack spacing={2}><TrainingBarcode /><TextField inputRef={input} fullWidth value={value} onChange={event => { setValue(event.target.value); setError('') }} onKeyDown={event => { if (event.key === 'Enter') { event.preventDefault(); advance() } }} label="Scan the practice barcode" placeholder={TRAINING_BARCODE} InputProps={{ startAdornment: <QrCodeScannerRounded color="action" sx={{ mr: 1 }} /> }} /></Stack>}
    {current.type === 'choice' && <FormControl fullWidth><InputLabel>{current.label}</InputLabel><Select value={value} label={current.label} onChange={event => { setValue(event.target.value); setError('') }}>{current.options.map(option => <MenuItem key={option} value={option}>{option}</MenuItem>)}</Select></FormControl>}
    {current.type === 'confirm' && <Alert severity="success" icon={<CheckCircleRounded />}>Practice package: <strong>{TRAINING_BARCODE}</strong></Alert>}
    {error && <Alert severity="warning" sx={{ mt: 2 }}>{error}</Alert>}
    <Stack direction="row" justifyContent="space-between" sx={{ mt: 3 }}><Button disabled={step === 0} onClick={() => setStep(number => number - 1)}>Back</Button><Button variant="contained" disabled={(current.type === 'scan' || current.type === 'choice') && !value} onClick={advance}>{current.type === 'confirm' ? current.action : step === workflow.steps.length - 1 ? 'Finish' : 'Continue'}</Button></Stack>
  </CardContent></Card>
}
