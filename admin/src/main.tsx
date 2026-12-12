import { createRoot } from "react-dom/client";
import { ClerkProvider } from "@clerk/react";
import { CssBaseline, ThemeProvider, Typography } from "@mui/material";
import { AdminPortal } from "./Commerce";
import MarketAdmin from "./Market";
import { dashboardTheme, Panel } from "./DashboardUI";
import "./dashboard.css";

const key = import.meta.env.VITE_CLERK_PUBLISHABLE_KEY;
const base = import.meta.env.VITE_API_BASE_URL;
createRoot(document.getElementById("root")!).render(
  <ThemeProvider theme={dashboardTheme}>
    <CssBaseline />
    {key && base ? (
      <ClerkProvider
        publishableKey={key}
        appearance={{
          variables: {
            fontFamily: '"DM Sans", Arial, sans-serif',
            colorPrimary: "#abff84",
            colorBackground: "#191919",
            colorForeground: "#fffce1",
            colorMutedForeground: "#b0af9c",
            colorInput: "#0e100f",
            colorInputForeground: "#fffce1",
            colorDanger: "#fec5fb",
            borderRadius: "8px",
          },
          elements: {
            footer: { display: "none" },
            userButtonPopoverFooter: { display: "none" },
            cardBox: "auth-clerk",
            card: { boxShadow: "none", border: "1px solid #42433d" },
            formButtonPrimary: {
              background: "transparent",
              color: "#fffce1",
              border: "1px solid #abff84",
              borderRadius: "100px",
            },
            socialButtonsBlockButton: {
              border: "1px solid #42433d",
              color: "#fffce1",
            },
            userButtonPopoverCard: {
              background: "#191919",
              color: "#fffce1",
              border: "1px solid #42433d",
            },
          },
        }}
      >
        <AdminPortal MarketAdmin={MarketAdmin} />
      </ClerkProvider>
    ) : (
      <div className="auth-page">
        <div className="auth-story">
          <div className="brand">
            conviene<span className="brand-dot">.</span>
          </div>
          <h1>
            Tu operación,
            <br />
            en perspectiva.
          </h1>
        </div>
        <div className="auth-form">
          <Panel title="El panel no está disponible">
            <Typography color="text.secondary">
              No se pudo preparar el acceso a Conviene. Contacta al responsable
              del panel para que revise la configuración.
            </Typography>
          </Panel>
        </div>
      </div>
    )}
  </ThemeProvider>,
);
