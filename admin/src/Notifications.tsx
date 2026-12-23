import { useEffect, useRef, useState } from "react";
import { Alert, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, TextField, Typography } from "@mui/material";
import { PageHeading, Panel } from "./DashboardUI";
import type { Api } from "./Commerce";
import type { Actor } from "./dashboard";

type Preview = { accounts: number; devices: number };
type Job = { id: string; title: string; body: string; email: string | null; createdAt: number; total: number; queued: number; sending: number; sent: number; failed: number; unknown: number; skipped: number };

export function Notifications({ api, actor }: { api: Api; actor: Actor }) {
  const [available, setAvailable] = useState(false), [loaded, setLoaded] = useState(false);
  const [mode, setMode] = useState("ALL"), [email, setEmail] = useState("");
  const [title, setTitle] = useState(""), [body, setBody] = useState("");
  const [jobs, setJobs] = useState<Job[]>([]), [preview, setPreview] = useState<Preview | null>(null);
  const [busy, setBusy] = useState(false), [confirm, setConfirm] = useState(false);
  const [error, setError] = useState(""), [notice, setNotice] = useState("");
  const requestId = useRef(crypto.randomUUID());
  const revision = useRef(0);
  function changed() { revision.current++; requestId.current = crypto.randomUUID(); setPreview(null); setError(""); setNotice(""); }
  useEffect(() => {
    let active = true;
    async function load() {
      try {
        const [status, history] = await Promise.all([api<{ available: boolean }>("/v1/admin/notifications/status"), api<Job[]>("/v1/admin/notifications")]);
        if (active) { setAvailable(status.available); setJobs(history); setLoaded(true); }
      } catch (e) { if (active) { setError(e instanceof Error ? e.message : "No se pudieron cargar los mensajes"); setLoaded(true); } }
    }
    void load();
    const timer = window.setInterval(() => { if (!document.hidden) void load(); }, 10000);
    return () => { active = false; window.clearInterval(timer); };
  }, [api]);
  const valid = title.trim().length > 0 && body.trim().length > 0 && (mode === "ALL" || /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim()));
  async function review() {
    const current = revision.current;
    setBusy(true); setError(""); setNotice("");
    try {
      const result = await api<Preview>("/v1/admin/notifications/preview", "POST", { email: mode === "ONE" ? email.trim() : null });
      if (current !== revision.current) return;
      setPreview(result);
      if (result.devices > 0) setConfirm(true);
    } catch (e) { setError(e instanceof Error ? e.message : "No se pudo revisar el envío"); }
    finally { setBusy(false); }
  }
  async function send() {
    setBusy(true); setError("");
    try {
      const result = await api<Job>("/v1/admin/notifications", "POST", { id: requestId.current, title, body, email: mode === "ONE" ? email.trim() : null });
      setJobs(old => [result, ...old.filter(job => job.id !== result.id)].slice(0, 20));
      setConfirm(false); setNotice("Envío guardado. Puedes seguir su avance en Mensajes recientes.");
      // A lost HTTP response keeps the same ID; a successful send starts a new draft.
      setTitle(""); setBody(""); setPreview(null); requestId.current = crypto.randomUUID();
    } catch (e) { setError(e instanceof Error ? e.message : "No se pudo guardar el envío"); }
    finally { setBusy(false); }
  }
  return <>
    <PageHeading eyebrow="comunicación con tus usuarios" title="Notificaciones" description="Envía un mensaje a una cuenta o a los usuarios dentro de tu alcance. No requiere que tengan Premium activo." />
    <Stack spacing={3}>
      {error && <Alert severity="error" onClose={() => setError("")}>{error}</Alert>}
      {notice && <Alert severity="success">{notice}</Alert>}
      {loaded && !available && <Alert severity="info">El envío de notificaciones todavía no está disponible. Contacta al responsable del panel.</Alert>}
      <Panel title="Nuevo mensaje">
        <Stack spacing={2}>
          <TextField select label="Destinatarios" value={mode} disabled={busy} onChange={e => { setMode(e.target.value); changed(); }}>
            <MenuItem value="ALL">{actor.role === "SUPERADMIN" ? "Todos los usuarios de la app" : "Todos los usuarios dentro de mi alcance"}</MenuItem>
            <MenuItem value="ONE">Una cuenta por correo</MenuItem>
          </TextField>
          {mode === "ONE" && <TextField label="Correo de la cuenta" type="email" value={email} disabled={busy} inputProps={{ maxLength: 254 }} onChange={e => { setEmail(e.target.value); changed(); }} />}
          <TextField label="Título" value={title} disabled={busy} inputProps={{ maxLength: 80 }} helperText={`${title.length}/80`} onChange={e => { setTitle(e.target.value); changed(); }} />
          <TextField label="Mensaje" value={body} disabled={busy} multiline minRows={3} inputProps={{ maxLength: 500 }} helperText={`${body.length}/500`} onChange={e => { setBody(e.target.value); changed(); }} />
          <Typography variant="body2" color="text.secondary">Solo se incluyen dispositivos que hayan permitido notificaciones y registrado su conexión recientemente. Una cuenta puede tener varios dispositivos.</Typography>
          {preview?.devices === 0 && <Alert severity="info">No hay dispositivos disponibles para ese destino dentro de tu alcance.</Alert>}
          <Button disabled={!available || busy || !valid} onClick={() => void review()}>{busy ? "Comprobando…" : "Revisar envío"}</Button>
        </Stack>
      </Panel>
      <Panel title="Mensajes recientes">
        <Stack spacing={2}>
          {!jobs.length && <Typography color="text.secondary">Todavía no has enviado mensajes.</Typography>}
          {jobs.map(job => <Stack key={job.id} spacing={1} sx={{ borderBottom: "1px solid", borderColor: "divider", pb: 2 }}>
            <Typography variant="h6">{job.title}</Typography><Typography sx={{ whiteSpace: "pre-wrap", overflowWrap: "anywhere" }}>{job.body}</Typography>
            <Typography variant="body2" color="text.secondary">{job.email ?? "Usuarios dentro de tu alcance"} · {new Date(job.createdAt).toLocaleString("es-MX")}</Typography>
            <Stack direction="row" spacing={1} useFlexGap flexWrap="wrap">
              <Chip label={`${job.sent} aceptados`} color="success" variant="outlined" />
              {job.queued + job.sending > 0 && <Chip label={`${job.queued + job.sending} pendientes`} variant="outlined" />}
              {job.failed > 0 && <Chip label={`${job.failed} fallidos`} color="error" variant="outlined" />}
              {job.unknown > 0 && <Chip label={`${job.unknown} sin confirmar`} color="warning" variant="outlined" />}
              {job.skipped > 0 && <Chip label={`${job.skipped} omitidos`} variant="outlined" />}
            </Stack>
          </Stack>)}
          <Typography variant="body2" color="text.secondary">Aceptado significa que el servicio recibió el mensaje; no confirma que se haya mostrado o leído. Los envíos sin confirmar no se repiten automáticamente.</Typography>
        </Stack>
      </Panel>
    </Stack>
    <Dialog open={confirm} onClose={() => { if (!busy) setConfirm(false); }} fullWidth maxWidth="sm">
      <DialogTitle>Enviar notificación</DialogTitle>
      <DialogContent><Stack spacing={2}>
        <Typography>{preview?.accounts} cuenta(s) · {preview?.devices} dispositivo(s). El alcance se volverá a comprobar al guardar.</Typography>
        <Typography variant="h6">{title}</Typography><Typography sx={{ whiteSpace: "pre-wrap", overflowWrap: "anywhere" }}>{body}</Typography>
        {error && <Alert severity="error">{error}</Alert>}
      </Stack></DialogContent>
      <DialogActions><Button disabled={busy} onClick={() => setConfirm(false)}>Volver</Button><Button disabled={busy} onClick={() => void send()}>{busy ? "Guardando…" : "Enviar ahora"}</Button></DialogActions>
    </Dialog>
  </>;
}
