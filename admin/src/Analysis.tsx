import { useEffect, useState } from "react";
import {
  Alert,
  Box,
  Button,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableRow,
  TextField,
  Typography,
  MenuItem,
} from "@mui/material";
import type { makeApi, Stats, Health } from "./api";
import { recentDayFilters } from "./analytics";
import { EmptyState, Icon, Metric, Panel, Status } from "./DashboardUI";
import { dateTime } from "./dashboard";
type Api = ReturnType<typeof makeApi>;
const availability: Record<string, string> = {
  AVAILABLE: "Disponible",
  INSUFFICIENT: "Muestra insuficiente",
  MISSING: "Sin coincidencias",
  STALE: "Desactualizado",
  UNSUPPORTED: "Sin referencia compatible",
};
const sources: Record<string, string> = {
  LOCAL: "Local",
  NATIONAL: "Nacional",
  BLENDED: "Combinada",
  EXTERNAL_NATIONAL: "Fuente externa",
  PROVISIONAL: "Provisional",
};
export function OperationalMetrics({ health }: { health: Health }) {
  const lag = health.oldestPendingAt
    ? Math.max(0, Date.now() - health.oldestPendingAt)
    : 0;
  return (
    <Stack spacing={2}>
      <div className="metrics-grid">
        <Metric
          label="Recibidas hoy UTC"
          value={health.receivedToday ?? 0}
          detail="Ofertas aceptadas por el servidor"
          icon="radar"
          tone="blue"
        />
        <Metric
          label="Último minuto"
          value={health.acceptedLastMinute ?? 0}
          detail="Ofertas nuevas recibidas"
          icon="pulse"
          tone="green"
        />
        <Metric
          label="Duplicadas"
          value={health.duplicatesLastMinute ?? 0}
          detail="Último minuto · sin volver a contar"
          icon="layers"
          tone="orange"
        />
        <Metric
          label="Conexiones activas"
          value={health.activeConnections ?? 0}
          detail={`${health.idleConnections ?? 0} libres · ${((health.indexBytes ?? 0) / 1048576).toFixed(1)} MB en índices`}
          icon="globe"
          tone="lilac"
        />
      </div>
      {lag > 300000 && (
        <Alert severity="warning">
          La hora pendiente más antigua tiene {(lag / 60000).toFixed(0)}{" "}
          minutos. Revisa las tareas de agregación.
        </Alert>
      )}
    </Stack>
  );
}
export function Trend({
  api,
  filter,
  onError,
}: {
  api: Api;
  filter: Record<string, unknown>;
  onError: (message: string) => void;
}) {
  const [rows, setRows] = useState<Stats[]>([]),
    [busy, setBusy] = useState(false);
  async function load() {
    setBusy(true);
    try {
      setRows(
        await api<Stats[]>(
          "/v1/analytics/series",
          "POST",
          recentDayFilters(filter),
        ),
      );
    } catch (e) {
      onError(String(e));
    } finally {
      setBusy(false);
    }
  }
  const valid = rows.map((r, i) => ({
    x: i,
    y: r.availability === "AVAILABLE" && r.median ? Number(r.median) : null,
  }));
  const maximum = Math.max(1, ...valid.map((r) => r.y ?? 0));
  return (
    <Panel
      title="Tendencia de tarifas"
      eyebrow="siete días UTC · incluye hoy"
      tone="orange"
      action={
        <Button
          disabled={busy}
          onClick={() => void load()}
          startIcon={<Icon name="chart" size={16} />}
        >
          {busy ? "Consultando…" : "Consultar tendencia"}
        </Button>
      }
    >
      <p className="panel-description">
        Hoy es parcial. Cada día conserva su muestra; las tarifas sin evidencia
        suficiente permanecen vacías.
      </p>
      {!rows.length ? (
        <EmptyState
          title="Tu consulta, a lo largo del tiempo"
          description="Usa los filtros actuales para consultar los últimos siete días."
          icon="chart"
        />
      ) : (
        <>
          {valid.some((r) => r.y !== null) ? (
            <Box
              component="svg"
              role="img"
              aria-label="Medianas diarias; consulta los valores en la tabla"
              viewBox="0 0 700 200"
              sx={{
                width: "100%",
                maxHeight: 220,
                color: "primary.main",
                mb: 2,
              }}
            >
              {valid.map(({ x, y }) =>
                y === null ? null : (
                  <g key={x}>
                    <rect
                      x={x * 100 + 25}
                      y={170 - (y / maximum) * 145}
                      width={50}
                      height={(y / maximum) * 145}
                      fill="currentColor"
                      fillOpacity=".7"
                      rx="4"
                    />
                    <text
                      x={x * 100 + 50}
                      y={194}
                      textAnchor="middle"
                      fontSize="12"
                      fill="currentColor"
                    >
                      {new Date(rows[x].filter!.from)
                        .toISOString()
                        .slice(5, 10)}
                    </text>
                  </g>
                ),
              )}
            </Box>
          ) : (
            <Alert severity="info" sx={{ mb: 2 }}>
              Todavía no hay tarifas publicables para estos filtros. Revisa los
              conteos o consulta Ofertas recibidas para comprobar la
              recopilación.
            </Alert>
          )}
          <div className="table-wrap">
            <Table className="data-table" size="small">
              <TableHead>
                <TableRow>
                  {[
                    "Día UTC",
                    "Mediana",
                    "Ofertas comparables",
                    "Fuente",
                    "Estado",
                  ].map((h) => (
                    <TableCell key={h}>{h}</TableCell>
                  ))}
                </TableRow>
              </TableHead>
              <TableBody>
                {rows.map((r, i) => (
                  <TableRow key={i}>
                    <TableCell>
                      {new Date(r.filter!.from).toISOString().slice(0, 10)}
                    </TableCell>
                    <TableCell>{r.median ?? "Sin referencia"}</TableCell>
                    <TableCell>{r.sampleSize}</TableCell>
                    <TableCell>
                      {sources[r.source ?? ""] ?? r.source ?? "Sin fuente"}
                    </TableCell>
                    <TableCell>
                      <Status
                        label={availability[r.availability] ?? r.availability}
                        tone={
                          r.availability === "AVAILABLE" ? "green" : "orange"
                        }
                      />
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </div>
        </>
      )}
    </Panel>
  );
}

type Receipts = {
  from: number;
  until: number;
  truncated: boolean;
  groups: {
    country: string;
    platform: string;
    regionId: string;
    serviceType: string;
    fareBasis: string;
    offers: number;
    latestAt: number;
  }[];
};
const serviceNames: Record<string, string> = {
  UNKNOWN: "Sin identificar",
  RIDE: "Pasajeros",
  RIDE_PLUS: "Viaje+",
  DELIVERY: "Reparto",
};
const basisNames: Record<string, string> = {
  UNKNOWN: "Sin identificar",
  DRIVER_PAYMENT: "Pago al conductor",
  GROSS_BEFORE_COMMISSION: "Antes de comisión",
};
export function ReceivedOffers({
  api,
  regions,
}: {
  api: Api;
  regions: Region[];
}) {
  const [data, setData] = useState<Receipts | null>(null),
    [error, setError] = useState(""),
    [busy, setBusy] = useState(false);
  const [platform, setPlatform] = useState(""),
    [country, setCountry] = useState(""),
    [search, setSearch] = useState("");
  useEffect(() => {
    let active = true;
    setBusy(true);
    api<Receipts>("/v1/admin/market/receipts")
      .then((value) => {
        if (active) setData(value);
      })
      .catch((e) => {
        if (active) setError(String(e));
      })
      .finally(() => {
        if (active) setBusy(false);
      });
    return () => {
      active = false;
    };
  }, [api]);
  async function refresh() {
    setBusy(true);
    setError("");
    try {
      setData(await api<Receipts>("/v1/admin/market/receipts"));
    } catch (e) {
      setError(String(e));
    } finally {
      setBusy(false);
    }
  }
  const groups = data?.groups ?? [],
    total = groups.reduce((sum, g) => sum + g.offers, 0),
    unknown = groups
      .filter((g) => g.fareBasis === "UNKNOWN")
      .reduce((sum, g) => sum + g.offers, 0),
    latest = groups.length ? Math.max(...groups.map((g) => g.latestAt)) : null;
  const filtered = groups.filter(
    (g) =>
      (!platform || g.platform === platform) &&
      (!country || g.country === country) &&
      (!search ||
        (regions.find((r) => r.id === g.regionId)?.name ?? g.regionId)
          .toLocaleLowerCase("es")
          .includes(search.trim().toLocaleLowerCase("es"))),
  );
  return (
    <div className="content-stack">
      {error && (
        <Alert severity="error">
          No se pudo consultar la recepción. Verifica la conexión y la versión
          del servidor. {error}
        </Alert>
      )}
      <div className="metrics-grid">
        <Metric
          label="Ofertas conservadas"
          value={data ? (data.truncated ? "≥ " : "") + total : "—"}
          detail="Últimos siete días UTC · incluye hoy"
          icon="radar"
          tone="orange"
        />
        <Metric
          label="Sin base identificada"
          value={data ? unknown : "—"}
          detail="Guardadas · fuera de las referencias"
          icon="layers"
          tone="pink"
        />
        <Metric
          label="Plataformas con datos"
          value={data ? new Set(groups.map((g) => g.platform)).size : "—"}
          detail="En los grupos de esta respuesta"
          icon="globe"
          tone="lilac"
        />
        <Metric
          label="Última oferta"
          value={
            latest
              ? new Date(latest).toLocaleTimeString("es-MX", {
                  hour: "2-digit",
                  minute: "2-digit",
                })
              : "—"
          }
          detail={latest ? dateTime(latest) : "Sin ofertas en este periodo"}
          icon="clock"
          tone="blue"
        />
      </div>
      {unknown > 0 && (
        <Alert severity="warning">
          Hay ofertas guardadas con base de tarifa sin identificar. Configurarla
          en Android afecta los próximos envíos; no reclasifica el historial.
        </Alert>
      )}
      {data?.truncated && (
        <Alert severity="info">
          El servidor devolvió los 500 grupos con más ofertas. Los totales y
          filtros mostrados corresponden a esos grupos y pueden ser parciales.
        </Alert>
      )}
      <Panel
        title="Recepción por plataforma"
        eyebrow="recopilación real · sin filtros de mercado"
        tone="orange"
        action={
          <Button
            disabled={busy}
            onClick={() => void refresh()}
            startIcon={<Icon name="refresh" size={16} />}
          >
            {busy ? "Consultando…" : "Actualizar recepción"}
          </Button>
        }
      >
        <p className="panel-description">
          Ofertas conservadas, incluyendo clasificaciones incompletas. No son
          ventas ni referencias publicables.
        </p>
        <div className="form-grid" style={{ marginBottom: 24 }}>
          <TextField
            select
            label="Plataforma recibida"
            value={platform}
            onChange={(e) => setPlatform(e.target.value)}
          >
            {["", "UBER", "DIDI", "INDRIVE"].map((p) => (
              <MenuItem key={p} value={p}>
                {p || "Todas las plataformas"}
              </MenuItem>
            ))}
          </TextField>
          <TextField
            select
            label="País recibido"
            value={country}
            onChange={(e) => setCountry(e.target.value)}
          >
            {["", "MX", "CL"].map((c) => (
              <MenuItem key={c} value={c}>
                {c || "Todos los países"}
              </MenuItem>
            ))}
          </TextField>
          <TextField
            label="Buscar ciudad"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
          <div className="status-line">
            {filtered.reduce((sum, g) => sum + g.offers, 0)} ofertas en{" "}
            {filtered.length} grupos visibles
          </div>
        </div>
        {filtered.length ? (
          <div className="table-wrap">
            <Table
              className="data-table"
              size="small"
              aria-label="Ofertas recibidas"
            >
              <TableHead>
                <TableRow>
                  {[
                    "App / país",
                    "Ciudad",
                    "Servicio",
                    "Base de tarifa",
                    "Ofertas",
                    "Última oferta",
                  ].map((h) => (
                    <TableCell key={h}>{h}</TableCell>
                  ))}
                </TableRow>
              </TableHead>
              <TableBody>
                {filtered.map((g) => (
                  <TableRow
                    key={[
                      g.country,
                      g.platform,
                      g.regionId,
                      g.serviceType,
                      g.fareBasis,
                    ].join(":")}
                    hover
                  >
                    <TableCell>
                      <span className="table-primary">{g.platform}</span>
                      <span className="table-secondary">{g.country}</span>
                    </TableCell>
                    <TableCell>
                      {regions.find((r) => r.id === g.regionId)?.name ??
                        g.regionId}
                    </TableCell>
                    <TableCell>
                      {serviceNames[g.serviceType] ?? g.serviceType}
                    </TableCell>
                    <TableCell>
                      <Status
                        label={basisNames[g.fareBasis] ?? g.fareBasis}
                        tone={g.fareBasis === "UNKNOWN" ? "orange" : "green"}
                      />
                    </TableCell>
                    <TableCell>{g.offers}</TableCell>
                    <TableCell>{dateTime(g.latestAt)}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </div>
        ) : (
          <EmptyState
            title={
              busy ? "Consultando recepción" : "Sin ofertas para esta selección"
            }
            description="Puedes cambiar los filtros o actualizar la recepción. Que no haya referencias de mercado no significa que el servidor no reciba ofertas."
            icon="radar"
          />
        )}
      </Panel>
    </div>
  );
}

export interface Region {
  id: string;
  country: string;
  name: string;
  timeZone: string;
}
interface Audit {
  id: number;
  actor: string;
  action: string;
  resource: string;
  createdAt: number;
}
export function Governance({
  api,
  regions,
  canWrite,
  reload,
  onError,
}: {
  api: Api;
  regions: Region[];
  canWrite: boolean;
  reload: () => Promise<void>;
  onError: (message: string) => void;
}) {
  const [audit, setAudit] = useState<Audit[]>([]),
    [busy, setBusy] = useState(false),
    [draft, setDraft] = useState<Region>({
      id: "mx-",
      country: "MX",
      name: "",
      timeZone: "America/Mexico_City",
    }),
    [review, setReview] = useState(false);
  async function run(fn: () => Promise<void>) {
    setBusy(true);
    try {
      await fn();
    } catch (e) {
      onError(String(e));
    } finally {
      setBusy(false);
    }
  }
  async function page(more: boolean) {
    await run(async () => {
      const before =
        more && audit.length ? `&before=${audit[audit.length - 1].id}` : "";
      const next = await api<Audit[]>(
        `/v1/admin/market/audit?limit=50${before}`,
      );
      setAudit(more ? [...audit, ...next].slice(-500) : next);
    });
  }
  return (
    <div className="content-stack">
      <Panel
        title="Catálogo de regiones"
        eyebrow="país y zona horaria"
        tone="blue"
      >
        <p className="panel-description">
          El país y la zona horaria de una región histórica no pueden cambiarse.
          La selección de ciudad no usa GPS.
        </p>
        <div className="table-wrap">
          <Table className="data-table">
            <TableHead>
              <TableRow>
                {["Región", "País", "Zona horaria", ""].map((h, i) => (
                  <TableCell key={i}>{h}</TableCell>
                ))}
              </TableRow>
            </TableHead>
            <TableBody>
              {regions.map((r) => (
                <TableRow key={r.id}>
                  <TableCell>
                    <span className="table-primary">{r.name}</span>
                    <span className="table-secondary">{r.id}</span>
                  </TableCell>
                  <TableCell>{r.country}</TableCell>
                  <TableCell>{r.timeZone}</TableCell>
                  <TableCell>
                    <Button
                      disabled={!canWrite || busy}
                      onClick={() => {
                        setDraft(r);
                        setReview(false);
                      }}
                      size="small"
                    >
                      Editar
                    </Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </div>
        <Box sx={{ mt: 3 }} className="form-grid">
          {(["id", "country", "name", "timeZone"] as const).map((k) => (
            <TextField
              key={k}
              disabled={!canWrite || busy}
              label={
                {
                  id: "Identificador · mx-… / cl-…",
                  country: "País · MX o CL",
                  name: "Nombre",
                  timeZone: "Zona horaria IANA",
                }[k]
              }
              value={draft[k]}
              onChange={(e) => {
                setReview(false);
                setDraft({ ...draft, [k]: e.target.value });
              }}
            />
          ))}
        </Box>
        <Box sx={{ mt: 2 }}>
          {review ? (
            <Alert severity="warning">
              Se guardará {draft.id}: {draft.name}, {draft.country},{" "}
              {draft.timeZone}.{" "}
              <Button
                disabled={busy}
                onClick={() =>
                  void run(async () => {
                    await api("/v1/admin/market/regions", "PUT", draft);
                    setReview(false);
                    await reload();
                  })
                }
              >
                Confirmar región
              </Button>
              <Button disabled={busy} onClick={() => setReview(false)}>
                Cancelar
              </Button>
            </Alert>
          ) : (
            <Button
              disabled={!canWrite || busy}
              onClick={() => setReview(true)}
            >
              Revisar región
            </Button>
          )}
        </Box>
      </Panel>
      <Panel
        title="Actividad administrativa"
        eyebrow="auditoría y solicitudes de eliminación"
        tone="blue"
        action={
          <Button disabled={busy} onClick={() => void page(false)}>
            Actualizar auditoría
          </Button>
        }
      >
        <p className="panel-description">
          Identificadores seudónimos. Las solicitudes de eliminación retiran las
          ofertas conservadas y reconstruyen sus resúmenes recientes.
        </p>
        {audit.length ? (
          <div className="table-wrap">
            <Table className="data-table" size="small">
              <TableHead>
                <TableRow>
                  {["Fecha", "Acción", "Cuenta seudónima", "Recurso"].map(
                    (h) => (
                      <TableCell key={h}>{h}</TableCell>
                    ),
                  )}
                </TableRow>
              </TableHead>
              <TableBody>
                {audit.map((a) => (
                  <TableRow key={a.id}>
                    <TableCell>{dateTime(a.createdAt)}</TableCell>
                    <TableCell>
                      <span className="audit-action">{a.action}</span>
                    </TableCell>
                    <TableCell className="mono">{a.actor}</TableCell>
                    <TableCell className="mono">{a.resource}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </div>
        ) : (
          <EmptyState
            title="Consulta el historial administrativo"
            description="Actualiza la auditoría para ver las acciones registradas."
            icon="history"
          />
        )}
        <Button
          sx={{ mt: 2 }}
          disabled={busy || audit.length === 0}
          onClick={() => void page(true)}
        >
          Cargar anteriores
        </Button>
      </Panel>
    </div>
  );
}
