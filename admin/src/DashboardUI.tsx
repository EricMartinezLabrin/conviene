import { useEffect, useState, type ReactNode } from "react";
import {
  Chip,
  Drawer,
  IconButton,
  SvgIcon,
  Typography,
  createTheme,
} from "@mui/material";
import type { Page } from "./dashboard";

export const dashboardTheme = createTheme({
  palette: {
    mode: "dark",
    primary: { main: "#abff84", contrastText: "#0e100f" },
    secondary: { main: "#9d95ff" },
    background: { default: "#0e100f", paper: "#191919" },
    text: { primary: "#fffce1", secondary: "rgba(255,252,225,.64)" },
    divider: "#42433d",
    success: { main: "#abff84" },
    warning: { main: "#ff8709" },
    info: { main: "#00bae2" },
    error: { main: "#fec5fb" },
  },
  typography: {
    fontFamily: '"DM Sans", Arial, sans-serif',
    fontSize: 14,
    h1: {
      fontSize: "clamp(2.25rem,4vw,3.6rem)",
      lineHeight: 1.05,
      fontWeight: 600,
      letterSpacing: "-.04em",
    },
    h2: { fontSize: "2rem", fontWeight: 600, letterSpacing: "-.03em" },
    h3: { fontSize: "1.7rem", fontWeight: 600 },
    h4: { fontSize: "1.8rem", fontWeight: 600 },
    h5: { fontSize: "1.2rem", fontWeight: 600 },
    h6: { fontSize: "1rem", fontWeight: 600 },
    body1: { fontSize: ".95rem", lineHeight: 1.55 },
    body2: { fontSize: ".875rem", lineHeight: 1.5 },
    button: { textTransform: "none", fontWeight: 600, letterSpacing: "-.01em" },
  },
  shape: { borderRadius: 8 },
  components: {
    MuiCssBaseline: {
      styleOverrides: { body: { margin: 0 }, "*": { boxSizing: "border-box" } },
    },
    MuiButton: {
      defaultProps: { variant: "outlined", disableElevation: true },
      styleOverrides: {
        root: {
          borderRadius: 100,
          padding: "9px 18px",
          borderColor: "rgba(255,252,225,.4)",
          color: "#fffce1",
          boxShadow: "none",
          "&:hover": { borderColor: "#fffce1", background: "transparent" },
          "&.MuiButton-contained": {
            background: "transparent",
            border: "1px solid #abff84",
            color: "#fffce1",
          },
        },
      },
    },
    MuiCard: {
      styleOverrides: {
        root: {
          backgroundImage: "none",
          boxShadow: "none",
          border: "1px solid #42433d",
          borderRadius: 8,
        },
      },
    },
    MuiPaper: {
      styleOverrides: { root: { backgroundImage: "none", boxShadow: "none" } },
    },
    MuiTextField: {
      defaultProps: {
        size: "small",
        fullWidth: true,
        slotProps: {
          inputLabel: { shrink: true },
          select: { displayEmpty: true },
        },
      },
    },
    MuiOutlinedInput: {
      styleOverrides: {
        root: {
          backgroundColor: "#151715",
          borderRadius: 8,
          minHeight: 44,
          "& .MuiOutlinedInput-notchedOutline": { borderColor: "#42433d" },
          "&:hover .MuiOutlinedInput-notchedOutline": {
            borderColor: "#7c7c6f",
          },
        },
      },
    },
    MuiInputLabel: {
      styleOverrides: {
        root: { color: "rgba(255,252,225,.68)", fontSize: 14 },
      },
    },
    MuiChip: {
      styleOverrides: {
        root: {
          height: 28,
          borderRadius: 100,
          fontSize: 12,
          background: "transparent",
          border: "1px solid #42433d",
        },
      },
    },
    MuiTableCell: {
      styleOverrides: {
        root: { borderColor: "#34362f", padding: "16px 18px", fontSize: 14 },
        head: {
          color: "rgba(255,252,225,.56)",
          fontWeight: 400,
          whiteSpace: "nowrap",
          backgroundColor: "#151715",
        },
      },
    },
    MuiDialog: {
      styleOverrides: {
        paper: { border: "1px solid #42433d", maxHeight: "calc(100% - 32px)" },
      },
    },
    MuiDialogTitle: { styleOverrides: { root: { fontSize: 24, padding: 24 } } },
    MuiDialogContent: { styleOverrides: { root: { padding: 24 } } },
    MuiDialogActions: {
      styleOverrides: {
        root: { padding: "16px 24px", borderTop: "1px solid #42433d", gap: 8 },
      },
    },
    MuiAlert: {
      styleOverrides: {
        root: {
          border: "1px solid #42433d",
          borderRadius: 8,
          alignItems: "center",
        },
        message: { minWidth: 0, overflowWrap: "anywhere" },
      },
    },
    MuiTabs: {
      styleOverrides: {
        root: { minHeight: 44 },
        indicator: { backgroundColor: "#abff84" },
      },
    },
    MuiTab: {
      styleOverrides: { root: { textTransform: "none", minHeight: 44 } },
    },
    MuiMenu: { styleOverrides: { paper: { border: "1px solid #42433d" } } },
    MuiTooltip: { styleOverrides: { tooltip: { fontSize: 14 } } },
  },
});

const paths: Record<string, string> = {
  grid: "M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z",
  wallet: "M4 5h15v15H4z M4 5V3h13 M14 10h7v5h-7z M17 12h1",
  users:
    "M16 21v-3a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v3 M9 10a4 4 0 1 0 0-8 4 4 0 0 0 0 8 M22 21v-3a4 4 0 0 0-3-4 M16 2a4 4 0 0 1 0 8",
  team: "M3 20v-3c0-3 5-3 5-3s5 0 5 3v3 M8 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6 M16 5a3 3 0 0 1 0 6 M16 14s5 0 5 3v3",
  chart: "M3 3v18h18 M7 16l5-6 4 3 5-8",
  radar: "M12 12l7-7 M12 3a9 9 0 1 0 9 9 M12 7a5 5 0 1 0 5 5",
  layers: "M12 3L2 8l10 5 10-5-10-5z M2 12l10 5 10-5 M2 16l10 5 10-5",
  pulse: "M2 12h5l3-9 4 18 3-9h5",
  sliders:
    "M4 3v7 M4 14v7 M12 3v11 M12 18v3 M20 3v3 M20 10v11 M1 10h6 M9 18h6 M17 6h6",
  globe:
    "M21 12a9 9 0 1 0-18 0 9 9 0 0 0 18 0 M3 12h18 M12 3c-5 6-5 12 0 18 M12 3c5 6 5 12 0 18",
  history: "M3 11a9 9 0 1 1 3 8 M3 4v7h7 M12 7v5l3 2",
  arrow: "M5 12h14 M13 6l6 6-6 6",
  plus: "M12 5v14 M5 12h14",
  menu: "M4 6h16 M4 12h16 M4 18h16",
  close: "M6 6l12 12 M18 6L6 18",
  search: "M10 17a7 7 0 1 0 0-14 7 7 0 0 0 0 14 M15 15l6 6",
  refresh: "M20 8a8 8 0 1 0 0 8 M20 3v5h-5",
  shield: "M12 2l8 4v6c0 6-8 10-8 10S4 18 4 12V6l8-4z M8 12l3 3 5-6",
  gift: "M3 10h18v4H3z M5 14v7h14v-7 M12 10v11 M12 10C3 10 5 2 9 5l3 5z M12 10c9 0 7-8 3-5l-3 5z",
  check: "M4 12l5 5L20 6",
  more: "M5 12h1 M11 12h1 M17 12h1",
  logout: "M9 4H4v16h5 M10 12h11 M16 7l5 5-5 5",
  clock: "M21 12a9 9 0 1 0-18 0 9 9 0 0 0 18 0 M12 6v6l4 2",
};
export function Icon({ name, size = 20 }: { name: string; size?: number }) {
  return (
    <SvgIcon sx={{ fontSize: size }} viewBox="0 0 24 24">
      <path
        d={paths[name] ?? paths.grid}
        fill="none"
        stroke="currentColor"
        strokeWidth="1.5"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </SvgIcon>
  );
}

export function usePageNavigation(pages: Page[]) {
  const first = pages[0]?.id ?? "overview";
  const read = () => {
    const id = window.location.hash.slice(1);
    return pages.some((p) => p.id === id) ? id : first;
  };
  const [page, setPage] = useState(read);
  useEffect(() => {
    const update = () => setPage(read());
    update();
    window.addEventListener("hashchange", update);
    return () => window.removeEventListener("hashchange", update);
  }, [pages.map((p) => p.id).join("|")]);
  const navigate = (id: string) => {
    if (pages.some((p) => p.id === id)) {
      window.location.hash = id;
      setPage(id);
      window.scrollTo({ top: 0, behavior: "instant" });
    }
  };
  return [page, navigate] as const;
}

export function DashboardShell({
  pages,
  page,
  onNavigate,
  scope,
  account,
  children,
}: {
  pages: Page[];
  page: string;
  onNavigate: (id: string) => void;
  scope: string;
  account?: ReactNode;
  children: ReactNode;
}) {
  const [mobile, setMobile] = useState(false);
  const current = pages.find((p) => p.id === page) ?? pages[0];
  const navigation = (
    <>
      <a
        className="brand"
        href={`#${pages[0].id}`}
        onClick={() => setMobile(false)}
        aria-label="Conviene, inicio"
      >
        <span className="brand-mark">
          c<span>↗</span>
        </span>
        <span>
          conviene<span className="brand-dot">.</span>
        </span>
      </a>
      <div className="workspace">
        <span className="workspace-dot" />
        <div>
          <strong>Administración</strong>
          <small>{scope}</small>
        </div>
        <Icon name="shield" size={17} />
      </div>
      <nav aria-label="Navegación principal">
        {Array.from(new Set(pages.map((p) => p.group))).map((group) => (
          <div className="nav-group" key={group}>
            <div className="nav-label">{group}</div>
            {pages
              .filter((p) => p.group === group)
              .map((item) => (
                <button
                  key={item.id}
                  className={`nav-item ${page === item.id ? "is-active" : ""}`}
                  aria-current={page === item.id ? "page" : undefined}
                  onClick={() => {
                    onNavigate(item.id);
                    setMobile(false);
                  }}
                  style={
                    {
                      "--section-color": `var(--${item.tone})`,
                    } as React.CSSProperties
                  }
                >
                  <Icon name={item.icon} />
                  <span>{item.label}</span>
                  {page === item.id && <span className="nav-active-dot" />}
                </button>
              ))}
          </div>
        ))}
      </nav>
      <div className="sidebar-bottom">
        <span className="live-dot" /> Acceso protegido por Clerk
        <small>Conviene · Panel de control</small>
      </div>
    </>
  );
  return (
    <div className="dashboard">
      <a className="skip-link" href="#main-content">
        Saltar al contenido
      </a>
      <aside className="desktop-sidebar">{navigation}</aside>
      <Drawer
        open={mobile}
        onClose={() => setMobile(false)}
        PaperProps={{ className: "mobile-sidebar" }}
      >
        <IconButton
          aria-label="Cerrar navegación"
          onClick={() => setMobile(false)}
          sx={{ alignSelf: "flex-end", m: 1 }}
        >
          <Icon name="close" />
        </IconButton>
        {navigation}
      </Drawer>
      <div className="dashboard-body">
        <header className="dashboard-topbar">
          <div className="breadcrumb">
            <IconButton
              className="mobile-menu"
              aria-label="Abrir navegación"
              onClick={() => setMobile(true)}
            >
              <Icon name="menu" />
            </IconButton>
            <span>Panel de control</span>
            <span className="breadcrumb-slash">/</span>
            <strong>{current.label}</strong>
          </div>
          <div className="topbar-account">
            <span className="scope-badge">
              <Icon name="shield" size={15} />
              {scope}
            </span>
            {account}
          </div>
        </header>
        <main id="main-content" tabIndex={-1} className="dashboard-main">
          {children}
        </main>
        <footer className="dashboard-footer">
          <span>
            Conviene<span className="brand-dot">.</span> Administración
          </span>
          <span>Datos dentro de tu alcance autorizado</span>
        </footer>
      </div>
    </div>
  );
}

export function PageHeading({
  eyebrow,
  title,
  description,
  action,
  tone = "green",
}: {
  eyebrow: string;
  title: string;
  description?: string;
  action?: ReactNode;
  tone?: string;
}) {
  return (
    <div className="page-heading">
      <div>
        <span className={`eyebrow tone-${tone}`}>{`{ ${eyebrow} }`}</span>
        <Typography variant="h1" component="h1">
          {title}
        </Typography>
        {description && <p>{description}</p>}
      </div>
      {action && <div className="heading-actions">{action}</div>}
    </div>
  );
}
export function Panel({
  title,
  eyebrow,
  action,
  children,
  className = "",
  tone = "green",
}: {
  title?: string;
  eyebrow?: string;
  action?: ReactNode;
  children: ReactNode;
  className?: string;
  tone?: string;
}) {
  return (
    <section className={`panel ${className}`}>
      {(title || eyebrow || action) && (
        <div className="panel-heading">
          <div>
            {eyebrow && (
              <span className={`eyebrow tone-${tone}`}>{`{ ${eyebrow} }`}</span>
            )}
            {title && (
              <Typography component="h2" variant="h5">
                {title}
              </Typography>
            )}
          </div>
          {action}
        </div>
      )}
      {children}
    </section>
  );
}
export function Metric({
  label,
  value,
  detail,
  tone = "green",
  icon = "chart",
}: {
  label: string;
  value: ReactNode;
  detail: string;
  tone?: string;
  icon?: string;
}) {
  return (
    <div className={`metric-card metric-${tone}`}>
      <div className="metric-label">
        <span>{label}</span>
        <span className={`metric-icon tone-${tone}`}>
          <Icon name={icon} />
        </span>
      </div>
      <strong className="metric-value">{value}</strong>
      <span className="metric-detail">{detail}</span>
    </div>
  );
}
export function EmptyState({
  title,
  description,
  action,
  icon = "layers",
}: {
  title: string;
  description: string;
  action?: ReactNode;
  icon?: string;
}) {
  return (
    <div className="empty-state">
      <span className="empty-icon">
        <Icon name={icon} size={26} />
      </span>
      <Typography variant="h6" component="h3">
        {title}
      </Typography>
      <p>{description}</p>
      {action}
    </div>
  );
}
export function Status({
  label,
  tone = "green",
}: {
  label: string;
  tone?: string;
}) {
  return (
    <Chip
      className={`status-chip tone-${tone}`}
      label={
        <>
          <span className="status-dot" />
          {label}
        </>
      }
    />
  );
}
