const $ = s => document.querySelector(s);
const ICONS = {Tomato:'🍅', Onion:'🧅', Potato:'🥔', Rice:'🌾', Banana:'🍌', Chilli:'🌶️', Brinjal:'🍆', Groundnut:'🥜'};
const COLORS = {Tomato:'#c73a28', Onion:'#8e3a6e', Potato:'#a9743f', Rice:'#c9a63c', Banana:'#e8c22c', Chilli:'#8f1d14', Brinjal:'#4f2a6b', Groundnut:'#b98a55'};
let farmerToken = '', adminToken = '', listings = [], selected = null, callId = '', toastTimer;

// ---------- helpers ----------
// All text goes in through textContent/append, so typed text never runs as HTML.
function el(tag, text, cls) {
  const e = document.createElement(tag);
  if (text !== undefined) e.textContent = text;
  if (cls) e.className = cls;
  return e;
}
function button(label, action, cls) {
  const b = el('button', label, cls);
  b.type = 'button';
  b.onclick = action;
  return b;
}
function toast(message, bad) {
  const t = $('#toast');
  t.textContent = message;
  t.className = bad ? 'on bad' : 'on';
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => t.className = '', 4000);
}
async function api(path, data, token = '') {
  let response, json;
  try {
    response = await fetch('/api/' + path, {method: data ? 'POST' : 'GET', headers: {'X-Token': token}, body: data && new URLSearchParams(data)});
    json = await response.json();
  } catch (e) {
    toast('Cannot reach the server. Check that it is still running.', true);
    throw e;
  }
  if (!response.ok) {
    if (response.status === 401 && token) signOut(token === adminToken);
    toast(json.error, true);
    throw new Error(json.error);
  }
  return json;
}
function table(target, head, rows, empty) {
  target.replaceChildren();
  if (!rows.length) { target.insertRow().insertCell().append(el('div', empty, 'empty')); return; }
  [head, ...rows].forEach((row, i) => {
    const tr = target.insertRow();
    row.forEach(value => { const cell = el(i ? 'td' : 'th'); cell.append(value); tr.append(cell); });
  });
}
function stats(target, pairs) {
  target.replaceChildren(...pairs.map(([label, value]) => {
    const box = el('div');
    box.append(el('dt', label), el('dd', value));
    return box;
  }));
}
const tag = status => el('span', status, 'tag ' + status);
const fields = form => Object.fromEntries(new FormData(form));

// ---------- home ----------
async function loadHome() {
  const data = await api('home');
  if (!$('#trendCrop').length) {
    $('#filterCrop').add(new Option('All crops', ''));
    data.crops.forEach(c => {
      $('#trendCrop').add(new Option(c, c));
      $('#filterCrop').add(new Option(c, c));
      $('#produce').crop.add(new Option(c, c));
    });
  }
  $('#today').textContent = new Date().toLocaleDateString(document.documentElement.lang === 'kn' ? 'kn-IN' : 'en-IN', {weekday: 'long', day: 'numeric', month: 'long'});
  $('#rates').replaceChildren(...data.rates.map(r => {
    const li = el('li');
    const b = button('', () => { $('#filterCrop').value = r.crop; location.hash = 'market'; });
    b.append(el('span', ICONS[r.crop], 'icon'), el('span', r.crop, 'crop'), el('span', `${r.sellers} seller${r.sellers > 1 ? 's' : ''}, ${r.stock} kg`, 'info'), el('span', '₹' + r.low, 'price'));
    li.append(b);
    return li;
  }));
  if (!data.rates.length) $('#rates').append(el('li', 'No produce listed yet. Farmers can add it from the Farmer page.'));
  $('#notices').replaceChildren(...data.notices.map(n => {
    const li = el('li', n.message);
    li.append(el('small', n.day));
    return li;
  }));
  if (!data.notices.length) $('#notices').append(el('li', 'No notices right now.'));
  const top = Math.max(1, ...data.rates.map(r => r.low));
  $('#bars').replaceChildren(...data.rates.map(r => {
    const row = el('div', undefined, 'row'), bar = el('i');
    bar.style.width = r.low * 100 / top + '%';
    bar.style.background = COLORS[r.crop];
    const track = el('div'); track.append(bar);
    row.append(el('span', r.crop), track, el('b', '₹' + r.low));
    return row;
  }));
  await drawChart();
}
async function drawChart() {
  const crop = $('#trendCrop').value;
  const points = await api('history?crop=' + encodeURIComponent(crop));
  if (points.length < 2) { $('#chart').replaceChildren(el('div', `Not enough price history for ${crop} yet.`, 'empty')); return; }
  const prices = points.map(p => p.price);
  const min = Math.min(...prices) - 2, max = Math.max(...prices) + 2;
  const x = i => 40 + i * 440 / (points.length - 1), y = v => 160 - (v - min) * 140 / (max - min);
  const svg = (name, attrs, text) => {
    const n = document.createElementNS('http://www.w3.org/2000/svg', name);
    Object.entries(attrs).forEach(([k, v]) => n.setAttribute(k, v));
    if (text) n.textContent = text;
    return n;
  };
  const chart = svg('svg', {viewBox: '0 0 500 190', role: 'img', 'aria-label': `Average ${crop} price over time`});
  [min, (min + max) / 2, max].forEach(v => chart.append(
    svg('line', {x1: 40, x2: 480, y1: y(v), y2: y(v), stroke: '#d3ddd2'}),
    svg('text', {x: 0, y: y(v) + 4, 'font-size': 12, fill: '#5c6a60'}, '₹' + Math.round(v))));
  chart.append(svg('polygon', {points: `40,160 ${points.map((p, i) => `${x(i)},${y(p.price)}`).join(' ')} 480,160`, fill: COLORS[crop], opacity: .15}));
  chart.append(svg('polyline', {points: points.map((p, i) => `${x(i)},${y(p.price)}`).join(' '), fill: 'none', stroke: COLORS[crop], 'stroke-width': 3}));
  points.forEach((p, i) => {
    const dot = svg('circle', {cx: x(i), cy: y(p.price), r: 4, fill: COLORS[crop]});
    dot.append(svg('title', {}, `${p.day}: ₹${p.price}`));
    chart.append(dot);
  });
  chart.append(svg('text', {x: 40, y: 182, 'font-size': 12, fill: '#5c6a60'}, points[0].day),
               svg('text', {x: 480, y: 182, 'font-size': 12, fill: '#5c6a60', 'text-anchor': 'end'}, points.at(-1).day));
  $('#chart').replaceChildren(chart);
}
$('#trendCrop').onchange = drawChart;

// ---------- market and orders ----------
async function loadMarket() {
  if (!$('#filterCrop').length) await loadHome();
  listings = await api('listings');
  showListings();
}
function showListings() {
  const q = $('#search').value.toLowerCase(), crop = $('#filterCrop').value, sort = $('#sort').value;
  const rows = listings.filter(r => (!crop || r.crop === crop) && (r.village + ' ' + r.name).toLowerCase().includes(q))
    .sort((a, b) => sort === 'high' ? b.price - a.price : sort === 'qty' ? b.qty - a.qty : a.price - b.price);
  $('#listings').replaceChildren(...rows.map(r => {
    const li = el('li');
    li.style.setProperty('--crop', COLORS[r.crop]);
    const what = el('div'), who = el('div'), price = el('div', '₹' + r.price, 'price');
    what.append(el('span', ICONS[r.crop], 'icon'), el('h3', r.crop), el('small', `${r.qty} kg available, updated ${r.updated}`));
    who.append(el('span', r.name), el('small', `${r.village}, ${r.phone}`));
    price.append(el('small', 'per kg'));
    li.append(what, who, price, button('Order', () => openOrder(r)));
    return li;
  }));
  if (!rows.length) $('#listings').append(el('p', 'Nothing matches. Clear the search or choose another crop.', 'empty'));
}
['#search', '#filterCrop', '#sort'].forEach(s => $(s).oninput = showListings);

function openOrder(item) {
  selected = item;
  $('#orderForm').reset();
  $('#orderTitle').textContent = `${item.crop} from ${item.name}`;
  $('#orderTotal').textContent = `₹${item.price} per kg, ${item.qty} kg available. Pay the farmer on pickup.`;
  $('#orderError').textContent = '';
  $('#orderDialog').showModal();
}
$('#orderForm').qty.oninput = e => {
  const kg = Number(e.target.value);
  if (kg > 0) $('#orderTotal').textContent = `Total: ₹${kg * selected.price}. Pay the farmer on pickup.`;
};
$('#orderClose').onclick = () => $('#orderDialog').close();
$('#orderForm').onsubmit = async e => {
  e.preventDefault();
  const form = e.target;
  try {
    const result = await api('order', {id: selected.id, ...fields(form)});
    $('#orderDialog').close();
    $('#trackForm').code.value = result.code;
    $('#trackForm').phone.value = form.phone.value;
    location.hash = 'track';
    toast(`Order placed. Your code is ${result.code}. Note it down.`);
  } catch (error) {
    $('#orderError').textContent = error.message;
  }
};
$('#trackForm').onsubmit = async e => {
  e.preventDefault();
  $('#trackResult').hidden = true;
  const o = await api('track', fields(e.target));
  const status = el('p');
  status.append(tag(o.status));
  const steps = el('ol', undefined, 'steps');
  const reached = ['Pending', 'Accepted', 'Delivered'].indexOf(o.status);
  if (reached >= 0) ['Pending', 'Accepted', 'Delivered'].forEach((s, i) => steps.append(el('li', s, i <= reached ? 'done' : '')));
  $('#trackResult').replaceChildren(el('h3', `Order ${o.code}`), status, steps,
    el('p', `${o.qty} kg ${o.crop} at ₹${o.price} per kg. Total ₹${o.qty * o.price}.`),
    el('p', `Farmer: ${o.name}, ${o.village}, ${o.phone}`));
  $('#trackResult').hidden = false;
};

// ---------- farmer ----------
let registering = false;
$('#switch').onclick = () => {
  registering = !registering;
  $('#extra').hidden = !registering;
  $('#authButton').textContent = registering ? 'Register' : 'Sign in';
  $('#switch').textContent = registering ? 'Already registered? Sign in' : 'New farmer? Register';
};
$('#auth').onsubmit = async e => {
  e.preventDefault();
  farmerToken = (await api(registering ? 'register' : 'login', fields(e.target))).token;
  e.target.reset();
  $('#signin').hidden = true;
  $('#dash').hidden = false;
  await loadDashboard();
};
async function loadDashboard() {
  if (!farmerToken) return;
  if (!$('#produce').crop.length) await loadHome();
  const d = await api('mine', null, farmerToken);
  $('#hello').textContent = `${d.farmer.name}, ${d.farmer.village}`;
  stats($('#stats'), [['Crops listed', d.produce.length], ['Orders waiting', d.orders.filter(o => o.status === 'Pending').length], ['Earned from deliveries', '₹' + d.earned]]);
  table($('#orders'), ['Buyer', 'Order', 'Total', 'Status', 'Action'], d.orders.map(o => {
    const actions = el('div');
    const set = status => async () => { await api('orders/update', {id: o.id, status}, farmerToken); toast(`Order ${status.toLowerCase()}.`); loadDashboard(); };
    if (o.status === 'Pending') actions.append(button('Accept', set('Accepted')), button('Reject', set('Rejected'), 'danger'));
    if (o.status === 'Accepted') actions.append(button('Mark delivered', set('Delivered')));
    return [`${o.buyer}, ${o.buyer_phone}`, `${o.qty} kg ${o.crop} (${o.code})`, '₹' + o.qty * o.price, tag(o.status), actions];
  }), 'No orders yet. They appear here when a buyer orders your produce.');
  table($('#mine'), ['Crop', '₹ per kg', 'Kilos', 'Updated', ''], d.produce.map(p => [p.crop, p.price, p.qty, p.updated,
    button('Remove', async () => {
      if (!confirm(`Remove ${p.crop} from the market?`)) return;
      await api('produce/remove', {id: p.id}, farmerToken); toast('Produce removed.'); loadDashboard();
    }, 'danger')]), 'You have not listed anything. Add your first crop above.');
}
$('#produce').onsubmit = async e => {
  e.preventDefault();
  await api('produce', fields(e.target), farmerToken);
  e.target.price.value = e.target.qty.value = '';
  toast('Produce saved.');
  loadDashboard();
};

// ---------- admin ----------
$('#adminAuth').onsubmit = async e => {
  e.preventDefault();
  adminToken = (await api('admin/login', fields(e.target))).token;
  e.target.reset();
  e.target.hidden = true;
  $('#adminDash').hidden = false;
  loadAdmin();
};
async function loadAdmin() {
  if (!adminToken) return;
  const d = await api('admin/data', null, adminToken);
  stats($('#totals'), [['Farmers', d.totals.farmers], ['Listings', d.totals.listings], ['Orders', d.totals.orders], ['Phone calls', d.totals.calls]]);
  const remove = (path, id, question) => button('Remove', async () => {
    if (!confirm(question)) return;
    await api(path, {id}, adminToken); toast('Removed.'); loadAdmin();
  }, 'danger');
  table($('#adminNotices'), ['Date', 'Notice', ''], d.notices.map(n => [n.day, n.message, remove('admin/notice/remove', n.id, 'Remove this notice?')]), 'No notices posted.');
  table($('#farmers'), ['Name', 'Village', 'Phone', ''], d.farmers.map(f => [f.name, f.village, f.phone,
    remove('admin/farmer/remove', f.id, `Remove ${f.name} with their produce and orders?`)]), 'No farmers registered.');
  table($('#adminOrders'), ['Code', 'Order', 'Buyer', 'Farmer', 'Status'], d.orders.map(o => [o.code, `${o.qty} kg ${o.crop}`, o.buyer, o.farmer, tag(o.status)]), 'No orders yet.');
}
$('#noticeForm').onsubmit = async e => {
  e.preventDefault();
  await api('admin/notice', fields(e.target), adminToken);
  e.target.reset();
  toast('Notice posted.');
  loadAdmin();
};
function signOut(admin) {
  if (admin) { adminToken = ''; $('#adminDash').hidden = true; $('#adminAuth').hidden = false; }
  else { farmerToken = ''; $('#chatLog').replaceChildren(); $('#chatChips').replaceChildren(); $('#dash').hidden = true; $('#signin').hidden = false; }
}
$('#farmerOut').onclick = async () => { await api('logout', {}, farmerToken); signOut(false); };
$('#adminOut').onclick = async () => { await api('logout', {}, adminToken); signOut(true); };

// ---------- phone line ----------
async function press(key) {
  if (!callId) return;
  const {say} = await api('ivr', {id: callId, key});
  if (!say.length) { if (key !== '#') $('#screen').textContent += ' •'; return; }
  $('#screen').replaceChildren(...say.map(part => {
    const line = el('span', part.text, 'line');
    line.lang = part.lang;
    return line;
  }));
  speak(say);
}
function speak(parts) {
  if (!('speechSynthesis' in window)) return;
  speechSynthesis.cancel();
  const voices = speechSynthesis.getVoices();
  let missing = false;
  parts.forEach(part => {
    const speech = new SpeechSynthesisUtterance(part.text);
    speech.lang = part.lang;
    const prefix = part.lang.slice(0, 2);
    const voice = voices.find(v => v.lang.replace('_', '-') === part.lang) || voices.find(v => v.lang.startsWith(prefix));
    if (voice) speech.voice = voice;
    else if (prefix === 'kn' && voices.length) missing = true;
    speechSynthesis.speak(speech);
  });
  $('#voiceNote').hidden = !missing;
}
window.speechSynthesis?.getVoices(); // starts loading the voice list
function hangUp() {
  callId = '';
  window.speechSynthesis?.cancel();
}
$('#call').onclick = () => { callId = Date.now() + '-' + Math.random().toString(36).slice(2); press('call'); };
$('#hang').onclick = () => { hangUp(); $('#screen').textContent = 'Call ended.'; };
[...'123456789*0#'].forEach(k => $('#pad').append(button(k, () => press(k))));

// ---------- chat assistant ----------
const chatId = Date.now() + '-' + Math.random().toString(36).slice(2);
function bubble(text, who) {
  const line = el('p', text, who);
  $('#chatLog').append(line);
  $('#chatLog').scrollTop = $('#chatLog').scrollHeight;
}
async function chat(message, shown = message) {
  if (shown) bubble(shown, 'me');
  $('#chatChips').replaceChildren();
  const reply = await api('chat', {id: chatId, message, lang: $('#chatLang').value}, farmerToken);
  bubble(reply.text, 'bot');
  $('#chatLang').value = reply.lang.slice(0, 2);
  $('#chatForm').message.placeholder = reply.lang === 'kn-IN' ? 'ಬೆಲೆ ಅಥವಾ ಆರ್ಡರ್ ಬಗ್ಗೆ ಕೇಳಿ' : 'Ask about prices or orders';
  $('#chatChips').replaceChildren(...reply.chips.map(c => button(c.label, () => chat(c.send, c.label), 'plain')));
  // refresh the page behind the chat, in case an order or price changed
  if (location.hash === '#farmer') loadDashboard();
  if (location.hash === '#market') loadMarket();
}
function openChat(open) {
  $('#chat').hidden = !open;
  $('#chatOpen').hidden = open;
  $('#chatOpen').setAttribute('aria-expanded', open);
  if (!open) return;
  if (!$('#chatLog').childElementCount) chat('hello', '');
  $('#chatForm').message.focus();
}
$('#chatOpen').onclick = () => openChat(true);
$('#chatClose').onclick = () => openChat(false);
$('#chatLang').onchange = () => chat('hello', '');
$('#chatForm').onsubmit = e => {
  e.preventDefault();
  const message = e.target.message.value.trim();
  if (!message) return;
  e.target.reset();
  chat(message);
};
// Voice input, only in browsers that support it (it may need internet).
const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition;
if (Recognition) {
  $('#mic').hidden = false;
  $('#mic').onclick = () => {
    const listener = new Recognition();
    listener.lang = $('#chatLang').value === 'kn' ? 'kn-IN' : 'en-IN';
    listener.onresult = e => chat(e.results[0][0].transcript);
    listener.onerror = () => toast('Could not hear you. Type your message instead.', true);
    listener.onend = () => $('#mic').textContent = 'Speak';
    $('#mic').textContent = 'Listening';
    listener.start();
  };
}

// ---------- navigation ----------
const pages = {home: loadHome, market: loadMarket, track: null, farmer: loadDashboard, phone: null, admin: loadAdmin};
function route() {
  const page = location.hash.slice(1) in pages ? location.hash.slice(1) : 'home';
  if (page !== 'phone' && callId) hangUp();
  document.querySelectorAll('section').forEach(s => s.classList.toggle('on', s.id === page));
  document.querySelectorAll('nav a').forEach(a => a.hash === '#' + page ? a.setAttribute('aria-current', 'page') : a.removeAttribute('aria-current'));
  pages[page]?.();
}
addEventListener('hashchange', route);
route();

const setTheme = t => document.documentElement.dataset.theme = t;
setTheme(localStorage.getItem('theme') || (matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'));
$('#theme').onclick = () => {
  const next = document.documentElement.dataset.theme === 'dark' ? 'light' : 'dark';
  setTheme(next);
  localStorage.setItem('theme', next);
};
