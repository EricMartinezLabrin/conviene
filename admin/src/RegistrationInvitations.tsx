import { useEffect, useState } from "react";
import { Alert, Button, Checkbox, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem, Stack, TextField, Typography } from "@mui/material";
import { EmptyState, Panel, Status } from "./DashboardUI";
import { dateTime, roleNames, type Actor } from "./dashboard";
import type { Api } from "./Commerce";

type TeamMember = { subject: string; name: string; role: string; country: string; active: boolean };
type Invitation = { id: string; email: string; name: string; country: string; kind: string; status: string; createdAt: number; expiresAt?: number | null; canRetry: boolean };
const states: Record<string, string> = { DRAFT: "Envío sin confirmar", PENDING: "Pendiente de registro", ACCEPTED: "Registro completado", EXPIRED: "Invitación vencida", BLOCKED: "Requiere revisión del superadmin" };

export function InvitationDialog({ api, actor, team, kind, open, onClose, onSent }: {
  api: Api; actor: Actor; team: TeamMember[]; kind: "CUSTOMER" | "SELLER"; open: boolean; onClose: () => void; onSent: (existing: boolean) => void;
}) {
  const initial = () => ({ id: crypto.randomUUID(), email: "", name: "", country: actor.country ?? "MX", kind: kind as string, parent: actor.subject });
  const [input, setInput] = useState(initial);
  const [existing, setExisting] = useState(false);
  const [busy, setBusy] = useState(false), [error, setError] = useState("");
  useEffect(() => { if (open) { setInput(initial()); setExisting(false); setError(""); } }, [open]);
  const change = (values: Partial<typeof input>) => setInput(old => ({ ...old, ...values, id: crypto.randomUUID() }));
  async function send() {
    setBusy(true); setError("");
    try {
      if (existing) await api("/v1/admin/commerce/team/existing", "POST", { email: input.email, role: input.kind, country: input.country, parent: input.parent });
      else await api("/v1/admin/commerce/invitations", "POST", input);
      onSent(existing);
    }
    catch (e) { setError(e instanceof Error ? e.message : "No se pudo enviar la invitación"); }
    finally { setBusy(false); }
  }
  return <Dialog open={open} onClose={() => { if (!busy) onClose(); }} fullWidth maxWidth="sm">
    <DialogTitle>{kind === "CUSTOMER" ? "Invitar cliente" : existing ? "Agregar cuenta existente al equipo" : "Invitar miembro"}</DialogTitle>
    <DialogContent><Stack spacing={2} sx={{ pt: 1 }}>
      {error && <Alert severity="error">{error}</Alert>}
      {kind !== "CUSTOMER" && <FormControlLabel control={<Checkbox checked={existing} disabled={busy} onChange={e => { setExisting(e.target.checked); setError(""); }} />} label="La persona ya tiene una cuenta en Conviene" />}
      <Typography>{existing ? "Usaremos su cuenta actual. Al confirmar tendrá acceso al equipo; no se enviará un correo de registro ni se cambiará su cartera de clientes." : "Enviaremos un correo para que la persona acepte la invitación y termine su registro de forma segura."}</Typography>
      {!existing && <TextField label="Nombre" value={input.name} required disabled={busy} inputProps={{ maxLength: 120 }} onChange={e => change({ name: e.target.value })} />}
      <TextField label="Correo electrónico" type="email" value={input.email} required disabled={busy} inputProps={{ maxLength: 254 }} onChange={e => change({ email: e.target.value })} />
      {actor.role === "SUPERADMIN" && <>
        {kind !== "CUSTOMER" && <TextField select label="Rango" value={input.kind} disabled={busy} onChange={e => change({ kind: e.target.value, parent: actor.subject })}>
          {["SELLER", "LEADER"].map(role => <MenuItem key={role} value={role}>{roleNames[role as keyof typeof roleNames]}</MenuItem>)}
        </TextField>}
        <TextField select label="País" value={input.country} disabled={busy} onChange={e => change({ country: e.target.value, parent: actor.subject })}>
          {["MX", "CL"].map(country => <MenuItem key={country} value={country}>{country}</MenuItem>)}
        </TextField>
        {input.kind === "SELLER" && <TextField select label="Superior directo" value={input.parent} disabled={busy} onChange={e => change({ parent: e.target.value })}>
          <MenuItem value={actor.subject}>Yo · Superadmin</MenuItem>
          {team.filter(m => m.role === "LEADER" && m.active && m.country === input.country).map(m => <MenuItem key={m.subject} value={m.subject}>{m.name}</MenuItem>)}
        </TextField>}
      </>}
      {actor.role !== "SUPERADMIN" && <Typography>País: {actor.country}. {kind === "CUSTOMER" ? "Se agregará a tu cartera." : "Se agregará como vendedor de tu equipo."}</Typography>}
      <Alert severity="info">{existing ? "El rango y el equipo se asignan al confirmar." : "La invitación vence en 30 días. "}{kind === "CUSTOMER" ? "Después del registro podrás cargarle días desde una venta o regalo en el admin." : " Ser miembro del equipo no convierte a la persona en cliente de la app."}</Alert>
    </Stack></DialogContent>
    <DialogActions><Button disabled={busy} onClick={onClose}>Cancelar</Button>
      <Button disabled={busy || (!existing && !input.name.trim()) || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(input.email.trim())} onClick={() => void send()}>{busy ? "Confirmando…" : existing ? "Agregar al equipo" : "Enviar invitación"}</Button>
    </DialogActions>
  </Dialog>;
}

export function InvitationHistory({ api, kind, revision, onRefresh }: { api: Api; kind: "CUSTOMER" | "TEAM"; revision: number; onRefresh: () => Promise<void> }) {
  const [items, setItems] = useState<Invitation[]>([]), [error, setError] = useState(""), [busy, setBusy] = useState(false);
  async function refresh() {
    setBusy(true); setError("");
    try { setItems(await api<Invitation[]>("/v1/admin/commerce/invitations")); await onRefresh(); }
    catch (e) { setError(e instanceof Error ? e.message : "No se pudieron consultar las invitaciones"); }
    finally { setBusy(false); }
  }
  useEffect(() => { void refresh(); const timer = window.setInterval(() => void refresh(), 60000); return () => window.clearInterval(timer); }, [api, revision, kind]);
  const rows = items.filter(i => kind === "CUSTOMER" ? i.kind === "CUSTOMER" : i.kind !== "CUSTOMER");
  return <Panel title="Invitaciones de registro" eyebrow="altas por correo" tone="lilac" action={<Button disabled={busy} onClick={() => void refresh()}>Actualizar invitaciones</Button>}>
    <Stack spacing={2} sx={{ p: 2 }}>
      {error && <Alert severity="error">{error}</Alert>}
      <Typography>Al terminar el registro, la cuenta se vincula automáticamente. La actualización puede tardar un minuto.</Typography>
      {rows.length ? rows.map(i => <Stack key={i.id} spacing={1} sx={{ borderBottom: "1px solid", borderColor: "divider", pb: 2 }}>
        <Typography sx={{ overflowWrap: "anywhere" }}>{i.name} · {i.email}</Typography>
        <Typography variant="body2">{i.country} · {i.kind === "CUSTOMER" ? "Cliente" : roleNames[i.kind as keyof typeof roleNames]} · {dateTime(i.createdAt)}</Typography>
        <Status label={states[i.status] ?? i.status} tone={i.status === "ACCEPTED" ? "green" : "pink"} />
        {i.expiresAt && i.status === "PENDING" ? <Typography variant="body2">Vence: {dateTime(i.expiresAt)}</Typography> : null}
        {i.status === "DRAFT" && i.canRetry && <Button disabled={busy} onClick={() => {
          setBusy(true); setError("");
          void api(`/v1/admin/commerce/invitations/${i.id}/retry`, "POST", {}).then(refresh).catch(e => { setError(e instanceof Error ? e.message : "No se pudo reintentar"); setBusy(false); });
        }}>Reintentar envío</Button>}
      </Stack>) : <EmptyState title={busy ? "Consultando invitaciones" : "Sin invitaciones"} description="Invita por correo a las personas que aún no tienen cuenta." icon="users" />}
    </Stack>
  </Panel>;
}
