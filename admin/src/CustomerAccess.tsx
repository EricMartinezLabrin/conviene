import { Status } from "./DashboardUI";
import { dateTime } from "./dashboard";

export type AccessSource = {
  source: "ADMIN" | "GOOGLE_PLAY";
  kind: string;
  active: boolean;
  startsAt: number;
  expiresAt: number;
  verifiedAt: number;
  promotion: boolean;
  testPurchase: boolean;
};
export type CustomerAccess = {
  active: boolean;
  expiresAt: number;
  verifiedAt: number;
  sources: AccessSource[];
  playStatus: "UNAVAILABLE" | "NO_LINKED_PURCHASE" | "RECORDED";
};

export function CustomerAccessDetails({ access }: { access?: CustomerAccess | null }) {
  if (!access) return <span className="table-secondary">No se pudo consultar la vigencia</span>;
  return <div aria-label="Vigencia y origen del acceso">
    <Status label={access.active ? "Vigente" : access.playStatus === "RECORDED" ? "Sin acceso vigente" : "Sin acceso manual vigente"} tone={access.active ? "green" : "pink"} />
    {access.active && <span className="table-secondary">Hasta {dateTime(access.expiresAt)}</span>}
    {access.sources.map((source, index) => {
      const origin = source.source === "ADMIN" ? "Admin" : "Google Play";
      const kind = source.kind === "GIFT" && source.source === "ADMIN" ? "Regalo"
        : source.kind === "TRIAL" ? "Prueba gratuita (trial)"
        : source.kind === "SALE" ? "Venta" : "Tipo sin confirmar";
      const scheduled = source.startsAt > Date.now();
      return <div key={index} className="table-secondary">
        <span>{kind} · {origin}{scheduled ? " · Programado" : source.active ? "" : " · Sin vigencia"}</span>
        {scheduled && <span className="table-secondary">Desde {dateTime(source.startsAt)}</span>}
        {source.expiresAt > 0 && <span className="table-secondary">Hasta {dateTime(source.expiresAt)}</span>}
        {source.promotion && <span className="table-secondary">Promoción al registrarse · Google Play</span>}
        {source.testPurchase && <span className="table-secondary">Compra de prueba de Google Play</span>}
        {source.source === "GOOGLE_PLAY" && <span className="table-secondary">Última verificación: {dateTime(source.verifiedAt)}</span>}
      </div>;
    })}
    {access.playStatus === "NO_LINKED_PURCHASE" && <span className="table-secondary">Google Play: sin compra vinculada; vigencia sin confirmar</span>}
    {access.playStatus === "UNAVAILABLE" && <span className="table-secondary">Google Play: consulta no disponible</span>}
  </div>;
}
