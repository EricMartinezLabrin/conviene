import { useEffect, useState } from "react";
import { Alert, Button, Checkbox, FormControlLabel, MenuItem, Stack, TextField, Typography } from "@mui/material";
import type { Api } from "./Commerce";
import { EmptyState, Metric, PageHeading, Panel } from "./DashboardUI";
import { money, type Actor } from "./dashboard";

type Totals = { currency: string; received: string; sales: number; gifts: number; days: number };
type Daily = { day: string; currency: string; received: string; sales: number };
type Statistics = { totals: Totals[]; daily: Daily[] };
type Member = { subject: string; name: string; country: string };
const localDate = (date: Date) => date.toLocaleDateString("en-CA");

export function SalesStatisticsPanel({ api, actor, team }: { api: Api; actor: Actor; team: Member[] }) {
  const [start, setStart] = useState(() => { const date = new Date(); date.setDate(date.getDate() - 29); return localDate(date); });
  const [end, setEnd] = useState(() => localDate(new Date()));
  const [country, setCountry] = useState(""), [seller, setSeller] = useState(""), [ignoreMine, setIgnoreMine] = useState(false);
  const [data, setData] = useState<Statistics | null>(null), [error, setError] = useState(""), [busy, setBusy] = useState(false);
  const [revision, setRevision] = useState(0);
  // Filters are applied together with Consultar; an obsolete result is cleared when any filter changes.
  const [query, setQuery] = useState(() => ({ start, end, country, seller, ignoreMine }));
  useEffect(() => {
    let current = true;
    setBusy(true); setError(""); setData(null);
    const from = +new Date(`${query.start}T00:00:00`);
    const until = new Date(`${query.end}T00:00:00`); until.setDate(until.getDate() + 1);
    if (!Number.isFinite(from) || !Number.isFinite(+until) || +until <= from) {
      setError("Revisa las fechas"); setBusy(false); return;
    }
    const params = new URLSearchParams({ from: String(from), until: String(+until) });
    if (actor.role === "SUPERADMIN") {
      if (query.country) params.set("country",query.country);
      if (query.seller) params.set("seller",query.seller);
      if (query.ignoreMine) params.set("ignoreMine","true");
    }
    void api<Statistics>(`/v1/admin/commerce/sales/statistics?${params}`).then(value => { if(current) setData(value); })
      .catch(e => { if(current) setError(e instanceof Error ? e.message : "No se pudieron consultar las estadísticas"); })
      .finally(() => { if(current) setBusy(false); });
    return () => { current = false; };
  }, [api, actor.role, actor.subject, query, revision]);
  function changed() { setData(null); setError(""); }
  return <Stack spacing={3}>
    <PageHeading eyebrow="resultados comerciales" title="Estadísticas de ventas" tone="blue"
      description={actor.role === "SUPERADMIN" ? "Ventas de todos los países y equipos. Filtra para revisar su aportación." : `Ventas de ${actor.country === "CL" ? "Chile" : "México"}, de todos los equipos del país. Las ventas del superadmin están excluidas.`} />
    <Panel title="Periodo y alcance" tone="blue">
      <div className="filter-bar">
        <TextField label="Desde" type="date" value={start} disabled={busy} onChange={e => { setStart(e.target.value); changed(); }} />
        <TextField label="Hasta · incluido" type="date" value={end} disabled={busy} onChange={e => { setEnd(e.target.value); changed(); }} />
        {actor.role === "SUPERADMIN" && <>
          <TextField select label="País de la venta" value={country} disabled={busy} onChange={e => { setCountry(e.target.value); changed(); }}>
            <MenuItem value="">Todos los países</MenuItem><MenuItem value="MX">México</MenuItem><MenuItem value="CL">Chile</MenuItem>
          </TextField>
          <TextField select label="Miembro que registró la venta" value={seller} disabled={busy} onChange={e => { setSeller(e.target.value); changed(); }}>
            <MenuItem value="">Todos los miembros</MenuItem><MenuItem value={actor.subject}>Mis ventas</MenuItem>
            {team.filter(member => member.subject !== actor.subject).map(member => <MenuItem key={member.subject} value={member.subject}>{member.name} · {member.country}</MenuItem>)}
          </TextField>
          <FormControlLabel label="Ignorar mis ventas" control={<Checkbox checked={ignoreMine} disabled={busy} onChange={e => { setIgnoreMine(e.target.checked); changed(); }} />} />
        </>}
        <Button disabled={busy} onClick={() => { setQuery({ start,end,country,seller,ignoreMine }); setRevision(v => v + 1); }}>{busy ? "Consultando…" : "Consultar"}</Button>
      </div>
      <Typography sx={{ p: 2 }} variant="body2">Sin registros anulados. Importes separados por moneda. El periodo usa tu hora local; la gráfica agrupa por día UTC.</Typography>
    </Panel>
    {error && <Alert severity="error">{error}</Alert>}
    <div className="metrics-grid">
      <Metric label="Cobros recibidos" icon="wallet" value={data ? data.totals.length ? <span className="currency-values">{data.totals.map(total => <span key={total.currency}><small>{total.currency}</small>{money(total.received,total.currency)}</span>)}</span> : "0" : "—"} detail="Importes separados por moneda" />
      <Metric label="Ventas" value={data ? data.totals.reduce((sum,total) => sum + total.sales,0) : "—"} detail="Ventas pagadas vigentes" tone="blue" />
      <Metric label="Regalos" value={data ? data.totals.reduce((sum,total) => sum + total.gifts,0) : "—"} detail="Concesiones sin cobro" tone="lilac" />
      <Metric label="Días otorgados" value={data ? data.totals.reduce((sum,total) => sum + total.days,0) : "—"} detail="Ventas y regalos" tone="orange" />
    </div>
    <Panel title="Cobros por día" eyebrow="evolución del periodo completo" tone="blue">
      {!data?.daily.length ? <EmptyState title={busy ? "Consultando estadísticas" : "Sin resultados"} description="Consulta un periodo con ventas para ver su evolución." icon="chart" /> :
        <Stack spacing={3} sx={{ p: 3 }}>{data.totals.map(total => <SalesChart key={total.currency} currency={total.currency} rows={data.daily.filter(row => row.currency === total.currency)} start={query.start} end={query.end} />)}</Stack>}
    </Panel>
  </Stack>;
}

function SalesChart({ currency, rows: recorded, start, end }: { currency: string; rows: Daily[]; start: string; end: string }) {
  const first=+new Date(`${start}T00:00:00`), last=new Date(`${end}T00:00:00`); last.setDate(last.getDate()+1);
  const from=+new Date(`${new Date(first).toISOString().slice(0,10)}T00:00:00Z`);
  const until=+new Date(`${new Date(+last-1).toISOString().slice(0,10)}T00:00:00Z`);
  const byDay=new Map(recorded.map(row => [row.day,row]));
  const rows: Daily[]=[];
  for(let time=from;time<=until;time+=86400000) {
    const day=new Date(time).toISOString().slice(0,10);
    rows.push(byDay.get(day) ?? { day,currency,received:"0",sales:0 });
  }
  const max = Math.max(1,...rows.map(row => Number(row.received)));
  const points = rows.map(row => `${30 + ((+new Date(`${row.day}T00:00:00Z`) - from) / Math.max(86400000,until-from)) * 740},${170 - Number(row.received) / max * 140}`).join(" ");
  return <div>
    <Typography component="h3">{currency} · {rows[0].day} a {rows[rows.length-1].day}</Typography>
    <Typography variant="body2">Escala: 0 a {money(String(max),currency)} · los días sin cobros se muestran en cero.</Typography>
    <svg viewBox="0 0 800 205" role="img" aria-label={`Cobros diarios en ${currency}; máximo ${money(String(max),currency)}`} style={{ width: "100%", minHeight: 160 }}>
      <line x1="30" y1="170" x2="770" y2="170" stroke="#42433d" />
      <polyline points={points} fill="none" stroke="#00bae2" strokeWidth="3" />
      {rows.map(row => <circle key={row.day} cx={30 + ((+new Date(`${row.day}T00:00:00Z`) - from) / Math.max(86400000,until-from)) * 740} cy={170 - Number(row.received)/max*140} r="4" fill="#fffce1"><title>{row.day}: {money(row.received,currency)} · {row.sales} ventas</title></circle>)}
    </svg>
    <details><summary>Ver importes diarios de {currency}</summary><table className="data-table"><thead><tr><th>Día UTC</th><th>Cobros</th><th>Ventas</th></tr></thead><tbody>{rows.map(row => <tr key={row.day}><td>{row.day}</td><td>{money(row.received,currency)}</td><td>{row.sales}</td></tr>)}</tbody></table></details>
  </div>;
}
