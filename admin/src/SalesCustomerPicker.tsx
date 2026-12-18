import { useState } from "react";
import { Alert, Button, MenuItem, Stack, TextField, Typography } from "@mui/material";
import { ApiFailure } from "./api";
import type { Api, Customer } from "./Commerce";
import type { Actor } from "./dashboard";

export function SalesCustomerPicker({ api, actor, disabled, onSelect, onInvited }: {
  api: Api; actor: Actor; disabled: boolean; onSelect: (customer: Customer | null) => void; onInvited: () => void;
}) {
  const [email, setEmail] = useState(""), [name, setName] = useState("");
  const [country, setCountry] = useState(actor.country ?? "MX");
  const [customer, setCustomer] = useState<Customer | null>(null);
  const [missing, setMissing] = useState(false), [sent, setSent] = useState(false);
  const [busy, setBusy] = useState(false), [error, setError] = useState("");
  const [requestId, setRequestId] = useState(() => crypto.randomUUID());
  const validEmail = /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim());
  function reset() { setMissing(false); setSent(false); setError(""); setCustomer(null); onSelect(null); setRequestId(crypto.randomUUID()); }
  async function search() {
    setBusy(true); setError(""); setMissing(false); setSent(false); setCustomer(null); onSelect(null);
    try {
      const value = await api<Customer>("/v1/admin/commerce/sales/customer", "POST", { email });
      setCustomer(value); onSelect(value);
    } catch (e) {
      if (e instanceof ApiFailure && e.code === "SALES_EMAIL_NOT_FOUND") setMissing(true);
      else setError(e instanceof Error ? e.message : "No se pudo buscar al cliente");
    } finally { setBusy(false); }
  }
  async function invite() {
    setBusy(true); setError("");
    try {
      await api("/v1/admin/commerce/invitations", "POST", { id: requestId, email, name, country, kind: "CUSTOMER", parent: actor.subject });
      setSent(true); onInvited();
    } catch (e) { setError(e instanceof Error ? e.message : "No se pudo enviar la invitación"); }
    finally { setBusy(false); }
  }
  return <Stack spacing={2}>
    <TextField label="Correo electrónico del cliente" type="email" value={email} disabled={disabled || busy}
      inputProps={{ maxLength: 254 }} onChange={e => { setEmail(e.target.value); reset(); }}
      onKeyDown={e => { if (e.key === "Enter" && validEmail && !busy && !disabled) { e.preventDefault(); void search(); } }} />
    <Button disabled={disabled || busy || !validEmail} onClick={() => void search()}>{busy ? "Consultando…" : "Buscar cliente por correo"}</Button>
    {error && <Alert severity="error">{error}</Alert>}
    {customer && <Alert severity="success">{customer.name} · {customer.email} · {customer.country}. {customer.seller !== actor.subject ? "La venta quedará a tu nombre y el cliente conservará su cartera actual." : "Cliente seleccionado."}</Alert>}
    {missing && !sent && <>
      <Alert severity="info">No existe una cuenta con ese correo. Invítalo a registrarse para poder completar la venta.</Alert>
      <TextField label="Nombre del cliente" value={name} disabled={busy || disabled} inputProps={{ maxLength: 120 }} onChange={e => { setName(e.target.value); setRequestId(crypto.randomUUID()); }} />
      {actor.role === "SUPERADMIN" && <TextField select label="País del cliente" value={country} disabled={busy || disabled} onChange={e => { setCountry(e.target.value); setRequestId(crypto.randomUUID()); }}>
        <MenuItem value="MX">México</MenuItem><MenuItem value="CL">Chile</MenuItem>
      </TextField>}
      <Button disabled={busy || disabled || !name.trim()} onClick={() => void invite()}>Enviar invitación de registro</Button>
    </>}
    {sent && <Alert severity="success">Invitación enviada. Cuando complete el registro, vuelve a buscar su correo. Todavía no se ha registrado ningún cobro ni se han concedido días.</Alert>}
    <Typography variant="body2">Puedes venderle a una persona de otra cartera. Esta búsqueda no muestra sus ventas anteriores ni cambia su vendedor asignado.</Typography>
  </Stack>;
}
