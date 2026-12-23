export type TokenProvider = () => Promise<string | null>;
export class ApiFailure extends Error {
  readonly code?: string;
  constructor(message: string, code?: string) { super(message); this.code = code; }
}
export function makeApi(base: string, getToken: TokenProvider) {
  const url = new URL(base);
  if (url.protocol !== 'https:' && !(url.protocol === 'http:' && ['localhost','127.0.0.1'].includes(url.hostname))) throw new Error('El panel requiere una conexión segura');
  if(url.username || url.password || url.search || url.hash) throw new Error('La dirección del servicio no es válida');
  return async function api<T>(path: string, method = 'GET', body?: unknown): Promise<T> {
    if(!path.startsWith('/v1/') || path.includes('..')) throw new Error('Ruta inválida');
    let token: string | null;
    try { token = await getToken(); }
    catch { throw new Error('No se pudo comprobar tu sesión. Vuelve a iniciar sesión.'); }
    if (!token) throw new Error('Inicia sesión para continuar');
    let response: Response;
    try { response = await fetch(base.replace(/\/$/,'') + path, {method,redirect:'error',headers:{Authorization:`Bearer ${token}`,Accept:'application/json',...(body === undefined ? {} : {'Content-Type':'application/json'})},body:body===undefined?undefined:JSON.stringify(body)}); }
    catch { throw new Error('No se pudo conectar con Conviene. Revisa tu conexión y vuelve a intentar.'); }
    if (!response.ok) {
      const detail=await response.json().catch(()=>null) as {error?:string}|null;
      if (detail?.error === 'PLAY_PRICE_CONFLICT') throw new Error('El catálogo cambió. Cierra la edición, actualiza el catálogo y revisa el precio antes de guardar.');
      if (detail?.error === 'PLAY_CATALOG_DISABLED') throw new Error('La administración de suscripciones todavía no está disponible. Contacta al responsable del panel.');
      if (detail?.error === 'PLAY_CATALOG_UNAVAILABLE') throw new Error('No se pudo consultar o modificar el catálogo de suscripciones. Actualízalo antes de reintentar.');
      const directoryMessages: Record<string,string> = {
        PUSH_DISABLED: 'El envío de notificaciones todavía no está disponible. Contacta al responsable del panel.',
        PUSH_NO_RECIPIENTS: 'No hay dispositivos disponibles para ese destino dentro de tu alcance.',
        PUSH_REQUEST_CONFLICT: 'Este envío ya se guardó con otro contenido. Revisa los mensajes recientes antes de crear uno nuevo.',
        PUSH_AUDIENCE_TOO_LARGE: 'Hay demasiados dispositivos para un solo envío. Selecciona una cuenta o solicita un envío por grupos.',
        COMMERCIAL_ACCESS_REQUIRED: 'Tu acceso al equipo aún no está disponible. Si acabas de aceptar una invitación, vuelve a intentarlo en 1 minuto.',
        GIFT_DAYS_LIMIT: 'Los regalos pueden conceder como máximo 30 días por registro.',
        ACCOUNT_EMAIL_AMBIGUOUS: 'Hay más de una cuenta con ese correo. Solicita una revisión antes de continuar.',
        TEAM_ACCOUNT_NOT_CUSTOMER: 'Esta cuenta pertenece al equipo y aún no ha confirmado su perfil en la app. No se agregó como cliente.',
        SALES_EMAIL_NOT_FOUND: 'No encontramos una cuenta con ese correo.',
        CLERK_INVITATIONS_DISABLED: 'Las invitaciones todavía no están disponibles. Contacta al responsable del panel.',
        CLERK_DIRECTORY_UNAVAILABLE: 'No se pudo confirmar el envío. Reintenta desde el formulario o desde Invitaciones de registro; se conserva la misma solicitud para evitar duplicados.',
        CLERK_INVITATION_RATE_LIMIT: 'Se alcanzó el límite temporal de invitaciones. Espera antes de reintentar el envío.',
        CLERK_INVITATION_CONFLICT: 'Este correo ya tiene una cuenta o invitación, o no está disponible para invitarlo. Si ya se registró, búscalo en las cuentas existentes; si recibió una invitación, debe usar ese correo.',
        INVITATION_ALREADY_PENDING: 'Ya existe una invitación pendiente para ese correo. Revisa Invitaciones de registro o consulta al superadmin.',
        INVITATION_ACCOUNT_EXISTS: 'Este correo ya tiene una cuenta registrada. Búscala en los registros existentes para asignarla sin crear otra cuenta.',
        INVITATION_REQUEST_CONFLICT: 'Esta solicitud ya se guardó con otros datos. Actualiza las invitaciones antes de volver a intentarlo.',
        INVITATION_NOT_FOUND: 'La invitación no está disponible para esta cuenta. Solo quien la envió puede reintentar el envío.',
        ACCOUNT_ALREADY_ASSIGNED: 'Esta cuenta ya pertenece a una cartera. Actualiza el listado para consultar su asignación.',
        COUNTRY_CONFIRMATION_REQUIRED: 'El usuario debe confirmar su país desde la app antes de asignar su cuenta.',
        ACCOUNT_NOT_FOUND: 'La cuenta ya no está disponible. Actualiza los registros.',
        SELLER_NOT_FOUND: 'El responsable comercial no existe o no está disponible.',
        MEMBER_NOT_FOUND: 'Este miembro ya no está disponible. Actualiza el equipo.',
        MEMBER_REMOVAL_FORBIDDEN: 'No puedes eliminar tu propio acceso ni una cuenta de administración general.',
        TEAM_HAS_MEMBERS: 'Este líder todavía tiene miembros a cargo. Elimínalos primero, incluso si están desactivados.',
        STAFF_REMOVED: 'Este miembro fue eliminado del equipo. Para agregarlo nuevamente, usa Invitar miembro y selecciona que ya tiene una cuenta.',
        COUNTRY_SCOPE_REQUIRED: 'El país de la cuenta no corresponde al ámbito permitido para esta operación.',
      };
      if(detail?.error && directoryMessages[detail.error]) throw new ApiFailure(directoryMessages[detail.error],detail.error);
      const messages:Record<string,string>={ASSIGNMENT_IMMUTABLE:'El rango, país y superior de un miembro existente no pueden cambiarse. Puedes desactivarlo.',SALE_REQUEST_CONFLICT:'Este registro ya se guardó con otros datos. Actualiza el reporte antes de crear otra venta.',CUSTOMER_REQUEST_CONFLICT:'Este cliente ya se guardó con otros datos. Búscalo antes de registrarlo otra vez.',STAFF_DISABLED:'Tu acceso comercial está desactivado.',TEAM_DISABLED:'El acceso de tu equipo está desactivado.',CUSTOMER_NOT_FOUND:'El cliente no existe dentro de tu alcance.',COUNTRY_SCOPE_REQUIRED:'Tu rango no permite consultar estas estadísticas.',TEAM_SCOPE_REQUIRED:'Solo puedes administrar vendedores de tu propio equipo.'};
      throw new Error((detail?.error&&messages[detail.error]) || (response.status === 403 ? 'Esta cuenta no tiene permiso para esta operación' : response.status === 401 ? 'La sesión venció. Inicia sesión nuevamente' : `No se pudo completar la operación (${response.status})`));
    }
    return await response.json() as T;
  };
}
export interface Reference {
 id:string; country:'MX'|'CL'; platform:'UBER'|'DIDI'|'INDRIVE'; serviceType:string; fareBasis:string; metric:string; value:string;
 source:string; sourceUrl:string; methodology:string; validFrom:number; validUntil:number; provisional:boolean; published:boolean; scope:string; confidence:string;
}
export interface Stats {availability:string;source?:string;median?:string;meanOfRatios?:string;sampleSize:number;contributors:number;currency:string;confidence:string;limitations:string[];updatedAt?:number;filter?:{from:number;until:number};percentileValue?:string;ratioOfTotals?:string;excluded?:number;minimum?:string;maximum?:string}
export interface Health {rawRows:number;pendingHours:number;storageBytes:number;partitions:number;acceptedLastMinute?:number;duplicatesLastMinute?:number;receivedToday?:number;oldestPendingAt?:number;activeConnections?:number;idleConnections?:number;indexBytes?:number;jobs:{name:string;lastSuccess:number|null;lastFailure:number|null;errorCode:string|null}[]}
export const policyLabels:Record<string,string>={minimumRegions:'Regiones mínimas para publicar un dato nacional',rawDays:'Ofertas individuales · días',hourlyDays:'Agregados horarios · días',dailyMonths:'Agregados diarios · meses',monthlyYears:'Agregados mensuales · años',minimumOffers:'Muestra mínima · ofertas',minimumAccounts:'Diversidad mínima · cuentas',localOffers:'Prioridad local · ofertas',localAccounts:'Prioridad local · cuentas',localDays:'Prioridad local · días',windowDays:'Ventana reciente · días',dailyAccountCap:'Máximo por cuenta y día',warningPercent:'Advertencia · porcentaje sobre referencia'};
