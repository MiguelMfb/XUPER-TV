pub const INDEX_HTML: &str = r##"<!DOCTYPE html>
<html lang="es">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width,initial-scale=1"/>
<title>XUPER TV</title>
<script src="https://cdn.jsdelivr.net/npm/hls.js@1.5.18/dist/hls.min.js"></script>
<script src="https://cdn.jsdelivr.net/npm/shaka-player@4.12.6/dist/shaka-player.compiled.min.js"></script>
<style>
:root{
  --bg:#000000;--elev:#0B0D16;--surf:#111524;--bright:#1A223B;
  --accent:#164BFF;--cyan:#00BFFF;--gold:#FFAA00;--live:#EF4444;--ok:#22C55E;
  --text:#F5F8FF;--muted:#9AA5C4;--border:rgba(255,255,255,.09);
}
*{box-sizing:border-box;margin:0;padding:0;user-select:none}
html,body{height:100%;background:var(--bg);color:var(--text);font-family:'Segoe UI',system-ui,sans-serif;overflow:hidden}
::-webkit-scrollbar{width:7px;height:7px}
::-webkit-scrollbar-track{background:transparent}
::-webkit-scrollbar-thumb{background:rgba(255,255,255,.16);border-radius:99px}
::-webkit-scrollbar-thumb:hover{background:rgba(0,191,255,.45)}

.app{display:grid;grid-template-columns:228px 1fr;height:100vh;background:radial-gradient(ellipse at 70% -10%,rgba(22,75,255,.16),transparent 55%),#000}
.sidebar{background:rgba(11,13,22,.94);border-right:1px solid var(--border);display:flex;flex-direction:column;padding:18px 14px;gap:14px}
.brand{display:flex;align-items:center;gap:8px;padding:4px 8px 10px}
.brand-x{font-size:22px;font-weight:900;letter-spacing:2px;color:#fff}
.brand-tv{background:var(--accent);border:1px solid var(--cyan);color:#fff;font-size:13px;font-weight:800;padding:2px 7px;border-radius:7px;letter-spacing:1px;box-shadow:0 0 14px rgba(0,191,255,.35)}
.nav{display:flex;flex-direction:column;gap:4px;flex:1}
.nav button{display:flex;align-items:center;gap:11px;width:100%;background:transparent;border:1px solid transparent;color:var(--muted);font-size:14px;font-weight:600;padding:10px 12px;border-radius:12px;cursor:pointer;transition:.15s;text-align:left}
.nav button:hover{background:rgba(255,255,255,.05);color:#fff}
.nav button.active{background:rgba(22,75,255,.22);border-color:rgba(0,191,255,.45);color:#fff;box-shadow:0 0 18px rgba(22,75,255,.18)}
.nav .badge{margin-left:auto;background:var(--live);color:#fff;font-size:10px;font-weight:800;padding:2px 6px;border-radius:99px}
.side-foot{border-top:1px solid var(--border);padding-top:10px;display:flex;flex-direction:column;gap:8px;font-size:11px;color:var(--muted)}
.ping-btn{background:var(--surf);border:1px solid var(--border);color:var(--text);font-size:12px;padding:7px 10px;border-radius:10px;cursor:pointer;text-align:left;transition:.15s}
.ping-btn:hover{border-color:var(--cyan)}

.main{display:flex;flex-direction:column;overflow:hidden;position:relative}
.topbar{display:flex;align-items:center;gap:12px;padding:14px 24px;border-bottom:1px solid var(--border);background:rgba(0,0,0,.65);-webkit-backdrop-filter:blur(10px);backdrop-filter:blur(10px)}
.topbar h1{font-size:20px;font-weight:800;letter-spacing:.2px}
.search-box{margin-left:auto;display:flex;align-items:center;gap:8px;background:var(--surf);border:1px solid var(--border);border-radius:12px;padding:6px 12px;width:320px}
.search-box:focus-within{border-color:var(--cyan)}
.search-box input{background:transparent;border:none;outline:none;color:#fff;font-size:13px;width:100%;user-select:text}
.btn{background:var(--surf);border:1px solid var(--border);color:#fff;font-size:13px;font-weight:600;padding:8px 14px;border-radius:10px;cursor:pointer;transition:.15s;display:inline-flex;align-items:center;gap:6px}
.btn:hover{background:var(--bright);border-color:rgba(255,255,255,.22)}
.btn.primary{background:var(--accent);border-color:var(--cyan)}
.btn.primary:hover{background:#2258ff}
.btn.gold{background:rgba(255,170,0,.16);border-color:var(--gold);color:#ffd36a}
.btn.danger{background:rgba(239,68,68,.18);border-color:var(--live);color:#ff9494}

.content{flex:1;overflow-y:auto;padding:20px 24px 36px}
.chips{display:flex;flex-wrap:wrap;gap:8px;margin-bottom:12px}
.chip{background:var(--surf);border:1px solid var(--border);color:var(--muted);font-size:12px;font-weight:600;padding:6px 13px;border-radius:99px;cursor:pointer;transition:.15s;white-space:nowrap}
.chip:hover{color:#fff;border-color:rgba(255,255,255,.25)}
.chip.active{background:var(--accent);border-color:var(--cyan);color:#fff}
.vod-toolbar{display:flex;align-items:center;gap:10px;flex-wrap:wrap;margin-bottom:12px}
.az-bar{display:flex;flex-wrap:wrap;gap:4px;margin-bottom:12px}
.az-btn{background:var(--surf);border:1px solid var(--border);color:var(--muted);font-size:11px;font-weight:700;padding:4px 8px;border-radius:7px;cursor:pointer;transition:.12s;min-width:28px;text-align:center}
.az-btn:hover{color:#fff;border-color:rgba(255,255,255,.28)}
.az-btn.active{background:var(--accent);border-color:var(--cyan);color:#fff}
.cat-label{font-size:11px;font-weight:700;text-transform:uppercase;letter-spacing:.7px;color:var(--muted);margin:6px 0 6px}
.load-more-wrap{display:flex;flex-direction:column;align-items:center;gap:8px;padding:24px 12px 10px}

.section-head{display:flex;align-items:center;justify-content:space-between;margin:18px 0 12px}
.section-head h2{font-size:16px;font-weight:700}
.section-head span{font-size:12px;color:var(--muted)}

.grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(160px,1fr));gap:14px}
.grid-live{display:grid;grid-template-columns:repeat(auto-fill,minmax(210px,1fr));gap:12px}
.grid-sports{display:grid;grid-template-columns:repeat(auto-fill,minmax(310px,1fr));gap:14px}

.card{background:var(--elev);border:1px solid var(--border);border-radius:14px;overflow:hidden;cursor:pointer;transition:transform .16s,border-color .16s,box-shadow .16s;position:relative;display:flex;flex-direction:column}
.card:hover{transform:translateY(-3px);border-color:var(--cyan);box-shadow:0 8px 26px rgba(0,191,255,.15)}
.poster{aspect-ratio:2/3;width:100%;background:var(--surf);position:relative;overflow:hidden;display:flex;align-items:center;justify-content:center}
@supports not (aspect-ratio: 2/3){.poster{height:245px}.detail-poster{height:285px}}
.poster img{width:100%;height:100%;object-fit:cover;display:block}
.poster .fallback{font-size:13px;font-weight:700;color:var(--muted);padding:12px;text-align:center}
.card-body{padding:10px 11px;display:flex;flex-direction:column;gap:4px}
.card-title{font-size:13px;font-weight:700;color:#fff;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden}
.card-meta{font-size:11px;color:var(--muted);display:flex;align-items:center;gap:6px}
.pill{font-size:10px;font-weight:800;padding:2px 7px;border-radius:6px;letter-spacing:.4px;display:inline-flex;align-items:center;gap:4px}
.pill.live{background:var(--live);color:#fff}
.pill.upcoming{background:rgba(22,75,255,.28);border:1px solid rgba(0,191,255,.4);color:#93dcff}
.pill.ended{background:rgba(255,255,255,.08);color:var(--muted)}
.pill.gold{background:rgba(255,170,0,.2);color:#ffd36a}

.live-card{background:var(--elev);border:1px solid var(--border);border-radius:14px;padding:12px;display:flex;align-items:center;gap:12px;cursor:pointer;transition:.15s}
.live-card:hover{border-color:var(--cyan);background:var(--surf)}
.live-logo{width:54px;height:40px;border-radius:9px;background:#080a12;border:1px solid var(--border);display:flex;align-items:center;justify-content:center;overflow:hidden;flex-shrink:0}
.live-logo img{max-width:46px;max-height:34px;object-fit:contain}
.live-info{min-width:0;flex:1}
.live-name{font-size:13px;font-weight:700;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.live-sub{font-size:11px;color:var(--muted);margin-top:2px}
.fav-star{background:transparent;border:none;color:var(--muted);font-size:16px;cursor:pointer;padding:4px}
.fav-star.on{color:var(--gold)}

.sport-card{background:linear-gradient(145deg,rgba(17,21,36,.95),rgba(11,13,22,.98));border:1px solid var(--border);border-radius:16px;padding:14px 16px;cursor:pointer;transition:.16s;display:flex;flex-direction:column;gap:10px}
.sport-card:hover{border-color:var(--cyan);transform:translateY(-2px);box-shadow:0 8px 24px rgba(22,75,255,.18)}
.sport-card.is-live{border-color:rgba(239,68,68,.45)}
.sport-top{display:flex;align-items:center;justify-content:space-between;gap:8px;font-size:11px;color:var(--muted)}
.sport-teams{display:grid;grid-template-columns:1fr auto 1fr;align-items:center;gap:10px;text-align:center}
.team{display:flex;flex-direction:column;align-items:center;gap:6px;min-width:0}
.team img{width:38px;height:38px;object-fit:contain;border-radius:8px;background:rgba(255,255,255,.04);padding:3px}
.team span{font-size:13px;font-weight:700;color:#fff;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden}
.vs{font-size:12px;font-weight:900;color:var(--cyan);background:rgba(0,191,255,.1);padding:4px 8px;border-radius:8px}
.dot{width:7px;height:7px;border-radius:50%;background:#fff;display:inline-block;animation:pulse 1.2s infinite}
@keyframes pulse{0%,100%{opacity:1}50%{opacity:.25}}

.hero{background:linear-gradient(120deg,rgba(22,75,255,.26),rgba(11,13,22,.96) 55%),#0B0D16;border:1px solid rgba(0,191,255,.25);border-radius:18px;padding:24px 26px;display:flex;align-items:center;justify-content:space-between;gap:20px;margin-bottom:20px}
.hero h2{font-size:24px;font-weight:900;margin-bottom:6px}
.hero p{font-size:13px;color:var(--muted);max-width:600px;line-height:1.5}
.hero-actions{display:flex;gap:10px;margin-top:14px;flex-wrap:wrap}

.empty{padding:48px 20px;text-align:center;color:var(--muted);font-size:14px}
.loader{display:inline-block;width:18px;height:18px;border:2.5px solid rgba(255,255,255,.2);border-top-color:var(--cyan);border-radius:50%;animation:spin .7s linear infinite}
@keyframes spin{to{transform:rotate(360deg)}}

/* Modal / Detail */
.modal-bg{position:fixed;inset:0;background:rgba(0,0,0,.78);backdrop-filter:blur(8px);display:none;align-items:center;justify-content:center;z-index:50;padding:24px}
.modal-bg.open{display:flex}
.modal{background:var(--elev);border:1px solid rgba(0,191,255,.32);border-radius:20px;width:min(860px,96vw);max-height:88vh;display:flex;flex-direction:column;overflow:hidden;box-shadow:0 24px 70px rgba(0,0,0,.85)}
.modal-head{padding:16px 20px;border-bottom:1px solid var(--border);display:flex;align-items:center;justify-content:space-between;gap:12px}
.modal-body{padding:20px;overflow-y:auto;display:flex;flex-direction:column;gap:16px}
.detail-grid{display:grid;grid-template-columns:190px 1fr;gap:20px}
.detail-poster{width:190px;aspect-ratio:2/3;border-radius:14px;overflow:hidden;background:var(--surf);border:1px solid var(--border)}
.detail-poster img{width:100%;height:100%;object-fit:cover}
.ep-list{display:grid;grid-template-columns:repeat(auto-fill,minmax(220px,1fr));gap:10px}
.ep-btn{background:var(--surf);border:1px solid var(--border);color:#fff;padding:10px 12px;border-radius:11px;text-align:left;cursor:pointer;font-size:13px;font-weight:600;transition:.15s}
.ep-btn:hover{border-color:var(--cyan);background:var(--bright)}

/* Fullscreen Cinema Player Overlay */
.player-wrap{position:fixed;inset:0;background:#000;z-index:100;display:none;flex-direction:column}
.player-wrap.open{display:flex}
.player-bar{display:flex;align-items:center;justify-content:space-between;gap:12px;padding:12px 18px;background:linear-gradient(to bottom,rgba(0,0,0,.92),rgba(0,0,0,.35));position:absolute;top:0;left:0;right:0;z-index:10;transition:opacity .25s}
.player-stage{flex:1;position:relative;display:flex;align-items:center;justify-content:center;background:#000;overflow:hidden}
.player-stage video{width:100%;height:100%;background:#000;outline:none}
.player-status{position:absolute;bottom:68px;left:50%;transform:translateX(-50%);background:rgba(11,13,22,.92);border:1px solid rgba(0,191,255,.4);padding:8px 16px;border-radius:99px;font-size:12px;color:#fff;display:none;align-items:center;gap:8px;z-index:12}
.player-status.show{display:flex}
.toast{position:fixed;bottom:22px;right:24px;background:var(--elev);border:1px solid var(--cyan);color:#fff;padding:10px 16px;border-radius:12px;font-size:13px;font-weight:600;z-index:200;display:none;box-shadow:0 10px 30px rgba(0,0,0,.6)}
.toast.show{display:block}
</style>
</head>
<body>
<div class="app">
  <aside class="sidebar">
    <div class="brand">
      <span class="brand-x">XUPER</span>
      <span class="brand-tv">TV</span>
    </div>
    <nav class="nav" id="nav">
      <button data-tab="home" class="active">🏠 Inicio</button>
      <button data-tab="sports">⚽ Partidos <span class="badge" id="liveSportsBadge" style="display:none">0</span></button>
      <button data-tab="live">📺 TV en vivo</button>
      <button data-tab="movie">🎬 Películas</button>
      <button data-tab="series">🎞️ Series</button>
      <button data-tab="favorites">⭐ Mi lista</button>
      <button data-tab="search">🔎 Buscar</button>
    </nav>
    <div class="side-foot">
      <button class="ping-btn" id="pingBtn">📡 Probar servidor XUPER TV</button>
      <div id="verLabel">XUPER TV macOS · Nativo Rust</div>
    </div>
  </aside>

  <main class="main">
    <header class="topbar">
      <h1 id="pageTitle">Inicio</h1>
      <div class="search-box">
        <span>🔍</span>
        <input id="globalSearch" type="text" placeholder="Buscar canales, películas o series…"/>
      </div>
    </header>
    <section class="content" id="content">
      <div class="empty"><span class="loader"></span><div style="margin-top:10px">Cargando XUPER TV…</div></div>
    </section>
  </main>
</div>

<!-- Detail / Signals Modal -->
<div class="modal-bg" id="modalBg">
  <div class="modal">
    <div class="modal-head">
      <h2 id="modalTitle" style="font-size:17px;font-weight:800">Detalle</h2>
      <button class="btn" id="modalClose">✕ Cerrar</button>
    </div>
    <div class="modal-body" id="modalBody"></div>
  </div>
</div>

<!-- Cinema Player Overlay -->
<div class="player-wrap" id="playerWrap">
  <div class="player-bar" id="playerBar">
    <div style="display:flex;align-items:center;gap:10px;min-width:0">
      <button class="btn" id="playerBack">← Volver</button>
      <div style="min-width:0">
        <div id="playerTitle" style="font-size:15px;font-weight:800;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">Reproduciendo</div>
        <div id="playerSub" style="font-size:11px;color:var(--muted)">XUPER TV</div>
      </div>
    </div>
    <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap" id="playerActions">
      <button class="btn" id="btnNextServer" style="display:none">🔄 Otro servidor</button>
      <button class="btn" id="btnPickSignal" style="display:none">📡 Señales</button>
      <button class="btn" id="btnExternal">🖥️ IINA / VLC</button>
      <button class="btn primary" id="btnFullscreen">⛶ Pantalla completa</button>
    </div>
  </div>
  <div class="player-stage">
    <video id="videoEl" controls autoplay playsinline></video>
    <div class="player-status" id="playerStatus"><span class="loader"></span><span id="playerStatusText">Conectando…</span></div>
  </div>
</div>

<div class="toast" id="toast"></div>

<script>
const S = {
  tab: 'home',
  live: { categories: [], items: [], cat: '', q: '', viewLimit: 240 },
  movie: { categories: [], genres: [], items: [], cat: '', catName: '', genre: '', letter: '', q: '', loaded: false, cursor: 0, portalTotal: 0, hasMore: true, loadingMore: false, showCollections: false, letterItems: [], letterCursor: 0, letterTotal: 0, letterHasMore: false },
  series: { categories: [], genres: [], items: [], cat: '', catName: '', genre: '', letter: '', q: '', loaded: false, cursor: 0, portalTotal: 0, hasMore: true, loadingMore: false, showCollections: false, letterItems: [], letterCursor: 0, letterTotal: 0, letterHasMore: false },
  sports: { events: [], eventCategories: [], sportsChannels: [], cat: 'ALL', sub: 'events', loaded: false, activeGroup: null, groupChannels: [] },
  favorites: [],
  history: [],
  searchQuery: '',
  searchFilter: '',
  searchPage: 1,
  searchLoadingMore: false,
  searchRes: null,
  player: { ctx: null, url: '', hls: null, shaka: null, signals: [], signalIdx: 0, rotate: 0 }
};

const $ = id => document.getElementById(id);
function esc(s){return String(s||'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));}
function toast(msg){const t=$('toast');t.textContent=msg;t.classList.add('show');clearTimeout(t._tm);t._tm=setTimeout(()=>t.classList.remove('show'),3200);}

async function api(path, opts){
  const r = await fetch(path, opts);
  const j = await r.json();
  if(!j.ok) throw new Error(j.error || 'Error de conexión');
  return j.data;
}

function isFav(kind, id){return S.favorites.some(x=>x.kind===kind && x.id===id);}

async function toggleFav(item, ev){
  if(ev) ev.stopPropagation();
  try{
    const res = await api('/api/state/favorite', {method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(item)});
    S.favorites = res.favorites || [];
    toast(res.favorite ? 'Añadido a Mi lista' : 'Quitado de Mi lista');
    render();
  }catch(e){toast(e.message);}
}

async function recordHist(item){
  try{
    const res = await api('/api/state/history', {method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({...item, updated: Date.now()})});
    S.history = res.history || [];
  }catch(_){}
}

/* ==================== NAVIGATION ==================== */
$('nav').addEventListener('click', e => {
  const b = e.target.closest('button[data-tab]');
  if(!b) return;
  switchTab(b.dataset.tab);
});

function switchTab(tab){
  S.tab = tab;
  document.querySelectorAll('#nav button').forEach(b=>b.classList.toggle('active', b.dataset.tab===tab));
  const titles = {home:'Inicio',sports:'Partidos en vivo',live:'TV en vivo',movie:'Películas',series:'Series',favorites:'Mi lista',search:'Buscar'};
  $('pageTitle').textContent = titles[tab] || 'XUPER TV';
  if(tab==='sports' && !S.sports.loaded) loadSports(false);
  if(tab==='movie' && !S.movie.loaded) loadVod('movie');
  if(tab==='series' && !S.series.loaded) loadVod('series');
  render();
}

$('globalSearch').addEventListener('keydown', e => {
  if(e.key==='Enter'){
    const q = e.target.value.trim();
    if(!q) return;
    S.searchQuery = q;
    S.tab = 'search';
    document.querySelectorAll('#nav button').forEach(b=>b.classList.toggle('active', b.dataset.tab==='search'));
    $('pageTitle').textContent = `Buscar: "${q}"`;
    runSearch(q);
  }
});

$('pingBtn').addEventListener('click', async () => {
  $('pingBtn').textContent = '⏳ Probando portal…';
  try{
    const r = await api('/api/ping');
    $('pingBtn').textContent = `✅ Portal activo · ${r.ms} ms`;
  }catch(e){
    $('pingBtn').textContent = '⚠️ Sin conexión al portal';
    toast(e.message);
  }
});

/* ==================== DATA LOADERS ==================== */
async function boot(){
  try{
    const data = await api('/api/bootstrap');
    S.live.categories = data.live.categories || [];
    S.live.items = data.live.items || [];
    S.favorites = data.favorites || [];
    S.history = data.history || [];
    $('verLabel').textContent = `XUPER TV v${data.version} · Rust macOS`;
    render();
    // Preload sports badge + movies in background
    loadSports(false, true);
    loadVod('movie', true);
    loadVod('series', true);
  }catch(e){
    $('content').innerHTML = `<div class="empty">Error al iniciar: ${esc(e.message)}</div>`;
  }
}

async function loadVod(kind, silent=false, force=false){
  if(!silent && S.tab===kind) $('content').innerHTML = `<div class="empty"><span class="loader"></span><div style="margin-top:10px">Cargando catálogo completo de ${kind==='movie'?'películas':'series'} desde XUPER TV…</div></div>`;
  try{
    const data = await api(`/api/catalog?kind=${kind}${force?'&force=1':''}`);
    const st = S[kind];
    st.categories = data.categories || [];
    st.genres = data.genres || [];
    st.items = data.items || [];
    st.cursor = data.nextCursor || 5;
    st.portalTotal = data.portalTotal || st.items.length;
    st.hasMore = data.hasMore !== false;
    st.loaded = true;
    if(S.tab===kind || S.tab==='home') render();
  }catch(e){
    if(!silent) toast(e.message);
  }
}

function mergeVodItems(targetArr, incoming, extraCat){
  const byId = new Map(targetArr.map((x,i)=>[x.id, i]));
  let added = 0;
  for(const it of incoming){
    const idx = byId.get(it.id);
    if(idx === undefined){
      if(extraCat){
        const cur = it.categories || '';
        it.categories = cur.includes(`|${extraCat}|`) ? cur : (cur ? `${cur}${extraCat}|` : `|${extraCat}|`);
      }
      byId.set(it.id, targetArr.length);
      targetArr.push(it);
      added++;
    } else if(extraCat){
      const cur = targetArr[idx].categories || '';
      if(!cur.includes(`|${extraCat}|`)){
        targetArr[idx].categories = cur ? `${cur}${extraCat}|` : `|${extraCat}|`;
      }
    }
  }
  return added;
}

async function loadMoreVod(kind){
  const st = S[kind];
  if(st.loadingMore) return;
  st.loadingMore = true;
  if(S.tab===kind) updateLoadMoreBtn(kind);
  try{
    if(st.letter){
      const url = `/api/catalog/page?kind=${kind}&cursor=${st.letterCursor}&letter=${encodeURIComponent(st.letter)}&genre=${encodeURIComponent(st.genre)}`;
      const res = await api(url);
      mergeVodItems(st.letterItems, res.items || [], '');
      st.letterCursor = (res.nextCursor != null) ? res.nextCursor : (st.letterCursor + 1);
      st.letterTotal = Math.max(st.letterTotal, res.portalTotal || st.letterItems.length);
      st.letterHasMore = !!res.hasMore;
    } else if(st.cat){
      st._catPage = (st._catPage || 1) + 1;
      const res = await api(`/api/category?kind=${kind}&id=${encodeURIComponent(st.cat)}&name=${encodeURIComponent(st.catName||'')}&page=${st._catPage}`);
      const added = mergeVodItems(st.items, res.items || [], st.cat);
      st._catHasMore = !!res.hasMore && (added > 0 || (res.items||[]).length > 0);
    } else {
      const url = `/api/catalog/page?kind=${kind}&cursor=${st.cursor}&genre=${encodeURIComponent(st.genre)}`;
      const res = await api(url);
      mergeVodItems(st.items, res.items || [], '');
      st.cursor = (res.nextCursor != null) ? res.nextCursor : (st.cursor + 3);
      if(res.portalTotal) st.portalTotal = Math.max(st.portalTotal, res.portalTotal);
      st.hasMore = !!res.hasMore;
    }
  }catch(e){
    toast(e.message);
  }finally{
    st.loadingMore = false;
    if(S.tab===kind) render();
  }
}

function updateLoadMoreBtn(kind){
  const btn = $('vodLoadMoreBtn');
  if(!btn) return;
  const st = S[kind];
  btn.disabled = st.loadingMore;
  btn.innerHTML = st.loadingMore ? '<span class="loader"></span> Cargando más títulos de XUPER…' : '⬇ Cargar más títulos';
}

async function refreshLive(){
  toast('Actualizando canales en vivo…');
  try{
    const data = await api('/api/catalog?kind=live&force=1');
    S.live.categories = data.categories || [];
    S.live.items = data.items || [];
    toast(`Catálogo actualizado (${S.live.items.length} canales)`);
    render();
  }catch(e){toast(e.message);}
}

async function loadSports(force=false, silent=false){
  if(!silent && S.tab==='sports') $('content').innerHTML = `<div class="empty"><span class="loader"></span><div style="margin-top:10px">Cargando partidos en tiempo real…</div></div>`;
  try{
    const data = await api(`/api/sports/catalog?force=${force?1:0}`);
    S.sports.events = data.events || [];
    S.sports.eventCategories = data.eventCategories || [];
    S.sports.sportsChannels = data.sportsChannels || [];
    S.sports.loaded = true;
    updateLiveSportsBadge();
    if(S.tab==='sports' || S.tab==='home') render();
  }catch(e){
    if(!silent) toast(e.message);
  }
}

function updateLiveSportsBadge(){
  const now = Date.now();
  const liveCount = S.sports.events.filter(e=>computeEventStatus(e,now)==='live').length;
  const b = $('liveSportsBadge');
  b.textContent = liveCount;
  b.style.display = liveCount > 0 ? 'inline-block' : 'none';
}

function computeEventStatus(ev, now){
  const s = ev.startMs || 0, e = ev.endMs || 0;
  if(e > 0 && now >= e) return 'ended';
  if(s > 0 && now < s) return 'upcoming';
  if(s > 0){
    const eff = e > s ? e : s + 2*3600000;
    return now < eff ? 'live' : 'ended';
  }
  return ev.status || 'upcoming';
}

function formatTimer(ev, now){
  const st = computeEventStatus(ev, now);
  const s = ev.startMs || 0;
  if(st === 'live' && s > 0){
    const elapsed = Math.max(0, Math.floor((now - s)/1000));
    const h = Math.floor(elapsed/3600), m = Math.floor((elapsed%3600)/60), sec = elapsed%60;
    const pad = n => String(n).padStart(2,'0');
    return h > 0 ? `${h}:${pad(m)}:${pad(sec)}` : `${pad(m)}:${pad(sec)}`;
  }
  if(st === 'upcoming' && s > 0){
    const diff = Math.max(0, Math.floor((s - now)/1000));
    const d = Math.floor(diff/86400), h = Math.floor((diff%86400)/3600), m = Math.floor((diff%3600)/60), sec = diff%60;
    const pad = n => String(n).padStart(2,'0');
    if(d > 0) return `En ${d}d ${h}h`;
    return `En ${pad(h)}:${pad(m)}:${pad(sec)}`;
  }
  return st === 'ended' ? 'Finalizado' : (ev.time || '');
}

// 1-second live clock for Partidos timers
setInterval(()=>{
  if(S.tab==='sports' || S.tab==='home'){
    const now = Date.now();
    document.querySelectorAll('[data-ev-timer]').forEach(el=>{
      const id = el.getAttribute('data-ev-timer');
      const ev = S.sports.events.find(x=>x.id===id);
      if(ev) el.textContent = formatTimer(ev, now);
    });
    updateLiveSportsBadge();
  }
}, 1000);

async function runSearch(q, filter=''){
  S.searchQuery = q;
  S.searchFilter = filter;
  S.searchPage = 1;
  S.searchLoadingMore = false;
  $('content').innerHTML = `<div class="empty"><span class="loader"></span><div style="margin-top:10px">Buscando "${esc(q)}" en todo XUPER TV…</div></div>`;
  try{
    S.searchRes = await api(`/api/search?q=${encodeURIComponent(q)}&page=1&filter=${encodeURIComponent(filter)}`);
    render();
  }catch(e){
    $('content').innerHTML = `<div class="empty">Error en búsqueda: ${esc(e.message)}</div>`;
  }
}

async function loadMoreSearch(){
  if(S.searchLoadingMore || !S.searchRes || !S.searchRes.hasMore) return;
  S.searchLoadingMore = true;
  render();
  try{
    const nextPage = (S.searchPage || 1) + 1;
    const res = await api(`/api/search?q=${encodeURIComponent(S.searchQuery)}&page=${nextPage}&filter=${encodeURIComponent(S.searchFilter)}`);
    S.searchPage = nextPage;
    const existing = new Set((S.searchRes.items||[]).map(x=>x.id));
    for(const it of (res.items||[])){
      if(!existing.has(it.id)) S.searchRes.items.push(it);
    }
    S.searchRes.total = Math.max(S.searchRes.total || 0, res.total || 0);
    S.searchRes.hasMore = !!res.hasMore;
  }catch(e){
    toast(e.message);
  }finally{
    S.searchLoadingMore = false;
    render();
  }
}

/* ==================== RENDERING ==================== */
function render(){
  const el = $('content');
  if(S.tab==='home') renderHome(el);
  else if(S.tab==='sports') renderSports(el);
  else if(S.tab==='live') renderLive(el);
  else if(S.tab==='movie') renderVod(el, 'movie');
  else if(S.tab==='series') renderVod(el, 'series');
  else if(S.tab==='favorites') renderFavorites(el);
  else if(S.tab==='search') renderSearch(el);
}

function renderHome(el){
  const now = Date.now();
  const liveSports = S.sports.events.filter(e=>computeEventStatus(e,now)==='live').slice(0, 6);
  const topLive = S.live.items.slice(0, 8);
  const topMovies = S.movie.items.slice(0, 10);
  const topSeries = S.series.items.slice(0, 10);

  let html = `
  <div class="hero">
    <div>
      <h2>Bienvenido a XUPER TV para macOS</h2>
      <p>Cliente nativo ligero en Rust con TV en vivo (${S.live.items.length} canales), partidos en tiempo real, películas y series con reproducción directa.</p>
      <div class="hero-actions">
        <button class="btn primary" onclick="switchTab('sports')">⚽ Ver Partidos</button>
        <button class="btn" onclick="switchTab('live')">📺 TV en vivo</button>
        <button class="btn" onclick="switchTab('movie')">🎬 Películas</button>
        <button class="btn" onclick="switchTab('series')">🎞️ Series</button>
      </div>
    </div>
  </div>`;

  if(S.history.length){
    html += `<div class="section-head"><h2>Continuar viendo</h2><span>${S.history.length} recientes</span></div><div class="grid">`;
    html += S.history.slice(0,8).map(vodCard).join('') + `</div>`;
  }

  if(liveSports.length){
    html += `<div class="section-head"><h2>⚽ Partidos en vivo ahora</h2><button class="btn" onclick="switchTab('sports')">Ver todos →</button></div><div class="grid-sports">`;
    html += liveSports.map(ev => sportCard(ev, now)).join('') + `</div>`;
  }

  if(topLive.length){
    html += `<div class="section-head"><h2>📺 Canales destacados</h2><button class="btn" onclick="switchTab('live')">Ver los ${S.live.items.length} canales →</button></div><div class="grid-live">`;
    html += topLive.map(liveCard).join('') + `</div>`;
  }

  if(topMovies.length){
    html += `<div class="section-head"><h2>🎬 Películas</h2><button class="btn" onclick="switchTab('movie')">Explorar →</button></div><div class="grid">`;
    html += topMovies.map(vodCard).join('') + `</div>`;
  }

  if(topSeries.length){
    html += `<div class="section-head"><h2>🎞️ Series</h2><button class="btn" onclick="switchTab('series')">Explorar →</button></div><div class="grid">`;
    html += topSeries.map(vodCard).join('') + `</div>`;
  }

  el.innerHTML = html;
}

function sportCard(ev, now){
  const st = computeEventStatus(ev, now);
  const badge = st==='live'
    ? `<span class="pill live"><span class="dot"></span>EN VIVO</span>`
    : st==='upcoming'
    ? `<span class="pill upcoming">PRÓXIMO</span>`
    : `<span class="pill ended">FINALIZADO</span>`;
  const timer = formatTimer(ev, now);
  const hasTeams = ev.teamAName && ev.teamBName && ev.teamAName !== ev.teamBName;
  const body = hasTeams
    ? `<div class="sport-teams">
        <div class="team">${ev.teamAFlag?`<img src="${esc(ev.teamAFlag)}" onerror="this.style.display='none'"/>`:''}<span>${esc(ev.teamAName)}</span></div>
        <div class="vs">VS</div>
        <div class="team">${ev.teamBFlag?`<img src="${esc(ev.teamBFlag)}" onerror="this.style.display='none'"/>`:''}<span>${esc(ev.teamBName)}</span></div>
      </div>`
    : `<div style="display:flex;align-items:center;gap:12px">
        ${ev.eventLogo?`<img src="${esc(ev.eventLogo)}" style="width:42px;height:42px;object-fit:contain;border-radius:8px" onerror="this.style.display='none'"/>`:''}
        <div style="font-size:15px;font-weight:800">${esc(ev.title)}</div>
      </div>`;
  return `<div class="sport-card ${st==='live'?'is-live':''}" onclick='openSportsEvent(${JSON.stringify(ev).replace(/'/g,"&#39;")})'>
    <div class="sport-top">
      <span>${esc(ev.categoryLabel || ev.category)} · ${esc(ev.eventName || '')}</span>
      ${badge}
    </div>
    ${body}
    <div class="sport-top">
      <span data-ev-timer="${esc(ev.id)}" style="color:${st==='live'?'#ff8080':'var(--cyan)'};font-weight:700">${esc(timer)}</span>
      <span>${esc(ev.date||'')} ${esc(ev.time||'')}</span>
    </div>
  </div>`;
}

function renderSports(el){
  const now = Date.now();
  let html = `<div style="display:flex;align-items:center;justify-content:space-between;gap:12px;margin-bottom:14px;flex-wrap:wrap">
    <div class="chips" style="margin:0">
      <button class="chip ${S.sports.sub==='events'?'active':''}" onclick="S.sports.sub='events';render()">⚽ Eventos (${S.sports.events.length})</button>
      <button class="chip ${S.sports.sub==='channels'?'active':''}" onclick="S.sports.sub='channels';render()">📡 Canales deportivos (${S.sports.sportsChannels.length})</button>
    </div>
    <button class="btn" onclick="loadSports(true)">🔄 Actualizar ahora</button>
  </div>`;

  if(!S.sports.loaded){
    el.innerHTML = html + `<div class="empty"><span class="loader"></span><div style="margin-top:10px">Cargando partidos…</div></div>`;
    return;
  }

  if(S.sports.sub === 'events'){
    html += `<div class="chips">
      <button class="chip ${S.sports.cat==='ALL'?'active':''}" onclick="S.sports.cat='ALL';render()">Todos (${S.sports.events.length})</button>
      <button class="chip ${S.sports.cat==='LIVE'?'active':''}" onclick="S.sports.cat='LIVE';render()">🔴 En vivo</button>
      ${S.sports.eventCategories.map(c=>`<button class="chip ${S.sports.cat===c.key?'active':''}" onclick="S.sports.cat='${esc(c.key)}';render()">${esc(c.label)} (${c.count})</button>`).join('')}
    </div>`;
    let list = S.sports.events;
    if(S.sports.cat==='LIVE') list = list.filter(e=>computeEventStatus(e,now)==='live');
    else if(S.sports.cat!=='ALL') list = list.filter(e=>e.category===S.sports.cat);
    html += list.length
      ? `<div class="grid-sports">${list.map(ev=>sportCard(ev,now)).join('')}</div>`
      : `<div class="empty">No hay eventos en esta categoría ahora mismo.</div>`;
  } else {
    if(S.sports.activeGroup){
      html += `<div style="display:flex;align-items:center;gap:10px;margin-bottom:14px">
        <button class="btn" onclick="S.sports.activeGroup=null;S.sports.groupChannels=[];render()">← Grupos</button>
        <h2 style="font-size:16px">${esc(S.sports.activeGroup.name)}</h2>
      </div>`;
      html += S.sports.groupChannels.length
        ? `<div class="grid-live">${S.sports.groupChannels.map(ch=>`<div class="live-card" onclick='openSportsEvent(${JSON.stringify(ch).replace(/'/g,"&#39;")})'>
            <div class="live-logo">${ch.logo?`<img src="${esc(ch.logo)}" onerror="this.style.display='none'"/>`:'📺'}</div>
            <div class="live-info"><div class="live-name">${esc(ch.name)}</div><div class="live-sub">${esc(ch.group||'Deportes')}</div></div>
          </div>`).join('')}</div>`
        : `<div class="empty"><span class="loader"></span><div style="margin-top:8px">Cargando canales…</div></div>`;
    } else {
      html += `<div class="grid-live">${S.sports.sportsChannels.map(g=>`<div class="live-card" onclick='openSportsGroup(${JSON.stringify(g).replace(/'/g,"&#39;")})'>
        <div class="live-logo">${g.logo?`<img src="${esc(g.logo)}" onerror="this.style.display='none'"/>`:'⚽'}</div>
        <div class="live-info"><div class="live-name">${esc(g.name)}</div><div class="live-sub">Grupo deportivo</div></div>
      </div>`).join('')}</div>`;
    }
  }
  el.innerHTML = html;
}

async function openSportsGroup(group){
  S.sports.activeGroup = group;
  S.sports.groupChannels = [];
  render();
  try{
    const res = await api('/api/sports/channels',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(group)});
    S.sports.groupChannels = res.channels || [];
    render();
  }catch(e){toast(e.message);}
}

async function openSportsEvent(item){
  openModal(item.title || item.name || 'Señales del partido', `<div class="empty"><span class="loader"></span><div style="margin-top:10px">Buscando señales disponibles…</div></div>`);
  try{
    const res = await api('/api/sports/streams',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(item)});
    const streams = res.streams || [];
    if(!streams.length) throw new Error('Aún no hay señales activas.');
    if(streams.length === 1){
      closeModal();
      playSportsSignal(item, streams, 0);
      return;
    }
    $('modalBody').innerHTML = `<div style="font-size:13px;color:var(--muted)">Elige una señal para reproducir (si una falla, se probará automáticamente la siguiente):</div>
      <div class="ep-list">${streams.map((st,idx)=>`<button class="ep-btn" onclick='playSportsFromModal(${idx})'>📡 ${esc(st.name)}</button>`).join('')}</div>`;
    window._modalSports = { item, streams };
  }catch(e){
    $('modalBody').innerHTML = `<div class="empty">${esc(e.message)}</div>`;
  }
}

window.playSportsFromModal = (idx) => {
  const ctx = window._modalSports;
  closeModal();
  if(ctx) playSportsSignal(ctx.item, ctx.streams, idx);
};

function liveCard(ch){
  const fav = isFav('live', ch.id);
  const jsonStr = JSON.stringify(ch).replace(/'/g,"&#39;");
  return `<div class="live-card" onclick='playXuperItem(${jsonStr})'>
    <div class="live-logo">${ch.poster?`<img src="${esc(ch.poster)}" loading="lazy" onerror="this.style.display='none'"/>`:'📺'}</div>
    <div class="live-info">
      <div class="live-name">${esc(ch.name)}</div>
      <div class="live-sub">TV en vivo · HD</div>
    </div>
    <button class="fav-star ${fav?'on':''}" title="Mi lista" onclick='toggleFav(${jsonStr}, event)'>${fav?'★':'☆'}</button>
  </div>`;
}

function renderLive(el){
  const lf = $('liveFilter');
  const q = ((lf ? lf.value : '') || S.live.q || '').trim().toLowerCase();
  let list = S.live.items;
  if(S.live.cat) list = list.filter(x=>x.category===S.live.cat);
  if(q) list = list.filter(x=>(x.name||'').toLowerCase().includes(q));
  const limit = S.live.viewLimit || 240;
  const shown = list.slice(0, limit);

  el.innerHTML = `<div style="display:flex;gap:10px;align-items:center;margin-bottom:14px;flex-wrap:wrap">
    <div class="search-box" style="margin:0;width:300px">
      <span>🔎</span>
      <input id="liveFilter" value="${esc(S.live.q||'')}" placeholder="Filtrar ${S.live.items.length} canales en vivo…"/>
    </div>
    <button class="btn" onclick="refreshLive()">🔄 Actualizar desde portal</button>
    <span style="font-size:12px;color:var(--muted);margin-left:auto">Mostrando ${shown.length} de ${list.length} canales</span>
  </div>
  ${S.live.categories.length > 1 ? `<div class="chips">
    <button class="chip ${!S.live.cat?'active':''}" onclick="S.live.cat='';S.live.viewLimit=240;render()">Todos</button>
    ${S.live.categories.slice(0,25).map(c=>`<button class="chip ${S.live.cat===c.category_id?'active':''}" onclick="S.live.cat='${esc(c.category_id)}';S.live.viewLimit=240;render()">${esc(c.category_name)}</button>`).join('')}
  </div>`:''}
  <div class="grid-live">${shown.map(liveCard).join('')}</div>
  ${list.length > shown.length ? `<div class="load-more-wrap"><button class="btn primary" onclick="S.live.viewLimit+=240;render()">⬇ Mostrar más canales (${list.length - shown.length} restantes)</button></div>` : ''}`;

  const inp = $('liveFilter');
  if(inp){
    inp.focus();
    inp.setSelectionRange(inp.value.length, inp.value.length);
    inp.oninput = () => { S.live.q = inp.value; S.live.viewLimit = 240; render(); };
  }
}

function vodCard(item){
  const jsonStr = JSON.stringify(item).replace(/'/g,"&#39;");
  return `<div class="card" onclick='openVodDetail(${jsonStr})'>
    <div class="poster">
      ${item.poster?`<img src="${esc(item.poster)}" loading="lazy" onerror="this.style.display='none'"/>`:`<div class="fallback">${esc(item.name)}</div>`}
    </div>
    <div class="card-body">
      <div class="card-title">${esc(item.name)}</div>
      <div class="card-meta">
        <span>${item.kind==='series'?'Serie':'Película'}</span>
        ${item.year?`<span>· ${esc(item.year)}</span>`:''}
        ${item.rating && item.rating!=='0'?`<span class="pill gold">★ ${esc(item.rating)}</span>`:''}
      </div>
    </div>
  </div>`;
}

function vodItemMatchesGenre(item, genre){
  if(!genre) return true;
  const t = (item.tags || '').toLowerCase();
  const g = genre.toLowerCase();
  if(t.includes(g)) return true;
  if(g === 'science fiction' && (t.includes('sci') || t.includes('ficc'))) return true;
  return false;
}

function renderVod(el, kind){
  const st = S[kind];
  const labelPlural = kind === 'series' ? 'series' : 'películas';
  if(!st.loaded){
    el.innerHTML = `<div class="empty"><span class="loader"></span><div style="margin-top:10px">Cargando catálogo completo de ${labelPlural}…</div></div>`;
    return;
  }

  let list = st.letter ? st.letterItems : st.items;
  if(!st.letter && st.cat){
    const tag = `|${st.cat}|`;
    list = list.filter(x => x.category===st.cat || (x.categories||'').includes(tag));
  }
  if(st.genre){
    list = list.filter(x => vodItemMatchesGenre(x, st.genre));
  }
  const q = (st.q || '').trim().toLowerCase();
  if(q){
    list = list.filter(x => (x.name||'').toLowerCase().includes(q) || (x.tags||'').toLowerCase().includes(q) || (x.year||'').includes(q));
  }

  const canLoadMore = st.letter
    ? st.letterHasMore
    : st.cat
    ? (st._catHasMore !== false)
    : st.hasMore;
  const totalHint = st.letter
    ? (st.letterTotal || list.length)
    : Math.max(st.portalTotal || 0, st.items.length);

  const letters = ['','A','B','C','D','E','F','G','H','I','J','K','L','M','N','O','P','Q','R','S','T','U','V','W','X','Y','Z','#'];
  const hasFilters = !!(st.cat || st.genre || st.letter || st.q);

  el.innerHTML = `
  <div class="vod-toolbar">
    <div class="search-box" style="margin:0;width:330px">
      <span>🔎</span>
      <input id="vodQuickFilter" value="${esc(st.q||'')}" placeholder="Filtrar ${labelPlural} o pulsa Enter para buscar en todo XUPER…"/>
    </div>
    <button class="btn" onclick="S['${kind}'].showCollections=!S['${kind}'].showCollections;render()">${st.showCollections?'▲ Ocultar colecciones':'📂 Colecciones XUPER ('+st.categories.length+')'}</button>
    ${hasFilters ? `<button class="btn" onclick="resetVodFilters('${kind}')">✕ Limpiar filtros</button>` : ''}
    <span style="font-size:12px;color:var(--muted);margin-left:auto">
      <b>${list.length.toLocaleString()}</b> mostradas · <b style="color:var(--cyan)">${totalHint.toLocaleString()}+</b> ${labelPlural} en XUPER TV
    </span>
  </div>

  <div class="az-bar">
    ${letters.map(l => {
      const val = l.toLowerCase();
      const active = (st.letter || '') === val;
      return `<button class="az-btn ${active?'active':''}" onclick="selectVodLetter('${kind}','${val}')">${l || 'Todas'}</button>`;
    }).join('')}
  </div>

  <div class="chips">
    <button class="chip ${!st.genre && !st.cat?'active':''}" onclick="selectVodGenre('${kind}','')">🎬 Todos los géneros</button>
    ${(st.genres||[]).map(g=>`<button class="chip ${st.genre===g.id?'active':''}" onclick="selectVodGenre('${kind}','${esc(g.id)}')">${esc(g.label)}</button>`).join('')}
  </div>

  ${st.showCollections ? `<div class="cat-label">Colecciones y plataformas de XUPER TV</div>
  <div class="chips">
    <button class="chip ${!st.cat?'active':''}" onclick="S['${kind}'].cat='';S['${kind}'].catName='';render()">Todas</button>
    ${st.categories.map(c=>`<button class="chip ${st.cat===c.category_id?'active':''}" onclick="selectVodCat('${kind}','${esc(c.category_id)}','${esc(c.category_name)}')">${esc(c.category_name)}</button>`).join('')}
  </div>` : ''}

  ${list.length
    ? `<div class="grid">${list.map(vodCard).join('')}</div>`
    : st.loadingMore
      ? `<div class="empty"><span class="loader"></span><div style="margin-top:10px">Cargando ${labelPlural} desde XUPER TV…</div></div>`
      : `<div class="empty">No hay títulos cargados con este filtro todavía.${canLoadMore ? ' Pulsa «Cargar más» o presiona Enter arriba para buscar directamente en toda la base de XUPER TV.' : ''}</div>`}

  <div class="load-more-wrap">
    ${canLoadMore
      ? `<button class="btn primary" id="vodLoadMoreBtn" onclick="loadMoreVod('${kind}')" ${st.loadingMore?'disabled':''}>
          ${st.loadingMore ? '<span class="loader"></span> Cargando más títulos de XUPER…' : `⬇ Cargar más ${labelPlural} desde XUPER TV`}
        </button>
        <span style="font-size:11px;color:var(--muted)">Desplázate hasta abajo para cargar automáticamente más páginas del catálogo completo</span>`
      : `<span style="font-size:12px;color:var(--muted)">Has llegado al final de esta selección (${list.length.toLocaleString()} títulos).</span>`}
  </div>`;

  const inp = $('vodQuickFilter');
  if(inp){
    inp.oninput = () => { st.q = inp.value; renderVodGridOnly(kind); };
    inp.onkeydown = e => {
      if(e.key === 'Enter'){
        const val = inp.value.trim();
        if(!val) return;
        S.tab = 'search';
        document.querySelectorAll('#nav button').forEach(b=>b.classList.toggle('active', b.dataset.tab==='search'));
        $('pageTitle').textContent = `Buscar ${labelPlural}: "${val}"`;
        runSearch(val, kind);
      }
    };
  }
}

function renderVodGridOnly(kind){
  const st = S[kind];
  const grid = document.querySelector('#content .grid');
  if(!grid){ render(); return; }
  let list = st.letter ? st.letterItems : st.items;
  if(!st.letter && st.cat){
    const tag = `|${st.cat}|`;
    list = list.filter(x => x.category===st.cat || (x.categories||'').includes(tag));
  }
  if(st.genre){
    list = list.filter(x => vodItemMatchesGenre(x, st.genre));
  }
  const q = (st.q || '').trim().toLowerCase();
  if(q){
    list = list.filter(x => (x.name||'').toLowerCase().includes(q) || (x.tags||'').toLowerCase().includes(q) || (x.year||'').includes(q));
  }
  grid.innerHTML = list.map(vodCard).join('');
}

function resetVodFilters(kind){
  const st = S[kind];
  st.cat = ''; st.catName = ''; st.genre = ''; st.letter = ''; st.q = '';
  st.letterItems = []; st.letterCursor = 0; st.letterHasMore = false;
  render();
}

async function selectVodLetter(kind, letter){
  const st = S[kind];
  st.letter = letter;
  st.cat = '';
  st.catName = '';
  st.letterItems = [];
  st.letterCursor = 0;
  st.letterTotal = 0;
  st.letterHasMore = !!letter;
  if(!letter){
    render();
    return;
  }
  st.loadingMore = true;
  render();
  try{
    const res = await api(`/api/catalog/page?kind=${kind}&cursor=0&letter=${encodeURIComponent(letter)}&genre=${encodeURIComponent(st.genre)}`);
    st.letterItems = res.items || [];
    st.letterCursor = (res.nextCursor != null) ? res.nextCursor : 1;
    st.letterTotal = res.portalTotal || st.letterItems.length;
    st.letterHasMore = !!res.hasMore;
  }catch(e){
    toast(e.message);
  }finally{
    st.loadingMore = false;
    if(S.tab===kind) render();
  }
}

async function selectVodGenre(kind, genre){
  const st = S[kind];
  st.genre = genre;
  st.cat = '';
  st.catName = '';
  if(st.letter){
    await selectVodLetter(kind, st.letter);
    return;
  }
  render();
  if(genre){
    const currentCount = st.items.filter(x => vodItemMatchesGenre(x, genre)).length;
    if(currentCount < 48 && st.hasMore && !st.loadingMore){
      await loadMoreVod(kind);
    }
  }
}

async function selectVodCat(kind, id, name){
  const st = S[kind];
  st.cat = id;
  st.catName = name;
  st.genre = '';
  st.letter = '';
  st._catPage = 1;
  st._catHasMore = true;
  render();
  try{
    const res = await api(`/api/category?kind=${kind}&id=${encodeURIComponent(id)}&name=${encodeURIComponent(name)}&page=1`);
    mergeVodItems(st.items, res.items || [], id);
    st._catHasMore = !!res.hasMore;
    if(S.tab===kind) render();
  }catch(_){}
}

// Infinite scroll: automatically fetch next XUPER catalog page near bottom
$('content').addEventListener('scroll', () => {
  if(S.tab !== 'movie' && S.tab !== 'series') return;
  const el = $('content');
  if(el.scrollTop + el.clientHeight >= el.scrollHeight - 480){
    const st = S[S.tab];
    if(!st.loaded || st.loadingMore || st.q) return;
    const canMore = st.letter ? st.letterHasMore : st.cat ? (st._catHasMore !== false) : st.hasMore;
    if(canMore) loadMoreVod(S.tab);
  }
});

function renderFavorites(el){
  let html = '';
  if(S.favorites.length){
    const liveF = S.favorites.filter(x=>x.kind==='live');
    const vodF = S.favorites.filter(x=>x.kind!=='live');
    if(liveF.length){
      html += `<div class="section-head"><h2>Canales favoritos</h2><span>${liveF.length}</span></div><div class="grid-live">${liveF.map(liveCard).join('')}</div>`;
    }
    if(vodF.length){
      html += `<div class="section-head"><h2>Películas y series guardadas</h2><span>${vodF.length}</span></div><div class="grid">${vodF.map(vodCard).join('')}</div>`;
    }
  } else {
    html = `<div class="empty">Tu lista está vacía. Pulsa ☆ en cualquier canal, película o serie para guardarlo aquí.</div>`;
  }
  if(S.history.length){
    html += `<div class="section-head"><h2>Historial reciente</h2><span>${S.history.length}</span></div><div class="grid">${S.history.map(x=>x.kind==='live'?liveCard(x):vodCard(x)).join('')}</div>`;
  }
  el.innerHTML = html;
}

function renderSearch(el){
  if(!S.searchRes){
    el.innerHTML = `<div class="empty">Escribe arriba y pulsa Enter para buscar en todo el catálogo global de XUPER TV (+25,000 películas, +15,000 series y canales en vivo).</div>`;
    return;
  }
  const live = S.searchRes.live || [];
  const items = S.searchRes.items || [];
  const total = Math.max(S.searchRes.total || 0, items.length);
  let html = `<div class="chips">
    <button class="chip ${S.searchFilter===''?'active':''}" onclick="runSearch(S.searchQuery,'')">Todos</button>
    <button class="chip ${S.searchFilter==='movie'?'active':''}" onclick="runSearch(S.searchQuery,'movie')">🎬 Solo películas</button>
    <button class="chip ${S.searchFilter==='series'?'active':''}" onclick="runSearch(S.searchQuery,'series')">🎞️ Solo series</button>
  </div>`;
  if(live.length){
    html += `<div class="section-head"><h2>TV en vivo (${live.length})</h2></div><div class="grid-live">${live.map(liveCard).join('')}</div>`;
  }
  if(items.length){
    html += `<div class="section-head"><h2>Películas y Series</h2><span>Mostrando ${items.length.toLocaleString()} de ${total.toLocaleString()} resultados en XUPER</span></div><div class="grid">${items.map(vodCard).join('')}</div>`;
  }
  if(S.searchRes.hasMore){
    html += `<div class="load-more-wrap"><button class="btn primary" onclick="loadMoreSearch()" ${S.searchLoadingMore?'disabled':''}>${S.searchLoadingMore?'<span class="loader"></span> Cargando más resultados…':'⬇ Cargar más resultados (+100)'}</button></div>`;
  }
  if(!live.length && !items.length){
    html += `<div class="empty">No se encontraron resultados para "${esc(S.searchQuery)}".</div>`;
  }
  el.innerHTML = html;
}

/* ==================== DETAIL MODAL ==================== */
function openModal(title, html){
  $('modalTitle').textContent = title;
  $('modalBody').innerHTML = html;
  $('modalBg').classList.add('open');
}
function closeModal(){ $('modalBg').classList.remove('open'); }
$('modalClose').onclick = closeModal;
$('modalBg').onclick = e => { if(e.target===$('modalBg')) closeModal(); };

async function openVodDetail(item){
  if(item.kind === 'live'){ playXuperItem(item); return; }
  openModal(item.name, `<div class="empty"><span class="loader"></span><div style="margin-top:10px">Cargando ficha y episodios…</div></div>`);
  try{
    const data = await api(`/api/detail?kind=${item.kind}&id=${encodeURIComponent(item.id)}`);
    const info = data.info || item;
    const seasons = data.seasons || [];
    const fav = isFav(item.kind, item.id);
    window._detailItem = { ...item, name: info.name || item.name, poster: info.poster || item.poster };
    window._detailSeasons = seasons;

    let html = `<div class="detail-grid">
      <div class="detail-poster">${(info.poster||item.poster)?`<img src="${esc(info.poster||item.poster)}"/>`:''}</div>
      <div style="display:flex;flex-direction:column;gap:10px">
        <h3 style="font-size:21px;font-weight:900">${esc(info.name || item.name)}</h3>
        <div style="display:flex;gap:8px;flex-wrap:wrap;font-size:12px;color:var(--muted)">
          ${info.year?`<span class="pill upcoming">${esc(info.year)}</span>`:''}
          ${info.rating?`<span class="pill gold">★ ${esc(info.rating)}</span>`:''}
          ${info.genre?`<span>${esc(info.genre)}</span>`:''}
        </div>
        <p style="font-size:13px;line-height:1.55;color:#d6def2">${esc(info.plot || 'Sin sinopsis disponible.')}</p>
        ${info.cast?`<div style="font-size:12px;color:var(--muted)"><b>Reparto:</b> ${esc(info.cast)}</div>`:''}
        <div style="display:flex;gap:10px;margin-top:6px;flex-wrap:wrap">
          ${item.kind==='movie'
            ? `<button class="btn primary" onclick="closeModal();playXuperItem(window._detailItem)">▶ Reproducir película</button>`
            : (seasons.length && seasons[0].episodes.length ? `<button class="btn primary" onclick="playEpisode(0,0)">▶ Reproducir T${seasons[0].season} · E${seasons[0].episodes[0].number}</button>` : '')}
          <button class="btn" onclick="toggleFav(window._detailItem)">${fav?'★ En Mi lista':'☆ Añadir a Mi lista'}</button>
        </div>
      </div>
    </div>`;

    if(seasons.length){
      html += `<div style="border-top:1px solid var(--border);padding-top:14px">
        <div class="chips" id="seasonChips">${seasons.map((s,i)=>`<button class="chip ${i===0?'active':''}" onclick="renderSeasonEps(${i})">Temporada ${s.season} (${s.episodes.length})</button>`).join('')}</div>
        <div class="ep-list" id="epList"></div>
      </div>`;
    }
    $('modalBody').innerHTML = html;
    if(seasons.length) renderSeasonEps(0);
  }catch(e){
    $('modalBody').innerHTML = `<div class="empty">Error cargando detalle: ${esc(e.message)}</div>`;
  }
}

window.renderSeasonEps = (sIdx) => {
  const seasons = window._detailSeasons || [];
  const s = seasons[sIdx];
  if(!s) return;
  document.querySelectorAll('#seasonChips .chip').forEach((c,i)=>c.classList.toggle('active', i===sIdx));
  $('epList').innerHTML = s.episodes.map((ep, eIdx) =>
    `<button class="ep-btn" onclick="playEpisode(${sIdx},${eIdx})">▶ E${ep.number} · ${esc(ep.title)}</button>`
  ).join('');
};

window.playEpisode = (sIdx, eIdx) => {
  const s = (window._detailSeasons || [])[sIdx];
  const ep = (s && s.episodes) ? s.episodes[eIdx] : null;
  if(!ep) return;
  closeModal();
  playXuperItem({
    kind: 'series',
    id: ep.id,
    parent: ep.parent,
    name: `${window._detailItem.name} · T${s.season} E${ep.number}`,
    poster: window._detailItem.poster
  });
};

/* ==================== CINEMA PLAYER ==================== */
function setPlayerStatus(msg){
  const el = $('playerStatus');
  if(!msg){ el.classList.remove('show'); return; }
  $('playerStatusText').textContent = msg;
  el.classList.add('show');
}

async function cleanupPlayer(){
  const v = $('videoEl');
  if(S.player.hls){ try{S.player.hls.destroy();}catch(_){} S.player.hls=null; }
  if(S.player.shaka){ try{await S.player.shaka.destroy();}catch(_){} S.player.shaka=null; }
  v.pause();
  v.removeAttribute('src');
  v.load();
}

async function closePlayer(){
  await cleanupPlayer();
  $('playerWrap').classList.remove('open');
  if(document.fullscreenElement) document.exitFullscreen().catch(()=>{});
  else if(document.webkitFullscreenElement && document.webkitExitFullscreen) document.webkitExitFullscreen();
}
$('playerBack').onclick = closePlayer;

$('btnFullscreen').onclick = () => {
  const w = $('playerWrap');
  const v = $('videoEl');
  const fsEl = document.fullscreenElement || document.webkitFullscreenElement;
  if(fsEl){
    if(document.exitFullscreen) document.exitFullscreen().catch(()=>{});
    else if(document.webkitExitFullscreen) document.webkitExitFullscreen();
  } else if(w.requestFullscreen){
    w.requestFullscreen().catch(()=>{ if(v && v.webkitEnterFullscreen) try{v.webkitEnterFullscreen();}catch(_){} });
  } else if(w.webkitRequestFullscreen){
    w.webkitRequestFullscreen();
  } else if(v && v.webkitEnterFullscreen){
    try{v.webkitEnterFullscreen();}catch(_){}
  }
};

$('btnExternal').onclick = async () => {
  if(!S.player.url) return;
  try{
    const res = await api('/api/open-external',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({url:S.player.url})});
    toast(`Abriendo en ${res.player}…`);
  }catch(e){toast(e.message);}
};

$('btnNextServer').onclick = () => {
  if(S.player.ctx && S.player.ctx.type === 'xuper'){
    S.player.rotate++;
    playXuperItem(S.player.ctx.item, S.player.rotate);
  }
};

$('btnPickSignal').onclick = () => {
  if(!S.player.ctx || S.player.ctx.type !== 'sports') return;
  const streams = S.player.signals;
  openModal('Cambiar señal del partido', `<div class="ep-list">${streams.map((st,i)=>`<button class="ep-btn ${i===S.player.signalIdx?'btn primary':''}" onclick="closeModal();playSportsSignal(S.player.ctx.item, S.player.signals, ${i})">📡 ${esc(st.name)}</button>`).join('')}</div>`);
};

async function playXuperItem(item, rotate=0){
  await cleanupPlayer();
  S.player.ctx = { type:'xuper', item };
  S.player.rotate = rotate;
  $('playerTitle').textContent = item.name || 'XUPER TV';
  $('playerSub').textContent = item.kind==='live' ? 'TV en vivo · XUPER TV' : 'Reproducción VOD · XUPER TV';
  $('btnNextServer').style.display = 'inline-flex';
  $('btnPickSignal').style.display = 'none';
  $('playerWrap').classList.add('open');
  setPlayerStatus('Autorizando señal en XUPER TV…');
  recordHist(item);

  try{
    const q = `/api/play?kind=${encodeURIComponent(item.kind)}&id=${encodeURIComponent(item.id)}&parent=${encodeURIComponent(item.parent||'')}&rotate=${rotate}`;
    const res = await api(q);
    await attachStream(res.url, res.mime, null);
  }catch(e){
    setPlayerStatus('');
    toast(e.message);
  }
}

async function playSportsSignal(item, streams, idx){
  await cleanupPlayer();
  S.player.ctx = { type:'sports', item };
  S.player.signals = streams;
  S.player.signalIdx = idx;
  const chosen = streams[idx];
  $('playerTitle').textContent = item.title || item.name || 'Partido en vivo';
  $('playerSub').textContent = `Partidos · ${chosen.name} (${idx+1}/${streams.length})`;
  $('btnNextServer').style.display = 'none';
  $('btnPickSignal').style.display = streams.length > 1 ? 'inline-flex' : 'none';
  $('playerWrap').classList.add('open');
  setPlayerStatus(`Resolviendo ${chosen.name}…`);

  try{
    const res = await api('/api/sports/play',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(chosen)});
    await attachStream(res.url, res.mime, res.drm, () => {
      if(idx + 1 < streams.length){
        toast(`Señal ${idx+1} falló, probando señal ${idx+2}…`);
        playSportsSignal(item, streams, idx + 1);
      }
    });
  }catch(e){
    if(idx + 1 < streams.length){
      toast(`Señal ${idx+1} no disponible, probando siguiente…`);
      playSportsSignal(item, streams, idx + 1);
    } else {
      setPlayerStatus('');
      toast(e.message);
    }
  }
}

async function attachStream(url, mime, drm, onFallback){
  const v = $('videoEl');
  S.player.url = url;
  setPlayerStatus('Cargando vídeo…');

  v.onplaying = () => setPlayerStatus('');
  v.onwaiting = () => setPlayerStatus('Cargando búfer…');

  const isDash = mime === 'application/dash+xml' || url.includes('.mpd') || (drm && drm.scheme);
  const isHls = mime === 'application/vnd.apple.mpegurl' || url.includes('.m3u8');

  if(isDash && window.shaka){
    shaka.polyfill.installAll();
    const player = new shaka.Player();
    await player.attach(v);
    S.player.shaka = player;
    const cfg = { streaming: { lowLatencyMode: true } };
    if(drm && drm.scheme === 'clearkey' && drm.clearKeys){
      cfg.drm = { clearKeys: drm.clearKeys };
    } else if(drm && drm.proxyLicenseUrl){
      const keySys = drm.scheme === 'playready' ? 'com.microsoft.playready' : 'com.widevine.alpha';
      cfg.drm = { servers: { [keySys]: drm.proxyLicenseUrl } };
    }
    player.configure(cfg);
    player.addEventListener('error', () => { if(onFallback) onFallback(); });
    try{
      await player.load(url);
      v.play().catch(()=>{});
      return;
    }catch(e){
      if(onFallback){ onFallback(); return; }
      toast('Error DASH/DRM — prueba VLC/mpv u otra señal');
      setPlayerStatus('');
      return;
    }
  }

  const canNativeHls = !!(v.canPlayType && (v.canPlayType('application/vnd.apple.mpegurl') || v.canPlayType('application/x-mpegURL')));
  if(isHls && window.Hls && Hls.isSupported()){
    const hls = new Hls({ enableWorker: true, lowLatencyMode: true, maxBufferLength: 30 });
    S.player.hls = hls;
    hls.loadSource(url);
    hls.attachMedia(v);
    hls.on(Hls.Events.MANIFEST_PARSED, () => v.play().catch(()=>{}));
    hls.on(Hls.Events.ERROR, (_, data) => {
      if(data.fatal){
        if(data.type === Hls.ErrorTypes.NETWORK_ERROR && !hls._retried){
          hls._retried = true;
          hls.startLoad();
        } else if(canNativeHls && !hls._nativeFallback){
          hls._nativeFallback = true;
          try{ hls.destroy(); }catch(_){}
          S.player.hls = null;
          v.src = url;
          v.play().catch(()=>{});
        } else if(onFallback){
          onFallback();
        } else {
          setPlayerStatus('Error de transmisión · prueba "Otro servidor" o IINA / VLC');
        }
      }
    });
    return;
  }

  v.src = url;
  v.onerror = () => {
    if(onFallback) onFallback();
    else setPlayerStatus('No se pudo reproducir en WebView · prueba "IINA / VLC" u "Otro servidor"');
  };
  v.play().catch(()=>{});
}

// Keyboard shortcuts
document.addEventListener('keydown', e => {
  if(e.target.tagName === 'INPUT') return;
  if($('playerWrap').classList.contains('open')){
    const v = $('videoEl');
    if(e.key === 'Escape'){ closePlayer(); }
    else if(e.key === 'f' || e.key === 'F'){ $('btnFullscreen').click(); }
    else if(e.key === ' '){ e.preventDefault(); v.paused ? v.play() : v.pause(); }
    else if(e.key === 'm' || e.key === 'M'){ v.muted = !v.muted; }
    else if(e.key === 'ArrowRight'){ v.currentTime += 10; }
    else if(e.key === 'ArrowLeft'){ v.currentTime = Math.max(0, v.currentTime - 10); }
  } else if(e.key === 'Escape' && $('modalBg').classList.contains('open')){
    closeModal();
  }
});

boot();
</script>
</body>
</html>
"##;
