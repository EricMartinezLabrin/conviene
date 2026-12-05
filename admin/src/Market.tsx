import { useEffect, useState } from "react";
import {
  Alert,
  Box,
  Button,
  Card,
  CardContent,
  Checkbox,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  FormControlLabel,
  LinearProgress,
  MenuItem,
  Stack,
  TextField,
  Typography,
  Chip,
} from "@mui/material";
import { money } from "./dashboard";
import { policyLabels, type Health, type Reference, type Stats } from "./api";
import { Trend, Governance, OperationalMetrics, type Region } from "./Analysis";
import { EmptyState, Icon, Metric, PageHeading, Panel } from "./DashboardUI";
import { OffersDashboard } from "./OffersDashboard";
import type { MarketProps } from "./Commerce";
export default function MarketAdmin({ api, page }: MarketProps) {
  const tab =
    (
      {
        market: 0,
        references: 1,
        policy: 2,
        operations: 3,
        regions: 4,
        receipts: 5,
      } as Record<string, number>
    )[page] ?? 0;
  const [role, setRole] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [health, setHealth] = useState<Health | null>(null);
  const [references, setReferences] = useState<Reference[]>([]);
  const [policy, setPolicy] = useState<Record<string, number | string>>({});
  const [confirm, setConfirm] = useState<{
    title: string;
    body: unknown;
    path: string;
  } | null>(null);
  const [country, setCountry] = useState<"MX" | "CL">("MX");
  const [platform, setPlatform] = useState<"UBER" | "DIDI" | "INDRIVE">("UBER");
  const [metric, setMetric] = useState("OFFER_PER_KM");
  const [region, setRegion] = useState("");
  const [regions, setRegions] = useState<Region[]>([]);
  const [stats, setStats] = useState<Stats | null>(null);
  const [ref, setRef] = useState<Reference | null>(null);
  const [serviceType, setServiceType] = useState("RIDE");
  const [fareBasis, setFareBasis] = useState("DRIVER_PAYMENT");
  const [state, setState] = useState("");
  const [hour, setHour] = useState("");
  const [weekday, setWeekday] = useState("");
  const [percentile, setPercentile] = useState(50);
  async function action(fn: () => Promise<void>) {
    setBusy(true);
    setError("");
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
  async function load() {
    if (!api) return;
    const me = await api<{ role: string }>("/v1/admin/market/me");
    setRole(me.role);
    await Promise.all([
      api<Region[]>("/v1/market/regions").then(setRegions),
      ...(tab === 3
        ? [api<Health>("/v1/admin/market/health").then(setHealth)]
        : []),
      ...(tab === 1
        ? [api<Reference[]>("/v1/admin/market/references").then(setReferences)]
        : []),
      ...(tab === 2
        ? [
            api<Record<string, number | string>>(
              "/v1/admin/market/policy",
            ).then(setPolicy),
          ]
        : []),
    ]);
  }
  useEffect(() => {
    void action(load);
  }, [api, tab]);
  useEffect(() => {
    setStats(null);
  }, [
    country,
    platform,
    metric,
    region,
    serviceType,
    fareBasis,
    state,
    hour,
    weekday,
    percentile,
  ]);
  const canWrite = role === "admin";
  async function query() {
    if (!api) return;
    const until = new Date();
    until.setUTCHours(0, 0, 0, 0);
    until.setUTCDate(until.getUTCDate() + 1);
    await action(async () =>
      setStats(
        await api<Stats>("/v1/analytics/query", "POST", {
          country,
          platform,
          metric,
          from: until.getTime() - 28 * 86400000,
          until: until.getTime(),
          regionId: region || null,
          serviceType,
          fareBasis,
          state: state || null,
          hour: hour === "" ? null : Number(hour),
          weekday: weekday === "" ? null : Number(weekday),
          granularity: "DAY",
          percentile,
        }),
      ),
    );
  }
  function newReference() {
    setRef({
      id: crypto.randomUUID(),
      country,
      platform,
      serviceType: "RIDE",
      fareBasis: "DRIVER_PAYMENT",
      metric,
      value: "",
      source: "",
      sourceUrl: "",
      methodology: "",
      validFrom: Date.now(),
      validUntil: Date.now() + 30 * 86400000,
      provisional: true,
      published: false,
      scope: "NATIONAL",
      confidence: "LOW",
    });
  }
  const heading = {
    market: [
      "inteligencia de mercado",
      "El pulso del mercado",
      "Compara tarifas equivalentes. Los filtros no modifican las ofertas recibidas.",
    ],
    receipts: [
      "datos que llegan de las apps",
      "Ofertas recibidas",
      "Comprueba la recopilación, incluso cuando aún no hay una muestra publicable.",
    ],
    references: [
      "contexto para decidir",
      "Referencias de mercado",
      "Fuentes, vigencia y metodología. Tú decides cuándo publicar.",
    ],
    operations: [
      "salud del sistema",
      "Estado de la operación",
      "Estado consultado del servidor, almacenamiento y tareas de procesamiento.",
    ],
    policy: [
      "conservación responsable",
      "Retención y calidad",
      "Define los plazos y los requisitos de una muestra representativa.",
    ],
    regions: [
      "trazabilidad del mercado",
      "Regiones y auditoría",
      "Catálogo territorial e historial de acciones administrativas.",
    ],
  }[
    page as
      | "market"
      | "receipts"
      | "references"
      | "operations"
      | "policy"
      | "regions"
  ] ?? ["mercado", "Mercado", ""];
  return (
    <div className="content-stack">
      {tab !== 0 && tab !== 5 && (
        <PageHeading
          eyebrow={heading[0]}
          title={heading[1]}
          description={heading[2]}
          tone={tab < 3 || tab === 5 ? "orange" : "blue"}
          action={
            <Button
              disabled={busy}
              onClick={() => void action(load)}
              startIcon={<Icon name="refresh" />}
            >
              Actualizar
            </Button>
          }
        />
      )}
      {error && (
        <Alert severity="error" onClose={() => setError("")}>
          {error}
        </Alert>
      )}
      {busy && <LinearProgress aria-label="Consultando mercado" />}
      {role && (
        <>
          {(tab === 0 || tab === 5) && (
            <OffersDashboard api={api} regions={regions} />
          )}
          <div className="market-content">
            {tab === 0 && (
              <details className="advanced-market">
                <summary>Análisis de tarifas · avanzado</summary>
                <div className="content-stack">
                  <Panel
                    title="Consulta de tarifas"
                    eyebrow="datos comparables · últimos 28 días"
                    tone="orange"
                  >
                    <Stack
                      className="market-filter-stack"
                      direction={{ xs: "column", sm: "row" }}
                      spacing={2}
                    >
                      <TextField
                        select
                        label="País"
                        value={country}
                        onChange={(e) => {
                          const c = e.target.value as "MX" | "CL";
                          setCountry(c);
                          setRegion("");
                          if (c === "CL" && platform === "DIDI")
                            setPlatform("UBER");
                        }}
                      >
                        <MenuItem value="MX">México · MXN</MenuItem>
                        <MenuItem value="CL">Chile · CLP</MenuItem>
                      </TextField>
                      <TextField
                        select
                        label="Plataforma"
                        value={platform}
                        onChange={(e) =>
                          setPlatform(e.target.value as typeof platform)
                        }
                      >
                        {[
                          "UBER",
                          ...(country === "MX" ? ["DIDI"] : []),
                          "INDRIVE",
                        ].map((p) => (
                          <MenuItem key={p} value={p}>
                            {p}
                          </MenuItem>
                        ))}
                      </TextField>
                      <TextField
                        select
                        label="Ciudad"
                        value={region}
                        onChange={(e) => setRegion(e.target.value)}
                        sx={{ minWidth: 180 }}
                      >
                        <MenuItem value="">Nacional</MenuItem>
                        {regions
                          .filter((r) => r.country === country)
                          .map((r) => (
                            <MenuItem key={r.id} value={r.id}>
                              {r.name}
                            </MenuItem>
                          ))}
                      </TextField>
                      <TextField
                        select
                        label="Indicador"
                        value={metric}
                        onChange={(e) => setMetric(e.target.value)}
                      >
                        <MenuItem value="OFFER_PER_KM">Tarifa por km</MenuItem>
                        <MenuItem value="OFFER_PER_HOUR">
                          Tarifa por hora de oferta
                        </MenuItem>
                        <MenuItem value="SHIFT_REVENUE_PER_HOUR">
                          Facturación por hora de jornada
                        </MenuItem>
                      </TextField>
                      <Button disabled={busy} onClick={() => void query()}>
                        Consultar
                      </Button>
                    </Stack>
                    <Stack
                      className="market-filter-stack"
                      direction={{ xs: "column", sm: "row" }}
                      spacing={2}
                      useFlexGap
                      sx={{ flexWrap: "wrap" }}
                    >
                      <TextField
                        select
                        label="Servicio"
                        value={serviceType}
                        onChange={(e) => setServiceType(e.target.value)}
                      >
                        {[
                          ["RIDE", "Pasajeros"],
                          ["RIDE_PLUS", "Viaje+"],
                          ["DELIVERY", "Reparto"],
                          ["UNKNOWN", "Sin identificar"],
                        ].map(([v, l]) => (
                          <MenuItem key={v} value={v}>
                            {l}
                          </MenuItem>
                        ))}
                      </TextField>
                      <TextField
                        select
                        label="Base de tarifa"
                        value={fareBasis}
                        onChange={(e) => setFareBasis(e.target.value)}
                      >
                        <MenuItem value="DRIVER_PAYMENT">
                          Pago al conductor
                        </MenuItem>
                        <MenuItem value="GROSS_BEFORE_COMMISSION">
                          Antes de comisión
                        </MenuItem>
                      </TextField>
                      <TextField
                        select
                        label="Confirmación"
                        value={state}
                        onChange={(e) => setState(e.target.value)}
                      >
                        {[
                          ["", "Todas"],
                          ["RECEIVED", "Recibida"],
                          ["ACCEPTED_CONFIRMED", "Aceptación confirmada"],
                          ["COMPLETED_CONFIRMED", "Finalización confirmada"],
                        ].map(([v, l]) => (
                          <MenuItem key={v} value={v}>
                            {l}
                          </MenuItem>
                        ))}
                      </TextField>
                      <TextField
                        label="Hora local (0–23; vacío todas)"
                        type="number"
                        value={hour}
                        onChange={(e) => setHour(e.target.value)}
                      />
                      <TextField
                        label="Día (1 lunes–7 domingo)"
                        type="number"
                        value={weekday}
                        onChange={(e) => setWeekday(e.target.value)}
                      />
                      <TextField
                        label="Percentil (1–99)"
                        type="number"
                        value={percentile}
                        onChange={(e) => setPercentile(Number(e.target.value))}
                      />
                    </Stack>
                    {stats && (
                      <Box sx={{ mt: 3 }}>
                        <div className="metrics-grid">
                          <Metric
                            label="Mediana de la tarifa"
                            value={
                              stats.median
                                ? money(stats.median, stats.currency)
                                : "Sin referencia"
                            }
                            detail={stats.source ?? "Sin fuente comparable"}
                            tone="orange"
                          />
                          <Metric
                            label="Ofertas comparables"
                            value={stats.sampleSize}
                            detail="Coinciden con los filtros de consulta"
                            icon="radar"
                          />
                          <Metric
                            label="Cuentas representadas"
                            value={stats.contributors}
                            detail="Cota inferior · no personas verificadas"
                            icon="users"
                            tone="lilac"
                          />
                          <Metric
                            label="Muestra"
                            value={
                              (
                                {
                                  AVAILABLE: "Disponible",
                                  INSUFFICIENT: "Insuficiente",
                                  MISSING: "Sin coincidencias",
                                  STALE: "Antigua",
                                  UNSUPPORTED: "No compatible",
                                } as Record<string, string>
                              )[stats.availability] ?? stats.availability
                            }
                            detail={
                              "Confianza " +
                              (
                                {
                                  LOW: "baja",
                                  MEDIUM: "media",
                                  HIGH: "alta",
                                } as Record<string, string>
                              )[stats.confidence]
                            }
                            icon="layers"
                            tone="blue"
                          />
                        </div>
                        <details className="filters-details">
                          <summary>Metodología y detalle estadístico</summary>
                          <Typography variant="body2">
                            Percentil solicitado:{" "}
                            {stats.percentileValue ?? "Sin datos"} · Media de
                            cocientes: {stats.meanOfRatios ?? "Sin datos"} ·
                            Cociente de totales:{" "}
                            {stats.ratioOfTotals ?? "Sin datos"}
                          </Typography>
                          <Typography variant="body2">
                            Excluidas: {stats.excluded ?? 0} · Rango observado:{" "}
                            {stats.minimum ?? "—"} a {stats.maximum ?? "—"}
                          </Typography>
                          {stats.limitations.map((text, i) => (
                            <p key={i} className="quiet-note">
                              {text}
                            </p>
                          ))}
                        </details>
                      </Box>
                    )}
                  </Panel>
                  <Trend
                    key={JSON.stringify([
                      country,
                      platform,
                      metric,
                      region,
                      serviceType,
                      fareBasis,
                      state,
                      hour,
                      weekday,
                    ])}
                    api={api}
                    filter={{
                      country,
                      platform,
                      metric,
                      regionId: region || null,
                      serviceType,
                      fareBasis,
                      state: state || null,
                      hour: hour === "" ? null : Number(hour),
                      weekday: weekday === "" ? null : Number(weekday),
                    }}
                    onError={setError}
                  />
                </div>
              </details>
            )}

            {tab === 4 && (
              <Governance
                api={api}
                regions={regions}
                canWrite={canWrite}
                reload={load}
                onError={setError}
              />
            )}
            {tab === 1 && (
              <>
                <Stack direction="row" spacing={2}>
                  <Typography variant="h5" sx={{ flexGrow: 1 }}>
                    Referencias nacionales
                  </Typography>
                  <Button disabled={!canWrite || busy} onClick={newReference}>
                    Nueva referencia
                  </Button>
                </Stack>
                {references.length === 0 && (
                  <EmptyState
                    title="Aún no hay referencias"
                    description="Agrega una fuente y revisa su metodología antes de publicarla."
                    icon="layers"
                  />
                )}
                <div className="market-reference-grid">
                  {references.map((r) => (
                    <Card key={r.id} variant="outlined">
                      <CardContent>
                        <Stack spacing={1}>
                          <Typography variant="h6">
                            {r.country} · {r.platform} · {r.value}
                          </Typography>
                          <Typography>
                            {r.metric} · {r.serviceType} · {r.fareBasis}
                          </Typography>
                          <Typography>{r.source}</Typography>
                          <Typography>{r.methodology}</Typography>
                          <Stack direction="row" spacing={1}>
                            <Chip
                              label={
                                r.provisional
                                  ? "Provisional · solo simulación"
                                  : "Fuente externa verificada"
                              }
                            />
                            <Chip
                              label={r.published ? "Publicada" : "Borrador"}
                            />
                          </Stack>
                          <Typography>
                            Válida hasta{" "}
                            {new Date(r.validUntil).toLocaleDateString("es")}
                          </Typography>
                          <Button
                            disabled={!canWrite}
                            onClick={() => setRef(r)}
                          >
                            Revisar y editar
                          </Button>
                        </Stack>
                      </CardContent>
                    </Card>
                  ))}
                </div>
              </>
            )}

            {tab === 2 && (
              <>
                <Alert severity="warning">
                  Cambiar la retención modifica la conservación estadística. No
                  elimina el historial financiero de los teléfonos. Revisa los
                  compromisos de privacidad antes de reducir o ampliar periodos.
                </Alert>
                <Box
                  sx={{
                    display: "grid",
                    gridTemplateColumns: { xs: "1fr", sm: "1fr 1fr" },
                    gap: 2,
                  }}
                >
                  {Object.entries(policyLabels).map(([name, label]) => (
                    <TextField
                      key={name}
                      disabled={!canWrite}
                      label={label}
                      type="number"
                      value={policy[name] ?? ""}
                      onChange={(e) =>
                        setPolicy((p) => ({
                          ...p,
                          [name]:
                            name === "warningPercent"
                              ? e.target.value
                              : Number(e.target.value),
                        }))
                      }
                    />
                  ))}
                </Box>
                <Button
                  disabled={!canWrite || busy}
                  onClick={() =>
                    setConfirm({
                      title: "Aplicar política de retención y calidad",
                      path: "/v1/admin/market/policy",
                      body: policy,
                    })
                  }
                >
                  Revisar cambios
                </Button>
              </>
            )}

            {tab === 3 && health && (
              <div className="content-stack">
                <div className="metrics-grid">
                  {[
                    [
                      "Ofertas conservadas",
                      health.rawRows,
                      "Estimación de filas individuales",
                      "radar",
                    ],
                    [
                      "Horas pendientes",
                      health.pendingHours,
                      "Agregaciones por procesar",
                      "clock",
                    ],
                    [
                      "Particiones",
                      health.partitions,
                      "Almacenamiento distribuido",
                      "layers",
                    ],
                    [
                      "Almacenamiento",
                      (health.storageBytes / 1048576).toFixed(1) + " MB",
                      "Datos estadísticos conservados",
                      "pulse",
                    ],
                  ].map(([label, value, detail, icon]) => (
                    <Metric
                      key={String(label)}
                      label={String(label)}
                      value={String(value)}
                      detail={String(detail)}
                      icon={String(icon)}
                      tone="blue"
                    />
                  ))}
                </div>
                <Panel
                  title="Recepción y capacidad"
                  eyebrow="estado del servidor"
                  tone="blue"
                >
                  <OperationalMetrics health={health} />
                </Panel>
                <Panel
                  title="Tareas de procesamiento"
                  eyebrow="último estado registrado"
                  tone="blue"
                >
                  {health.jobs.length ? (
                    health.jobs.map((j) => (
                      <Alert
                        sx={{ mb: 2 }}
                        key={j.name}
                        severity={j.errorCode ? "error" : "success"}
                      >
                        {j.name} · Último éxito:{" "}
                        {j.lastSuccess
                          ? new Date(j.lastSuccess).toLocaleString("es-MX")
                          : "Pendiente"}{" "}
                        {j.errorCode ?? ""}
                      </Alert>
                    ))
                  ) : (
                    <EmptyState
                      title="Sin tareas registradas"
                      description="Actualiza el estado cuando termine el primer procesamiento."
                      icon="pulse"
                    />
                  )}
                </Panel>
              </div>
            )}
          </div>
        </>
      )}{" "}
      <Dialog open={!!ref} onClose={() => setRef(null)} maxWidth="sm" fullWidth>
        <DialogTitle>Referencia de mercado</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ pt: 1 }}>
            {ref && (
              <>
                <Alert severity="info">
                  Una cifra provisional no respalda advertencias de viabilidad.
                  Publicar una referencia exige revisar su alcance y
                  metodología.
                </Alert>
                {(
                  [
                    "country",
                    "platform",
                    "serviceType",
                    "fareBasis",
                    "metric",
                    "confidence",
                  ] as const
                ).map((name) => (
                  <TextField
                    select
                    key={name}
                    label={
                      {
                        country: "País",
                        platform: "Plataforma",
                        serviceType: "Servicio",
                        fareBasis: "Base de tarifa",
                        metric: "Indicador",
                        confidence: "Confianza",
                      }[name]
                    }
                    value={ref[name]}
                    onChange={(e) => setRef({ ...ref, [name]: e.target.value })}
                  >
                    {{
                      country: ["MX", "CL"],
                      platform:
                        ref.country === "CL"
                          ? ["UBER", "INDRIVE"]
                          : ["UBER", "DIDI", "INDRIVE"],
                      serviceType: ["RIDE", "RIDE_PLUS", "DELIVERY", "UNKNOWN"],
                      fareBasis: ["DRIVER_PAYMENT", "GROSS_BEFORE_COMMISSION"],
                      metric: [
                        "OFFER_PER_KM",
                        "OFFER_PER_HOUR",
                        "SHIFT_REVENUE_PER_HOUR",
                      ],
                      confidence: ["LOW", "MEDIUM", "HIGH"],
                    }[name].map((v) => (
                      <MenuItem key={v} value={v}>
                        {v}
                      </MenuItem>
                    ))}
                  </TextField>
                ))}
                {(["value", "source", "sourceUrl", "methodology"] as const).map(
                  (name) => (
                    <TextField
                      key={name}
                      label={
                        {
                          value: "Valor en moneda del país",
                          source: "Fuente",
                          sourceUrl: "URL de evidencia",
                          methodology: "Metodología y comparabilidad",
                        }[name]
                      }
                      value={ref[name]}
                      multiline={name === "methodology"}
                      onChange={(e) =>
                        setRef({ ...ref, [name]: e.target.value })
                      }
                    />
                  ),
                )}
                <TextField
                  type="date"
                  label="Vencimiento"
                  slotProps={{ inputLabel: { shrink: true } }}
                  value={new Date(ref.validUntil).toISOString().slice(0, 10)}
                  onChange={(e) => {
                    const t = Date.parse(e.target.value);
                    if (Number.isFinite(t)) setRef({ ...ref, validUntil: t });
                  }}
                />
                <FormControlLabel
                  control={
                    <Checkbox
                      checked={ref.provisional}
                      onChange={(e) =>
                        setRef({ ...ref, provisional: e.target.checked })
                      }
                    />
                  }
                  label="Referencia provisional"
                />
                <FormControlLabel
                  control={
                    <Checkbox
                      checked={ref.published}
                      onChange={(e) =>
                        setRef({ ...ref, published: e.target.checked })
                      }
                    />
                  }
                  label="Publicar"
                />
              </>
            )}
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setRef(null)}>Cancelar</Button>
          <Button
            disabled={!ref || busy || !canWrite}
            onClick={() => {
              if (ref) {
                setConfirm({
                  title: "Guardar referencia y su estado de publicación",
                  body: ref,
                  path: "/v1/admin/market/references",
                });
                setRef(null);
              }
            }}
          >
            Revisar
          </Button>
        </DialogActions>
      </Dialog>
      <Dialog
        open={!!confirm}
        onClose={() => setConfirm(null)}
        maxWidth="sm"
        fullWidth
      >
        <DialogTitle>{confirm?.title}</DialogTitle>
        <DialogContent>
          {error && (
            <Alert severity="error" sx={{ mb: 2 }}>
              {error}
            </Alert>
          )}
          <Typography>
            Se aplicarán los valores siguientes. Las recomendaciones nunca
            cambian los semáforos de un conductor sin su confirmación.
          </Typography>
          <Box
            component="pre"
            sx={{
              whiteSpace: "pre-wrap",
              overflowWrap: "anywhere",
              fontSize: 13,
            }}
          >
            {JSON.stringify(confirm?.body, null, 2)}
          </Box>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setConfirm(null)}>Cancelar</Button>
          <Button
            disabled={busy}
            onClick={() =>
              void action(async () => {
                if (!api || !confirm) return;
                await api(confirm.path, "PUT", confirm.body);
                setConfirm(null);
                await load();
              })
            }
          >
            Confirmar cambios
          </Button>
        </DialogActions>
      </Dialog>
    </div>
  );
}
