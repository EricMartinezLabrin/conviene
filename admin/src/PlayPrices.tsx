import { useEffect, useState } from "react";
import {
  Alert,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  Stack,
  TextField,
  Typography,
} from "@mui/material";
import type { Api } from "./Commerce";
import { PageHeading, Panel } from "./DashboardUI";
import { money } from "./dashboard";

type Price = {
  basePlanId: string;
  regionCode: string;
  currency: string;
  amount: string;
  billingPeriod: string;
  available: boolean;
};
type Catalog = { prices: Price[]; revision: string; checkedAt: number };
const path = "/v1/admin/commerce/play-prices";

export function PlayPrices({ api }: { api: Api }) {
  const [catalog, setCatalog] = useState<Catalog | null>(null);
  const [selected, setSelected] = useState<Price | null>(null);
  const [amount, setAmount] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const valid =
    !!selected &&
    /^\d{1,9}(\.\d{1,2})?$/.test(amount) &&
    Number(amount) > 0 &&
    (selected.currency !== "CLP" || Number.isInteger(Number(amount)));
  async function load() {
    setBusy(true);
    setError("");
    try {
      setCatalog(await api<Catalog>(path));
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  useEffect(() => {
    void load();
  }, [api]);
  async function save() {
    if (!selected || !catalog || !valid) return;
    setBusy(true);
    setError("");
    setNotice("");
    try {
      setCatalog(
        await api<Catalog>(path, "PUT", {
          basePlanId: selected.basePlanId,
          regionCode: selected.regionCode,
          amount,
          revision: catalog.revision,
        }),
      );
      setSelected(null);
      setNotice(
        "Google Play aceptó el precio. La landing lo consultará en su próxima actualización; la app lo recibirá cuando Google Play propague el cambio.",
      );
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <>
      <PageHeading
        eyebrow="suscripciones"
        title="Precios de Google Play"
        description="Administra los precios base de Premium para nuevas contrataciones en México y Chile."
        action={
          <Button disabled={busy} onClick={load}>
            Actualizar catálogo
          </Button>
        }
      />
      {error && (
        <Alert severity="error" sx={{ mb: 2 }}>
          {error}
        </Alert>
      )}
      {notice && (
        <Alert severity="success" sx={{ mb: 2 }}>
          {notice}
        </Alert>
      )}
      <Alert severity="info" sx={{ mb: 3 }}>
        Los importes se guardan en Google Play. La app muestra el precio y las
        ofertas elegibles de la cuenta; la landing muestra el precio base por
        país. Los suscriptores actuales conservan sus condiciones. Las pruebas y
        descuentos se administran en Play Console.
      </Alert>
      <Stack spacing={2}>
        {catalog?.prices.map((price) => (
          <Panel
            key={`${price.basePlanId}-${price.regionCode}`}
            title={`${price.basePlanId === "annual" ? "Anual" : "Mensual"} · ${price.regionCode === "MX" ? "México" : "Chile"}`}
          >
            <Stack
              direction="row"
              spacing={3}
              alignItems="center"
              justifyContent="space-between"
            >
              <div>
                <Typography variant="h5">
                  {money(price.amount, price.currency)} {price.currency}
                </Typography>
                <Typography color="text.secondary">
                  {price.available
                    ? "Disponible para nuevas contrataciones"
                    : "No disponible: revisa el plan en Play Console"}
                </Typography>
              </div>
              <Button
                disabled={busy}
                onClick={() => {
                  setSelected(price);
                  setAmount(price.amount);
                  setError("");
                }}
              >
                Editar precio
              </Button>
            </Stack>
          </Panel>
        ))}
        {catalog && !catalog.prices.length && (
          <Alert severity="warning">
            Crea los planes monthly (P1M) y annual (P1Y), con regiones MX y CL,
            en la suscripción conviene_premium de Play Console.
          </Alert>
        )}
      </Stack>
      <Dialog
        open={!!selected}
        onClose={() => {
          if (!busy) setSelected(null);
        }}
        fullWidth
        maxWidth="sm"
      >
        <DialogTitle>Confirmar precio para nuevas contrataciones</DialogTitle>
        <DialogContent>
          <Typography sx={{ mb: 2 }}>
            {selected?.basePlanId === "annual" ? "Anual" : "Mensual"} ·{" "}
            {selected?.regionCode} · Precio actual:{" "}
            {selected && money(selected.amount, selected.currency)}{" "}
            {selected?.currency}
          </Typography>
          <TextField
            autoFocus
            fullWidth
            label={`Nuevo precio (${selected?.currency ?? ""})`}
            value={amount}
            disabled={busy}
            onChange={(e) => setAmount(e.target.value)}
            helperText={
              selected?.currency === "CLP"
                ? "Pesos chilenos enteros, sin separadores."
                : "Usa punto decimal, sin separadores de miles."
            }
            error={amount !== "" && !valid}
          />
          <Typography sx={{ mt: 2 }}>
            Al confirmar se modifica el catálogo real de Google Play. No cambia
            la disponibilidad, las ofertas ni las renovaciones de suscriptores
            actuales. La propagación puede tardar.
          </Typography>
          {error && (
            <Alert severity="error" sx={{ mt: 2 }}>
              {error}
            </Alert>
          )}
        </DialogContent>
        <DialogActions>
          <Button disabled={busy} onClick={() => setSelected(null)}>
            Cancelar
          </Button>
          <Button disabled={busy || !valid} onClick={save}>
            Guardar en Google Play
          </Button>
        </DialogActions>
      </Dialog>
    </>
  );
}
