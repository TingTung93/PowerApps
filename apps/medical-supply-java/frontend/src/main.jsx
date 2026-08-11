import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { createRoot } from 'react-dom/client'
import {
  Alert, AppBar, Box, Button, Card, CardContent, Checkbox, Chip, CssBaseline, Dialog, DialogActions,
  DialogContent, DialogTitle, Divider, Drawer,
  IconButton,
  FormControl, FormControlLabel, InputLabel, List, ListItemButton, ListItemIcon, ListItemText,
  InputAdornment, LinearProgress, MenuItem, Select, Snackbar, Stack, Tooltip,
  Switch, Table, TableBody, TableCell, TableHead, TablePagination, TableRow,
  TextField, ThemeProvider, Toolbar, Typography, useMediaQuery
} from '@mui/material'
import DashboardRounded from '@mui/icons-material/DashboardRounded'
import QrCodeScannerRounded from '@mui/icons-material/QrCodeScannerRounded'
import Inventory2Rounded from '@mui/icons-material/Inventory2Rounded'
import AppRegistrationRounded from '@mui/icons-material/AppRegistrationRounded'
import QrCode2Rounded from '@mui/icons-material/QrCode2Rounded'
import TroubleshootRounded from '@mui/icons-material/TroubleshootRounded'
import AssessmentRounded from '@mui/icons-material/AssessmentRounded'
import FactCheckRounded from '@mui/icons-material/FactCheckRounded'
import SettingsRounded from '@mui/icons-material/SettingsRounded'
import HelpOutlineRounded from '@mui/icons-material/HelpOutlineRounded'
import AccountCircleRounded from '@mui/icons-material/AccountCircleRounded'
import SearchRounded from '@mui/icons-material/SearchRounded'
import FolderRounded from '@mui/icons-material/FolderRounded'
import DownloadRounded from '@mui/icons-material/DownloadRounded'
import PlaylistAddCheckRounded from '@mui/icons-material/PlaylistAddCheckRounded'
import RestoreRounded from '@mui/icons-material/RestoreRounded'
import MenuRounded from '@mui/icons-material/MenuRounded'
import OutputRounded from '@mui/icons-material/OutputRounded'
import '@fontsource/roboto/400.css'
import '@fontsource/roboto/500.css'
import '@fontsource/roboto/700.css'
import QRCode from 'qrcode'
import { api } from './api'
import { theme } from './theme'

const DRAWER = 240
const WALKTHROUGH_SLIDES = [
  ['Receive and issue safely', 'Use Receive Stock for GS1 labels and Pick / Issue for exact-lot removals. Keep the scan field focused and verify the persistent result banner before moving supplies.'],
  ['Count and manage inventory', 'Inventory Count reconciles physical stock. Inventory, Archive, and Management provide lot history, expiry status, PAR levels, and reorder guidance.'],
  ['Protect the audit trail', 'Your detected Windows account and registered operator name identify every action. Never share a Windows login, and resolve Diagnostics warnings before relying on totals or reports.']
]

class AppErrorBoundary extends React.Component {
  constructor(props) { super(props); this.state = { error: null } }
  static getDerivedStateFromError(error) { return { error } }
  render() {
    if (!this.state.error) return this.props.children
    return <Box sx={{ p: 4 }}><Alert severity="error">
      The application screen failed: {this.state.error.message}. Refresh and check item history before retrying any operation.
    </Alert><Button sx={{ mt: 2 }} variant="contained" onClick={() => window.location.reload()}>Reload application</Button></Box>
  }
}
const NAV_GROUPS = [
  ['Daily work', [
    ['dashboard', 'Home', <DashboardRounded />], ['scan', 'Receive stock', <QrCodeScannerRounded />],
    ['issue', 'Pick / issue', <OutputRounded />], ['batch', 'Batch scanner', <PlaylistAddCheckRounded />]
  ]],
  ['Inventory', [
    ['inventory', 'Find inventory', <Inventory2Rounded />], ['count', 'Inventory count', <FactCheckRounded />],
    ['archive', 'Archive', <RestoreRounded />], ['labels', 'Paper count ledger', <QrCode2Rounded />]
  ]],
  ['Management', [
    ['management', 'Reports & planning', <AssessmentRounded />], ['registration', 'Product registration', <AppRegistrationRounded />],
    ['integration', 'Integration status', <TroubleshootRounded />], ['session', 'End shift', <FactCheckRounded />]
  ]],
  ['Setup & support', [
    ['help', 'Help & walkthrough', <HelpOutlineRounded />], ['settings', 'Settings', <SettingsRounded />],
    ['diagnostics', 'Diagnostics', <TroubleshootRounded />]
  ]]
]

function expiryColor(iso) {
  if (!iso) return 'default'
  const days = (new Date(iso) - new Date()) / 86400000
  if (days < 0) return 'error'
  if (days <= 7) return 'error'
  if (days <= 30) return 'warning'
  return 'default'
}

function App() {
  const compact = useMediaQuery(theme.breakpoints.down('md'))
  const [drawerOpen, setDrawerOpen] = useState(false)
  const [view, setView] = useState('dashboard')
  const [state, setState] = useState(null)
  const [notices, setNotices] = useState([])
  const notify = useCallback((message, severity = 'info') => {
    if (message) setNotices(current => [...current, { id: Date.now() + Math.random(), message, severity }])
  }, [])
  const [busy, setBusy] = useState(false)
  const [searchOpen, setSearchOpen] = useState(false)
  const busyRef = useRef(false)

  const navigate = useCallback(next => {
    if (next === view) return
    if (window.__medsupplyDirty && !window.confirm('Leave this screen? Unsubmitted work will be kept where possible, but may not be posted.')) return
    setView(next)
  }, [view])

  const refresh = useCallback(async () => {
    try { setState(await api.state()) } catch (e) { notify(e.message, 'error') }
  }, [notify])

  useEffect(() => {
    refresh()
    const id = setInterval(refresh, 15000)
    return () => clearInterval(id)
  }, [refresh])

  const run = useCallback(async (fn, ok) => {
    if (busyRef.current) return false
    busyRef.current = true; setBusy(true)
    try {
      const result = await fn()
      if (result?.queued) notify(result.message, 'warning')
      else if (ok || result?.message) notify(ok || result.message, 'success')
      await refresh(); return true
    }
    catch (e) { notify(e.message, 'error'); return false }
    finally { busyRef.current = false; setBusy(false) }
  }, [refresh, notify])

  if (state?.configured && (!state.identityRegistered || !state.walkthroughComplete))
    return <ThemeProvider theme={theme}><CssBaseline /><FirstRunOnboarding app="Medical Supply" state={state} refresh={refresh}
      slides={WALKTHROUGH_SLIDES} /></ThemeProvider>

  return (
    <ThemeProvider theme={theme}>
      <CssBaseline />
      <style>{`@media print {
        .app-chrome { display: none !important; }
        .ledger-screen-only { display: none !important; }
        .ledger-print { display: block !important; }
        body { background: white !important; }
        @page { size: landscape; margin: 0.4in; }
      }`}</style>
      <AppBar className="app-chrome" position="fixed" elevation={0}
        sx={{ zIndex: t => t.zIndex.drawer + 1 }}>
        <Toolbar sx={{ gap: 2 }}>
          {compact && <IconButton color="inherit" aria-label="Open navigation" onClick={() => setDrawerOpen(true)}><MenuRounded /></IconButton>}
          <Box sx={{ flexGrow: 1 }}>
            <Typography variant="h6" fontWeight={700}>Medical Supply Tracking</Typography>
            <Typography variant="caption" sx={{ opacity: .82 }}>
              Inventory operations and supply readiness
            </Typography>
          </Box>
          {state?.configured && <Tooltip title="Search all inventory"><IconButton color="inherit"
            aria-label="Search inventory" onClick={() => setSearchOpen(true)}><SearchRounded /></IconButton></Tooltip>}
          {state?.configured && <Stack direction="row" spacing={1} alignItems="center">
            <Chip icon={<AccountCircleRounded />} label={state.actorDisplayName || state.actor} size="small"
              title={`Windows account: ${state.actor}`} sx={{ bgcolor: 'rgba(255,255,255,.16)', color: 'inherit' }} />
            {!compact && <Chip label="Shared store connected" color="success" size="small" />}
          </Stack>}
        </Toolbar>
      </AppBar>
      <Drawer className="app-chrome" variant={compact ? 'temporary' : 'permanent'} open={!compact || drawerOpen}
        onClose={() => setDrawerOpen(false)} sx={{ width: DRAWER, '& .MuiDrawer-paper': {
        width: DRAWER, borderRightColor: 'divider', backgroundImage: 'none'
      } }}>
        <Toolbar />
        <List sx={{ px: 1, pt: 1 }}>
          {NAV_GROUPS.map(([group, items]) => <React.Fragment key={group}>
          <Typography variant="overline" color="text.secondary" sx={{ px: 1.5, pt: 1.5, display: 'block' }}>{group}</Typography>
          {items.map(([key, label, icon]) => (
            <ListItemButton key={key} selected={view === key} onClick={() => { navigate(key); if (compact) setDrawerOpen(false) }}
              sx={{ borderRadius: 1.5, mb: .5 }}>
              <ListItemIcon>{icon}</ListItemIcon>
              <ListItemText primary={label} />
            </ListItemButton>
          ))}</React.Fragment>)}
        </List>
        <Box sx={{ mt: 'auto', p: 2 }}>
          <Divider sx={{ mb: 2 }} />
          <Typography variant="caption" color="text.secondary" display="block">Current folder</Typography>
          <Typography variant="caption" title={state?.sharedRoot || ''} noWrap display="block">
            {state?.sharedRoot || 'Not configured'}
          </Typography>
        </Box>
      </Drawer>
      <Box component="main" aria-busy={busy} sx={{ ml: compact ? 0 : `${DRAWER}px`, p: { xs: 2, md: 3 }, mt: 8,
        minHeight: '100vh', '@media print': { ml: 0, p: 0, mt: 0 } }}>
        <Box component="fieldset" disabled={busy} sx={{ maxWidth: 1440, mx: 'auto', border: 0, p: 0, m: 0, minWidth: 0 }}>
        {state?.configured && !state.trailComplete && <Alert severity="error" sx={{ mb: 2 }}>
          Audit trail may be incomplete: {state.unreadableEventCount || 0} load errors and {state.pendingCount || 0} pending events.
          Reports are blocked until this is resolved. See Diagnostics.
        </Alert>}
        {state?.demoMode && <Alert severity="warning" variant="filled" sx={{ mb: 2 }}>DEMONSTRATION MODE — disposable local data; no production events or integration files are used.</Alert>}
        {!state ? <Typography>Loading…</Typography>
          : !state.configured && !['diagnostics', 'settings'].includes(view)
          ? <FolderPrompt run={run} />
          : {
              dashboard: <Dashboard state={state} run={run} setView={navigate} />,
              scan: <Scan state={state} run={run} refresh={refresh} setToast={notify} />,
              issue: <Issue state={state} refresh={refresh} setToast={notify} />,
              batch: <BatchScanner state={state} refresh={refresh} setToast={notify} setView={navigate} />,
              inventory: <Inventory state={state} run={run} />,
              archive: <Archive state={state} run={run} />,
              count: <Count state={state} run={run} />,
              management: <Management state={state} run={run} setView={navigate} />,
              registration: <Registration state={state} run={run} />,
              labels: <Labels state={state} />,
              settings: <Settings state={state} run={run} />,
              integration: <IntegrationAdmin state={state} run={run} />,
              session: <SessionReconciliation state={state} />,
              diagnostics: <Diagnostics state={state} run={run} />,
              help: <HelpCenter state={state} setView={navigate} />
            }[view]}
        </Box>
      </Box>
      <Snackbar open={notices.length > 0} autoHideDuration={5000}
        onClose={() => setNotices(current => current.slice(1))}>
        <Alert severity={notices[0]?.severity || 'info'} variant="filled"
          onClose={() => setNotices(current => current.slice(1))}>{notices[0]?.message || ''}</Alert>
      </Snackbar>
      {busy && <><Box className="app-chrome" aria-hidden="true" sx={{ position: 'fixed', inset: 0,
        bgcolor: 'rgba(255,255,255,.15)', cursor: 'wait', zIndex: 1400 }} />
        <Box className="app-chrome" role="status" aria-live="polite" sx={{ position: 'fixed', right: 20, bottom: 20,
          bgcolor: 'background.paper', boxShadow: 3, borderRadius: 2, px: 2, py: 1, zIndex: 1500 }}>Working…</Box></>}
      <GlobalInventorySearch open={searchOpen} onClose={() => setSearchOpen(false)} state={state} navigate={navigate} />
    </ThemeProvider>
  )
}

function FirstRunOnboarding({ app, state, refresh, slides }) {
  const [registered, setRegistered] = useState(state.identityRegistered)
  const [name, setName] = useState(state.actorDisplayName || '')
  const [step, setStep] = useState(0)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [accountConfirmed, setAccountConfirmed] = useState(false)
  const register = async () => {
    setBusy(true); setError('')
    try { await api.registerIdentity({ displayName: name }); setRegistered(true) }
    catch (e) { setError(e.message) } finally { setBusy(false) }
  }
  const finish = async () => {
    setBusy(true); setError('')
    try { await api.completeOnboarding({ skipped: step < slides.length - 1 ? 'true' : 'false' }); await refresh() }
    catch (e) { setError(e.message) } finally { setBusy(false) }
  }
  return <Box sx={{ minHeight: '100vh', bgcolor: 'background.default', display: 'grid', placeItems: 'center', p: 2 }}>
    <Card sx={{ width: '100%', maxWidth: 680 }}><CardContent sx={{ p: { xs: 3, sm: 5 } }}>
      <Typography variant="overline" color="primary">First-time setup</Typography><Typography variant="h4" gutterBottom>Welcome to {app}</Typography>
      {!registered ? <Stack spacing={2}>
        <Alert severity="info">Windows account <b>{state.actor}</b> was detected from this signed-in Windows session. Enter the name coworkers should see in audit records. The association is stored in the shared user ledger and is unique to this Windows account.</Alert>
        <Box sx={{ p: 2, bgcolor: 'action.hover', borderRadius: 1 }}>
          <Typography variant="caption" color="text.secondary">Shared data location</Typography>
          <Typography variant="body2" sx={{ overflowWrap: 'anywhere' }}>{state.sharedRoot}</Typography>
        </Box>
        <TextField autoFocus required label="Your name" value={name} inputProps={{ maxLength: 120 }} onChange={e => setName(e.target.value)}
          helperText="Example: Jordan Smith. The Windows account remains the durable audit identity." />
        <FormControlLabel control={<Checkbox checked={accountConfirmed} onChange={e => setAccountConfirmed(e.target.checked)} />}
          label="I confirm this is my Windows account and I will not share this login." />
        {error && <Alert severity="error">{error}</Alert>}
        <Button size="large" variant="contained" disabled={busy || name.trim().length < 2 || !accountConfirmed} onClick={register}>Save name and continue</Button>
      </Stack> : <Stack spacing={3}>
        <Box><LinearProgress variant="determinate" value={((step + 1) / slides.length) * 100} sx={{ mb: 2 }} />
          <Chip label={`Step ${step + 1} of ${slides.length}`} size="small" color="primary" /><Typography variant="h5" sx={{ mt: 2 }}>{slides[step][0]}</Typography>
          <Typography color="text.secondary" sx={{ mt: 1, fontSize: '1.05rem' }}>{slides[step][1]}</Typography></Box>
        {step === slides.length - 1 && <Alert severity="success">
          Ready to start as <b>{name}</b> ({state.actor}) using <span style={{ overflowWrap: 'anywhere' }}>{state.sharedRoot}</span>.
        </Alert>}
        {error && <Alert severity="error">{error}</Alert>}
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} justifyContent="space-between">
          <Button disabled={busy} onClick={finish}>Skip walkthrough</Button><Stack direction="row" spacing={1}>
            {step > 0 && <Button disabled={busy} onClick={() => setStep(step - 1)}>Back</Button>}
            {step < slides.length - 1 ? <Button variant="contained" onClick={() => setStep(step + 1)}>Next</Button>
              : <Button variant="contained" disabled={busy} onClick={finish}>Start using {app}</Button>}
          </Stack>
        </Stack>
      </Stack>}
    </CardContent></Card>
  </Box>
}

function WalkthroughDialog({ open, onClose }) {
  const [step, setStep] = useState(0)
  useEffect(() => { if (open) setStep(0) }, [open])
  return <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm" aria-labelledby="walkthrough-title">
    <DialogTitle id="walkthrough-title">Medical Supply walkthrough</DialogTitle>
    <DialogContent>
      <LinearProgress variant="determinate" value={((step + 1) / WALKTHROUGH_SLIDES.length) * 100} sx={{ mb: 2 }} />
      <Chip label={`Step ${step + 1} of ${WALKTHROUGH_SLIDES.length}`} size="small" color="primary" />
      <Typography variant="h5" sx={{ mt: 2 }}>{WALKTHROUGH_SLIDES[step][0]}</Typography>
      <Typography color="text.secondary" sx={{ mt: 1 }}>{WALKTHROUGH_SLIDES[step][1]}</Typography>
    </DialogContent>
    <DialogActions>
      <Button onClick={onClose}>Close</Button>
      {step > 0 && <Button onClick={() => setStep(step - 1)}>Back</Button>}
      {step < WALKTHROUGH_SLIDES.length - 1
        ? <Button variant="contained" onClick={() => setStep(step + 1)}>Next</Button>
        : <Button variant="contained" onClick={onClose}>Done</Button>}
    </DialogActions>
  </Dialog>
}

function GlobalInventorySearch({ open, onClose, state, navigate }) {
  const [query, setQuery] = useState('')
  useEffect(() => { if (open) setQuery('') }, [open])
  const normalized = query.trim().toLowerCase()
  const results = normalized.length < 2 ? [] : (state?.stock || []).filter(row =>
    `${row.name} ${row.gtin} ${row.lot} ${row.manufacturer} ${row.category}`.toLowerCase().includes(normalized)).slice(0, 12)
  const go = (target, row) => {
    if (row) sessionStorage.setItem('medsupply.inventorySearch', row.gtin || row.name || '')
    if (target === 'issue' && row) sessionStorage.setItem('medsupply.issueItemKey', row.itemKey)
    onClose(); navigate(target)
  }
  return <Dialog open={open} onClose={onClose} fullWidth maxWidth="md" aria-labelledby="global-search-title">
    <DialogTitle id="global-search-title">Find inventory</DialogTitle><DialogContent dividers>
      <TextField autoFocus fullWidth label="Product, GTIN, lot, manufacturer, or category" value={query}
        onChange={e => setQuery(e.target.value)} InputProps={{ startAdornment: <InputAdornment position="start"><SearchRounded /></InputAdornment> }} />
      {normalized.length < 2 ? <EmptyState>Enter at least two characters to search all inventory.</EmptyState>
        : !results.length ? <EmptyState>No inventory matches “{query}”. Check the identifier or register a new product.</EmptyState>
        : <List>{results.map(row => <ListItemButton key={row.itemKey} divider>
          <ListItemText primary={row.name || 'Unregistered product'}
            secondary={`GTIN ${row.gtin} · Lot ${row.lot || '—'} · ${row.quantity} on hand${row.active ? '' : ' · archived'}`} />
          <Stack direction="row" spacing={1}>
            <Button size="small" onClick={() => go('inventory', row)}>View</Button>
            {row.active && row.quantity > 0 && <Button size="small" variant="outlined" onClick={() => go('issue', row)}>Issue</Button>}
          </Stack>
        </ListItemButton>)}</List>}
    </DialogContent><DialogActions><Button onClick={onClose}>Close</Button>
      <Button onClick={() => go('registration')}>Register new product</Button></DialogActions>
  </Dialog>
}

function HelpCenter({ state, setView }) {
  const [walkthroughOpen, setWalkthroughOpen] = useState(false)
  const topics = [
    ['Receive stock', 'Scan a GS1 label, confirm product, lot, expiry, quantity, and location, then wait for the accepted result.', 'scan'],
    ['Pick / issue', 'Select the exact lot and quantity. Stop on expired, recalled, quarantined, or insufficient-stock warnings.', 'issue'],
    ['Count inventory', 'Use Inventory Count for physical reconciliation. Record discrepancies through the app; never edit ledger files.', 'count'],
    ['Troubleshoot', 'If totals or reports look wrong, stop affected work and review pending or unreadable records in Diagnostics.', 'diagnostics']
  ]
  return <Stack spacing={3}>
    <Box>
      <Typography variant="h4" gutterBottom>Help & walkthrough</Typography>
      <Typography color="text.secondary">Quick guidance is available here without leaving the application.</Typography>
    </Box>
    <Alert severity="info" icon={<AccountCircleRounded />}>
      Signed in as <b>{state.actorDisplayName}</b> ({state.actor}). Actions are attributed to this Windows account.
      If this is not you, close the app and sign in to Windows with your own account.
    </Alert>
    <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
      <Button variant="contained" startIcon={<HelpOutlineRounded />} onClick={() => setWalkthroughOpen(true)}>Replay walkthrough</Button>
      <Button variant="outlined" onClick={() => window.open('END-USER-GUIDE.html', '_blank', 'noopener')}>Open full user guide</Button>
      <Button variant="outlined" onClick={() => window.open('QUICK-REFERENCE.html', '_blank', 'noopener')}>Print quick reference</Button>
    </Stack>
    <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' }, gap: 2 }}>
      {topics.map(([title, text, target]) => <Card key={title} variant="outlined"><CardContent>
        <Typography variant="h6" gutterBottom>{title}</Typography>
        <Typography color="text.secondary" sx={{ mb: 2 }}>{text}</Typography>
        <Button onClick={() => setView(target)}>Go to {title}</Button>
      </CardContent></Card>)}
    </Box>
    <Alert severity="warning"><b>A scanner beep is not proof of a transaction.</b> Always confirm the application result before moving or issuing stock. Local policy, product labeling, and clinical judgment remain controlling.</Alert>
    <WalkthroughDialog open={walkthroughOpen} onClose={() => setWalkthroughOpen(false)} />
  </Stack>
}

function useUnsavedGuard(dirty) {
  useEffect(() => {
    window.__medsupplyDirty = !!dirty
    const warn = event => { if (dirty) { event.preventDefault(); event.returnValue = '' } }
    window.addEventListener('beforeunload', warn)
    return () => { window.removeEventListener('beforeunload', warn); window.__medsupplyDirty = false }
  }, [dirty])
}

function usePagedRows(rows, defaultSize = 50) {
  const [page, setPage] = useState(0)
  const [pageSize, setPageSize] = useState(defaultSize)
  useEffect(() => {
    if (page * pageSize >= rows.length) setPage(0)
  }, [rows.length, page, pageSize])
  return {
    pageRows: rows.slice(page * pageSize, page * pageSize + pageSize),
    pager: <TablePagination component="div" count={rows.length} page={page}
      onPageChange={(_, value) => setPage(value)} rowsPerPage={pageSize}
      onRowsPerPageChange={event => { setPageSize(Number(event.target.value)); setPage(0) }}
      rowsPerPageOptions={[25, 50, 100]} />
  }
}

function FolderPrompt({ run }) {
  const chooseFolder = () => run(async () => {
    const result = await api.chooseFolder()
    if (result.cancelled) throw new Error('Folder selection cancelled')
  }, 'Folder set')
  return (
    <Card><CardContent>
      <Typography variant="h6" gutterBottom>Synchronized folder</Typography>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
        Choose the local OneDrive-synchronized folder used by your team.
      </Typography>
      <Button variant="contained" onClick={chooseFolder}>Choose folder…</Button>
    </CardContent></Card>
  )
}

const CONTEXT_HELP = {
  'Operations dashboard': ['Start with a daily-work button. Review Attention before ending the shift.', 'Counts and warnings refresh from the shared event ledger every 15 seconds.'],
  'Receive stock': ['Scan one label at a time and verify product, lot, expiry, and quantity.', 'Wait for the green RECEIVED result; the scanner beep alone does not mean inventory changed.'],
  'Pick / issue': ['Scan the exact lot being removed and verify expiry and available quantity.', 'A red NOT ISSUED result means nothing was removed. Keep the item in place and resolve the message.'],
  'Batch scanner': ['Release scanner memory into the capture box, review every line, then post once.', 'Registration and error lines remain in the queue so successful lines do not need rescanning.'],
  'Inventory': ['Search by product, GTIN, or lot. Select a row to inspect its complete lot history.', 'Archive preserves history; it does not delete the original stock events.'],
  'Inventory count': ['Enter the physical quantity—not the difference—in bulk count fields.', 'Review every highlighted variance before posting adjustments.'],
  'Product registration': ['Copy identity details from the physical label and verify GUDID suggestions.', 'GTINs retain leading zeroes and should never be entered as numbers.'],
  'Diagnostics': ['Use this screen when totals, exports, or synchronization appear wrong.', 'Stop affected stock work if the audit trail is incomplete or events remain pending.']
}

function PageHeader({ title, description, actions }) {
  const [helpOpen, setHelpOpen] = useState(false)
  const help = CONTEXT_HELP[title] || ['Use the controls on this screen according to your local SOP.', 'Open Help & walkthrough for the complete workflow guide.']
  return (
    <>
    <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between"
      alignItems={{ sm: 'center' }} spacing={2} sx={{ mb: 3 }}>
      <Box>
        <Typography variant="h5">{title}</Typography>
        <Typography variant="body2" color="text.secondary">{description}</Typography>
      </Box>
      <Stack direction="row" spacing={1}>{actions}<Button size="small" startIcon={<HelpOutlineRounded />}
        onClick={() => setHelpOpen(true)}>Help</Button></Stack>
    </Stack>
    <Dialog open={helpOpen} onClose={() => setHelpOpen(false)} fullWidth maxWidth="sm">
      <DialogTitle>{title} help</DialogTitle><DialogContent dividers><Stack spacing={2}>
        {help.map(item => <Alert key={item} severity="info">{item}</Alert>)}
        <Typography variant="body2" color="text.secondary">Local procedures, product labeling, and clinical judgment remain controlling.</Typography>
      </Stack></DialogContent><DialogActions><Button onClick={() => setHelpOpen(false)}>Close</Button></DialogActions>
    </Dialog></>
  )
}

function EmptyState({ children }) {
  return <Box role="status" sx={{ py: 5, px: 2, textAlign: 'center', color: 'text.secondary' }}>
    <Inventory2Rounded sx={{ fontSize: 38, opacity: .35, mb: 1 }} /><Typography>{children}</Typography></Box>
}

function Dashboard({ state, run, setView }) {
  const d = state.dashboard || {}
  const tiles = [
    ['Active SKUs', d.distinctSkus, 'primary.main'],
    ['On-hand value', `$${(d.onHandValue || 0).toFixed(2)}`, 'secondary.main'],
    ['Total units', d.totalUnits, 'text.primary'],
    ['Expired', d.expired, 'error.main'],
    ['Expiring in 30 days', d.expiring30, 'warning.main'],
    ['Out of stock', d.outOfStock, 'error.main']
  ]
  const reorder = (state.reorder || []).filter(r => r.needsReorder)
  return (
    <Stack spacing={2}>
      <PageHeader title="Operations dashboard"
        description="A live view of inventory health, readiness, and action items."
        actions={<Button startIcon={<DownloadRounded />} variant="outlined"
          onClick={() => run(() => api.report(), 'Management report exported')}>Export report</Button>} />
      <Card variant="outlined"><CardContent>
        <Typography variant="h6" gutterBottom>What do you need to do?</Typography>
        <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr 1fr', md: 'repeat(4, 1fr)' }, gap: 1.5 }}>
          <Button size="large" variant="contained" startIcon={<QrCodeScannerRounded />} onClick={() => setView('scan')}>Receive</Button>
          <Button size="large" variant="contained" startIcon={<OutputRounded />} onClick={() => setView('issue')}>Pick / issue</Button>
          <Button size="large" variant="outlined" startIcon={<FactCheckRounded />} onClick={() => setView('count')}>Count</Button>
          <Button size="large" variant="outlined" startIcon={<SearchRounded />} onClick={() => setView('inventory')}>Find an item</Button>
        </Box>
      </CardContent></Card>
      <Card variant="outlined"><CardContent>
        <Typography variant="h6" gutterBottom>Attention</Typography>
        <Stack spacing={1}>
          {!state.trailComplete && <Alert severity="error">Audit trail incomplete. Stop affected work and open Diagnostics.</Alert>}
          {(state.pendingCount || 0) > 0 && <Alert severity="warning">{state.pendingCount} event(s) are waiting to synchronize.</Alert>}
          {!state.inventoryLedgerReady && <Alert severity="warning">Dataverse inventory export needs attention. Open Diagnostics.</Alert>}
          {state.trailComplete && !(state.pendingCount || 0) && state.inventoryLedgerReady &&
            <Alert severity="success">No synchronization or audit issues require action.</Alert>}
        </Stack>
      </CardContent></Card>
      <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 2 }}>
        {tiles.map(([label, value, color]) => (
          <Card key={label} sx={{ minWidth: 175, flex: '1 1 175px' }}><CardContent>
            <Typography variant="h4" color={color}>{value ?? 0}</Typography>
            <Typography variant="body2" color="text.secondary">{label}</Typography>
          </CardContent></Card>
        ))}
      </Box>
      {(d.expired > 0 || d.expiring7 > 0) &&
        <Alert severity="warning">Review {d.expired || 0} expired and {d.expiring7 || 0} near-expiry stock lines.</Alert>}
      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', lg: '2fr 1fr' }, gap: 2 }}>
      <Card><CardContent sx={{ p: 0 }}>
        <Box sx={{ px: 2.5, py: 2 }}>
          <Typography variant="h6">Priority replenishment</Typography>
          <Typography variant="body2" color="text.secondary">Items currently below PAR or calculated reorder point.</Typography>
        </Box>
        <Table size="small">
          <TableHead><TableRow><TableCell>Product</TableCell><TableCell>On hand</TableCell>
            <TableCell>Target</TableCell><TableCell>Order</TableCell><TableCell>Est. cost</TableCell></TableRow></TableHead>
          <TableBody>
            {reorder.slice(0, 10).map(r => (
              <TableRow key={r.gtin}><TableCell>{r.name || r.gtin}</TableCell><TableCell>{r.onHand}</TableCell>
                <TableCell>{r.parProvided ? r.par : r.suggestedPar}</TableCell><TableCell>{r.suggestedOrderQty}</TableCell>
                <TableCell>{(r.estimatedCost || 0).toFixed(2)}</TableCell></TableRow>
            ))}
          </TableBody>
        </Table>
        {!reorder.length && <EmptyState>No replenishment actions right now.</EmptyState>}
      </CardContent></Card>
      <Card><CardContent>
        <Typography variant="h6" gutterBottom>Quick actions</Typography>
        <Stack spacing={1}>
          <Button variant="contained" onClick={() => setView('scan')}>Receive stock</Button>
          <Button variant="outlined" onClick={() => setView('count')}>Start inventory count</Button>
          <Button variant="outlined" onClick={() => setView('registration')}>Register product</Button>
          <Button variant="text" onClick={() => setView('management')}>Open management workspace</Button>
        </Stack>
        <Divider sx={{ my: 2 }} />
        <Typography variant="caption" color="text.secondary">Activity in last 7 days</Typography>
        <Typography variant="h5">{d.activeEventsLast7 || 0}</Typography>
      </CardContent></Card>
      </Box>
    </Stack>
  )
}

function Scan({ state, refresh, setToast }) {
  const scanner = state.settings || {}
  const [mode, setMode] = useState(() => sessionStorage.getItem('medsupply.receiveMode') || 'rapid')
  const [separate, setSeparate] = useState(false)
  const [smartStacked, setSmartStacked] = useState(true)
  const [capture, setCapture] = useState('')
  const [primary, setPrimary] = useState('')
  const [combined, setCombined] = useState('')
  const [qty, setQty] = useState(String(scanner.scannerDefaultQuantity || 1))
  const [preview, setPreview] = useState(null)
  const [metadata, setMetadata] = useState({ name: '', manufacturer: '', category: '' })
  const [status, setStatus] = useState({ severity: 'info', text: 'Ready to scan' })
  const [busy, setBusy] = useState(false)
  const [recent, setRecent] = useState(() => {
    try { return JSON.parse(sessionStorage.getItem('medsupply.recentReceipts') || '[]') } catch { return [] }
  })
  const scannerRef = useRef(null)
  useUnsavedGuard(!!capture.trim() || !!primary || !!preview)

  useEffect(() => { sessionStorage.setItem('medsupply.receiveMode', mode) }, [mode])
  useEffect(() => { sessionStorage.setItem('medsupply.recentReceipts', JSON.stringify(recent)) }, [recent])
  const focusScanner = () => window.setTimeout(() => scannerRef.current?.focus(), 0)
  const tone = success => {
    if (!scanner.scannerSound) return
    try {
      const context = new (window.AudioContext || window.webkitAudioContext)()
      const oscillator = context.createOscillator(); oscillator.connect(context.destination)
      oscillator.frequency.value = success ? 880 : 220; oscillator.start(); oscillator.stop(context.currentTime + .12)
    } catch { /* browser audio is best effort */ }
  }
  const reset = () => {
    api.assembleUdi({ sessionKey: 'receive', cancel: 'true' }).catch(() => {})
    setCapture(''); setPrimary(''); setCombined(''); setPreview(null)
    setMetadata({ name: '', manufacturer: '', category: '' })
    setQty(String(scanner.scannerDefaultQuantity || 1)); focusScanner()
  }
  const post = async (result, barcode, details = metadata) => {
    if (!result.registered) {
      if (!details.name.trim()) throw new Error('Enter a product name before receiving this new item.')
      await api.register({ gtin: result.gtin, name: details.name.trim(), manufacturer: details.manufacturer.trim(),
        category: details.category.trim(), source: result.gudid?.found ? 'GUDID' : 'MANUAL' })
    }
    await api.receive({ raw: barcode, quantity: qty, force: 'true' })
    const name = details.name || result.catalog?.name || result.gtin
    const entry = { id: Date.now(), name, qty: Number(qty), lot: result.lot || '—', time: new Date().toLocaleTimeString() }
    setRecent(rows => [entry, ...rows].slice(0, 8))
    setStatus({ severity: 'success', text: `RECEIVED ${qty} — ${name} · Lot ${result.lot || 'not recorded'} · Expires ${result.expirationIso || 'not recorded'}` }); tone(true)
    await refresh(); reset()
  }
  const inspect = async (barcode, primaryOnly = false) => {
    setBusy(true); setStatus({ severity: 'info', text: 'Reading label…' })
    try {
      const result = await api.previewReceive({ raw: barcode })
      const gudid = result.gudid || {}; const catalog = result.catalog || {}
      const details = { name: catalog.name || gudid.brandName || gudid.deviceDescription || '',
        manufacturer: catalog.manufacturer || gudid.companyName || '',
        category: catalog.category || (gudid.gmdnTerms || []).join('; ') || '' }
      setCombined(barcode); setPreview(result); setMetadata(details)
      if (smartStacked && !primaryOnly && !primary && result.gtin && !result.lot && !result.expirationIso) {
        setPrimary(barcode)
        setStatus({ severity: 'info', text: 'Primary UDI captured — scan the stacked lot / expiration barcode, or continue with primary only' })
        focusScanner(); return
      }
      if (mode === 'rapid' && result.registered) await post(result, barcode, details)
      else setStatus({ severity: result.registered ? 'info' : 'warning',
        text: result.registered ? 'Label ready — verify and receive' : 'New product — complete registration below' })
    } catch (error) {
      setStatus({ severity: 'error', text: `NOT RECEIVED — ${error.message}` }); tone(false); setToast(error.message, 'error'); focusScanner()
    } finally { setBusy(false) }
  }
  const acceptScan = async () => {
    const value = capture.trim(); if (!value || busy) return
    setCapture('')
    if (smartStacked || separate) {
      try {
        const assembled = await api.assembleUdi({ sessionKey: 'receive', symbol: value })
        if (assembled.status === 'WAITING') {
          setPrimary(value); setStatus({ severity: 'info', text: 'First UDI symbol captured — scan its matching stacked symbol or continue with this symbol only' }); focusScanner(); return
        }
        if (assembled.status === 'COMPLETE') { setPrimary(''); await inspect(assembled.combined, true); return }
      } catch (error) { setToast(error.message, 'error'); return }
    }
    await inspect(value, true)
  }
  const gudid = preview?.gudid || {}
  return <Stack spacing={2}>
    <PageHeader title="Receive stock" description="Keep the scanner aimed here: successful receipts return automatically to the next scan." />
    <Card><CardContent>
      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} justifyContent="space-between" alignItems={{ sm: 'center' }}>
        <FormControl size="small" sx={{ minWidth: 180 }}><InputLabel>Receive mode</InputLabel>
          <Select value={mode} label="Receive mode" onChange={e => { setMode(e.target.value); reset() }}>
            <MenuItem value="rapid">Rapid — known items</MenuItem><MenuItem value="review">Review every item</MenuItem>
          </Select></FormControl>
        <FormControlLabel control={<Switch checked={separate} onChange={e => { setSeparate(e.target.checked); reset() }} />}
          label="Always capture UDI in two scans" />
        <FormControlLabel control={<Switch checked={smartStacked} onChange={e => setSmartStacked(e.target.checked)} />}
          label="Detect stacked UDI automatically" />
      </Stack>
      <Alert severity={status.severity} variant="filled" sx={{ my: 2 }}>
        <Typography variant="h6">{status.text}</Typography>{primary && <Typography variant="body2">Primary captured: {primary}</Typography>}
      </Alert>
      <TextField inputRef={scannerRef} autoFocus fullWidth label={primary ? 'Scan lot / expiration barcode' : 'Scan item barcode'}
        value={capture} disabled={busy} onChange={e => setCapture(e.target.value)}
        onKeyDown={e => { if (e.key === 'Enter' || e.key === 'Tab') { e.preventDefault(); acceptScan() } }}
        helperText="Scanner Enter, CR/LF, and Tab suffixes are accepted. The field stays ready for the next label." />
      <Stack direction="row" spacing={1} sx={{ mt: 1 }}><Button variant="outlined" disabled={!capture.trim() || busy} onClick={acceptScan}>Process scan</Button>
        {primary && <Button variant="outlined" disabled={busy} onClick={async () => {
          const assembled = await api.assembleUdi({ sessionKey: 'receive', completePending: 'true' }); setPrimary(''); await inspect(assembled.combined, true)
        }}>Use captured symbol only</Button>}
        {(primary || preview) && <Button onClick={reset}>Cancel item</Button>}</Stack>
      {preview && <Stack spacing={2} sx={{ mt: 3 }}><Divider />
        <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: 'repeat(3, 1fr)' }, gap: 1 }}>
          {[['GTIN', preview.gtin], ['Lot / batch', preview.lot || 'Not encoded'], ['Expiration', preview.expirationIso || 'Not encoded']].map(([label, value]) =>
            <Box key={label} sx={{ p: 1.5, bgcolor: 'action.hover', borderRadius: 1 }}><Typography variant="caption">{label}</Typography><Typography fontWeight={700}>{value}</Typography></Box>)}
        </Box>
        <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', md: '2fr 1fr' }, gap: 2 }}>
          <TextField label="Product name" value={metadata.name} disabled={preview.registered} onChange={e => setMetadata(m => ({ ...m, name: e.target.value }))} />
          <TextField label="Quantity received" type="number" value={qty} inputProps={{ min: 1 }} onChange={e => setQty(e.target.value)} />
          <TextField label="Manufacturer" value={metadata.manufacturer} disabled={preview.registered} onChange={e => setMetadata(m => ({ ...m, manufacturer: e.target.value }))} />
          <TextField label="Category" value={metadata.category} disabled={preview.registered} onChange={e => setMetadata(m => ({ ...m, category: e.target.value }))} />
        </Box>
        {gudid.lookupFailed && <Alert severity="warning">GUDID unavailable. Registration can continue manually.</Alert>}
        <Stack direction="row" justifyContent="flex-end"><Button size="large" variant="contained" disabled={busy || Number(qty) <= 0 || !metadata.name.trim()}
          onClick={async () => { setBusy(true); try { await post(preview, combined) } catch (e) { setStatus({ severity: 'error', text: `NOT RECEIVED — ${e.message}` }); tone(false) } finally { setBusy(false) } }}>
          {preview.registered ? 'Confirm receipt' : 'Register and receive'}</Button></Stack>
      </Stack>}
    </CardContent></Card>
    <Card><CardContent><Typography variant="h6" gutterBottom>Recent receipts</Typography>
      {!recent.length ? <EmptyState>No receipts this session.</EmptyState> : <Table size="small"><TableHead><TableRow><TableCell>Time</TableCell><TableCell>Product</TableCell><TableCell>Lot</TableCell><TableCell align="right">Qty</TableCell></TableRow></TableHead>
        <TableBody>{recent.map(row => <TableRow key={row.id}><TableCell>{row.time}</TableCell><TableCell>{row.name}</TableCell><TableCell>{row.lot}</TableCell><TableCell align="right">{row.qty}</TableCell></TableRow>)}</TableBody></Table>}
    </CardContent></Card>
  </Stack>
}

function Issue({ state, refresh, setToast }) {
  const [scan, setScan] = useState(''); const [line, setLine] = useState(null); const [qty, setQty] = useState('1')
  const [status, setStatus] = useState({ severity: 'info', text: 'Ready to scan stock label or paper-ledger QR' })
  const ref = useRef(null); const active = (state.stock || []).filter(row => row.active && row.quantity > 0)
  useEffect(() => {
    const key = sessionStorage.getItem('medsupply.issueItemKey')
    if (!key) return
    sessionStorage.removeItem('medsupply.issueItemKey')
    const match = active.find(row => row.itemKey === key)
    if (match) {
      setLine(match); setStatus({ severity: 'warning', text: `Confirm issue — ${match.name || match.gtin} (${match.quantity} on hand)` })
    }
  }, [])
  const focus = () => window.setTimeout(() => ref.current?.focus(), 0)
  const resolve = async () => {
    const raw = scan.trim(); if (!raw) return
    let match = raw.startsWith('MSITEM:') ? active.find(row => row.itemKey === raw.slice(7)) : active.find(row => row.barcode === raw || row.itemKey === raw)
    try {
      if (!match) { const p = await api.previewReceive({ raw }); match = active.find(row => row.gtin === p.gtin && row.lot === (p.lot || '') && row.expirationIso === (p.expirationIso || '')) }
      if (!match) throw new Error('No active stock lot matches this label.')
      setLine(match); setStatus({ severity: 'warning', text: `Confirm issue — ${match.name || match.gtin} (${match.quantity} on hand)` })
    } catch (e) { setStatus({ severity: 'error', text: `NOT ISSUED — ${e.message}` }); setToast(e.message, 'error'); setScan(''); focus() }
  }
  const issue = async () => {
    try {
      await api.pick({ gtin: line.gtin, lot: line.lot || '', expirationIso: line.expirationIso || '', quantity: qty })
      setStatus({ severity: 'success', text: `ISSUED ${qty} — ${line.name || line.gtin} · Lot ${line.lot || 'not recorded'} · ${line.quantity - Number(qty)} remaining` }); setLine(null); setScan(''); setQty('1'); focus()
      await refresh()
    } catch (e) { setStatus({ severity: 'error', text: `NOT ISSUED — ${e.message}` }); setToast(e.message, 'error') }
  }
  const fefo = line && active.filter(row => row.gtin === line.gtin)
    .sort((a, b) => (a.expirationIso || '9999').localeCompare(b.expirationIso || '9999'))[0]
  return <Stack spacing={2}><PageHeader title="Pick / issue" description="Scan the exact stock lot, confirm quantity, and return immediately to the next item." />
    <Card><CardContent><Alert severity={status.severity} variant="filled" sx={{ mb: 2 }}><Typography variant="h6">{status.text}</Typography></Alert>
      <TextField inputRef={ref} autoFocus fullWidth label="Scan stock label" value={scan} disabled={!!line} onChange={e => setScan(e.target.value)}
        onKeyDown={e => { if (e.key === 'Enter' || e.key === 'Tab') { e.preventDefault(); resolve() } }} />
      {line && <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ mt: 2 }} alignItems={{ sm: 'center' }}>
        <Box sx={{ flexGrow: 1 }}><Typography fontWeight={700}>{line.name || line.gtin}</Typography><Typography variant="body2">Lot {line.lot || '—'} · expires {line.expirationIso || '—'} · {line.quantity} available</Typography>
          {fefo?.itemKey === line.itemKey ? <Chip size="small" color="success" label="FEFO recommended lot" sx={{ mt: 1 }} />
            : <Alert severity="warning" sx={{ mt: 1 }}>Earlier eligible lot {fefo?.lot || 'without a lot'} expires {fefo?.expirationIso || 'without a date'}. Confirm the physical label; this app will not substitute it.</Alert>}</Box>
        <TextField label="Quantity" type="number" value={qty} inputProps={{ min: 1, max: line.quantity }} onChange={e => setQty(e.target.value)} sx={{ width: 130 }} />
        <Button variant="contained" size="large" disabled={Number(qty) < 1 || Number(qty) > line.quantity} onClick={issue}>Confirm issue</Button>
        <Button onClick={() => { setLine(null); setScan(''); focus() }}>Cancel</Button>
      </Stack>}
    </CardContent></Card></Stack>
}

const BATCH_QUEUE_KEY = 'medsupply.batchScannerQueue'
const isPrimaryOnlyUdi = value => /^(?:\](?:C1|d2))?(?:\(01\)|01)\d{14}$/.test(value)
const isStackedProductionUdi = value => /^(?:\](?:C1|d2))?(?:\((?:10|11|15|17|21)\)|(?:10|11|15|17|21))/.test(value)

function BatchScanner({ state, refresh, setToast, setView }) {
  const [buffer, setBuffer] = useState('')
  const [posting, setPosting] = useState(false)
  const [smartStacked, setSmartStacked] = useState(true)
  const [registering, setRegistering] = useState(null)
  const [registration, setRegistration] = useState({ name: '', manufacturer: '', category: '' })
  const [statusFilter, setStatusFilter] = useState('all')
  const [queue, setQueue] = useState(() => {
    try {
      const saved = JSON.parse(sessionStorage.getItem(BATCH_QUEUE_KEY) || '[]')
      return Array.isArray(saved) ? saved : []
    } catch (error) {
      return []
    }
  })
  useUnsavedGuard(!!buffer.trim() || queue.some(item => item.status !== 'posted'))

  useEffect(() => {
    sessionStorage.setItem(BATCH_QUEUE_KEY, JSON.stringify(queue))
  }, [queue])

  const addScan = async rawValue => {
    const raw = rawValue.trim()
    if (!raw) return
    let completed = raw
    let awaitingStacked = false
    let pairedPendingId = null
    let pairedFirstSymbol = null
    if (smartStacked) try {
      const last = queue[queue.length - 1]
      if (last?.awaitingStacked) {
        await api.assembleUdi({ sessionKey: 'batch', cancel: 'true' })
        await api.assembleUdi({ sessionKey: 'batch', symbol: last.raw })
        pairedPendingId = last.id
      }
      const assembled = await api.assembleUdi({ sessionKey: 'batch', symbol: raw })
      awaitingStacked = assembled.status === 'WAITING'
      if (assembled.status === 'COMPLETE') { completed = assembled.combined; pairedFirstSymbol = assembled.secondSymbol ? assembled.firstSymbol : null }
    } catch (error) { setToast(`UDI assembly failed: ${error.message}`, 'error'); return }
    setQueue(current => {
      let prepared = current.filter(item => item.id !== pairedPendingId
        && !(pairedFirstSymbol && item.awaitingStacked && item.raw === pairedFirstSymbol))
      if (awaitingStacked) return [...prepared, {
        id: `${Date.now()}-${Math.random()}`, raw, quantity: 1, status: 'queued', awaitingStacked: true,
        message: 'First UDI symbol captured — waiting for its matching symbol'
      }]
      const existing = prepared.find(item => item.raw === completed && !['posted', 'auto-registered'].includes(item.status))
      if (existing) {
        return prepared.map(item => item.id === existing.id
          ? { ...item, quantity: item.quantity + 1, status: 'queued', message: pairedPendingId ? 'Stacked UDI combined' : '' }
          : item)
      }
      return [...prepared, {
        id: `${Date.now()}-${Math.random()}`,
        raw: completed,
        quantity: 1,
        status: 'queued',
        message: pairedPendingId ? 'Stacked UDI combined by server' : ''
      }]
    })
  }

  const acceptRelease = async value => {
    const parts = value.split(/\r\n|\n|\r/)
    if (parts.length === 1) {
      setBuffer(value)
      return
    }
    for (const part of parts.slice(0, -1)) await addScan(part)
    setBuffer(parts[parts.length - 1])
  }

  const finishBuffer = async () => {
    await addScan(buffer)
    setBuffer('')
  }

  const updateItem = (id, update) => setQueue(current =>
    current.map(item => item.id === id ? { ...item, ...update } : item))

  const postBatch = async () => {
    const pending = queue.filter(item => !['posted', 'auto-registered'].includes(item.status))
    if (!pending.length) return
    setPosting(true)
    let posted = 0
    let unresolved = 0
    for (const item of pending) {
      updateItem(item.id, { status: 'posting', message: '' })
      try {
        const preview = await api.previewReceive({ raw: item.raw })
        updateItem(item.id, { gtin: preview.gtin, lot: preview.lot, expirationIso: preview.expirationIso,
          serial: preview.serial || '', product: preview.catalog?.name || preview.gudid?.name || '',
          definition: preview.registered ? (preview.catalog?.source || 'Registered') : 'Unknown' })
        const result = await api.receive({
          raw: item.raw,
          quantity: String(item.quantity),
          force: 'false'
        })
        if (result.needsRegistration) {
          if (state.settings?.gudidAutoRegistration && result.suggestion?.found) {
            const registered = await api.autoRegister({ gtin: result.gtin })
            if (['AUTO_REGISTERED', 'ALREADY_REGISTERED'].includes(registered.outcome)) {
              const postedResult = await api.receive({ raw: item.raw, quantity: String(item.quantity), force: 'false' })
              posted += 1
              updateItem(item.id, { status: 'auto-registered', message: `${registered.message} ${postedResult.message}`,
                definition: 'GUDID' })
              continue
            }
          }
          unresolved += 1
          updateItem(item.id, {
            status: 'registration',
            message: `Register GTIN ${result.gtin} before posting`,
            gtin: result.gtin,
            suggestion: result.suggestion || {}
          })
        } else {
          posted += 1
          updateItem(item.id, { status: 'posted', message: result.message || 'Posted' })
        }
      } catch (error) {
        updateItem(item.id, { status: 'error', message: error.message })
      }
    }
    setPosting(false)
    await refresh()
    setToast(`${posted} line${posted === 1 ? '' : 's'} posted${unresolved ? `; ${unresolved} need registration` : ''}`)
  }

  const openRegistration = item => {
    setRegistering(item)
    setRegistration({ name: item.suggestion?.name || '', manufacturer: item.suggestion?.manufacturer || '', category: item.suggestion?.category || '' })
  }
  const saveRegistration = async () => {
    try {
      const source = registering.suggestion?.found ? 'GUDID' : 'MANUAL'
      await api.register({ gtin: registering.gtin, ...registration, source })
      updateItem(registering.id, { status: 'queued', message: 'Registered — ready to post' })
      setRegistering(null); setToast('Product registered; batch position preserved', 'success')
    } catch (error) { setToast(error.message, 'error') }
  }

  const statusColor = status => ({
    queued: 'default', posting: 'info', posted: 'success', 'auto-registered': 'success', registration: 'warning', error: 'error'
  }[status] || 'default')
  const isPosted = item => ['posted', 'auto-registered'].includes(item.status)
  const pendingCount = queue.filter(item => !isPosted(item)).length
  const scanCount = queue.reduce((sum, item) => sum + item.quantity, 0)
  const pendingUnits = queue.filter(item => !isPosted(item)).reduce((sum, item) => sum + item.quantity, 0)
  const filteredQueue = queue.filter(item => statusFilter === 'all' ||
    (statusFilter === 'ready' && ['queued', 'posting'].includes(item.status)) ||
    (statusFilter === 'review' && item.status === 'registration') || item.status === statusFilter)
  const { pageRows: filteredRows, pager: filteredPager } = usePagedRows(filteredQueue)

  return (
    <Stack spacing={2}>
      <PageHeader title="Batch scanner"
        description="Capture and review scans released from a scanner's onboard memory before updating inventory."
        actions={<Button variant="contained" disabled={!pendingCount || posting} onClick={postBatch}>
          {posting ? 'Posting…' : `Post ${pendingUnits} unit${pendingUnits === 1 ? '' : 's'} (${pendingCount} lines)`}
        </Button>} />
      <Alert severity="info">
        Configure the scanner to send Enter, CR/LF, or Tab after each stored barcode. Place the cursor below,
        release the scanner memory, then review the queue before posting.
      </Alert>
      <Card><CardContent>
        <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" alignItems={{ sm: 'center' }}>
          <Typography variant="h6" gutterBottom>Scanner capture</Typography>
          <FormControlLabel control={<Switch checked={smartStacked} onChange={event => setSmartStacked(event.target.checked)} />}
            label="Combine stacked UDI automatically" />
        </Stack>
        <TextField autoFocus fullWidth multiline minRows={3} label="Release stored scans here"
          value={buffer} onChange={event => acceptRelease(event.target.value)}
          onKeyDown={event => {
            if (event.key === 'Enter' || event.key === 'Tab') {
              event.preventDefault()
              finishBuffer()
            }
          }}
          helperText="Each terminator adds one scan. Stacked primary and production symbols are paired; repeated completed UDIs are combined into a quantity." />
        <Stack direction="row" spacing={1} sx={{ mt: 1 }}>
          <Button variant="outlined" disabled={!buffer.trim()} onClick={finishBuffer}>Add current scan</Button>
          <Chip label={`${queue.length} queue lines`} />
          <Chip label={`${scanCount} total scans`} />
        </Stack>
      </CardContent></Card>
      <Card><CardContent sx={{ p: 0 }}>
        <Box sx={{ px: 2.5, py: 2, display: 'flex', justifyContent: 'space-between' }}>
          <Box><Typography variant="h6">Release queue</Typography>
            <Typography variant="body2" color="text.secondary">Nothing is written until Post batch is selected.</Typography></Box>
          <Stack direction="row" spacing={1} alignItems="center">
            <FormControl size="small" sx={{ minWidth: 150 }}><InputLabel>Status</InputLabel><Select
              value={statusFilter} label="Status" onChange={e => setStatusFilter(e.target.value)}>
              <MenuItem value="all">All lines</MenuItem><MenuItem value="ready">Ready</MenuItem>
              <MenuItem value="auto-registered">Auto-registered</MenuItem><MenuItem value="review">Needs review</MenuItem>
              <MenuItem value="error">Error</MenuItem></Select></FormControl>
            <Button size="small" onClick={() => setQueue(current => current.filter(item => !['posted', 'auto-registered'].includes(item.status)))}>
              Clear posted
            </Button>
            <Button size="small" color="error" onClick={() => { if (window.confirm(`Clear all ${queue.length} batch lines? This cannot be undone.`)) setQueue([]) }}>Clear all</Button>
          </Stack>
        </Box>
        <Table size="small"><TableHead><TableRow><TableCell>Product / GTIN</TableCell><TableCell>Lot</TableCell>
          <TableCell>Expiry / serial</TableCell><TableCell sx={{ width: 110 }}>Quantity</TableCell><TableCell sx={{ width: 150 }}>Definition / status</TableCell>
          <TableCell>Message</TableCell><TableCell sx={{ width: 120 }}>Action</TableCell></TableRow></TableHead>
          <TableBody>{filteredRows.map(item => <TableRow key={item.id}>
            <TableCell><Typography variant="body2" fontWeight={600}>{item.product || 'Not parsed yet'}</Typography>
              <Typography variant="caption" sx={{ fontFamily: 'monospace' }}>{item.gtin || item.raw}</Typography></TableCell>
            <TableCell>{item.lot || '—'}</TableCell><TableCell>{item.expirationIso || '—'}
              {item.serial && <Typography variant="caption" display="block">Serial {item.serial}</Typography>}</TableCell>
            <TableCell><TextField size="small" type="number" value={item.quantity}
              disabled={isPosted(item) || posting} inputProps={{ min: 1 }}
              onChange={event => updateItem(item.id, {
                quantity: Math.max(1, Number(event.target.value) || 1), status: 'queued'
              })} /></TableCell>
            <TableCell><Typography variant="caption" display="block">{item.definition || '—'}</Typography><Chip size="small" color={statusColor(item.status)} label={item.status} /></TableCell>
            <TableCell>{item.message}</TableCell>
            <TableCell>{item.status === 'registration'
              ? <Button size="small" onClick={() => openRegistration(item)}>Register</Button>
              : !isPosted(item) && <Button size="small" color="error"
                onClick={() => setQueue(current => current.filter(row => row.id !== item.id))}>Remove</Button>}</TableCell>
          </TableRow>)}</TableBody></Table>{filteredPager}
        {!queue.length && <EmptyState>Release scanner memory to begin a batch.</EmptyState>}
      </CardContent></Card>
      <Dialog open={!!registering} onClose={() => setRegistering(null)} fullWidth maxWidth="sm">
        <DialogTitle>Register product without leaving batch</DialogTitle><DialogContent dividers><Stack spacing={2}>
          <Alert severity={registering?.suggestion?.found ? 'success' : 'info'}>
            Definition source: <b>{registering?.suggestion?.found ? 'FDA AccessGUDID' : 'Manual entry'}</b>
          </Alert>
          <TextField label="GTIN" value={registering?.gtin || ''} disabled />
          <TextField autoFocus label="Product name" value={registration.name} onChange={e => setRegistration(v => ({ ...v, name: e.target.value }))} />
          <TextField label="Manufacturer" value={registration.manufacturer} onChange={e => setRegistration(v => ({ ...v, manufacturer: e.target.value }))} />
          <TextField label="Category" value={registration.category} onChange={e => setRegistration(v => ({ ...v, category: e.target.value }))} />
        </Stack></DialogContent><DialogActions><Button onClick={() => setRegistering(null)}>Cancel</Button>
          <Button variant="contained" disabled={!registration.name.trim()} onClick={saveRegistration}>Register and return to batch</Button></DialogActions>
      </Dialog>
    </Stack>
  )
}

function Inventory({ state, run }) {
  const [filter, setFilter] = useState(() => {
    const saved = sessionStorage.getItem('medsupply.inventorySearch') || ''
    sessionStorage.removeItem('medsupply.inventorySearch')
    return saved
  })
  const [manufacturer, setManufacturer] = useState('')
  const [category, setCategory] = useState('')
  const [action, setAction] = useState(null)
  const [actionValue, setActionValue] = useState('')
  const [actionDisposition, setActionDisposition] = useState('QUARANTINED')
  const [showInactive, setShowInactive] = useState(false)
  const [selected, setSelected] = useState(null)
  const [history, setHistory] = useState([])
  const [historyError, setHistoryError] = useState('')
  const [correction, setCorrection] = useState(null)
  const [correctionQuantity, setCorrectionQuantity] = useState('')
  const [correctionReason, setCorrectionReason] = useState('')
  const openDetails = async line => {
    setSelected(line)
    setHistory([])
    setHistoryError('')
    try {
      const result = await api.itemHistory({
        gtin: line.gtin, lot: line.lot, expirationIso: line.expirationIso
      })
      setHistory(result.events || [])
    } catch (error) { setHistoryError(error.message) }
  }
  const eventLabel = type => ({
    STOCK_RECEIVED: 'Received', STOCK_PICKED: 'Picked', STOCK_ADJUSTED: 'Adjusted',
    STOCK_ARCHIVED: 'Archived', STOCK_VOIDED: 'Voided', STOCK_RESTORED: 'Restored'
  }[type] || type)
  const manufacturers = [...new Set((state.stock || []).map(l => l.manufacturer).filter(Boolean))].sort()
  const categories = [...new Set((state.stock || []).map(l => l.category).filter(Boolean))].sort()
  const rows = (state.stock || []).filter(l => (showInactive || l.active) &&
    (!manufacturer || l.manufacturer === manufacturer) && (!category || l.category === category) &&
    (l.name + l.gtin + l.lot).toLowerCase().includes(filter.toLowerCase()))
  const { pageRows: inventoryRows, pager: inventoryPager } = usePagedRows(rows)
  const beginAction = (type, line) => {
    setAction({ type, line })
    setActionValue(type === 'adjust' ? String(line.quantity) : type === 'pick' ? '1' : '')
  }
  const submitAction = async () => {
    const { type, line } = action
    const payload = { gtin: line.gtin, lot: line.lot, expirationIso: line.expirationIso }
    let succeeded = false
    if (type === 'pick') succeeded = await run(() => api.pick({ ...payload, quantity: actionValue }), 'Picked')
    if (type === 'adjust') succeeded = await run(() => api.adjust({ ...payload, quantity: actionValue }), 'Adjusted')
    if (type === 'archive') succeeded = await run(() => api.archive({ ...payload, reason: actionValue }), 'Archived')
    if (type === 'disposition') succeeded = await run(() => api.disposition({ ...payload,
      disposition: actionDisposition, reason: actionValue }), 'Disposition updated')
    if (succeeded) setAction(null)
  }
  return (
    <Stack spacing={2}>
    <PageHeader title="Inventory" description="Search active stock by product, GTIN, or lot and perform daily transactions."
      actions={<Button color="warning" variant="outlined" onClick={() => run(() => api.archiveExpired(), 'Expired inventory archived')}>
        Archive expired items</Button>} />
    <Card><CardContent>
      <Stack direction="row" spacing={1} sx={{ mb: 2, flexWrap: 'wrap' }}>
        <TextField size="small" label="Search inventory" value={filter}
          onChange={e => setFilter(e.target.value)} sx={{ width: 340 }} />
        <FormControl size="small" sx={{ minWidth: 180 }}><InputLabel>Manufacturer</InputLabel>
          <Select value={manufacturer} label="Manufacturer" onChange={e => setManufacturer(e.target.value)}>
            <MenuItem value="">All manufacturers</MenuItem>{manufacturers.map(v => <MenuItem key={v} value={v}>{v}</MenuItem>)}
          </Select></FormControl>
        <FormControl size="small" sx={{ minWidth: 160 }}><InputLabel>Category</InputLabel>
          <Select value={category} label="Category" onChange={e => setCategory(e.target.value)}>
            <MenuItem value="">All categories</MenuItem>{categories.map(v => <MenuItem key={v} value={v}>{v}</MenuItem>)}
          </Select></FormControl>
        <Chip label={`${rows.length} active stock lines`} />
        <FormControlLabel control={<Switch checked={showInactive} onChange={e => setShowInactive(e.target.checked)} />}
          label="Include non-available lots" />
      </Stack>
      <Table size="small">
        <TableHead><TableRow><TableCell>Product</TableCell><TableCell>GTIN</TableCell><TableCell>Lot</TableCell><TableCell>Expiration</TableCell>
          <TableCell>Qty</TableCell><TableCell>Disposition</TableCell><TableCell>Actions</TableCell></TableRow></TableHead>
        <TableBody>
          {inventoryRows.map(l => (
            <TableRow hover key={l.itemKey} onClick={() => openDetails(l)}
              sx={{ cursor: 'pointer' }} aria-label={`View history for ${l.name || l.gtin}, lot ${l.lot || 'none'}`}>
              <TableCell><Typography variant="body2" fontWeight={600}>{l.name || 'Unregistered product'}</Typography>
                <Typography variant="caption" color="text.secondary">{l.manufacturer || l.category || ''}</Typography></TableCell>
              <TableCell>{l.gtin}</TableCell><TableCell>{l.lot || '—'}</TableCell>
              <TableCell><Chip size="small" color={expiryColor(l.expirationIso)} label={l.expirationIso || '—'} /></TableCell>
              <TableCell>{l.quantity}</TableCell>
              <TableCell><Chip size="small" color={l.disposition === 'AVAILABLE' ? 'success' : 'warning'}
                label={(l.disposition || (l.active ? 'AVAILABLE' : 'ARCHIVED')).replaceAll('_', ' ')} /></TableCell>
              <TableCell onClick={e => e.stopPropagation()}>
                <Button size="small" onClick={() => beginAction('pick', l)}>Pick</Button>
                <Button size="small" onClick={() => beginAction('adjust', l)}>Adjust</Button>
                <Button size="small" color="error" onClick={() => beginAction('archive', l)}>Archive</Button>
                <Button size="small" color="warning" onClick={() => beginAction('disposition', l)}>Disposition</Button>
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
      {inventoryPager}
      {!rows.length && <EmptyState>No active inventory matches this search.</EmptyState>}
    </CardContent></Card>
    <Dialog open={!!action} onClose={() => setAction(null)} fullWidth maxWidth="xs">
      <DialogTitle>{action?.type === 'pick' ? 'Pick stock' : action?.type === 'adjust' ? 'Adjust count' : action?.type === 'disposition' ? 'Change disposition' : 'Archive lot'}</DialogTitle>
      <DialogContent dividers><Typography variant="body2" sx={{ mb: 2 }}>
        {action?.line.name || action?.line.gtin} · Lot {action?.line.lot || 'not recorded'} · {action?.line.quantity} on hand
      </Typography>{action?.type === 'disposition' && <FormControl fullWidth sx={{ mb: 2 }}><InputLabel>Disposition</InputLabel>
        <Select value={actionDisposition} label="Disposition" onChange={e => setActionDisposition(e.target.value)}>
          {['AVAILABLE','QUARANTINED','RECALLED','EXPIRED','DAMAGED','PENDING_REVIEW','ISSUED_CONSUMED','WASTED','DESTROYED','ARCHIVED'].map(value =>
            <MenuItem key={value} value={value}>{value.replaceAll('_', ' ')}</MenuItem>)}</Select></FormControl>}
      <TextField autoFocus fullWidth type={['archive','disposition'].includes(action?.type) ? 'text' : 'number'}
        label={action?.type === 'archive' ? 'Archive reason' : action?.type === 'disposition' ? 'Required reason' : action?.type === 'pick' ? 'Quantity to pick' : 'New quantity'}
        inputProps={action?.type === 'pick' ? { min: 1, max: action?.line.quantity } : { min: 0 }}
        value={actionValue} onChange={e => setActionValue(e.target.value)} /></DialogContent>
      <DialogActions><Button onClick={() => setAction(null)}>Cancel</Button>
        <Button variant="contained" color={action?.type === 'archive' ? 'error' : 'primary'}
          disabled={!actionValue.trim()} onClick={submitAction}>Confirm</Button></DialogActions>
    </Dialog>
    <Dialog open={!!selected} onClose={() => setSelected(null)} fullWidth maxWidth="md">
      {selected && <>
        <DialogTitle>{selected.name || 'Inventory item'}</DialogTitle>
        <DialogContent dividers>
          <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: 'repeat(3, 1fr)' }, gap: 2, mb: 3 }}>
            {[['GTIN', selected.gtin], ['Lot / batch', selected.lot || 'Not recorded'],
              ['Expiration', selected.expirationIso || 'Not recorded'], ['On hand', selected.quantity],
              ['Manufacturer', selected.manufacturer || 'Not recorded'],
              ['Category', selected.category || 'Not recorded']].map(([label, value]) =>
              <Box key={label}><Typography variant="caption" color="text.secondary">{label}</Typography>
                <Typography variant="body2" fontWeight={600}>{value}</Typography></Box>)}
          </Box>
          <Typography variant="h6" gutterBottom>Lot history</Typography>
          {historyError && <Alert severity="error" sx={{ mb: 2 }}>{historyError}</Alert>}
          <Table size="small">
            <TableHead><TableRow><TableCell>Date and time</TableCell><TableCell>Change</TableCell>
              <TableCell>Balance</TableCell><TableCell>Operator</TableCell><TableCell>Details</TableCell></TableRow></TableHead>
            <TableBody>{history.map((event, index) => <TableRow key={`${event.occurredUtc}-${index}`}>
              <TableCell>{new Date(event.occurredUtc).toLocaleString()}</TableCell>
              <TableCell><Typography variant="body2" fontWeight={600}>{eventLabel(event.eventType)}</Typography>
                <Typography variant="caption" color="text.secondary">{event.change || '—'}</Typography></TableCell>
              <TableCell>{event.balance}</TableCell>
              <TableCell><Typography variant="body2" fontWeight={600}>{event.actorDisplayName || 'Name not registered'}</Typography>
                <Typography variant="caption" color="text.secondary">{event.actor || 'Unknown Windows account'}</Typography></TableCell>
              <TableCell>{event.reason || (event.barcode ? 'Barcode receipt' : '—')}
                {!event.supersedesEventId && <Button size="small" display="block" onClick={() => {
                  setCorrection(event); setCorrectionQuantity(String(selected.quantity)); setCorrectionReason('')
                }}>Correct</Button>}</TableCell>
            </TableRow>)}</TableBody>
          </Table>
          {!history.length && !historyError && <EmptyState>Loading lot history…</EmptyState>}
        </DialogContent>
        <DialogActions><Button onClick={() => setSelected(null)}>Close</Button></DialogActions>
      </>}
    </Dialog>
    <Dialog open={!!correction} onClose={() => setCorrection(null)} fullWidth maxWidth="xs">
      <DialogTitle>Correct transaction</DialogTitle><DialogContent dividers><Stack spacing={2}>
        <Alert severity="warning">The original event remains immutable. This records a superseding balance and links it to event {correction?.eventId}.</Alert>
        <TextField type="number" label="Correct resulting lot balance" value={correctionQuantity}
          inputProps={{ min: 0 }} onChange={e => setCorrectionQuantity(e.target.value)} />
        <TextField label="Required correction reason" value={correctionReason} onChange={e => setCorrectionReason(e.target.value)} />
      </Stack></DialogContent><DialogActions><Button onClick={() => setCorrection(null)}>Cancel</Button>
        <Button variant="contained" disabled={!correctionReason.trim()} onClick={async () => {
          const ok = await run(() => api.correct({ gtin: selected.gtin, lot: selected.lot,
            expirationIso: selected.expirationIso, quantity: correctionQuantity,
            eventId: correction.eventId, reason: correctionReason }), 'Correction recorded')
          if (ok) { setCorrection(null); setSelected(null) }
        }}>Record correction</Button></DialogActions>
    </Dialog>
    </Stack>
  )
}

function Archive({ state, run }) {
  const [filter, setFilter] = useState('')
  const rows = (state.stock || []).filter(line => !line.active &&
    `${line.name}${line.gtin}${line.lot}`.toLowerCase().includes(filter.toLowerCase()))
  const { pageRows: archiveRows, pager: archivePager } = usePagedRows(rows)
  return <Stack spacing={2}>
    <PageHeader title="Archive" description="Browse inactive inventory lots and restore them with an append-only audit event." />
    <Card><CardContent><Stack direction="row" spacing={1} sx={{ mb: 2 }}>
      <TextField size="small" label="Search archive" value={filter} onChange={e => setFilter(e.target.value)} />
      <Chip label={`${rows.length} archived lots`} /></Stack>
      <Table size="small"><TableHead><TableRow><TableCell>Product</TableCell><TableCell>GTIN</TableCell>
        <TableCell>Lot</TableCell><TableCell>Expiration</TableCell><TableCell align="right">Quantity</TableCell>
        <TableCell>Action</TableCell></TableRow></TableHead><TableBody>{archiveRows.map(line => <TableRow key={line.itemKey}>
          <TableCell>{line.name || 'Unregistered product'}</TableCell><TableCell>{line.gtin}</TableCell>
          <TableCell>{line.lot || '—'}</TableCell><TableCell>{line.expirationIso || '—'}</TableCell>
          <TableCell align="right">{line.quantity}</TableCell><TableCell><Button size="small" startIcon={<RestoreRounded />}
            onClick={() => run(() => api.restore({ gtin: line.gtin, lot: line.lot,
              expirationIso: line.expirationIso, reason: 'Restored by operator' }), 'Lot restored')}>Restore</Button></TableCell>
        </TableRow>)}</TableBody></Table>{archivePager}{!rows.length && <EmptyState>No archived lots match this search.</EmptyState>}
    </CardContent></Card>
  </Stack>
}

function Count({ state, run }) {
  const active = (state.stock || []).filter(line => line.active)
  const [filter, setFilter] = useState('')
  const [scanValue, setScanValue] = useState('')
  const [selectedKey, setSelectedKey] = useState('')
  const [delta, setDelta] = useState('')
  const [scanMessage, setScanMessage] = useState('')
  const [counts, setCounts] = useState(() => Object.fromEntries(
    active.map(line => [line.itemKey, String(line.quantity)])))

  useEffect(() => {
    setCounts(current => Object.fromEntries(active.map(line => [
      line.itemKey, current[line.itemKey] ?? String(line.quantity)
    ])))
  }, [state.stock])

  const rows = active.filter(line =>
    `${line.name} ${line.gtin} ${line.lot}`.toLowerCase().includes(filter.toLowerCase()))
  const { pageRows: countRows, pager: countPager } = usePagedRows(rows)
  const changed = active.filter(line =>
    Number(counts[line.itemKey]) !== line.quantity && counts[line.itemKey] !== '')
  useUnsavedGuard(!!scanValue.trim() || !!delta.trim() || changed.length > 0)
  const selected = active.find(line => line.itemKey === selectedKey)

  const resolveLedgerQr = () => {
    const scanned = scanValue.trim()
    const key = scanned.startsWith('MSITEM:') ? scanned.slice(7) : scanned
    const match = active.find(line => line.itemKey === key || line.gtin === key)
    if (!match) {
      setSelectedKey('')
      setScanMessage('No active stock line matches that QR code.')
      return
    }
    setSelectedKey(match.itemKey)
    setDelta('')
    setScanMessage('')
  }

  const applyDelta = () => {
    if (!selected) return
    const amount = Number(delta)
    if (!Number.isInteger(amount) || amount === 0) {
      setScanMessage('Enter a whole-number delta such as -2 or +3.')
      return
    }
    const newQuantity = selected.quantity + amount
    if (newQuantity < 0) {
      setScanMessage('That delta would make inventory negative.')
      return
    }
    run(async () => {
      await api.adjust({
        gtin: selected.gtin,
        lot: selected.lot,
        expirationIso: selected.expirationIso,
        quantity: String(newQuantity)
      })
      setScanValue('')
      setSelectedKey('')
      setDelta('')
      setScanMessage('')
    }, `Applied ${amount > 0 ? '+' : ''}${amount} to ${selected.name || selected.gtin}`)
  }

  const save = () => run(async () => {
    for (const line of changed) {
      await api.adjust({
        gtin: line.gtin,
        lot: line.lot,
        expirationIso: line.expirationIso,
        quantity: counts[line.itemKey]
      })
    }
  }, `${changed.length} count${changed.length === 1 ? '' : 's'} posted`)

  return (
    <Stack spacing={2}>
      <PageHeader title="Inventory count"
        description="Reconcile the paper ledger by scanning its QR codes, or enter physical counts in bulk."
        actions={<Button variant="contained" disabled={!changed.length} onClick={save}>
          Post {changed.length || ''} adjustment{changed.length === 1 ? '' : 's'}
        </Button>} />
      <Card><CardContent>
        <Typography variant="h6">Scan paper ledger QR</Typography>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
          Scan a row from the printed ledger, then enter the signed change recorded on paper.
        </Typography>
        <Stack direction={{ xs: 'column', md: 'row' }} spacing={1} alignItems={{ md: 'center' }}>
          <TextField autoFocus size="small" label="Scan QR code" value={scanValue}
            onChange={event => setScanValue(event.target.value)}
            onKeyDown={event => event.key === 'Enter' && resolveLedgerQr()} sx={{ minWidth: 340 }} />
          <Button variant="outlined" onClick={resolveLedgerQr}>Look up</Button>
          {selected && <>
            <Divider orientation="vertical" flexItem />
            <Box sx={{ minWidth: 220 }}><Typography variant="body2" fontWeight={700}>
              {selected.name || selected.gtin}</Typography>
              <Typography variant="caption">Lot {selected.lot || '—'} · Current {selected.quantity}</Typography></Box>
            <TextField size="small" label="Delta (+ / -)" type="number" value={delta}
              onChange={event => setDelta(event.target.value)}
              onKeyDown={event => event.key === 'Enter' && applyDelta()} sx={{ width: 150 }} />
            <Button variant="contained" onClick={applyDelta}>Apply delta</Button>
          </>}
        </Stack>
        {scanMessage && <Alert severity="warning" sx={{ mt: 2 }}>{scanMessage}</Alert>}
      </CardContent></Card>
      <Card><CardContent sx={{ p: 0 }}>
        <Box sx={{ px: 2, pt: 2 }}><Typography variant="h6">Bulk physical count</Typography>
          <Typography variant="body2" color="text.secondary">Enter counted quantities directly when transcribing the full sheet.</Typography></Box>
        <Box sx={{ p: 2, display: 'flex', gap: 2, alignItems: 'center' }}>
          <TextField size="small" label="Find product or lot" value={filter}
            onChange={event => setFilter(event.target.value)} sx={{ width: 340 }} />
          <Chip label={`${active.length} stock lines`} />
          <Chip color={changed.length ? 'warning' : 'default'} label={`${changed.length} changed`} />
        </Box>
        <Table size="small">
          <TableHead><TableRow><TableCell>Product</TableCell><TableCell>GTIN</TableCell>
            <TableCell>Lot</TableCell><TableCell>Expiration</TableCell>
            <TableCell align="right">System qty</TableCell><TableCell sx={{ width: 150 }}>Counted qty</TableCell>
            <TableCell align="right">Variance</TableCell></TableRow></TableHead>
          <TableBody>{countRows.map(line => {
            const counted = counts[line.itemKey]
            const variance = counted === '' ? 0 : Number(counted) - line.quantity
            return <TableRow key={line.itemKey} sx={variance ? { backgroundColor: '#fff8e1' } : undefined}>
              <TableCell><Typography variant="body2" fontWeight={600}>{line.name || 'Unregistered product'}</Typography></TableCell>
              <TableCell>{line.gtin}</TableCell><TableCell>{line.lot || '—'}</TableCell>
              <TableCell>{line.expirationIso || '—'}</TableCell><TableCell align="right">{line.quantity}</TableCell>
              <TableCell><TextField size="small" type="number" value={counted ?? ''}
                inputProps={{ min: 0 }} onChange={event => setCounts(value => ({
                  ...value, [line.itemKey]: event.target.value
                }))} /></TableCell>
              <TableCell align="right"><Chip size="small" color={variance ? 'warning' : 'default'}
                label={variance > 0 ? `+${variance}` : variance} /></TableCell>
            </TableRow>
          })}</TableBody>
        </Table>
        {countPager}
        {!rows.length && <EmptyState>No active stock lines match this count.</EmptyState>}
      </CardContent></Card>
    </Stack>
  )
}

function Management({ state, run, setView }) {
  const [retiring, setRetiring] = useState(null)
  const [retireReason, setRetireReason] = useState('')
  const reorder = (state.reorder || []).filter(item => item.needsReorder)
  const catalog = state.catalog || []
  const quality = catalog.filter(item => item.qualityFollowUp)
  const { pageRows: reorderRows, pager: reorderPager } = usePagedRows(reorder)
  const { pageRows: catalogRows, pager: catalogPager } = usePagedRows(catalog)
  const estimated = reorder.reduce((sum, item) => sum + (item.estimatedCost || 0), 0)
  return (
    <Stack spacing={2}>
      <PageHeader title="Management"
        description="Plan replenishment, review catalog controls, and export decision-ready reports."
        actions={<Button variant="contained" startIcon={<DownloadRounded />}
          onClick={() => run(() => api.report(), 'HTML, CSV, and PDF reports exported')}>
          Export report package
        </Button>} />
      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', md: 'repeat(3, 1fr)' }, gap: 2 }}>
        <Card><CardContent><Typography color="text.secondary" variant="body2">Reorder lines</Typography>
          <Typography variant="h4">{reorder.length}</Typography></CardContent></Card>
        <Card><CardContent><Typography color="text.secondary" variant="body2">Estimated order cost</Typography>
          <Typography variant="h4">${estimated.toFixed(2)}</Typography></CardContent></Card>
        <Card><CardContent><Typography color="text.secondary" variant="body2">Catalog products</Typography>
          <Typography variant="h4">{catalog.length}</Typography></CardContent></Card>
      </Box>
      {quality.length > 0 && <Alert severity="warning"><b>{quality.length} catalog definition{quality.length === 1 ? '' : 's'} need follow-up.</b> Missing manufacturer, category, or descriptive GUDID data does not block receiving, but should be completed here.</Alert>}
      <Card><CardContent sx={{ p: 0 }}>
        <Box sx={{ p: 2.5 }}><Typography variant="h6">Replenishment plan</Typography>
          <Typography variant="body2" color="text.secondary">PAR values take precedence; other targets use consumption history.</Typography></Box>
        <Table size="small"><TableHead><TableRow><TableCell>Product</TableCell><TableCell>GTIN</TableCell>
          <TableCell align="right">On hand</TableCell><TableCell align="right">Target</TableCell>
          <TableCell align="right">Order qty</TableCell><TableCell>Basis</TableCell>
          <TableCell align="right">Est. cost</TableCell></TableRow></TableHead>
          <TableBody>{reorderRows.map(item => <TableRow key={item.gtin}>
            <TableCell>{item.name || item.gtin}</TableCell><TableCell>{item.gtin}</TableCell>
            <TableCell align="right">{item.onHand}</TableCell>
            <TableCell align="right">{item.parProvided ? item.par : item.suggestedPar}</TableCell>
            <TableCell align="right"><Chip color="warning" size="small" label={item.suggestedOrderQty} /></TableCell>
            <TableCell>{item.parProvided ? 'Configured PAR' : 'Consumption model'}</TableCell>
            <TableCell align="right">${(item.estimatedCost || 0).toFixed(2)}</TableCell>
          </TableRow>)}</TableBody></Table>{reorderPager}
        {!reorder.length && <EmptyState>No items currently need replenishment.</EmptyState>}
      </CardContent></Card>
      <Card><CardContent sx={{ p: 0 }}>
        <Box sx={{ p: 2.5 }}><Typography variant="h6">Catalog controls</Typography></Box>
        <Table size="small"><TableHead><TableRow><TableCell>Product</TableCell><TableCell>Manufacturer</TableCell>
          <TableCell>Category</TableCell><TableCell align="right">Unit price</TableCell>
          <TableCell align="right">PAR</TableCell><TableCell>Definition provenance</TableCell><TableCell>Quality</TableCell><TableCell>Actions</TableCell></TableRow></TableHead>
          <TableBody>{catalogRows.map(item => <TableRow key={item.gtin}><TableCell>{item.name}</TableCell>
            <TableCell>{item.manufacturer || '—'}</TableCell><TableCell>{item.category || '—'}</TableCell>
            <TableCell align="right">${(item.unitPrice || 0).toFixed(2)}</TableCell>
            <TableCell align="right">{item.par >= 0 ? item.par : 'Not set'}</TableCell>
            <TableCell>{item.active === false ? <Chip size="small" label="Retired" /> : <><Chip size="small" label={item.source || '—'} />
              <Typography variant="caption" display="block">{item.lookupUtc ? `Verified ${new Date(item.lookupUtc).toLocaleDateString()}` : 'No lookup timestamp'}</Typography>
              <Typography variant="caption" display="block">Approved by {item.approvedByWindowsAccount || 'legacy record'}</Typography></>}</TableCell>
            <TableCell>{item.qualityFollowUp ? <Chip size="small" color="warning" label="Needs follow-up" /> : <Chip size="small" color="success" label="Complete" />}</TableCell>
            <TableCell>{item.active !== false && <Button size="small" onClick={() => {
              sessionStorage.setItem('medsupply.registrationDraft', JSON.stringify(item)); setView('registration')
            }}>Edit</Button>}{item.active !== false && <Button size="small" color="error" onClick={() => {
              setRetiring(item); setRetireReason('')
            }}>Retire</Button>}</TableCell></TableRow>)}</TableBody></Table>{catalogPager}
      </CardContent></Card>
      <Dialog open={!!retiring} onClose={() => setRetiring(null)} fullWidth maxWidth="xs">
        <DialogTitle>Retire catalog product</DialogTitle><DialogContent dividers>
          <Typography variant="body2" sx={{ mb: 2 }}>{retiring?.name} ({retiring?.gtin})</Typography>
          <TextField autoFocus fullWidth label="Retirement reason" value={retireReason}
            onChange={event => setRetireReason(event.target.value)} /></DialogContent>
        <DialogActions><Button onClick={() => setRetiring(null)}>Cancel</Button><Button color="error"
          variant="contained" disabled={!retireReason.trim()} onClick={async () => {
            if (await run(() => api.retireProduct({ gtin: retiring.gtin, reason: retireReason }), 'Product retired'))
              setRetiring(null)
          }}>Retire</Button></DialogActions>
      </Dialog>
    </Stack>
  )
}

function Settings({ state, run }) {
  const initial = state.settings || {}
  const initialForm = Object.fromEntries(Object.entries(initial).map(([key, value]) => [key, String(value)]))
  const [form, setForm] = useState(() => Object.fromEntries(
    Object.entries(initial).map(([key, value]) => [key, String(value)])))
  const [distro, setDistro] = useState(() => (state.distro || []).join('\n'))
  useUnsavedGuard(JSON.stringify(form) !== JSON.stringify(initialForm)
    || distro !== (state.distro || []).join('\n'))
  const set = (key, value) => setForm(current => ({ ...current, [key]: value }))
  const save = () => run(() => api.settings(form), 'Settings saved')
  const chooseFolder = () => run(async () => {
    const result = await api.chooseFolder()
    if (result.cancelled) throw new Error('Folder selection cancelled')
  }, 'Shared folder changed')
  const numberField = (key, label, helper) => <TextField size="small" type="number" label={label}
    value={form[key] ?? ''} helperText={helper} onChange={event => set(key, event.target.value)} />
  return (
    <Stack spacing={2}>
      <PageHeader title="Settings" description="Configure this workstation and inventory planning behavior."
        actions={<Button variant="contained" onClick={save}>Save settings</Button>} />
      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', lg: '1fr 1fr' }, gap: 2 }}>
        <Card><CardContent><Typography variant="h6" gutterBottom>Workstation</Typography>
          <Stack spacing={2}>
            <TextField size="small" label="Device ID" value={form.deviceId ?? ''}
              onChange={event => set('deviceId', event.target.value)} />
            <TextField size="small" label="Authenticated Windows user" value={initial.actor ?? ''}
              disabled helperText="Derived from the signed-in Windows account; cannot be edited." />
            <TextField size="small" label="Operator name" value={initial.actorDisplayName ?? ''} disabled
              helperText="Bound to this Windows account during required first-time setup." />
            {numberField('scannerMinimumLength', 'Minimum scanner length', 'Reject shorter scanner input')}
            {numberField('scannerDefaultQuantity', 'Default received quantity', 'Initial quantity after each scan')}
            <FormControlLabel control={<Switch checked={form.scannerAutoFocus === 'true'}
              onChange={event => set('scannerAutoFocus', String(event.target.checked))} />} label="Auto-focus scanner fields" />
            <FormControlLabel control={<Switch checked={form.scannerSound === 'true'}
              onChange={event => set('scannerSound', String(event.target.checked))} />} label="Play confirmation sound" />
            <FormControlLabel control={<Switch checked={form.scannerAutoSubmit === 'true'}
              onChange={event => set('scannerAutoSubmit', String(event.target.checked))} />} label="Auto-submit reviewed scans" />
            <Divider />
            <Typography variant="body2" color="text.secondary">Shared OneDrive folder</Typography>
            <Typography variant="body2" sx={{ wordBreak: 'break-all' }}>{state.sharedRoot || 'Not configured'}</Typography>
            <Button startIcon={<FolderRounded />} variant="outlined" onClick={chooseFolder}>Change folder…</Button>
            <Button color="error" variant="outlined" onClick={() => api.shutdown()}>Quit Medical Supply</Button>
          </Stack>
        </CardContent></Card>
        <Card><CardContent><Typography variant="h6" gutterBottom>Inventory planning</Typography>
          <Stack spacing={2}>
            {numberField('staleDays', 'Stale inventory threshold (days)', 'Flags stock with no recent activity')}
            {numberField('reorderWindowDays', 'Usage history window (days)', 'Period used to calculate average consumption')}
            {numberField('reorderLeadDays', 'Supplier lead time (days)', 'Expected delivery lead time')}
            {numberField('reorderSafetyDays', 'Safety stock (days)', 'Additional usage buffer')}
            {numberField('reorderCoverageDays', 'Order coverage (days)', 'Target stock coverage after replenishment')}
          </Stack>
        </CardContent></Card>
        <Card><CardContent><Typography variant="h6" gutterBottom>FDA AccessGUDID</Typography>
          <FormControlLabel control={<Switch checked={form.gudidEnabled === 'true'}
            onChange={event => set('gudidEnabled', String(event.target.checked))} />}
            label="Use GUDID suggestions for unknown products" />
          <FormControlLabel control={<Switch checked={form.gudidAutoRegistration === 'true'}
            onChange={event => set('gudidAutoRegistration', String(event.target.checked))} />}
            label="Automatically register exact GUDID matches" />
          <FormControlLabel control={<Switch checked={form.compactMode === 'true'}
            onChange={event => set('compactMode', String(event.target.checked))} />}
            label="Compact daily-work layout" />
          <Typography variant="body2" color="text.secondary" sx={{ mt: 1, wordBreak: 'break-all' }}>
            {initial.gudidEndpoint}
          </Typography>
        </CardContent></Card>
        <Card><CardContent><Typography variant="h6" gutterBottom>Expiry distribution list</Typography>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
            Shared recipient data for future expiry notifications. Sending notifications is deferred beyond RC1.
          </Typography>
          <TextField fullWidth multiline minRows={4} label="One email address per line" value={distro}
            onChange={event => setDistro(event.target.value)} />
          <Button sx={{ mt: 2 }} variant="outlined" onClick={() => run(() => api.distro({ members: distro }),
            'Distribution list saved')}>Save distribution list</Button>
        </CardContent></Card>
      </Box>
      <Card><CardContent><Typography variant="h6" gutterBottom>Shared history policy</Typography>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>This audited policy applies to every workstation. Routine history is capped at 50 entries per lot; immutable events remain authoritative.</Typography>
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} alignItems={{ sm: 'center' }}>
          <TextField size="small" type="number" label="Retention days" defaultValue={state.historyRetentionDays || 730} id="history-retention" />
          <TextField size="small" type="number" label="Entries per lot" defaultValue={state.historyEntriesPerLot || 50} id="history-entries" inputProps={{ min: 1, max: 50 }} />
          <Button variant="outlined" onClick={() => run(() => api.sharedHistorySettings({
            historyRetentionDays: document.getElementById('history-retention').value,
            historyEntriesPerLot: document.getElementById('history-entries').value
          }), 'Shared history policy saved')}>Save shared policy</Button>
        </Stack>
      </CardContent></Card>
    </Stack>
  )
}

function IntegrationAdmin({ state, run }) {
  const integration = state.integration || {}
  const status = ({ NOT_CONFIGURED: 'Not configured', PUBLISHED_LOCALLY: 'Export generated locally',
    EXTERNALLY_REPORTED_SUCCESS: 'Processed successfully by external flow', EXTERNAL_STATUS_STALE: 'External status is stale' })[integration.status] || 'Status unavailable'
  return <Stack spacing={2}><PageHeader title="Integration status"
    description="Local CSV publication for the externally owned Power Automate and Dataverse workflow. The app has no Dataverse credentials." />
    <Alert severity={integration.status === 'EXTERNALLY_REPORTED_SUCCESS' ? 'success' : 'info'}>{status}</Alert>
    <Card><CardContent><Typography variant="h6" gutterBottom>Published projections</Typography>
      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', md: 'repeat(3, 1fr)' }, gap: 2 }}>
        {[['Active inventory', integration.activeRows, integration.activePath], ['Inactive inventory', integration.inactiveRows, integration.inactivePath],
          ['Routine history', integration.historyRows, integration.historyPath]].map(([label, count, path]) =>
          <Box key={label}><Typography variant="caption" color="text.secondary">{label}</Typography>
            <Typography variant="h5">{count ?? '—'} rows</Typography><Typography variant="caption" sx={{ wordBreak: 'break-all' }}>{path}</Typography></Box>)}
      </Box><Divider sx={{ my: 2 }} /><Typography variant="body2">Active checksum: <code>{integration.checksum || 'Unavailable'}</code></Typography>
      <Typography variant="body2">Newest source event: {integration.maximumEventUtc || 'None'}</Typography>
      <Button sx={{ mt: 2 }} variant="contained" onClick={() => run(() => api.republish(), 'Projections republished')}>Republish current projection</Button>
    </CardContent></Card></Stack>
}

function SessionReconciliation({ state }) {
  const [summary, setSummary] = useState(null)
  const [error, setError] = useState('')
  useEffect(() => { api.sessionSummary().then(setSummary).catch(e => setError(e.message)) }, [])
  return <Stack spacing={2}><PageHeader title="End shift" description="Review this Windows-account session before closing the application." />
    {error && <Alert severity="error">{error}</Alert>}
    <Card><CardContent>{!summary ? <Typography>Loading session…</Typography> : <>
      <Box sx={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit,minmax(150px,1fr))', gap: 2 }}>
        {[['Received units', summary.receivedUnits], ['Issued units', summary.issuedUnits], ['Adjustments', summary.adjustments],
          ['Pending writes', summary.pendingWrites], ['Audit errors', summary.auditErrors]].map(([label, value]) =>
          <Box key={label}><Typography variant="caption" color="text.secondary">{label}</Typography><Typography variant="h4">{value}</Typography></Box>)}
      </Box><Alert severity={summary.pendingWrites || summary.auditErrors ? 'warning' : 'success'} sx={{ mt: 2 }}>
        {summary.pendingWrites || summary.auditErrors ? 'Resolve pending writes or audit errors before relying on reconciliation.' : 'Session reconciliation is clear.'}
      </Alert><Button sx={{ mt: 2 }} variant="outlined" onClick={() => window.print()}>Print reconciliation</Button></>}
    </CardContent></Card></Stack>
}

function Registration({ state, run }) {
  const emptyRegistration = { gtin: '', name: '', manufacturer: '', category: '', unitPrice: '', par: '', notes: '', source: 'MANUAL' }
  const [form, setForm] = useState(() => {
    try {
      return { ...emptyRegistration, ...JSON.parse(sessionStorage.getItem('medsupply.registrationDraft') || '{}') }
    } catch (error) {
      return emptyRegistration
    }
  })
  const [lookupError, setLookupError] = useState('')
  useUnsavedGuard(Object.values(form).some(value => String(value || '').trim().length > 0))
  useEffect(() => {
    sessionStorage.setItem('medsupply.registrationDraft', JSON.stringify(form))
  }, [form])
  const set = (k, v) => setForm(f => ({ ...f, [k]: v }))
  const lookup = async () => {
    setLookupError('')
    try {
      const r = await api.gudid({ gtin: form.gtin })
      if (r.lookupFailed) throw new Error(r.error || 'GUDID lookup failed')
      if (r.enabled && r.found) setForm(f => ({ ...f, name: r.name || f.name, manufacturer: r.manufacturer || f.manufacturer, category: r.category || f.category, source: 'GUDID' }))
      if (r.enabled && !r.found) setLookupError('No GUDID record was found for this GTIN.')
    } catch (e) { setLookupError(e.message) }
  }
  const save = () => run(async () => {
    await api.register({
      ...form,
      unitPrice: form.unitPrice || '0',
      par: form.par === '' ? '-1' : form.par,
      source: form.source === 'GUDID' ? 'GUDID' : 'MANUAL'
    })
    sessionStorage.removeItem('medsupply.registrationDraft')
    setForm(emptyRegistration)
  }, 'Saved')
  const categories = [...new Set((state.catalog || []).map(c => c.category).filter(Boolean))]
  return (
    <Stack spacing={2}>
    <PageHeader title="Product registration"
      description="Create or maintain catalog records, PAR levels, pricing, and product classification." />
    <Card><CardContent>
      <Typography variant="h6" gutterBottom>Register / update product</Typography>
      {lookupError && <Alert severity="warning" sx={{ mb: 2 }}>{lookupError}</Alert>}
      <Stack spacing={1} sx={{ maxWidth: 520 }}>
        <Stack direction="row" spacing={1}>
          <TextField fullWidth size="small" label="GTIN" value={form.gtin} onChange={e => set('gtin', e.target.value)} />
          <Button onClick={lookup}>GUDID lookup</Button>
        </Stack>
        <Alert severity={form.source === 'GUDID' ? 'success' : 'info'}>
          Definition source: <b>{form.source === 'GUDID' ? 'FDA AccessGUDID' : 'Manual entry'}</b>
        </Alert>
        <TextField size="small" label="Name" value={form.name} onChange={e => set('name', e.target.value)} />
        <TextField size="small" label="Manufacturer" value={form.manufacturer} onChange={e => set('manufacturer', e.target.value)} />
        <TextField size="small" label="Category" value={form.category} onChange={e => set('category', e.target.value)}
          helperText={categories.length ? `Existing: ${categories.join(', ')}` : ''} />
        <Stack direction="row" spacing={1}>
          <TextField size="small" label="Unit price" value={form.unitPrice} onChange={e => set('unitPrice', e.target.value)} />
          <TextField size="small" label="PAR (blank = none)" value={form.par} onChange={e => set('par', e.target.value)} />
        </Stack>
        <TextField size="small" label="Notes" value={form.notes} onChange={e => set('notes', e.target.value)} />
        <Button variant="contained" onClick={save}>Save product</Button>
      </Stack>
    </CardContent></Card>
    </Stack>
  )
}

function Labels({ state }) {
  const [urls, setUrls] = useState({})
  const rows = (state.stock || []).filter(line => line.active).sort((a, b) =>
    (a.category || 'Uncategorized').localeCompare(b.category || 'Uncategorized')
      || (a.name || a.gtin).localeCompare(b.name || b.gtin)
      || a.lot.localeCompare(b.lot))
  const groups = rows.reduce((result, line) => {
    const category = line.category || 'Uncategorized'
    if (!result[category]) result[category] = []
    result[category].push(line)
    return result
  }, {})
  useEffect(() => {
    let cancelled = false
    const stock = (state.stock || []).filter(line => line.active)
    Promise.all(stock.map(line => QRCode.toDataURL(`MSITEM:${line.itemKey}`, { margin: 1, width: 96 })
      .then(url => [line.itemKey, url]))).then(pairs => {
        if (!cancelled) setUrls(Object.fromEntries(pairs))
      })
    return () => { cancelled = true }
  }, [state.stock])
  return (
    <Box>
      <Box className="ledger-screen-only">
        <PageHeader title="Paper count ledger"
          description="Print the complete category-sorted inventory, record counts while away from the workstation, then scan row QR codes in Inventory Count."
          actions={<Button variant="contained" onClick={() => window.print()}>Print inventory ledger</Button>} />
        <Alert severity="info" sx={{ mb: 2 }}>
          Write the physical count and variance on paper. Back at the workstation, open Inventory Count and scan each changed row.
        </Alert>
      </Box>
      <Box className="ledger-print">
        <Box sx={{ mb: 2 }}>
          <Typography variant="h5">Medical Supply Inventory Count Ledger</Typography>
          <Typography variant="body2">Printed {new Date().toLocaleString()} · {rows.length} active stock lines</Typography>
          <Typography variant="caption">Location / team: ____________________  Counter: ____________________  Date: __________</Typography>
        </Box>
        {Object.entries(groups).map(([category, lines]) => <Box key={category}
          sx={{ mb: 2, breakInside: 'avoid-page' }}>
          <Typography variant="subtitle1" fontWeight={800} sx={{ px: 1, py: .5,
            bgcolor: '#e8eaf6', border: '1px solid #9fa8da' }}>{category}</Typography>
          <Table size="small" sx={{ '& td, & th': { border: '1px solid #9ca3af', py: .4, px: .7 } }}>
            <TableHead><TableRow><TableCell sx={{ width: 64 }}>Lookup</TableCell>
              <TableCell>Product / GTIN</TableCell><TableCell>Lot</TableCell><TableCell>Expiration</TableCell>
              <TableCell align="right">System</TableCell><TableCell sx={{ width: 90 }}>Counted</TableCell>
              <TableCell sx={{ width: 80 }}>Delta</TableCell><TableCell sx={{ width: 70 }}>Initials</TableCell>
            </TableRow></TableHead>
            <TableBody>{lines.map(line => <TableRow key={line.itemKey}>
              <TableCell>{urls[line.itemKey] && <img src={urls[line.itemKey]} width="52" height="52" alt="QR lookup" />}</TableCell>
              <TableCell><Typography variant="body2" fontWeight={700}>{line.name || 'Unregistered product'}</Typography>
                <Typography variant="caption">{line.gtin}</Typography></TableCell>
              <TableCell>{line.lot || '—'}</TableCell><TableCell>{line.expirationIso || '—'}</TableCell>
              <TableCell align="right">{line.quantity}</TableCell><TableCell></TableCell>
              <TableCell></TableCell><TableCell></TableCell>
            </TableRow>)}</TableBody>
          </Table>
        </Box>)}
      </Box>
      {!rows.length && <Card><EmptyState>No active inventory is available for the ledger.</EmptyState></Card>}
    </Box>
  )
}

function Diagnostics({ state, run }) {
  const reliability = state.reliability || {}
  return (
    <Card><CardContent>
      <Typography variant="h6" gutterBottom>Diagnostics</Typography>
      <Typography variant="body2">Shared root: {state.sharedRoot || '(not set)'}</Typography>
      <Typography variant="body2">Events: {state.eventCount} · Pending: {state.pendingCount}</Typography>
      <Typography variant="body2">Version: {state.applicationVersion || 'unknown'} · Channel: pre-release</Typography>
      <Alert severity={state.inventoryLedgerReady ? 'success' : 'warning'} sx={{ my: 2 }}>
        <b>Dataverse inventory export:</b> {state.inventoryLedgerReady ? 'Ready' : 'Needs attention'}<br />
        <span style={{ overflowWrap: 'anywhere' }}>{state.inventoryLedgerPath || 'Configure the shared folder first.'}</span>
        {state.inventoryLedgerWarning && <><br />{state.inventoryLedgerWarning}</>}
      </Alert>
      <Alert severity={reliability.healthy ? 'success' : 'warning'} sx={{ my: 2 }}>
        <b>Backup and OneDrive health:</b> {reliability.healthy ? 'Local coverage checks passed' : 'Review required'}<br />
        Events: {reliability.eventDirectoryPresent ? 'covered' : 'missing'} · Users: {reliability.onboardingCovered ? 'covered' : 'missing'} ·
        Projection: {reliability.projectionCovered ? 'covered' : 'missing'} · Checkpoint: {reliability.checkpointPresent ? 'present' : 'missing'} ·
        Conflict copies: {reliability.conflictCopies ?? 0}
        {(reliability.warnings || []).map(warning => <Typography key={warning} variant="body2">{warning}</Typography>)}
      </Alert>
      <Typography variant="body2">GUDID enabled: {String(state.gudidEnabled)}</Typography>
      <Typography variant="body2" color="error" sx={{ whiteSpace: 'pre-wrap' }}>
        {(state.errors || []).join('\n')}
      </Typography>
    </CardContent></Card>
  )
}

createRoot(document.getElementById('root')).render(<AppErrorBoundary><App /></AppErrorBoundary>)
