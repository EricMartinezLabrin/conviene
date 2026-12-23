export type Actor = {
  subject: string;
  role: "SUPERADMIN" | "LEADER" | "SELLER";
  country?: string;
  parent?: string;
  parentRole?: string;
};
export type Page = {
  id: string;
  label: string;
  group: string;
  icon: string;
  tone: string;
};
export const roleNames: Record<string, string> = {
  SUPERADMIN: "Superadmin",
  LEADER: "Líder de país",
  SELLER: "Vendedor",
};
export const marketPages: Page[] = [
  {
    id: "market",
    label: "Dashboard",
    group: "Inteligencia",
    icon: "chart",
    tone: "orange",
  },
  {
    id: "receipts",
    label: "Ofertas recibidas",
    group: "Inteligencia",
    icon: "radar",
    tone: "orange",
  },
  {
    id: "references",
    label: "Referencias",
    group: "Inteligencia",
    icon: "layers",
    tone: "orange",
  },
  {
    id: "operations",
    label: "Operación",
    group: "Sistema",
    icon: "pulse",
    tone: "blue",
  },
  {
    id: "policy",
    label: "Retención y calidad",
    group: "Sistema",
    icon: "sliders",
    tone: "blue",
  },
  {
    id: "regions",
    label: "Regiones y auditoría",
    group: "Sistema",
    icon: "globe",
    tone: "blue",
  },
];
export function pagesFor(actor: Actor): Page[] {
  const pages: Page[] = [
    {
      id: "overview",
      label: "Resumen",
      group: "Tu operación",
      icon: "grid",
      tone: "green",
    },
    {
      id: "sales",
      label: "Ventas y regalos",
      group: "Tu operación",
      icon: "wallet",
      tone: "green",
    },
    {
      id: "customers",
      label: "Clientes y cuentas",
      group: "Tu operación",
      icon: "users",
      tone: "lilac",
    },
    { id: "notifications", label: "Notificaciones", group: "Tu operación", icon: "pulse", tone: "blue" },
    ...(actor.role !== "SELLER"
      ? [
          {
            id: "sales-statistics",
            label: "Estadísticas de ventas",
            group: "Tu operación",
            icon: "chart",
            tone: "blue",
          },
          {
            id: "team",
            label: "Equipo",
            group: "Tu operación",
            icon: "team",
            tone: "pink",
          },
        ]
      : []),
    ...(actor.role === "SUPERADMIN"
      ? [
          ...marketPages,
          { id: "play-prices", label: "Precios y suscripciones", group: "Tu operación", icon: "wallet", tone: "green" },
          {
            id: "audit",
            label: "Auditoría comercial",
            group: "Sistema",
            icon: "history",
            tone: "blue",
          },
        ]
      : []),
    ...(actor.role === "LEADER"
      ? [
          {
            id: "country",
            label: "Mercado de mi país",
            group: "Inteligencia",
            icon: "chart",
            tone: "orange",
          },
        ]
      : []),
  ];
  if (actor.role === "SUPERADMIN")
    return [
      marketPages[0],
      ...pages
        .filter((p) => p.id !== "market" && p.id !== "receipts")
        .map((p) =>
          p.id === "overview" ? { ...p, label: "Resumen comercial" } : p,
        ),
    ];
  return pages;
}
export const money = (value: string, currency: string) =>
  new Intl.NumberFormat("es-MX", {
    style: "currency",
    currency,
    maximumFractionDigits: currency === "CLP" ? 0 : 2,
  }).format(Number(value));
export const shortDate = (value: number) =>
  new Date(value).toLocaleDateString("es-MX", {
    day: "2-digit",
    month: "short",
  });
export const dateTime = (value: number) =>
  new Date(value).toLocaleString("es-MX", {
    day: "2-digit",
    month: "short",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
export function activityDays(
  rows: { createdAt: number; voidedAt?: number | null }[],
  now = new Date(),
) {
  const end = new Date(now);
  end.setHours(0, 0, 0, 0);
  return Array.from({ length: 7 }, (_, i) => {
    const start = new Date(end);
    start.setDate(start.getDate() - (6 - i));
    const until = new Date(start);
    until.setDate(until.getDate() + 1);
    return {
      date: +start,
      label: start.toLocaleDateString("es-MX", { weekday: "short" }),
      count: rows.filter(
        (r) => !r.voidedAt && r.createdAt >= +start && r.createdAt < +until,
      ).length,
    };
  });
}
