(() => {
  'use strict';

  const $ = (s, r = document) => r.querySelector(s);
  const $$ = (s, r = document) => [...r.querySelectorAll(s)];
  const screen = $('#screen');
  const norm = s => s.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').trim();
  const cap = s => s ? s.charAt(0).toUpperCase() + s.slice(1) : s;
  const fmt = secs => `${Math.floor(secs / 60)}:${String(Math.floor(secs % 60)).padStart(2, '0')}`;
  const reduceMotion = matchMedia('(prefers-reduced-motion: reduce)').matches;

  const store = {
    get(k, d) { try { const v = localStorage.getItem(k); return v == null ? d : JSON.parse(v); } catch { return d; } },
    set(k, v) { try { localStorage.setItem(k, JSON.stringify(v)); return true; } catch { return false; } },
  };

  const MAX_SPEED = 140;
  const MOVING = 5;               // acima disso o vídeo trava
  const ARC = 395.84;             // 270° de um círculo de raio 84

  const state = {
    view: 'home',
    speed: 0,
    shownSpeed: 0,
    route: null,
    panels: { music: false, weather: false, call: false },
    music: { title: 'Wind of Change', artist: 'Scorpions', len: 313, pos: 74, playing: true },
    call: { name: 'Carlos', secs: 0, timer: null, muted: false, speaker: false },
    config: store.get('painel.config', {}),
  };

  /* ---------- Escala do aparelho para caber na janela ---------- */
  const DEV_W = 939, DEV_H = 436;
  const bareQuery = matchMedia('(pointer: coarse) and (orientation: landscape) and (max-height: 500px)');
  function fitDevice() {
    document.body.classList.toggle('bare', bareQuery.matches);
    if (bareQuery.matches) return;
    const barH = $('#demoBar').offsetHeight + 22;
    const scale = Math.min(1.25, (innerWidth - 40) / DEV_W, (innerHeight - 40 - barH) / DEV_H);
    $('#device').style.transform = `scale(${scale})`;
    const box = $('#deviceBox');
    box.style.width = DEV_W * scale + 'px';
    box.style.height = DEV_H * scale + 'px';
  }
  addEventListener('resize', fitDevice);
  bareQuery.addEventListener?.('change', fitDevice);

  /* ---------- Velocímetro ---------- */
  function buildTicks() {
    const g = $('#ticks');
    const ns = 'http://www.w3.org/2000/svg';
    for (let v = 0; v <= MAX_SPEED; v += 10) {
      const major = v % 20 === 0;
      const a = (135 + 270 * (v / MAX_SPEED)) * Math.PI / 180;
      const r1 = 97, r2 = major ? 91 : 93.5;
      const line = document.createElementNS(ns, 'line');
      line.setAttribute('x1', (100 + r1 * Math.cos(a)).toFixed(2));
      line.setAttribute('y1', (100 + r1 * Math.sin(a)).toFixed(2));
      line.setAttribute('x2', (100 + r2 * Math.cos(a)).toFixed(2));
      line.setAttribute('y2', (100 + r2 * Math.sin(a)).toFixed(2));
      line.setAttribute('class', major ? 'major' : 'minor');
      g.appendChild(line);
    }
  }
  function drawDial(v) {
    const p = Math.max(0, Math.min(1, v / MAX_SPEED));
    $('#dialValue').setAttribute('stroke-dasharray', `${(ARC * p).toFixed(2)} 527.79`);
    const a = (135 + 270 * p) * Math.PI / 180;
    $('#dialTip').setAttribute('cx', (100 + 84 * Math.cos(a)).toFixed(2));
    $('#dialTip').setAttribute('cy', (100 + 84 * Math.sin(a)).toFixed(2));
    $('#speedNum').textContent = Math.round(v);
  }
  // Ponteiro segue a velocidade com suavidade, como um velocímetro de verdade
  let dialRaf = null;
  function animateDialTo(target) {
    cancelAnimationFrame(dialRaf);
    if (reduceMotion) { state.shownSpeed = target; drawDial(target); return; }
    const step = () => {
      const d = target - state.shownSpeed;
      if (Math.abs(d) < 0.4) { state.shownSpeed = target; drawDial(target); return; }
      state.shownSpeed += d * 0.12;
      drawDial(state.shownSpeed);
      dialRaf = requestAnimationFrame(step);
    };
    dialRaf = requestAnimationFrame(step);
  }
  // Ao ligar: o ponteiro varre até o fim e volta, como no painel de um carro antigo
  function ignitionSweep() {
    if (reduceMotion) { drawDial(0); return; }
    const t0 = performance.now(), dur = 1500;
    const frame = now => {
      const t = Math.min(1, (now - t0) / dur);
      const up = t < .5 ? t / .5 : 1 - (t - .5) / .5;
      const eased = 1 - Math.pow(1 - up, 3);
      drawDial(MAX_SPEED * eased);
      if (t < 1) requestAnimationFrame(frame); else { state.shownSpeed = 0; drawDial(state.speed); }
    };
    requestAnimationFrame(frame);
  }

  function setSpeed(v) {
    state.speed = v;
    $('#speedRange').value = v;
    $$('.preset').forEach(b => b.classList.toggle('active', Number(b.dataset.speed) === v));
    animateDialTo(v);
    const moving = v > MOVING;
    $('#lock').hidden = !moving;
    $('#videoPill').classList.toggle('locked', moving);
    $('#videoPill use').setAttribute('href', moving ? '#i-lock' : '#i-play-box');
    $('#videoPillText').textContent = moving ? 'Vídeo bloqueado' : 'Vídeo liberado';
  }

  /* ---------- Telas ---------- */
  const views = ['home', 'map', 'media', 'settings'];
  function go(view) {
    if (!views.includes(view) || view === state.view) return;
    state.view = view;
    screen.dataset.view = view;
    views.forEach(v => $('#view-' + v).classList.toggle('active', v === view));
    $$('.nav-btn').forEach(b => b.classList.toggle('active', b.dataset.go === view));
    if (view === 'settings') fillSettings();
  }

  /* ---------- Tema ---------- */
  function setTheme(t) {
    screen.dataset.theme = t;
    $$('.theme-icon use').forEach(u => u.setAttribute('href', t === 'night' ? '#i-sun' : '#i-moon'));
    store.set('painel.theme', t);
  }

  /* ---------- Aviso ---------- */
  let toastT;
  function toast(msg) {
    const el = $('#toast');
    el.textContent = msg;
    el.classList.add('show');
    clearTimeout(toastT);
    toastT = setTimeout(() => el.classList.remove('show'), 2200);
  }

  /* ---------- Música ---------- */
  const queue = [
    { title: 'Wind of Change', artist: 'Scorpions', len: 313 },
    { title: 'Drive', artist: 'The Cars', len: 235 },
    { title: 'Oceano', artist: 'Djavan', len: 288 },
  ];
  let qi = 0;
  function renderMusic() {
    const m = state.music;
    $$('.js-title').forEach(e => { e.textContent = m.title; });
    $$('.js-artist').forEach(e => { e.textContent = m.artist; });
    $$('.js-progress').forEach(e => { e.style.width = (m.pos / m.len * 100).toFixed(2) + '%'; });
    $$('.js-toggle use').forEach(u => u.setAttribute('href', m.playing ? '#i-pause' : '#i-play'));
  }
  function skip(d) {
    qi = (qi + d + queue.length) % queue.length;
    state.music = { ...queue[qi], pos: 0, playing: true };
    renderMusic();
  }
  setInterval(() => {
    if (!state.music.playing) return;
    state.music.pos += 1;
    if (state.music.pos >= state.music.len) skip(1); else renderMusic();
  }, 1000);

  /* ---------- Painéis do mapa ---------- */
  function showPanel(name, on = true) {
    state.panels[name] = on;
    $('#panel-' + name).hidden = !on;
  }

  /* ---------- Chamada ---------- */
  function renderCall() {
    $('#callName').textContent = state.call.name;
    $('#callInitial').textContent = state.call.name.charAt(0).toUpperCase();
    $('#callTime').textContent = fmt(state.call.secs);
    $('#muteBtn').setAttribute('aria-pressed', String(state.call.muted));
    $('#speakerBtn').setAttribute('aria-pressed', String(state.call.speaker));
  }
  function startCall(name) {
    endCall(true);
    state.call = { name, secs: 0, timer: null, muted: false, speaker: false };
    state.call.timer = setInterval(() => { state.call.secs++; renderCall(); }, 1000);
    renderCall();
    go('map');
    showPanel('call');
  }
  function endCall(silent) {
    clearInterval(state.call.timer);
    state.call.timer = null;
    showPanel('call', false);
    if (!silent) toast('Chamada encerrada');
  }

  /* ---------- Rota ---------- */
  function estimate(dest) {
    const known = { casa: [6.8, 12], trabalho: [14.2, 25], aeroporto: [18.7, 32] };
    const k = known[norm(dest)];
    if (k) return { km: k[0], min: k[1] };
    let h = 0;
    for (const c of dest) h = (h * 31 + c.charCodeAt(0)) >>> 0;
    const km = Math.round(20 + (h % 170)) / 10;
    return { km, min: Math.max(3, Math.round(km * 1.6 + 2)) };
  }
  function startRoute(dest) {
    const e = estimate(dest);
    state.route = { dest, ...e };
    renderRoute();
    go('map');
    // reinicia a animação de desenho da rota
    const r = $('#routeG .route');
    r.style.animation = 'none'; void r.getBoundingClientRect(); r.style.animation = '';
    return state.route;
  }
  function endRoute() { state.route = null; renderRoute(); }
  function renderRoute() {
    const r = state.route;
    $('#routeG').classList.toggle('hidden', !r);
    $('#maneuver').hidden = !r;
    $('#eta').hidden = !r;
    $('#mapEmpty').hidden = !!r;
    if (!r) { $('#mapCardTitle').textContent = 'Para onde vamos?'; return; }
    const arrive = new Date(Date.now() + r.min * 60000).toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' });
    $('#etaArrive').textContent = arrive;
    $('#etaDest').textContent = r.dest;
    $('#etaInfo').textContent = `${String(r.km).replace('.', ',')} km, ${r.min} min`;
    $('#mapCardTitle').textContent = `${r.dest}, chegada ${arrive}`;
  }

  /* ---------- Mercado (dados simulados) ---------- */
  const series = {
    ibov: { data: [], step: 160, val: '#ibovVal', chg: '#ibovChg', el: '#ibovSpark', fmt: v => Math.round(v).toLocaleString('pt-BR') + ' pts' },
    usd: { data: [], step: 0.011, val: '#usdVal', chg: '#usdChg', el: '#usdSpark', fmt: v => 'R$ ' + v.toFixed(2).replace('.', ',') },
  };
  (function seed() {
    let a = 128400, b = 5.42;
    for (let i = 0; i < 24; i++) {
      a += (Math.random() - .45) * series.ibov.step;
      b += (Math.random() - .5) * series.usd.step;
      series.ibov.data.push(a); series.usd.data.push(b);
    }
  })();
  function renderSeries() {
    Object.values(series).forEach(s => {
      const d = s.data, w = 120, h = 30;
      const min = Math.min(...d), max = Math.max(...d), rg = (max - min) || 1;
      const line = d.map((v, i) => `${i ? 'L' : 'M'}${(i / (d.length - 1) * w).toFixed(1)} ${(h - 3 - (v - min) / rg * (h - 6)).toFixed(1)}`).join(' ');
      const pct = (d[d.length - 1] - d[0]) / d[0] * 100;
      const up = pct >= 0;
      const svg = $(s.el);
      svg.innerHTML = `<path d="${line}"/>`;
      svg.setAttribute('class', 'spark ' + (up ? 'up' : 'down'));
      $(s.val).textContent = s.fmt(d[d.length - 1]);
      const c = $(s.chg);
      c.textContent = `${up ? '+' : '−'}${Math.abs(pct).toFixed(2).replace('.', ',')}%`;
      c.className = 'delta ' + (up ? 'up' : 'down');
    });
  }
  setInterval(() => {
    Object.values(series).forEach(s => {
      s.data.push(s.data[s.data.length - 1] + (Math.random() - .5) * s.step);
      s.data.shift();
    });
    renderSeries();
  }, 4000);

  /* ---------- Notícias (exemplos) ---------- */
  const news = [
    'Trânsito lento na Marginal por obras na pista expressa.',
    'Previsão de chuva forte para o fim da tarde na região.',
    'Rodovia dos Bandeirantes com fluxo normal nos dois sentidos.',
  ];
  let ni = 0;
  setInterval(() => {
    const p = $('#newsText');
    p.style.opacity = 0;
    setTimeout(() => { ni = (ni + 1) % news.length; p.textContent = news[ni]; p.style.opacity = 1; }, 300);
  }, 8000);

  /* ---------- Relógio e saudação ---------- */
  function renderClock() {
    const now = new Date();
    $('#clock').textContent = now.toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' });
    $('#date').textContent = now.toLocaleDateString('pt-BR', { weekday: 'short', day: 'numeric', month: 'short' });
    const h = now.getHours();
    const part = h < 12 ? 'Bom dia' : h < 18 ? 'Boa tarde' : 'Boa noite';
    const name = (state.config.name || '').trim();
    $('#greeting').textContent = name ? `${part}, ${name}` : part;
  }

  /* ---------- Ajustes ---------- */
  const fields = ['name', 'gemini', 'nvidia', 'mistral', 'spotify', 'maps'];
  function fillSettings() {
    const c = store.get('painel.config', {});
    fields.forEach(f => { $('#cfg-' + f).value = c[f] || ''; });
  }
  $('#settingsForm').addEventListener('submit', e => {
    e.preventDefault();
    const c = {};
    fields.forEach(f => { c[f] = $('#cfg-' + f).value.trim(); });
    const ok = store.set('painel.config', c);
    state.config = c;
    renderClock();
    toast(ok ? 'Ajustes salvos' : 'Este navegador não deixou salvar');
  });
  $('#discardBtn').addEventListener('click', () => { fillSettings(); toast('Alterações descartadas'); });

  /* ---------- Assistente de voz (regras simples na demo) ---------- */
  let closeT;
  function openVoice() {
    clearTimeout(closeT);
    $('#voice').hidden = false;
    $('#voiceHeard').textContent = 'Fale um comando ou escolha um abaixo.';
    $('#voiceReply').textContent = '';
    $('#suggest').hidden = false;
  }
  function closeVoice() {
    $('#voice').hidden = true;
    screen.classList.remove('listening');
    if (rec) rec.abort();
  }
  function answer(heard, reply, spoken) {
    $('#voice').hidden = false;
    $('#voiceHeard').textContent = `“${heard}”`;
    $('#voiceReply').textContent = reply;
    $('#voiceStatus').textContent = 'Assistente';
    $('#suggest').hidden = true;
    screen.classList.remove('listening');
    if (spoken && 'speechSynthesis' in window) {
      try { speechSynthesis.cancel(); const u = new SpeechSynthesisUtterance(reply); u.lang = 'pt-BR'; speechSynthesis.speak(u); } catch { /* sem voz */ }
    }
    clearTimeout(closeT);
    closeT = setTimeout(closeVoice, 3200);
  }

  function handle(raw, spoken = false) {
    raw = raw.trim();
    if (!raw) return;
    const t = norm(raw);
    const tail = g => cap(raw.slice(raw.length - g.length).trim());
    const say = r => answer(raw, r, spoken);
    let m;

    if (/\b(encerrar|cancelar|parar)\s+(a\s+)?(rota|navegacao)\b/.test(t)) { endRoute(); return say('Rota encerrada.'); }
    if (/\b(desligar|desliga|desligue|encerrar)\b.*\b(chamada|ligacao)\b/.test(t) || /^(desligar|desliga|desligue)$/.test(t)) { endCall(true); return say('Chamada encerrada.'); }
    if ((m = t.match(/\b(?:navegar|navegue|me leva|levar|ir|vamos|rota)\s+(?:ate|para|pra|ao|a)\s+(?:o |a |os |as )?(.+)$/))) {
      const r = startRoute(tail(m[1]));
      return say(`Indo para ${r.dest}. São ${String(r.km).replace('.', ',')} km, cerca de ${r.min} minutos.`);
    }
    if ((m = t.match(/\b(?:ligar|liga|ligue|chamar|telefonar)\s+(?:para|pra)?\s*(?:o |a )?(.+)$/))) {
      const name = tail(m[1]); startCall(name); return say(`Ligando para ${name}.`);
    }
    const inMap = state.view === 'map';
    if (/\b(paus(ar|a|e))\b/.test(t)) { state.music.playing = false; renderMusic(); return say('Música pausada.'); }
    if (/\b(continu(ar|a|e)|retom(ar|a|e))\b/.test(t)) { state.music.playing = true; renderMusic(); if (inMap) showPanel('music'); return say('Voltando a tocar.'); }
    if (/\b(proxima|pular|passa)\b/.test(t)) { skip(1); if (inMap) showPanel('music'); return say(`Agora: ${state.music.title}.`); }
    if (/\banterior\b/.test(t)) { skip(-1); if (inMap) showPanel('music'); return say(`Agora: ${state.music.title}.`); }
    if ((m = t.match(/\b(?:tocar|toca|toque|coloca|bota)\s+(.+)$/)) && !/^(uma |a |alguma )?(musica|som)$/.test(m[1])) {
      const what = tail(m[1]);
      state.music = { title: what, artist: 'Busca no Spotify', len: 240, pos: 0, playing: true };
      renderMusic(); if (inMap) showPanel('music');
      return say(`Tocando ${what} no Spotify.`);
    }
    if (/\b(musica|spotify|som|tocar|toca)\b/.test(t)) { state.music.playing = true; renderMusic(); if (inMap) showPanel('music'); return say('Tocando sua música.'); }
    if (/\b(clima|tempo|temperatura|previsao|chover|chuva)\b/.test(t)) { if (inMap) showPanel('weather'); else go('home'); return say('Em Jundiaí faz 26 graus e está ensolarado.'); }
    if (/\b(youtube|netflix|video|filme|serie|assistir)\b/.test(t)) {
      go('media');
      return say(state.speed > MOVING ? 'O vídeo fica bloqueado enquanto o carro anda.' : 'Abrindo o vídeo.');
    }
    if (/\bmapa\b/.test(t)) { go('map'); Object.keys(state.panels).forEach(k => showPanel(k, false)); return say('Mostrando só o mapa.'); }
    if (/\b(inicio|tela inicial|voltar)\b/.test(t)) { go('home'); return say('Voltando para o início.'); }
    if (/\b(ajustes|configurac)/.test(t)) { go('settings'); return say('Abrindo os ajustes.'); }
    if ((m = t.match(/\bmodo\s+(dia|noite|claro|escuro)\b/))) { const day = m[1] === 'dia' || m[1] === 'claro'; setTheme(day ? 'day' : 'night'); return say(day ? 'Modo dia ligado.' : 'Modo noite ligado.'); }
    answer(raw, 'Não entendi. Tente “navegar para casa”, “tocar Djavan” ou “clima”.', spoken);
  }

  // Reconhecimento de voz do navegador, quando existir
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  let rec = null;
  function listen() {
    openVoice();
    if (!SR) { $('#voiceStatus').textContent = 'Voz indisponível neste navegador, digite abaixo'; $('#voiceInput').focus(); return; }
    if (rec) { rec.stop(); return; }
    rec = new SR();
    rec.lang = 'pt-BR';
    rec.onstart = () => { screen.classList.add('listening'); $('#voiceStatus').textContent = 'Ouvindo'; };
    rec.onresult = e => handle(e.results[0][0].transcript, true);
    rec.onerror = () => { $('#voiceStatus').textContent = 'Não deu para ouvir, digite abaixo'; };
    rec.onend = () => { screen.classList.remove('listening'); rec = null; };
    try { rec.start(); } catch { rec = null; }
  }

  /* ---------- Eventos ---------- */
  document.addEventListener('click', e => {
    const el = e.target.closest('button');
    if (!el) return;
    if (el.dataset.go) go(el.dataset.go);
    if (el.dataset.dest) { const r = startRoute(el.dataset.dest); toast(`Indo para ${r.dest}`); }
    if (el.dataset.say) handle(el.dataset.say);
    if (el.dataset.close) showPanel(el.dataset.close, false);
    if (el.dataset.speed) setSpeed(Number(el.dataset.speed));
    if (el.classList.contains('tab')) {
      $$('.tab').forEach(t => { const on = t === el; t.classList.toggle('active', on); t.setAttribute('aria-selected', String(on)); });
      $('#playerCap').textContent = `Seu vídeo no ${el.dataset.source} aparece aqui`;
    }
    switch (el.dataset.action) {
      case 'theme': setTheme(screen.dataset.theme === 'night' ? 'day' : 'night'); break;
      case 'toggle': state.music.playing = !state.music.playing; renderMusic(); break;
      case 'next': skip(1); break;
      case 'prev': skip(-1); break;
      case 'route-end': endRoute(); break;
      case 'mute': state.call.muted = !state.call.muted; renderCall(); break;
      case 'speaker': state.call.speaker = !state.call.speaker; renderCall(); break;
      case 'hangup': endCall(); break;
      case 'voice-close': closeVoice(); break;
    }
  });
  $('#micBtn').addEventListener('click', listen);
  $('#voiceForm').addEventListener('submit', e => {
    e.preventDefault();
    const i = $('#voiceInput');
    handle(i.value);
    i.value = '';
  });
  $('#voiceInput').addEventListener('focus', () => clearTimeout(closeT));
  $('#speedRange').addEventListener('input', e => setSpeed(Number(e.target.value)));
  document.addEventListener('keydown', e => { if (e.key === 'Escape') closeVoice(); });

  /* ---------- Início ---------- */
  (function blocks() {
    // quarteirões do mapa entre as ruas (gerados para não repetir 40 retângulos no HTML)
    const xs = [0, 60, 150, 240, 420, 510, 600, 680], ys = [0, 50, 210, 370, 400];
    const g = $('#mapBlocks');
    const ns = 'http://www.w3.org/2000/svg';
    for (let i = 0; i < xs.length - 1; i++) for (let j = 0; j < ys.length - 1; j++) {
      const x = xs[i] + 9, y = ys[j] + 9, w = xs[i + 1] - xs[i] - 18, h = ys[j + 1] - ys[j] - 18;
      if (w < 10 || h < 10) continue;
      const r = document.createElementNS(ns, 'rect');
      r.setAttribute('x', x); r.setAttribute('y', y); r.setAttribute('width', w); r.setAttribute('height', h); r.setAttribute('rx', 6);
      g.appendChild(r);
    }
  })();

  setTheme(store.get('painel.theme', 'night') === 'day' ? 'day' : 'night');
  fitDevice();
  buildTicks();
  renderMusic();
  renderSeries();
  renderRoute();
  renderCall();
  renderClock();
  setInterval(renderClock, 15000);
  setSpeed(0);
  ignitionSweep();
})();
