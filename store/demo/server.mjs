// A made-up Xtream provider for store screenshots: node store/demo/server.mjs [port]  (the emulator reaches the PC at
// http://10.0.2.2:<port>, username and password "demo"). Catalogue and art from make_demo.py.
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const PORT = Number(process.argv[2]) || 8090;
const C = JSON.parse(fs.readFileSync(path.join(HERE, 'catalog.json'), 'utf8'));
const b64 = (s) => Buffer.from(s, 'utf8').toString('base64');

function base(req) { return `http://${req.headers.host}`; }
const abs = (req, v) => (v && v.startsWith('/') ? base(req) + v : v);

/** Programmes for a channel: half-hour and hour slots around now, from its category's shows. */
function epg(ch, limit) {
  const list = C.shows[ch.category_id] || ['Programme'];
  const now = Math.floor(Date.now() / 1000);
  let t = now - (now % 1800) - 1800 * ((ch.num % 3));
  const out = [];
  for (let i = 0; out.length < limit; i++) {
    const len = 1800 * (1 + ((ch.num + i) % 3));
    const title = list[(ch.num + i) % list.length];
    if (t + len > now) out.push({ title: b64(title), description: b64(`${title} on ${ch.name}.`), start_timestamp: String(t), stop_timestamp: String(t + len) });
    t += len;
  }
  return out;
}

const api = {
  get_live_categories: () => C.live_cats.map(([category_id, category_name]) => ({ category_id, category_name })),
  get_vod_categories: () => C.vod_cats.map(([category_id, category_name]) => ({ category_id, category_name })),
  get_series_categories: () => C.ser_cats.map(([category_id, category_name]) => ({ category_id, category_name })),
  get_live_streams: (q, req) => C.live.filter((c) => !q.category_id || c.category_id === q.category_id).map((c) => ({ ...c, stream_icon: abs(req, c.stream_icon) })),
  get_vod_streams: (q, req) => C.vod.filter((v) => !q.category_id || v.category_id === q.category_id || (q.category_id === '11' && v.new))
    .map(({ backdrop, duration, ...v }) => ({ ...v, stream_icon: abs(req, v.stream_icon) })),
  get_series: (q, req) => C.series.filter((s) => !q.category_id || s.category_id === q.category_id)
    .map(({ episodes, ...s }) => ({ ...s, cover: abs(req, s.cover), backdrop_path: s.backdrop_path.map((p) => abs(req, p)) })),
  get_vod_info: (q, req) => {
    const v = C.vod.find((x) => String(x.stream_id) === q.vod_id) || C.vod[0];
    return { info: { name: v.name, plot: v.plot, genre: v.genre, releasedate: `${v.year}-05-01`, rating: v.rating, duration_secs: v.duration,
      director: 'A. Lindqvist', cast: 'Maya Holm, Theo Brandt, Ines Varga', movie_image: abs(req, v.stream_icon), backdrop_path: [abs(req, v.backdrop)] },
      movie_data: { name: v.name, stream_id: v.stream_id, container_extension: 'mp4' } };
  },
  get_series_info: (q, req) => {
    const s = C.series.find((x) => String(x.series_id) === q.series_id) || C.series[0];
    const episodes = Object.fromEntries(Object.entries(s.episodes).map(([k, l]) => [k, l.map((e) => ({ ...e, info: { ...e.info, movie_image: abs(req, e.info.movie_image) } }))]));
    return { info: { name: s.name, cover: abs(req, s.cover), plot: s.plot, genre: s.genre, releaseDate: s.releaseDate, rating: s.rating, backdrop_path: s.backdrop_path.map((p) => abs(req, p)) }, episodes };
  },
  get_short_epg: (q) => {
    const ch = C.live.find((c) => String(c.stream_id) === q.stream_id);
    return { epg_listings: ch ? epg(ch, Math.min(Number(q.limit) || 4, 40)) : [] };
  },
};

http.createServer((req, res) => {
  const url = new URL(req.url, 'http://x');
  if (url.pathname.startsWith('/img/')) {
    const f = path.join(HERE, 'img', path.basename(url.pathname));
    if (!fs.existsSync(f)) { res.writeHead(404); return res.end(); }
    res.writeHead(200, { 'Content-Type': 'image/png' });
    return fs.createReadStream(f).pipe(res);
  }
  if (url.pathname === '/player_api.php') {
    const q = Object.fromEntries(url.searchParams);
    const body = q.action ? (api[q.action]?.(q, req) ?? []) : { user_info: { auth: 1, status: 'Active', username: 'demo' }, server_info: { url: req.headers.host } };
    res.writeHead(200, { 'Content-Type': 'application/json' });
    return res.end(JSON.stringify(body));
  }
  res.writeHead(404); res.end();
}).listen(PORT, () => console.log(`demo provider on http://localhost:${PORT} (emulator: http://10.0.2.2:${PORT}, demo/demo)`));
