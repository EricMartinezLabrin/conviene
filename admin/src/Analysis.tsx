import {useEffect,useState} from 'react';
import {Alert,Box,Button,Stack,Table,TableBody,TableCell,TableHead,TableRow,TextField,Typography} from '@mui/material';
import type {makeApi,Stats,Health} from './api';
import {recentDayFilters} from './analytics';
type Api=ReturnType<typeof makeApi>;
export function OperationalMetrics({health}:{health:Health}) {
 const lag=health.oldestPendingAt?Math.max(0,Date.now()-health.oldestPendingAt):0;
 return <Stack spacing={2}><Typography>Recibidas hoy UTC: {health.receivedToday??0} · Minuto reciente: {health.acceptedLastMinute??0} · Duplicadas en minuto reciente: {health.duplicatesLastMinute??0}</Typography><Typography>Conexiones activas/inactivas: {health.activeConnections??0}/{health.idleConnections??0} · Índices: {((health.indexBytes??0)/1048576).toFixed(1)} MB</Typography>{lag>300000&&<Alert severity="warning">La hora más antigua pendiente tiene {(lag/60000).toFixed(0)} minutos. Revisa las tareas; la ingestión se pausará si alcanza la frontera de retención.</Alert>}</Stack>
}
export function Trend({api,filter,onError}:{api:Api;filter:Record<string,unknown>;onError:(message:string)=>void}) {
 const [rows,setRows]=useState<Stats[]>([]);const [busy,setBusy]=useState(false);
 async function load(){setBusy(true);try{setRows(await api<Stats[]>('/v1/analytics/series','POST',recentDayFilters(filter)))}catch(e){onError(String(e))}finally{setBusy(false)}}
 const valid=rows.map((r,i)=>({x:i,y:r.availability==='AVAILABLE'&&r.median?Number(r.median):null}));const maximum=Math.max(1,...valid.map(r=>r.y??0));
 return <Stack spacing={2}><Typography variant="h5">Últimos siete días UTC · incluye hoy</Typography><Typography color="text.secondary">Hoy es parcial. Las ofertas comparables se cuentan aunque la muestra sea insuficiente; la tarifa solo se publica con evidencia suficiente.</Typography><Button disabled={busy} onClick={()=>void load()}>Consultar tendencia con los filtros actuales</Button>{rows.length>0&&<>
 <Box component="svg" role="img" aria-label="Mediana diaria; valores y fuentes en la tabla siguiente" viewBox="0 0 700 200" sx={{width:'100%',maxHeight:240,color:'primary.main'}}>{valid.map(({x,y})=>y===null?null:<g key={x}><rect x={x*100+25} y={180-y/maximum*160} width={50} height={y/maximum*160} fill="currentColor"/><text x={x*100+50} y={198} textAnchor="middle" fontSize="13" fill="currentColor">{x+1}</text></g>)}</Box>
 <Box sx={{overflowX:'auto'}}><Table size="small"><TableHead><TableRow>{['Día UTC de inicio','Mediana','Ofertas','Fuente','Estado'].map(h=><TableCell key={h}>{h}</TableCell>)}</TableRow></TableHead><TableBody>{rows.map((r,i)=><TableRow key={i}><TableCell>{new Date(r.filter!.from).toISOString().slice(0,10)}</TableCell><TableCell>{r.median??'Sin datos'}</TableCell><TableCell>{r.sampleSize}</TableCell><TableCell>{r.source??'Sin fuente'}</TableCell><TableCell>{r.availability}</TableCell></TableRow>)}</TableBody></Table></Box></>}</Stack>
}
type Receipts={from:number;until:number;truncated:boolean;groups:{country:string;platform:string;regionId:string;serviceType:string;fareBasis:string;offers:number;latestAt:number}[]};
const serviceNames:Record<string,string>={UNKNOWN:'Sin identificar',RIDE:'Pasajeros',RIDE_PLUS:'Viaje+',DELIVERY:'Reparto'};
const basisNames:Record<string,string>={UNKNOWN:'Sin identificar',DRIVER_PAYMENT:'Pago al conductor',GROSS_BEFORE_COMMISSION:'Antes de comisión'};
export function ReceivedOffers({api,regions}:{api:Api;regions:Region[]}) {
 const [data,setData]=useState<Receipts|null>(null);const [error,setError]=useState('');const [busy,setBusy]=useState(false);
 useEffect(()=>{let active=true;setBusy(true);api<Receipts>('/v1/admin/market/receipts').then(value=>{if(active)setData(value)}).catch(e=>{if(active)setError(String(e))}).finally(()=>{if(active)setBusy(false)});return()=>{active=false}},[api]);
 async function refresh(){setBusy(true);setError('');try{setData(await api<Receipts>('/v1/admin/market/receipts'))}catch(e){setError(String(e))}finally{setBusy(false)}}
 return <Stack spacing={2}><Typography variant="h5">Ofertas recibidas en el servidor</Typography><Typography color="text.secondary">Últimos siete días UTC, incluido hoy. Todos los países y plataformas; independiente de los filtros de mercado. Son ofertas conservadas, no ventas ni referencias publicables.</Typography>
 {error&&<Alert severity="error">No se pudo consultar la recepción. Verifica que el servidor tenga la versión actual. {error}</Alert>}
 {data&&<><Typography variant="h6">{data.truncated?'Al menos ':''}{data.groups.reduce((sum,g)=>sum+g.offers,0)} ofertas recibidas</Typography>
 {data.groups.some(g=>g.fareBasis==='UNKNOWN')&&<Alert severity="warning">Hay ofertas con base de tarifa sin identificar. Se guardaron, pero no se usan para calcular referencias de mercado. Configura la base de tarifa de cada plataforma en Android para los próximos envíos; los registros anteriores conservan su clasificación.</Alert>}
 {data.truncated&&<Alert severity="info">Se muestran los 500 grupos con más ofertas; el total mostrado es parcial.</Alert>}
 <Box sx={{overflowX:'auto'}}><Table size="small"><TableHead><TableRow>{['País','App','Ciudad','Servicio','Base de tarifa','Ofertas','Última oferta'].map(h=><TableCell key={h}>{h}</TableCell>)}</TableRow></TableHead><TableBody>{data.groups.map(g=><TableRow key={[g.country,g.platform,g.regionId,g.serviceType,g.fareBasis].join(':')}><TableCell>{g.country}</TableCell><TableCell>{g.platform}</TableCell><TableCell>{regions.find(r=>r.id===g.regionId)?.name??g.regionId}</TableCell><TableCell>{serviceNames[g.serviceType]??g.serviceType}</TableCell><TableCell>{basisNames[g.fareBasis]??g.fareBasis}</TableCell><TableCell>{g.offers}</TableCell><TableCell>{new Date(g.latestAt).toLocaleString('es-MX')}</TableCell></TableRow>)}</TableBody></Table></Box>
 {!data.groups.length&&<Alert severity="info">No hay ofertas guardadas en este periodo.</Alert>}</>}
 <Button disabled={busy} onClick={()=>void refresh()}>{busy?'Consultando recepción…':'Actualizar ofertas recibidas'}</Button></Stack>;
}
export interface Region {id:string;country:string;name:string;timeZone:string}
interface Audit {id:number;actor:string;action:string;resource:string;createdAt:number}
export function Governance({api,regions,canWrite,reload,onError}:{api:Api;regions:Region[];canWrite:boolean;reload:()=>Promise<void>;onError:(message:string)=>void}) {
 const [audit,setAudit]=useState<Audit[]>([]);const [busy,setBusy]=useState(false);const [draft,setDraft]=useState<Region>({id:'mx-',country:'MX',name:'',timeZone:'America/Mexico_City'});const [review,setReview]=useState(false);
 async function run(fn:()=>Promise<void>){setBusy(true);try{await fn()}catch(e){onError(String(e))}finally{setBusy(false)}}
 async function page(more:boolean){await run(async()=>{const before=more&&audit.length?`&before=${audit[audit.length-1].id}`:'';const next=await api<Audit[]>(`/v1/admin/market/audit?limit=50${before}`);setAudit(more?[...audit,...next].slice(-500):next)})}
 return <Stack spacing={3}><Typography variant="h5">Regiones y auditoría</Typography><Alert severity="info">No se permite cambiar el país ni la zona horaria de una región histórica. Seleccionar una ciudad no usa GPS.</Alert>
 <Stack direction={{xs:'column',sm:'row'}} spacing={2}>{(['id','country','name','timeZone'] as const).map(k=><TextField key={k} disabled={!canWrite||busy} label={{id:'Identificador (mx-… / cl-…)',country:'País: MX o CL',name:'Nombre',timeZone:'Zona IANA'}[k]} value={draft[k]} onChange={e=>{setReview(false);setDraft({...draft,[k]:e.target.value})}}/>)}</Stack>
 {review?<Alert severity="warning">Se guardará {draft.id}: {draft.name}, {draft.country}, {draft.timeZone}. <Button disabled={busy} onClick={()=>void run(async()=>{await api('/v1/admin/market/regions','PUT',draft);setReview(false);await reload()})}>Confirmar región</Button><Button onClick={()=>setReview(false)}>Cancelar</Button></Alert>:<Button disabled={!canWrite||busy} onClick={()=>setReview(true)}>Revisar nueva región</Button>}
 {regions.map(r=><Typography key={r.id}>{r.name} · {r.country} · {r.timeZone} <Button disabled={!canWrite} onClick={()=>{setDraft(r);setReview(false)}}>Editar</Button></Typography>)}
 <Typography variant="h5">Actividad administrativa y solicitudes de eliminación</Typography><Typography color="text.secondary">Identificadores seudónimos. DELETE_CONTRIBUTIONS confirma la eliminación de ofertas conservadas; los resúmenes recientes se reconstruyen mediante la cola de agregación.</Typography><Stack direction="row"><Button disabled={busy} onClick={()=>void page(false)}>Actualizar auditoría</Button><Button disabled={busy||audit.length===0} onClick={()=>void page(true)}>Cargar anteriores</Button></Stack>
 <Box sx={{overflowX:'auto'}}><Table size="small"><TableHead><TableRow>{['Fecha','Acción','Cuenta seudónima','Recurso'].map(h=><TableCell key={h}>{h}</TableCell>)}</TableRow></TableHead><TableBody>{audit.map(a=><TableRow key={a.id}><TableCell>{new Date(a.createdAt).toLocaleString('es')}</TableCell><TableCell>{a.action}</TableCell><TableCell sx={{maxWidth:200,overflowWrap:'anywhere'}}>{a.actor}</TableCell><TableCell sx={{maxWidth:200,overflowWrap:'anywhere'}}>{a.resource}</TableCell></TableRow>)}</TableBody></Table></Box>
 </Stack>
}
