/** UTC buckets match the API's DAY aggregates. The final bucket is today, still partial. */
export function recentDayFilters(filter:Record<string,unknown>,now=new Date()) {
 const end=Date.UTC(now.getUTCFullYear(),now.getUTCMonth(),now.getUTCDate()+1);
 return Array.from({length:7},(_,i)=>({...filter,from:end-(7-i)*86400000,until:end-(6-i)*86400000,granularity:'DAY',percentile:50}));
}
