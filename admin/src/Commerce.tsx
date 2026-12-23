import { useEffect, useMemo, useState, type ComponentType } from "react";
import { SignIn, UserButton, useAuth } from "@clerk/react";
import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  LinearProgress,
  MenuItem,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableRow,
  TextField,
  Typography,
} from "@mui/material";
import { makeApi, type Stats } from "./api";
import { Trend } from "./Analysis";
import { PlayPrices } from "./PlayPrices";
import { Notifications } from "./Notifications";
import { InvitationDialog, InvitationHistory } from "./RegistrationInvitations";
import { SalesCustomerPicker } from "./SalesCustomerPicker";
import { SalesStatisticsPanel } from "./SalesStatistics";
import { CustomerAccessDetails, type CustomerAccess } from "./CustomerAccess";
import { AccountEmail } from "./AccountEmail";
import {
  DashboardShell,
  EmptyState,
  Icon,
  Metric,
  PageHeading,
  Panel,
  Status,
  usePageNavigation,
} from "./DashboardUI";
import {
  activityDays,
  dateTime,
  marketPages,
  money,
  pagesFor,
  roleNames,
  type Actor,
} from "./dashboard";
export type Api = ReturnType<typeof makeApi>;
export type MarketProps = { api: Api; page: string };
type Staff = {
  subject: string;
  name: string;
  role: string;
  country: string;
  parent: string;
  active: boolean;
  usesApp?: boolean;
};
export type Customer = {
  id: string;
  subject: string;
  name: string;
  country: string;
  email: string;
  phone: string;
  seller: string;
  access?: CustomerAccess | null;
  displayEmail?: string;
  emailVerified?: boolean | null;
};
type RegisteredAccount = { subject: string; name: string; email: string; country: string | null; createdAt: number; displayEmail?: string; emailVerified?: boolean; access?: CustomerAccess | null };
type RegistrationsPage = { items: RegisteredAccount[]; nextBefore?: string | null };
type DirectorySync = { configured: boolean; running: boolean; lastSuccess?: number | null; error?: string | null };
type Sale = {
  id: string;
  customer: string;
  customerName: string;
  subject: string;
  seller: string;
  country: string;
  amount: string;
  currency: string;
  method: string;
  days: number;
  note: string;
  createdAt: number;
  startsAt: number;
  expiresAt: number;
  voidedAt?: number | null;
  voidReason?: string | null;
};
type Report = {
  totals: {
    currency: string;
    received: string;
    sales: number;
    gifts: number;
    days: number;
  }[];
  sales: Sale[];
  nextBefore?: string | null;
};

const methods: Record<string, string> = {
  CASH: "Efectivo",
  CARD: "Tarjeta (cobro externo)",
  TRANSFER: "Transferencia",
  PLATFORM: "Otra plataforma",
  GIFT: "Días de regalo",
};
const roles: Record<string, string> = {
  SUPERADMIN: "Superadmin",
  LEADER: "Líder de país",
  SELLER: "Vendedor",
};
const today = () => new Date().toLocaleDateString("en-CA");
function range(start: string, end: string) {
  const from = new Date(`${start}T00:00:00`);
  const until = new Date(`${end}T00:00:00`);
  until.setDate(until.getDate() + 1);
  if (!Number.isFinite(+from) || !Number.isFinite(+until) || +until <= +from)
    throw Error("Revisa las fechas");
  return { from: +from, until: +until };
}

export function AdminPortal({
  MarketAdmin,
}: {
  MarketAdmin: ComponentType<MarketProps>;
}) {
  const { isLoaded, isSignedIn, userId, getToken } = useAuth();
  const api = useMemo(
    () => makeApi(import.meta.env.VITE_API_BASE_URL, getToken),
    [getToken],
  );
  const [actor, setActor] = useState<Actor | null>(null),
    [error, setError] = useState(""),
    [legacy, setLegacy] = useState<string | null>(null),
    [retry, setRetry] = useState(0);
  useEffect(() => {
    let current = true;
    setActor(null);
    setError("");
    setLegacy(null);
    if (isLoaded && isSignedIn)
      api<Actor>("/v1/admin/commerce/me")
        .then((value) => {
          if (current) setActor(value);
        })
        .catch((e) => {
          if (current) setError(e.message);
        });
    return () => {
      current = false;
    };
  }, [isLoaded, isSignedIn, userId, api, retry]);
  if (isLoaded && isSignedIn && actor?.subject === userId)
    return (
      <CommercePanel
        key={actor.subject}
        actor={actor}
        api={api}
        MarketAdmin={MarketAdmin}
      />
    );
  if (isLoaded && isSignedIn && legacy === userId)
    return (
      <LegacyMarket
        api={api}
        MarketAdmin={MarketAdmin}
        back={() => setLegacy(null)}
      />
    );
  return (
    <div className="auth-page">
      <div className="auth-story">
        <a className="brand" href="#">
          <span className="brand-mark">
            c<span>↗</span>
          </span>
          <span>
            conviene<span className="brand-dot">.</span>
          </span>
        </a>
        <div>
          <span className="eyebrow tone-green">
            {"{ el control de tu operación }"}
          </span>
          <h1>
            Una mirada.
            <br />
            Todo más claro.
          </h1>
          <p>
            Ventas, cuentas y datos de mercado. Un solo espacio para tomar
            mejores decisiones.
          </p>
        </div>
        <span className="auth-footnote quiet-note">
          Tu equipo. Tu alcance. Tus decisiones.
        </span>
      </div>
      <div className="auth-form">
        <div className="auth-state">
          {!isLoaded ? (
            <CircularProgress aria-label="Cargando sesión" />
          ) : !isSignedIn ? (
            <SignIn />
          ) : error ? (
            <Stack spacing={3}>
              <Typography component="h1" variant="h3">
                No pudimos abrir tu espacio
              </Typography>
              <Alert severity="error">{error}</Alert>
              <Typography color="text.secondary">
                Si el problema continúa, comprueba que estás usando la cuenta
                invitada o consulta al responsable de tu equipo.
              </Typography>
              <Button onClick={() => setRetry((v) => v + 1)}>
                Reintentar conexión
              </Button>
              <Button onClick={() => setLegacy(userId ?? null)}>
                Acceder con permisos estadísticos anteriores
              </Button>
              <UserButton />
            </Stack>
          ) : (
            <CircularProgress aria-label="Verificando permisos" />
          )}
        </div>
      </div>
    </div>
  );
}
function LegacyMarket({
  api,
  MarketAdmin,
  back,
}: {
  api: Api;
  MarketAdmin: ComponentType<MarketProps>;
  back: () => void;
}) {
  const [page, navigate] = usePageNavigation(marketPages);
  return (
    <DashboardShell
      pages={marketPages}
      page={page}
      onNavigate={navigate}
      scope="Consulta de mercado"
      account={<UserButton />}
    >
      <Button onClick={back} sx={{ mb: 3 }}>
        Volver a verificar mi acceso
      </Button>
      <MarketAdmin api={api} page={page} />
    </DashboardShell>
  );
}
function CommercePanel({
  actor,
  api,
  MarketAdmin,
}: {
  actor: Actor;
  api: Api;
  MarketAdmin: ComponentType<MarketProps>;
}) {
  const pages = useMemo(() => pagesFor(actor), [actor]);
  const [page, navigate] = usePageNavigation(pages);
  const [saleOpen, setSaleOpen] = useState(false),
    [customerOpen, setCustomerOpen] = useState(false),
    [teamOpen, setTeamOpen] = useState(false),
    [selectedSale, setSelectedSale] = useState<Sale | null>(null);
  const [busy, setBusy] = useState(false),
    [error, setError] = useState(""),
    [notice, setNotice] = useState("");
  const [customers, setCustomers] = useState<Customer[]>([]),
    [team, setTeam] = useState<Staff[]>([]),
    [report, setReport] = useState<Report | null>(null);
  const [registrations, setRegistrations] = useState<RegistrationsPage>({ items: [] });
  const [directorySync, setDirectorySync] = useState<DirectorySync | null>(null);
  const [assignment, setAssignment] = useState<{ account: RegisteredAccount; seller: string } | null>(null);
  const [search, setSearch] = useState("");
  const [start, setStart] = useState(() => {
      const d = new Date();
      d.setDate(d.getDate() - 29);
      return d.toLocaleDateString("en-CA");
    }),
    [end, setEnd] = useState(today);
  const [country, setCountry] = useState(""),
    [method, setMethod] = useState("");
  const [invitationRevision, setInvitationRevision] = useState(0);
  const [sale, setSale] = useState({
    id: crypto.randomUUID(),
    customer: "",
    amount: "",
    currency: "MXN",
    method: "CASH",
    days: 30,
    note: "",
  });
  const [member, setMember] = useState<Staff>({
    subject: "",
    name: "",
    role: "SELLER",
    country: actor.country ?? "MX",
    parent: actor.subject,
    active: true,
  });
  const [removingMember, setRemovingMember] = useState<Staff | null>(null);
  const [review, setReview] = useState<"sale" | "member" | null>(
      null,
    ),
    [voiding, setVoiding] = useState<Sale | null>(null),
    [reason, setReason] = useState("");
  async function action(fn: () => Promise<void>) {
    if (busy) return;
    setBusy(true);
    setError("");
    setNotice("");
    try {
      await fn();
    } catch (e) {
      setError(
        e instanceof Error ? e.message : "No se pudo completar la operación",
      );
    } finally {
      setBusy(false);
    }
  }
  async function loadCustomers() {
    setCustomers(
      await api<Customer[]>(
        `/v1/admin/commerce/customers?includeAccess=true&search=${encodeURIComponent(search)}`,
      ),
    );
    await loadRegistrations();
  }
  async function loadRegistrations(before?: string) {
    const params = new URLSearchParams({ search, includeAccess: "true", ...(before ? { before } : {}) });
    const next = await api<RegistrationsPage>(`/v1/admin/commerce/registrations?${params}`);
    setRegistrations(previous => before ? { ...next, items: [...previous.items, ...next.items] } : next);
    if (actor.role === "SUPERADMIN") setDirectorySync(await api<DirectorySync>("/v1/admin/commerce/registrations/sync"));
  }
  function reportPath(before?: string) {
    const p = new URLSearchParams({
      ...Object.fromEntries(
        Object.entries(range(start, end)).map(([k, v]) => [k, String(v)]),
      ),
      ...(country ? { country } : {}),
      ...(method ? { method } : {}),
      ...(before ? { before } : {}),
    });
    return `/v1/admin/commerce/sales?${p}`;
  }
  async function loadReport(before?: string) {
    const next = await api<Report>(reportPath(before));
    setReport((previous) =>
      before && previous
        ? { ...next, sales: [...previous.sales, ...next.sales] }
        : next,
    );
  }
  async function load() {
    await Promise.all([
      loadCustomers(),
      loadReport(),
      api<Staff[]>("/v1/admin/commerce/team").then(setTeam),
    ]);
  }
  useEffect(() => {
    void action(load);
  }, [api]);
  useEffect(() => {
    if (page !== "customers") return;
    const refresh = () => { if (!document.hidden) void action(loadCustomers); };
    const timer = window.setInterval(refresh, 60_000);
    window.addEventListener("focus", refresh);
    return () => { window.clearInterval(timer); window.removeEventListener("focus", refresh); };
  }, [api, page, search, busy]);
  function reviewSale() {
    if (
      !sale.customer ||
      !Number.isInteger(sale.days) ||
      sale.days < 1 ||
      sale.days > (sale.method === "GIFT" ? 30 : 3660) ||
      !/^\d+(\.\d{1,2})?$/.test(sale.amount) ||
      Number(sale.amount) < 0 ||
      (sale.method !== "GIFT" && Number(sale.amount) <= 0)
    )
      throw Error(`Elige un cliente, un importe válido y días entre 1 y ${sale.method === "GIFT" ? 30 : 3660}`);
    setReview("sale");
  }
  async function submit() {
    await action(async () => {
      if (review === "sale") {
        await api("/v1/admin/commerce/sales", "POST", sale);
        setSale({ ...sale, id: crypto.randomUUID(), amount: "", note: "" });
        await Promise.all([loadReport(), loadCustomers()]);
        setNotice(
          "Registro guardado. El usuario debe actualizar el acceso de su cuenta en la app.",
        );
      }
      if (review === "member") {
        await api("/v1/admin/commerce/team", "PUT", member);
        setTeam(await api("/v1/admin/commerce/team"));
        setMember({ ...member, subject: "", name: "" });
      }
      setReview(null);
      setSaleOpen(false);
      setCustomerOpen(false);
      setTeamOpen(false);
    });
  }
  const canVoid = (s: Sale) =>
    actor.role !== "SELLER" || s.seller === actor.subject;
  const scope =
    roleNames[actor.role] +
    (actor.country
      ? " · " + actor.country
      : actor.role === "SUPERADMIN"
        ? " · Global"
        : "");
  const note =
    actor.role === "SUPERADMIN"
      ? "Acceso global. Tus vendedores directos también pueden consultar tus ventas."
      : actor.role === "LEADER"
        ? "Ventas de tu equipo en cualquier país. Estadísticas de viajes limitadas a tu país."
        : actor.parentRole === "SUPERADMIN"
          ? "Tus ventas y las de tu superadmin. Solo puedes anular tus propios registros."
          : "Clientes y ventas registrados por ti, dentro de tu equipo.";
  const newSale = (gift = false) => {
    setError("");
    setSale((v) => ({
      ...v,
      customer: "",
      method: gift ? "GIFT" : "CASH",
      amount: gift ? "0" : "",
      days: gift ? Math.min(v.days,30) : v.days,
    }));
    setSaleOpen(true);
  };
  const days = activityDays(report?.sales ?? []),
    maximum = Math.max(1, ...days.map((d) => d.count));
  const salesTable = (rows: Sale[]) => (
    <div className="table-wrap">
      <Table className="data-table" aria-label="Ventas y regalos">
        <TableHead>
          <TableRow>
            {[
              "Cliente",
              "Importe recibido",
              "Acceso",
              "Estado",
              "Registro",
              "",
            ].map((h, i) => (
              <TableCell key={i}>{h}</TableCell>
            ))}
          </TableRow>
        </TableHead>
        <TableBody>
          {rows.map((s) => (
            <TableRow key={s.id} hover>
              <TableCell>
                <button className="row-link" onClick={() => setSelectedSale(s)}>
                  {s.customerName}
                </button>
                <span className="table-secondary">
                  {s.country} · {methods[s.method]}
                </span>
              </TableCell>
              <TableCell>
                <span className="table-primary">
                  {money(s.amount, s.currency)}
                </span>
                <span className="table-secondary">{s.currency}</span>
              </TableCell>
              <TableCell>
                {s.days} días
                <span className="table-secondary">
                  Hasta {new Date(s.expiresAt).toLocaleDateString("es-MX")}
                </span>
              </TableCell>
              <TableCell>
                <Status
                  label={
                    s.voidedAt
                      ? "Anulado"
                      : s.method === "GIFT"
                        ? "Regalo"
                        : "Registrado"
                  }
                  tone={
                    s.voidedAt
                      ? "pink"
                      : s.method === "GIFT"
                        ? "lilac"
                        : "green"
                  }
                />
              </TableCell>
              <TableCell>
                <span className="table-secondary">{dateTime(s.createdAt)}</span>
              </TableCell>
              <TableCell>
                <Button size="small" onClick={() => setSelectedSale(s)}>
                  Ver detalle
                </Button>
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </div>
  );
  return (
    <DashboardShell
      pages={pages}
      page={page}
      onNavigate={navigate}
      scope={scope}
      account={<UserButton />}
    >
      {page === "play-prices" && actor.role === "SUPERADMIN" && <PlayPrices api={api} />}
      {page === "notifications" && <Notifications api={api} actor={actor} />}
      {page === "sales-statistics" && actor.role !== "SELLER" && <SalesStatisticsPanel api={api} actor={actor} team={team} />}
      {(page === "overview" || page === "sales") && (
        <PageHeading
          eyebrow={
            page === "overview"
              ? "tu operación, en perspectiva"
              : "gestión comercial"
          }
          title={
            page === "overview" ? "Todo bajo control." : "Ventas y regalos"
          }
          description={
            page === "overview"
              ? "Lo que recibes, a quién ayudas y cómo avanza tu operación."
              : "Registra cobros externos y concede acceso manual a tus clientes."
          }
          action={
            <>
              <Button
                onClick={() => newSale(true)}
                startIcon={<Icon name="gift" />}
              >
                Regalar días
              </Button>
              <Button
                className="primary-action"
                onClick={() => newSale()}
                startIcon={<Icon name="plus" />}
              >
                Registrar venta
              </Button>
            </>
          }
        />
      )}
      {(page === "overview" || page === "sales") && (
        <div className="scope-note">
          <Icon name="shield" size={17} />
          <span>{note}</span>
        </div>
      )}
      {error && (
        <Alert severity="error" onClose={() => setError("")} sx={{ mb: 2 }}>
          {error}
        </Alert>
      )}
      {notice && (
        <Alert severity="success" onClose={() => setNotice("")} sx={{ mb: 2 }}>
          {notice}
        </Alert>
      )}
      {busy && (
        <LinearProgress
          className="loading-inline"
          aria-label="Actualizando datos"
        />
      )}
      {(page === "overview" || page === "sales") && (
        <div className="content-stack">
          <Panel>
            <div className="filter-bar">
              <TextField
                disabled={busy}
                type="date"
                label="Desde"
                value={start}
                onChange={(e) => {
                  setStart(e.target.value);
                  setReport(null);
                }}
                slotProps={{ inputLabel: { shrink: true } }}
              />
              <TextField
                disabled={busy}
                type="date"
                label="Hasta · incluido"
                value={end}
                onChange={(e) => {
                  setEnd(e.target.value);
                  setReport(null);
                }}
                slotProps={{ inputLabel: { shrink: true } }}
              />
              <TextField
                disabled={busy}
                select
                label="País del cliente"
                value={country}
                onChange={(e) => {
                  setCountry(e.target.value);
                  setReport(null);
                }}
              >
                <MenuItem value="">Todos los permitidos</MenuItem>
                <MenuItem value="MX">México</MenuItem>
                <MenuItem value="CL">Chile</MenuItem>
              </TextField>
              <TextField
                disabled={busy}
                select
                label="Medio de cobro"
                value={method}
                onChange={(e) => {
                  setMethod(e.target.value);
                  setReport(null);
                }}
              >
                <MenuItem value="">Todos los medios</MenuItem>
                {Object.entries(methods).map(([id, label]) => (
                  <MenuItem key={id} value={id}>
                    {label}
                  </MenuItem>
                ))}
              </TextField>
              <Button
                disabled={busy}
                onClick={() => void action(() => loadReport())}
              >
                Consultar
              </Button>
            </div>
            <div className="summary-note">
              <span>
                {start} · {end} · fechas locales del navegador
              </span>
              <span>Importes separados por moneda</span>
            </div>
          </Panel>
          <div className="metrics-grid">
            {!report ? (
              <>
                {[
                  "Cobros recibidos",
                  "Ventas registradas",
                  "Días otorgados",
                  "Regalos",
                ].map((label) => (
                  <Metric
                    key={label}
                    label={label}
                    value="—"
                    detail={
                      busy
                        ? "Cargando datos…"
                        : "Consulta el periodo para ver resultados"
                    }
                  />
                ))}
              </>
            ) : (
              <>
                {
                  <Metric
                    label="Cobros recibidos"
                    value={
                      report.totals.length ? (
                        <span className="currency-values">
                          {report.totals.map((t) => (
                            <span key={t.currency}>
                              <small>{t.currency}</small>
                              {money(t.received, t.currency)}
                            </span>
                          ))}
                        </span>
                      ) : (
                        "—"
                      )
                    }
                    detail={
                      report.totals.length
                        ? "Importes separados · sin anulados"
                        : "Sin cobros en este periodo"
                    }
                    icon="wallet"
                  />
                }
                <Metric
                  label="Ventas registradas"
                  value={report.totals.reduce((n, t) => n + t.sales, 0)}
                  detail="Registros vigentes del periodo"
                  icon="check"
                  tone="lilac"
                />
                <Metric
                  label="Días otorgados"
                  value={report.totals.reduce((n, t) => n + t.days, 0)}
                  detail="Acceso manual · ventas y regalos"
                  icon="clock"
                  tone="blue"
                />
                <Metric
                  label="Regalos"
                  value={report.totals.reduce((n, t) => n + t.gifts, 0)}
                  detail="Días concedidos sin un cobro"
                  icon="gift"
                  tone="orange"
                />
              </>
            )}
          </div>
          {page === "overview" && (
            <div className="two-columns">
              <Panel title="Actividad reciente" eyebrow="Últimos siete días">
                <div className="status-line">
                  <span className="live-dot" />
                  Ventas y regalos · registros cargados
                </div>
                {report?.sales.length ? (
                  <div
                    className="activity-chart"
                    role="img"
                    aria-label={days
                      .map((d) => d.label + ": " + d.count + " registros")
                      .join(", ")}
                  >
                    {days.map((d) => (
                      <div className="activity-column" key={d.date}>
                        <span className="activity-count">{d.count}</span>
                        <div
                          className="activity-bar"
                          style={{
                            height:
                              Math.max(3, (d.count / maximum) * 132) + "px",
                          }}
                        />
                        <span className="activity-day">{d.label}</span>
                      </div>
                    ))}
                  </div>
                ) : (
                  <div className="chart-empty">
                    {busy
                      ? "Cargando actividad…"
                      : "No hay actividad en esta consulta."}
                  </div>
                )}
                <p className="quiet-note">
                  Conteo de la lista cargada; puede ser parcial si hay más
                  páginas. Los totales superiores provienen del servidor.
                </p>
              </Panel>
              <Panel
                title="Un paso adelante"
                eyebrow="accesos rápidos"
                tone="lilac"
              >
                <div className="quick-actions">
                  {[
                    {
                      icon: "wallet",
                      label: "Registrar una venta",
                      detail: "Concede acceso por un cobro recibido",
                      run: () => newSale(),
                    },
                    {
                      icon: "users",
                      label: "Invitar un cliente",
                      detail: "Envía un correo para completar el registro",
                      run: () => {
                        setError("");
                        setCustomerOpen(true);
                      },
                    },
                    {
                      icon: "gift",
                      label: "Regalar días de acceso",
                      detail: "Sin procesar un pago",
                      run: () => newSale(true),
                    },
                    ...(actor.role === "SUPERADMIN"
                      ? [
                          {
                            icon: "radar",
                            label: "Revisar ofertas recibidas",
                            detail: "Comprueba los envíos de las apps",
                            run: () => navigate("market"),
                          },
                        ]
                      : []),
                  ].map((a) => (
                    <button
                      className="quick-action"
                      key={a.label}
                      onClick={a.run}
                    >
                      <span className="subtle-icon">
                        <Icon name={a.icon} />
                      </span>
                      <span>
                        {a.label}
                        <small>{a.detail}</small>
                      </span>
                      <Icon name="arrow" size={18} />
                    </button>
                  ))}
                </div>
              </Panel>
            </div>
          )}
          <Panel
            className="panel-flush"
            title={
              page === "overview"
                ? "Últimos movimientos"
                : "Registros de ventas y regalos"
            }
            eyebrow="trazabilidad comercial"
            action={
              page === "overview" ? (
                <Button
                  onClick={() => navigate("sales")}
                  endIcon={<Icon name="arrow" size={16} />}
                >
                  Ver registros
                </Button>
              ) : undefined
            }
          >
            {report?.sales.length ? (
              salesTable(
                page === "overview" ? report.sales.slice(0, 5) : report.sales,
              )
            ) : (
              <EmptyState
                title={
                  busy
                    ? "Cargando tus registros"
                    : "Sin movimientos en este periodo"
                }
                description="Prueba otro rango o registra tu primera venta. Solo verás información dentro de tus permisos."
                icon="wallet"
                action={
                  <Button onClick={() => newSale()}>Registrar venta</Button>
                }
              />
            )}
            {page === "sales" && report?.nextBefore && (
              <Box sx={{ p: 2, textAlign: "center" }}>
                <Button
                  disabled={busy}
                  onClick={() =>
                    void action(() => loadReport(report.nextBefore!))
                  }
                >
                  Cargar más registros
                </Button>
              </Box>
            )}
          </Panel>
          <p className="quiet-note">
            Cobros registrados manualmente. No incluye compras automáticas de
            la tienda de aplicaciones ni procesa cargos o devoluciones.
          </p>
        </div>
      )}
      {page === "customers" && (
        <>
          <PageHeading
            eyebrow="relaciones que importan"
            title="Clientes y cuentas"
            description="Identifica a tus clientes y consulta la vigencia y el origen de su acceso."
            tone="lilac"
            action={
              <Button
                className="primary-action"
                onClick={() => {
                  setError("");
                  setCustomerOpen(true);
                }}
                startIcon={<Icon name="plus" />}
              >
                Invitar cliente
              </Button>
            }
          />
          <Panel title="Cuentas registradas sin asignar" eyebrow="registros de la app" tone="lilac">
            <Typography sx={{ mb: 2 }}>Las cuentas con país confirmado aparecen al equipo de ese país. Asignar una cuenta la incorpora a una cartera; no activa Premium ni registra una venta.</Typography>
            {directorySync && !directorySync.configured && <Alert severity="warning">La actualización automática de cuentas todavía no está disponible. Contacta al responsable del panel.</Alert>}
            {directorySync?.error && <Alert severity="warning">No se pudieron actualizar las cuentas. Se conserva el último listado; vuelve a intentar más tarde.</Alert>}
            {directorySync?.configured && <Typography variant="body2">{directorySync.running ? "Actualizando cuentas…" : directorySync.lastSuccess ? `Última actualización: ${dateTime(directorySync.lastSuccess)}` : "Esperando la primera actualización de cuentas…"}</Typography>}
            <Button disabled={busy} onClick={() => void action(loadCustomers)}>Actualizar registros</Button>
            {registrations.items.length ? <div className="table-wrap"><Table className="data-table" aria-label="Cuentas registradas sin asignar">
              <TableHead><TableRow>{["Cuenta", "País", "Vigencia y origen", "Acciones"].map(label => <TableCell key={label}>{label}</TableCell>)}</TableRow></TableHead>
              <TableBody>{registrations.items.map(account => <TableRow key={account.subject}>
                <TableCell>{account.name || "Cuenta de Conviene"}<AccountEmail {...account} /></TableCell>
                <TableCell>{account.country ?? "Pendiente de confirmar en la app"}</TableCell>
                <TableCell><CustomerAccessDetails access={account.access} /></TableCell>
                <TableCell><Button disabled={busy || !account.country} onClick={() => setAssignment({ account, seller: actor.subject })}>Asignar a cartera</Button></TableCell>
              </TableRow>)}</TableBody>
            </Table></div> : <Typography>No hay cuentas pendientes de asignación en este ámbito.</Typography>}
            {registrations.nextBefore && <Button disabled={busy} onClick={() => void action(() => loadRegistrations(registrations.nextBefore!))}>Cargar más registros</Button>}
          </Panel>
          <Panel
            title={actor.role === "LEADER" ? "Clientes de tu país y cartera" : "Tu cartera"}
            eyebrow="hasta 100 resultados por búsqueda"
            tone="lilac"
          >
            <Box
              component="form"
              onSubmit={(e) => {
                e.preventDefault();
                void action(loadCustomers);
              }}
              sx={{ display: "flex", gap: 2, mb: 3 }}
            >
              <TextField
                disabled={busy}
                label="Nombre o correo electrónico"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
              />
              <Button
                type="submit"
                disabled={busy}
                startIcon={<Icon name="search" />}
              >
                Buscar
              </Button>
            </Box>
            {customers.length ? (
              <div className="table-wrap">
                <Table className="data-table" aria-label="Clientes y cuentas">
                  <TableHead>
                    <TableRow>
                      {[
                        "Cliente",
                        "Cuenta de Conviene",
                        "Vigencia y origen",
                        "Acciones",
                      ].map((h) => (
                        <TableCell key={h}>{h}</TableCell>
                      ))}
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {customers.map((c) => (
                      <TableRow key={c.id} hover>
                        <TableCell>
                          <span className="table-primary">{c.name}</span>
                          <span className="table-secondary">{c.country}</span>
                          <AccountEmail {...c} fallback={c.phone || "Sin contacto adicional"} />
                        </TableCell>
                        <TableCell>
                          <span className="table-secondary">
                            Vendedor: {c.seller}
                          </span>
                        </TableCell>
                        <TableCell>
                          <CustomerAccessDetails access={c.access} />
                        </TableCell>
                        <TableCell>
                          <Button
                            size="small"
                            onClick={() => {
                              setSale({
                                ...sale,
                                customer: c.id,
                                currency: c.country === "CL" ? "CLP" : "MXN",
                              });
                              setError("");
                              setSaleOpen(true);
                            }}
                          >
                            Asignar venta o regalo
                          </Button>
                        </TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </div>
            ) : (
              <EmptyState
                title="No encontramos clientes"
                description="Busca por nombre o agrega una cuenta existente de Conviene."
                icon="users"
              />
            )}
          </Panel>
          <p className="quiet-note">
            La vigencia se consulta automáticamente. Las ventas y regalos del admin
            y las compras vinculadas de Google Play conservan su origen y sus fechas.
          </p>
        </>
      )}
      {page === "team" && actor.role !== "SELLER" && (
        <>
          <PageHeading
            eyebrow="personas que suman"
            title="Tu equipo"
            description="Asigna rangos y administra el acceso de tu estructura comercial."
            tone="pink"
            action={
              <Button
                className="primary-action"
                onClick={() => {
                  setMember({
                    subject: "",
                    name: "",
                    role: "SELLER",
                    country: actor.country ?? "MX",
                    parent: actor.subject,
                    active: true,
                  });
                  setError("");
                  setTeamOpen(true);
                }}
                startIcon={<Icon name="plus" />}
              >
                Invitar miembro
              </Button>
            }
          />
          <Panel
            title="Miembros del equipo"
            eyebrow={
              team.filter((m) => m.active).length +
              " activos · " +
              team.length +
              " visibles"
            }
            tone="pink"
          >
            {team.length ? (
              <div className="table-wrap">
                <Table className="data-table" aria-label="Equipo comercial">
                  <TableHead>
                    <TableRow>
                      {[
                        "Miembro",
                        "Rango",
                        "País / superior",
                        "Estado",
                        "",
                      ].map((h, i) => (
                        <TableCell key={i}>{h}</TableCell>
                      ))}
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {team.map((m) => (
                      <TableRow key={m.subject} hover>
                        <TableCell>
                          <span className="table-primary">{m.name}</span>
                          <span className="table-secondary">{m.usesApp ? "App: perfil confirmado" : "App: uso sin confirmar"}</span>
                        </TableCell>
                        <TableCell>{roles[m.role]}</TableCell>
                        <TableCell>
                          {m.country}
                          <span className="table-secondary mono">
                            {m.parent === actor.subject ? "Mi equipo" : team.find(parent => parent.subject === m.parent)?.name ?? "Administración general"}
                          </span>
                        </TableCell>
                        <TableCell>
                          <Status
                            label={m.active ? "Activo" : "Desactivado"}
                            tone={m.active ? "green" : "pink"}
                          />
                        </TableCell>
                        <TableCell>
                          <Button
                            disabled={busy}
                            size="small"
                            onClick={() => {
                              setMember({ ...m, active: !m.active });
                              setReview("member");
                            }}
                          >
                            {m.active ? "Desactivar" : "Reactivar"}
                          </Button>
                          <Button
                            disabled={busy || m.subject === actor.subject}
                            size="small"
                            color="error"
                            onClick={() => { setError(""); setRemovingMember(m); }}
                          >
                            Eliminar
                          </Button>
                        </TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </div>
            ) : (
              <EmptyState
                title="Tu equipo comienza aquí"
                description="Invita por correo a las personas que formarán tu equipo."
                icon="team"
              />
            )}
          </Panel>
        </>
      )}
      {page === "country" && actor.role === "LEADER" && (
        <CountryStatistics api={api} country={actor.country!} />
      )}
      {page === "audit" && actor.role === "SUPERADMIN" && (
        <CommercialAudit api={api} />
      )}
      {actor.role === "SUPERADMIN" &&
        marketPages.some((p) => p.id === page) && (
          <MarketAdmin api={api} page={page} />
        )}
      <Dialog
        open={saleOpen}
        onClose={() => {
          if (!busy) setSaleOpen(false);
        }}
        fullWidth
        maxWidth="sm"
      >
        <DialogTitle>Venta o regalo de acceso</DialogTitle>
        <DialogContent>
          {error && (
            <Alert severity="error" sx={{ mb: 2 }}>
              {error}
            </Alert>
          )}
          <Stack spacing={2}>
            <Alert severity="info">
              Este formulario registra un pago que ya recibiste por fuera. No
              cobra tarjetas ni procesa transferencias. Los días se suman al
              acceso manual vigente, o empiezan hoy si no lo hay. Una compra de
              la tienda de aplicaciones mantiene su vigencia independiente.
            </Alert>
            {saleOpen && <SalesCustomerPicker api={api} actor={actor} disabled={busy}
              onSelect={customer => {
                if(customer) setCustomers(old => [{ ...customer, access: customer.access ?? old.find(c => c.id === customer.id)?.access },...old.filter(c => c.id !== customer.id)]);
                setSale(old => ({ ...old, customer: customer?.id ?? "", currency: customer?.country === "CL" ? "CLP" : "MXN" }));
              }} onInvited={() => setInvitationRevision(v => v + 1)} />}
            <Stack
              className="dialog-fields-grid"
              direction={{ xs: "column", sm: "row" }}
              spacing={2}
            >
              <TextField
                select
                label="Medio"
                value={sale.method}
                onChange={(e) =>
                  setSale({
                    ...sale,
                    method: e.target.value,
                    amount: e.target.value === "GIFT" ? "0" : "",
                    days: e.target.value === "GIFT" ? Math.min(sale.days, 30) : sale.days,
                  })
                }
              >
                {Object.entries(methods).map(([k, v]) => (
                  <MenuItem key={k} value={k}>
                    {v}
                  </MenuItem>
                ))}
              </TextField>
              <TextField
                label="Importe recibido"
                inputMode="decimal"
                value={sale.amount}
                disabled={sale.method === "GIFT"}
                onChange={(e) => setSale({ ...sale, amount: e.target.value })}
              />
              <TextField
                select
                label="Moneda"
                value={sale.currency}
                onChange={(e) => setSale({ ...sale, currency: e.target.value })}
              >
                {["MXN", "CLP"].map((v) => (
                  <MenuItem key={v} value={v}>
                    {v}
                  </MenuItem>
                ))}
              </TextField>
              <TextField
                label="Días de acceso"
                type="number"
                value={sale.days}
                slotProps={{ htmlInput: { min: 1, max: sale.method === "GIFT" ? 30 : 3660 } }}
                helperText={sale.method === "GIFT" ? "Máximo 30 días por regalo" : undefined}
                onChange={(e) =>
                  setSale({ ...sale, days: Number(e.target.value) })
                }
              />
            </Stack>
            <TextField
              label="Nota / referencia del cobro (sin datos de tarjeta)"
              value={sale.note}
              onChange={(e) => setSale({ ...sale, note: e.target.value })}
              slotProps={{ htmlInput: { maxLength: 500 } }}
            />
            <Button
              variant="outlined"
              disabled={busy}
              onClick={() => void action(async () => reviewSale())}
            >
              Revisar registro
            </Button>
          </Stack>
          <p className="quiet-note">
            Los importes se registran manualmente. No se procesa un cargo.
          </p>
        </DialogContent>
        <DialogActions>
          <Button disabled={busy} onClick={() => setSaleOpen(false)}>
            Cerrar
          </Button>
        </DialogActions>
      </Dialog>
      <Dialog open={assignment !== null} onClose={() => { if(!busy) setAssignment(null); }} fullWidth maxWidth="sm">
        <DialogTitle>Asignar cuenta a una cartera</DialogTitle>
        <DialogContent>
          {error && <Alert severity="error">{error}</Alert>}
          <Typography sx={{ mb: 2 }}>{assignment?.account.name || assignment?.account.displayEmail || assignment?.account.email || "Cuenta de Conviene"} · {assignment?.account.country}</Typography>
          {assignment && <Box sx={{ mb: 2 }}><AccountEmail {...assignment.account} /></Box>}
          <TextField select fullWidth label="Responsable comercial" value={assignment?.seller ?? ""} disabled={busy} onChange={event => setAssignment(value => value ? { ...value, seller: event.target.value } : null)}>
            <MenuItem value={actor.subject}>Mi cartera</MenuItem>
            {team.filter(member => member.active && member.country === assignment?.account.country && member.subject !== actor.subject).map(member => <MenuItem key={member.subject} value={member.subject}>{member.name} · {roleNames[member.role as keyof typeof roleNames] ?? member.role}</MenuItem>)}
          </TextField>
          <Typography sx={{ mt: 2 }}>Esta asignación no cambia ventas anteriores ni concede acceso Premium.</Typography>
        </DialogContent>
        <DialogActions>
          <Button disabled={busy} onClick={() => setAssignment(null)}>Cancelar</Button>
          <Button disabled={busy || !assignment?.seller} onClick={() => void action(async () => {
            if(!assignment) return;
            await api(`/v1/admin/commerce/registrations/${encodeURIComponent(assignment.account.subject)}/assign`, "POST", { seller: assignment.seller });
            setAssignment(null); await loadCustomers(); setNotice("Cuenta asignada a la cartera seleccionada.");
          })}>Confirmar asignación</Button>
        </DialogActions>
      </Dialog>
      {(page === "customers" || page === "team") && <InvitationHistory api={api} kind={page === "customers" ? "CUSTOMER" : "TEAM"} revision={invitationRevision}
        onRefresh={async () => { await loadCustomers(); setTeam(await api<Staff[]>("/v1/admin/commerce/team")); }} />}
      <InvitationDialog api={api} actor={actor} team={team} kind="CUSTOMER" open={customerOpen}
        onClose={() => setCustomerOpen(false)} onSent={() => { setCustomerOpen(false); setInvitationRevision(v => v + 1); setNotice("Invitación enviada. El cliente aparecerá en tu cartera cuando complete su registro."); }} />
      <InvitationDialog api={api} actor={actor} team={team} kind="SELLER" open={teamOpen}
        onClose={() => setTeamOpen(false)} onSent={existing => {
          setTeamOpen(false); setInvitationRevision(v => v + 1);
          setNotice(existing ? "Cuenta agregada al equipo. Ya puede entrar al panel con su cuenta actual." : "Invitación enviada. El miembro se incorporará al equipo cuando termine su registro.");
        }} />
      <Dialog
        open={!!selectedSale}
        onClose={() => setSelectedSale(null)}
        fullWidth
        maxWidth="sm"
      >
        <DialogTitle>Detalle del registro</DialogTitle>
        <DialogContent>
          {selectedSale && (
            <>
              <Status
                label={
                  selectedSale.voidedAt
                    ? "Anulado"
                    : selectedSale.method === "GIFT"
                      ? "Regalo"
                      : "Venta"
                }
                tone={selectedSale.voidedAt ? "pink" : "green"}
              />
              <Typography variant="h4" sx={{ mt: 2 }}>
                {money(selectedSale.amount, selectedSale.currency)}
              </Typography>
              <dl className="details-list">
                {Object.entries({
                  Cliente: selectedSale.customerName,
                  Cuenta: selectedSale.subject,
                  País: selectedSale.country,
                  Medio: methods[selectedSale.method],
                  Días: selectedSale.days,
                  Vendedor: selectedSale.seller,
                  Registro: dateTime(selectedSale.createdAt),
                  Inicio: dateTime(selectedSale.startsAt),
                  Vencimiento: dateTime(selectedSale.expiresAt),
                  Referencia: selectedSale.note || "Sin nota",
                  ID: selectedSale.id,
                  ...(selectedSale.voidReason
                    ? { "Motivo de anulación": selectedSale.voidReason }
                    : {}),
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
          <Button onClick={() => setSelectedSale(null)}>Cerrar</Button>
          {selectedSale && !selectedSale.voidedAt && canVoid(selectedSale) && (
            <Button
              disabled={busy}
              color="error"
              onClick={() => {
                setVoiding(selectedSale);
                setReason("");
              }}
            >
              Anular registro
            </Button>
          )}
        </DialogActions>
      </Dialog>
      <Dialog open={removingMember !== null} onClose={() => { if (!busy) setRemovingMember(null); }} fullWidth maxWidth="sm">
        <DialogTitle>Eliminar miembro del equipo</DialogTitle>
        <DialogContent>
          {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
          <Typography sx={{ mb: 2 }}>¿Eliminar a {removingMember?.name} del equipo?</Typography>
          <Typography sx={{ mb: 2 }}>Dejará de aparecer en el equipo y perderá el acceso comercial. Su cuenta de Conviene, clientes, ventas y días concedidos se conservarán.</Typography>
          {removingMember?.role === "LEADER" && <Alert severity="info">Para eliminar a un líder, primero elimina a los miembros que tenga a cargo, incluso si están desactivados.</Alert>}
        </DialogContent>
        <DialogActions>
          <Button disabled={busy} onClick={() => setRemovingMember(null)}>Cancelar</Button>
          <Button color="error" disabled={busy || !removingMember} onClick={() => void action(async () => {
            await api(`/v1/admin/commerce/team/${encodeURIComponent(removingMember!.subject)}`, "DELETE");
            setRemovingMember(null);
            setTeam(await api<Staff[]>("/v1/admin/commerce/team"));
            setNotice("Miembro eliminado del equipo. Se conservaron su cuenta y el historial comercial.");
          })}>Eliminar miembro</Button>
        </DialogActions>
      </Dialog>
      <Dialog
        open={!!review}
        onClose={() => {
          if (!busy) setReview(null);
        }}
        fullWidth
        maxWidth="sm"
      >
        <DialogTitle>
          Confirmar{" "}
          {review === "sale" ? "venta o regalo" : "miembro"}
        </DialogTitle>
        <DialogContent>
          {error && (
            <Alert severity="error" sx={{ mb: 2 }}>
              {error}
            </Alert>
          )}
          <Typography>
            Revisa los datos antes de guardar. Los cobros registrados no
            procesan dinero automáticamente.
          </Typography>
          <dl className="details-list">
            {Object.entries(
              review === "sale"
                ? {
                    Cliente:
                      customers.find((c) => c.id === sale.customer)?.name ??
                      sale.customer,
                    Importe: sale.amount + " " + sale.currency,
                    Medio: methods[sale.method],
                    Días: sale.days,
                    Nota: sale.note,
                  }
                : { Nombre: member.name, Rango: roles[member.role], País: member.country, Estado: member.active ? "Activo" : "Desactivado" },
            ).map(([label, value]) => (
              <div key={label}>
                <dt>{label}</dt>
                <dd>
                  {typeof value === "boolean"
                    ? value
                      ? "Activo"
                      : "Desactivado"
                    : String(value || "?")}
                </dd>
              </div>
            ))}
          </dl>
        </DialogContent>
        <DialogActions>
          <Button disabled={busy} onClick={() => setReview(null)}>
            Cancelar
          </Button>
          <Button disabled={busy} onClick={() => void submit()}>
            Confirmar
          </Button>
        </DialogActions>
      </Dialog>
      <Dialog
        open={!!voiding}
        onClose={() => {
          if (!busy) setVoiding(null);
        }}
        fullWidth
      >
        <DialogTitle>Anular venta o regalo</DialogTitle>
        <DialogContent>
          <Alert severity="warning">
            Retira únicamente el acceso concedido por este registro y lo excluye
            de los totales. No devuelve dinero automáticamente ni anula otros
            registros. Los accesos posteriores conservan sus fechas originales.
          </Alert>
          <TextField
            fullWidth
            sx={{ mt: 2 }}
            label="Motivo obligatorio"
            value={reason}
            onChange={(e) => setReason(e.target.value)}
          />
        </DialogContent>
        <DialogActions>
          <Button disabled={busy} onClick={() => setVoiding(null)}>
            Cancelar
          </Button>
          <Button
            color="error"
            disabled={busy || !reason.trim()}
            onClick={() =>
              void action(async () => {
                await api(
                  `/v1/admin/commerce/sales/${voiding!.id}/void`,
                  "POST",
                  { reason },
                );
                setVoiding(null);
                setSelectedSale(null);
                await Promise.all([loadReport(), loadCustomers()]);
              })
            }
          >
            Confirmar anulación
          </Button>
        </DialogActions>
      </Dialog>
    </DashboardShell>
  );
}
function CommercialAudit({ api }: { api: Api }) {
  type Entry = {
    id: number;
    actor: string;
    action: string;
    resource: string;
    createdAt: number;
  };
  const [rows, setRows] = useState<Entry[]>([]),
    [error, setError] = useState(""),
    [busy, setBusy] = useState(false),
    [more, setMore] = useState(false);
  async function load(before?: number) {
    setBusy(true);
    setError("");
    try {
      const next = await api<Entry[]>(
        `/v1/admin/commerce/audit${before ? `?before=${before}` : ""}`,
      );
      setRows((old) => (before ? [...old, ...next] : next));
      setMore(next.length === 50);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Error de auditoría");
    } finally {
      setBusy(false);
    }
  }
  useEffect(() => {
    void load();
  }, [api]);
  return (
    <>
      <PageHeading
        eyebrow="transparencia y control"
        title="Auditoría comercial"
        description="El historial de las acciones realizadas en tu operación."
        tone="blue"
        action={
          <Button
            disabled={busy}
            onClick={() => void load()}
            startIcon={<Icon name="refresh" />}
          >
            Actualizar
          </Button>
        }
      />
      {error && (
        <Alert severity="error" sx={{ mb: 2 }}>
          {error}
        </Alert>
      )}
      <Panel
        className="panel-flush"
        title="Actividad registrada"
        eyebrow="exclusivo del superadmin"
        tone="blue"
      >
        {rows.length ? (
          <div className="table-wrap">
            <Table className="data-table">
              <TableHead>
                <TableRow>
                  {["Fecha", "Acción", "Actor", "Recurso"].map((h) => (
                    <TableCell key={h}>{h}</TableCell>
                  ))}
                </TableRow>
              </TableHead>
              <TableBody>
                {rows.map((r) => (
                  <TableRow key={r.id}>
                    <TableCell>{dateTime(r.createdAt)}</TableCell>
                    <TableCell>
                      <span className="audit-action">{r.action}</span>
                    </TableCell>
                    <TableCell className="mono">{r.actor}</TableCell>
                    <TableCell className="mono">{r.resource}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </div>
        ) : (
          <EmptyState
            title={busy ? "Cargando historial" : "Todavía no hay actividad"}
            description="Las acciones comerciales aparecerán aquí."
            icon="history"
          />
        )}
        {more && (
          <Box sx={{ p: 2 }}>
            <Button disabled={busy} onClick={() => void load(rows.at(-1)!.id)}>
              Cargar anteriores
            </Button>
          </Box>
        )}
      </Panel>
    </>
  );
}

function CountryStatistics({ api, country }: { api: Api; country: string }) {
  const [platform, setPlatform] = useState("UBER"),
    [metric, setMetric] = useState("OFFER_PER_KM"),
    [hour, setHour] = useState(""),
    [weekday, setWeekday] = useState(""),
    [stats, setStats] = useState<Stats | null>(null),
    [error, setError] = useState(""),
    [busy, setBusy] = useState(false);
  const filter = {
    country,
    platform,
    metric,
    serviceType: "RIDE",
    fareBasis: "DRIVER_PAYMENT",
    hour: hour === "" ? null : Number(hour),
    weekday: weekday === "" ? null : Number(weekday),
  };
  async function query() {
    setBusy(true);
    setError("");
    try {
      const until = Date.now();
      setStats(
        await api("/v1/analytics/query", "POST", {
          ...filter,
          from: until - 28 * 86400000,
          until,
        }),
      );
    } catch (e) {
      setError(e instanceof Error ? e.message : "Error de consulta");
    } finally {
      setBusy(false);
    }
  }
  return (
    <div className="content-stack">
      <PageHeading
        eyebrow={"inteligencia de mercado · " + country}
        title="El pulso de tu país"
        description="Tarifas ofrecidas durante los últimos 28 días. No son ingresos de jornada."
        tone="orange"
      />
      {error && <Alert severity="error">{error}</Alert>}
      <Panel title="Consulta de mercado" tone="orange">
        <div className="form-grid">
          <TextField
            select
            label="Plataforma"
            value={platform}
            onChange={(e) => {
              setPlatform(e.target.value);
              setStats(null);
            }}
          >
            {["UBER", ...(country === "MX" ? ["DIDI"] : []), "INDRIVE"].map(
              (p) => (
                <MenuItem key={p} value={p}>
                  {p}
                </MenuItem>
              ),
            )}
          </TextField>
          <TextField
            select
            label="Indicador"
            value={metric}
            onChange={(e) => {
              setMetric(e.target.value);
              setStats(null);
            }}
          >
            <MenuItem value="OFFER_PER_KM">Pago por km</MenuItem>
            <MenuItem value="OFFER_PER_HOUR">Pago por hora de oferta</MenuItem>
          </TextField>
          <TextField
            label="Hora local · 0 a 23, opcional"
            type="number"
            value={hour}
            onChange={(e) => {
              setHour(e.target.value);
              setStats(null);
            }}
          />
          <TextField
            label="Día · 1 lunes a 7 domingo, opcional"
            type="number"
            value={weekday}
            onChange={(e) => {
              setWeekday(e.target.value);
              setStats(null);
            }}
          />
        </div>
        <Button disabled={busy} sx={{ mt: 2 }} onClick={() => void query()}>
          Consultar
        </Button>
      </Panel>
      {stats && (
        <Panel title="Resultado comparable">
          <Typography variant="h4">
            {stats.median
              ? stats.median + " " + stats.currency
              : "Datos insuficientes"}
          </Typography>
          <Typography color="text.secondary">
            {stats.sampleSize} ofertas · {stats.contributors} cuentas ·{" "}
            {stats.availability}
          </Typography>
          {stats.limitations.map((l, i) => (
            <Typography className="quiet-note" key={i}>
              {l}
            </Typography>
          ))}
        </Panel>
      )}
      <Trend
        key={JSON.stringify(filter)}
        api={api}
        filter={filter}
        onError={setError}
      />
    </div>
  );
}
