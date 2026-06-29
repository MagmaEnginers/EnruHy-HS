package es.javierdev.web;

public class DashboardHtml {

    public static String generate(int port) {
        return HTML.replace("%PORT%", String.valueOf(port));
    }

    private static final String HTML = """
<!DOCTYPE html>
<html lang="es">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>ServerMonitor — HubSocial Network</title>
<style>
:root{
  --bg:#0d1117;--sf:#161b22;--bd:#30363d;
  --green:#56d364;--blue:#79c0ff;--red:#f85149;--warn:#d29922;
  --muted:#8b949e;--text:#e6edf3;--r:10px;--sf2:#1c2128;
}
*{box-sizing:border-box;margin:0;padding:0;font-family:'Segoe UI',system-ui,sans-serif}
body{background:var(--bg);color:var(--text);min-height:100vh}

header{background:var(--sf);border-bottom:1px solid var(--bd);
  padding:12px 20px;display:flex;align-items:center;
  justify-content:space-between;position:sticky;top:0;z-index:10}
.hdr-l{font-size:1rem;font-weight:700;display:flex;align-items:center;gap:9px}
.pulse{width:8px;height:8px;border-radius:50%;background:var(--green);
  box-shadow:0 0 6px var(--green);animation:blink 2s infinite}
@keyframes blink{0%,100%{opacity:1}50%{opacity:.2}}
#ts{font-size:.73rem;color:var(--muted)}
.logout{font-size:.73rem;color:var(--muted);text-decoration:none;
  padding:3px 9px;border:1px solid var(--bd);border-radius:5px;transition:all .2s}
.logout:hover{color:var(--red);border-color:var(--red)}

main{max-width:1400px;margin:0 auto;padding:18px 14px}
.g4{display:grid;grid-template-columns:repeat(4,1fr);gap:11px;margin-bottom:11px}
.g3{display:grid;grid-template-columns:repeat(3,1fr);gap:11px;margin-bottom:11px}
.g2{display:grid;grid-template-columns:1fr 1fr;gap:11px;margin-bottom:11px}
@media(max-width:900px){.g4,.g3{grid-template-columns:1fr 1fr}}
@media(max-width:560px){.g4,.g3,.g2{grid-template-columns:1fr}}

.card{background:var(--sf);border:1px solid var(--bd);border-radius:var(--r);padding:15px}
.lbl{font-size:.68rem;font-weight:600;color:var(--muted);text-transform:uppercase;
  letter-spacing:.09em;margin-bottom:6px}
.val{font-size:1.85rem;font-weight:700;line-height:1}
.sub{font-size:.73rem;color:var(--muted);margin-top:3px}
.bar{height:4px;background:var(--bd);border-radius:99px;margin-top:10px;overflow:hidden}
.fill{height:100%;border-radius:99px;transition:width .5s,background .4s}
.cg{color:var(--green)}.cb{color:var(--blue)}.cr{color:var(--red)}.cw{color:var(--warn)}

canvas{display:block;width:100%!important;height:85px!important}

.sec{font-size:.9rem;font-weight:700;margin:18px 0 8px;
  display:flex;align-items:center;gap:8px}
.sec::after{content:'';flex:1;height:1px;background:var(--bd)}

/* Players */
#pl{list-style:none}
#pl li{display:flex;align-items:center;gap:8px;padding:6px 0;
  border-bottom:1px solid var(--bd);font-size:.84rem}
#pl li:last-child{border:none}
.av{width:24px;height:24px;border-radius:5px;background:var(--bd);
  display:flex;align-items:center;justify-content:center;
  font-size:.68rem;font-weight:700;color:var(--blue);flex-shrink:0}
.pt{margin-left:auto;font-size:.68rem;color:var(--muted);white-space:nowrap}

/* Log panel */
.log-panel{background:var(--sf);border:1px solid var(--bd);border-radius:var(--r);overflow:hidden}
.log-tabs{display:flex;border-bottom:1px solid var(--bd);background:var(--bg)}
.log-tab{padding:9px 16px;font-size:.78rem;font-weight:600;cursor:pointer;
  color:var(--muted);border-bottom:2px solid transparent;border-top:none;
  border-left:none;border-right:none;background:none;transition:all .2s;
  display:flex;align-items:center;gap:6px}
.log-tab:hover{color:var(--text)}
.log-tab.on{color:var(--blue);border-bottom-color:var(--blue)}
.log-toolbar{padding:9px 12px;display:flex;gap:7px;align-items:center;
  border-bottom:1px solid var(--bd);background:var(--sf2);flex-wrap:wrap}
.fb{padding:3px 10px;border-radius:99px;font-size:.72rem;font-weight:600;
  border:1px solid var(--bd);background:transparent;color:var(--muted);
  cursor:pointer;transition:all .18s}
.fb:hover{color:var(--text);border-color:var(--text)}
.fb.on{background:var(--blue);color:#000;border-color:var(--blue)}
.fb.on-red{background:var(--red);color:#fff;border-color:var(--red)}
.fb.on-warn{background:var(--warn);color:#000;border-color:var(--warn)}
.log-search{flex:1;min-width:140px;padding:4px 10px;border-radius:6px;
  background:var(--bg);border:1px solid var(--bd);color:var(--text);
  font-size:.78rem;outline:none}
.log-search:focus{border-color:var(--blue)}
.log-search::placeholder{color:var(--muted)}
.asc-wrap{display:flex;align-items:center;gap:5px;margin-left:auto;
  font-size:.72rem;color:var(--muted);cursor:pointer;user-select:none}
.toggle{width:28px;height:15px;border-radius:99px;background:var(--bd);
  position:relative;transition:background .2s;flex-shrink:0}
.toggle.on{background:var(--green)}
.toggle::after{content:'';position:absolute;width:11px;height:11px;border-radius:50%;
  background:#fff;top:2px;left:2px;transition:left .2s}
.toggle.on::after{left:15px}
.log-list{list-style:none;max-height:360px;overflow-y:auto;padding:6px}
.log-list::-webkit-scrollbar{width:5px}
.log-list::-webkit-scrollbar-thumb{background:var(--bd);border-radius:99px}
.li{padding:8px 10px;margin-bottom:4px;border-radius:7px;
  background:var(--bg);border-left:3px solid var(--bd);font-size:.76rem;line-height:1.5}
.li:hover{background:var(--sf2)}
.li.SEVERE{border-left-color:var(--red)}
.li.WARNING{border-left-color:var(--warn)}
.li.INFO{border-left-color:var(--blue)}
.li.DEBUG{border-left-color:var(--muted)}
.li-head{display:flex;align-items:center;gap:6px;margin-bottom:3px}
.li-src{font-size:.68rem;font-weight:600;color:var(--muted);
  max-width:220px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.li-time{margin-left:auto;font-size:.66rem;color:var(--muted);white-space:nowrap}
.li-msg{word-break:break-word}
.li-stk{font-family:'Cascadia Code',monospace;font-size:.67rem;color:var(--muted);
  white-space:pre-wrap;max-height:0;overflow:hidden;transition:max-height .3s;margin-top:3px}
.li-stk.x{max-height:300px}
.li-stk-hint{font-size:.65rem;color:var(--blue);cursor:pointer;margin-top:2px}
.badge{display:inline-block;padding:1px 6px;border-radius:99px;font-size:.63rem;font-weight:700;flex-shrink:0}
.bd-red{background:rgba(248,81,73,.18);color:var(--red)}
.bd-warn{background:rgba(210,153,34,.18);color:var(--warn)}
.bd-blue{background:rgba(121,192,255,.18);color:var(--blue)}
.bd-muted{background:rgba(139,148,158,.12);color:var(--muted)}
.bd-green{background:rgba(86,211,100,.15);color:var(--green)}
.log-footer{padding:7px 12px;border-top:1px solid var(--bd);background:var(--sf2);
  display:flex;align-items:center;justify-content:space-between;font-size:.7rem;color:var(--muted)}

/* ── Thread panel ── */
.th-stats{display:grid;grid-template-columns:repeat(5,1fr);gap:8px;margin-bottom:12px}
@media(max-width:700px){.th-stats{grid-template-columns:repeat(3,1fr)}}
.th-stat{text-align:center;padding:10px 6px;background:var(--bg);border-radius:8px;border:1px solid var(--bd)}
.th-val{font-size:1.6rem;font-weight:700;line-height:1}
.th-lbl{font-size:.64rem;color:var(--muted);margin-top:3px;text-transform:uppercase;letter-spacing:.06em}

.th-toolbar{display:flex;gap:7px;align-items:center;margin-bottom:10px;flex-wrap:wrap}
.th-search{flex:1;min-width:140px;padding:4px 10px;border-radius:6px;
  background:var(--bg);border:1px solid var(--bd);color:var(--text);
  font-size:.78rem;outline:none}
.th-search:focus{border-color:var(--blue)}
.th-search::placeholder{color:var(--muted)}

.th-alert{padding:9px 12px;border-radius:7px;background:rgba(248,81,73,.1);
  border:1px solid rgba(248,81,73,.3);color:var(--red);font-size:.8rem;
  margin-bottom:10px;display:none}

/* Tabla de hilos */
.th-table{width:100%;border-collapse:collapse;font-size:.76rem}
.th-table th{font-size:.66rem;font-weight:600;color:var(--muted);text-transform:uppercase;
  letter-spacing:.07em;padding:5px 8px;border-bottom:1px solid var(--bd);text-align:left;
  background:var(--sf2);white-space:nowrap}
.th-table td{padding:6px 8px;border-bottom:1px solid rgba(48,54,61,.5);vertical-align:top}
.th-table tr:last-child td{border:none}
.th-table tr:hover td{background:var(--sf2)}
.th-table tr.is-mod td{background:rgba(121,192,255,.04)}
.th-table tr.is-mod:hover td{background:rgba(121,192,255,.08)}
.th-table tr.is-blocked td{background:rgba(248,81,73,.05)}
.th-name-cell{max-width:200px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.th-cpu{font-family:monospace;font-size:.73rem;text-align:right;white-space:nowrap}
.cpu-bar-wrap{width:60px;height:5px;background:var(--bd);border-radius:99px;
  display:inline-block;vertical-align:middle;margin-left:5px}
.cpu-bar-fill{height:100%;border-radius:99px;background:var(--green)}

/* Stack trace en tabla */
.th-stk-row{display:none;background:var(--bg)!important}
.th-stk-row.open{display:table-row}
.th-stk-content{padding:8px 12px;font-family:'Cascadia Code',monospace;
  font-size:.67rem;color:var(--muted);white-space:pre-wrap;
  border-left:3px solid var(--blue);max-height:250px;overflow-y:auto;display:block}
.th-stk-content .mod-frame{color:var(--blue);font-weight:600}
.th-stk-content .warn-frame{color:var(--warn)}

.th-table-wrap{max-height:420px;overflow-y:auto;border-radius:6px;
  border:1px solid var(--bd);overflow-x:auto}
.th-table-wrap::-webkit-scrollbar{width:5px;height:5px}
.th-table-wrap::-webkit-scrollbar-thumb{background:var(--bd);border-radius:99px}

/* Optimizer log */
#optlog{list-style:none;max-height:160px;overflow-y:auto}
.oi{padding:6px 9px;margin-bottom:3px;border-radius:6px;
  background:var(--bg);border-left:3px solid var(--bd);font-size:.74rem}
.oi.CRITICAL{border-left-color:var(--red)}
.oi.WARNING{border-left-color:var(--warn)}
.oi.INFO{border-left-color:var(--muted)}

/* Buttons */
.btn-sm{padding:4px 10px;border-radius:5px;border:none;font-size:.7rem;
  font-weight:600;cursor:pointer;transition:opacity .2s}
.btn-sm:hover{opacity:.8}
.btn-r{background:var(--red);color:#fff}
.btn-r2{background:rgba(248,81,73,.3);color:var(--red)}
.btn-g{background:var(--green);color:#000}
.btn-b{background:var(--blue);color:#000}
#gc-r{font-size:.76rem;color:var(--green)}

#toast{position:fixed;bottom:16px;right:16px;background:var(--red);color:#fff;
  padding:9px 15px;border-radius:8px;font-size:.82rem;font-weight:600;
  opacity:0;transform:translateY(5px);transition:all .25s;pointer-events:none;z-index:99}
#toast.show{opacity:1;transform:none}

footer{text-align:center;padding:14px;font-size:.7rem;color:var(--muted);
  border-top:1px solid var(--bd);margin-top:22px;background:var(--sf)}
</style>
</head>
<body>
<div id="toast"></div>

<header>
  <div class="hdr-l">
    <span class="pulse"></span>
    ServerMonitor — HubSocial Network
    <span style="font-size:.66rem;color:var(--muted);font-weight:400">es.javierdev</span>
  </div>
  <div style="display:flex;align-items:center;gap:12px">
    <div id="ts">Conectando...</div>
    <a href="/auth/logout" class="logout">Cerrar sesión &rarr;</a>
  </div>
</header>

<main>

<!-- Métricas -->
<div class="g4">
  <div class="card">
    <div class="lbl">RAM Usada</div>
    <div class="val cg" id="ram">— MB</div>
    <div class="sub" id="ram-sub">de — MB</div>
    <div class="bar"><div class="fill" id="ram-bar" style="width:0%;background:var(--green)"></div></div>
  </div>
  <div class="card">
    <div class="lbl">CPU</div>
    <div class="val cb" id="cpu">—%</div>
    <div class="sub">proceso del servidor</div>
    <div class="bar"><div class="fill" id="cpu-bar" style="width:0%;background:var(--blue)"></div></div>
  </div>
  <div class="card">
    <div class="lbl">TPS
      <span id="tps-mode" style="font-size:.6rem;padding:1px 5px;border-radius:99px;
        background:rgba(121,192,255,.12);color:var(--blue);margin-left:3px">est</span>
    </div>
    <div class="val" id="tps">—</div>
    <div class="sub" id="tps-sub">ticks/segundo · máx 30</div>
    <div class="bar"><div class="fill" id="tps-bar" style="width:0%"></div></div>
  </div>
  <div class="card">
    <div class="lbl">Jugadores</div>
    <div class="val cb" id="pc">—</div>
    <div class="sub" id="upt">Uptime: —</div>
  </div>
</div>

<!-- Gráficas -->
<div class="g3">
  <div class="card"><div class="lbl">RAM % (60s)</div><canvas id="cr"></canvas></div>
  <div class="card"><div class="lbl">CPU % (60s)</div><canvas id="cc"></canvas></div>
  <div class="card"><div class="lbl">TPS (60s)</div><canvas id="ct"></canvas></div>
</div>

<!-- Jugadores -->
<div class="sec">Jugadores Online</div>
<div class="card">
  <ul id="pl"><li style="color:var(--muted);font-size:.82rem">Sin jugadores conectados</li></ul>
</div>

<!-- Logs -->
<div class="sec">Logs del Servidor
  <span id="err-count" style="font-size:.7rem;color:var(--muted);font-weight:400"></span>
</div>
<div class="log-panel">
  <div class="log-tabs">
    <button class="log-tab on" onclick="switchTab('errors',this)">
      ⚠️ Errores <span class="badge bd-red" id="cnt-errors">0</span>
    </button>
    <button class="log-tab" onclick="switchTab('all',this)">
      📄 Todos <span class="badge bd-muted" id="cnt-all">0</span>
    </button>
  </div>
  <div class="log-toolbar">
    <button class="fb on" onclick="setFilter('',this)">Todos</button>
    <button class="fb" onclick="setFilter('SEVERE',this)">🔴 SEVERE</button>
    <button class="fb" onclick="setFilter('WARNING',this)">🟡 WARNING</button>
    <button class="fb" onclick="setFilter('INFO',this)">🔵 INFO</button>
    <button class="fb" id="fb-debug" style="display:none" onclick="setFilter('DEBUG',this)">⚪ DEBUG</button>
    <input class="log-search" id="log-search" type="text"
           placeholder="Buscar..." oninput="renderLogs()">
    <label class="asc-wrap" onclick="toggleAutoScroll()">
      <div class="toggle" id="scroll-toggle"></div>Live
    </label>
  </div>
  <ul class="log-list" id="log-list">
    <li style="color:var(--muted);font-size:.8rem;padding:10px 6px">Esperando logs...</li>
  </ul>
  <div class="log-footer">
    <span id="log-count-lbl">0 entradas</span>
    <div style="display:flex;gap:7px">
      <button class="btn-sm btn-r"  onclick="clearLogs()">Limpiar errores</button>
      <button class="btn-sm btn-r2" onclick="clearAll()">Limpiar todo</button>
    </div>
  </div>
</div>

<!-- Hilos JVM -->
<div class="sec">Hilos JVM
  <span id="th-summary" style="font-size:.72rem;color:var(--muted);font-weight:400"></span>
</div>
<div class="card">

  <!-- Stats rápidas -->
  <div class="th-stats">
    <div class="th-stat">
      <div class="th-val cb" id="th-total">—</div>
      <div class="th-lbl">Total</div>
    </div>
    <div class="th-stat">
      <div class="th-val cg" id="th-run">—</div>
      <div class="th-lbl">Runnable</div>
    </div>
    <div class="th-stat">
      <div class="th-val" id="th-block">—</div>
      <div class="th-lbl">Bloqueados</div>
    </div>
    <div class="th-stat">
      <div class="th-val" style="color:var(--muted)" id="th-wait">—</div>
      <div class="th-lbl">En Espera</div>
    </div>
    <div class="th-stat">
      <div class="th-val" id="th-dead">—</div>
      <div class="th-lbl">Deadlock</div>
    </div>
  </div>

  <!-- Alerta deadlock -->
  <div class="th-alert" id="th-alert"></div>

  <!-- Toolbar de hilos -->
  <div class="th-toolbar">
    <button class="fb on" id="thf-all"     onclick="setThFilter('all',this)">Todos</button>
    <button class="fb"    id="thf-mod"     onclick="setThFilter('mod',this)">Mods</button>
    <button class="fb"    id="thf-blocked" onclick="setThFilter('blocked',this)">🔴 Bloqueados</button>
    <button class="fb"    id="thf-cpu"     onclick="setThFilter('cpu',this)">⚡ Top CPU</button>
    <input class="th-search" id="th-search" type="text"
           placeholder="Buscar hilo..." oninput="renderThreads()">
    <button class="btn-sm btn-b" onclick="fetchThreads()" style="margin-left:auto">↻ Actualizar</button>
  </div>

  <!-- Tabla de hilos -->
  <div class="th-table-wrap">
    <table class="th-table">
      <thead>
        <tr>
          <th>Estado</th>
          <th>Nombre del hilo</th>
          <th>Tipo</th>
          <th style="text-align:right">CPU acum.</th>
          <th>Lock</th>
          <th>Stack</th>
        </tr>
      </thead>
      <tbody id="th-tbody">
        <tr><td colspan="6" style="color:var(--muted);padding:14px 8px">Cargando hilos...</td></tr>
      </tbody>
    </table>
  </div>
  <div style="font-size:.68rem;color:var(--muted);margin-top:8px">
    💡 Haz click en <strong>▶ Stack</strong> para ver qué está ejecutando cada hilo.
    Los hilos <span style="color:var(--blue)">azules</span> son probablemente de mods/plugins.
    Ordenado por CPU acumulado descendente.
  </div>
</div>

<!-- GC Stats -->
<div class="sec">GC Collectors (G1GC)</div>
<div class="card" id="gc-card">
  <div id="gc-grid" style="display:grid;grid-template-columns:repeat(3,1fr);gap:10px">
    <div style="color:var(--muted);font-size:.8rem">Cargando GC stats...</div>
  </div>
</div>

<!-- AutoOptimizer -->
<div class="sec">AutoOptimizer</div>
<div class="card">
  <p style="font-size:.73rem;color:var(--muted);margin-bottom:8px">
    Virtual Thread (Java 25) · Detecta deadlocks, fugas de hilos, GC overhead y presión Old Gen
  </p>
  <ul id="optlog">
    <li style="color:var(--muted);font-size:.75rem;padding:3px">Sin acciones</li>
  </ul>
</div>

<!-- Herramientas -->
<div class="sec">Herramientas</div>
<div class="g2">
  <div class="card">
    <div class="lbl">Gestión de Memoria</div>
    <p style="font-size:.75rem;color:var(--muted);margin:6px 0 10px">
      Fuerza GC para liberar heap. El AutoOptimizer también lo hace automáticamente al 85% RAM.
    </p>
    <div style="display:flex;align-items:center;gap:10px">
      <button class="btn-sm btn-g" onclick="forceGC()">⚡ Ejecutar GC</button>
      <span id="gc-r"></span>
    </div>
  </div>
  <div class="card">
    <div class="lbl">Info del Panel</div>
    <p style="font-size:.73rem;color:var(--muted);line-height:1.8">
      Puerto: <span style="color:var(--blue)">%PORT%</span>
      · <code style="color:var(--blue)">MONITOR_PORT</code><br>
      Stats: <b style="color:var(--text)">2s</b>
      · Logs: <b style="color:var(--text)">3s</b>
      · Hilos: <b style="color:var(--text)">5s</b><br>
      Runtime: <span style="color:var(--blue)">Java 25 · Virtual Threads</span>
    </p>
  </div>
</div>

</main>
<footer>ServerMonitor v1.0.0 · es.javierdev · HubSocial Network</footer>

<script>
const API = window.location.origin;
let currentTab = 'errors', currentFilter = '', autoScroll = false, logsData = [];
let threadData = [], thFilter = 'all', maxCpuMs = 1;

// ── Charts ────────────────────────────────────────────────────────────────
function mkChart(id, color, max) {
  const c = document.getElementById(id);
  c.width = c.parentElement.offsetWidth || 300; c.height = 85;
  return { c, ctx: c.getContext('2d'), color, max, data: [] };
}
function draw(ch, val) {
  ch.data.push(val);
  if (ch.data.length > 60) ch.data.shift();
  const { c, ctx, color, max, data } = ch;
  const w = c.width, h = c.height;
  ctx.clearRect(0, 0, w, h);
  ctx.strokeStyle = 'rgba(255,255,255,0.04)'; ctx.lineWidth = 0.5;
  for (let i = 0; i <= 4; i++) {
    const y = h/4*i; ctx.beginPath(); ctx.moveTo(0,y); ctx.lineTo(w,y); ctx.stroke();
  }
  if (data.length < 2) return;
  const step = w / (data.length - 1);
  const grad = ctx.createLinearGradient(0,0,0,h);
  grad.addColorStop(0, color+'55'); grad.addColorStop(1, color+'00');
  ctx.beginPath(); ctx.moveTo(0,h);
  data.forEach((v,i) => ctx.lineTo(i*step, h-Math.min(v,max)/max*h));
  ctx.lineTo((data.length-1)*step,h); ctx.closePath();
  ctx.fillStyle = grad; ctx.fill();
  ctx.beginPath(); ctx.strokeStyle = color; ctx.lineWidth = 1.8;
  data.forEach((v,i) => { const x=i*step,y=h-Math.min(v,max)/max*h; i===0?ctx.moveTo(x,y):ctx.lineTo(x,y); });
  ctx.stroke();
}
const charts = {
  ram: mkChart('cr','#56d364',100),
  cpu: mkChart('cc','#79c0ff',100),
  tps: mkChart('ct','#f78166',30),
};

// ── Stats ─────────────────────────────────────────────────────────────────
async function fetchStats() {
  try {
    const d = await fetch(API+'/api/stats').then(r => r.json());
    document.getElementById('ram').textContent = d.ramUsedMB+' MB';
    document.getElementById('ram-sub').textContent = 'de '+d.ramTotalMB+' MB';
    const rb = document.getElementById('ram-bar');
    rb.style.width = d.ramPercent+'%';
    rb.style.background = d.ramPercent>90?'var(--red)':d.ramPercent>75?'var(--warn)':'var(--green)';
    draw(charts.ram, d.ramPercent);

    document.getElementById('cpu').textContent = d.cpuPercent.toFixed(1)+'%';
    const cb = document.getElementById('cpu-bar');
    cb.style.width = d.cpuPercent+'%';
    cb.style.background = d.cpuPercent>80?'var(--red)':d.cpuPercent>60?'var(--warn)':'var(--blue)';
    draw(charts.cpu, d.cpuPercent);

    const tpsEl = document.getElementById('tps');
    tpsEl.textContent = d.tps.toFixed(1);
    const tc = d.tps<10?'var(--red)':d.tps<20?'var(--warn)':'var(--green)';
    tpsEl.style.color = tc;
    document.getElementById('tps-sub').textContent = d.tps<10?'⚠ Crítico':d.tps<20?'⚠ Bajo':'óptimo';
    document.getElementById('tps-bar').style.cssText = 'width:'+(d.tps/30*100)+'%;background:'+tc;
    document.getElementById('tps-mode').textContent = d.tpsMode==='real'?'real':'est';
    draw(charts.tps, d.tps);

    document.getElementById('pc').textContent  = d.players;
    document.getElementById('upt').textContent = 'Uptime: '+d.uptime;
    renderPlayers(d.playerList || []);
    document.getElementById('cnt-errors').textContent = d.errorCount  || 0;
    document.getElementById('cnt-all').textContent    = d.allLogCount || 0;
    document.getElementById('ts').textContent = 'Actualizado: '+new Date().toLocaleTimeString('es-ES');
    if (d.ramPercent > 92) toast('🔴 RAM crítica: '+d.ramPercent+'%');
    if (d.tps < 10)        toast('🔴 TPS crítico: '+d.tps.toFixed(1)+'/30');
  } catch { document.getElementById('ts').textContent = '⚠ Sin conexión'; }
}

// ── Players ───────────────────────────────────────────────────────────────
function renderPlayers(players) {
  const ul = document.getElementById('pl');
  if (!players.length) { ul.innerHTML='<li style="color:var(--muted);font-size:.82rem">Sin jugadores conectados</li>'; return; }
  ul.innerHTML = players.map(p => `
    <li>
      <div class="av">${(p.name||'?')[0].toUpperCase()}</div>
      <strong>${esc(p.name||'?')}</strong>
      <span style="font-size:.67rem;color:var(--muted)">${esc((p.uuid||'').slice(0,8))}…</span>
      <span class="pt">${joinTime(p.joinedAt)}</span>
    </li>`).join('');
}
function joinTime(ts) {
  if (!ts) return '';
  const s = Math.floor((Date.now()-ts)/1000);
  return s<60?s+'s':s<3600?Math.floor(s/60)+'m':Math.floor(s/3600)+'h';
}

// ── Logs ──────────────────────────────────────────────────────────────────
async function fetchLogs() {
  try {
    const url = API+'/api/errors?type='+currentTab+(currentFilter?'&level='+currentFilter:'');
    const d   = await fetch(url).then(r => r.json());
    logsData  = d.errors || [];
    renderLogs();
  } catch {}
}
function renderLogs() {
  const search = (document.getElementById('log-search').value || '').toLowerCase();
  const ul     = document.getElementById('log-list');
  const atBot  = ul.scrollHeight - ul.scrollTop - ul.clientHeight < 40;
  let items    = logsData;
  if (search) items = items.filter(e =>
    (e.message||'').toLowerCase().includes(search) ||
    (e.source||'').toLowerCase().includes(search)  ||
    (e.stackTrace||'').toLowerCase().includes(search));
  document.getElementById('log-count-lbl').textContent =
    items.length+' entrada'+(items.length===1?'':'s')+(search?' (filtrado)':'');
  if (!items.length) {
    ul.innerHTML='<li style="color:var(--muted);font-size:.78rem;padding:10px 6px">'
      +(search?'Sin resultados':'Sin logs')+'</li>'; return;
  }
  ul.innerHTML = items.map((e,idx) => {
    const lvl   = e.level||'INFO';
    const badge = lvl==='SEVERE'?'bd-red':lvl==='WARNING'?'bd-warn':lvl==='INFO'?'bd-blue':'bd-muted';
    const hasS  = e.stackTrace && e.stackTrace.length > 0;
    const msgHl = search ? hiSearch(esc(e.message||''), search) : esc(e.message||'');
    return `<li class="li ${lvl}">
      <div class="li-head">
        <span class="badge ${badge}">${lvl}</span>
        <span class="li-src" title="${esc(e.source||'')}">${esc(e.source||'hytale')}</span>
        <span class="li-time" title="${new Date(e.timestamp||0).toLocaleString('es-ES')}">${relTime(e.timestamp)}</span>
      </div>
      <div class="li-msg">${msgHl}</div>
      ${hasS?`<div class="li-stk-hint" onclick="toggleStk(${idx})">▶ Stack trace</div>
      <div class="li-stk" id="stk-${idx}">${esc(e.stackTrace)}</div>`:''}
    </li>`;
  }).join('');
  if (autoScroll && atBot) ul.scrollTop = ul.scrollHeight;
}
function toggleStk(idx) {
  const s = document.getElementById('stk-'+idx);
  s.classList.toggle('x');
  s.previousElementSibling.textContent = s.classList.contains('x')
    ? '▼ Ocultar' : '▶ Stack trace';
}
function hiSearch(text, q) {
  const re = new RegExp('('+q.replace(/[.*+?^${}()|[]\\]/g,'\\$&')+')','gi');
  return text.replace(re,'<mark style="background:rgba(210,153,34,.35);border-radius:2px">$1</mark>');
}
function relTime(ts) {
  if (!ts) return '';
  const s = Math.floor((Date.now()-ts)/1000);
  if (s<5) return 'ahora'; if (s<60) return 'hace '+s+'s';
  if (s<3600) return 'hace '+Math.floor(s/60)+'m';
  return 'hace '+Math.floor(s/3600)+'h';
}
function switchTab(tab, btn) {
  currentTab = tab;
  document.querySelectorAll('.log-tab').forEach(b => b.classList.remove('on'));
  btn.classList.add('on');
  document.getElementById('fb-debug').style.display = tab==='all'?'':'none';
  fetchLogs();
}
function setFilter(lv, btn) {
  currentFilter = lv;
  document.querySelectorAll('.fb').forEach(b => b.classList.remove('on','on-red','on-warn'));
  btn.classList.add(lv==='SEVERE'?'on-red':lv==='WARNING'?'on-warn':'on');
  fetchLogs();
}
function toggleAutoScroll() {
  autoScroll = !autoScroll;
  document.getElementById('scroll-toggle').classList.toggle('on', autoScroll);
}
async function clearLogs() { await fetch(API+'/api/errors/clear',{method:'POST'}); fetchLogs(); }
async function clearAll()  { await fetch(API+'/api/errors/clear?all=true',{method:'POST'}); fetchLogs(); }

// ── Threads ───────────────────────────────────────────────────────────────
async function fetchThreads() {
  try {
    const d = await fetch(API+'/api/threads').then(r => r.json());

    // Stats rápidas
    document.getElementById('th-total').textContent = d.total ?? '—';
    document.getElementById('th-run').textContent   = d.runnable ?? '—';
    document.getElementById('th-wait').textContent  = d.waiting ?? '—';

    const blkEl = document.getElementById('th-block');
    blkEl.textContent = d.blocked ?? '—';
    blkEl.style.color = (d.blocked||0)>=10?'var(--red)':(d.blocked||0)>=5?'var(--warn)':'var(--text)';

    const deadEl = document.getElementById('th-dead');
    deadEl.textContent = d.deadlock?'⚠ SÍ ('+(d.deadlockCount||0)+')':'No';
    deadEl.style.color = d.deadlock?'var(--red)':'var(--green)';

    const alertEl = document.getElementById('th-alert');
    if (d.deadlock) {
      alertEl.style.display='';
      alertEl.textContent='🔴 DEADLOCK en '+(d.deadlockCount||0)+' hilos. Ver AutoOptimizer para detalles.';
      toast('🔴 DEADLOCK detectado en la JVM!');
    } else { alertEl.style.display='none'; }

    // Guardar todos los hilos y calcular max CPU para la barra
    threadData = d.threads || d.topThreads || [];
    maxCpuMs   = Math.max(1, ...threadData.map(t => t.cpuMs||0));

    // Resumen
    const mods = threadData.filter(t => t.isMod).length;
    document.getElementById('th-summary').textContent =
      mods > 0 ? `(${mods} hilo${mods===1?'':'s'} de mods detectado${mods===1?'':'s'})` : '';

    renderThreads();
  } catch {}
}

function setThFilter(f, btn) {
  thFilter = f;
  document.querySelectorAll('[id^="thf-"]').forEach(b => b.classList.remove('on','on-red'));
  btn.classList.add(f==='blocked'?'on-red':'on');
  renderThreads();
}

function renderThreads() {
  const search = (document.getElementById('th-search').value || '').toLowerCase();
  const tbody  = document.getElementById('th-tbody');

  let items = [...threadData];

  // Filtro por categoría
  if      (thFilter === 'mod')     items = items.filter(t => t.isMod);
  else if (thFilter === 'blocked') items = items.filter(t => t.state === 'BLOCKED');
  else if (thFilter === 'cpu')     items = items.slice().sort((a,b) => (b.cpuMs||0)-(a.cpuMs||0)).slice(0,20);

  // Filtro por búsqueda
  if (search) items = items.filter(t =>
    (t.name||'').toLowerCase().includes(search) ||
    (t.state||'').toLowerCase().includes(search) ||
    (t.stackTrace||[]).some(l => l.toLowerCase().includes(search)));

  if (!items.length) {
    tbody.innerHTML = `<tr><td colspan="6" style="color:var(--muted);padding:14px 8px">
      ${search||thFilter!=='all'?'Sin hilos con ese filtro':'Sin datos de hilos'}</td></tr>`;
    return;
  }

  const stateColor = s =>
    s==='BLOCKED'?'var(--red)':s==='RUNNABLE'?'var(--green)':
    s==='WAITING'||s==='TIMED_WAITING'?'var(--muted)':'var(--text)';

  tbody.innerHTML = items.map((t, idx) => {
    const rowClass = t.state==='BLOCKED'?'is-blocked':t.isMod?'is-mod':'';
    const cpuPct   = maxCpuMs > 0 ? Math.min(100, (t.cpuMs||0)/maxCpuMs*100) : 0;
    const cpuStr   = (t.cpuMs||0) > 0
      ? formatMs(t.cpuMs)
      : '<span style="color:var(--muted)">—</span>';
    const typeBadge = t.isMod
      ? '<span class="badge bd-blue">Mod</span>'
      : '<span class="badge bd-muted">JVM</span>';
    const lockStr = t.lock
      ? `<span style="font-size:.67rem;color:var(--muted)" title="${esc(t.lockOwner?'retenido por: '+t.lockOwner:'')}">`
        +`🔒 ${esc(t.lock.split('@')[0]||t.lock)}${t.lockOwner?' ← <span style="color:var(--warn)">'+esc(t.lockOwner)+'</span>':''}</span>`
      : '—';
    const hasStack = (t.stackTrace||[]).length > 0;
    return `
      <tr class="${rowClass}" id="thr-${idx}">
        <td><span style="font-size:.72rem;font-weight:700;color:${stateColor(t.state)}">${t.state}</span></td>
        <td class="th-name-cell" title="${esc(t.name||'')}">${esc(t.name||'?')}</td>
        <td>${typeBadge}</td>
        <td class="th-cpu">
          ${cpuStr}
          ${(t.cpuMs||0)>0?`<span class="cpu-bar-wrap"><span class="cpu-bar-fill" style="width:${cpuPct.toFixed(1)}%;background:${cpuPct>80?'var(--red)':cpuPct>50?'var(--warn)':'var(--green)'}"></span></span>`:''}
        </td>
        <td>${lockStr}</td>
        <td>${hasStack?`<button class="btn-sm btn-b" style="padding:2px 8px;font-size:.68rem"
          onclick="toggleThStack(${idx})">▶ Stack</button>`:'-'}</td>
      </tr>
      <tr class="th-stk-row" id="thstk-${idx}">
        <td colspan="6">
          <div class="th-stk-content">${formatStack(t.stackTrace||[], t.isMod, search)}</div>
        </td>
      </tr>`;
  }).join('');
}

function toggleThStack(idx) {
  const row = document.getElementById('thstk-'+idx);
  const btn = document.querySelector('#thr-'+idx+' button');
  const open = row.classList.toggle('open');
  if (btn) btn.textContent = open ? '▼ Stack' : '▶ Stack';
}

function formatStack(lines, isMod, search) {
  return lines.map(line => {
    let cls = '';
    // Resaltar frames de mods (no son java.*, sun.*, com.hypixel.*)
    if (!line.startsWith('java.') && !line.startsWith('sun.')
      && !line.startsWith('jdk.') && !line.startsWith('com.hypixel.')
      && !line.startsWith('com.google.') && !line.startsWith('io.netty.')) {
      cls = 'mod-frame';
    } else if (line.includes('lock') || line.includes('Lock') || line.includes('synchronized')) {
      cls = 'warn-frame';
    }
    const escaped = esc(line);
    const highlighted = search && escaped.toLowerCase().includes(search)
      ? hiSearch(escaped, search) : escaped;
    return cls ? `<span class="${cls}">  at ${highlighted}</span>` : `  at ${highlighted}`;
  }).join('\\n');
}

function formatMs(ms) {
  if (ms < 0) return '—';
  if (ms < 1000) return ms+'ms';
  if (ms < 60000) return (ms/1000).toFixed(1)+'s';
  if (ms < 3600000) return Math.floor(ms/60000)+'m '+(Math.floor(ms/1000)%60)+'s';
  return Math.floor(ms/3600000)+'h '+Math.floor((ms%3600000)/60000)+'m';
}

// ── Optimizer ─────────────────────────────────────────────────────────────
async function fetchOptimizer() {
  try {
    const d  = await fetch(API+'/api/optimizer').then(r => r.json());
    const ul = document.getElementById('optlog');
    if (!(d.actions||[]).length) {
      ul.innerHTML='<li style="color:var(--muted);font-size:.73rem;padding:3px">Sin acciones</li>';
      return;
    }
    const color = l => l==='CRITICAL'?'var(--red)':l==='WARNING'?'var(--warn)':'var(--muted)';
    ul.innerHTML = d.actions.slice(0,30).map(a => `
      <li class="oi ${esc(a.level||'')}">
        <span style="color:var(--muted);font-size:.64rem">${new Date(a.timestamp||0).toLocaleTimeString('es-ES')}</span>
        — <span style="color:${color(a.level)}">${esc(a.message||'')}</span>
      </li>`).join('');
  } catch {}
}

// ── GC ────────────────────────────────────────────────────────────────────
async function forceGC() {
  try {
    const d  = await fetch(API+'/api/gc',{method:'POST'}).then(r => r.json());
    const el = document.getElementById('gc-r');
    el.textContent = d.ok?`✓ ~${d.freedMB} MB liberados`:'✗ Error';
    setTimeout(()=>{ el.textContent=''; },4000);
  } catch { document.getElementById('gc-r').textContent='✗ Sin conexión'; }
}

// ── Toast ─────────────────────────────────────────────────────────────────
let toastTO;
function toast(msg) {
  const t = document.getElementById('toast');
  t.textContent=msg; t.classList.add('show');
  clearTimeout(toastTO);
  toastTO=setTimeout(()=>t.classList.remove('show'),5000);
}

function esc(s) {
  return String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;');
}

// ── GC Stats ─────────────────────────────────────────────────────────────
async function fetchGcStats() {
  try {
    const d = await fetch(API+'/api/gc-stats').then(r => r.json());
    const grid = document.getElementById('gc-grid');
    const cols = d.collectors || [];
    if (!cols.length) {
      grid.innerHTML = '<div style="color:var(--muted);font-size:.8rem">Sin datos GC</div>';
      return;
    }
    const typeColor = t =>
      t==='Full/Old' ? 'var(--red)' : t==='Young' ? 'var(--green)' : 'var(--blue)';
    const pauseColor = ms =>
      ms > 500 ? 'var(--red)' : ms > 100 ? 'var(--warn)' : 'var(--green)';

    grid.innerHTML = cols.map(c => `
      <div style="background:var(--bg);border:1px solid var(--bd);border-radius:8px;
        padding:12px;border-left:3px solid ${typeColor(c.type)}">
        <div style="font-size:.67rem;font-weight:600;color:var(--muted);
          text-transform:uppercase;letter-spacing:.06em;margin-bottom:8px;
          overflow:hidden;text-overflow:ellipsis;white-space:nowrap"
          title="${esc(c.name)}">${esc(c.name)}</div>
        <div style="display:grid;grid-template-columns:1fr 1fr 1fr;gap:4px;text-align:center">
          <div>
            <div style="font-size:1.2rem;font-weight:700;color:${typeColor(c.type)}">
              ${c.deltaCount||0}</div>
            <div style="font-size:.62rem;color:var(--muted)">colecciones</div>
          </div>
          <div>
            <div style="font-size:1.2rem;font-weight:700;color:${pauseColor(c.avgPauseMs||0)}">
              ${(c.avgPauseMs||0) > 0 ? (c.avgPauseMs).toFixed(0)+'ms' : '—'}</div>
            <div style="font-size:.62rem;color:var(--muted)">pause media</div>
          </div>
          <div>
            <div style="font-size:1.2rem;font-weight:700">
              ${(c.freqS||0) > 0 ? c.freqS.toFixed(1)+'s' : '—'}</div>
            <div style="font-size:.62rem;color:var(--muted)">frecuencia</div>
          </div>
        </div>
        ${(c.overheadPct||0) > 5
          ? `<div style="margin-top:6px;font-size:.7rem;color:var(--warn)">
              ⚠ overhead: ${(c.overheadPct||0).toFixed(1)}%</div>`
          : ''}
        ${c.isFullGC && (c.avgPauseMs||0) > 500
          ? `<div style="margin-top:4px;font-size:.7rem;color:var(--red)">
              🔴 Full GC lento — revisar Old Gen</div>`
          : ''}
      </div>`).join('');
  } catch {}
}

// ── Init ──────────────────────────────────────────────────────────────────
fetchStats(); fetchLogs(); fetchOptimizer(); fetchThreads();
setInterval(fetchStats,     2000);
setInterval(fetchLogs,      3000);
setInterval(fetchOptimizer, 10000);
setInterval(fetchThreads,   5000);
fetchGcStats();
setInterval(fetchGcStats, 15000);
fetchGcStats();
setInterval(fetchGcStats, 15000);
setInterval(()=>{ if(logsData.length) renderLogs(); }, 30000);

window.addEventListener('resize', () => {
  Object.values(charts).forEach(ch => { ch.c.width = ch.c.parentElement.offsetWidth||300; });
});
</script>
</body>
</html>
""";
}