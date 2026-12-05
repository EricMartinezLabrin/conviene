import { useEffect, useState } from "react";
import {
  Alert,
  Box,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  LinearProgress,
  MenuItem,
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableRow,
  TextField,
} from "@mui/material";
import type { Api } from "./Commerce";
import type { Region } from "./Analysis";
import {
  EmptyState,
  Icon,
  Metric,
  PageHeading,
  Panel,
  Status,
} from "./DashboardUI";
import { dateTime, money } from "./dashboard";
import {
  knownTotal,
  offerRecordsPath,
  resultLimits,
  type OfferRecord,
  type OfferRecordsPage,
} from "./offerRecords";

const services: Record<string, string> = {
  RIDE: "Pasajeros",
  RIDE_PLUS: "Viaje+",
  DELIVERY: "Reparto",
  UNKNOWN: "Sin identificar",
};
const bases: Record<string, string> = {
  DRIVER_PAYMENT: "Pago al conductor",
  GROSS_BEFORE_COMMISSION: "Antes de comisión",
  UNKNOWN: "Base sin identificar",
};
const states: Record<string, string> = {
  RECEIVED: "Recibida",
  ACCEPTED_CONFIRMED: "Aceptación confirmada",
  COMPLETED_CONFIRMED: "Finalización confirmada",
};
const quantity = (n: number | null, unit: string) =>
  n === null
    ? "—"
    : `${new Intl.NumberFormat("es-MX", { maximumFractionDigits: 1 }).format(n)} ${unit}`;

export function OffersDashboard({
  api,
  regions,
}: {
  api: Api;
  regions: Region[];
}) {
  const [limit, setLimit] = useState(50),
    [cursor, setCursor] = useState<string | null>(null),
    [history, setHistory] = useState<(string | null)[]>([]);
  const [country, setCountry] = useState(""),
    [platform, setPlatform] = useState(""),
    [revision, setRevision] = useState(0);
  const [data, setData] = useState<OfferRecordsPage | null>(null),
    [busy, setBusy] = useState(true),
    [error, setError] = useState(""),
    [selected, setSelected] = useState<OfferRecord | null>(null);
  const path = offerRecordsPath(limit, cursor, country, platform);
  useEffect(() => {
    let current = true;
    setBusy(true);
    setError("");
    setData(null);
    setSelected(null);
    api<OfferRecordsPage>(path)
      .then((value) => {
        if (current) setData(value);
      })
      .catch((e) => {
        if (current)
          setError(
            String(e).includes("(404)")
              ? "El servidor todavía no incluye esta vista. Despliega la versión actual del servidor y del administrador."
              : e instanceof Error
                ? e.message
                : "No se pudieron cargar las ofertas.",
          );
      })
      .finally(() => {
        if (current) setBusy(false);
      });
    return () => {
      current = false;
    };
  }, [api, path, revision]);
  const reset = () => {
    setCursor(null);
    setHistory([]);
  };
  const refresh = () => {
    reset();
    setRevision((v) => v + 1);
  };
  const city = (id: string) => regions.find((r) => r.id === id)?.name ?? id;
  return (
    <div className="content-stack offers-dashboard">
      <PageHeading
        eyebrow="dashboard de ofertas"
        title="Todas las ofertas."
        description="Los registros que envían las apps, en un solo lugar."
        action={
          <Button
            disabled={busy}
            className="primary-action"
            onClick={refresh}
            startIcon={<Icon name="refresh" />}
          >
            Actualizar datos
          </Button>
        }
      />
      <div className="metrics-grid">
        <Metric
          label="Ofertas conservadas"
          value={data?.total ?? "—"}
          detail={
            country || platform
              ? "Dentro de tu selección"
              : "Todas las apps y países disponibles"
          }
          icon="radar"
        />
        <Metric
          label="Plataformas"
          value={data?.platforms ?? "—"}
          detail="Con ofertas conservadas"
          tone="lilac"
          icon="layers"
        />
        <Metric
          label="Última oferta"
          value={
            data?.latestAt
              ? new Date(data.latestAt).toLocaleTimeString("es-MX", {
                  hour: "2-digit",
                  minute: "2-digit",
                })
              : "—"
          }
          detail={
            data?.latestAt
              ? new Date(data.latestAt).toLocaleDateString("es-MX")
              : "Sin fecha disponible"
          }
          tone="blue"
          icon="clock"
        />
        <Metric
          label="En esta página"
          value={data?.items.length ?? "—"}
          detail={`Hasta ${limit.toLocaleString("es-MX")} registros · más recientes primero`}
          tone="orange"
          icon="grid"
        />
      </div>
      {error && <Alert severity="error">{error}</Alert>}
      <Panel
        className="panel-flush"
        title="Registro de ofertas"
        eyebrow="datos recibidos · sin mínimos de muestra"
        action={
          <TextField
            select
            label="Resultados por página"
            value={limit}
            onChange={(e) => {
              reset();
              setLimit(Number(e.target.value));
            }}
            sx={{ width: 180 }}
          >
            {resultLimits.map((n) => (
              <MenuItem key={n} value={n}>
                {n.toLocaleString("es-MX")}
              </MenuItem>
            ))}
          </TextField>
        }
      >
        <div className="offer-table-toolbar">
          <span className="quiet-note">
            {data
              ? `${data.items.length.toLocaleString("es-MX")} registros mostrados de ${data.total.toLocaleString("es-MX")} conservados`
              : "Cargando registros…"}
          </span>
          <details className="offer-filter-details">
            <summary>
              {country || platform
                ? "Filtrar · selección activa"
                : "Filtrar · opcional"}
            </summary>
            <div className="offer-optional-filters">
              <TextField
                select
                label="País"
                value={country}
                onChange={(e) => {
                  reset();
                  setCountry(e.target.value);
                }}
              >
                <MenuItem value="">Todos los países</MenuItem>
                <MenuItem value="MX">México</MenuItem>
                <MenuItem value="CL">Chile</MenuItem>
              </TextField>
              <TextField
                select
                label="App"
                value={platform}
                onChange={(e) => {
                  reset();
                  setPlatform(e.target.value);
                }}
              >
                <MenuItem value="">Todas las apps</MenuItem>
                <MenuItem value="DIDI">DiDi</MenuItem>
                <MenuItem value="UBER">Uber</MenuItem>
                <MenuItem value="INDRIVE">inDrive</MenuItem>
              </TextField>
              {(country || platform) && (
                <Button
                  onClick={() => {
                    reset();
                    setCountry("");
                    setPlatform("");
                  }}
                >
                  Ver todas
                </Button>
              )}
            </div>
          </details>
        </div>
        {busy && <LinearProgress aria-label="Cargando ofertas" />}
        {data?.items.length ? (
          <div className="table-wrap raw-offers-table">
            <Table
              stickyHeader
              className="data-table"
              aria-label="Todas las ofertas"
            >
              <TableHead>
                <TableRow>
                  {[
                    "App y ciudad",
                    "Fecha",
                    "Pago ofrecido",
                    "Km totales",
                    "Tiempo total",
                    "Oferta / km",
                    "Oferta / hora",
                    "",
                  ].map((label, index) => (
                    <TableCell key={index}>{label}</TableCell>
                  ))}
                </TableRow>
              </TableHead>
              <TableBody>
                {data.items.map((row) => {
                  const o = row.offer;
                  return (
                    <TableRow key={row.key} hover>
                      <TableCell>
                        <span className="table-primary">
                          {o.platform === "DIDI"
                            ? "DiDi"
                            : o.platform === "INDRIVE"
                              ? "inDrive"
                              : "Uber"}
                        </span>
                        <span className="table-secondary">
                          {city(o.regionId)} · {o.country}
                        </span>
                      </TableCell>
                      <TableCell>
                        <span className="table-secondary">
                          {dateTime(o.observedAt)}
                        </span>
                      </TableCell>
                      <TableCell>
                        <span className="table-primary">
                          {money(o.fare, o.country === "CL" ? "CLP" : "MXN")}
                        </span>
                        <span className="table-secondary">
                          {o.country === "CL" ? "CLP" : "MXN"}
                        </span>
                      </TableCell>
                      <TableCell>
                        {quantity(knownTotal(o.pickupKm, o.tripKm), "km")}
                      </TableCell>
                      <TableCell>
                        {quantity(
                          knownTotal(o.pickupMinutes, o.tripMinutes),
                          "min",
                        )}
                      </TableCell>
                      <TableCell>
                        {row.offeredPerKm
                          ? money(
                              row.offeredPerKm,
                              o.country === "CL" ? "CLP" : "MXN",
                            )
                          : "—"}
                      </TableCell>
                      <TableCell>
                        {row.offeredPerHour
                          ? money(
                              row.offeredPerHour,
                              o.country === "CL" ? "CLP" : "MXN",
                            )
                          : "—"}
                      </TableCell>
                      <TableCell>
                        <Button size="small" onClick={() => setSelected(row)}>
                          Detalle
                        </Button>
                      </TableCell>
                    </TableRow>
                  );
                })}
              </TableBody>
            </Table>
          </div>
        ) : !busy && !error ? (
          <EmptyState
            title="Todavía no hay ofertas para mostrar"
            description={
              country || platform
                ? "Puedes quitar la selección para ver todas las ofertas conservadas."
                : "Las ofertas aparecerán aquí cuando las apps las envíen con la contribución activa."
            }
            icon="radar"
          />
        ) : null}
        <div className="offer-pagination">
          <span className="quiet-note">Página {history.length + 1}</span>
          <div>
            <Button
              disabled={busy || history.length === 0}
              onClick={() => {
                setCursor(history.at(-1) ?? null);
                setHistory((v) => v.slice(0, -1));
              }}
            >
              Anterior
            </Button>
            <Button
              disabled={busy || !data?.nextCursor}
              onClick={() => {
                if (data?.nextCursor) {
                  setHistory((v) => [...v, cursor]);
                  setCursor(data.nextCursor);
                }
              }}
            >
              Siguiente
            </Button>
          </div>
        </div>
      </Panel>
      <p className="quiet-note">
        Se muestran todas las ofertas todavía conservadas, incluidas las de
        clasificación incompleta. Los importes por km y hora son cocientes de la
        oferta; no representan utilidad ni una referencia de mercado.{" "}
        {data?.unclassified
          ? `${data.unclassified.toLocaleString("es-MX")} registros tienen servicio o base de tarifa sin identificar.`
          : ""}
      </p>
      <Dialog
        open={!!selected}
        onClose={() => setSelected(null)}
        fullWidth
        maxWidth="sm"
      >
        <DialogTitle>Detalle de la oferta</DialogTitle>
        <DialogContent>
          {selected && (
            <>
              <Status
                label={states[selected.offer.state] ?? selected.offer.state}
              />
              <dl className="details-list">
                {Object.entries({
                  App: selected.offer.platform,
                  Ciudad: city(selected.offer.regionId),
                  Fecha: dateTime(selected.offer.observedAt),
                  Servicio:
                    services[selected.offer.serviceType] ??
                    selected.offer.serviceType,
                  "Base de tarifa":
                    bases[selected.offer.fareBasis] ?? selected.offer.fareBasis,
                  Recogida: quantity(selected.offer.pickupKm, "km"),
                  Trayecto: quantity(selected.offer.tripKm, "km"),
                  "Tiempo de recogida": quantity(
                    selected.offer.pickupMinutes,
                    "min",
                  ),
                  "Tiempo de trayecto": quantity(
                    selected.offer.tripMinutes,
                    "min",
                  ),
                  "Pago ofrecido": money(
                    selected.offer.fare,
                    selected.offer.country === "CL" ? "CLP" : "MXN",
                  ),
                }).map(([label, value]) => (
                  <div key={label}>
                    <dt>{label}</dt>
                    <dd>{value}</dd>
                  </div>
                ))}
              </dl>
            </>
          )}
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setSelected(null)}>Cerrar</Button>
        </DialogActions>
      </Dialog>
    </div>
  );
}
