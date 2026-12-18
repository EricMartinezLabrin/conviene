import { Status } from "./DashboardUI";

export function AccountEmail({ email, displayEmail, emailVerified, fallback }: {
  email: string;
  displayEmail?: string;
  emailVerified?: boolean | null;
  fallback?: string;
}) {
  const contact = displayEmail || email;
  return <>
    <span className="table-secondary">{contact || fallback}</span>
    {contact && emailVerified === false && <Status label="Correo no verificado" tone="orange" />}
  </>;
}
