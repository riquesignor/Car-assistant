(() => {
  'use strict';

  /* ---------- utilidades ---------- */
  const $ = (s, r = document) => r.querySelector(s);
  const $$ = (s, r = document) => [...r.querySelectorAll(s)];
  const norm = s => s.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').trim();
  const cap = s => s ? s.charAt(0).toUpperCase() + s.slice(1) : s;
  const fmtTime = secs => `${Math.floor(secs / 60)}:${String(Math.floor(secs % 60)).padStart(2, '0')}`;

  // localStorage pode falhar (aba anônima, bloqueio): sempre com try/catch.
  const store = {
    get(key, fallback) {
      try { const v = localStorage.getItem(key); return v == null ? fallback : JSON.parse(v); }
      catch { return fallback; }
    },
    set(key, value) {
      try { localStorage.setItem(key, JSON.stringify(value)); return true; }
      catch { return false; }
    }
  };

  /* ---------- estado ---------- */
  const state = {
    view: 'home',
    panels: { music: false, weather: false, call: false },
    route: null,                // { dest, km, min }
    speed: 0,                   // km/h simulado
    music: { title: 'Wind of Change', artist: 'Scorpions', len: 313, pos: 70, playing: true },
    call: { name: 'Carlos', secs: 0, timer: null, muted: false, speaker: false },
    config: store.get('carpanel.config', {}),
  };

  const MOVING_THRESHOLD = 5; // km/h: acima disso o vídeo é bloqueado

  /* ---------- navegação entre telas ---------- */
  const views = ['home', 'map', 'media', 'config'];
  function go(view) {
    if (!views.includes(view)) return;
    state.view = view;
    document.body.dataset.view = view;
    views.forEach(v => $('#view-' + v).classList.toggle('active', v === view));
    if (view === 'config') fillConfigForm();
    renderMediaLock();
  }

  /* ---------- tema ---------- */
  function setTheme(theme) {
    document.documentElement.dataset.theme = theme;
    $('#themeIcon use').setAttribute('href', theme === 'dark' ? '#i-sun' : '#i-moon');
    store.set('carpanel.theme', theme);
  }
  function toggleTheme() {
    setTheme(document.documentElement.dataset.theme === 'dark' ? 'light' : 'dark');
  }

  /* ---------- mensagens ---------- */
  let toastTimer;
  function toast(msg) {
    const el = $('#toast');
    el.textContent = msg;
    el.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.remove('show'), 2200);
  }

  function setAssistant(heard, reply) {
    const box = $('#assistantText');
    box.textContent = '';
    if (heard) {
      const strong = document.createElement('strong');
      strong.textContent = `Você: “${heard}” `;
      box.appendChild(strong);
    }
    box.appendChild(document.createTextNode(reply));
  }

  function speak(text) {
    if (!('speechSynthesis' in window)) return;
    try {
      speechSynthesis.cancel();
      const u = new SpeechSynthesisUtterance(text);
      u.lang = 'pt-BR';
      speechSynthesis.speak(u);
    } catch { /* sem voz disponível */ }
  }

  /* ---------- painéis (música, clima, chamada) ---------- */
  function syncPanels() {
    Object.keys(state.panels).forEach(k => { $('#panel-' + k).hidden = !state.panels[k]; });
    const count = Object.values(state.panels).filter(Boolean).length;
    $('#mapLayout').classList.toggle('has-panels', count > 0);
    $('#sidePanels').classList.toggle('dense', count >= 2);   // painéis compactos quando há mais de um
  }
  function showPanel(name, on = true) {
    state.panels[name] = on;
    syncPanels();
  }
  function hideAllPanels() {
    Object.keys(state.panels).forEach(k => { state.panels[k] = false; });
    syncPanels();
  }

  /* ---------- música ---------- */
  function renderMusic() {
    const m = state.music;
    $('#musicTitle').textContent = m.title;
    $('#musicArtist').textContent = m.artist;
    $('#homeTrack').textContent = m.title;
    $('#homeArtist').textContent = m.artist;
    $('#homeMusicState').textContent = m.playing ? 'Tocando' : 'Pausado';
    $('#tNow').textContent = fmtTime(m.pos);
    $('#tLen').textContent = fmtTime(m.len);
    const pct = Math.min(100, (m.pos / m.len) * 100);
    $('#progressFill').style.width = pct + '%';
    $('#progressKnob').style.left = pct + '%';
    $('#progress').setAttribute('aria-valuenow', String(Math.round(pct)));
    $('#toggleIcon use').setAttribute('href', m.playing ? '#i-pause' : '#i-play');
  }
  function setTrack(title, artist, len) {
    state.music = { title, artist, len, pos: 0, playing: true };
    renderMusic();
  }
  const queue = [
    { title: 'Wind of Change', artist: 'Scorpions', len: 313 },
    { title: 'Drive', artist: 'The Cars', len: 235 },
    { title: 'Only Time', artist: 'Enya', len: 218 },
  ];
  let queueIdx = 0;
  function skip(delta) {
    queueIdx = (queueIdx + delta + queue.length) % queue.length;
    const t = queue[queueIdx];
    setTrack(t.title, t.artist, t.len);
  }
  setInterval(() => {
    const m = state.music;
    if (!m.playing) return;
    m.pos += 1;
    if (m.pos >= m.len) skip(1); else renderMusic();
  }, 1000);

  /* ---------- clima ---------- */
  function renderForecast() {
    const days = [['Hoje', '29°', '18°'], [null, '27°', '17°'], [null, '24°', '16°'], [null, '25°', '17°']];
    const ul = $('#forecast');
    ul.textContent = '';
    days.forEach(([label, max, min], i) => {
      const li = document.createElement('li');
      const d = document.createElement('span');
      d.textContent = label || new Date(Date.now() + i * 864e5).toLocaleDateString('pt-BR', { weekday: 'short' }).replace('.', '');
      const icon = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
      icon.setAttribute('class', 'i');
      const use = document.createElementNS('http://www.w3.org/2000/svg', 'use');
      use.setAttribute('href', '#i-sun');
      icon.appendChild(use);
      const hi = document.createElement('strong');
      hi.textContent = max;
      const lo = document.createElement('span');
      lo.textContent = min;
      li.append(d, icon, hi, lo);
      ul.appendChild(li);
    });
  }

  /* ---------- chamada ---------- */
  function renderCall() {
    $('#callName').textContent = state.call.name;
    $('#callTime').textContent = fmtTime(state.call.secs);
    $('#muteBtn').setAttribute('aria-pressed', String(state.call.muted));
    $('#speakerBtn').setAttribute('aria-pressed', String(state.call.speaker));
  }
  function startCall(name) {
    endCall(true);
    state.call = { name, secs: 0, timer: null, muted: false, speaker: false };
    state.call.timer = setInterval(() => { state.call.secs += 1; renderCall(); }, 1000);
    renderCall();
    go('map');
    showPanel('call', true);
  }
  function endCall(silent) {
    if (state.call.timer) clearInterval(state.call.timer);
    state.call.timer = null;
    if (state.panels.call) showPanel('call', false);
    if (!silent) toast('Chamada encerrada');
  }

  /* ---------- navegação (rota) ---------- */
  function estimate(dest) {
    let h = 0;
    for (const c of dest) h = (h * 31 + c.charCodeAt(0)) >>> 0;
    const km = Math.round(20 + (h % 170)) / 10;     // 2,0 a 18,9 km
    const min = Math.max(3, Math.round(km * 1.6 + 2));
    return { km, min };
  }
  function startRoute(dest) {
    const { km, min } = estimate(dest);
    state.route = { dest, km, min };
    renderRoute();
    go('map');
    return state.route;
  }
  function endRoute() {
    state.route = null;
    renderRoute();
  }
  function renderRoute() {
    const r = state.route;
    $('#routeG').classList.toggle('hidden', !r);
    $('#navEmpty').hidden = !!r;
    $('#navActive').hidden = !r;
    if (r) {
      const label = r.dest.length > 14 ? r.dest.slice(0, 13) + '…' : r.dest;
      $('#mapDestLabel').textContent = label.toUpperCase();
      $('#navDest').textContent = r.dest;
      const arrive = new Date(Date.now() + r.min * 60000).toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' });
      $('#navInfo').textContent = `${String(r.km).replace('.', ',')} km · ${r.min} min · chegada ${arrive}`;
      $('#homeRouteText').textContent = `${r.dest} · ${r.min} min`;
    } else {
      $('#homeRouteText').textContent = 'Nenhuma rota ativa';
    }
  }

  /* ---------- velocidade e bloqueio de vídeo ---------- */
  function renderSpeed() {
    const moving = state.speed > MOVING_THRESHOLD;
    $('#speedChip').textContent = `${state.speed} km/h`;
    $('#speedChip').classList.toggle('moving', moving);
    $('#speedOut').textContent = `${state.speed} km/h`;
    renderMediaLock();
  }
  function renderMediaLock() {
    $('#mediaLock').hidden = !(state.speed > MOVING_THRESHOLD);
  }

  /* ---------- bolsa e dólar (dados simulados) ---------- */
  const series = {
    ibov: { el: '#ibovSpark', val: '#ibovVal', chg: '#ibovChg', data: [], step: 180, fmt: v => Math.round(v).toLocaleString('pt-BR') + ' pts' },
    usd:  { el: '#usdSpark',  val: '#usdVal',  chg: '#usdChg',  data: [], step: 0.012, fmt: v => 'R$ ' + v.toFixed(2).replace('.', ',') },
  };
  function seedSeries() {
    let ibov = 128400, usd = 5.42;
    for (let i = 0; i < 30; i++) {
      ibov += (Math.random() - 0.5) * series.ibov.step;
      usd += (Math.random() - 0.5) * series.usd.step;
      series.ibov.data.push(ibov);
      series.usd.data.push(usd);
    }
  }
  function renderSpark(s) {
    const d = s.data, w = 200, h = 60;
    const min = Math.min(...d), max = Math.max(...d), range = (max - min) || 1;
    const pts = d.map((v, i) => [(i / (d.length - 1)) * w, h - 4 - ((v - min) / range) * (h - 12)]);
    const line = pts.map((p, i) => `${i ? 'L' : 'M'}${p[0].toFixed(1)} ${p[1].toFixed(1)}`).join(' ');
    $(s.el).innerHTML = `<path class="area" d="${line} L${w} ${h} L0 ${h} Z"/><path class="line" d="${line}"/>`;
    const last = d[d.length - 1], first = d[0];
    const pct = ((last - first) / first) * 100;
    $(s.val).textContent = s.fmt(last);
    const chg = $(s.chg);
    chg.textContent = `${pct >= 0 ? '▲' : '▼'} ${Math.abs(pct).toFixed(2).replace('.', ',')}%`;
    chg.className = 'delta ' + (pct >= 0 ? 'up' : 'down');
  }
  function tickSeries() {
    Object.values(series).forEach(s => {
      const last = s.data[s.data.length - 1];
      s.data.push(last + (Math.random() - 0.5) * s.step);
      if (s.data.length > 30) s.data.shift();
      renderSpark(s);
    });
  }

  /* ---------- relógio e saudação ---------- */
  function renderClock() {
    $('#clock').textContent = new Date().toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' });
  }
  function renderGreeting() {
    const h = new Date().getHours();
    const part = h < 12 ? 'Bom dia' : h < 18 ? 'Boa tarde' : 'Boa noite';
    const name = (state.config.name || '').trim();
    $('#greeting').textContent = name ? `${part}, ${name}` : part;
  }

  /* ---------- configuração ---------- */
  const cfgFields = { name: '#cfg-name', gemini: '#cfg-gemini', nvidia: '#cfg-nvidia', mistral: '#cfg-mistral', spotify: '#cfg-spotify', maps: '#cfg-maps' };
  function fillConfigForm() {
    const saved = store.get('carpanel.config', {});
    Object.entries(cfgFields).forEach(([k, sel]) => { $(sel).value = saved[k] || ''; });
    $$('.secret input').forEach(i => { i.type = 'password'; });
    $$('.reveal').forEach(b => { b.textContent = 'mostrar'; });
  }
  function saveConfig(e) {
    e.preventDefault();
    const cfg = {};
    Object.entries(cfgFields).forEach(([k, sel]) => { cfg[k] = $(sel).value.trim(); });
    const ok = store.set('carpanel.config', cfg);
    state.config = cfg;
    renderGreeting();
    toast(ok ? 'Configurações salvas' : 'Não foi possível salvar neste navegador');
    if (ok) go('home');
  }

  /* ---------- comandos de voz (simulados por regras) ---------- */
  function handleCommand(raw, opts = {}) {
    raw = raw.trim();
    if (!raw) return;
    const t = norm(raw);                 // mesmo tamanho de `raw`: dá para fatiar o original
    let m;
    const reply = text => { setAssistant(raw, text); if (opts.voice) speak(text); };
    const tail = g => cap(raw.slice(raw.length - g.length).trim());

    if (/\b(encerrar|cancelar|parar|finalizar)\s+(a\s+)?(rota|navegacao)\b/.test(t)) {
      endRoute();
      return reply('Rota encerrada.');
    }
    if (/\b(desligar|desliga|desligue|encerrar|finalizar)\b.*\b(chamada|ligacao|telefone)\b/.test(t) || /^(desligar|desliga|desligue)$/.test(t)) {
      endCall();
      return reply('Chamada encerrada.');
    }
    if ((m = t.match(/\b(?:navegar|navegue|navega|me leva|leva-me|levar|ir|vamos|rota)\s+(?:ate|para|pra|ao|a)\s+(?:o |a |os |as )?(.+)$/))) {
      const r = startRoute(tail(m[1]));
      return reply(`Iniciando a rota para ${r.dest}: ${String(r.km).replace('.', ',')} km, cerca de ${r.min} minutos.`);
    }
    if ((m = t.match(/\b(?:ligar|liga|ligue|chamar|chama|telefonar)\s+(?:para|pra)?\s*(?:o |a )?(.+)$/))) {
      const name = tail(m[1]);
      startCall(name);
      return reply(`Ligando para ${name}.`);
    }
    if (/\b(paus(ar|a|e)|pare a musica|para a musica)\b/.test(t)) {
      state.music.playing = false; renderMusic();
      return reply('Música pausada.');
    }
    if (/\b(continu(ar|a|e)|retom(ar|a|e)|despausar)\b/.test(t)) {
      state.music.playing = true; renderMusic(); go('map'); showPanel('music');
      return reply('Retomando a música.');
    }
    if (/\b(proxima|pular|passa)\b/.test(t)) {
      skip(1); go('map'); showPanel('music');
      return reply(`Próxima faixa: ${state.music.title}.`);
    }
    if (/\banterior\b|voltar (a )?musica/.test(t)) {
      skip(-1); go('map'); showPanel('music');
      return reply(`Faixa anterior: ${state.music.title}.`);
    }
    if ((m = t.match(/\b(?:tocar|toca|toque|coloca|colocar|bota|botar)\s+(.+)$/)) && !/^(uma |a |alguma )?(musica|som|spotify)$/.test(m[1])) {
      const what = tail(m[1]);
      state.music = { title: what, artist: 'Spotify · busca por voz', len: 214, pos: 0, playing: true };
      renderMusic(); go('map'); showPanel('music');
      return reply(`Tocando ${what} no Spotify.`);
    }
    if (/\b(musica|spotify|som|tocar|toca)\b/.test(t)) {
      go('map'); showPanel('music');
      return reply('Abrindo o Spotify.');
    }
    if (/\b(clima|tempo|temperatura|previsao)\b/.test(t)) {
      go('map'); showPanel('weather');
      return reply('Em Jundiaí está ensolarado, 26 graus.');
    }
    if (/\b(youtube|netflix|video|videos|filme|serie|assistir)\b/.test(t)) {
      go('media');
      return reply(state.speed > MOVING_THRESHOLD
        ? 'Vídeo bloqueado: o carro está em movimento.'
        : 'Abrindo o player de mídia.');
    }
    if (/\b(fechar|esconder|limpar)\b.*\b(paineis|painel|tudo)\b/.test(t)) {
      hideAllPanels();
      return reply('Painéis fechados.');
    }
    if (/\bmapa\b/.test(t)) {
      go('map'); hideAllPanels();
      return reply('Mostrando apenas o mapa.');
    }
    if (/\b(inicio|home|tela inicial|voltar)\b/.test(t)) {
      go('home');
      return reply('Voltando para o início.');
    }
    if (/\b(configuracao|configuracoes|ajustes|config)\b/.test(t)) {
      go('config');
      return reply('Abrindo as configurações.');
    }
    if ((m = t.match(/\b(?:modo|tema)\s+(claro|escuro)\b/))) {
      setTheme(m[1] === 'claro' ? 'light' : 'dark');
      return reply(`Modo ${m[1]} ativado.`);
    }
    reply('Não entendi. Tente: “navegar para o aeroporto”, “tocar música”, “clima”, “ligar para Carlos” ou “só o mapa”.');
  }

  /* ---------- reconhecimento de voz do navegador (opcional) ---------- */
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  let recognition = null;
  function listen() {
    if (!SR) {
      toast('Voz não disponível neste navegador — digite o comando');
      $('#voiceInput').focus();
      return;
    }
    if (recognition) { recognition.stop(); return; }
    recognition = new SR();
    recognition.lang = 'pt-BR';
    recognition.interimResults = false;
    recognition.onstart = () => { document.body.classList.add('listening'); setAssistant('', 'Ouvindo…'); };
    recognition.onresult = e => handleCommand(e.results[0][0].transcript, { voice: true });
    recognition.onerror = () => setAssistant('', 'Não consegui ouvir. Tente digitar o comando.');
    recognition.onend = () => { document.body.classList.remove('listening'); recognition = null; };
    try { recognition.start(); } catch { recognition = null; }
  }

  /* ---------- eventos ---------- */
  document.addEventListener('click', e => {
    const el = e.target.closest('[data-go],[data-open],[data-action],.tab,.reveal');
    if (!el) return;

    if (el.dataset.go) go(el.dataset.go);
    if (el.dataset.open) showPanel(el.dataset.open, true);

    if (el.classList.contains('tab')) {
      $$('.tab').forEach(t => { const on = t === el; t.classList.toggle('active', on); t.setAttribute('aria-selected', String(on)); });
      $('#mediaSource').textContent = el.dataset.source;
    }
    if (el.classList.contains('reveal')) {
      const input = el.previousElementSibling;
      const show = input.type === 'password';
      input.type = show ? 'text' : 'password';
      el.textContent = show ? 'ocultar' : 'mostrar';
    }

    switch (el.dataset.action) {
      case 'close-panel': showPanel(el.dataset.panel, false); break;
      case 'route-end': endRoute(); break;
      case 'music-toggle': state.music.playing = !state.music.playing; renderMusic(); break;
      case 'music-next': skip(1); break;
      case 'music-prev': skip(-1); break;
      case 'call-end': endCall(); break;
      case 'call-mute': state.call.muted = !state.call.muted; renderCall(); break;
      case 'call-speaker': state.call.speaker = !state.call.speaker; renderCall(); break;
    }
  });

  $('#themeBtn').addEventListener('click', toggleTheme);
  $('#micBtn').addEventListener('click', listen);
  $('#voiceForm').addEventListener('submit', e => {
    e.preventDefault();
    const input = $('#voiceInput');
    handleCommand(input.value);
    input.value = '';
  });
  $('#speedRange').addEventListener('input', e => { state.speed = Number(e.target.value); renderSpeed(); });
  $('#configForm').addEventListener('submit', saveConfig);
  $('#discardBtn').addEventListener('click', () => { fillConfigForm(); toast('Alterações descartadas'); go('home'); });
  document.addEventListener('keydown', e => {
    if (e.key === 'Escape' && state.view !== 'home') go('home');
  });

  /* ---------- início ---------- */
  const savedTheme = store.get('carpanel.theme', 'dark');
  setTheme(savedTheme === 'light' ? 'light' : 'dark');
  seedSeries();
  tickSeries();
  setInterval(tickSeries, 4000);
  renderForecast();
  renderMusic();
  renderRoute();
  renderCall();
  renderSpeed();
  renderGreeting();
  renderClock();
  setInterval(renderClock, 15000);
  syncPanels();
  go('home');
})();
